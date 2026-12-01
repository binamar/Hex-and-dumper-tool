package com.binlab.app;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.UUID;

public final class BookmarkRecord {

    public final String id;
    public final String name;
    public final long offset;
    public final String note;

    public BookmarkRecord(String id, String name, long offset, String note) {
        this.id = (id == null || id.isEmpty()) ? UUID.randomUUID().toString() : id;
        String cleanName = (name == null) ? "" : name.trim();
        this.name = cleanName.isEmpty() ? String.format("Offset_0x%X", offset) : cleanName;
        this.offset = offset;
        this.note = (note == null) ? "" : note.trim();
    }

    public BookmarkRecord renamed(String newName, String newNote) {
        return new BookmarkRecord(this.id, newName, this.offset, newNote);
    }

    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("name", name);
        obj.put("offset", offset);
        obj.put("note", note);
        return obj;
    }

    public static BookmarkRecord fromJson(JSONObject obj) throws JSONException {
        String id = obj.optString("id", UUID.randomUUID().toString());
        String name = obj.optString("name", "");
        long offset = obj.getLong("offset");
        String note = obj.optString("note", "");
        return new BookmarkRecord(id, name, offset, note);
    }
}
