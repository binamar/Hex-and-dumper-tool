package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public final class ElfArm64Dialog {

    public interface Host {
        void onJumpToFileOffset(long fileOffset);
        void onPatchApplied(long fileOffset, byte[] oldBytes, byte[] newBytes, String label);
        void onBrowseSymbols();
    }

    private ElfArm64Dialog() {
    }

    public static void show(
            final Context context,
            final PagedFileReader reader,
            final PatchSession patchSession,
            final Elf64Info elfInfo,
            final String elfError,
            final long initialFileOffset,
            final Host host
    ) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 16);
        root.setPadding(pad, dp(context, 10), pad, dp(context, 10));
        scroll.addView(root);

        TextView elfSummary = new TextView(context);
        elfSummary.setTypeface(Typeface.MONOSPACE);
        elfSummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        elfSummary.setText(formatElfSummary(elfInfo, elfError));
        root.addView(elfSummary, matchWrap());

        final EditText addrInput = new EditText(context);
        addrInput.setTypeface(Typeface.MONOSPACE);
        addrInput.setHint("Hex address or offset (e.g. 0x123450)");
        addrInput.setText(String.format(Locale.US, "0x%X", initialFileOffset));
        addrInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        addrInput.setSingleLine(true);
        root.addView(addrInput, matchWrap());

        final TextView convResult = new TextView(context);
        convResult.setTypeface(Typeface.MONOSPACE);
        convResult.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        convResult.setPadding(0, dp(context, 4), 0, dp(context, 8));
        convResult.setText("Convert RVA/VA <-> File Offset");
        root.addView(convResult, matchWrap());

        final EditText patchOffsetInput = new EditText(context);
        patchOffsetInput.setTypeface(Typeface.MONOSPACE);
        patchOffsetInput.setHint("Target File Offset (hex)");
        patchOffsetInput.setText(String.format(Locale.US, "0x%X", initialFileOffset));
        patchOffsetInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        patchOffsetInput.setSingleLine(true);

        LinearLayout convRow = new LinearLayout(context);
        convRow.setOrientation(LinearLayout.HORIZONTAL);
        Button rvaBtn = makeBtn(context, "RVA->Off");
        Button vaBtn = makeBtn(context, "VA->Off");
        Button offBtn = makeBtn(context, "Off->Addr");
        Button symBtn = makeBtn(context, "Symbols");
        convRow.addView(rvaBtn);
        addMarginBtn(context, convRow, vaBtn);
        addMarginBtn(context, convRow, offBtn);
        addMarginBtn(context, convRow, symBtn);
        root.addView(convRow, matchWrap());

        boolean hasElf = (elfInfo != null);
        rvaBtn.setEnabled(hasElf);
        vaBtn.setEnabled(hasElf);
        offBtn.setEnabled(hasElf);
        symBtn.setEnabled(hasElf);

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("ELF64 & ARM64 Helper")
                .setView(scroll)
                .setNegativeButton("Close", null)
                .create();

        rvaBtn.setOnClickListener(v -> runConversion(elfInfo, addrInput, convResult, patchOffsetInput, 0));
        vaBtn.setOnClickListener(v -> runConversion(elfInfo, addrInput, convResult, patchOffsetInput, 1));
        offBtn.setOnClickListener(v -> runConversion(elfInfo, addrInput, convResult, patchOffsetInput, 2));
        symBtn.setOnClickListener(v -> { dialog.dismiss(); host.onBrowseSymbols(); });

        Button jumpBtn = makeBtn(context, "Jump to Target Offset");
        jumpBtn.setOnClickListener(v -> {
            Long off = parseHex(patchOffsetInput.getText().toString());
            if (off == null || off < 0 || off >= reader.getFileSize()) {
                toast(context, "Offset out of range");
                return;
            }
            dialog.dismiss();
            host.onJumpToFileOffset(off);
        });

        TextView patchHeader = new TextView(context);
        patchHeader.setText("\nARM64 Patch Templates (at Target File Offset)");
        patchHeader.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(patchHeader, matchWrap());
        root.addView(patchOffsetInput, matchWrap());
        root.addView(jumpBtn, matchWrap());

        LinearLayout tplRow1 = new LinearLayout(context);
        tplRow1.setOrientation(LinearLayout.HORIZONTAL);
        tplRow1.setPadding(0, dp(context, 8), 0, dp(context, 4));
        Button trueBtn = makeBtn(context, "return true");
        Button falseBtn = makeBtn(context, "return false");
        Button nopBtn = makeBtn(context, "NOP");
        tplRow1.addView(trueBtn);
        addMarginBtn(context, tplRow1, falseBtn);
        addMarginBtn(context, tplRow1, nopBtn);
        root.addView(tplRow1, matchWrap());

        LinearLayout intRow = new LinearLayout(context);
        intRow.setOrientation(LinearLayout.HORIZONTAL);
        final EditText intInput = new EditText(context);
        intInput.setHint("Integer N (e.g. 999)");
        intInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        intInput.setSingleLine(true);
        intRow.addView(intInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button retIntBtn = makeBtn(context, "return N");
        addMarginBtn(context, intRow, retIntBtn);
        root.addView(intRow, matchWrap());

        trueBtn.setOnClickListener(v -> applyTemplate(context, dialog, reader, patchSession, patchOffsetInput,
                Arm64Templates.returnTrue(), "return true (MOV W0,#1; RET)", host));
        falseBtn.setOnClickListener(v -> applyTemplate(context, dialog, reader, patchSession, patchOffsetInput,
                Arm64Templates.returnFalse(), "return false (MOV W0,#0; RET)", host));
        nopBtn.setOnClickListener(v -> applyTemplate(context, dialog, reader, patchSession, patchOffsetInput,
                Arm64Templates.nop(), "NOP", host));
        retIntBtn.setOnClickListener(v -> {
            String raw = intInput.getText().toString().trim();
            try {
                int n = Integer.parseInt(raw);
                applyTemplate(context, dialog, reader, patchSession, patchOffsetInput,
                        Arm64Templates.returnInt(n), Arm64Templates.describeReturnInt(n), host);
            } catch (NumberFormatException e) {
                toast(context, "Enter a valid 32-bit integer");
            }
        });

        dialog.show();
    }

    private static void runConversion(
            Elf64Info info,
            EditText input,
            TextView resultView,
            EditText patchOffsetInput,
            int mode
    ) {
        Long val = parseHex(input.getText().toString());
        if (val == null) {
            resultView.setText("Invalid hex value.");
            return;
        }
        Elf64Info.ConversionResult res = (mode == 0)
                ? info.rvaToFileOffset(val)
                : (mode == 1 ? info.vaToFileOffset(val) : info.fileOffsetToAddress(val));
        if (!res.success) {
            resultView.setText(res.error);
            return;
        }
        resultView.setText(String.format(
                Locale.US,
                "Offset: 0x%X | VA: 0x%X | RVA: 0x%X (LOAD #%d %s)",
                res.fileOffset, res.virtualAddress, res.rva, res.segmentIndex, res.segmentFlags
        ));
        patchOffsetInput.setText(String.format(Locale.US, "0x%X", res.fileOffset));
    }

    private static void applyTemplate(
            final Context context,
            final AlertDialog dialog,
            PagedFileReader reader,
            final PatchSession patchSession,
            EditText offsetInput,
            final byte[] patchBytes,
            final String label,
            final Host host
    ) {
        final Long offset = parseHex(offsetInput.getText().toString());
        if (offset == null || offset < 0 || offset + patchBytes.length > reader.getFileSize()) {
            toast(context, "Target offset out of file range");
            return;
        }
        reader.readRangeAsync(offset, patchBytes.length, new PagedFileReader.RangeCallback() {
            @Override
            public void onRangeRead(byte[] original) {
                byte[] prevBytes = new byte[patchBytes.length];
                for (int i = 0; i < patchBytes.length; i++) {
                    Byte edited = patchSession.getEditedByte(offset + i);
                    prevBytes[i] = (edited != null) ? edited : original[i];
                    patchSession.setByte(offset + i, original[i], patchBytes[i]);
                }
                dialog.dismiss();
                toast(context, label + " -> " + Arm64Templates.toHexString(patchBytes));
                host.onPatchApplied(offset, prevBytes, patchBytes, label);
            }

            @Override
            public void onError(String message) {
                ErrorScreen.show(context, "Patch Read Error", message);
            }
        });
    }

    private static String formatElfSummary(Elf64Info info, String elfError) {
        if (info == null) {
            return "ELF64: " + (elfError != null ? elfError : "Not parsed") + "\n";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "ELF64 %s | %s | Base: 0x%X\n",
                info.typeName(), info.machineName(), info.imageBase));
        for (Elf64ProgramHeader ph : info.programHeaders) {
            if (ph.isLoad()) {
                sb.append(String.format(Locale.US, "#%d LOAD %s Off:0x%X VA:0x%X Fsz:0x%X\n",
                        ph.index, ph.flagsString(), ph.offset, ph.vaddr, ph.filesz));
            }
        }
        return sb.toString();
    }

    private static Long parseHex(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
        if (s.isEmpty()) return null;
        try {
            return Long.parseLong(s, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Button makeBtn(Context c, String label) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
        return b;
    }

    private static void addMarginBtn(Context c, LinearLayout row, Button btn) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.leftMargin = dp(c, 6);
        row.addView(btn, lp);
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()
        );
    }

    private static void toast(Context c, String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }
}
