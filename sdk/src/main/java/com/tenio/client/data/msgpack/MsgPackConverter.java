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
import com.tenio.client.exception.UnsupportedMsgPackDataTypeException;
import com.tenio.client.internal.Utf8;
import java.io.IOException;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.msgpack.core.MessagePack;
import org.msgpack.core.MessagePacker;
import org.msgpack.core.MessageUnpacker;
import org.msgpack.value.ArrayValue;
import org.msgpack.value.MapValue;
import org.msgpack.value.Value;
import org.msgpack.value.ValueFactory;
import org.msgpack.value.ValueType;

/**
 * Implements bounded MessagePack conversion for native data containers.
 */
final class MsgPackConverter {

    /**
     * Encoded key/value elements for each MessagePack map entry.
     */
    private static final int VALUES_PER_MAP_ENTRY = 2;

    /**
     * Maximum serialized MessagePack input bytes for the native decoder.
     */
    private static final int MAX_INPUT_BYTES = 16 * 1024 * 1024;
    /**
     * Maximum entries or elements in one MessagePack collection.
     */
    private static final int MAX_COLLECTION_SIZE = 1_000_000;
    /**
     * Maximum nested collection/value depth permitted by the wire codec.
     */
    private static final int MAX_NESTING_DEPTH = 64;

    /**
     * Converting an array of bytes data to a {@link MsgPackMap} object.
     *
     * @param binaries an array of bytes
     * @return an object in map type
     */
    public static MsgPackMap unpack(byte[] binaries) {
        if (binaries == null || binaries.length == 0 || binaries.length > MAX_INPUT_BYTES) {
            throw new IllegalArgumentException("MessagePack payload size is invalid");
        }
        try (MessageUnpacker unpacker = MessagePack.newDefaultUnpacker(binaries)) {
            int size = unpacker.unpackMapHeader();
            checkCollectionSize(size);
            checkPayloadSize((long) size * VALUES_PER_MAP_ENTRY, binaries.length - unpacker.getTotalReadBytes());
            MsgPackMap msgPackMap = new MsgPackMap();
            for (int indexKey = 0; indexKey < size; indexKey++) {
                String key = unpackBoundedKey(unpacker, binaries.length);
                if (msgPackMap.containsKey(key)) {
                    throw new IllegalArgumentException("Duplicate MessagePack map key");
                }
                msgPackMap.put(key, decodeValue(unpackBoundedValue(unpacker, 1, binaries.length), 1));
            }
            if (unpacker.hasNext()) {
                throw new IllegalArgumentException("Trailing MessagePack values are not allowed");
            }
            return msgPackMap;
        } catch (IOException exception) {
            throw new MsgPackOperationException(exception);
        }
    }

    private static String unpackBoundedKey(MessageUnpacker input, int inputBytes)
        throws IOException {
        int length = input.unpackRawStringHeader();
        checkPayloadSize(length, inputBytes - input.getTotalReadBytes());
        return Utf8.decode(input.readPayload(length));
    }

    private static Value unpackBoundedValue(MessageUnpacker input, int depth, int inputBytes) throws IOException {
        checkDepth(depth);
        switch (input.getNextFormat().getValueType()) {
            case NIL:
                input.unpackNil();
                return ValueFactory.newNil();
            case BOOLEAN:
                return ValueFactory.newBoolean(input.unpackBoolean());
            case INTEGER:
                return ValueFactory.newInteger(input.unpackBigInteger());
            case FLOAT:
                return ValueFactory.newFloat(input.unpackDouble());
            case STRING: {
                int length = input.unpackRawStringHeader();
                checkPayloadSize(length, inputBytes - input.getTotalReadBytes());
                return ValueFactory.newString(Utf8.decode(input.readPayload(length)));
            }
            case BINARY: {
                int length = input.unpackBinaryHeader();
                checkPayloadSize(length, inputBytes - input.getTotalReadBytes());
                return ValueFactory.newBinary(input.readPayload(length), true);
            }
            case ARRAY: {
                int size = input.unpackArrayHeader();
                checkCollectionSize(size);
                checkPayloadSize(size, inputBytes - input.getTotalReadBytes());
                Value[] values = new Value[size];
                for (int i = 0; i < size; i++) {
                    values[i] = unpackBoundedValue(input, depth + 1, inputBytes);
                }
                return ValueFactory.newArray(values, true);
            }
            case MAP: {
                int size = input.unpackMapHeader();
                checkCollectionSize(size);
                checkPayloadSize((long) size * VALUES_PER_MAP_ENTRY, inputBytes - input.getTotalReadBytes());
                Value[] values = new Value[size * VALUES_PER_MAP_ENTRY];
                Set<String> keys = new HashSet<String>();
                checkDepth(depth + 1);
                for (int i = 0; i < size; i++) {
                    String key = unpackBoundedKey(input, inputBytes);
                    if (!keys.add(key)) {
                        throw new IllegalArgumentException("Duplicate MessagePack map key");
                    }
                    int offset = i * VALUES_PER_MAP_ENTRY;
                    values[offset] = ValueFactory.newString(key);
                    values[offset + 1] = unpackBoundedValue(input, depth + 1, inputBytes);
                }
                return ValueFactory.newMap(values, true);
            }
            default:
                throw new UnsupportedMsgPackDataTypeException();
        }
    }

