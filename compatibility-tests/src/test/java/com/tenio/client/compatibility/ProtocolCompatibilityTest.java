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

package com.tenio.client.compatibility;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tenio.client.codec.MessagePackCodec;
import com.tenio.client.codec.ZeroCodec;
import com.tenio.client.data.DataArray;
import com.tenio.client.data.DataMap;
import com.tenio.common.data.DataType;
import com.tenio.common.data.DataUtility;
import com.tenio.common.data.msgpack.element.MsgPackMap;
import com.tenio.common.data.zero.ZeroMap;
import org.junit.jupiter.api.Test;

class ProtocolCompatibilityTest {
  @Test
  void sdkZeroDecodesInActualTenioCommon() throws Exception {
    var sdk =
        new DataMap()
            .putShort("op", (short) 42)
            .putString("text", "Grüße 世界")
            .putLong("long", Long.MAX_VALUE)
            .put("b", new boolean[] {true, false})
            .put("bytes", new byte[] {1, 2})
            .put("s", new short[] {3, 4})
            .put("i", new int[] {5, 6})
            .put("l", new long[] {7, 8})
            .put("f", new float[] {1.5f})
            .put("d", new double[] {2.5})
            .put("str", new String[] {"one", "two"})
            .put("map", new DataMap().putBoolean("ready", true))
            .put("array", new DataArray().add(null).add("hello"));
    var core =
        (ZeroMap)
            DataUtility.binariesToCollection(DataType.ZERO, new ZeroCodec(100000).encode(sdk));
    assertEquals((short) 42, core.getShort("op").shortValue());
    assertEquals(Long.MAX_VALUE, core.getLong("long"));
    var result = (DataMap) new ZeroCodec(100000).decode(core.toBinaries());
    assertEquals("Grüße 世界", result.getString("text"));
    assertArrayEquals(new int[] {5, 6}, (int[]) result.get("i"));
    assertEquals(2, result.getArray("array").size());
  }

  @Test
  void sdkMessagePackInteroperatesWithActualCoreSerializer() throws Exception {
    var sdk =
        new DataMap()
            .putShort("op", (short) 42)
            .putLong("n", Long.MIN_VALUE)
            .putString("text", "你好")
            .put("binary", new byte[] {9, 8})
            .put("map", new DataMap().putBoolean("ready", true))
            .put("array", new DataArray().add("one").add("two"));
    var core =
        (MsgPackMap)
            DataUtility.binariesToCollection(
                DataType.MSG_PACK, new MessagePackCodec(100000).encode(sdk));
    assertEquals(42, core.getInteger("op"));
    var result = (DataMap) new MessagePackCodec(100000).decode(core.toBinaries());
    assertEquals(Long.MIN_VALUE, result.getLong("n"));
    assertArrayEquals(new byte[] {9, 8}, (byte[]) result.get("binary"));
    assertTrue(result.getMap("map").getBoolean("ready"));
  }
}
