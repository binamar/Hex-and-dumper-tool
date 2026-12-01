package com.binlab.app;

import android.app.Activity;

import java.util.Locale;
import java.util.Map;

public final class RelativeSearchController {

    private final RelativeSearchEngine engine = new RelativeSearchEngine();
    private String lastWord = "";

    public void open(
            final Activity activity,
            final PagedFileReader reader,
            final PatchSession patchSession,
            final TblController tblController,
            final TblController.Host tblHost,
            final HexExtrasCoordinator.Host host
    ) {
        if (reader == null) return;
        RelativeSearchDialog.promptWord(activity, lastWord, word -> {
            if (word == null || word.length() < 2) {
                ErrorScreen.show(activity, "Invalid Word", "Enter at least 2 characters for relative search.");
                return;
            }
            lastWord = word;
            host.setBusy(true, "Relative search: \"" + word + "\"...");
            engine.searchAsync(reader.getFile(), word, patchSession.snapshotEdits(), new RelativeSearchEngine.Callback() {
                @Override public void onProgress(long scanned, long total, int count) {
                    if (!host.isFinished()) {
                        host.updateBusyMessage(String.format(Locale.US, "Relative search (%d): %s / %s",
                                count, HexLineFormatter.formatSize(scanned), HexLineFormatter.formatSize(total)));
                    }
                }
                @Override public void onComplete(RelativeSearchEngine.Result result) {
                    if (host.isFinished()) return;
                    host.setBusy(false, "");
                    showResults(activity, reader, patchSession, tblController, tblHost, host, result);
                }
                @Override public void onError(String message) {
                    if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Relative Search Error", message); }
                }
            });
        });
    }

    private void showResults(
            final Activity activity,
            final PagedFileReader reader,
            final PatchSession patchSession,
            final TblController tblController,
            final TblController.Host tblHost,
            final HexExtrasCoordinator.Host host,
            final RelativeSearchEngine.Result result
    ) {
        RelativeSearchDialog.showResults(activity, result, new RelativeSearchDialog.ResultListener() {
            @Override public void onJumpToMatch(RelativeMatch match) {
                host.onJumpToOffset(match.offset, match.offset, match.matchedBytes.length);
            }
            @Override public void onBuildTableFromMatch(RelativeMatch match) {
                Map<Integer, Character> map = RelativeSearchEngine.buildTableFromMatch(result.word, match.matchedBytes);
                tblController.applyGeneratedMappings(activity, "Rel_" + result.word, map, tblHost);
                host.onToast(String.format(Locale.US, "Built table from 0x%X (%d entries)", match.offset, map.size()));
            }
            @Override public void onNewSearch() {
                open(activity, reader, patchSession, tblController, tblHost, host);
            }
        });
    }

    public void shutdown() {
        engine.shutdown();
    }
}
