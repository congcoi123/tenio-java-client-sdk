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

/**
 * MessagePack maps, arrays, strings, binary, booleans, signed integers and floats; no extensions.
 */
public final class MessagePackCodec implements MessageCodec {
  private final int limit;

  /**
   * Creates a bounded MessagePack codec with no external serializer dependency.
   *
   * @param maximumBytes maximum accepted output/payload size in bytes
   */
  public MessagePackCodec(int maximumBytes) {
    if (maximumBytes < 3) {
      throw new IllegalArgumentException("maximumBytes");
    }
    limit = maximumBytes;
  }

  /**
   * Serializes a DataMap root using standard MessagePack scalar, binary, map and array markers.
   * Primitive arrays become MessagePack arrays; integer widths may normalize.
   *
   * @param data application payload; use DataMap, or DataArray with the Zero format
   * @return independent MessagePack payload bytes
   * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
   */
  public byte[] encode(Object data) throws IOException {
    CodecSupport.require(data instanceof DataMap, "TenIO MessagePack root must be a map");
    CodecSupport.Output bytes = new CodecSupport.Output(limit);
    write(data, new DataOutputStream(bytes), 0, new IdentityHashMap<Object, Boolean>());
    return bytes.bytes.toByteArray();
  }

  /**
   * Decodes a complete MessagePack map with bounded strings, collections and nesting. Unsupported
   * extension markers and unsigned values exceeding Java long are rejected.
   *
   * @param bytes encoded bytes to read or write
   * @return a DataMap with nested DataMap/DataArray values
   * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
   */
  public Object decode(byte[] bytes) throws IOException {
    CodecSupport.require(
        bytes != null && bytes.length > 0 && bytes.length <= limit, "Invalid payload length");
    DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
    Object root = read(in, 0);
    CodecSupport.require(
        root instanceof DataMap && in.available() == 0, "Expected map without trailing data");
    return root;
  }

  private void size(DataOutputStream out, int n, int fixed, int fixedMax, int code16, int code32)
      throws IOException {
    if (n <= fixedMax) {
      out.writeByte(fixed | n);
    } else if (n <= 65535) {
      out.writeByte(code16);
      out.writeShort(n);
    } else {
      out.writeByte(code32);
      out.writeInt(n);
    }
  }

  private void write(
      Object v, DataOutputStream out, int depth, IdentityHashMap<Object, Boolean> visiting)
      throws IOException {
    CodecSupport.require(depth <= 64, "Nesting limit exceeded");
    if (v == null) {
      out.writeByte(0xc0);
    } else if (v instanceof Boolean) {
      out.writeByte(((Boolean) v).booleanValue() ? 0xc3 : 0xc2);
    } else if (v instanceof Byte
        || v instanceof Short
        || v instanceof Integer
        || v instanceof Long) {
      long n = ((Number) v).longValue();
      if (n >= -32 && n <= 127) {
        out.writeByte((int) n);
      } else if (n >= Byte.MIN_VALUE && n <= Byte.MAX_VALUE) {
        out.writeByte(0xd0);
        out.writeByte((int) n);
      } else if (n >= Short.MIN_VALUE && n <= Short.MAX_VALUE) {
        out.writeByte(0xd1);
        out.writeShort((int) n);
      } else if (n >= Integer.MIN_VALUE && n <= Integer.MAX_VALUE) {
        out.writeByte(0xd2);
        out.writeInt((int) n);
      } else {
        out.writeByte(0xd3);
        out.writeLong(n);
      }
    } else if (v instanceof Float) {
      out.writeByte(0xca);
      out.writeFloat(((Float) v).floatValue());
    } else if (v instanceof Double) {
      out.writeByte(0xcb);
      out.writeDouble(((Double) v).doubleValue());
    } else if (v instanceof String) {
      byte[] b = ((String) v).getBytes(CodecSupport.UTF8);
      if (b.length <= 31) {
        out.writeByte(0xa0 | b.length);
      } else if (b.length <= 255) {
        out.writeByte(0xd9);
        out.writeByte(b.length);
      } else if (b.length <= 65535) {
        out.writeByte(0xda);
        out.writeShort(b.length);
      } else {
        out.writeByte(0xdb);
        out.writeInt(b.length);
      }
      out.write(b);
    } else if (v instanceof byte[]) {
      byte[] b = (byte[]) v;
      if (b.length <= 255) {
        out.writeByte(0xc4);
        out.writeByte(b.length);
      } else if (b.length <= 65535) {
        out.writeByte(0xc5);
        out.writeShort(b.length);
      } else {
        out.writeByte(0xc6);
        out.writeInt(b.length);
      }
      out.write(b);
    } else if (v instanceof DataMap) {
      CodecSupport.enter(v, depth, visiting);
      DataMap map = (DataMap) v;
      size(out, map.size(), 0x80, 15, 0xde, 0xdf);
      for (String key : map.getKeys()) {
        write(key, out, depth + 1, visiting);
        write(map.get(key), out, depth + 1, visiting);
      }
      visiting.remove(v);
    } else if (v instanceof DataArray || v.getClass().isArray()) {
      CodecSupport.enter(v, depth, visiting);
      int n = v instanceof DataArray ? ((DataArray) v).size() : Array.getLength(v);
      size(out, n, 0x90, 15, 0xdc, 0xdd);
      for (int i = 0; i < n; i++) {
        write(
            v instanceof DataArray ? ((DataArray) v).get(i) : Array.get(v, i),
            out,
            depth + 1,
            visiting);
      }
      visiting.remove(v);
    } else {
      throw new IOException("Unsupported MessagePack type");
    }
  }

