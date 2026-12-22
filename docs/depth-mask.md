# Depth Mask

Depth Mask stops ESP, freecam and xray from showing what is below the deepslate layer. Players above it only get solid
deepslate from the server, so there is nothing for a cheat to find: no caves, bases, chests, spawners, mobs or players.
Other plugins call this anti-freecam or anti-ESP.

Normal players don't notice it, because everything is there before they can see or touch it.

## What is hidden

| Data                                    | What a player above gets                                                  |
|-----------------------------------------|---------------------------------------------------------------------------|
| Blocks                                  | Deepslate everywhere, and normal bedrock at the bottom                     |
| Chests, spawners, signs and so on       | Nothing                                                                   |
| Light                                   | Darkness                                                                  |
| Heightmaps                              | Never lower than the hidden part                                          |
| Block changes and mining cracks         | Nothing                                                                   |
| Players, mobs, items, frames, minecarts | Nothing. Players stay in the tab list                                     |
| Particles                               | Nothing                                                                   |
| Sounds                                  | Still there, because a normal player can hear them too                    |
| Explosions and broken blocks            | The sound, but not the size of the explosion or which block it was        |

The real world never changes. Verdict edits the copy of each packet that goes to one player.

## When it is shown

- **Going down.** Below Y 24 a player gets everything in view distance, 24 blocks before the first hidden block. Falling
  fast, a high ping and an ender pearl that flies ahead all show it earlier.
- **Going up.** It is hidden again after 10 seconds above Y 32, so moving around the limit doesn't switch it on and off.
  Verdict first checks which caves the player is looking into, and keeps those.
- **Looking down.** Caves, ravines and shafts that a player can see from above are shown. Verdict checks this from the
  eyes and from the places where the F5 camera can be, and shows too much rather than too little.
- **Teleporting, joining and respawning.** The destination decides before its chunks are sent. Someone who logs in at an
  underground base sees it right away.
- **Never hidden** from spectators and players with `verdict.bypass.depthmask`, or in worlds that aren't listed. Nobody
  has that permission by default, not even operators, and `verdict.bypass` doesn't include it.

The closest sections are sent first and the rest is spread over several ticks. If something goes wrong for a player,
Verdict logs it and shows that player everything until they change worlds or rejoin.

## What it can't do

- **Players who go underground get the real data there.** A cheater at Y 20 sees everything below in the whole view
  distance. `reveal-radius` limits that, but then honest players can see where it ends in big caves.
- Falling fast with a high ping shows everything earlier, and a cheat can fake a high ping. Verdict never looks more than
  2 seconds ahead.
- A cheat can save what it received earlier, so it still knows places it has been near.
- A cheat can look through openings that a normal player could also see through.
- Sounds have an exact position, so a cheat can tell where a loud base is.
- The locator bar shows the direction of players underground. Turn it off with the `locator_bar` game rule, which also
  saves a lot of CPU time on busy servers.
- Light that shines up through a hole above the limit stays visible.
- Cave biomes are not hidden. They can show that there is a lush cave, but not what is in it.
- Nothing above the limit is hidden. Use Paper's own anti-xray for ores there. Both work together.

## Settings

All settings are in `config.yml` under `modules.depth-mask`, with an explanation. After `/verdict reload`, changes to
what is hidden start when a player changes worlds or rejoins. Until then those players see everything.

If Verdict is loaded while players are online, it only hides things from them after they rejoin or change worlds.

## Commands

| Command                             | What it does                                                             |
|-------------------------------------|--------------------------------------------------------------------------|
| `/verdict depthmask status`         | Shows settings, how much is hidden and what it costs                     |
| `/verdict depthmask debug <player>` | Shows what one player gets, the hidden sections and the last reveal time |
| `/verdict depthmask preview`        | Shows you what a cheater above sees, without openings                    |

They need `verdict.command.depthmask`, which operators have. The preview ends when you go below Y 24, or when you use the
command again.
