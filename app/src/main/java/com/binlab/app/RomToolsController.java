package com.binlab.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class RomToolsController {

    private static final int REQUEST_SAVE_CHECKSUM_ROM = 1018;
    private static final int REQUEST_EXPORT_IPS = 1019;
    private static final int REQUEST_IMPORT_IPS = 1020;
    private static final int REQUEST_SAVE_IPS_ROM = 1021;

    private final RomPointerEngine pointerEngine = new RomPointerEngine();
    private final RomFreeSpaceEngine freeSpaceEngine = new RomFreeSpaceEngine();
    private final RomChecksumFixer checksumFixer = new RomChecksumFixer();
    private final IpsPatchEngine ipsEngine = new IpsPatchEngine();
    private final RomPatchApplier patchApplier = new RomPatchApplier();

    private RomPointerEngine.SearchResult lastPointerResult;
    private RomChecksumFixer.ChecksumReport pendingChecksumReport;
    private IpsPatchEngine.IpsSummary pendingIpsSummary;

    private PagedFileReader activeReader;
    private PatchSession activePatchSession;
    private CharTable activeTable;
    private String activeFileName = "rom.bin";
    private String moveStringPrefill = "";
    private List<ScriptTag> moveTags = Collections.emptyList();
    private int moveTerminatorByte = 0xFF;

    public void resetForNewFile() {
        pointerEngine.cancelCurrent(); freeSpaceEngine.cancelCurrent();
        lastPointerResult = null; pendingChecksumReport = null; pendingIpsSummary = null;
        moveStringPrefill = ""; moveTags = Collections.emptyList(); moveTerminatorByte = 0xFF;
    }

    public void openMenu(Activity activity, PagedFileReader reader, String fileName,
                         PatchSession patchSession, CharTable table, long currentOffset, HexExtrasCoordinator.Host host) {
        if (reader == null || reader.getFileSize() <= 0) return;
        syncContext(reader, fileName, patchSession, table);
        String[] items = {"Pointer Finder (C1)", "Free Space Finder (C2)", "Tile Viewer & Editor (C3)",
                "Header Checksum Fixer (C4)", "IPS Export / Import (C5)"};
        new AlertDialog.Builder(activity).setTitle("ROM Tools").setItems(items, (d, which) -> {
            if (which == 0) openPointerFinder(activity, currentOffset, host);
            else if (which == 1) openFreeSpaceFinder(activity, host);
            else if (which == 2) openTileViewer(activity, currentOffset, host);
            else if (which == 3) openChecksumFixer(activity, host);
            else if (which == 4) openIpsMenu(activity, host);
        }).setNegativeButton("Close", null).show();
    }

    public void openPointerFinderForString(Activity activity, PagedFileReader reader, String fileName,
            PatchSession patchSession, CharTable table, long targetOffset, String text,
            List<ScriptTag> tags, int termByte, HexExtrasCoordinator.Host host) {
        if (reader == null || reader.getFileSize() <= 0) return;
        syncContext(reader, fileName, patchSession, table);
        this.moveStringPrefill = (text != null) ? text : "";
        this.moveTags = (tags != null) ? new ArrayList<>(tags) : Collections.emptyList();
        this.moveTerminatorByte = termByte & 0xFF;
        openPointerFinder(activity, targetOffset, host);
    }

    private void syncContext(PagedFileReader r, String name, PatchSession ps, CharTable tbl) {
        this.activeReader = r; this.activePatchSession = ps; this.activeTable = tbl;
        this.activeFileName = (name == null || name.isEmpty()) ? "rom.bin" : name;
    }

    private void openPointerFinder(Activity activity, long defaultOffset, HexExtrasCoordinator.Host host) {
        RomPointerDialog.showFinderPrompt(activity, defaultOffset, buildPointerListener(activity, host));
    }

    private RomPointerDialog.SearchListener buildPointerListener(final Activity activity, final HexExtrasCoordinator.Host host) {
        return new RomPointerDialog.SearchListener() {
            @Override public void onFindPointers(long targetOffset, long baseAddress, int widthBytes, boolean bigEndian) {
                host.setBusy(true, "Scanning for pointers...");
                pointerEngine.findPointersAsync(activeReader.getFile(), targetOffset, baseAddress, widthBytes, bigEndian,
                        activePatchSession.snapshotEdits(), new RomPointerEngine.Callback() {
                            @Override public void onProgress(long s, long t, int count) {
                                if (!host.isFinished()) host.updateBusyMessage(String.format(Locale.US,
                                        "Pointers (%d): %s / %s", count, HexLineFormatter.formatSize(s), HexLineFormatter.formatSize(t)));
                            }
                            @Override public void onComplete(RomPointerEngine.SearchResult res) {
                                if (host.isFinished()) return;
                                host.setBusy(false, "");
                                lastPointerResult = res;
                                RomPointerDialog.showResults(activity, res, buildPointerListener(activity, host));
                            }
                            @Override public void onError(String msg) {
                                if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Pointer Finder Error", msg); }
                            }
                        });
            }
            @Override public void onJumpToOffset(long off, int len) { host.onJumpToOffset(off, off, len); }
            @Override public void onApplyRepoint(RomPointerEngine.SearchResult res, long newTarget, byte[] newPtrBytes) {
                Map<Long, byte[]> writes = new TreeMap<>();
                for (Long off : res.pointerOffsets) writes.put(off, newPtrBytes);
                applyBatchRanges(activity, writes, "Repoint pointers", host, () -> {
                    lastPointerResult = new RomPointerEngine.SearchResult(newTarget, res.baseAddress, res.widthBytes,
                            res.bigEndian, newPtrBytes, res.pointerOffsets, res.truncated);
                    host.onToast("Updated " + res.pointerOffsets.size() + " pointers.");
                });
            }
            @Override public void onOpenFreeSpaceToMove() { openFreeSpaceFinder(activity, host); }
        };
    }

    private void openFreeSpaceFinder(final Activity activity, final HexExtrasCoordinator.Host host) {
        RomFreeSpaceDialog.showScanPrompt(activity, new RomFreeSpaceDialog.Listener() {
            @Override public void onScanFreeSpace(int fillByte, int minSize) {
                host.setBusy(true, "Scanning free space...");
                freeSpaceEngine.scanAsync(activeReader.getFile(), fillByte, minSize, activePatchSession.snapshotEdits(),
                        new RomFreeSpaceEngine.Callback() {
                            @Override public void onProgress(long s, long t, int count) {
                                if (!host.isFinished()) host.updateBusyMessage(String.format(Locale.US,
                                        "Free Space (%d): %s / %s", count, HexLineFormatter.formatSize(s), HexLineFormatter.formatSize(t)));
                            }
                            @Override public void onComplete(RomFreeSpaceEngine.ScanResult result) {
                                if (host.isFinished()) return;
                                host.setBusy(false, "");
                                RomFreeSpaceDialog.showResults(activity, result, moveStringPrefill, activeTable,
                                        moveTags, moveTerminatorByte, lastPointerResult, buildFreeListener(activity, host));
                            }
                            @Override public void onError(String msg) {
                                if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Free Space Error", msg); }
                            }
                        });
            }
            @Override public void onJumpToOffset(long offset, int len) {}
            @Override public void onMoveStringConfirmed(RomFreeSpaceEngine.FreeRun r, String t, byte[] b, boolean rp, RomPointerEngine.SearchResult p) {}
        });
    }

    private RomFreeSpaceDialog.Listener buildFreeListener(final Activity activity, final HexExtrasCoordinator.Host host) {
        return new RomFreeSpaceDialog.Listener() {
            @Override public void onScanFreeSpace(int fillByte, int minSize) {}
            @Override public void onJumpToOffset(long offset, int len) { host.onJumpToOffset(offset, offset, len); }
            @Override public void onMoveStringConfirmed(RomFreeSpaceEngine.FreeRun run, String txt, byte[] encoded,
                                                      boolean alsoRepoint, RomPointerEngine.SearchResult ptrCtx) {
                Map<Long, byte[]> writes = new TreeMap<>();
                writes.put(run.offset, encoded);
                if (alsoRepoint && ptrCtx != null && !ptrCtx.pointerOffsets.isEmpty()) {
                    byte[] newPtr = RomPointerEngine.encodePointer(run.offset, ptrCtx.baseAddress, ptrCtx.widthBytes, ptrCtx.bigEndian);
                    for (Long po : ptrCtx.pointerOffsets) writes.put(po, newPtr);
                }
                applyBatchRanges(activity, writes, "Move string to free space", host,
                        () -> host.onToast("Moved string to 0x" + Long.toHexString(run.offset).toUpperCase(Locale.US)));
            }
        };
    }

    private void openTileViewer(final Activity activity, long offset, final HexExtrasCoordinator.Host host) {
        RomTileViewerDialog.show(activity, activeReader, activePatchSession, offset, new RomTileViewerDialog.Host() {
            @Override public void onJumpToOffset(long off) { host.onJumpToOffset(off, off, 32); }
            @Override public void onApplyTileBytes(long off, byte[] tileBytes, Runnable onApplied) {
                Map<Long, byte[]> w = Collections.singletonMap(off, tileBytes);
                applyBatchRanges(activity, w, "Tile pixel edit", host, () -> {
                    host.onToast("Tile patch applied.");
                    if (onApplied != null) onApplied.run();
                });
            }
        });
    }

    private void openChecksumFixer(final Activity activity, final HexExtrasCoordinator.Host host) {
        host.setBusy(true, "Inspecting ROM header...");
        checksumFixer.analyzeAsync(activeReader.getFile(), activePatchSession.snapshotEdits(), new RomChecksumFixer.AnalyzeCallback() {
            @Override public void onAnalyzed(RomChecksumFixer.ChecksumReport rep) {
                if (host.isFinished()) return;
                host.setBusy(false, "");
                RomChecksumDialog.show(activity, rep, new RomChecksumDialog.Listener() {
                    @Override public void onApplyToSession(RomChecksumFixer.ChecksumReport r) {
                        patchApplier.applyBatchRanges(activity, activeReader.getFile(), activePatchSession,
                                RomPatchApplier.toRangeMap(r.checksumPatches), "Fix ROM checksum", host,
                                () -> host.onToast("Updated header checksum in session."));
                    }
                    @Override public void onSaveFixedCopy(RomChecksumFixer.ChecksumReport r) {
                        pendingChecksumReport = r;
                        launchCreate(activity, suffixedName("_fixed"), "*/*", REQUEST_SAVE_CHECKSUM_ROM);
                    }
                });
            }
            @Override public void onError(String msg) {
                if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Checksum Error", msg); }
            }
        });
    }

    private void openIpsMenu(final Activity activity, final HexExtrasCoordinator.Host host) {
        RomIpsDialog.showMenu(activity, activePatchSession.getDirtyByteCount(), buildIpsListener(activity, host));
    }

    private RomIpsDialog.Listener buildIpsListener(final Activity activity, final HexExtrasCoordinator.Host host) {
        return new RomIpsDialog.Listener() {
            @Override public void onExportIps() { launchCreate(activity, safeName() + ".ips", "application/octet-stream", REQUEST_EXPORT_IPS); }
            @Override public void onImportIps() {
                activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_IMPORT_IPS);
            }
            @Override public void onApplyIpsToNewFile(IpsPatchEngine.IpsSummary s) {
                pendingIpsSummary = s;
                launchCreate(activity, suffixedName("_ips"), "*/*", REQUEST_SAVE_IPS_ROM);
            }
            @Override public void onApplyIpsToSession(IpsPatchEngine.IpsSummary s) {
                try {
                    NavigableMap<Long, Byte> map = ipsEngine.buildSessionEditsFromIps(s, activeReader.getFileSize());
                    patchApplier.applyBatchRanges(activity, activeReader.getFile(), activePatchSession,
                            RomPatchApplier.toRangeMap(map), "Apply IPS patch", host,
                            () -> host.onToast("Loaded IPS (" + s.records.size() + " records) to session."));
                } catch (Exception e) { ErrorScreen.show(activity, "IPS Session Error", e.getMessage()); }
            }
        };
    }

    public boolean handleActivityResult(Activity activity, int requestCode, Intent data, HexExtrasCoordinator.Host host) {
        Uri uri = data.getData();
        if (uri == null || activeReader == null) return false;
        if (requestCode == REQUEST_SAVE_CHECKSUM_ROM && pendingChecksumReport != null) {
            NavigableMap<Long, Byte> merged = activePatchSession.snapshotEdits();
            merged.putAll(pendingChecksumReport.checksumPatches);
            pendingChecksumReport = null;
            host.setBusy(true, "Saving fixed ROM copy...");
            checksumFixer.writeFixedCopyAsync(activity, activeReader.getFile(), uri, merged, new RomChecksumFixer.WriteCallback() {
                @Override public void onWritten(long total) { if (!host.isFinished()) { host.setBusy(false, ""); host.onToast("Saved NEW ROM (" + HexLineFormatter.formatSize(total) + ")"); } }
                @Override public void onError(String msg) { if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Save ROM Error", msg); } }
            });
            return true;
        }
        if (requestCode == REQUEST_EXPORT_IPS) {
            host.setBusy(true, "Exporting IPS...");
            ipsEngine.exportIpsAsync(activity, uri, activeReader.getFile(), activePatchSession.snapshotEdits(), new IpsPatchEngine.ExportCallback() {
                @Override public void onExported(int recs, long b) { if (!host.isFinished()) { host.setBusy(false, ""); host.onToast("Exported " + recs + " IPS records."); } }
                @Override public void onError(String msg) { if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "IPS Export Error", msg); } }
            });
            return true;
        }
        if (requestCode == REQUEST_IMPORT_IPS) {
            host.setBusy(true, "Reading IPS patch...");
            ipsEngine.parseIpsAsync(activity, uri, new IpsPatchEngine.ParseCallback() {
                @Override public void onParsed(IpsPatchEngine.IpsSummary summary) {
                    if (host.isFinished()) return;
                    host.setBusy(false, "");
                    RomIpsDialog.showApplyPreview(activity, summary, activeReader.getFileSize(), buildIpsListener(activity, host));
                }
                @Override public void onError(String msg) { if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "IPS Import Error", msg); } }
            });
            return true;
        }
        if (requestCode == REQUEST_SAVE_IPS_ROM && pendingIpsSummary != null) {
            IpsPatchEngine.IpsSummary ips = pendingIpsSummary; pendingIpsSummary = null;
            host.setBusy(true, "Applying IPS to new file...");
            ipsEngine.applyIpsToNewFileAsync(activity, activeReader.getFile(), uri, ips, new IpsPatchEngine.ApplyCallback() {
                @Override public void onApplied(long outBytes) { if (!host.isFinished()) { host.setBusy(false, ""); host.onToast("Patched NEW file (" + HexLineFormatter.formatSize(outBytes) + ")"); } }
                @Override public void onError(String msg) { if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Apply IPS Error", msg); } }
            });
            return true;
        }
        return false;
    }

    private void applyBatchRanges(Activity a, Map<Long, byte[]> ranges, String note, HexExtrasCoordinator.Host h, Runnable onDone) {
        patchApplier.applyBatchRanges(a, activeReader.getFile(), activePatchSession, ranges, note, h, onDone);
    }

    private String safeName() { return activeFileName.replaceAll("[^a-zA-Z0-9._-]", "_"); }
    private String suffixedName(String suffix) {
        int dot = activeFileName.lastIndexOf('.');
        return (dot > 0) ? activeFileName.substring(0, dot) + suffix + activeFileName.substring(dot) : activeFileName + suffix;
    }
    private static void launchCreate(Activity a, String title, String mime, int rc) {
        a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, title), rc);
    }

    public void shutdown() {
        pointerEngine.shutdown(); freeSpaceEngine.shutdown();
        checksumFixer.shutdown(); ipsEngine.shutdown(); patchApplier.shutdown();
    }
}
