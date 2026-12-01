package com.binlab.app;

import android.content.Context;

import java.io.File;

public final class SearchController {

    public interface Host {
        void onSearchBusy(boolean busy, String message);
        void onSearchMatch(long matchOffset, int matchLength);
        void onSearchMessage(String message);
        void onSearchError(String title, String message);
    }

    private final PagedFileSearcher searcher = new PagedFileSearcher();
    private String lastQuery = "";
    private boolean lastHexMode = true;
    private boolean lastIgnoreCase = false;
    private byte[] lastPattern;
    private long lastMatchOffset = -1L;

    public void reset() {
        searcher.cancelCurrent();
        lastPattern = null;
        lastMatchOffset = -1L;
    }

    public boolean hasActivePattern() {
        return lastPattern != null;
    }

    public void promptSearch(Context context, final File file, final PatchSession patchSession, final Host host) {
        HexDialogs.showSearchDialog(context, lastQuery, lastHexMode, lastIgnoreCase, (q, hexMode, ignoreCase) -> {
            byte[] pat = hexMode ? PagedFileSearcher.parseHexPattern(q) : PagedFileSearcher.parseTextPattern(q);
            if (pat == null) {
                host.onSearchError("Invalid Search Pattern",
                        hexMode ? "Enter valid hex bytes (e.g. 7F 45 4C 46)." : "Enter text to search.");
                return;
            }
            lastQuery = q;
            lastHexMode = hexMode;
            lastIgnoreCase = ignoreCase;
            lastPattern = pat;
            lastMatchOffset = -1L;
            runFrom(file, 0L, patchSession, host);
        });
    }

    public void findNext(Context context, File file, long fallbackOffset, PatchSession patchSession, Host host) {
        if (lastPattern == null) {
            promptSearch(context, file, patchSession, host);
            return;
        }
        long start = (lastMatchOffset >= 0) ? (lastMatchOffset + 1L) : fallbackOffset;
        runFrom(file, start, patchSession, host);
    }

    private void runFrom(File file, long startOffset, PatchSession patchSession, final Host host) {
        if (file == null || lastPattern == null) {
            return;
        }
        host.onSearchBusy(true, "Searching...");
        searcher.searchAsync(file, startOffset, lastPattern,
                !lastHexMode && lastIgnoreCase, patchSession.snapshotEdits(),
                new PagedFileSearcher.Callback() {
                    @Override
                    public void onProgress(long scanned, long total) {
                        host.onSearchBusy(true, "Searching: " + HexLineFormatter.formatSize(scanned)
                                + " / " + HexLineFormatter.formatSize(total));
                    }

                    @Override
                    public void onFound(long matchOffset, int matchLength) {
                        lastMatchOffset = matchOffset;
                        host.onSearchBusy(false, "");
                        host.onSearchMatch(matchOffset, matchLength);
                    }

                    @Override
                    public void onNotFound() {
                        host.onSearchBusy(false, "");
                        host.onSearchMessage("Pattern not found.");
                    }

                    @Override
                    public void onError(String message) {
                        host.onSearchBusy(false, "");
                        host.onSearchError("Search Error", message);
                    }
                });
    }

    public void shutdown() {
        searcher.shutdown();
    }
}
