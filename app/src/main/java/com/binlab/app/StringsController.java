package com.binlab.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

import java.util.Locale;

public final class StringsController {

    public interface Host {
        void setBusy(boolean busy, String message);
        void updateBusyMessage(String message);
        void onJumpToOffset(long offset, long matchStart, int matchLen);
        void onBookmarkRequested(String defaultName, long offset, String note);
        void onToast(String message);
        boolean isFinished();
    }

    private static final int REQUEST_EXPORT_STRINGS = 1010;

    private final StringsExtractorEngine engine = new StringsExtractorEngine();
    private StringsScanResult lastResult;
    private String lastFileName = "binary";
    private int lastMinLength = 4;

    public void resetForNewFile() {
        lastResult = null;
    }

    public void openStrings(
            final Activity activity,
            final PagedFileReader reader,
            final String fileName,
            final Host host
    ) {
        if (reader == null) return;
        lastFileName = (fileName == null || fileName.isEmpty()) ? "binary" : fileName;
        if (lastResult != null && lastResult.outputFile.exists()) {
            showResults(activity, reader, host);
            return;
        }
        promptAndScan(activity, reader, host);
    }

    private void promptAndScan(final Activity activity, final PagedFileReader reader, final Host host) {
        StringsDialog.promptMinLength(activity, lastMinLength, minLen -> {
            lastMinLength = minLen;
            host.setBusy(true, "Scanning strings (min " + minLen + ")...");
            engine.scanAsync(activity, reader.getFile(), minLen, new StringsExtractorEngine.ScanCallback() {
                @Override public void onProgress(long bytesScanned, long totalBytes, int foundCount) {
                    if (host.isFinished()) return;
                    String msg = String.format(Locale.US, "Strings: %,d found (%s",
                            foundCount, HexLineFormatter.formatSize(bytesScanned));
                    if (totalBytes > 0) msg += " / " + HexLineFormatter.formatSize(totalBytes);
                    host.updateBusyMessage(msg + ")");
                }
                @Override public void onSuccess(StringsScanResult result) {
                    if (host.isFinished()) return;
                    host.setBusy(false, "");
                    lastResult = result;
                    showResults(activity, reader, host);
                }
                @Override public void onError(String message) {
                    if (!host.isFinished()) {
                        host.setBusy(false, "");
                        ErrorScreen.show(activity, "Strings Extractor Error", message);
                    }
                }
            });
        });
    }

    private void showResults(final Activity activity, final PagedFileReader reader, final Host host) {
        StringsDialog.show(activity, lastResult, new StringsDialog.Listener() {
            @Override public void onJumpRequested(ExtractedString item) {
                int hlLen = Math.min(Math.max(1, item.text.length()), 64);
                host.onJumpToOffset(item.offset, item.offset, hlLen);
            }
            @Override public void onBookmarkRequested(ExtractedString item) {
                String clean = item.text.length() > 40 ? item.text.substring(0, 40) : item.text;
                host.onBookmarkRequested(clean, item.offset, item.encoding + " string");
            }
            @Override public void onRescanRequested() {
                promptAndScan(activity, reader, host);
            }
            @Override public void onExportTxtRequested() {
                String safe = lastFileName.replaceAll("[^a-zA-Z0-9._-]", "_");
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TITLE, safe + "_strings.txt");
                activity.startActivityForResult(intent, REQUEST_EXPORT_STRINGS);
            }
        });
    }

    public boolean handleActivityResult(final Activity activity, int requestCode, Intent data, final Host host) {
        if (requestCode != REQUEST_EXPORT_STRINGS) return false;
        if (lastResult == null || !lastResult.outputFile.exists()) return true;
        Uri destUri = data.getData();
        host.setBusy(true, "Exporting all strings to .txt...");
        engine.exportTxtAsync(activity, lastResult.outputFile, destUri, lastResult.totalCount,
                new StringsExtractorEngine.ExportCallback() {
                    @Override public void onExported(int totalCount) {
                        if (!host.isFinished()) {
                            host.setBusy(false, "");
                            host.onToast(String.format(Locale.US, "Exported %,d strings to .txt.", totalCount));
                        }
                    }
                    @Override public void onError(String message) {
                        if (!host.isFinished()) {
                            host.setBusy(false, "");
                            ErrorScreen.show(activity, "Export Strings Error", message);
                        }
                    }
                });
        return true;
    }

    public void shutdown() {
        engine.shutdown();
    }
}
