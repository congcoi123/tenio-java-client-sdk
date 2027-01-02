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

package com.tenio.client.data;


/**
 * Self-definition data types.
 */
public enum DataType {

    /**
     * Uses the internal Zero serialization mechanism.
     */
    ZERO((byte) 0),
    /**
     * Uses the MsgPack tool.
     */
    MSG_PACK((byte) 1);

    /**
     * Setup-time reverse lookup indexed by explicit wire tag; never changed after initialization.
     */
    private static final DataType[] BY_VALUE = new DataType[values().length];

    static {
        for (DataType type : values()) {
            int tag = type.getValue();
            if (tag < 0 || tag >= BY_VALUE.length || BY_VALUE[tag] != null) {
                throw new IllegalStateException("Duplicate or invalid wire tag: " + tag);
            }
            BY_VALUE[tag] = type;
        }
    }

    private final byte value;

    DataType(byte value) {
        this.value = value;
    }

    /**
     * Retrieves a type by using its value.
     *
     * @param value the value in <code>byte</code>
     * @return the corresponding {@link DataType} if available, otherwise <code>null</code>
     */
    public static DataType getByValue(byte value) {
        return value >= 0 && value < BY_VALUE.length ? BY_VALUE[value] : null;
    }

    /**
     * Fetches the type's value.
     *
     * @return the type's value in <code>byte</code> type
     */
    public final byte getValue() {
        return this.value;
    }

    @Override
    public final String toString() {
        return name();
    }
}
