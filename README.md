# Verdict

[![CI](https://github.com/Sumox-Studios/Verdict/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Sumox-Studios/Verdict/actions/workflows/ci.yml)

Verdict is a server-side Minecraft anti-cheat for Paper and Folia. Players don't need to install anything.

> [!WARNING]
> **Early development, not ready for production.** Verdict does not detect any cheats yet. Right now it is only the
> plugin skeleton that the checks will be built on. See [ROADMAP.md](ROADMAP.md) for what is planned.

## Supported versions

| Server | Minecraft version | Java |
|--------|-------------------|------|
| Paper  | 26.2              | 25   |
| Folia  | 26.3              | 25   |

The same jar runs on both.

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

These tasks build Verdict, download the server and start it with the plugin installed:

```sh
./gradlew runServer   # Paper 26.2, in run/paper
./gradlew runFolia    # Folia 26.3, in run/folia
```

The first start stops and asks you to accept the [Minecraft EULA](https://aka.ms/MinecraftEULA). If you agree, set
`eula=true` in `eula.txt` in that server's folder and run the task again. Type `stop` in the console to shut down.

Both servers use port 25565, so change `server-port` in one `server.properties` to run them at the same time.

## Commands and permissions

| Command            | What it does                                 | Permission                | Default   |
|--------------------|----------------------------------------------|---------------------------|-----------|
| `/verdict version` | Shows the Verdict version and server platform | `verdict.command.version` | Operators |
| `/verdict reload`  | Reloads `config.yml`                         | `verdict.command.reload`  | Operators |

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
