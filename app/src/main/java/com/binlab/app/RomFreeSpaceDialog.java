package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class RomFreeSpaceDialog {

    public interface Listener {
        void onScanFreeSpace(int fillByte, int minSize);
        void onJumpToOffset(long offset, int len);
        void onMoveStringConfirmed(RomFreeSpaceEngine.FreeRun run, String text, byte[] encoded,
                                   boolean alsoRepointC1, RomPointerEngine.SearchResult ptrCtx);
    }

    private RomFreeSpaceDialog() {}

    public static void showScanPrompt(Context context, Listener listener) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 6));

        RadioGroup fillGroup = new RadioGroup(context);
        fillGroup.setOrientation(LinearLayout.HORIZONTAL);
        final RadioButton rbFF = new RadioButton(context); rbFF.setText("0xFF");
        final RadioButton rb00 = new RadioButton(context); rb00.setText("0x00");
        fillGroup.addView(rbFF); fillGroup.addView(rb00);
        rbFF.setChecked(true);
        root.addView(fillGroup, matchWrap());

        final EditText minIn = new EditText(context);
        minIn.setHint("Minimum run length (bytes, e.g. 32)");
        minIn.setText("32");
        minIn.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        minIn.setSingleLine(true);
        root.addView(minIn, matchWrap());

        new AlertDialog.Builder(context).setTitle("Find Free Space").setView(root)
                .setPositiveButton("Scan", (d, w) -> {
                    try {
                        int min = Integer.parseInt(minIn.getText().toString().trim());
                        if (min < 4) throw new NumberFormatException();
                        listener.onScanFreeSpace(rb00.isChecked() ? 0x00 : 0xFF, min);
                    } catch (NumberFormatException e) {
                        ErrorScreen.show(context, "Invalid Minimum Size", "Enter an integer >= 4 bytes.");
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    public static void showResults(
            Context context,
            RomFreeSpaceEngine.ScanResult result,
            String prefillText,
            CharTable table,
            List<ScriptTag> tags,
            int terminatorByte,
            RomPointerEngine.SearchResult pointerCtx,
            Listener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8));

        TextView hdr = new TextView(context);
        hdr.setTypeface(Typeface.MONOSPACE);
        hdr.setTextColor(0xFF58A6FF);
        hdr.setText(String.format(Locale.US, "Found %d free space runs%s (tap row for Jump / Move String)",
                result.runs.size(), result.truncated ? " [capped 2000]" : ""));
        root.addView(hdr, matchWrap());

        List<String> items = new ArrayList<>();
        for (RomFreeSpaceEngine.FreeRun r : result.runs) {
            items.add(String.format(Locale.US, "0x%08X  •  %d bytes (0x%02X)", r.offset, r.length, r.fillByte));
        }
        if (items.isEmpty()) items.add("No free space runs matched.");

        ListView lv = new ListView(context);
        lv.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, items));
        lv.setOnItemClickListener((p, v, pos, id) -> {
            if (pos < 0 || pos >= result.runs.size()) return;
            RomFreeSpaceEngine.FreeRun run = result.runs.get(pos);
            new AlertDialog.Builder(context)
                    .setTitle(String.format(Locale.US, "Free Space @ 0x%08X (%d B)", run.offset, run.length))
                    .setItems(new String[]{"Jump to Offset in Hex", "Move / Write String Here"}, (d, which) -> {
                        if (which == 0) listener.onJumpToOffset(run.offset, Math.min(run.length, 64));
                        else showMoveStringDialog(context, run, prefillText, table, tags, terminatorByte, pointerCtx, listener);
                    }).show();
        });
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 300)));
        new AlertDialog.Builder(context).setTitle("Free Space Runs").setView(root).setNegativeButton("Close", null).show();
    }

    public static void showMoveStringDialog(
            Context context,
            RomFreeSpaceEngine.FreeRun run,
            String prefillText,
            CharTable table,
            List<ScriptTag> tags,
            int terminatorByte,
            RomPointerEngine.SearchResult ptrCtx,
            Listener listener
    ) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 6));
        scroll.addView(root);

        List<ScriptTag> safeTags = (tags != null) ? tags : Collections.emptyList();
        TextView targetInfo = new TextView(context);
        targetInfo.setTypeface(Typeface.MONOSPACE);
        targetInfo.setTextColor(0xFF8B949E);
        targetInfo.setText(String.format(Locale.US, "Destination: 0x%08X • Max %d bytes • Term 0x%02X",
                run.offset, run.length, terminatorByte & 0xFF));
        root.addView(targetInfo, matchWrap());

        final EditText textIn = new EditText(context);
        textIn.setHint("String to encode and write into free space");
        textIn.setTextColor(0xFFE6EDF3);
        final TextView meter = new TextView(context);
        meter.setTypeface(Typeface.MONOSPACE);
        meter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);

        final CheckBox repointCb = new CheckBox(context);
        if (ptrCtx != null && !ptrCtx.pointerOffsets.isEmpty()) {
            repointCb.setText(String.format(Locale.US, "Also update %d C1 pointers (from 0x%X -> 0x%X)",
                    ptrCtx.pointerOffsets.size(), ptrCtx.targetOffset, run.offset));
            repointCb.setChecked(true);
        } else {
            repointCb.setText("No C1 pointers loaded to repoint");
            repointCb.setEnabled(false);
        }

        final ScriptCodec.EncodeResult[] lastEnc = new ScriptCodec.EncodeResult[1];
        final AlertDialog dlg = new AlertDialog.Builder(context).setTitle("Move String to Free Space").setView(scroll)
                .setPositiveButton("Preview Write", null).setNegativeButton("Cancel", null).create();

        Runnable update = () -> {
            String cur = textIn.getText().toString();
            ScriptCodec.EncodeResult er = ScriptCodec.encode(cur, table, safeTags, terminatorByte, run.length);
            lastEnc[0] = er;
            Button ok = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            if (cur.isEmpty() || !er.ok) {
                meter.setText(cur.isEmpty() ? "Enter text to encode" : er.error);
                meter.setTextColor(0xFFF85149);
                if (ok != null) ok.setEnabled(false);
            } else {
                meter.setText(String.format(Locale.US, "Required: %d / %d bytes (fits cleanly!)", er.requiredBytes, run.length));
                meter.setTextColor(0xFF56D364);
                if (ok != null) ok.setEnabled(true);
            }
        };

        final TagProtectedHelper.Guard guard = TagProtectedHelper.attach(textIn, safeTags, update);
        if (!safeTags.isEmpty()) {
            HorizontalScrollView hs = new HorizontalScrollView(context);
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (final ScriptTag t : safeTags) {
                Button b = makeBtn(context, "+" + t.token(), t.color);
                b.setOnClickListener(v -> guard.insertAtCursor(t.token()));
                row.addView(b);
            }
            hs.addView(row);
            root.addView(hs, matchWrap());
        }
        root.addView(textIn, matchWrap());
        root.addView(meter, matchWrap());
        root.addView(repointCb, matchWrap());

        dlg.setOnShowListener(di -> {
            guard.setTextSafely(prefillText != null ? prefillText : "");
            update.run();
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                ScriptCodec.EncodeResult er = lastEnc[0];
                if (er == null || !er.ok) return;
                byte[] trimmed = new byte[er.requiredBytes];
                System.arraycopy(er.paddedBytes, 0, trimmed, 0, er.requiredBytes);
                dlg.dismiss();
                confirmMovePreview(context, run, textIn.getText().toString(), trimmed,
                        repointCb.isChecked(), ptrCtx, listener);
            });
        });
        dlg.show();
    }

    private static void confirmMovePreview(
            Context context, RomFreeSpaceEngine.FreeRun run, String txt, byte[] bytes,
            boolean repoint, RomPointerEngine.SearchResult ptrCtx, Listener listener
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "Write %d bytes @ 0x%08X:\n%s\n",
                bytes.length, run.offset, HexLineFormatter.formatBytesHex(bytes)));
        if (repoint && ptrCtx != null) {
            try {
                byte[] np = RomPointerEngine.encodePointer(run.offset, ptrCtx.baseAddress, ptrCtx.widthBytes, ptrCtx.bigEndian);
                sb.append(String.format(Locale.US, "\nUpdate %d C1 pointers: [%s] -> [%s]",
                        ptrCtx.pointerOffsets.size(), HexLineFormatter.formatBytesHex(ptrCtx.patternBytes),
                        HexLineFormatter.formatBytesHex(np)));
            } catch (IllegalArgumentException e) {
                ErrorScreen.show(context, "Pointer Range Error", e.getMessage());
                return;
            }
        }
        new AlertDialog.Builder(context).setTitle("Confirm Move String").setMessage(sb.toString())
                .setPositiveButton("Apply Patches", (d, w) -> listener.onMoveStringConfirmed(run, txt, bytes, repoint, ptrCtx))
                .setNegativeButton("Cancel", null).show();
    }

    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c); b.setText(label); b.setAllCaps(false); b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg); b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c, 9), dp(c, 6), dp(c, 9), dp(c, 6));
        return b;
    }
    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
