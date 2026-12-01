package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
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
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class RomPointerDialog {

    public interface SearchListener {
        void onFindPointers(long targetOffset, long baseAddress, int widthBytes, boolean bigEndian);
        void onJumpToOffset(long offset, int matchLen);
        void onApplyRepoint(RomPointerEngine.SearchResult current, long newTargetOffset, byte[] newPtrBytes);
        void onOpenFreeSpaceToMove();
    }

    private RomPointerDialog() {}

    public static void showFinderPrompt(Context context, long defaultTargetOffset, SearchListener listener) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 6));

        final EditText targetIn = new EditText(context);
        targetIn.setHint("Target offset hex (e.g. 12340)");
        targetIn.setText(String.format(Locale.US, "%X", Math.max(0L, defaultTargetOffset)));
        targetIn.setTypeface(Typeface.MONOSPACE);
        targetIn.setSingleLine(true);
        root.addView(targetIn, matchWrap());

        final EditText baseIn = new EditText(context);
        baseIn.setHint("ROM Base hex (e.g. 08000000 for GBA, or 0)");
        baseIn.setText("08000000");
        baseIn.setTypeface(Typeface.MONOSPACE);
        baseIn.setSingleLine(true);
        root.addView(baseIn, matchWrap());

        HorizontalScrollView chips = new HorizontalScrollView(context);
        LinearLayout chipRow = new LinearLayout(context);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        Button bGba = makeBtn(context, "GBA 0x08000000", 0xFF30363D);
        Button bNone = makeBtn(context, "File 0x0", 0xFF30363D);
        bGba.setOnClickListener(v -> baseIn.setText("08000000"));
        bNone.setOnClickListener(v -> baseIn.setText("0"));
        chipRow.addView(bGba);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(context, 6);
        chipRow.addView(bNone, lp);
        chips.addView(chipRow);
        root.addView(chips, matchWrap());

        RadioGroup widthGroup = new RadioGroup(context);
        widthGroup.setOrientation(LinearLayout.HORIZONTAL);
        final RadioButton r32 = new RadioButton(context); r32.setText("32-bit");
        final RadioButton r16 = new RadioButton(context); r16.setText("16-bit");
        widthGroup.addView(r32); widthGroup.addView(r16);
        r32.setChecked(true);
        root.addView(widthGroup, matchWrap());

        final CheckBox beCheck = new CheckBox(context);
        beCheck.setText("Big Endian (default is Little Endian)");
        root.addView(beCheck, matchWrap());

        new AlertDialog.Builder(context).setTitle("Pointer Finder").setView(root)
                .setPositiveButton("Find Pointers", (d, w) -> {
                    Long tgt = parseHex(targetIn.getText().toString());
                    Long base = parseHex(baseIn.getText().toString());
                    if (tgt == null || base == null || tgt < 0 || base < 0) {
                        ErrorScreen.show(context, "Invalid Pointer Input", "Enter valid hex target offset and base address.");
                        return;
                    }
                    int width = r16.isChecked() ? 2 : 4;
                    listener.onFindPointers(tgt, base, width, beCheck.isChecked());
                }).setNegativeButton("Cancel", null).show();
    }

    public static void showResults(Context context, RomPointerEngine.SearchResult res, SearchListener listener) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8));

        TextView hdr = new TextView(context);
        hdr.setTypeface(Typeface.MONOSPACE);
        hdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        hdr.setTextColor(0xFF58A6FF);
        String msg = String.format(Locale.US, "Target 0x%X + Base 0x%X -> %s (%d matches%s)",
                res.targetOffset, res.baseAddress, HexLineFormatter.formatBytesHex(res.patternBytes),
                res.pointerOffsets.size(), res.truncated ? ", capped 2000" : "");
        hdr.setText(msg);
        root.addView(hdr, matchWrap());

        Button repointBtn = makeBtn(context, "Update Pointers to New Offset...", 0xFF1F6FEB);
        repointBtn.setEnabled(!res.pointerOffsets.isEmpty());
        repointBtn.setOnClickListener(v -> promptRepointOffset(context, res, listener));
        Button moveBtn = makeBtn(context, "Find Free Space & Move String...", 0xFF238636);
        moveBtn.setOnClickListener(v -> listener.onOpenFreeSpaceToMove());
        LinearLayout.LayoutParams btnLp = matchWrap();
        btnLp.topMargin = dp(context, 6);
        root.addView(repointBtn, btnLp);
        LinearLayout.LayoutParams mvLp = matchWrap();
        mvLp.topMargin = dp(context, 4); mvLp.bottomMargin = dp(context, 6);
        root.addView(moveBtn, mvLp);

        List<String> rows = new ArrayList<>();
        for (Long off : res.pointerOffsets) {
            rows.add(String.format(Locale.US, "Pointer @ 0x%08X  [%s]", off, HexLineFormatter.formatBytesHex(res.patternBytes)));
        }
        if (rows.isEmpty()) rows.add("No matching pointers found.");
        ListView lv = new ListView(context);
        lv.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, rows));
        lv.setOnItemClickListener((p, v, pos, id) -> {
            if (pos >= 0 && pos < res.pointerOffsets.size()) {
                listener.onJumpToOffset(res.pointerOffsets.get(pos), res.widthBytes);
            }
        });
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 280)));

        new AlertDialog.Builder(context).setTitle("Found Pointers").setView(root)
                .setNegativeButton("Close", null).show();
    }

    private static void promptRepointOffset(Context context, RomPointerEngine.SearchResult res, SearchListener listener) {
        final EditText input = new EditText(context);
        input.setHint("New target offset hex (without base)");
        input.setTypeface(Typeface.MONOSPACE);
        input.setSingleLine(true);
        new AlertDialog.Builder(context).setTitle("New Target Offset")
                .setMessage(String.format(Locale.US, "Base 0x%X will be added automatically.", res.baseAddress))
                .setView(input)
                .setPositiveButton("Preview Updates", (d, w) -> {
                    Long newOff = parseHex(input.getText().toString());
                    if (newOff == null || newOff < 0) {
                        ErrorScreen.show(context, "Invalid Offset", "Enter a valid hex target offset.");
                        return;
                    }
                    try {
                        byte[] newBytes = RomPointerEngine.encodePointer(newOff, res.baseAddress, res.widthBytes, res.bigEndian);
                        showRepointPreview(context, res, newOff, newBytes, listener);
                    } catch (IllegalArgumentException e) {
                        ErrorScreen.show(context, "Pointer Range Error", e.getMessage());
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    public static void showRepointPreview(
            Context context, RomPointerEngine.SearchResult res, long newTargetOffset,
            byte[] newPtrBytes, SearchListener listener
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "Update %d pointers:\nOld Target: 0x%X [%s]\nNew Target: 0x%X [%s]\n\n",
                res.pointerOffsets.size(), res.targetOffset, HexLineFormatter.formatBytesHex(res.patternBytes),
                newTargetOffset, HexLineFormatter.formatBytesHex(newPtrBytes)));
        int previewLimit = Math.min(25, res.pointerOffsets.size());
        for (int i = 0; i < previewLimit; i++) {
            sb.append(String.format(Locale.US, "0x%08X: %s -> %s\n", res.pointerOffsets.get(i),
                    HexLineFormatter.formatBytesHex(res.patternBytes), HexLineFormatter.formatBytesHex(newPtrBytes)));
        }
        if (res.pointerOffsets.size() > previewLimit) {
            sb.append("...and ").append(res.pointerOffsets.size() - previewLimit).append(" more.");
        }
        new AlertDialog.Builder(context).setTitle("Preview Pointer Updates")
                .setMessage(sb.toString())
                .setPositiveButton("Apply All", (d, w) -> listener.onApplyRepoint(res, newTargetOffset, newPtrBytes))
                .setNegativeButton("Cancel", null).show();
    }

    private static Long parseHex(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
        if (s.isEmpty()) return null;
        try { return Long.parseLong(s, 16); } catch (NumberFormatException e) { return null; }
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
