# Architecture

```
PacketEvents (Netty, MONITOR)                 main thread (every evaluation.interval-ticks)
  PLAYER_FLYING/POSITION/ROTATION  -> RotationRing / PositionRing (SPSC, sequence-published slots)
  PLAYER_DIGGING                   -> ActionRing (stores rotation/position sequence + flags)
  PLAYER_BLOCK_PLACEMENT           -> ActionRing (PLACE, cursor vector)
  PLAYER_INPUT                     -> Session flags (bit mask)
  ENTITY_ACTION                    -> sprint/sneak/glide flags
BlockPlaceEvent (Bukkit)           -> Session placement queue (against/placed/rotation correlation)
```

## Packages

| Package | Responsibility |
|---|---|
| `dev.serverdev.antibaritone` | Plugin entry point, session factory, tick counter, reload |
| `...config` | Immutable records + per-key validated loader |
| `...session` | Rings, session state, flags, sensitivity estimator input |
| `...packet` | Netty capture (no Bukkit, no allocation-heavy work) |
| `...listener` | Bukkit lifecycle, placement bridge, teleport/respawn invalidation |
| `...detect` | Family contract, evaluation context, per-player player view, target window |
| `...detect.family` | Seven independent detectors |
| `...math` | Angles, ray/point geometry, mouse-step estimation |
| `...eval` | Evidence assessment, scoring/alert policy, engine loop |
| `...record` | Optional JSONL capture for calibration and replay |
| `...command`, `...text`, `...integration` | Admin command, MiniMessage messages, Bedrock detection, optional AntiCheat bridge |

## Threading contract

* Packet threads only append to rings and set volatile flags. No Bukkit API calls.
* The main thread owns every decision, the family state, scoring and Bukkit access.
* Rings are single-producer/single-consumer. A slot is published through a volatile sequence write;
  a reader that lags behind the capacity skips the overwritten slot instead of reading torn data.
* The recorder has one daemon writer thread and a bounded queue; drops are counted, never blocking.

## Scoring

Each family emits a strike only when its complete condition is met. A session accumulates weighted
strikes with linear decay. An alert requires `alert-threshold`, `min-families` distinct families, at
least one strike from a `high-confidence-families` entry and an expired cooldown. Punishment is off by
default. Alerts never cancel packets or modify the world.

## AntiCheat bridge

`GrimIntegration` resolves the running AntiCheat plugin (falling back to the legacy `GrimAC` plugin name)
and registers the aggregate `antibaritone` external check through that plugin's class loader
(`GrimBridge` is a reflection adapter, so AntiBaritone has no compile-time or bundled AntiCheat
dependency). On an accepted alert it records one violation whose verbose names every contributing
family; AntiCheat then owns the alert text, violation level, history and configured punishments. A stock
upstream GrimAC without the external-check API is rejected cleanly and native alerts continue. See
[`GRIM.md`](GRIM.md).