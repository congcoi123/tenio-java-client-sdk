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
import static org.junit.Assert.fail;

import com.tenio.client.codec.MessagePackCodec;
import com.tenio.client.codec.ZeroCodec;
import com.tenio.client.data.DataMap;
import com.tenio.client.data.msgpack.element.MsgPackMap;
import com.tenio.client.data.zero.ZeroMap;
import com.tenio.client.data.zero.utility.ZeroUtility;
import java.io.IOException;
import java.util.Arrays;
import org.junit.Test;

/** Regression checks for the Java 7 source port and the SDK container adapters. */
public class CommonReuseTest {
  @Test
  public void sendsCommonZeroContainersWithoutIndependentSerialization() throws Exception {
    ZeroMap map = ZeroUtility.newZeroMap();
    map.putShort("op", (short) 42);
    map.putIntegerArray("values", Arrays.asList(1, 2, 3));
    map.putZeroArray("nested", ZeroUtility.newZeroArray().addString("hello").addNull());
    byte[] encoded = new ZeroCodec(4096).encode(map);
    assertArrayEquals(map.toBinaries(), encoded);
    DataMap decoded = (DataMap) new ZeroCodec(4096).decode(encoded);
    assertEquals(42, decoded.getShort("op"));
    assertArrayEquals(new int[] {1, 2, 3}, decoded.getIntegerArray("values"));
    assertEquals("hello", decoded.getArray("nested").get(0));
  }

  @Test
  public void sendsCommonMessagePackMapsAndNormalizesItsArrays() throws Exception {
    MsgPackMap map = MsgPackMap.newInstance();
    map.put("op", Short.valueOf((short) 42));
    map.put("bytes", new byte[] {1, 2, 3});
    map.put("values", new int[] {4, 5});
    byte[] encoded = new MessagePackCodec(4096).encode(map);
    assertArrayEquals(map.toBinaries(), encoded);
    DataMap decoded = (DataMap) new MessagePackCodec(4096).decode(encoded);
    assertEquals(42, decoded.getShort("op"));
    assertArrayEquals(new byte[] {1, 2, 3}, decoded.getByteArray("bytes"));
    assertEquals(2, decoded.getArray("values").size());
  }

  @Test
  public void readonlyZeroSnapshotRemainsDetachedOnJava7() {
    ZeroMap map = ZeroUtility.newZeroMap();
    byte[] bytes = {1, 2};
    map.putByteArray("bytes", bytes);
    map.putString("name", "before");
    com.tenio.client.data.zero.ReadonlyZeroMap snapshot = map.getReadonlyZeroMap();
    map.putString("name", "after");
    bytes[0] = 9;
    assertEquals("before", snapshot.getString("name"));
    assertArrayEquals(new byte[] {1, 2}, snapshot.getByteArray("bytes"));
    snapshot.getByteArray("bytes")[0] = 8;
    assertArrayEquals(new byte[] {1, 2}, snapshot.getByteArray("bytes"));
  }

  @Test
  public void preservesCommonStringBoundsAndRejectsNativeCycles() throws Exception {
    ZeroMap map = ZeroUtility.newZeroMap();
    char[] text = new char[32768];
    Arrays.fill(text, 'x');
    map.putString("text", new String(text));
    try {
      new ZeroCodec(100000).encode(map);
      fail();
    } catch (IOException expected) {
    }
    map = ZeroUtility.newZeroMap();
    map.putZeroMap("self", map);
    try {
      new ZeroCodec(100000).encode(map);
      fail();
    } catch (IOException expected) {
    }
    MsgPackMap msgpack = MsgPackMap.newInstance();
    msgpack.put("self", msgpack);
    try {
      new MessagePackCodec(100000).encode(msgpack);
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void boundsMessagePackValueTreesBeforeLibraryAllocation() throws Exception {
    byte[] deep = new byte[10003];
    deep[0] = (byte) 0x81;
    deep[1] = (byte) 0xa1;
    deep[2] = 'x';
    Arrays.fill(deep, 3, deep.length - 1, (byte) 0x91);
    deep[deep.length - 1] = (byte) 0xc0;
    try {
      new MessagePackCodec(20000).decode(deep);
      fail();
    } catch (IOException expected) {
    }
    byte[] huge = {(byte) 0x81, (byte) 0xa1, 'x', (byte) 0xdd, 127, -1, -1, -1};
    try {
      new MessagePackCodec(4096).decode(huge);
      fail();
    } catch (IOException expected) {
    }
    MsgPackMap map = MsgPackMap.newInstance();
    map.put("data", new byte[8192]);
    try {
      new MessagePackCodec(64).encode(map);
      fail();
    } catch (IOException expected) {
    }
  }

  @Test
  public void acceptsNativeContainersInUdpEnvelopesWithoutLoggingSecrets() throws Exception {
    ZeroMap nativeMap = ZeroUtility.newZeroMap().putString("token", "private-value");
    DataMap envelope = new DataMap().putInteger("u", 7).put("d", nativeMap);
    DataMap decoded = (DataMap) new ZeroCodec(4096).decode(new ZeroCodec(4096).encode(envelope));
    assertEquals("private-value", decoded.getMap("d").getString("token"));
    org.junit.Assert.assertFalse(
        com.tenio.client.util.DebugText.format(nativeMap).contains("private-value"));
    org.junit.Assert.assertFalse(
        com.tenio.client.util.DebugText.format(envelope).contains("private-value"));
  }
}
