# Verdict

[![CI](https://github.com/Sumox-Studios/Verdict/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Sumox-Studios/Verdict/actions/workflows/ci.yml)

Verdict is a server-side Minecraft anti-cheat for Paper and Folia. Players don't need to install anything.

> [!WARNING]
> **Early development, not ready for production.** Verdict does not detect any cheats yet. It has the core that the checks
> will be built on, and Depth Mask, which hides the underground from cheats. See [ROADMAP.md](ROADMAP.md) for what is
> planned.

## Depth Mask

Players above the deepslate layer don't receive anything real from below it. ESP, freecam and xray only show solid
deepslate there: no caves, bases, chests, spawners, mobs or players. Other plugins call this anti-freecam or anti-ESP.
Everything appears again before a normal player can see or touch it, also when looking down a ravine from above.

**The limit:** once a cheater goes underground, they receive the real data there. Depth Mask protects bases from players
who look for them from the surface, not from someone who already digs around at the same depth.

[docs/depth-mask.md](docs/depth-mask.md) explains what is hidden, when it is shown and what it can't do.

## Supported versions

| Server | Minecraft version | Java |
|--------|-------------------|------|
| Paper  | 26.2              | 25   |
| Folia  | 26.3              | 25   |

The same jar runs on both. Verdict also needs the [PacketEvents](https://modrinth.com/plugin/packetevents) plugin, and is
tested with version 2.15.1.

## Building from source

You need Git and JDK 25.

```sh
git clone https://github.com/Sumox-Studios/Verdict.git
cd Verdict
./gradlew build
```

On Windows, use `gradlew.bat` instead of `./gradlew`. The jar ends up in `build/libs/`.

| Command                   | What it does                                    |
|---------------------------|-------------------------------------------------|
| `./gradlew check`         | Runs Spotless, Checkstyle and the unit tests    |
| `./gradlew spotlessApply` | Fixes formatting                                |
| `./gradlew test`          | Runs only the unit tests                        |

## Running the test servers

These tasks build Verdict, download the server and PacketEvents, and start it with both plugins installed:

```sh
./gradlew runServer   # Paper 26.2, in run/paper
./gradlew runFolia    # Folia 26.3, in run/folia
```

The first start stops and asks you to accept the [Minecraft EULA](https://aka.ms/MinecraftEULA). If you agree, set
`eula=true` in `eula.txt` in that server's folder and run the task again. Type `stop` in the console to shut down.

Both servers use port 25565, so change `server-port` in one `server.properties` to run them at the same time.

Minecraft 26.3 turns the whitelist on by default. To join the Folia server, first type `whitelist add <your name>` in its
console.

The test servers also load `VerdictTest`, a separate plugin that only exists to test Verdict. Never use it on a real
server. It adds:

- `swing-test`, a check that flags more than 30 arm swings per second
- `/verdicttest world <player>`, which compares what Verdict thinks the player sees with the real blocks
- `/verdicttest grant <player> <permission>`, which gives a permission until the player leaves

## Commands and permissions

| Command                   | What it does                                              | Permission                  | Default   |
|---------------------------|-----------------------------------------------------------|-----------------------------|-----------|
| `/verdict version`        | Shows the Verdict version and server platform             | `verdict.command.version`   | Operators |
| `/verdict reload`         | Reloads `config.yml` and keeps player data and violations | `verdict.command.reload`    | Operators |
| `/verdict alerts`         | Turns your own alerts on or off until you rejoin          | `verdict.alerts`            | Operators |
| `/verdict debug <player>` | Shows the player's client state, exemptions and levels    | `verdict.admin`             | Operators |
| `/verdict depthmask`      | Shows what Depth Mask does, see its page                  | `verdict.command.depthmask` | Operators |

Players with `verdict.alerts` also receive alerts. Hover over an alert for the details.

Players with `verdict.bypass` are never checked. `verdict.bypass.<check>` does the same for a single check. Nobody has
these by default, not even operators. `verdict.bypass.depthmask` turns off Depth Mask for a player and is separate from
`verdict.bypass`.

## Configuration

Every setting is explained in `plugins/Verdict/config.yml`. By default, Verdict only sends alerts. Moving players back and
running punishment commands both have to be turned on, for the server and for each check. Experimental checks never do
either.

## How it works

[docs/threads.md](docs/threads.md) explains which thread owns which data and how Verdict knows what a client has seen.
Read it before writing a check, and then [docs/checks.md](docs/checks.md).

[docs/performance.md](docs/performance.md) shows what Verdict costs with 100 players.

## Reporting bugs

[Open an issue](https://github.com/Sumox-Studios/Verdict/issues/new/choose) and pick the form that fits.

Don't post working bypasses or security problems in public. Report them privately as described in
[SECURITY.md](SECURITY.md).

## Roadmap

See [ROADMAP.md](ROADMAP.md).

## License

Copyright (C) 2026 DraftierMovie

Verdict is licensed under the [GNU General Public License v3.0](LICENSE). If you distribute a modified version, you must
share its source code under the same license.
