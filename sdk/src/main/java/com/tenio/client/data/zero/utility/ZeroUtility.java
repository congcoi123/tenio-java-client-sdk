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

package com.tenio.client.data.zero.utility;

import com.tenio.client.data.DataCollection;
import com.tenio.client.data.zero.ZeroArray;
import com.tenio.client.data.zero.ZeroElement;
import com.tenio.client.data.zero.ZeroMap;
import com.tenio.client.data.zero.ZeroType;
import com.tenio.client.data.zero.implement.ZeroArrayImpl;
import com.tenio.client.data.zero.implement.ZeroElementImpl;
import com.tenio.client.data.zero.implement.ZeroMapImpl;
import com.tenio.client.internal.Utf8;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.Set;

/**
 * Encodes and decodes Zero collections using the TenIO Common wire format.
 * Strings and map keys use UTF-8. Payloads are limited to 16 MiB, binary values to 8 MiB,
 * and short-prefixed lengths to 32,767. The root collection has depth zero and permits
 * at most 64 nested collection levels. Invalid payloads are rejected.
 */
public final class ZeroUtility {

    /**
     * Number of bytes in a Zero wire type tag.
     */
    private static final int TYPE_TAG_BYTES = 1;
    /**
     * Number of bytes in one Zero byte or boolean value.
     */
    private static final int BYTE_VALUE_BYTES = 1;
    /**
     * Encoded Zero short value size, in bytes.
     */
    private static final int SHORT_VALUE_BYTES = Short.SIZE / Byte.SIZE;
    /**
     * Encoded Zero integer value size, in bytes.
     */
    private static final int INTEGER_VALUE_BYTES = Integer.SIZE / Byte.SIZE;
    /**
     * Encoded Zero long value size, in bytes.
     */
    private static final int LONG_VALUE_BYTES = Long.SIZE / Byte.SIZE;
    /**
     * Encoded Zero float value size, in bytes.
     */
    private static final int FLOAT_VALUE_BYTES = Float.SIZE / Byte.SIZE;
    /**
     * Encoded Zero double value size, in bytes.
     */
    private static final int DOUBLE_VALUE_BYTES = Double.SIZE / Byte.SIZE;
    /**
     * Encoded length field width for Zero string, in bytes.
     */
    private static final int STRING_LENGTH_BYTES = SHORT_VALUE_BYTES;
    /**
     * Encoded length field width for Zero collection, in bytes.
     */
    private static final int COLLECTION_LENGTH_BYTES = SHORT_VALUE_BYTES;
    /**
     * Encoded length field width for Zero byte array, in bytes.
     */
    private static final int BYTE_ARRAY_LENGTH_BYTES = INTEGER_VALUE_BYTES;
    /**
     * Encoded Zero collection type tag and signed-short element count.
     */
    private static final int COLLECTION_HEADER_BYTES = TYPE_TAG_BYTES + COLLECTION_LENGTH_BYTES;
    /**
     * Power-of-two growth shift for the bounded Zero output buffer.
     */
    private static final int BUFFER_GROWTH_SHIFT = 1;
    /**
     * Initial Zero encoder buffer capacity, in bytes.
     */
    private static final int BUFFER_CHUNK_BYTES = 512;
    /**
     * Encoded Zero short size, in bytes.
     */
    private static final int ENCODE_SHORT_BYTES = TYPE_TAG_BYTES + SHORT_VALUE_BYTES;
    /**
     * Encoded Zero integer size, in bytes.
     */
    private static final int ENCODE_INTEGER_BYTES = TYPE_TAG_BYTES + INTEGER_VALUE_BYTES;
    /**
     * Encoded Zero long size, in bytes.
     */
    private static final int ENCODE_LONG_BYTES = TYPE_TAG_BYTES + LONG_VALUE_BYTES;
    /**
     * Encoded Zero float size, in bytes.
     */
    private static final int ENCODE_FLOAT_BYTES = TYPE_TAG_BYTES + FLOAT_VALUE_BYTES;
    /**
     * Encoded Zero double size, in bytes.
     */
    private static final int ENCODE_DOUBLE_BYTES = TYPE_TAG_BYTES + DOUBLE_VALUE_BYTES;
    /**
     * Encoded Zero header string size, in bytes.
     */
    private static final int ENCODE_HEADER_STRING_BYTES = TYPE_TAG_BYTES + STRING_LENGTH_BYTES;
    /**
     * Encoded Zero header boolean array size, in bytes.
     */
    private static final int ENCODE_HEADER_BOOLEAN_ARRAY_BYTES = COLLECTION_HEADER_BYTES;
    /**
     * Encoded Zero header byte array size, in bytes.
     */
    private static final int ENCODE_HEADER_BYTE_ARRAY_BYTES = TYPE_TAG_BYTES + BYTE_ARRAY_LENGTH_BYTES;
    /**
     * Encoded Zero header numeric array size, in bytes.
     */
    private static final int ENCODE_HEADER_NUMERIC_ARRAY_BYTES = COLLECTION_HEADER_BYTES;
    /**
     * Encoded Zero header string array size, in bytes.
     */
    private static final int ENCODE_HEADER_STRING_ARRAY_BYTES = COLLECTION_HEADER_BYTES;
    /**
     * Maximum complete native Zero serialization size, in bytes.
     */
    private static final int MAX_MESSAGE_BYTES = 16 * 1024 * 1024;
    /**
     * Maximum bytes in a single Zero binary value.
     */
    private static final int MAX_BINARY_BYTES = 8 * 1024 * 1024;
    /**
     * Maximum nested collection/value depth permitted by the wire codec.
     */
    private static final int MAX_NESTING_DEPTH = 64;
    /**
     * Largest nonnegative length representable by a signed Zero short.
     */
    private static final int MAX_SHORT_LENGTH = Short.MAX_VALUE;

