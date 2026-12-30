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

package com.tenio.client.data.msgpack;

import com.tenio.client.data.msgpack.element.MsgPackMap;
import com.tenio.client.exception.MsgPackOperationException;
import com.tenio.client.internal.ProtocolConstants;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Map;
import org.msgpack.core.MessagePack;
import org.msgpack.core.MessagePacker;

/**
 * <a href="https://msgpack.org/index.html">MessagePack</a> is an efficient binary serialization
 * format. It lets you exchange data among multiple languages like JSON. But it's faster and
 * smaller. Small integers are encoded into a single byte, and typical short strings require only
 * one extra byte in addition to the strings themselves. This class helps you convert one system
 * object ({@link Map}) to MsgPack data and vice versa.
 */
public final class MsgPackUtility {

    private MsgPackUtility() {
        throw new UnsupportedOperationException("This class does not support creating a new instance");
    }

    /**
     * Serialize an object to an array of bytes data.
     *
     * @param msgPackMap a {@link MsgPackMap} type object
     * @return an array of bytes data
     */
    public static byte[] serialize(MsgPackMap msgPackMap) {
        return serialize(msgPackMap, ProtocolConstants.MAX_PAYLOAD_BYTES);
    }

    /**
     * Serializes using Common's converter with a bounded output buffer.
     *
     * @param map          application map
     * @param maximumBytes maximum encoded bytes
     * @return serialized payload
     * @throws IllegalArgumentException if the output limit is not positive or is exceeded
     * @since 1.0.0
     */
    public static byte[] serialize(MsgPackMap map, final int maximumBytes) {
        if (maximumBytes <= 0 || maximumBytes > ProtocolConstants.MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("Invalid MessagePack output byte limit");
        }
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        OutputStream bounded = new OutputStream() {
                    @Override
                    public void write(int value) throws IOException {
                        if (bytes.size() >= maximumBytes) {
                            throw new IllegalArgumentException("MessagePack output limit exceeded");
                        }
                        bytes.write(value);
                    }

                    @Override
                    public void write(byte[] value, int offset, int length) throws IOException {
                        if (length > maximumBytes - bytes.size()) {
                            throw new IllegalArgumentException("MessagePack output limit exceeded");
                        }
                        bytes.write(value, offset, length);
                    }
                };
        try (MessagePacker packer = MessagePack.newDefaultPacker(bounded)) {
            MsgPackConverter.packTo(packer, map);
        } catch (IOException exception) {
            throw new MsgPackOperationException(exception);
        }
        return bytes.toByteArray();
    }

    /**
     * Deserialize an array of bytes data to a {@link MsgPackMap} object.
     *
     * @param binaries an array of bytes data
     * @return a message object in {@link MsgPackMap} type
     */
    public static MsgPackMap deserialize(byte[] binaries) {
        return MsgPackConverter.unpack(binaries);
    }

    /**
     * Retrieves new instance of the {@link MsgPackMap} class.
     *
     * @return an instance
     */
    public static MsgPackMap newMsgPackMap() {
        return MsgPackMap.newInstance();
    }
}
