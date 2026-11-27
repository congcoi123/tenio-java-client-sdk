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

package com.tenio.client.codec;

import com.tenio.client.data.DataArray;
import com.tenio.client.data.DataMap;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Array;
import java.util.IdentityHashMap;

/** Independent Java 7 implementation of TenIO Zero wire types 0–18. */
public final class ZeroCodec implements MessageCodec {
  private final int limit;

  /**
   * Creates a bounded codec preserving TenIO Zero scalar and array type identifiers.
   *
   * @param maximumBytes maximum accepted output/payload size in bytes
   */
  public ZeroCodec(int maximumBytes) {
    if (maximumBytes < 3) {
      throw new IllegalArgumentException("maximumBytes");
    }
    limit = maximumBytes;
  }

  /**
   * Serializes a DataMap or DataArray using the exact Zero scalar and typed-array tags. Identity
   * cycles, oversized short lengths and payload overflow are rejected.
   *
   * @param data application payload; use DataMap, or DataArray with the Zero format
   * @return independent Zero payload bytes
   * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
   */
  public byte[] encode(Object data) throws IOException {
    CodecSupport.require(
        data instanceof DataMap || data instanceof DataArray, "Expected map or array");
    CodecSupport.Output bytes = new CodecSupport.Output(limit);
    DataOutputStream out = new DataOutputStream(bytes);
    write(data, out, 0, new IdentityHashMap<Object, Boolean>());
    return bytes.bytes.toByteArray();
  }

  /**
   * Decodes a complete Zero map/array with strict bounds and UTF-8 validation; primitive numeric
   * widths and typed arrays are retained.
   *
   * @param bytes encoded bytes to read or write
   * @return a decoded DataMap or DataArray
   * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
   */
  public Object decode(byte[] bytes) throws IOException {
    CodecSupport.require(
        bytes != null && bytes.length > 0 && bytes.length <= limit, "Invalid payload length");
    DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
    Object value = read(in, 0);
    CodecSupport.require(
        (value instanceof DataMap || value instanceof DataArray) && in.available() == 0,
        "Invalid root or trailing data");
    return value;
  }

  private void length(DataOutputStream out, int n) throws IOException {
    CodecSupport.require(n >= 0 && n <= 32767, "Zero short length exceeded");
    out.writeShort(n);
  }

  private void string(DataOutputStream out, String s) throws IOException {
    CodecSupport.require(s != null, "Null typed string");
    byte[] bytes = s.getBytes(CodecSupport.UTF8);
    length(out, bytes.length);
    out.write(bytes);
  }

  private String string(DataInputStream in) throws IOException {
    return CodecSupport.utf8(CodecSupport.bytes(in, in.readShort(), limit));
  }

  private void write(
      Object v, DataOutputStream out, int depth, IdentityHashMap<Object, Boolean> visiting)
      throws IOException {
    CodecSupport.require(depth <= 64, "Nesting limit exceeded");
    if (v == null) {
      out.writeByte(0);
    } else if (v instanceof Boolean) {
      out.writeByte(1);
      out.writeBoolean(((Boolean) v).booleanValue());
    } else if (v instanceof Byte) {
      out.writeByte(2);
      out.writeByte(((Byte) v).byteValue());
    } else if (v instanceof Short) {
      out.writeByte(3);
      out.writeShort(((Short) v).shortValue());
    } else if (v instanceof Integer) {
      out.writeByte(4);
      out.writeInt(((Integer) v).intValue());
    } else if (v instanceof Long) {
      out.writeByte(5);
      out.writeLong(((Long) v).longValue());
    } else if (v instanceof Float) {
      out.writeByte(6);
      out.writeFloat(((Float) v).floatValue());
    } else if (v instanceof Double) {
      out.writeByte(7);
      out.writeDouble(((Double) v).doubleValue());
    } else if (v instanceof String) {
      out.writeByte(8);
      string(out, (String) v);
    } else if (v instanceof DataMap) {
      CodecSupport.enter(v, depth, visiting);
      DataMap map = (DataMap) v;
      out.writeByte(18);
      length(out, map.size());
      for (String key : map.getKeys()) {
        string(out, key);
        write(map.get(key), out, depth + 1, visiting);
      }
      visiting.remove(v);
    } else if (v instanceof DataArray) {
      CodecSupport.enter(v, depth, visiting);
      DataArray array = (DataArray) v;
      out.writeByte(17);
      length(out, array.size());
      for (Object item : array) {
        write(item, out, depth + 1, visiting);
      }
      visiting.remove(v);
    } else {
      int type =
          v instanceof boolean[]
              ? 9
              : v instanceof byte[]
                  ? 10
                  : v instanceof short[]
                      ? 11
                      : v instanceof int[]
                          ? 12
                          : v instanceof long[]
                              ? 13
                              : v instanceof float[]
                                  ? 14
                                  : v instanceof double[] ? 15 : v instanceof String[] ? 16 : -1;
      CodecSupport.require(type != -1, "Unsupported Zero type");
      out.writeByte(type);
      int n = Array.getLength(v);
      if (type == 10) {
        CodecSupport.require(n <= limit, "Binary limit exceeded");
        out.writeInt(n);
        out.write((byte[]) v);
        return;
      }
      length(out, n);
      for (int i = 0; i < n; i++) {
        switch (type) {
          case 9:
            out.writeBoolean(((boolean[]) v)[i]);
            break;
          case 11:
            out.writeShort(((short[]) v)[i]);
            break;
          case 12:
            out.writeInt(((int[]) v)[i]);
            break;
          case 13:
            out.writeLong(((long[]) v)[i]);
            break;
          case 14:
            out.writeFloat(((float[]) v)[i]);
            break;
          case 15:
            out.writeDouble(((double[]) v)[i]);
            break;
          case 16:
            string(out, ((String[]) v)[i]);
            break;
          default:
            throw new IOException("Invalid array type");
        }
      }
    }
  }

