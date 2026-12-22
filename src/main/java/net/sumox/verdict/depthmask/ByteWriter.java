package net.sumox.verdict.depthmask;

import java.util.Arrays;

/** Writes the raw data of a packet. */
final class ByteWriter {
    private byte[] bytes;
    private int size;

    ByteWriter(int capacity) {
        bytes = new byte[Math.max(16, capacity)];
    }

    ByteWriter writeByte(int value) {
        reserve(1);
        bytes[size++] = (byte) value;
        return this;
    }

    ByteWriter writeShort(int value) {
        return writeByte(value >> 8).writeByte(value);
    }

    ByteWriter writeInt(int value) {
        return writeShort(value >> 16).writeShort(value);
    }

    ByteWriter writeLong(long value) {
        return writeInt((int) (value >> 32)).writeInt((int) value);
    }

    ByteWriter writeVarInt(int value) {
        return writeVarLong(value & 0xFFFFFFFFL);
    }

    ByteWriter writeVarLong(long value) {
        long rest = value;
        while ((rest & ~0x7FL) != 0) {
            writeByte((int) (rest & 0x7F) | 0x80);
            rest >>>= 7;
        }
        return writeByte((int) rest);
    }

    ByteWriter writeBytes(byte[] value) {
        return writeBytes(value, 0, value.length);
    }

    ByteWriter writeBytes(byte[] value, int from, int to) {
        reserve(to - from);
        System.arraycopy(value, from, bytes, size, to - from);
        size += to - from;
        return this;
    }

    byte[] toByteArray() {
        return Arrays.copyOf(bytes, size);
    }

    private void reserve(int extra) {
        if (size + extra > bytes.length) {
            bytes = Arrays.copyOf(bytes, Math.max(size + extra, bytes.length * 2));
        }
    }
}
