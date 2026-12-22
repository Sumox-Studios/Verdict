package net.sumox.verdict.depthmask;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;

/** Reads the raw data of a packet. Much cheaper than building objects for data that is only passed on. */
final class ByteReader {
    private static final VarHandle SHORT = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle INT = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final VarHandle LONG = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);

    // The types of an NBT tag.
    private static final int NBT_END = 0;
    private static final int NBT_BYTE = 1;
    private static final int NBT_SHORT = 2;
    private static final int NBT_INT = 3;
    private static final int NBT_LONG = 4;
    private static final int NBT_FLOAT = 5;
    private static final int NBT_DOUBLE = 6;
    private static final int NBT_BYTES = 7;
    private static final int NBT_STRING = 8;
    private static final int NBT_LIST = 9;
    private static final int NBT_COMPOUND = 10;
    private static final int NBT_INTS = 11;
    private static final int NBT_LONGS = 12;
    private static final int MAX_NBT_DEPTH = 512;

    private final byte[] bytes;
    private int position;

    ByteReader(byte[] bytes) {
        this.bytes = bytes;
    }

    int position() {
        return position;
    }

    int remaining() {
        return bytes.length - position;
    }

    byte readByte() {
        return bytes[position++];
    }

    short readShort() {
        short value = (short) SHORT.get(bytes, position);
        position += Short.BYTES;
        return value;
    }

    int readInt() {
        int value = (int) INT.get(bytes, position);
        position += Integer.BYTES;
        return value;
    }

    long readLong() {
        long value = (long) LONG.get(bytes, position);
        position += Long.BYTES;
        return value;
    }

    int readVarInt() {
        return (int) readVarLong();
    }

    long readVarLong() {
        long value = 0;
        for (int shift = 0; shift < Long.SIZE; shift += 7) {
            byte next = bytes[position++];
            value |= (next & 0x7FL) << shift;
            if (next >= 0) {
                return value;
            }
        }
        throw new IllegalArgumentException("Number is too long");
    }

    /** Reads a length. Every entry takes at least one byte, so a longer list can't be valid. */
    int readCount() {
        int count = readVarInt();
        if (count < 0 || count > remaining()) {
            throw new IllegalArgumentException("Invalid length: " + count);
        }
        return count;
    }

    byte[] readBytes(int length) {
        byte[] result = slice(position, position + length);
        position += length;
        return result;
    }

    byte[] slice(int from, int to) {
        if (from < 0 || to > bytes.length || from > to) {
            throw new IndexOutOfBoundsException(to);
        }
        return Arrays.copyOfRange(bytes, from, to);
    }

    ByteReader skipInt() {
        skip(Integer.BYTES);
        return this;
    }

    /** Skips a velocity, which takes less space the smaller and rounder it is. */
    void skipVelocity() {
        int first = readByte();
        if (first != 0) {
            skip(5);
            if ((first & 4) != 0) {
                readVarInt();
            }
        }
    }

    /** Skips a tag without a name, the way packets contain them. */
    void skipNbt() {
        skipNbt(readByte(), 0);
    }

    private void skipNbt(int type, int depth) {
        if (depth > MAX_NBT_DEPTH) {
            throw new IllegalArgumentException("NBT is nested too deep");
        }
        switch (type) {
            case NBT_END -> {
                // Means there is no tag.
            }
            case NBT_BYTE -> skip(Byte.BYTES);
            case NBT_SHORT -> skip(Short.BYTES);
            case NBT_INT, NBT_FLOAT -> skip(Integer.BYTES);
            case NBT_LONG, NBT_DOUBLE -> skip(Long.BYTES);
            case NBT_BYTES -> skip(readInt());
            case NBT_STRING -> skip(readShort() & 0xFFFF);
            case NBT_LIST -> {
                int element = readByte();
                int length = readInt();
                for (int i = 0; i < length; i++) {
                    skipNbt(element, depth + 1);
                }
            }
            case NBT_COMPOUND -> {
                int element = readByte();
                while (element != NBT_END) {
                    skip(readShort() & 0xFFFF);
                    skipNbt(element, depth + 1);
                    element = readByte();
                }
            }
            case NBT_INTS -> skip(Math.multiplyExact(readInt(), Integer.BYTES));
            case NBT_LONGS -> skip(Math.multiplyExact(readInt(), Long.BYTES));
            default -> throw new IllegalArgumentException("Unknown NBT type: " + type);
        }
    }

    private void skip(int length) {
        if (length < 0 || length > remaining()) {
            throw new IndexOutOfBoundsException(length);
        }
        position += length;
    }
}
