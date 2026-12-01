package com.binlab.app;

import org.junit.Test;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class BookmarkStoreTest {

    @Test
    public void bookmarkKeyIncludesFileNameAndSize() {
        File dir = new File("/tmp/binlab_bm_test");
        File f1 = BookmarkStore.resolveStoreFile(dir, "libil2cpp.so", 1024L);
        File f2 = BookmarkStore.resolveStoreFile(dir, "libil2cpp.so", 2048L);
        File f3 = BookmarkStore.resolveStoreFile(dir, "other.so", 1024L);

        assertNotEquals(f1.getName(), f2.getName());
        assertNotEquals(f1.getName(), f3.getName());
        assertEquals("bookmarks", f1.getParentFile().getName());
    }

    @Test
    public void bookmarkRecordRenamePreservesIdAndOffset() {
        BookmarkRecord orig = new BookmarkRecord("bm-1", "CheckGold", 0x1234L, "coin check");
        BookmarkRecord renamed = orig.renamed("BypassGold", "return true");

        assertEquals("bm-1", renamed.id);
        assertEquals(0x1234L, renamed.offset);
        assertEquals("BypassGold", renamed.name);
        assertEquals("return true", renamed.note);
    }
}
