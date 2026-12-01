package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class TblDialog {

    public interface Listener {
        void onSwitchTable();
        void onNewTable();
        void onDeleteActiveTable();
        void onImportTbl();
        void onExportTbl();
        void onApplyPreset(TblPresets.Preset preset);
        void onAddOrEditEntry(int editIndex, String hexKey, String mappedText);
        void onToggleEntry(int index);
        void onDeleteEntry(int index);
    }

    public interface SingleAssignCallback { void onAssigned(String mappedText); }
    public interface Handle { void refresh(CharTable activeTable); }

    private TblDialog() {}

    public static void promptAssignChar(Context context, int byteVal, String currentChar, final SingleAssignCallback cb) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 4));
        TextView info = new TextView(context);
        info.setTypeface(Typeface.MONOSPACE);
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        info.setText(String.format(Locale.US, "Assign character for byte 0x%02X (%d):", byteVal & 0xFF, byteVal & 0xFF));
        box.addView(info, matchWrap());
        final EditText input = new EditText(context);
        input.setHint("Type character (e.g. H or space)");
        input.setSingleLine(true);
        if (currentChar != null) input.setText(currentChar);
        input.setSelection(input.getText().length());
        box.addView(input, matchWrap());
        new AlertDialog.Builder(context).setTitle("Assign Character").setView(box)
                .setPositiveButton("Assign", (d, w) -> {
                    String val = input.getText().toString();
                    if (val.isEmpty()) ErrorScreen.show(context, "Invalid Character", "Enter at least one character.");
                    else cb.onAssigned(val);
                }).setNegativeButton("Cancel", null).show();
    }

    public static Handle show(final Context context, CharTable initialActive, final Listener listener) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 8));

        final TextView activeText = new TextView(context);
        activeText.setTypeface(Typeface.MONOSPACE);
        activeText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        root.addView(activeText, matchWrap());

        HorizontalScrollView barScroll = new HorizontalScrollView(context);
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, dp(context, 6), 0, dp(context, 4));
        Button switchBtn = makeBtn(context, "Switch", 0xFF30363D);
        Button newBtn = makeBtn(context, "New", 0xFF238636);
        final Button addEntryBtn = makeBtn(context, "+Entry", 0xFF1F6FEB);
        Button importBtn = makeBtn(context, "Import .tbl", 0xFF30363D);
        final Button exportBtn = makeBtn(context, "Export .tbl", 0xFF30363D);
        final Button delTblBtn = makeBtn(context, "Del Table", 0xFFB62324);
        bar.addView(switchBtn);
        addMargin(context, bar, newBtn); addMargin(context, bar, addEntryBtn);
        addMargin(context, bar, importBtn); addMargin(context, bar, exportBtn); addMargin(context, bar, delTblBtn);
        barScroll.addView(bar);
        root.addView(barScroll, matchWrap());

        HorizontalScrollView presetScroll = new HorizontalScrollView(context);
        LinearLayout presetRow = new LinearLayout(context);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setGravity(Gravity.CENTER_VERTICAL);
        presetRow.setPadding(0, dp(context, 2), 0, dp(context, 6));
        TextView pLbl = new TextView(context);
        pLbl.setText("Presets:"); pLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); pLbl.setTextColor(0xFF8B949E);
        presetRow.addView(pLbl);
        addPresetBtn(context, presetRow, "ASCII", () -> listener.onApplyPreset(TblPresets.Preset.ASCII));
        addPresetBtn(context, presetRow, "Shift-JIS", () -> listener.onApplyPreset(TblPresets.Preset.SHIFT_JIS));
        addPresetBtn(context, presetRow, "UTF-16LE", () -> listener.onApplyPreset(TblPresets.Preset.UTF16_LE));
        addPresetBtn(context, presetRow, "Pokemon Gen3", () -> listener.onApplyPreset(TblPresets.Preset.POKEMON_GEN3_EN));
        presetScroll.addView(presetRow);
        root.addView(presetScroll, matchWrap());

        final TextView emptyText = new TextView(context);
        emptyText.setTextColor(0xFF8B949E);
        emptyText.setPadding(0, dp(context, 12), 0, dp(context, 12));
        root.addView(emptyText, matchWrap());

        final ListView listView = new ListView(context);
        listView.setFastScrollEnabled(true);
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 285)));

        final EntryAdapter adapter = new EntryAdapter(context, new EntryAdapter.RowAction() {
            @Override public void onToggle(int pos) { listener.onToggleEntry(pos); }
            @Override public void onEdit(int pos, TblEntry entry) {
                promptEntryEditor(context, "Edit Entry", pos, entry.hexKey, entry.mappedText, listener);
            }
            @Override public void onDelete(int pos) { listener.onDeleteEntry(pos); }
        });
        listView.setAdapter(adapter);

        final AlertDialog dlg = new AlertDialog.Builder(context)
                .setTitle("Character Tables (.tbl)").setView(root).setNegativeButton("Close", null).create();

        final Handle handle = active -> {
            if (!dlg.isShowing()) return;
            boolean hasTable = (active != null);
            activeText.setText(hasTable
                    ? String.format(Locale.US, "Active: %s (%s, %d overrides/entries)",
                            active.name, active.mode.name(), active.size())
                    : "Active: Standard ASCII (Default)");
            addEntryBtn.setEnabled(hasTable);
            exportBtn.setEnabled(hasTable && active.size() > 0);
            delTblBtn.setEnabled(hasTable);
            if (!hasTable) {
                emptyText.setText("Using built-in ASCII. Tap a Preset, Switch, New, or Import .tbl.");
                emptyText.setVisibility(View.VISIBLE); listView.setVisibility(View.GONE);
                adapter.setEntries(new ArrayList<>());
            } else {
                boolean empty = active.size() == 0;
                emptyText.setText(active.mode != CharTable.EncodingMode.CUSTOM
                        ? active.mode.name() + " codec active. Tap +Entry to add overrides."
                        : "No entries yet. Tap +Entry or tap any byte in the hex editor.");
                emptyText.setVisibility(empty ? View.VISIBLE : View.GONE);
                listView.setVisibility(empty ? View.GONE : View.VISIBLE);
                adapter.setEntries(active.getEntries());
            }
        };

        switchBtn.setOnClickListener(v -> listener.onSwitchTable());
        newBtn.setOnClickListener(v -> listener.onNewTable());
        addEntryBtn.setOnClickListener(v -> promptEntryEditor(context, "Add Entry", -1, "", "", listener));
        importBtn.setOnClickListener(v -> listener.onImportTbl());
        exportBtn.setOnClickListener(v -> listener.onExportTbl());
        delTblBtn.setOnClickListener(v -> listener.onDeleteActiveTable());
        dlg.show();
        handle.refresh(initialActive);
        return handle;
    }

    private static void addPresetBtn(Context c, LinearLayout row, String label, Runnable action) {
        Button b = makeBtn(c, label, 0xFF1C3847);
        b.setOnClickListener(v -> action.run());
        addMargin(c, row, b);
    }

    private static void promptEntryEditor(
            final Context context, String title, final int editIndex, String hexKey, String text, final Listener listener
    ) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 4));

        final EditText hexIn = new EditText(context);
        hexIn.setTypeface(Typeface.MONOSPACE);
        hexIn.setHint("Hex key (e.g. 2D or 8140)");
        hexIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hexIn.setSingleLine(true);
        if (hexKey != null) hexIn.setText(hexKey);
        box.addView(hexIn, matchWrap());

        final EditText charIn = new EditText(context);
        charIn.setHint("Character (e.g. H or あ)");
        charIn.setSingleLine(true);
        if (text != null) charIn.setText(text);
        box.addView(charIn, matchWrap());

        new AlertDialog.Builder(context).setTitle(title).setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String h = hexIn.getText().toString().trim();
                    String c = charIn.getText().toString();
                    if (TblEntry.parseHexKey(h) != null && !c.isEmpty()) {
                        listener.onAddOrEditEntry(editIndex, h, c);
                    } else {
                        ErrorScreen.show(context, "Invalid Table Entry",
                                "Enter 1-4 hex bytes (e.g. 2D or 8140) and a mapped character.");
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private static final class EntryAdapter extends BaseAdapter {
        interface RowAction { void onToggle(int pos); void onEdit(int pos, TblEntry entry); void onDelete(int pos); }
        private final Context context;
        private final List<TblEntry> items = new ArrayList<>();
        private final RowAction action;

        EntryAdapter(Context context, RowAction action) { this.context = context; this.action = action; }
        void setEntries(List<TblEntry> list) { items.clear(); items.addAll(list); notifyDataSetChanged(); }
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(final int pos, View convertView, ViewGroup parent) {
            LinearLayout row; CheckBox cb; TextView tv; Button editBtn; Button delBtn;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                cb = (CheckBox) row.getChildAt(0); tv = (TextView) row.getChildAt(1);
                editBtn = (Button) row.getChildAt(2); delBtn = (Button) row.getChildAt(3);
            } else {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(context, 2), dp(context, 4), dp(context, 2), dp(context, 4));
                cb = new CheckBox(context); row.addView(cb);
                tv = new TextView(context); tv.setTypeface(Typeface.MONOSPACE);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                editBtn = makeBtn(context, "Edit", 0xFF30363D);
                delBtn = makeBtn(context, "Del", 0xFFB62324);
                row.addView(editBtn); addMargin(context, row, delBtn);
            }
            final TblEntry e = items.get(pos);
            cb.setOnCheckedChangeListener(null);
            cb.setChecked(e.enabled);
            cb.setOnCheckedChangeListener((b, c) -> action.onToggle(pos));
            String repr = " ".equals(e.mappedText) ? "<space>" : e.mappedText;
            tv.setText(String.format(Locale.US, "0x%s = '%s'", e.hexKey, repr));
            tv.setTextColor(e.enabled ? 0xFFE6EDF3 : 0xFF6E7681);
            editBtn.setOnClickListener(v -> action.onEdit(pos, e));
            delBtn.setOnClickListener(v -> action.onDelete(pos));
            return row;
        }
    }

    private static Button makeBtn(Context c, String label, int bg) {
        Button b = new Button(c);
        b.setText(label); b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); b.setTextColor(0xFFFFFFFF); b.setBackgroundColor(bg);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c, 9), dp(c, 6), dp(c, 9), dp(c, 6));
        return b;
    }

    private static void addMargin(Context c, LinearLayout p, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(c, 6);
        p.addView(v, lp);
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
