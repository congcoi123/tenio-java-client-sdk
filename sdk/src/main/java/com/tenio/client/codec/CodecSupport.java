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

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.IdentityHashMap;

final class CodecSupport {
  static final Charset UTF8 = Charset.forName("UTF-8");

  static void require(boolean value, String message) throws IOException {
    if (!value) {
      throw new IOException(message);
    }
  }

  static String utf8(byte[] data) throws IOException {
    try {
      return UTF8.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(data))
          .toString();
    } catch (CharacterCodingException e) {
      throw new IOException("Invalid UTF-8", e);
    }
  }

  static byte[] bytes(DataInputStream in, int length, int limit) throws IOException {
    require(
        length >= 0 && length <= limit && length <= in.available(), "Invalid or truncated length");
    byte[] data = new byte[length];
    in.readFully(data);
    return data;
  }

  static final class Output extends OutputStream {
    final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    final int maximum;

    Output(int maximum) {
      this.maximum = maximum;
    }

    public void write(int value) throws IOException {
      require(bytes.size() < maximum, "Payload limit exceeded");
      bytes.write(value);
    }

    public void write(byte[] value, int off, int len) throws IOException {
      require(len <= maximum - bytes.size(), "Payload limit exceeded");
      bytes.write(value, off, len);
    }
  }

  static void enter(Object value, int depth, IdentityHashMap<Object, Boolean> visiting)
      throws IOException {
    require(depth <= 64, "Nesting limit exceeded");
    require(!visiting.containsKey(value), "Cyclic payload");
    visiting.put(value, Boolean.TRUE);
  }
}
