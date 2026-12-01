package com.binlab.app;

import android.app.Activity;
import android.content.Intent;

public final class HexExtrasCoordinator {

    public interface Host {
        void setBusy(boolean busy, String message);
        void updateBusyMessage(String message);
        void onJumpToOffset(long offset, long matchStart, int matchLen);
        void onTableChanged(CharTable activeTable);
        void onToast(String message);
        boolean isFinished();
    }

    private final TblController tblController = new TblController();
    private final RelativeSearchController relSearchController = new RelativeSearchController();
    private final ValueInspectorController inspectorController = new ValueInspectorController();

    public void init(Activity activity, Host host) {
        tblController.init(activity, wrapTblHost(host));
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

    public boolean handleActivityResult(Activity activity, int requestCode, Intent data, Host host) {
        return tblController.handleActivityResult(activity, requestCode, data, wrapTblHost(host));
    }

    public void shutdown() {
        tblController.shutdown();
        relSearchController.shutdown();
    }

    private TblController.Host wrapTblHost(final Host host) {
        return new TblController.Host() {
            @Override public void setBusy(boolean busy, String message) { host.setBusy(busy, message); }
            @Override public void onTableChanged(CharTable activeTable) { host.onTableChanged(activeTable); }
            @Override public void onToast(String message) { host.onToast(message); }
            @Override public boolean isFinished() { return host.isFinished(); }
        };
    }
}