    private ZeroUtility() {
        throw new UnsupportedOperationException("This class does not support to create an instance");
    }

    /**
     * Creates a new instance of {@link ZeroElement} class.
     *
     * @param type the type of element in {@link ZeroType}
     * @param data the data of element in variety of types
     * @return new instance of zero element
     * @see Boolean
     * @see Byte
     * @see Short
     * @see Integer
     * @see Long
     * @see Float
     * @see Double
     * @see String
     * @see Collection
     * @see ZeroArray
     * @see ZeroMap
     */
    public static ZeroElement newZeroElement(ZeroType type, Object data) {
        return new ZeroElementImpl(type, data);
    }

    /**
     * Creates a new instance of {@link ZeroArray} class.
     *
     * @return new instance of zero array
     */
    public static ZeroArray newZeroArray() {
        return new ZeroArrayImpl();
    }

    /**
     * Creates a new instance of {@link ZeroMap} class.
     *
     * @return new instance of zero map
     */
    public static ZeroMap newZeroMap() {
        return new ZeroMapImpl();
    }

    /**
     * Deserializes a stream of bytes to a zero collection.
     *
     * @param binaries the stream of bytes
     * @return a new zero collection instance
     * @throws IllegalArgumentException if the payload is null, malformed, oversized or has trailing bytes
     */
    public static DataCollection binariesToCollection(byte[] binaries) {
        validatePayload(binaries);
        ZeroType type = ZeroType.getByValue(binaries[0]);
        if (type == ZeroType.ZERO_MAP) {
            return binariesToMap(binaries);
        }
        if (type == ZeroType.ZERO_ARRAY) {
            return binariesToArray(binaries);
        }
        throw new IllegalArgumentException("Zero payload must contain a map or array");
    }

    /**
     * Deserializes a stream of bytes to a zero array.
     *
     * @param binaries the stream of bytes
     * @return a new zero array instance
     * @throws IllegalArgumentException if the payload is null, malformed, oversized or has trailing bytes
     */
    public static ZeroArray binariesToArray(byte[] binaries) {
        validatePayload(binaries);
        try {
            ByteBuffer buffer = ByteBuffer.wrap(binaries).order(ByteOrder.BIG_ENDIAN);
            ZeroArray result = decodeZeroArray(buffer, 0);
            requireFullyConsumed(buffer);
            return result;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Malformed ZeroArray payload", exception);
        }
    }

    /**
     * Deserializes a stream of bytes to a zero map.
     *
     * @param binaries the stream of bytes
     * @return a new zero map instance
     * @throws IllegalArgumentException if the payload is null, malformed, oversized or has trailing bytes
     */
    public static ZeroMap binariesToMap(byte[] binaries) {
        validatePayload(binaries);
        try {
            ByteBuffer buffer = ByteBuffer.wrap(binaries).order(ByteOrder.BIG_ENDIAN);
            ZeroMap result = decodeZeroMap(buffer, 0);
            requireFullyConsumed(buffer);
            return result;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Malformed ZeroMap payload", exception);
        }
    }

    /**
     * Serialize a map to a stream of bytes.
     *
     * @param map the map
     * @return the stream of bytes converted from the map
     * @throws IllegalArgumentException if the map is null or violates a protocol limit
     */
    public static byte[] mapToBinaries(ZeroMap map) {
        return mapToBinaries(map, MAX_MESSAGE_BYTES);
    }

    /**
     * Serializes a native map without exceeding a caller's smaller packet bound.
     *
     * @param map native Zero map
     * @param maximumBytes positive encoded byte limit no larger than the wire limit
     * @return complete encoded map
     * @throws IllegalArgumentException if the map or bound is invalid
     * @since 1.0.1
     */
    public static byte[] mapToBinaries(ZeroMap map, int maximumBytes) {
        validateOutputBound(maximumBytes);
        if (map == null) {
            throw new IllegalArgumentException("ZeroMap must not be null");
        }
        ByteBuffer buffer = ByteBuffer.allocate(Math.min(BUFFER_CHUNK_BYTES, maximumBytes));
        buffer = encodeZeroMap(maximumBytes, buffer, map, 0);
        return toByteArray(buffer);
    }