  private Object read(DataInputStream in, int depth) throws IOException {
    CodecSupport.require(depth <= 64, "Nesting limit exceeded");
    int type = in.readUnsignedByte();
    switch (type) {
      case 0:
        return null;
      case 1:
        int b = in.readUnsignedByte();
        CodecSupport.require(b <= 1, "Invalid boolean");
        return Boolean.valueOf(b == 1);
      case 2:
        return Byte.valueOf(in.readByte());
      case 3:
        return Short.valueOf(in.readShort());
      case 4:
        return Integer.valueOf(in.readInt());
      case 5:
        return Long.valueOf(in.readLong());
      case 6:
        return Float.valueOf(in.readFloat());
      case 7:
        return Double.valueOf(in.readDouble());
      case 8:
        return string(in);
      case 10:
        return CodecSupport.bytes(in, in.readInt(), limit);
      case 17:
        {
          int n = count(in, 1);
          DataArray array = new DataArray();
          for (int i = 0; i < n; i++) {
            array.add(read(in, depth + 1));
          }
          return array;
        }
      case 18:
        {
          int n = count(in, 3);
          DataMap map = new DataMap();
          for (int i = 0; i < n; i++) {
            String key = string(in);
            CodecSupport.require(!map.contains(key), "Duplicate key");
            map.put(key, read(in, depth + 1));
          }
          return map;
        }
      default:
        return typedArray(type, in);
    }
  }

  private int count(DataInputStream in, int width) throws IOException {
    int n = in.readShort();
    CodecSupport.require(n >= 0 && n <= in.available() / width, "Invalid collection length");
    return n;
  }

  private Object typedArray(int type, DataInputStream in) throws IOException {
    CodecSupport.require(type >= 9 && type <= 16, "Unknown Zero type");
    int width = type == 9 ? 1 : type == 11 || type == 16 ? 2 : type == 12 || type == 14 ? 4 : 8;
    int n = count(in, width);
    switch (type) {
      case 9:
        boolean[] a = new boolean[n];
        for (int i = 0; i < n; i++) {
          int b = in.readUnsignedByte();
          CodecSupport.require(b <= 1, "Invalid boolean");
          a[i] = b == 1;
        }
        return a;
      case 11:
        short[] s = new short[n];
        for (int i = 0; i < n; i++) {
          s[i] = in.readShort();
        }
        return s;
      case 12:
        int[] x = new int[n];
        for (int i = 0; i < n; i++) {
          x[i] = in.readInt();
        }
        return x;
      case 13:
        long[] l = new long[n];
        for (int i = 0; i < n; i++) {
          l[i] = in.readLong();
        }
        return l;
      case 14:
        float[] f = new float[n];
        for (int i = 0; i < n; i++) {
          f[i] = in.readFloat();
        }
        return f;
      case 15:
        double[] d = new double[n];
        for (int i = 0; i < n; i++) {
          d[i] = in.readDouble();
        }
        return d;
      case 16:
        String[] strings = new String[n];
        for (int i = 0; i < n; i++) {
          strings[i] = string(in);
        }
        return strings;
      default:
        throw new IOException("Invalid typed array");
    }
  }
}
