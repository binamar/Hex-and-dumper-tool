package com.binlab.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class TblController {

    public interface Host {
        void setBusy(boolean busy, String message);
        void onTableChanged(CharTable activeTable);
        void onToast(String message);
        boolean isFinished();
    }

    private static final int REQUEST_IMPORT_TBL = 1011;
    private static final int REQUEST_EXPORT_TBL = 1012;

    private final TblStore store = new TblStore();
    private final List<CharTable> tables = new ArrayList<>();
    private String activeTableId = null;
    private TblDialog.Handle openDialogHandle;

    public void init(final Context context, final Host host) {
        store.loadLibraryAsync(context, new TblStore.LoadCallback() {
            @Override public void onLoaded(TblStore.Library lib) {
                if (host.isFinished()) return;
                tables.clear();
                tables.addAll(lib.tables);
                activeTableId = lib.activeTableId;
                host.onTableChanged(getActiveTable());
            }
            @Override public void onError(String message) {
                if (!host.isFinished() && context instanceof Activity) {
                    ErrorScreen.show(context, "Load Tables Error", message);
                }
            }
        });
    }

    public CharTable getActiveTable() {
        if (activeTableId == null) return null;
        for (CharTable t : tables) {
            if (t.id.equals(activeTableId)) return t;
        }
        return null;
    }

    public void assignByteCharacter(final Activity activity, final int byteValue, final Host host) {
        CharTable cur = getActiveTable();
        String existing = null;
        if (cur != null) {
            for (TblEntry e : cur.getEntries()) {
                if (e.byteValue == (byteValue & 0xFF)) { existing = e.mappedText; break; }
            }
        }
        TblDialog.promptAssignChar(activity, byteValue, existing, mapped -> {
            CharTable target = ensureActiveTable();
            target.setEntry(byteValue, mapped, true);
            persistAndNotify(activity, host);
            host.onToast(String.format(Locale.US, "Mapped 0x%02X -> '%s'", byteValue & 0xFF, mapped));
        });
    }

    public void applyGeneratedMappings(
            final Context context, String tableName, Map<Integer, Character> mappings, final Host host
    ) {
        CharTable tbl = new CharTable(null, tableName, null);
        for (Map.Entry<Integer, Character> e : mappings.entrySet()) {
            tbl.setEntry(e.getKey(), String.valueOf(e.getValue()), true);
        }
        tables.add(tbl);
        activeTableId = tbl.id;
        persistAndNotify(context, host);
    }

    public void openTables(final Activity activity, final Host host) {
        openDialogHandle = TblDialog.show(activity, getActiveTable(), new TblDialog.Listener() {
            @Override public void onSwitchTable() { showSwitchDialog(activity, host); }
            @Override public void onNewTable() { promptNewTable(activity, host); }
            @Override public void onDeleteActiveTable() { deleteActiveTable(activity, host); }
            @Override public void onImportTbl() {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                activity.startActivityForResult(i, REQUEST_IMPORT_TBL);
            }
            @Override public void onExportTbl() {
                CharTable active = getActiveTable();
                if (active == null) return;
                String safe = active.name.replaceAll("[^a-zA-Z0-9._-]", "_");
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("text/plain").putExtra(Intent.EXTRA_TITLE, safe + ".tbl");
                activity.startActivityForResult(i, REQUEST_EXPORT_TBL);
            }
            @Override public void onApplyPreset(TblPresets.Preset preset) {
                CharTable tbl = TblPresets.create(preset);
                tables.add(tbl);
                activeTableId = tbl.id;
                persistAndNotify(activity, host);
                host.onToast("Activated preset: " + tbl.name);
            }
            @Override public void onAddOrEditEntry(int editIndex, String hexKey, String mappedText) {
                CharTable active = ensureActiveTable();
                if (editIndex >= 0) active.replaceEntryAt(editIndex, new TblEntry(hexKey, mappedText, true));
                else active.setEntry(hexKey, mappedText, true);
                persistAndNotify(activity, host);
            }
            @Override public void onToggleEntry(int index) {
                CharTable active = getActiveTable();
                if (active == null) return;
                active.toggleEntry(index);
                persistAndNotify(activity, host);
            }
            @Override public void onDeleteEntry(int index) {
                CharTable active = getActiveTable();
                if (active == null) return;
                active.removeEntryAt(index);
                persistAndNotify(activity, host);
            }
        });
    }

    public boolean handleActivityResult(final Activity activity, int requestCode, Intent data, final Host host) {
        if (requestCode == REQUEST_IMPORT_TBL) {
            importTblFromUri(activity, data.getData(), host);
            return true;
        }
        if (requestCode == REQUEST_EXPORT_TBL) {
            exportTblToUri(activity, data.getData(), host);
            return true;
        }
        return false;
    }

    private void importTblFromUri(final Activity activity, Uri uri, final Host host) {
        host.setBusy(true, "Importing .tbl...");
        store.importTblAsync(activity, uri, new TblStore.ImportCallback() {
            @Override public void onImported(List<TblEntry> entries) {
                if (host.isFinished()) return;
                host.setBusy(false, "");
                CharTable tbl = new CharTable(null, "Imported_" + (tables.size() + 1), entries);
                tables.add(tbl);
                activeTableId = tbl.id;
                persistAndNotify(activity, host);
                host.onToast("Imported " + entries.size() + " .tbl entries.");
            }
            @Override public void onError(String message) {
                if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Import .tbl Error", message); }
            }
        });
    }

    private void exportTblToUri(final Activity activity, Uri uri, final Host host) {
        CharTable active = getActiveTable();
        if (active == null) return;
        host.setBusy(true, "Exporting .tbl...");
        store.exportTblAsync(activity, uri, active.toTblFormat(), new TblStore.OpCallback() {
            @Override public void onDone() {
                if (!host.isFinished()) { host.setBusy(false, ""); host.onToast("Exported " + active.name + ".tbl"); }
            }
            @Override public void onError(String message) {
                if (!host.isFinished()) { host.setBusy(false, ""); ErrorScreen.show(activity, "Export .tbl Error", message); }
            }
        });
    }

    private void showSwitchDialog(final Activity activity, final Host host) {
        String[] labels = new String[tables.size() + 1];
        labels[0] = "Standard ASCII (Default)" + (activeTableId == null ? "  [Active]" : "");
        for (int i = 0; i < tables.size(); i++) {
            CharTable t = tables.get(i);
            labels[i + 1] = t.name + " (" + t.size() + ")" + (t.id.equals(activeTableId) ? "  [Active]" : "");
        }
        new AlertDialog.Builder(activity).setTitle("Select Character Table")
                .setItems(labels, (d, which) -> {
                    activeTableId = (which == 0) ? null : tables.get(which - 1).id;
                    persistAndNotify(activity, host);
                }).setNegativeButton("Cancel", null).show();
    }

    private void promptNewTable(final Activity activity, final Host host) {
        final EditText input = new EditText(activity);
        input.setHint("Table name (e.g. ShiftJIS_Custom)");
        input.setSingleLine(true);
        LinearLayout box = new LinearLayout(activity);
        box.setPadding(36, 20, 36, 8);
        box.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(activity).setTitle("New Character Table").setView(box)
                .setPositiveButton("Create", (d, w) -> {
                    String n = input.getText().toString().trim();
                    CharTable tbl = new CharTable(null, n.isEmpty() ? "Table_" + (tables.size() + 1) : n, null);
                    tables.add(tbl);
                    activeTableId = tbl.id;
                    persistAndNotify(activity, host);
                }).setNegativeButton("Cancel", null).show();
    }

    private void deleteActiveTable(final Activity activity, final Host host) {
        CharTable active = getActiveTable();
        if (active == null) return;
        new AlertDialog.Builder(activity).setTitle("Delete Table")
                .setMessage("Delete saved table \"" + active.name + "\"?")
                .setPositiveButton("Delete", (d, w) -> {
                    tables.remove(active);
                    activeTableId = tables.isEmpty() ? null : tables.get(0).id;
                    persistAndNotify(activity, host);
                }).setNegativeButton("Cancel", null).show();
    }

    private CharTable ensureActiveTable() {
        CharTable cur = getActiveTable();
        if (cur != null) return cur;
        if (!tables.isEmpty()) {
            activeTableId = tables.get(0).id;
            return tables.get(0);
        }
        CharTable created = new CharTable(null, "Custom Table 1", null);
        tables.add(created);
        activeTableId = created.id;
        return created;
    }

    private void persistAndNotify(final Context context, final Host host) {
        CharTable active = getActiveTable();
        if (openDialogHandle != null) openDialogHandle.refresh(active);
        host.onTableChanged(active);
        store.saveLibraryAsync(context, activeTableId, new ArrayList<>(tables), new TblStore.OpCallback() {
            @Override public void onDone() {}
            @Override public void onError(String message) {
                if (!host.isFinished() && context instanceof Activity) {
                    ErrorScreen.show(context, "Save Table Error", message);
                }
            }
        });
    }

    public void shutdown() {
        store.shutdown();
    }
}