    private static ByteBuffer encodeZeroMap(int maximumBytes, ByteBuffer buffer, ZeroMap map, int depth) {
        checkDepth(depth);
        checkShortLength(map.size(), "map");
        buffer = ensureCapacity(maximumBytes, buffer, COLLECTION_HEADER_BYTES);
        buffer.put((byte) ZeroType.ZERO_MAP.getValue());
        buffer.putShort((short) map.size());

        Set<String> keys = map.getKeys();
        for (String key : keys) {
            ZeroElement zeroElement = map.getZeroElement(key);
            buffer = encodeZeroMapKey(maximumBytes, buffer, key);
            if (zeroElement == null) {
                throw new IllegalArgumentException("Zero collection element must not be null");
            }
            buffer = encodeElement(maximumBytes, buffer, zeroElement.getType(), zeroElement.getData(), depth);
        }

        return buffer;
    }

    /**
     * Serializes an array to a stream of bytes.
     *
     * @param array the array
     * @return the stream of bytes converted from the array
     * @throws IllegalArgumentException if the array is null or violates a protocol limit
     */
    public static byte[] arrayToBinaries(ZeroArray array) {
        return arrayToBinaries(array, MAX_MESSAGE_BYTES);
    }

    /**
     * Serializes a native array without exceeding a caller's smaller packet bound.
     *
     * @param array native Zero array
     * @param maximumBytes positive encoded byte limit no larger than the wire limit
     * @return complete encoded array
     * @throws IllegalArgumentException if the array or bound is invalid
     * @since 1.0.1
     */
    public static byte[] arrayToBinaries(ZeroArray array, int maximumBytes) {
        validateOutputBound(maximumBytes);
        if (array == null) {
            throw new IllegalArgumentException("ZeroArray must not be null");
        }
        ByteBuffer buffer = ByteBuffer.allocate(Math.min(BUFFER_CHUNK_BYTES, maximumBytes));
        buffer = encodeZeroArray(maximumBytes, buffer, array, 0);
        return toByteArray(buffer);
    }

    private static ByteBuffer encodeZeroArray(int maximumBytes, ByteBuffer buffer, ZeroArray array, int depth) {
        checkDepth(depth);
        checkShortLength(array.size(), "array");
        buffer = ensureCapacity(maximumBytes, buffer, COLLECTION_HEADER_BYTES);
        buffer.put((byte) ZeroType.ZERO_ARRAY.getValue());
        buffer.putShort((short) array.size());

        for (Iterator<ZeroElement> iterator = array.iterator(); iterator.hasNext(); ) {
            ZeroElement zeroElement = iterator.next();
            if (zeroElement == null) {
                throw new IllegalArgumentException("Zero collection element must not be null");
            }
            buffer = encodeElement(maximumBytes, buffer, zeroElement.getType(), zeroElement.getData(), depth);
        }

        return buffer;
    }

    private static byte[] toByteArray(ByteBuffer buffer) {
        int position = buffer.position();
        byte[] result = new byte[position];
        buffer.flip();
        buffer.get(result, 0, position);
        return result;
    }

    private static ZeroElement decodeElement(ByteBuffer buffer, int depth) throws RuntimeException {
        checkDepth(depth);
        requireRemaining(buffer, TYPE_TAG_BYTES, "element type");
        byte headerByte = buffer.get();
        ZeroType type = ZeroType.getByValue(headerByte);
        if (type == null) {
            return null;
        }

        switch (type) {
            case NULL:
                return decodeNull();

            case BOOLEAN:
                return decodeBoolean(buffer);

            case BYTE:
                return decodeByte(buffer);

            case SHORT:
                return decodeShort(buffer);

            case INTEGER:
                return decodeInteger(buffer);

            case FLOAT:
                return decodeFloat(buffer);

            case LONG:
                return decodeLong(buffer);

            case DOUBLE:
                return decodeDouble(buffer);

            case STRING:
                return decodeString(buffer);

            case BOOLEAN_ARRAY:
                return decodeBooleanArray(buffer);

            case BYTE_ARRAY:
                return decodeByteArray(buffer);

            case SHORT_ARRAY:
                return decodeShortArray(buffer);

            case INTEGER_ARRAY:
                return decodeIntegerArray(buffer);

            case FLOAT_ARRAY:
                return decodeFloatArray(buffer);

            case LONG_ARRAY:
                return decodeLongArray(buffer);

            case DOUBLE_ARRAY:
                return decodeDoubleArray(buffer);

            case STRING_ARRAY:
                return decodeStringArray(buffer);

            case ZERO_ARRAY:
                buffer.position(buffer.position() - TYPE_TAG_BYTES);
                return newZeroElement(ZeroType.ZERO_ARRAY, decodeZeroArray(buffer, depth + 1));

            case ZERO_MAP:
                buffer.position(buffer.position() - TYPE_TAG_BYTES);
                return newZeroElement(ZeroType.ZERO_MAP, decodeZeroMap(buffer, depth + 1));

            default:
                throw new IllegalArgumentException("Unsupported data type");
        }
    }

