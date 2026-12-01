package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.Locale;

public final class HexDialogs {

    public interface OffsetListener {
        void onOffsetEntered(String rawHex);
    }

    public interface ByteEditListener {
        void onByteEntered(long offset, byte newValue, String note);
    }

    public interface SearchListener {
        void onSearchRequested(String query, boolean isHexMode, boolean ignoreCase, boolean findAll);
    }

    private HexDialogs() {
    }

    public static void showGoToDialog(Context context, final OffsetListener listener) {
        final EditText input = new EditText(context);
        input.setHint("Hex offset (e.g. 1A40 or 0x1A40)");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);

        LinearLayout box = makePaddedBox(context);
        box.addView(input, matchWrap());

        new AlertDialog.Builder(context)
                .setTitle("Go To Offset")
                .setView(box)
                .setPositiveButton("Go", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        listener.onOffsetEntered(input.getText().toString().trim());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    public static void showEditByteDialog(
            Context context,
            final long offset,
            byte currentByte,
            final ByteEditListener listener,
            final Runnable onBookmarkRequested,
            final Runnable onAssignCharRequested,
            final Runnable onInspectRequested
    ) {
        int unsigned = currentByte & 0xFF;
        String ascii = (unsigned >= 0x20 && unsigned <= 0x7E) ? String.valueOf((char) unsigned) : ".";

        LinearLayout box = makePaddedBox(context);

        TextView info = new TextView(context);
        info.setTypeface(Typeface.MONOSPACE);
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        info.setText(String.format(
                Locale.US,
                "Offset: 0x%08X (%d)\nCurrent: 0x%02X  |  Dec: %d  |  ASCII: '%s'",
                offset, offset, unsigned, unsigned, ascii
        ));
        box.addView(info, matchWrap());

        final EditText input = new EditText(context);
        input.setTypeface(Typeface.MONOSPACE);
        input.setText(String.format(Locale.US, "%02X", unsigned));
        input.setSelection(input.getText().length());
        input.setHint("New hex byte (00..FF)");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        box.addView(input, matchWrap());

        final EditText noteInput = new EditText(context);
        noteInput.setHint("Note (optional, e.g. unlock flag)");
        noteInput.setSingleLine(true);
        box.addView(noteInput, matchWrap());

        final AlertDialog[] dlgRef = new AlertDialog[1];
        LinearLayout extraRow = new LinearLayout(context);
        extraRow.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.Button assignBtn = new android.widget.Button(context);
        assignBtn.setText("Assign character");
        assignBtn.setAllCaps(false);
        assignBtn.setTextColor(0xFFFFFFFF);
        assignBtn.setBackgroundColor(0xFF30363D);
        assignBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            if (onAssignCharRequested != null) onAssignCharRequested.run();
        });
        android.widget.Button inspectBtn = new android.widget.Button(context);
        inspectBtn.setText("Inspect bytes");
        inspectBtn.setAllCaps(false);
        inspectBtn.setTextColor(0xFFFFFFFF);
        inspectBtn.setBackgroundColor(0xFF1F6FEB);
        inspectBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            if (onInspectRequested != null) onInspectRequested.run();
        });
        LinearLayout.LayoutParams halfLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        extraRow.addView(assignBtn, halfLp);
        LinearLayout.LayoutParams halfRightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        halfRightLp.leftMargin = dp(context, 8);
        extraRow.addView(inspectBtn, halfRightLp);
        LinearLayout.LayoutParams btnLp = matchWrap();
        btnLp.topMargin = dp(context, 8);
        box.addView(extraRow, btnLp);

        dlgRef[0] = new AlertDialog.Builder(context)
                .setTitle("Edit Byte")
                .setView(box)
                .setPositiveButton("Apply", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String raw = input.getText().toString().trim();
                        if (raw.startsWith("0x") || raw.startsWith("0X")) {
                            raw = raw.substring(2);
                        }
                        if (raw.length() >= 1 && raw.length() <= 2) {
                            try {
                                int parsed = Integer.parseInt(raw, 16);
                                if (parsed >= 0 && parsed <= 255) {
                                    listener.onByteEntered(offset, (byte) parsed, noteInput.getText().toString().trim());
                                    return;
                                }
                            } catch (NumberFormatException ignored) {
                            }
                        }
                        ErrorScreen.show(input.getContext(), "Invalid Hex Byte",
                                "Enter a valid hexadecimal byte from 00 to FF.");
                    }
                })
                .setNeutralButton("Bookmark Offset", (d, w) -> {
                    if (onBookmarkRequested != null) onBookmarkRequested.run();
                })
                .setNegativeButton("Cancel", null)
                .create();
        dlgRef[0].show();
    }

    public static void showSearchDialog(
            Context context,
            String lastQuery,
            boolean lastHexMode,
            boolean lastIgnoreCase,
            final SearchListener listener
    ) {
        LinearLayout box = makePaddedBox(context);

        RadioGroup modeGroup = new RadioGroup(context);
        modeGroup.setOrientation(RadioGroup.HORIZONTAL);

        final RadioButton hexRadio = new RadioButton(context);
        hexRadio.setText("Hex Bytes");
        final RadioButton textRadio = new RadioButton(context);
        textRadio.setText("Text (UTF-8)");
        modeGroup.addView(hexRadio);
        modeGroup.addView(textRadio);
        if (lastHexMode) {
            hexRadio.setChecked(true);
        } else {
            textRadio.setChecked(true);
        }
        box.addView(modeGroup, matchWrap());

        final EditText input = new EditText(context);
        input.setTypeface(Typeface.MONOSPACE);
        input.setText(lastQuery != null ? lastQuery : "");
        input.setHint("Hex: 7F 45 4C 46  |  Text: UnityFS");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setSingleLine(true);
        box.addView(input, matchWrap());

        final CheckBox ignoreCaseBox = new CheckBox(context);
        ignoreCaseBox.setText("Ignore ASCII case (Text mode)");
        ignoreCaseBox.setChecked(lastIgnoreCase);
        box.addView(ignoreCaseBox, matchWrap());

        new AlertDialog.Builder(context)
                .setTitle("Search File")
                .setView(box)
                .setPositiveButton("Find Next", (dialog, which) -> listener.onSearchRequested(
                        input.getText().toString(),
                        hexRadio.isChecked(),
                        ignoreCaseBox.isChecked(),
                        false
                ))
                .setNeutralButton("Find All (Filter)", (dialog, which) -> listener.onSearchRequested(
                        input.getText().toString(),
                        hexRadio.isChecked(),
                        ignoreCaseBox.isChecked(),
                        true
                ))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static LinearLayout makePaddedBox(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        int h = dp(context, 20);
        int v = dp(context, 10);
        box.setPadding(h, v, h, dp(context, 4));
        return box;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private static int dp(Context context, int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()
        );
    }
}
