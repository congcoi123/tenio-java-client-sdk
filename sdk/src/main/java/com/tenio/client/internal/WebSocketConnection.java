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

package com.tenio.client.internal;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Minimal RFC 6455 binary client. No negotiated extensions or text application frames.
 */
public final class WebSocketConnection {

    private static final int FRAME_PAYLOAD_BYTES = 64 * 1024;
    private static final int CORE_MESSAGE_BYTES = 1024 * 1024;

    private final InputStream input;
    private final OutputStream output;
    private final int maximum;
    private final SecureRandom random = new SecureRandom();

    /**
     * Creates a bounded WebSocket transport over already connected streams.
     *
     * @param in      input stream
     * @param out     output stream
     * @param maximum maximum encoded/decoded message size in bytes
     */
    public WebSocketConnection(InputStream in, OutputStream out, int maximum) {
        input = in;
        output = out;
        this.maximum = maximum;
    }

    private static byte[] ascii(String text) throws IOException {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    private static String base64(byte[] bytes) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < bytes.length; i += 3) {
            int a = bytes[i] & 255,
                    b = i + 1 < bytes.length ? bytes[i + 1] & 255 : 0,
                    c = i + 2 < bytes.length ? bytes[i + 2] & 255 : 0;
            out.append(alphabet.charAt(a >> 2))
                    .append(alphabet.charAt(((a & 3) << 4) | (b >> 4)))
                    .append(i + 1 < bytes.length ? alphabet.charAt(((b & 15) << 2) | (c >> 6)) : '=')
                    .append(i + 2 < bytes.length ? alphabet.charAt(c & 63) : '=');
        }
        return out.toString();
    }

    private static boolean tokens(String header, String token) {
        if (header == null) {
            return false;
        }
        for (String part : header.split(",")) {
            if (token.equalsIgnoreCase(part.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Performs an RFC 6455 HTTP upgrade with bounded headers and strict status, upgrade-token and
     * SHA-1 accept validation. No extensions or subprotocols are requested.
     *
     * @param uri target URI; must use the scheme supported by this operation
     * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
     */
    public void handshake(URI uri) throws IOException {
        byte[] nonce = new byte[16];
        random.nextBytes(nonce);
        String key = base64(nonce);
        String path = uri.getRawPath();
        if (path == null || path.length() == 0) {
            path = "/";
        }
        if (uri.getRawQuery() != null) {
            path += "?" + uri.getRawQuery();
        }
        String host = uri.getHost();
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        if (uri.getPort() != -1) {
            host += ":" + uri.getPort();
        }
        output.write(ascii("GET "
                                + path
                                + " HTTP/1.1\r\nHost: "
                                + host
                                + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: "
                                + key
                                + "\r\nSec-WebSocket-Version: 13\r\n\r\n"));
        output.flush();
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        int state = 0;
        while (state < 4) {
            int b = input.read();
            if (b < 0) {
                throw new EOFException("Incomplete WebSocket handshake");
            }
            header.write(b);
            if (header.size() > 16384) {
                throw new IOException("Handshake header limit exceeded");
            }
            state = (state == 0 && b == 13)
                            ? 1
                            : (state == 1 && b == 10)
                            ? 2
                            : (state == 2 && b == 13) ? 3 : (state == 3 && b == 10) ? 4 : b == 13 ? 1 : 0;
        }
        String[] lines = header.toString(StandardCharsets.US_ASCII).split("\r\n");
        if (!lines[0].matches("HTTP/1[.][01] 101(?: .*|$)")) {
            throw new IOException("WebSocket upgrade was rejected");
        }
        Map<String, String> fields = new HashMap<String, String>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) {
                throw new IOException("Malformed handshake");
            }
            String name = lines[i].substring(0, colon).trim().toLowerCase(Locale.ROOT);
            if (fields.containsKey(name)) {
                throw new IOException("Duplicate handshake header");
            }
            fields.put(name, lines[i].substring(colon + 1).trim());
        }
        String expected;
        try {
            expected = base64(MessageDigest.getInstance("SHA-1").digest(ascii(key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")));
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        if (!expected.equals(fields.get("sec-websocket-accept"))
                || !"websocket".equalsIgnoreCase(fields.get("upgrade"))
                || !tokens(fields.get("connection"), "upgrade")
                || fields.containsKey("sec-websocket-extensions")
                || fields.containsKey("sec-websocket-protocol")) {
            throw new IOException("Invalid WebSocket handshake response");
        }
    }

    /**
     * Writes one client-masked binary message in frames of at most 64 KiB. Messages are bounded
     * by the configured maximum and Core 1.1.0's 1 MiB message limit, including the TenIO header.
     * Calls are serialized so control and data frames
     * cannot interleave. Socket writes can block; the owning transport uses a dedicated writer.
     *
     * @param bytes encoded bytes to read or write
     * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
     */
    public synchronized void writeBinary(byte[] bytes) throws IOException {
        if (bytes.length > maximum || bytes.length > CORE_MESSAGE_BYTES) {
            throw new IOException("WebSocket message limit exceeded");
        }
        int offset = 0;
        do {
            int length = Math.min(FRAME_PAYLOAD_BYTES, bytes.length - offset);
            boolean last = offset + length == bytes.length;
            writeFrame(offset == 0 ? 2 : 0, bytes, offset, length, last);
            offset += length;
        } while (offset < bytes.length);
    }

    private void writeFrame(int opcode, byte[] bytes) throws IOException {
        writeFrame(opcode, bytes, 0, bytes.length, true);
    }

    private void writeFrame(int opcode, byte[] bytes, int offset, int n, boolean last) throws IOException {
        DataOutputStream out = new DataOutputStream(output);
        out.writeByte((last ? 128 : 0) | opcode);
        if (n <= 125) {
            out.writeByte(128 | n);
        } else if (n <= 65535) {
            out.writeByte(128 | 126);
            out.writeShort(n);
        } else {
            out.writeByte(128 | 127);
            out.writeLong(n);
        }
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        out.write(mask);
        byte[] block = new byte[Math.min(4096, n)];
        for (int i = 0; i < n; ) {
            int count = Math.min(block.length, n - i);
            for (int j = 0; j < count; j++) {
                block[j] = (byte) (bytes[offset + i + j] ^ mask[(i + j) & 3]);
            }
            out.write(block, 0, count);
            i += count;
        }
        out.flush();
    }

    /**
     * Reads an unmasked server binary message, assembling bounded fragments and servicing
     * ping/pong/close control frames. Text frames, invalid lengths, status codes and reserved flags
     * are rejected.
     *
     * @return one binary message, or null after a close frame or clean EOF
     * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
     */
    public byte[] readBinary() throws IOException {
        ByteArrayOutputStream message = null;
        DataInputStream in = new DataInputStream(input);
        while (true) {
            int first = in.read();
            if (first < 0) {
                if (message != null) {
                    throw new EOFException("Incomplete fragmented WebSocket message");
                }
                return null;
            }
            int second = in.readUnsignedByte();
            boolean fin = (first & 128) != 0;
            int opcode = first & 15;
            if ((first & 112) != 0 || (second & 128) != 0) {
                throw new IOException("Unsupported WebSocket frame flags");
            }
            int marker = second & 127;
            long size = marker;
            if (marker == 126) {
                size = in.readUnsignedShort();
                if (size < 126) {
                    throw new IOException("Non-canonical frame length");
                }
            } else if (marker == 127) {
                size = in.readLong();
                if (size < 65536) {
                    throw new IOException("Invalid frame length");
                }
            }
            boolean control = (opcode & 8) != 0;
            if (size > maximum || size < 0 || (control && (!fin || size > 125))) {
                throw new IOException("WebSocket frame limit exceeded");
            }
            if (!control && message != null && size > maximum - message.size()) {
                throw new IOException("Fragmented message limit exceeded");
            }
            byte[] data = new byte[(int) size];
            in.readFully(data);
            if (opcode == 9) {
                synchronized (this) {
                    writeFrame(10, data);
                }
                continue;
            }
            if (opcode == 10) {
                continue;
            }
            if (opcode == 8) {
                if (data.length == 1) {
                    throw new IOException("Invalid close frame");
                }
                if (data.length >= 2) {
                    int code = ((data[0] & 255) << 8) | (data[1] & 255);
                    if (code < 1000
                            || code >= 5000
                            || code == 1004
                            || code == 1005
                            || code == 1006
                            || code == 1015
                            || (code >= 1016 && code < 3000)) {
                        throw new IOException("Invalid close status");
                    }
                    try {
                        StandardCharsets.UTF_8
                                .newDecoder()
                                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                                .decode(java.nio.ByteBuffer.wrap(data, 2, data.length - 2));
                    } catch (java.nio.charset.CharacterCodingException failure) {
                        throw new IOException("Invalid close reason", failure);
                    }
                }
                synchronized (this) {
                    writeFrame(8, data);
                }
                return null;
            }
            if (opcode == 2) {
                if (message != null) {
                    throw new IOException("Unexpected new binary frame");
                }
                if (fin) {
                    return data;
                }
                message = new ByteArrayOutputStream();
            } else if (opcode != 0 || message == null) {
                throw new IOException("Expected binary/continuation frame");
            }
            message.write(data);
            if (fin) {
                return message.toByteArray();
            }
        }
    }
}