    @SuppressWarnings("unchecked")
    private static ByteBuffer encodeElement(int maximumBytes, ByteBuffer buffer, ZeroType type,
            Object data, int depth) {
        if (type == null || (type != ZeroType.NULL && data == null)) {
            throw new IllegalArgumentException("Zero element type and value must be valid");
        }
        switch (type) {
            case NULL:
                buffer = encodeNull(maximumBytes, buffer);
                break;
            case BOOLEAN:
                buffer = encodeBoolean(maximumBytes, buffer, (Boolean) data);
                break;
            case BYTE:
                buffer = encodeByte(maximumBytes, buffer, (Byte) data);
                break;
            case SHORT:
                buffer = encodeShort(maximumBytes, buffer, (Short) data);
                break;
            case INTEGER:
                buffer = encodeInteger(maximumBytes, buffer, (Integer) data);
                break;
            case LONG:
                buffer = encodeLong(maximumBytes, buffer, (Long) data);
                break;
            case FLOAT:
                buffer = encodeFloat(maximumBytes, buffer, (Float) data);
                break;
            case DOUBLE:
                buffer = encodeDouble(maximumBytes, buffer, (Double) data);
                break;
            case STRING:
                buffer = encodeString(maximumBytes, buffer, (String) data);
                break;
            case BOOLEAN_ARRAY:
                buffer = encodeBooleanArray(maximumBytes, buffer, (Collection<Boolean>) data);
                break;
            case BYTE_ARRAY:
                buffer = encodeByteArray(maximumBytes, buffer, (byte[]) data);
                break;
            case SHORT_ARRAY:
                buffer = encodeShortArray(maximumBytes, buffer, (Collection<Short>) data);
                break;
            case INTEGER_ARRAY:
                buffer = encodeIntegerArray(maximumBytes, buffer, (Collection<Integer>) data);
                break;
            case LONG_ARRAY:
                buffer = encodeLongArray(maximumBytes, buffer, (Collection<Long>) data);
                break;
            case FLOAT_ARRAY:
                buffer = encodeFloatArray(maximumBytes, buffer, (Collection<Float>) data);
                break;
            case DOUBLE_ARRAY:
                buffer = encodeDoubleArray(maximumBytes, buffer, (Collection<Double>) data);
                break;
            case STRING_ARRAY:
                buffer = encodeStringArray(maximumBytes, buffer, (Collection<String>) data);
                break;
            case ZERO_ARRAY:
                buffer = encodeZeroArray(maximumBytes, buffer, (ZeroArray) data, depth + 1);
                break;
            case ZERO_MAP:
                buffer = encodeZeroMap(maximumBytes, buffer, (ZeroMap) data, depth + 1);
                break;
        }

        return buffer;
    }

    private static ZeroElement decodeNull() {
        return newZeroElement(ZeroType.NULL, null);
    }

    private static ZeroElement decodeBoolean(ByteBuffer buffer) {
        byte bool = buffer.get();
        Boolean data;

        if (bool == 0) {
            data = Boolean.FALSE;
        } else {
            if (bool != 1) {
                throw new IllegalStateException(String.format("Expected value of 0 or 1, but found: %d", bool));
            }
            data = Boolean.TRUE;
        }

        return newZeroElement(ZeroType.BOOLEAN, data);
    }

    private static ZeroElement decodeByte(ByteBuffer buffer) {
        byte data = buffer.get();
        return newZeroElement(ZeroType.BYTE, data);
    }

    private static ZeroElement decodeShort(ByteBuffer buffer) {
        short data = buffer.getShort();
        return newZeroElement(ZeroType.SHORT, data);
    }

    private static ZeroElement decodeInteger(ByteBuffer buffer) {
        int data = buffer.getInt();
        return newZeroElement(ZeroType.INTEGER, data);
    }

    private static ZeroElement decodeLong(ByteBuffer buffer) {
        long data = buffer.getLong();
        return newZeroElement(ZeroType.LONG, data);
    }

    private static ZeroElement decodeFloat(ByteBuffer buffer) {
        float data = buffer.getFloat();
        return newZeroElement(ZeroType.FLOAT, data);
    }

    private static ZeroElement decodeDouble(ByteBuffer buffer) {
        double data = buffer.getDouble();
        return newZeroElement(ZeroType.DOUBLE, data);
    }

    private static ZeroElement decodeString(ByteBuffer buffer) {
        requireRemaining(buffer, STRING_LENGTH_BYTES, "string length");
        short strLen = buffer.getShort();

        if (strLen < 0) {
            throw new IllegalStateException(String.format("The length of string is incorrect: %d", strLen));
        }

        requireRemaining(buffer, strLen, "string");
        byte[] strData = new byte[strLen];
        buffer.get(strData, 0, strLen);
        String data = Utf8.decode(strData);

        return newZeroElement(ZeroType.STRING, data);
    }

