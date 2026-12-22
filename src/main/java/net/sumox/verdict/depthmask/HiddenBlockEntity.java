package net.sumox.verdict.depthmask;

/**
 * The data of a block entity, like a sign or a spawner, the way it is written in packets.
 *
 * @param type the ID of its type
 * @param nbt its data, never empty
 */
record HiddenBlockEntity(int type, byte[] nbt) {}
