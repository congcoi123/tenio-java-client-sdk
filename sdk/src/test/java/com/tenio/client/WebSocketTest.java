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
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.tenio.client.internal.WebSocketConnection;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import org.junit.Test;

public class WebSocketTest {
  @Test
  public void clientsMaskBinaryFramesAndUseExtendedLengths() throws Exception {
    for (int n : new int[] {0, 4, 126, 65536}) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      WebSocketConnection ws =
          new WebSocketConnection(new ByteArrayInputStream(new byte[0]), out, 100000);
      byte[] data = new byte[n];
      for (int i = 0; i < n; i++) {
        data[i] = (byte) i;
      }
      ws.writeBinary(data);
      DataInputStream in = new DataInputStream(new ByteArrayInputStream(out.toByteArray()));
      assertEquals(130, in.readUnsignedByte());
      int second = in.readUnsignedByte();
      assertTrue((second & 128) != 0);
      int len = second & 127;
      if (len == 126) {
        len = in.readUnsignedShort();
      } else if (len == 127) {
        len = (int) in.readLong();
      }
      assertEquals(n, len);
      byte[] mask = new byte[4];
      in.readFully(mask);
      for (int i = 0; i < n; i++) {
        assertEquals(data[i] & 255, in.readUnsignedByte() ^ (mask[i & 3] & 255));
      }
    }
  }

  @Test
  public void fragmentsLargeMessagesWithinCoreFrameLimit() throws Exception {
    for (int size : new int[] {65537, 70000, 1024 * 1024}) {
      byte[] payload = new byte[size];
      for (int i = 0; i < size; i++) {
        payload[i] = (byte) i;
      }
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      new WebSocketConnection(new ByteArrayInputStream(new byte[0]), output, size)
          .writeBinary(payload);
      DataInputStream input = new DataInputStream(new ByteArrayInputStream(output.toByteArray()));
      int offset = 0;
      while (input.available() > 0) {
        int flags = input.readUnsignedByte();
        int length = input.readUnsignedByte();
        assertTrue((length & 128) != 0);
        length &= 127;
        if (length == 126) {
          length = input.readUnsignedShort();
        } else if (length == 127) {
          length = (int) input.readLong();
        }
        assertTrue(length <= 65536);
        assertEquals(offset == 0 ? 2 : 0, flags & 15);
        assertEquals(offset + length == size, (flags & 128) != 0);
        byte[] mask = new byte[4];
        input.readFully(mask);
        for (int i = 0; i < length; i++) {
          assertEquals(payload[offset + i] & 255, input.readUnsignedByte() ^ (mask[i & 3] & 255));
        }
        offset += length;
      }
      assertEquals(size, offset);
    }
  }

  @Test
  public void rejectsOversizeOutputBeforeWritingAnyFrame() throws Exception {
    for (int maximum : new int[] {100, 2 * 1024 * 1024}) {
      ByteArrayOutputStream output = new ByteArrayOutputStream();
      WebSocketConnection connection =
          new WebSocketConnection(new ByteArrayInputStream(new byte[0]), output, maximum);
      try {
        connection.writeBinary(new byte[Math.min(maximum + 1, 1024 * 1024 + 1)]);
        fail("Oversize message admitted");
      } catch (IOException expected) {
        assertEquals(0, output.size());
      }
    }
  }

  @Test
  public void acceptsFragmentedBinaryWithInterleavedPing() throws Exception {
    byte[] frames = {2, 2, 1, 2, (byte) 137, 1, 9, (byte) 128, 2, 3, 4};
    ByteArrayOutputStream reply = new ByteArrayOutputStream();
    WebSocketConnection ws = new WebSocketConnection(new ByteArrayInputStream(frames), reply, 100);
    assertArrayEquals(new byte[] {1, 2, 3, 4}, ws.readBinary());
    assertEquals(138, reply.toByteArray()[0] & 255);
  }

  @Test
  public void rejectsMaskedServerFramesOversizeTextAndBrokenContinuation() throws Exception {
    for (byte[] frame :
        new byte[][] {
          {(byte) 130, (byte) 128},
          {(byte) 129, 1, 120},
          {(byte) 128, 0},
          {(byte) 9, 0},
          {(byte) 130, 126, 0, 1},
          {(byte) 130, 11}
        }) {
      try {
        new WebSocketConnection(new ByteArrayInputStream(frame), new ByteArrayOutputStream(), 10)
            .readBinary();
        fail();
      } catch (IOException expected) {
      }
    }
  }

  @Test
  public void rejectsBadHandshakeAndReservedCloseCodes() throws Exception {
    try {
      new WebSocketConnection(
              new ByteArrayInputStream(
                  "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: invalid\r\n\r\n"
                      .getBytes("US-ASCII")),
              new ByteArrayOutputStream(),
              100)
          .handshake(new java.net.URI("ws://localhost/test"));
      fail();
    } catch (IOException expected) {
    }
    try {
      new WebSocketConnection(
              new ByteArrayInputStream(new byte[] {(byte) 136, 2, 3, (byte) 237}),
              new ByteArrayOutputStream(),
              100)
          .readBinary();
      fail();
    } catch (IOException expected) {
    }
  }
}
