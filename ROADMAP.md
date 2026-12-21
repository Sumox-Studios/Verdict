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

- [ ] Per-player data
- [ ] Packet layer
- [ ] Violation levels
- [ ] Alerts
- [ ] Exemptions
- [ ] Thread-safety on Folia

**Done when:** a test check can read packets, raise a player's violation level and alert staff on both platforms without
thread errors.

## 2. Anti-ESP

- [ ] Hide players and other entities that a player can't see
- [ ] Hide containers and other block entities that a player can't see

**Done when:** a client with ESP can't show hidden targets in testing, and normal players don't see anything pop in late.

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
