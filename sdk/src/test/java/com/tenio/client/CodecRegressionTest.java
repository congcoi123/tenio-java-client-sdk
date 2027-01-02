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
import static org.junit.Assert.fail;

import com.tenio.client.codec.MessagePackCodec;
import com.tenio.client.codec.PacketCodec;
import com.tenio.client.codec.WireFormat;
import com.tenio.client.codec.ZeroCodec;
import com.tenio.client.codec.ZlibCompression;
import com.tenio.client.data.DataMap;
import com.tenio.client.data.msgpack.MsgPackUtility;
import com.tenio.client.data.msgpack.element.MsgPackMap;
import com.tenio.client.data.zero.utility.ZeroUtility;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.junit.Test;

/**
 * Regression coverage for malformed wire input, byte limits and numeric conversions.
 *
 * @since 1.0.1
 */
public class CodecRegressionTest {

    /**
     * Creates an independent JUnit regression fixture.
     */
    public CodecRegressionTest() {
    }

    /**
     * Small configured payload bound used to test rejection while encoding.
     */
    private static final int SMALL_PAYLOAD_BYTES = 64;
    /**
     * Maximum payload for representative encoded fixtures.
     */
    private static final int TEST_PAYLOAD_BYTES = 1024;

    /**
     * Rejects duplicate map keys rather than silently accepting ambiguous payloads.
     */
    @Test
    public void duplicateKeysRejected() {
        expectInvalidZero(new byte[]{18, 0, 2, 0, 1, 'k', 0, 0, 1, 'k', 0});
        expectInvalidMessagePack(new byte[]{(byte) 0x82, (byte) 0xa1, 'k', 1, (byte) 0xa1, 'k', 2});
        expectInvalidMessagePack(new byte[]{(byte) 0x81, (byte) 0xa1, 'n', (byte) 0x82,
                (byte) 0xa1, 'k', 1, (byte) 0xa1, 'k', 2});
    }

    /**
     * Rejects malformed Unicode keys and values in both formats.
     *
     * @throws IOException if packet encoding or decoding fails outside the expected rejection
     */
    @Test
    public void malformedUnicodeRejected() throws IOException {
        expectInvalidZero(new byte[]{18, 0, 1, 0, 1, (byte) 0xff, 0});
        expectInvalidZero(new byte[]{18, 0, 1, 0, 1, 'k', 8, 0, 1, (byte) 0xff});
        expectInvalidMessagePack(new byte[]{(byte) 0x81, (byte) 0xa1, (byte) 0xff, 1});
        expectInvalidMessagePack(new byte[]{(byte) 0x81, (byte) 0xa1, 'k', (byte) 0xa1, (byte) 0xff});
        String invalid = new String(new char[]{(char) 0xd800});
        for (WireFormat format : WireFormat.values()) {
            try {
                new PacketCodec(TEST_PAYLOAD_BYTES).encode(
                        new Message(new DataMap().putString("k", invalid), format), false);
                fail("Malformed Unicode encoded");
            } catch (IOException expected) {
                assertTrue(expected.getCause() instanceof RuntimeException);
            }
        }
    }

    /**
     * Rejects a payload larger than the configured Zero or MessagePack output limit.
     */
    @Test
    public void lowerPacketBoundEnforced() {
        DataMap payload = new DataMap().putByteArray("bytes", new byte[SMALL_PAYLOAD_BYTES]);
        try {
            new ZeroCodec(SMALL_PAYLOAD_BYTES).encode(payload);
            fail("Zero encoded beyond the configured bound");
        } catch (IOException expected) {
            assertTrue(expected.getCause() instanceof RuntimeException);
        }
        try {
            new MessagePackCodec(SMALL_PAYLOAD_BYTES).encode(payload);
            fail("MessagePack encoded beyond the configured bound");
        } catch (IOException expected) {
            assertTrue(expected.getCause() instanceof RuntimeException);
        }
    }

    /**
     * Preserves signed integer width normalization and rejects narrowing overflow.
     */
    @Test
    public void nativeMessagePackIntegerRanges() {
        MsgPackMap input = MsgPackMap.newInstance();
        input.putInteger("small", 42);
        input.putLong("large", (long) Integer.MAX_VALUE + 1);
        input.putDouble("whole", 3.0);
        input.putDouble("fraction", 3.5);
        input.putIntegerArray("ints", new int[]{127, 128});
        input.putLongArray("longs", new long[]{1, (long) Integer.MAX_VALUE + 1});
        MsgPackMap decoded = MsgPackUtility.deserialize(MsgPackUtility.serialize(input));
        assertEquals(Integer.class, decoded.get("small").getClass());
        assertEquals(Long.class, decoded.get("large").getClass());
        assertEquals(3L, decoded.getLong("whole"));
        try {
            decoded.getInteger("large");
            fail("Narrowed a large integer");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("range"));
        }
        try {
            decoded.getLong("fraction");
            fail("Truncated fractional value");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("integral"));
        }
        try {
            decoded.getByteArray("ints");
            fail("Truncated a byte array");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("range"));
        }
        try {
            decoded.getIntegerArray("longs");
            fail("Truncated a long array");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("range"));
        }
        expectInvalidMessagePack(new byte[]{(byte) 0x81, (byte) 0xa1, 'v', (byte) 0xcf,
                (byte) 0x80, 0, 0, 0, 0, 0, 0, 0});
    }

    /**
     * Confirms exact framed and unprefixed messages, including decoded byte accounting after compression.
     *
     * @throws IOException if packet encoding or decoding fails outside the expected rejection
     */
    @Test
    public void packetFramingAndTransformRoundTrip() throws IOException {
        PacketCodec packet = new PacketCodec(TEST_PAYLOAD_BYTES, new ZlibCompression(), null, 1);
        DataMap data = new DataMap().putByteArray("bytes", new byte[SMALL_PAYLOAD_BYTES]);
        for (WireFormat format : WireFormat.values()) {
            byte[] stream = packet.encode(new Message(data, format), true);
            byte[] datagram = packet.encode(new Message(data, format), false);
            Message decodedStream = packet.read(new ByteArrayInputStream(stream));
            Message decodedDatagram = packet.decodeDatagram(datagram, datagram.length);
            assertArrayEquals(data.getByteArray("bytes"), decodedStream.getMap().getByteArray("bytes"));
            assertArrayEquals(data.getByteArray("bytes"), decodedDatagram.getMap().getByteArray("bytes"));
            assertEquals(format, decodedStream.getWireFormat());
            assertEquals(decodedStream.getDecodedPayloadBytes(), decodedDatagram.getDecodedPayloadBytes());
            assertTrue(decodedStream.getDecodedPayloadBytes() > datagram.length);
        }
    }

    private void expectInvalidZero(byte[] payload) {
        try {
            ZeroUtility.binariesToCollection(payload);
            fail("Accepted invalid Zero payload");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage() != null);
        }
    }

    private void expectInvalidMessagePack(byte[] payload) {
        try {
            MsgPackUtility.deserialize(payload);
            fail("Accepted invalid MessagePack payload");
        } catch (RuntimeException expected) {
            assertTrue(expected.getMessage() != null || expected.getCause() != null);
        }
    }
}