    private static ZeroElement decodeBooleanArray(ByteBuffer buffer) {
        short collectionSize = getCollectionSize(buffer);
        requireRemaining(buffer, collectionSize, "boolean array");
        ArrayList<Boolean> data = new ArrayList<>(collectionSize);

        for (int i = 0; i < collectionSize; ++i) {
            byte bool = buffer.get();
            if (bool == 0) {
                data.add(false);
            } else {
                if (bool != 1) {
                    throw new IllegalStateException(String.format("Expected value of 0 or 1, but found: %d", bool));
                }

                data.add(true);
            }
        }

        return newZeroElement(ZeroType.BOOLEAN_ARRAY, data);
    }

    private static ZeroElement decodeByteArray(ByteBuffer buffer) {
        requireRemaining(buffer, BYTE_ARRAY_LENGTH_BYTES, "byte array length");
        int arraySize = buffer.getInt();
        if (arraySize < 0 || arraySize > MAX_BINARY_BYTES) {
            throw new IllegalArgumentException("Invalid byte array size: " + arraySize);
        }
        requireRemaining(buffer, arraySize, "byte array");
        byte[] byteData = new byte[arraySize];
        buffer.get(byteData, 0, arraySize);

        return newZeroElement(ZeroType.BYTE_ARRAY, byteData);
    }

    private static ZeroElement decodeShortArray(ByteBuffer buffer) {
        short collectionSize = getCollectionSize(buffer);
        requireElements(buffer, collectionSize, SHORT_VALUE_BYTES, "short array");
        ArrayList<Short> data = new ArrayList<>(collectionSize);

        for (int i = 0; i < collectionSize; ++i) {
            short shortValue = buffer.getShort();
            data.add(shortValue);
        }

        return newZeroElement(ZeroType.SHORT_ARRAY, data);
    }

    private static ZeroElement decodeIntegerArray(ByteBuffer buffer) {
        short collectionSize = getCollectionSize(buffer);
        requireElements(buffer, collectionSize, INTEGER_VALUE_BYTES, "integer array");
        ArrayList<Integer> data = new ArrayList<>(collectionSize);

        for (int i = 0; i < collectionSize; ++i) {
            int intValue = buffer.getInt();
            data.add(intValue);
        }

        return newZeroElement(ZeroType.INTEGER_ARRAY, data);
    }

    private static ZeroElement decodeLongArray(ByteBuffer buffer) {
        short collectionSize = getCollectionSize(buffer);
        requireElements(buffer, collectionSize, LONG_VALUE_BYTES, "long array");
        ArrayList<Long> data = new ArrayList<>(collectionSize);

        for (int i = 0; i < collectionSize; ++i) {
            long longValue = buffer.getLong();
            data.add(longValue);
        }

        return newZeroElement(ZeroType.LONG_ARRAY, data);
    }

    private static ZeroElement decodeFloatArray(ByteBuffer buffer) {
        short collectionSize = getCollectionSize(buffer);
        requireElements(buffer, collectionSize, FLOAT_VALUE_BYTES, "float array");
        ArrayList<Float> data = new ArrayList<>(collectionSize);

        for (int i = 0; i < collectionSize; ++i) {
            float floatValue = buffer.getFloat();
            data.add(floatValue);
        }

        return newZeroElement(ZeroType.FLOAT_ARRAY, data);
    }

    private static ZeroElement decodeDoubleArray(ByteBuffer buffer) {
        short collectionSize = getCollectionSize(buffer);
        requireElements(buffer, collectionSize, DOUBLE_VALUE_BYTES, "double array");
        ArrayList<Double> data = new ArrayList<>(collectionSize);

        for (int i = 0; i < collectionSize; ++i) {
            double doubleValue = buffer.getDouble();
            data.add(doubleValue);
        }

        return newZeroElement(ZeroType.DOUBLE_ARRAY, data);
    }

    private static ZeroElement decodeStringArray(ByteBuffer buffer) {
        short collectionSize = getCollectionSize(buffer);
        ArrayList<String> data = new ArrayList<>(collectionSize);

        for (int i = 0; i < collectionSize; ++i) {
            requireRemaining(buffer, STRING_LENGTH_BYTES, "string array item length");
            short strLen = buffer.getShort();
            if (strLen < 0) {
                throw new IllegalStateException(String.format("The length of string is incorrect: %d", strLen));
            }

            requireRemaining(buffer, strLen, "string array item");
            byte[] strData = new byte[strLen];
            buffer.get(strData, 0, strLen);
            String stringValue = Utf8.decode(strData);
            data.add(stringValue);
        }

        return newZeroElement(ZeroType.STRING_ARRAY, data);
    }

