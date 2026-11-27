/*
The MIT License

Copyright (c) 2016-2026 kong <congcoi123@gmail.com>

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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.tenio.client.codec.MessagePackCodec;
import com.tenio.client.codec.PacketCodec;
import com.tenio.client.codec.PayloadTransform;
import com.tenio.client.codec.WireFormat;
import com.tenio.client.codec.ZeroCodec;
import com.tenio.client.codec.ZlibCompression;
import com.tenio.client.data.DataArray;
import com.tenio.client.data.DataMap;
import com.tenio.client.state.RecoveryState;
import com.tenio.client.state.ReplicatedStateView;
import com.tenio.client.util.DebugText;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import org.junit.Test;

public class CodecTest {
  @Test
  public void zeroPreservesEveryWireType() throws Exception {
    DataMap all =
        new DataMap()
            .put("null", null)
            .putBoolean("bool", true)
            .putByte("byte", (byte) -8)
            .putShort("short", (short) 42)
            .putInteger("int", 70000)
            .putLong("long", Long.MAX_VALUE)
            .putFloat("float", 1.25f)
            .putDouble("double", 2.5)
            .putString("utf8", "Grüße 世界")
            .put("bools", new boolean[] {true, false})
            .put("bytes", new byte[] {-1, 2})
            .put("shorts", new short[] {-4, 5})
            .put("ints", new int[] {1, 2})
            .put("longs", new long[] {Long.MAX_VALUE})
            .put("floats", new float[] {1.5f})
            .put("doubles", new double[] {3.25})
            .put("strings", new String[] {"a", "世界"})
            .put("array", new DataArray().add(Short.valueOf((short) 3)).add(null))
            .put("map", new DataMap().putString("key", "value"));
    ZeroCodec codec = new ZeroCodec(1024 * 1024);
    byte[] encoded = codec.encode(all);
    DataMap decoded = (DataMap) codec.decode(encoded);
    assertArrayEquals(encoded, codec.encode(decoded));
    assertEquals(Short.class, decoded.get("short").getClass());
    assertEquals(Long.MAX_VALUE, decoded.getLong("long"));
  }

  @Test
  public void messagePackCoversNumericBoundariesAndNestedPayloads() throws Exception {
    for (long n :
        new long[] {
          -33,
          -32,
          127,
          128,
          255,
          256,
          65535,
          65536,
          Integer.MIN_VALUE,
          Long.MIN_VALUE,
          Long.MAX_VALUE
        }) {
      MessagePackCodec codec = new MessagePackCodec(1024);
      DataMap result =
          (DataMap)
              codec.decode(
                  codec.encode(
                      new DataMap()
                          .putLong("n", n)
                          .put("array", new DataArray().add("hi").add(Boolean.TRUE))
                          .put("bin", new byte[] {1, 2})));
      assertEquals(n, result.getLong("n"));
      assertArrayEquals(new byte[] {1, 2}, (byte[]) result.get("bin"));
    }
  }

  @Test
  public void fragmentedUnsignedShortAndBigFramesDecode() throws Exception {
    final PacketCodec codec = new PacketCodec(200000);
    for (int length : new int[] {40000, 70000}) {
      byte[] bytes =
          codec.encode(
              new Message(new DataMap().put("bytes", new byte[length]), WireFormat.ZERO), true);
      InputStream fragmented =
          new FilterInputStream(new ByteArrayInputStream(bytes)) {
            public int read(byte[] b, int o, int n) throws IOException {
              return super.read(b, o, Math.min(n, 1));
            }
          };
      assertEquals(length, ((byte[]) codec.read(fragmented).getMap().get("bytes")).length);
    }
  }

  @Test
  public void coalescedFramesAndEofRemainSeparate() throws Exception {
    PacketCodec codec = new PacketCodec(1024);
    byte[] frame =
        codec.encode(new Message(new DataMap().putInteger("n", 1), WireFormat.ZERO), true);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    bytes.write(frame);
    bytes.write(frame);
    InputStream in = new ByteArrayInputStream(bytes.toByteArray());
    assertEquals(1, codec.read(in).getMap().getInteger("n"));
    assertEquals(1, codec.read(in).getMap().getInteger("n"));
    assertNull(codec.read(in));
  }

  @Test
  public void rejectsTruncationTrailingDataAndCycles() throws Exception {
    ZeroCodec codec = new ZeroCodec(1024);
    byte[] bytes = codec.encode(new DataMap().putString("x", "hello"));
    for (int length = 0; length < bytes.length; length++) {
      try {
        codec.decode(Arrays.copyOf(bytes, length));
        fail();
      } catch (IOException expected) {
      }
    }
    try {
      codec.decode(Arrays.copyOf(bytes, bytes.length + 1));
      fail();
    } catch (IOException expected) {
    }
    DataMap cycle = new DataMap();
    cycle.put("self", cycle);
    try {
      codec.encode(cycle);
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void rejectsMalformedLengthsHeadersAndWrongFormats() throws Exception {
    PacketCodec codec = new PacketCodec(1024);
    for (byte[] bytes :
        new byte[][] {
          {(byte) 128, 0, 0},
          {(byte) 192, 0, 32, 0, 0},
          {(byte) 130, 0, 1, 0},
          {(byte) 128, 0, 1, 18}
        }) {
      try {
        codec.read(new ByteArrayInputStream(bytes));
        fail();
      } catch (IOException expected) {
      }
    }
    try {
      new MessagePackCodec(1024).decode(new byte[] {(byte) 0x81, (byte) 0xa1, 120, (byte) 0xc1});
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void limitsDepthStringsOutputAndDecompression() throws Exception {
    DataMap nested = new DataMap();
    DataMap cursor = nested;
    for (int i = 0; i < 70; i++) {
      DataMap child = new DataMap();
      cursor.put("n", child);
      cursor = child;
    }
    try {
      new ZeroCodec(1024).encode(nested);
      fail();
    } catch (IOException expected) {
    }
    try {
      new ZeroCodec(1024).encode(new DataMap().put("big", new byte[2048]));
      fail();
    } catch (IOException expected) {
    }
    ZlibCompression zip = new ZlibCompression();
    byte[] compressed = zip.encode(new byte[100000], 1024);
    try {
      zip.decode(compressed, 100);
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void transformsRoundTripAndRequireMatchingDecoders() throws Exception {
    PayloadTransform xor =
        new PayloadTransform() {
          public byte[] encode(byte[] b, int max) {
            byte[] copy = b.clone();
            for (int i = 0; i < copy.length; i++) {
              copy[i] ^= 73;
            }
            return copy;
          }

          public byte[] decode(byte[] b, int max) {
            return encode(b, max);
          }
        };
    PacketCodec codec = new PacketCodec(1024, new ZlibCompression(), xor, 1);
    byte[] data =
        codec.encode(new Message(new DataMap().putString("x", "hello"), WireFormat.ZERO), true);
    assertEquals("hello", codec.read(new ByteArrayInputStream(data)).getMap().getString("x"));
    try {
      new PacketCodec(1024).read(new ByteArrayInputStream(data));
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void stateViewsRejectRevisionGapsAndDuplicateDeltas() {
    ReplicatedStateView view = new ReplicatedStateView();
    view.applySnapshot(5, new DataMap().putBoolean("ready", false));
    assertEquals(
        ReplicatedStateView.Result.APPLIED,
        view.applyDelta(6, new DataMap().putBoolean("ready", true), new String[0], false));
    assertEquals(
        ReplicatedStateView.Result.IGNORED,
        view.applyDelta(6, new DataMap(), new String[0], false));
    assertEquals(
        ReplicatedStateView.Result.SNAPSHOT_REQUIRED,
        view.applyDelta(8, new DataMap(), new String[0], false));
    assertTrue(view.getValues().getBoolean("ready"));
    view.applySnapshot(8, new DataMap());
    assertFalse(view.isSnapshotRequired());
  }

  @Test
  public void diagnosticsNeverPrintCredentialsAndRecoveryIsExplicit() {
    String text =
        DebugText.format(
            new DataMap()
                .putString("resume-token", "super-secret")
                .putString("password", "private")
                .putString("name", "demo"));
    assertFalse(text.contains("super-secret"));
    assertFalse(text.contains("private"));
    assertTrue(text.contains("demo"));
    RecoveryState state = new RecoveryState("demo", "token");
    assertFalse(state.toString().contains("token"));
    state.acknowledge(3);
    assertEquals(3, state.getAcknowledgedSequence());
  }
}
