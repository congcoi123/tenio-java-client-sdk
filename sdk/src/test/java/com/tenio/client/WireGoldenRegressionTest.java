/*
The MIT License

Copyright (c) 2016-2027 kong <congcoi123@gmail.com>

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
THE SOFTWARE.
*/

package com.tenio.client;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.tenio.client.data.DataType;
import com.tenio.client.data.DataUtility;
import com.tenio.client.data.msgpack.element.MsgPackMap;
import com.tenio.client.data.zero.ZeroMap;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Locale;
import org.junit.Test;

/**
 * Independent wire fixtures captured from the unchanged Common and SDK packages before this audit.
 * Rebuilding both serializers together cannot silently change these previously accepted bytes.
 *
 * @since 1.0.1
 */
public class WireGoldenRegressionTest {

    /**
     * Unicode string encoded by both historical artifacts.
     */
    private static final String TEXT = "Shrine 雪 狐";
    /**
     * Wide integer requiring signed 64-bit representation.
     */
    private static final long WIDE = 4294967296L;
    /**
     * Binary bytes deliberately containing signed and unsigned boundaries.
     */
    private static final byte[] BYTES = new byte[]{0, 1, -1, 127, -128};
    /**
     * SHA-256 of the historical 124-byte Zero payload.
     */
    private static final String ZERO_SHA256 = "bb495f13c3205f2765c49dfa51976610fba77435b575c5fda5384455b19b1001";
    /**
     * SHA-256 of the historical 101-byte MessagePack payload.
     */
    private static final String MESSAGE_PACK_SHA256 =
                "5300183f5dd0b06ea10ed283149769da7fb75b931510d6ad98f9deefc2697ea2";

    /**
     * Creates an independent fixed-wire regression fixture.
     */
    public WireGoldenRegressionTest() {
    }

    /**
     * Reads the frozen historical Zero payload and independently constructs identical encoded bytes.
     *
     * @throws Exception if the fixture cannot be read or its hash cannot be computed
     */
    @Test
    public void historicalZeroWireBytes() throws Exception {
        byte[] golden = readGolden("zero.bin", ZERO_SHA256);
        ZeroMap decoded = (ZeroMap) DataUtility.binariesToCollection(DataType.ZERO, golden);
        assertEquals(TEXT, decoded.getString("text"));
        assertTrue(decoded.getBoolean("flag"));
        assertEquals(Integer.MIN_VALUE, decoded.getInteger("min").intValue());
        assertEquals(Integer.MAX_VALUE, decoded.getInteger("max").intValue());
        assertEquals(WIDE, decoded.getLong("wide").longValue());
        assertEquals(1.25, decoded.getDouble("real"), 0.0);
        assertArrayEquals(BYTES, decoded.getByteArray("bytes"));
        assertEquals(17, decoded.getZeroMap("nested").getInteger("value").intValue());
        ZeroMap constructed = DataUtility.newZeroMap().putString("text", TEXT).putBoolean("flag", true)
                .putInteger("min", Integer.MIN_VALUE).putInteger("max", Integer.MAX_VALUE)
                .putLong("wide", WIDE).putDouble("real", 1.25).putByteArray("bytes", BYTES)
                .putZeroMap("nested", DataUtility.newZeroMap().putInteger("value", 17));
        assertArrayEquals(golden, constructed.toBinaries());
    }

    /**
     * Reads the frozen historical MessagePack payload and independently constructs identical encoded bytes.
     *
     * @throws Exception if the fixture cannot be read or its hash cannot be computed
     */
    @Test
    public void historicalMessagePackWireBytes() throws Exception {
        byte[] golden = readGolden("msgpack.bin", MESSAGE_PACK_SHA256);
        MsgPackMap decoded = (MsgPackMap) DataUtility.binariesToCollection(DataType.MSG_PACK, golden);
        assertEquals(TEXT, decoded.getString("text"));
        assertTrue(decoded.getBoolean("flag"));
        assertEquals(Integer.MIN_VALUE, decoded.getInteger("min"));
        assertEquals(Integer.MAX_VALUE, decoded.getInteger("max"));
        assertEquals(WIDE, decoded.getLong("wide"));
        assertEquals(1.25, decoded.getDouble("real"), 0.0);
        assertArrayEquals(BYTES, decoded.getByteArray("bytes"));
        assertEquals(17, decoded.getMsgPackMap("nested").getInteger("value"));
        MsgPackMap constructed = DataUtility.newMsgMap().putString("text", TEXT).putBoolean("flag", true)
                .putInteger("min", Integer.MIN_VALUE).putInteger("max", Integer.MAX_VALUE)
                .putLong("wide", WIDE).putDouble("real", 1.25).putByteArray("bytes", BYTES)
                .putMsgPackMap("nested", DataUtility.newMsgMap().putInteger("value", 17));
        assertArrayEquals(golden, constructed.toBinaries());
    }

    private static byte[] readGolden(String filename, String expectedSha) throws Exception {
        try (InputStream input = WireGoldenRegressionTest.class.getResourceAsStream("/wire-golden/" + filename);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            if (input == null) {
                throw new IOException("Missing frozen wire fixture: " + filename);
            }
            byte[] buffer = new byte[256];
            int count;
            while ((count = input.read(buffer)) != -1) {
                bytes.write(buffer, 0, count);
            }
            byte[] result = bytes.toByteArray();
            StringBuilder hex = new StringBuilder();
            for (byte value : MessageDigest.getInstance("SHA-256").digest(result)) {
                hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            }
            assertEquals(expectedSha, hex.toString());
            return result;
        }
    }
}
