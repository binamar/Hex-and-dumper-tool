package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class ElfSymbolsDialog {

    public interface JumpListener {
        void onSymbolSelected(Elf64Symbol symbol);
    }

    private static final int MAX_RENDERED = 1500;

    private ElfSymbolsDialog() {
    }

    public static void show(
            final Context context,
            final List<Elf64Symbol> symbols,
            final JumpListener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 14);
        root.setPadding(pad, dp(context, 10), pad, dp(context, 8));

        TextView header = new TextView(context);
        header.setTypeface(Typeface.MONOSPACE);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        header.setText(symbols.isEmpty()
                ? "No ELF function symbols (.dynsym/.symtab) found in this binary."
                : String.format(Locale.US, "ELF64 Functions: %,d (tap any to jump in hex editor)", symbols.size()));
        root.addView(header, matchWrap());

        EditText filterInput = new EditText(context);
        filterInput.setHint("Filter symbol/method name...");
        filterInput.setSingleLine(true);
        filterInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        root.addView(filterInput, matchWrap());

        final TextView countText = new TextView(context);
        countText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        countText.setTextColor(0xFF8B949E);
        root.addView(countText, matchWrap());

        final SymbolAdapter adapter = new SymbolAdapter(context, symbols, countText);
        ListView listView = new ListView(context);
        listView.setFastScrollEnabled(true);
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 340)
        ));

        filterInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                adapter.filter(s.toString());
            }
        });

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("ELF64 Function Symbols")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        listView.setOnItemClickListener((parent, view, position, id) -> {
            Elf64Symbol sym = (Elf64Symbol) adapter.getItem(position);
            dialog.dismiss();
            listener.onSymbolSelected(sym);
        });

        dialog.show();
    }

    private static final class SymbolAdapter extends BaseAdapter {
        private final Context context;
        private final List<Elf64Symbol> all;
        private final List<Elf64Symbol> shown = new ArrayList<>();
        private final TextView countText;

        SymbolAdapter(Context context, List<Elf64Symbol> all, TextView countText) {
            this.context = context;
            this.all = all;
            this.countText = countText;
            filter("");
        }

        void filter(String query) {
            String needle = (query == null) ? "" : query.trim().toLowerCase(Locale.US);
            shown.clear();
            int totalMatches = 0;
            for (Elf64Symbol sym : all) {
                if (needle.isEmpty() || sym.name.toLowerCase(Locale.US).contains(needle)) {
                    totalMatches++;
                    if (shown.size() < MAX_RENDERED) {
                        shown.add(sym);
                    }
                }
            }
            String label = String.format(Locale.US, "Matches: %,d", totalMatches);
            if (totalMatches > shown.size()) {
                label += " (showing first " + shown.size() + ")";
            }
            countText.setText(label);
            notifyDataSetChanged();
        }

        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int position) { return shown.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView tv = (convertView instanceof TextView) ? (TextView) convertView : new TextView(context);
            Elf64Symbol sym = shown.get(position);
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            tv.setTextColor(0xFF7EE787);
            tv.setPadding(dp(context, 4), dp(context, 6), dp(context, 4), dp(context, 6));
            tv.setText(String.format(
                    Locale.US,
                    "%s\n  Off: 0x%X | VA: 0x%X (%s, %d B)",
                    sym.name, sym.fileOffset, sym.virtualAddress, sym.sectionLabel, sym.size
            ));
            return tv;
        }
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
}