    private static ZeroArray decodeZeroArray(ByteBuffer buffer, int depth) {
        checkDepth(depth);
        requireRemaining(buffer, COLLECTION_HEADER_BYTES, "ZeroArray header");
        ZeroArray zeroArray = newZeroArray();
        byte headerByte = buffer.get();

        if (ZeroType.getByValue(headerByte) != ZeroType.ZERO_ARRAY) {
            throw new IllegalStateException(String.format(
                            "Invalid ZeroType. Expected: %s, value: %d, but found: %s, value: %d",
                            ZeroType.ZERO_ARRAY,
                            ZeroType.ZERO_ARRAY.getValue(),
                            ZeroType.getByValue(headerByte) != null
                                    ? ZeroType.getByValue(headerByte).toString()
                                    : "null",
                            headerByte));
        }

        short arraySize = buffer.getShort();
        if (arraySize < 0) {
            throw new NegativeArraySizeException(String.format(
                    "Could not create an array with negative size value: %d", arraySize));
        }

        try {
            for (int i = 0; i < arraySize; ++i) {
                ZeroElement zeroElement = decodeElement(buffer, depth);
                if (zeroElement == null) {
                    throw new IllegalStateException(String.format("Unable to decode ZeroArray item at index: %d", i));
                }

                zeroArray.addZeroElement(zeroElement);
            }

            return zeroArray;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Malformed ZeroArray", exception);
        }
    }

    private static ZeroMap decodeZeroMap(ByteBuffer buffer, int depth) {
        checkDepth(depth);
        requireRemaining(buffer, COLLECTION_HEADER_BYTES, "ZeroMap header");
        ZeroMap zeroMap = newZeroMap();
        byte headerByte = buffer.get();

        if (ZeroType.getByValue(headerByte) != ZeroType.ZERO_MAP) {
            throw new IllegalStateException(String.format(
                            "Invalid ZeroType. Expected: %s, value: %d, but found: %s, value: %d",
                            ZeroType.ZERO_MAP,
                            ZeroType.ZERO_MAP.getValue(),
                            ZeroType.getByValue(headerByte),
                            headerByte));
        }

        short mapSize = buffer.getShort();
        if (mapSize < 0) {
            throw new NegativeArraySizeException(String.format(
                    "Could not create an object with negative size value: %d", mapSize));
        }

        try {
            for (int i = 0; i < mapSize; ++i) {
                requireRemaining(buffer, STRING_LENGTH_BYTES, "map key length");
                short keySize = buffer.getShort();
                if (keySize < 0) {
                    throw new IllegalArgumentException("Invalid map key size: " + keySize);
                }
                requireRemaining(buffer, keySize, "map key");
                byte[] keyData = new byte[keySize];
                buffer.get(keyData, 0, keyData.length);
                String key = Utf8.decode(keyData);
                if (zeroMap.containsKey(key)) {
                    throw new IllegalArgumentException("Duplicate Zero map key");
                }
                ZeroElement zeroElement = decodeElement(buffer, depth);

                if (zeroElement == null) {
                    throw new IllegalStateException(String.format(
                            "Unable to decode value for key: %s", Arrays.toString(keyData)));
                }

                zeroMap.putZeroElement(key, zeroElement);
            }

            return zeroMap;
        } catch (IllegalArgumentException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Malformed ZeroMap", exception);
        }
    }

    private static short getCollectionSize(ByteBuffer buffer) {
        requireRemaining(buffer, COLLECTION_LENGTH_BYTES, "collection length");
        short collectionSize = buffer.getShort();
        if (collectionSize < 0) {
            throw new NegativeArraySizeException(String.format(
                    "Could not create a collection with negative size value: %d", collectionSize));
        }

        return collectionSize;
    }

    private static ByteBuffer encodeNull(int maximumBytes, ByteBuffer buffer) {
        buffer = ensureCapacity(maximumBytes, buffer, TYPE_TAG_BYTES);
        buffer.put((byte) ZeroType.NULL.getValue());
        return buffer;
    }

    private static ByteBuffer encodeBoolean(int maximumBytes, ByteBuffer buffer, Boolean data) {
        buffer = ensureCapacity(maximumBytes, buffer, TYPE_TAG_BYTES + BYTE_VALUE_BYTES);
        buffer.put((byte) ZeroType.BOOLEAN.getValue());
        buffer.put((byte) (data ? 1 : 0));
        return buffer;
    }

    private static ByteBuffer encodeByte(int maximumBytes, ByteBuffer buffer, Byte data) {
        buffer = ensureCapacity(maximumBytes, buffer, TYPE_TAG_BYTES + BYTE_VALUE_BYTES);
        buffer.put((byte) ZeroType.BYTE.getValue());
        buffer.put(data);
        return buffer;
    }

    private static ByteBuffer encodeShort(int maximumBytes, ByteBuffer buffer, Short data) {
        buffer = ensureCapacity(maximumBytes, buffer, ENCODE_SHORT_BYTES);
        buffer.put((byte) ZeroType.SHORT.getValue());
        buffer.putShort(data);
        return buffer;
    }

