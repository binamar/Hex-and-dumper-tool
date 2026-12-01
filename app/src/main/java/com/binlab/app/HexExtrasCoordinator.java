package com.binlab.app;

import android.app.Activity;
import android.content.Intent;

public final class HexExtrasCoordinator {

    public interface Host {
        void setBusy(boolean busy, String message);
        void updateBusyMessage(String message);
        void onJumpToOffset(long offset, long matchStart, int matchLen);
        void onTableChanged(CharTable activeTable);
        void onPatchApplied(long offset, byte[] oldBytes, byte[] newBytes, String note);
        void onToast(String message);
        boolean isFinished();
    }

    private final TblController tblController = new TblController();
    private final RelativeSearchController relSearchController = new RelativeSearchController();
    private final ValueInspectorController inspectorController = new ValueInspectorController();
    private final ScriptController scriptController = new ScriptController();
    private final RomToolsController romToolsController = new RomToolsController();

    public void init(Activity activity, Host host) {
        tblController.init(activity, wrapTblHost(host));
    }

    public void resetForNewFile() {
        scriptController.resetForNewFile();
        romToolsController.resetForNewFile();
    }

    public CharTable getActiveTable() {
        return tblController.getActiveTable();
    }

    public void openTables(Activity activity, Host host) {
        tblController.openTables(activity, wrapTblHost(host));
    }

    public void assignByteCharacter(Activity activity, int byteValue, Host host) {
        tblController.assignByteCharacter(activity, byteValue, wrapTblHost(host));
    }

    public void openRelativeSearch(Activity activity, PagedFileReader reader, PatchSession patchSession, Host host) {
        relSearchController.open(activity, reader, patchSession, tblController, wrapTblHost(host), host);
    }

    public void openInspector(Activity activity, PagedFileReader reader, PatchSession patchSession, long offset, Host host) {
        inspectorController.open(activity, reader, patchSession, offset, 4, tblController.getActiveTable(), host);
    }

    public void openScriptEditor(Activity activity, PagedFileReader reader, String fileName, PatchSession patchSession, Host host) {
        scriptController.open(activity, reader, fileName, patchSession, tblController.getActiveTable(), host,
                (off, text, tags, term) -> romToolsController.openPointerFinderForString(
                        activity, reader, fileName, patchSession, tblController.getActiveTable(), off, text, tags, term, host));
    }

    public void openRomTools(Activity activity, PagedFileReader reader, String fileName, PatchSession patchSession, long offset, Host host) {
        romToolsController.openMenu(activity, reader, fileName, patchSession, tblController.getActiveTable(), offset, host);
    }

    public boolean handleActivityResult(Activity activity, int requestCode, Intent data, Host host) {
        return tblController.handleActivityResult(activity, requestCode, data, wrapTblHost(host))
                || scriptController.handleActivityResult(activity, requestCode, data, host)
                || romToolsController.handleActivityResult(activity, requestCode, data, host);
    }

    public void shutdown() {
        tblController.shutdown();
        relSearchController.shutdown();
        scriptController.shutdown();
        romToolsController.shutdown();
    }

    private TblController.Host wrapTblHost(final Host host) {
        return new TblController.Host() {
            @Override public void setBusy(boolean busy, String message) { host.setBusy(busy, message); }
            @Override public void onTableChanged(CharTable activeTable) {
                scriptController.onTableUpdated(activeTable);
                host.onTableChanged(activeTable);
            }
            @Override public void onToast(String message) { host.onToast(message); }
            @Override public boolean isFinished() { return host.isFinished(); }
        };
    }
}
