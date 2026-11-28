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

import com.tenio.client.Message;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * TenIO header, unsigned short/int framing and explicitly selected packet transforms. Thread-safe
 * with thread-safe transforms.
 */
public final class PacketCodec {

    private final int maximum;
    private final PayloadTransform compressor, encryptor;
    private final int compressionThreshold;

    /**
     * Creates a bounded TenIO packet codec with explicitly configured transforms.
     *
     * @param maximum maximum encoded/decoded message size in bytes
     */
    public PacketCodec(int maximum) {
        this(maximum, null, null, 0);
    }

    /**
     * Creates a bounded TenIO packet codec with explicitly configured transforms.
     *
     * @param maximum              maximum encoded/decoded message size in bytes
     * @param compressor           thread-safe compressor/decompressor matching the server, or null
     * @param encryptor            thread-safe encryptor/decryptor matching the server, or null
     * @param compressionThreshold minimum outgoing payload bytes for compression; zero disables it
     */
    public PacketCodec(
            int maximum,
            PayloadTransform compressor,
            PayloadTransform encryptor,
            int compressionThreshold) {
        if (maximum < 3 || maximum > 16 * 1024 * 1024 || compressionThreshold < 0) {
            throw new IllegalArgumentException("Packet limits");
        }
        this.maximum = maximum;
        this.compressor = compressor;
        this.encryptor = encryptor;
        this.compressionThreshold = compressionThreshold;
    }

    /**
     * Returns the configured payload bound.
     *
     * @return maximum payload bytes before or after transforms
     */
    public int getMaximumBytes() {
        return maximum;
    }

    private MessageCodec codec(WireFormat format) {
        return format == WireFormat.ZERO ? new ZeroCodec(maximum) : new MessagePackCodec(maximum);
    }

    /**
     * Serializes one payload, encrypts then compresses when configured, and adds the TenIO header
     * plus any TCP length prefix. Encoded sizes are checked before return.
     *
     * @param message decoded message or application message to encode
     * @param stream  true for TCP length-prefixed frames; false for UDP/WebSocket message payloads
     * @return the complete TenIO packet, independent of the input collections
     * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
     */
    public byte[] encode(Message message, boolean stream) throws IOException {
        byte[] data = codec(message.getWireFormat()).encode(message.getData());
        int flags = message.getWireFormat().getValue();
        if (encryptor != null) {
            data = encryptor.encode(data, maximum);
            check(data);
            flags |= 16;
        }
        if (compressor != null && compressionThreshold > 0 && data.length >= compressionThreshold) {
            data = compressor.encode(data, maximum);
            check(data);
            flags |= 32;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        if (stream) {
            flags |= 128;
            if (data.length > 65535) {
                flags |= 64;
            }
        }
        out.writeByte(flags);
        if (stream) {
            if ((flags & 64) != 0) {
                out.writeInt(data.length);
            } else {
                out.writeShort(data.length);
            }
        }
        out.write(data);
        return bytes.toByteArray();
    }

    /**
     * Reads exactly one TCP frame, handling partial reads and unsigned 16-bit or extended 32-bit
     * lengths. Trailing frames remain on the stream.
     *
     * @param input stream positioned at the next TenIO header
     * @return the decoded message, or null only for clean EOF before the next header
     * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
     */
    public Message read(InputStream input) throws IOException {
        DataInputStream in = new DataInputStream(input);
        int header = in.read();
        if (header < 0) {
            return null;
        }
        CodecSupport.require((header & 128) != 0, "TCP packet requires a length prefix");
        validateHeader(header);
        int size = (header & 64) != 0 ? in.readInt() : in.readUnsignedShort();
        CodecSupport.require(size > 0 && size <= maximum, "Invalid frame length");
        byte[] data = new byte[size];
        in.readFully(data);
        return decode(header, data);
    }

    /**
     * Decodes one unprefixed TenIO packet from a UDP datagram or WebSocket binary message. Unknown
     * header bits and unsupported formats/transforms are rejected.
     *
     * @param bytes  encoded bytes to read or write
     * @param length number of valid bytes in the input buffer
     * @return the decoded application message
     * @throws IOException if encoding, protocol validation, size bounds or network I/O fails
     */
    public Message decodeDatagram(byte[] bytes, int length) throws IOException {
        CodecSupport.require(bytes != null && length > 1 && length <= bytes.length && length - 1 <= maximum, "Invalid datagram length");
        int header = bytes[0] & 255;
        CodecSupport.require((header & 192) == 0, "Datagram must not be length-prefixed");
        byte[] data = new byte[length - 1];
        System.arraycopy(bytes, 1, data, 0, data.length);
        return decode(header, data);
    }

    private void validateHeader(int header) throws IOException {
        CodecSupport.require((header & 12) == 0 && (header & 3) <= 1, "Unsupported header bits");
    }

    private Message decode(int header, byte[] data) throws IOException {
        validateHeader(header);
        if ((header & 32) != 0) {
            CodecSupport.require(compressor != null, "Server compression requires a matching compressor");
            data = compressor.decode(data, maximum);
            check(data);
        }
        if ((header & 16) != 0) {
            CodecSupport.require(encryptor != null, "Server encryption requires a matching encryptor");
            data = encryptor.decode(data, maximum);
            check(data);
        }
        return new Message(codec(WireFormat.getByValue(header & 3)).decode(data), WireFormat.getByValue(header & 3));
    }

    private void check(byte[] bytes) throws IOException {
        CodecSupport.require(bytes != null && bytes.length > 0 && bytes.length <= maximum, "Transformed payload exceeds limit");
    }
}