    private static ByteBuffer encodeInteger(int maximumBytes, ByteBuffer buffer, Integer data) {
        buffer = ensureCapacity(maximumBytes, buffer, ENCODE_INTEGER_BYTES);
        buffer.put((byte) ZeroType.INTEGER.getValue());
        buffer.putInt(data);
        return buffer;
    }

    private static ByteBuffer encodeLong(int maximumBytes, ByteBuffer buffer, Long data) {
        buffer = ensureCapacity(maximumBytes, buffer, ENCODE_LONG_BYTES);
        buffer.put((byte) ZeroType.LONG.getValue());
        buffer.putLong(data);
        return buffer;
    }

    private static ByteBuffer encodeFloat(int maximumBytes, ByteBuffer buffer, Float data) {
        buffer = ensureCapacity(maximumBytes, buffer, ENCODE_FLOAT_BYTES);
        buffer.put((byte) ZeroType.FLOAT.getValue());
        buffer.putFloat(data);
        return buffer;
    }

    private static ByteBuffer encodeDouble(int maximumBytes, ByteBuffer buffer, Double data) {
        buffer = ensureCapacity(maximumBytes, buffer, ENCODE_DOUBLE_BYTES);
        buffer.put((byte) ZeroType.DOUBLE.getValue());
        buffer.putDouble(data);
        return buffer;
    }

    private static ByteBuffer encodeString(int maximumBytes, ByteBuffer buffer, String data) {
        if (data == null) {
            throw new IllegalArgumentException("String value must not be null");
        }
        checkShortLength(data.length(), "string");
        byte[] stringBytes = Utf8.encode(data);
        checkShortLength(stringBytes.length, "string");
        buffer = ensureCapacity(maximumBytes, buffer, ENCODE_HEADER_STRING_BYTES + stringBytes.length);
        buffer.put((byte) ZeroType.STRING.getValue());
        buffer.putShort((short) stringBytes.length);
        buffer.put(stringBytes);
        return buffer;
    }

    private static ByteBuffer encodeBooleanArray(int maximumBytes, ByteBuffer buffer, Collection<Boolean> data) {
        checkCollection(data, "boolean array");
        buffer = ensureCapacity(maximumBytes, buffer, ENCODE_HEADER_BOOLEAN_ARRAY_BYTES + data.size());
        buffer.put((byte) ZeroType.BOOLEAN_ARRAY.getValue());
        buffer.putShort((short) data.size());

        for (Boolean boolValue : data) {
            buffer.put((byte) (boolValue ? 1 : 0));
        }

        return buffer;
    }

    private static ByteBuffer encodeByteArray(int maximumBytes, ByteBuffer buffer, byte[] data) {
        if (data == null || data.length > MAX_BINARY_BYTES) {
            throw new IllegalArgumentException("Invalid byte array size");
        }
        buffer = ensureCapacity(maximumBytes, buffer, ENCODE_HEADER_BYTE_ARRAY_BYTES + data.length);
        buffer.put((byte) ZeroType.BYTE_ARRAY.getValue());
        buffer.putInt(data.length);
        buffer.put(data);
        return buffer;
    }

    private static ByteBuffer encodeShortArray(int maximumBytes, ByteBuffer buffer, Collection<Short> data) {
        checkCollection(data, "short array");
        buffer = ensureCapacity(maximumBytes, buffer,
                ENCODE_HEADER_NUMERIC_ARRAY_BYTES + SHORT_VALUE_BYTES * data.size());
        buffer.put((byte) ZeroType.SHORT_ARRAY.getValue());
        buffer.putShort((short) data.size());

        for (Short shortValue : data) {
            buffer.putShort(shortValue);
        }

        return buffer;
    }

    private static ByteBuffer encodeIntegerArray(int maximumBytes, ByteBuffer buffer, Collection<Integer> data) {
        checkCollection(data, "integer array");
        buffer = ensureCapacity(maximumBytes, buffer,
                ENCODE_HEADER_NUMERIC_ARRAY_BYTES + INTEGER_VALUE_BYTES * data.size());
        buffer.put((byte) ZeroType.INTEGER_ARRAY.getValue());
        buffer.putShort((short) data.size());

        for (Integer integerValue : data) {
            buffer.putInt(integerValue);
        }

        return buffer;
    }

    private static ByteBuffer encodeLongArray(int maximumBytes, ByteBuffer buffer, Collection<Long> data) {
        checkCollection(data, "long array");
        buffer = ensureCapacity(maximumBytes, buffer,
                ENCODE_HEADER_NUMERIC_ARRAY_BYTES + LONG_VALUE_BYTES * data.size());
        buffer.put((byte) ZeroType.LONG_ARRAY.getValue());
        buffer.putShort((short) data.size());

        for (Long longValue : data) {
            buffer.putLong(longValue);
        }

        return buffer;
    }

