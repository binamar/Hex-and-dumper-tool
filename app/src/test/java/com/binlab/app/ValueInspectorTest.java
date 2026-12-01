package com.binlab.app;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.*;

public class ValueInspectorTest {

    @Test
    public void inspectsAllTypesLittleAndBigEndian() {
        // 8 bytes: int64 LE = 0x0807060504030201L; first 4 bytes LE float ~ 1.0f = 0x3F800000 -> [00, 00, 80, 3F]
        byte[] floatOneAndTwo = new byte[]{
                0x00, 0x00, (byte) 0x80, 0x3F, // 1.0f LE
                0x41, 0x42, 0x43, 0x44         // 'A','B','C','D'
        };
        ValueInspector.Report r4 = ValueInspector.inspect(floatOneAndTwo, 4, null);
        assertEquals(4, r4.byteCount);
        assertEquals("0", r4.int8Signed);
        assertEquals("0", r4.int16LeSigned);
        assertEquals(String.valueOf(0x3F800000), r4.int32LeSigned);
        assertEquals(String.valueOf(0x0000803F), r4.int32BeSigned);
        assertEquals("1.0", r4.float32Le);
        assertEquals("(need 8 bytes)", r4.int64LeSigned);
        assertEquals("(need 8 bytes)", r4.float64Be);

        byte[] dblOne = new byte[]{0x00, 0x00, 0x00, 0x00, 0x00, 0x00, (byte) 0xF0, 0x3F}; // 1.0d LE
        ValueInspector.Report r8 = ValueInspector.inspect(dblOne, 8, null);
        assertEquals("1.0", r8.float64Le);

        byte[] negSigned = new byte[]{(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF,
                (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF};
        ValueInspector.Report rNeg = ValueInspector.inspect(negSigned, 8, null);
        assertEquals("-1", rNeg.int8Signed);
        assertEquals("255", rNeg.int8Unsigned);
        assertEquals("-1", rNeg.int16LeSigned);
        assertEquals("65535", rNeg.int16BeUnsigned);
        assertEquals("-1", rNeg.int32LeSigned);
        assertEquals("4294967295", rNeg.int32BeUnsigned);
        assertEquals("-1", rNeg.int64LeSigned);
        assertEquals("18446744073709551615", rNeg.int64BeUnsigned);

        CharTable tbl = new CharTable("t", "test", Collections.singletonList(new TblEntry(0x41, "Z", true)));
        ValueInspector.Report rTbl = ValueInspector.inspect(new byte[]{0x41, 0x42}, 2, tbl);
        assertEquals("AB", rTbl.asciiText);
        assertEquals("ZB", rTbl.tableText);
    }
}
