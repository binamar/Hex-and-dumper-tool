package com.binlab.app;

import android.app.Activity;
import android.content.Context;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class BookmarkController {

    public interface Host {
        void onJumpToOffset(long offset, long matchStart, int matchLen);
        void onBookmarksChanged();
        void onToast(String message);
        boolean isFinished();
    }

    private final BookmarkStore store = new BookmarkStore();
    private final List<BookmarkRecord> records = new ArrayList<>();
    private String currentFileName = "";
    private long currentFileSize = -1L;

    public void loadForFile(final Activity activity, final String fileName, final long fileSize, final Host host) {
        records.clear();
        currentFileName = fileName;
        currentFileSize = fileSize;
        store.loadAsync(activity, fileName, fileSize, new BookmarkStore.LoadCallback() {
            @Override public void onLoaded(List<BookmarkRecord> loaded) {
                if (host.isFinished() || !fileName.equals(currentFileName) || fileSize != currentFileSize) return;
                records.clear();
                records.addAll(loaded);
                host.onBookmarksChanged();
            }
            @Override public void onError(String message) {
                if (!host.isFinished()) ErrorScreen.show(activity, "Bookmarks Load Error", message);
            }
        });
    }

    public int getCount() {
        return records.size();
    }

    public void promptAddBookmark(
            final Activity activity,
            String suggestedName,
            final long offset,
            String suggestedNote,
            final Host host
    ) {
        if (currentFileSize < 0) return;
        String fallback = (suggestedName != null && !suggestedName.trim().isEmpty())
                ? suggestedName.trim()
                : String.format(Locale.US, "Offset_0x%X", offset);
        BookmarksDialog.showAddOrEditDialog(activity, "Bookmark This Offset", offset, fallback, suggestedNote,
                (name, note) -> {
                    records.add(new BookmarkRecord(null, name, offset, note));
                    persist(activity, host);
                    host.onBookmarksChanged();
                    host.onToast(String.format(Locale.US, "Bookmarked 0x%X", offset));
                });
    }

    public void openBookmarks(final Activity activity, final PagedFileReader reader, final Host host) {
        if (reader == null) return;
        BookmarksDialog.show(activity, currentFileName, records, new BookmarksDialog.Listener() {
            @Override public void onJumpRequested(BookmarkRecord record) {
                host.onJumpToOffset(record.offset, record.offset, 1);
            }
            @Override public void onRenameRequested(BookmarkRecord record, String newName, String newNote, Runnable onUpdated) {
                replaceRecord(record.renamed(newName, newNote));
                persist(activity, host);
                onUpdated.run();
                host.onBookmarksChanged();
                host.onToast("Bookmark renamed.");
            }
            @Override public void onDeleteRequested(BookmarkRecord record, Runnable onUpdated) {
                removeById(record.id);
                persist(activity, host);
                onUpdated.run();
                host.onBookmarksChanged();
                host.onToast("Bookmark deleted.");
            }
        });
    }

    private void replaceRecord(BookmarkRecord updated) {
        for (int i = 0; i < records.size(); i++) {
            if (records.get(i).id.equals(updated.id)) {
                records.set(i, updated);
                return;
            }
        }
    }

    private void removeById(String id) {
        for (int i = 0; i < records.size(); i++) {
            if (records.get(i).id.equals(id)) {
                records.remove(i);
                return;
            }
        }
    }

    private void persist(final Context context, final Host host) {
        store.saveAsync(context, currentFileName, currentFileSize, new ArrayList<>(records),
                new BookmarkStore.SaveCallback() {
                    @Override public void onSaved() {}
                    @Override public void onError(String message) {
                        if (!host.isFinished() && context instanceof Activity) {
                            ErrorScreen.show(context, "Save Bookmarks Error", message);
                        }
                    }
                });
    }

    public void shutdown() {
        store.shutdown();
    }
}