    private static ByteBuffer encodeFloatArray(int maximumBytes, ByteBuffer buffer, Collection<Float> data) {
        checkCollection(data, "float array");
        buffer = ensureCapacity(maximumBytes, buffer,
                ENCODE_HEADER_NUMERIC_ARRAY_BYTES + FLOAT_VALUE_BYTES * data.size());
        buffer.put((byte) ZeroType.FLOAT_ARRAY.getValue());
        buffer.putShort((short) data.size());

        for (Float floatValue : data) {
            buffer.putFloat(floatValue);
        }

        return buffer;
    }

    private static ByteBuffer encodeDoubleArray(int maximumBytes, ByteBuffer buffer, Collection<Double> data) {
        checkCollection(data, "double array");
        buffer = ensureCapacity(maximumBytes, buffer,
                ENCODE_HEADER_NUMERIC_ARRAY_BYTES + DOUBLE_VALUE_BYTES * data.size());
        buffer.put((byte) ZeroType.DOUBLE_ARRAY.getValue());
        buffer.putShort((short) data.size());

        for (Double doubleValue : data) {
            buffer.putDouble(doubleValue);
        }

        return buffer;
    }

    private static ByteBuffer encodeStringArray(int maximumBytes, ByteBuffer buffer, Collection<String> collection) {
        checkCollection(collection, "string array");
        buffer = ensureCapacity(maximumBytes, buffer, ENCODE_HEADER_STRING_ARRAY_BYTES);
        buffer.put((byte) ZeroType.STRING_ARRAY.getValue());
        buffer.putShort((short) collection.size());

        for (String item : collection) {
            if (item == null) {
                throw new IllegalArgumentException("String array items must not be null");
            }
            checkShortLength(item.length(), "string array item");
            byte[] bytes = Utf8.encode(item);
            checkShortLength(bytes.length, "string array item");
            buffer = ensureCapacity(maximumBytes, buffer, STRING_LENGTH_BYTES + bytes.length);
            buffer.putShort((short) bytes.length);
            buffer.put(bytes);
        }

        return buffer;
    }

    private static ByteBuffer encodeZeroMapKey(int maximumBytes, ByteBuffer buffer, String key) {
        if (key == null) {
            throw new IllegalArgumentException("Map key must not be null");
        }
        checkShortLength(key.length(), "map key");
        byte[] keyBytes = Utf8.encode(key);
        checkShortLength(keyBytes.length, "map key");
        buffer = ensureCapacity(maximumBytes, buffer, STRING_LENGTH_BYTES + keyBytes.length);
        buffer.putShort((short) keyBytes.length);
        buffer.put(keyBytes);
        return buffer;
    }

    private static ByteBuffer ensureCapacity(int maximumBytes, ByteBuffer buffer, int additionalBytes) {
        long required = (long) buffer.position() + additionalBytes;
        if (additionalBytes < 0 || required > maximumBytes) {
            throw new IllegalArgumentException("Encoded Zero payload exceeds maximum size");
        }
        if (buffer.remaining() < additionalBytes) {
            long doubled = (long) buffer.capacity() << BUFFER_GROWTH_SHIFT;
            int newCapacity = (int) Math.min(maximumBytes, Math.max(doubled, required));
            ByteBuffer newBuffer = ByteBuffer.allocate(newCapacity);
            buffer.flip();
            newBuffer.put(buffer);
            buffer = newBuffer;
        }
        return buffer;
    }

    private static void validateOutputBound(int maximumBytes) {
        if (maximumBytes < COLLECTION_HEADER_BYTES || maximumBytes > MAX_MESSAGE_BYTES) {
            throw new IllegalArgumentException("Invalid Zero output byte limit");
        }
    }

    private static void validatePayload(byte[] binaries) {
        if (binaries == null || binaries.length < COLLECTION_HEADER_BYTES || binaries.length > MAX_MESSAGE_BYTES) {
            throw new IllegalArgumentException("Zero payload size is invalid");
        }
    }

    private static void requireFullyConsumed(ByteBuffer buffer) {
        if (buffer.hasRemaining()) {
            throw new IllegalArgumentException("Trailing bytes are not allowed in a Zero payload");
        }
    }

    private static void requireRemaining(ByteBuffer buffer, int bytes, String description) {
        if (bytes < 0 || buffer.remaining() < bytes) {
            throw new IllegalArgumentException("Insufficient bytes for " + description);
        }
    }

    private static void requireElements(ByteBuffer buffer, int elements, int bytesPerElement, String description) {
        long required = (long) elements * bytesPerElement;
        if (required > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid size for " + description);
        }
        requireRemaining(buffer, (int) required, description);
    }

    private static void checkDepth(int depth) {
        if (depth > MAX_NESTING_DEPTH) {
            throw new IllegalArgumentException("Zero payload nesting is too deep");
        }
    }

    private static void checkShortLength(int size, String description) {
        if (size < 0 || size > MAX_SHORT_LENGTH) {
            throw new IllegalArgumentException(description + " exceeds the protocol limit: " + size);
        }
    }

    private static void checkCollection(Collection<?> collection, String description) {
        if (collection == null) {
            throw new IllegalArgumentException(description + " must not be null");
        }
        checkShortLength(collection.size(), description);
    }
}
