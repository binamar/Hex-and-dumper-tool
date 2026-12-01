package com.binlab.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;

import java.io.File;

public final class ToolsController {

    public interface Host {
        void setBusy(boolean busy, String message);
        void onJumpToOffset(long offset, long matchStart, int matchLen);
        void onPatchApplied();
        void onToast(String message);
        boolean isFinished();
    }

    private final Elf64Parser elfParser = new Elf64Parser();
    private final MetadataDumper metadataDumper = new MetadataDumper();
    private final UnityFsParser unityFsParser = new UnityFsParser();
    private final UnityFsExtractor unityFsExtractor = new UnityFsExtractor();

    private Elf64Info cachedElfInfo;
    private String cachedElfError;
    private boolean elfParsedForFile = false;
    private File pendingExportDumpFile;
    private UnityFsArchive pendingBundleArchive;
    private UnityFsNode pendingExtractNode;

    public void resetForNewFile() {
        cachedElfInfo = null;
        cachedElfError = null;
        elfParsedForFile = false;
        pendingBundleArchive = null;
        pendingExtractNode = null;
    }

    public void openElfArm64(
            final Activity activity,
            final PagedFileReader reader,
            final PatchSession patchSession,
            final long topOffset,
            final Host host
    ) {
        if (reader == null) return;
        if (elfParsedForFile) {
            showElfDialog(activity, reader, patchSession, topOffset, host);
            return;
        }
        host.setBusy(true, "Parsing ELF64 headers...");
        elfParser.parseAsync(reader.getFile(), new Elf64Parser.Callback() {
            @Override public void onSuccess(Elf64Info info) {
                if (host.isFinished()) return;
                elfParsedForFile = true;
                cachedElfInfo = info;
                cachedElfError = null;
                host.setBusy(false, "");
                showElfDialog(activity, reader, patchSession, topOffset, host);
            }
            @Override public void onError(String message) {
                if (host.isFinished()) return;
                elfParsedForFile = true;
                cachedElfInfo = null;
                cachedElfError = message;
                host.setBusy(false, "");
                showElfDialog(activity, reader, patchSession, topOffset, host);
            }
        });
    }

    private void showElfDialog(
            Activity activity,
            PagedFileReader reader,
            PatchSession patchSession,
            long topOffset,
            final Host host
    ) {
        ElfArm64Dialog.show(activity, reader, patchSession, cachedElfInfo, cachedElfError,
                topOffset, new ElfArm64Dialog.Host() {
                    @Override public void onJumpToFileOffset(long fileOffset) {
                        host.onJumpToOffset(fileOffset, fileOffset, 1);
                    }
                    @Override public void onPatchApplied(long fileOffset, int length, String label) {
                        host.onJumpToOffset(fileOffset, fileOffset, length);
                        host.onPatchApplied();
                    }
                });
    }

    public void openMetadataDumper(
            final Activity activity,
            final PagedFileReader reader,
            final String displayName,
            final int exportRequestCode,
            final Host host
    ) {
        if (reader == null) return;
        host.setBusy(true, "Reading IL2CPP metadata...");
        metadataDumper.dumpAsync(activity, reader.getFile(), displayName, new MetadataDumper.Callback() {
            @Override public void onProgress(String status) {
                if (!host.isFinished()) host.setBusy(true, status);
            }
            @Override public void onSuccess(MetadataDumper.DumpSummary summary) {
                if (host.isFinished()) return;
                host.setBusy(false, "");
                MetadataViewerDialog.show(activity, summary, s -> {
                    pendingExportDumpFile = s.dumpFile;
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("text/plain");
                    intent.putExtra(Intent.EXTRA_TITLE, s.dumpFile.getName());
                    activity.startActivityForResult(intent, exportRequestCode);
                });
            }
            @Override public void onError(String message) {
                if (host.isFinished()) return;
                host.setBusy(false, "");
                new AlertDialog.Builder(activity)
                        .setTitle("Metadata Reader")
                        .setMessage(message)
                        .setPositiveButton("OK", null)
                        .show();
            }
        });
    }

    public void exportDumpToUri(Activity activity, Uri destUri, final Host host) {
        if (pendingExportDumpFile == null) return;
        host.setBusy(true, "Exporting dump .txt...");
        metadataDumper.exportDumpAsync(activity, pendingExportDumpFile, destUri, new MetadataDumper.ExportCallback() {
            @Override public void onSuccess() {
                if (!host.isFinished()) { host.setBusy(false, ""); host.onToast("Dump exported."); }
            }
            @Override public void onError(String msg) {
                if (!host.isFinished()) { host.setBusy(false, ""); host.onToast(msg); }
            }
        });
    }

    public void openUnityFsInspector(
            final Activity activity,
            final PagedFileReader reader,
            final int extractRequestCode,
            final Host host
    ) {
        if (reader == null) return;
        host.setBusy(true, "Parsing UnityFS bundle...");
        unityFsParser.parseAsync(reader.getFile(), new UnityFsParser.Callback() {
            @Override public void onSuccess(UnityFsArchive archive) {
                if (host.isFinished()) return;
                host.setBusy(false, "");
                UnityFsDialog.show(activity, archive, node -> {
                    pendingBundleArchive = archive;
                    pendingExtractNode = node;
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    intent.putExtra(Intent.EXTRA_TITLE, node.fileNameOnly());
                    activity.startActivityForResult(intent, extractRequestCode);
                });
            }
            @Override public void onError(String message) {
                if (host.isFinished()) return;
                host.setBusy(false, "");
                new AlertDialog.Builder(activity)
                        .setTitle("UnityFS Inspector")
                        .setMessage(message)
                        .setPositiveButton("OK", null)
                        .show();
            }
        });
    }

    public void extractBundleNodeToUri(Activity activity, PagedFileReader reader, Uri destUri, final Host host) {
        if (reader == null || pendingBundleArchive == null || pendingExtractNode == null) return;
        host.setBusy(true, "Extracting " + pendingExtractNode.fileNameOnly() + "...");
        unityFsExtractor.extractNodeAsync(activity, reader.getFile(), pendingBundleArchive,
                pendingExtractNode, destUri, new UnityFsExtractor.Callback() {
                    @Override public void onProgress(String status) {
                        if (!host.isFinished()) host.setBusy(true, status);
                    }
                    @Override public void onSuccess(String fileName, long size) {
                        if (!host.isFinished()) {
                            host.setBusy(false, "");
                            host.onToast("Extracted " + fileName + " (" + HexLineFormatter.formatSize(size) + ")");
                        }
                    }
                    @Override public void onError(String message) {
                        if (!host.isFinished()) { host.setBusy(false, ""); host.onToast(message); }
                    }
                });
    }

    public void shutdown() {
        elfParser.shutdown();
        metadataDumper.shutdown();
        unityFsParser.shutdown();
        unityFsExtractor.shutdown();
    }
}