    private static void checkPayloadSize(long size, long remaining) {
        if (size < 0 || size > remaining) {
            throw new IllegalArgumentException("Truncated MessagePack payload");
        }
    }

    static void packTo(MessagePacker packer, MsgPackMap map) throws IOException {
        packMap(packer, map, 0);
    }

    private static void packMap(MessagePacker packer, Map<?, ?> map, int depth) throws IOException {
        checkDepth(depth);
        checkCollectionSize(map.size());
        packer.packMapHeader(map.size());
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String)) {
                throw new UnsupportedMsgPackDataTypeException();
            }
            packString(packer, (String) entry.getKey());
            packValue(packer, entry.getValue(), depth + 1);
        }
    }

    private static void packValue(MessagePacker packer, Object value, int depth) throws IOException {
        checkDepth(depth);
        if (value == null) {
            packer.packNil();
        } else if (value instanceof Boolean) {
            Boolean booleanValue = (Boolean) value;
            packer.packBoolean(booleanValue);
        } else if (value instanceof Byte) {
            Byte byteValue = (Byte) value;
            packer.packByte(byteValue);
        } else if (value instanceof Short) {
            Short shortValue = (Short) value;
            packer.packShort(shortValue);
        } else if (value instanceof Integer) {
            Integer integerValue = (Integer) value;
            packer.packInt(integerValue);
        } else if (value instanceof Long) {
            Long longValue = (Long) value;
            packer.packLong(longValue);
        } else if (value instanceof Float) {
            Float floatValue = (Float) value;
            packer.packFloat(floatValue);
        } else if (value instanceof Double) {
            Double doubleValue = (Double) value;
            packer.packDouble(doubleValue);
        } else if (value instanceof String) {
            String stringValue = (String) value;
            packString(packer, stringValue);
        } else if (value instanceof byte[]) {
            byte[] bytes = (byte[]) value;
            packer.packBinaryHeader(bytes.length);
            packer.writePayload(bytes);
        } else if (value instanceof Map<?, ?>) {
            Map<?, ?> map = (Map<?, ?>) value;
            packMap(packer, map, depth);
        } else if (value instanceof Iterable<?>) {
            Iterable<?> iterable = (Iterable<?>) value;
            ArrayList<Object> values = new ArrayList<>();
            for (Object item : iterable) {
                checkCollectionSize(values.size() + 1);
                values.add(item);
            }
            checkCollectionSize(values.size());
            packer.packArrayHeader(values.size());
            for (Object item : values) {
                packValue(packer, item, depth + 1);
            }
        } else if (value.getClass().isArray()) {
            int length = Array.getLength(value);
            checkCollectionSize(length);
            packer.packArrayHeader(length);
            for (int i = 0; i < length; i++) {
                packValue(packer, Array.get(value, i), depth + 1);
            }
        } else {
            throw new UnsupportedMsgPackDataTypeException();
        }
    }

    private static void packString(MessagePacker packer, String value) throws IOException {
        byte[] bytes = Utf8.encode(value);
        packer.packRawStringHeader(bytes.length);
        packer.writePayload(bytes);
    }

    private static Object decodeValue(Value value, int depth) {
        checkDepth(depth);
        switch (value.getValueType()) {
            case NIL:
                return null;

            case BOOLEAN:
                return value.asBooleanValue().getBoolean();

            case INTEGER:
                if (value.asIntegerValue().isInIntRange()) {
                    return Integer.valueOf(value.asIntegerValue().asInt());
                }
                if (!value.asIntegerValue().isInLongRange()) {
                    throw new IllegalArgumentException("MessagePack integer exceeds signed 64-bit range");
                }
                return Long.valueOf(value.asIntegerValue().asLong());

            case FLOAT:
                return value.asFloatValue().toDouble();

            case STRING:
                return value.asStringValue().asString();

            case BINARY:
                return value.asBinaryValue().asByteArray();

            case ARRAY:
                return decodeArray(value.asArrayValue(), depth);

            case MAP:
                return decodeMap(value, depth);

            case EXTENSION:
                throw new UnsupportedMsgPackDataTypeException();
            default:
                throw new IllegalArgumentException("Unsupported data type");
        }
    }

    private static MsgPackMap decodeMap(Value value, int depth) {
        checkDepth(depth);
        MapValue mapValue = value.asMapValue();
        checkCollectionSize(mapValue.size());
        MsgPackMap result = new MsgPackMap();
        for (Map.Entry<Value, Value> entry :
                mapValue.entrySet()) {
            if (!entry.getKey().isStringValue()) {
                throw new IllegalArgumentException("MessagePack map keys must be strings");
            }
            result.put(entry.getKey().asStringValue().asString(), decodeValue(entry.getValue(), depth + 1));
        }
        return result;
    }

    private static Object decodeArray(ArrayValue array, int depth) {
        checkDepth(depth);
        checkCollectionSize(array.size());
        if (array.size() == 0) {
            return new Object[0];
        }
        checkDepth(depth + 1);
        ValueType firstType = array.get(0).getValueType();
        boolean homogeneous = true;
        for (int i = 1; i < array.size(); i++) {
            if (array.get(i).getValueType() != firstType) {
                homogeneous = false;
                break;
            }
        }
        if (homogeneous && firstType == ValueType.BOOLEAN) {
            boolean[] result = new boolean[array.size()];
            for (int i = 0; i < result.length; i++) {
                result[i] = array.get(i).asBooleanValue().getBoolean();
            }
            return result;
        }
        if (homogeneous && firstType == ValueType.STRING) {
            String[] result = new String[array.size()];
            for (int i = 0; i < result.length; i++) {
                result[i] = array.get(i).asStringValue().asString();
            }
            return result;
        }
        if (homogeneous && firstType == ValueType.INTEGER) {
            boolean fitsInt = true;
            for (int i = 0; i < array.size(); i++) {
                if (!array.get(i).asIntegerValue().isInIntRange()) {
                    fitsInt = false;
                    break;
                }
            }
            if (fitsInt) {
                int[] result = new int[array.size()];
                for (int i = 0; i < result.length; i++) {
                    result[i] = array.get(i).asIntegerValue().asInt();
                }
                return result;
            }
            long[] result = new long[array.size()];
            for (int i = 0; i < result.length; i++) {
                if (!array.get(i).asIntegerValue().isInLongRange()) {
                    throw new IllegalArgumentException("MessagePack integer exceeds signed 64-bit range");
                }
                result[i] = array.get(i).asIntegerValue().asLong();
            }
            return result;
        }
        if (homogeneous && firstType == ValueType.FLOAT) {
            double[] result = new double[array.size()];
            for (int i = 0; i < result.length; i++) {
                result[i] = array.get(i).asFloatValue().toDouble();
            }
            return result;
        }
        Object[] result = new Object[array.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = decodeValue(array.get(i), depth + 1);
        }
        return result;
    }

    private static void checkDepth(int depth) {
        if (depth > MAX_NESTING_DEPTH) {
            throw new IllegalArgumentException("MessagePack nesting is too deep");
        }
    }

    private static void checkCollectionSize(int size) {
        if (size < 0 || size > MAX_COLLECTION_SIZE) {
            throw new IllegalArgumentException("MessagePack collection is too large: " + size);
        }
    }
}
