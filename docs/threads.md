# Threads and data ownership

Verdict runs on Paper, which has one main thread, and on Folia, where every region has its own. The rules below work on
both, so there is no separate code for either.

| Data                                                 | Class                 | Owner                                    |
|------------------------------------------------------|-----------------------|------------------------------------------|
| What a client sees and claims                        | `ClientState`         | Its own monitor, see below               |
| Checks, violation levels and exemptions of a player  | `PlayerData`          | The monitor of the player's `ClientState` |
| Permissions, items and other server state            | `PlayerSnapshot`      | Nobody: immutable, replaced every tick   |
| Chunk sections                                       | `BlockSection`        | Nobody: immutable, shared by all players |
| Places to move players back to                       | `SetbackService`      | The region thread that owns the player   |
| Settings                                             | `VerdictConfig`       | Nobody: immutable, replaced on reload    |
| The real world, entities and players                 | Bukkit                | The region thread that owns them         |

## Rules

1. **Packets of a player are handled in order on that player's network thread.** For each packet, the client state is
   updated first and then the checks run, both while holding the `ClientState` monitor. So a check always sees the state
   that belongs to its packet.
2. **Never touch the real world, an entity or a player on a network thread.** Use the `ClientState`, or read the
   `PlayerSnapshot` that the player's region thread copies every tick.
3. **To do something to a player, schedule it** with `VerdictScheduler`. It runs on the thread that owns the player, also
   after the player moves to another region.
4. **Hold only one player's monitor at a time**, and never wait for another thread while holding it. That makes a deadlock
   impossible.

The monitor is almost never contended. It exists for `/verdict debug`, for reloads, and because other plugins can send
packets from their own threads.

## Knowing what the client has seen

A packet takes time to arrive, so the client is always a little behind the server. Verdict sends a ping before a change
and another one afterwards. The client answers pings in order, together with everything else it handles:

- Before the first answer, the client can't have handled the change.
- Between the two answers, it can go either way. Checks must accept both the old and the new state.
- After the second answer, the client has handled the change.

Changes within 10 ms share a ping. An idle player gets one ping per second.

If a client leaves a ping unanswered for 30 seconds, Verdict stops trusting its state and doesn't check the player until
all answers have arrived.

## When a block is unknown

`ClientWorld` returns `Blocks.UNKNOWN` instead of guessing. Checks must never treat that as air. It happens when:

- the chunk isn't loaded for the client
- the block is changing right now, as described above
- the player just broke, placed or used something there, until the server confirms it
- a piston is moving within 13 blocks, because the client moves those blocks by itself
- a falling block just started or landed there, on Minecraft 26.3 and newer