  private Object number(long n) {
    return n >= Integer.MIN_VALUE && n <= Integer.MAX_VALUE
        ? (Object) Integer.valueOf((int) n)
        : Long.valueOf(n);
  }

  private Object read(DataInputStream in, int depth) throws IOException {
    CodecSupport.require(depth <= 64, "Nesting limit exceeded");
    int c = in.readUnsignedByte();
    if (c <= 127) {
      return Integer.valueOf(c);
    }
    if (c >= 224) {
      return Integer.valueOf((byte) c);
    }
    if ((c & 0xe0) == 0xa0) {
      return CodecSupport.utf8(CodecSupport.bytes(in, c & 31, limit));
    }
    if ((c & 0xf0) == 0x80) {
      return map(in, c & 15, depth);
    }
    if ((c & 0xf0) == 0x90) {
      return array(in, c & 15, depth);
    }
    switch (c) {
      case 0xc0:
        return null;
      case 0xc2:
        return Boolean.FALSE;
      case 0xc3:
        return Boolean.TRUE;
      case 0xcc:
        return Integer.valueOf(in.readUnsignedByte());
      case 0xcd:
        return Integer.valueOf(in.readUnsignedShort());
      case 0xce:
        return number(((long) in.readInt()) & 0xffffffffL);
      case 0xcf:
        long u = in.readLong();
        CodecSupport.require(u >= 0, "Unsigned 64-bit value exceeds Java long");
        return number(u);
      case 0xd0:
        return Integer.valueOf(in.readByte());
      case 0xd1:
        return Integer.valueOf(in.readShort());
      case 0xd2:
        return Integer.valueOf(in.readInt());
      case 0xd3:
        return number(in.readLong());
      case 0xca:
        return Float.valueOf(in.readFloat());
      case 0xcb:
        return Double.valueOf(in.readDouble());
      case 0xc4:
        return CodecSupport.bytes(in, in.readUnsignedByte(), limit);
      case 0xc5:
        return CodecSupport.bytes(in, in.readUnsignedShort(), limit);
      case 0xc6:
        return CodecSupport.bytes(in, in.readInt(), limit);
      case 0xd9:
        return CodecSupport.utf8(CodecSupport.bytes(in, in.readUnsignedByte(), limit));
      case 0xda:
        return CodecSupport.utf8(CodecSupport.bytes(in, in.readUnsignedShort(), limit));
      case 0xdb:
        return CodecSupport.utf8(CodecSupport.bytes(in, in.readInt(), limit));
      case 0xdc:
        return array(in, in.readUnsignedShort(), depth);
      case 0xdd:
        return array(in, in.readInt(), depth);
      case 0xde:
        return map(in, in.readUnsignedShort(), depth);
      case 0xdf:
        return map(in, in.readInt(), depth);
      default:
        throw new IOException("Unsupported MessagePack marker");
    }
  }

  private DataMap map(DataInputStream in, int n, int depth) throws IOException {
    CodecSupport.require(n >= 0 && n <= 32767 && n <= in.available() / 2, "Invalid map length");
    DataMap result = new DataMap();
    for (int i = 0; i < n; i++) {
      Object key = read(in, depth + 1);
      CodecSupport.require(
          key instanceof String && !result.contains((String) key), "Invalid map key");
      result.put((String) key, read(in, depth + 1));
    }
    return result;
  }

  private DataArray array(DataInputStream in, int n, int depth) throws IOException {
    CodecSupport.require(n >= 0 && n <= 32767 && n <= in.available(), "Invalid array length");
    DataArray a = new DataArray();
    for (int i = 0; i < n; i++) {
      a.add(read(in, depth + 1));
    }
    return a;
  }
}
