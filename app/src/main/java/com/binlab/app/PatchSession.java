package com.binlab.app;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class PatchSession {

    private final TreeMap<Long, Byte> pendingEdits = new TreeMap<>();
    private final Deque<ByteEdit> undoStack = new ArrayDeque<>();

    public void setByte(long offset, byte originalFileByte, byte newValue) {
        Byte existing = pendingEdits.get(offset);
        boolean wasEdited = (existing != null);
        byte prev = wasEdited ? existing : originalFileByte;
        if (prev == newValue) {
            return;
        }
        undoStack.push(new ByteEdit(offset, prev, wasEdited, newValue));
        if (newValue == originalFileByte) {
            pendingEdits.remove(offset);
        } else {
            pendingEdits.put(offset, newValue);
        }
    }

    public void setByteWithoutUndo(long offset, byte originalFileByte, byte targetValue) {
        if (targetValue == originalFileByte) {
            pendingEdits.remove(offset);
        } else {
            pendingEdits.put(offset, targetValue);
        }
    }

    public ByteEdit undo() {
        if (undoStack.isEmpty()) {
            return null;
        }
        ByteEdit edit = undoStack.pop();
        if (edit.wasPreviouslyEdited) {
            pendingEdits.put(edit.offset, edit.previousValue);
        } else {
            pendingEdits.remove(edit.offset);
        }
        return edit;
    }

    public Byte getEditedByte(long offset) {
        return pendingEdits.get(offset);
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public int getUndoCount() {
        return undoStack.size();
    }

    public int getDirtyByteCount() {
        return pendingEdits.size();
    }

    public NavigableMap<Long, Byte> snapshotEdits() {
        return new TreeMap<>(pendingEdits);
    }

    public static void applyToBuffer(
            NavigableMap<Long, Byte> edits,
            long bufferFileOffset,
            byte[] buffer,
            int length
    ) {
        if (edits == null || edits.isEmpty() || length <= 0) {
            return;
        }
        NavigableMap<Long, Byte> sub = edits.subMap(
                bufferFileOffset,
                true,
                bufferFileOffset + length,
                false
        );
        for (Map.Entry<Long, Byte> entry : sub.entrySet()) {
            int idx = (int) (entry.getKey() - bufferFileOffset);
            if (idx >= 0 && idx < length) {
                buffer[idx] = entry.getValue();
            }
        }
    }

    public void clear() {
        pendingEdits.clear();
        undoStack.clear();
    }
}
