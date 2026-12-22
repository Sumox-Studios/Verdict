package net.sumox.verdict.world;

import java.util.Arrays;

/** A small map from a block's position in its chunk to its state. Uses far less memory than a HashMap. */
final class BlockOverrides {
    /** Returned when there is no override. */
    static final int NONE = Integer.MIN_VALUE;

    private static final int FREE = -1;

    private int[] keys = new int[8];
    private int[] states = new int[8];
    private int size;

    BlockOverrides() {
        Arrays.fill(keys, FREE);
    }

    int get(int key) {
        int slot = slot(keys, key);
        return keys[slot] == FREE ? NONE : states[slot];
    }

    void put(int key, int state) {
        int slot = slot(keys, key);
        if (keys[slot] == FREE) {
            if (++size * 2 > keys.length) {
                grow();
                slot = slot(keys, key);
            }
            keys[slot] = key;
        }
        states[slot] = state;
    }

    int size() {
        return size;
    }

    void forEach(Visitor visitor) {
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] != FREE) {
                visitor.visit(keys[i], states[i]);
            }
        }
    }

    private void grow() {
        int[] newKeys = new int[keys.length * 2];
        int[] newStates = new int[newKeys.length];
        Arrays.fill(newKeys, FREE);
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] != FREE) {
                int slot = slot(newKeys, keys[i]);
                newKeys[slot] = keys[i];
                newStates[slot] = states[i];
            }
        }
        keys = newKeys;
        states = newStates;
    }

    /** The slot that holds the key, or the free slot where it belongs. The map is never full. */
    private static int slot(int[] keys, int key) {
        int slot = key * 0x9E3779B9 >>> 8 & keys.length - 1;
        while (keys[slot] != FREE && keys[slot] != key) {
            slot = slot + 1 & keys.length - 1;
        }
        return slot;
    }

    interface Visitor {
        void visit(int key, int state);
    }
}
