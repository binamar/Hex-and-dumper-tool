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

public final class UnityFsDialog {

    public interface ExtractListener {
        void onExtractRequested(UnityFsNode node);
    }

    private UnityFsDialog() {
    }

    public static void show(
            final Context context,
            final UnityFsArchive archive,
            final ExtractListener extractListener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(context, 14);
        root.setPadding(pad, dp(context, 10), pad, dp(context, 8));

        TextView header = new TextView(context);
        header.setTypeface(Typeface.MONOSPACE);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        header.setText(String.format(
                Locale.US,
                "UnityFS v%d (%s) | Comp: %s\nBlocks: %d | Internal Files: %d\nTap any file below to extract:",
                archive.version,
                archive.unityRevision,
                compressionLabel(archive.flags & 0x3F),
                archive.blocks.size(),
                archive.nodes.size()
        ));
        root.addView(header, matchWrap());

        final EditText filterInput = new EditText(context);
        filterInput.setHint("Filter internal files...");
        filterInput.setSingleLine(true);
        filterInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        root.addView(filterInput, matchWrap());

        final NodeAdapter adapter = new NodeAdapter(context, archive.nodes);
        ListView listView = new ListView(context);
        listView.setFastScrollEnabled(true);
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 360)
        ));

        filterInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                adapter.filter(s.toString());
            }
        });

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("UnityFS Bundle Inspector")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        listView.setOnItemClickListener((parent, view, position, id) -> {
            UnityFsNode node = (UnityFsNode) adapter.getItem(position);
            dialog.dismiss();
            extractListener.onExtractRequested(node);
        });

        dialog.show();
    }

    private static String compressionLabel(int type) {
        switch (type) {
            case 0: return "None";
            case 1: return "LZMA";
            case 2: return "LZ4";
            case 3: return "LZ4HC";
            default: return "Type " + type;
        }
    }

    private static final class NodeAdapter extends BaseAdapter {
        private final Context context;
        private final List<UnityFsNode> allNodes;
        private final List<UnityFsNode> filtered = new ArrayList<>();

        NodeAdapter(Context context, List<UnityFsNode> nodes) {
            this.context = context;
            this.allNodes = nodes;
            this.filtered.addAll(nodes);
        }

        void filter(String query) {
            String needle = (query == null) ? "" : query.trim().toLowerCase(Locale.US);
            filtered.clear();
            for (UnityFsNode n : allNodes) {
                if (needle.isEmpty() || n.path.toLowerCase(Locale.US).contains(needle)) {
                    filtered.add(n);
                }
            }
            notifyDataSetChanged();
        }

        @Override public int getCount() { return filtered.size(); }
        @Override public Object getItem(int position) { return filtered.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView tv = (convertView instanceof TextView) ? (TextView) convertView : new TextView(context);
            UnityFsNode node = filtered.get(position);
            tv.setTypeface(Typeface.MONOSPACE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            tv.setTextColor(0xFFE6EDF3);
            tv.setPadding(dp(context, 6), dp(context, 8), dp(context, 6), dp(context, 8));
            tv.setText(node.path + "\n  Size: " + HexLineFormatter.formatSize(node.size)
                    + String.format(Locale.US, " | Offset: 0x%X", node.offset));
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
