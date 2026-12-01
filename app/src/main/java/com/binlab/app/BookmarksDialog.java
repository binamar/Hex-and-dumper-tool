package com.binlab.app;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class BookmarksDialog {

    public interface Listener {
        void onJumpRequested(BookmarkRecord record);
        void onRenameRequested(BookmarkRecord record, String newName, String newNote, Runnable onUpdated);
        void onDeleteRequested(BookmarkRecord record, Runnable onUpdated);
    }

    public interface EditCallback {
        void onSaved(String name, String note);
    }

    private BookmarksDialog() {
    }

    public static void showAddOrEditDialog(
            Context context,
            String title,
            long offset,
            String initialName,
            String initialNote,
            final EditCallback callback
    ) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(context, 18), dp(context, 10), dp(context, 18), dp(context, 4));

        TextView offText = new TextView(context);
        offText.setTypeface(Typeface.MONOSPACE);
        offText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        offText.setTextColor(0xFF58A6FF);
        offText.setText(String.format(Locale.US, "Offset: 0x%08X (%d)", offset, offset));
        box.addView(offText, matchWrap());

        final EditText nameInput = new EditText(context);
        nameInput.setHint("Bookmark name");
        nameInput.setSingleLine(true);
        nameInput.setText(initialName != null ? initialName : "");
        nameInput.setSelection(nameInput.getText().length());
        box.addView(nameInput, matchWrap());

        final EditText noteInput = new EditText(context);
        noteInput.setHint("Note (optional)");
        noteInput.setSingleLine(true);
        noteInput.setText(initialNote != null ? initialNote : "");
        box.addView(noteInput, matchWrap());

        new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Save", (d, w) -> callback.onSaved(
                        nameInput.getText().toString().trim(),
                        noteInput.getText().toString().trim()
                ))
                .setNegativeButton("Cancel", null)
                .show();
    }

    public static void show(
            final Context context,
            final String fileName,
            final List<BookmarkRecord> records,
            final Listener listener
    ) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 8));

        final TextView headerView = new TextView(context);
        headerView.setTypeface(Typeface.MONOSPACE);
        headerView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        root.addView(headerView, matchWrap());

        final TextView emptyView = new TextView(context);
        emptyView.setText("No bookmarks saved for this file yet.");
        emptyView.setTextColor(0xFF8B949E);
        emptyView.setPadding(0, dp(context, 16), 0, dp(context, 16));
        root.addView(emptyView, matchWrap());

        final ListView listView = new ListView(context);
        listView.setFastScrollEnabled(true);
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 340)
        ));

        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Bookmarks")
                .setView(root)
                .setNegativeButton("Close", null)
                .create();

        final BookmarkAdapter[] holder = new BookmarkAdapter[1];
        final Runnable refresh = () -> {
            int count = records.size();
            headerView.setText(String.format(Locale.US, "%s • Saved bookmarks: %d", fileName, count));
            boolean hasItems = count > 0;
            emptyView.setVisibility(hasItems ? View.GONE : View.VISIBLE);
            listView.setVisibility(hasItems ? View.VISIBLE : View.GONE);
            if (holder[0] != null) holder[0].syncFrom(records);
        };

        holder[0] = new BookmarkAdapter(context, records, new BookmarkAdapter.RowAction() {
            @Override public void onJump(BookmarkRecord rec) {
                dialog.dismiss();
                listener.onJumpRequested(rec);
            }
            @Override public void onRename(BookmarkRecord rec) {
                showAddOrEditDialog(context, "Rename Bookmark", rec.offset, rec.name, rec.note,
                        (name, note) -> listener.onRenameRequested(rec, name, note, refresh));
            }
            @Override public void onDelete(BookmarkRecord rec) {
                listener.onDeleteRequested(rec, refresh);
            }
        });
        listView.setAdapter(holder[0]);
        refresh.run();
        dialog.show();
    }

    private static final class BookmarkAdapter extends BaseAdapter {
        interface RowAction {
            void onJump(BookmarkRecord rec);
            void onRename(BookmarkRecord rec);
            void onDelete(BookmarkRecord rec);
        }

        private final Context context;
        private final List<BookmarkRecord> items = new ArrayList<>();
        private final RowAction action;

        BookmarkAdapter(Context context, List<BookmarkRecord> source, RowAction action) {
            this.context = context;
            this.action = action;
            syncFrom(source);
        }

        void syncFrom(List<BookmarkRecord> source) {
            items.clear();
            items.addAll(source);
            notifyDataSetChanged();
        }

        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView info;
            Button renameBtn;
            Button delBtn;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                info = (TextView) row.getChildAt(0);
                renameBtn = (Button) row.getChildAt(1);
                delBtn = (Button) row.getChildAt(2);
            } else {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(context, 4), dp(context, 8), dp(context, 4), dp(context, 8));

                info = new TextView(context);
                info.setTypeface(Typeface.MONOSPACE);
                info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                info.setTextColor(0xFFE6EDF3);
                row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                renameBtn = makeRowBtn(context, "Rename", 0xFF30363D);
                delBtn = makeRowBtn(context, "Del", 0xFFB62324);
                LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dLp.leftMargin = dp(context, 6);
                row.addView(renameBtn);
                row.addView(delBtn, dLp);
            }
            final BookmarkRecord rec = items.get(pos);
            String text = rec.name + "\n" + String.format(Locale.US, "0x%08X", rec.offset);
            if (!rec.note.isEmpty()) text += "  •  " + rec.note;
            info.setText(text);
            info.setOnClickListener(v -> action.onJump(rec));
            renameBtn.setOnClickListener(v -> action.onRename(rec));
            delBtn.setOnClickListener(v -> action.onDelete(rec));
            return row;
        }
    }

    private static Button makeRowBtn(Context c, String label, int bg) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        b.setTextColor(0xFFFFFFFF);
        b.setBackgroundColor(bg);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(c, 8), dp(c, 5), dp(c, 8), dp(c, 5));
        return b;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int dp(Context c, int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }
}
