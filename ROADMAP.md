# Roadmap

Phases are done in order. There are no dates: a phase is finished when its "done when" line is true. Only finished work
is ticked.

## 0. Setup

- [x] Repository
- [x] CI
- [x] Lint
- [x] Plugin skeleton

**Done when:** one jar enables and disables cleanly on Paper and Folia, and CI passes on `main`.

## 1. Core

- [x] Per-player data
- [x] Packet layer
- [x] Violation levels
- [x] Alerts
- [x] Exemptions
- [x] Thread-safety on Folia
- [x] Client state: position, latency, effects, attributes, game mode and vehicle
- [x] Lag-compensated world for every player
- [x] Tracking of teleports, respawns and knockback until the client confirms them
- [x] Debug command
- [x] Benchmark with 100 simulated players
- [x] Check framework with categories, buffers and experimental checks
- [x] Alert details and rate limits
- [x] Setbacks and punishment commands, off by default
- [x] Bypass permission per check

**Done when:** a test check can read packets, raise a player's violation level and alert staff on both platforms without
thread errors.

## 2. Depth Mask

The first module. It stops ESP, freecam and xray from showing what is below the deepslate layer.

- [x] Hide blocks, block entities, light and entities below a height
- [x] Reveal them before a player can see or touch them
- [x] Show what is visible through openings from above
- [x] Teleports, joins, respawns and world changes
- [x] Commands, settings and bypass permission
- [x] Decode what a surface player receives, on Paper and Folia
- [ ] Benchmark with 50, 100 and 200 simulated players
- [ ] Play-test with a real Minecraft client at normal and high ping

**Done when:** a client with ESP, freecam or xray on the surface can't show anything from below, and normal players don't
notice anything in testing.

## 3. Movement

- [ ] Prediction engine
- [ ] Speed
- [ ] Fly
- [ ] No-fall
- [ ] Timer
- [ ] Setbacks

**Done when:** each check catches its cheat in testing, and normal movement does not cause setbacks.

## 4. Combat

- [ ] Reach
- [ ] Aim
- [ ] Autoclicker
- [ ] Killaura
- [ ] Lag compensation

**Done when:** each check catches its cheat in testing, and legitimate players with high ping are not flagged.

## 5. World and packets

- [ ] Scaffold
- [ ] Fast break
- [ ] Bad packets
- [ ] Inventory

**Done when:** each check catches its cheat in testing, and normal building, mining and inventory use are not flagged.

## 6. Staff tools

- [ ] Logs
- [ ] Punishments
- [ ] Discord webhooks
- [ ] Public API

**Done when:** staff can review a player's history, punishments are configurable, and another plugin can use the API.

## 7. Release

- [ ] False-positive testing
- [ ] Performance benchmarks
- [ ] Docs
- [ ] 1.0

**Done when:** 1.0 is published with documentation, benchmark results and no known false positives in normal play.
