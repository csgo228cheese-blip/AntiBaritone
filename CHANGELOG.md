# Changelog

## 1.1.0

* Optional GrimAC integration: one `antibaritone` external check, one flag per accepted alert, every
  contributing family and its evidence in the verbose text, and GrimAC-owned violation levels, history
  and punishments. Native alerts and `scoring.punish` can be suppressed once
  GrimAC accepts the flags. A stock GrimAC without the external-check API is detected and skipped with
  one informational log line; detection is unchanged.
* `/antibaritone status` now reports `GrimAC active|unavailable|disabled`.
* 69 tests, including the external-check bridge (registration, partial-failure rollback, flag forwarding,
  verbose truncation, unsupported API, unregistration).

## 1.0.0

First release.

* Packet-level capture of rotations, positions, digging, placements and client input through PacketEvents
  (Netty thread only appends to fixed-size rings; all analysis runs on the main thread).
* Seven independent detection families: `block-aim`, `placement-aim`, `traverse-pitch`, `pitch-leveling`,
  `heading-grid`, `rotation-noise`, `path-aim`.
* Evidence scoring with decay, a minimum number of independent families, a high-confidence requirement,
  a 120 s alert cooldown and **punishment disabled by default**.
* Guards for TPS, ping, warm-up after join/teleport/respawn/world change, game mode, vehicles, gliding,
  swimming, death, Bedrock clients (Floodgate/Geyser) and the `antibaritone.bypass` permission.
* `/antibaritone status|stats|reload|record|reset|check`, MiniMessage alerts in `messages.yml`.
* JSONL packet recorder for calibration and regression replay.
* 57 unit and regression tests, including replays of real Baritone `#goto` sessions (default settings and
  four tuned variants: `freeLook=false`, `antiCheatCompatibility=false`, high jitter, zero jitter +
  `legitMine`) and a real vanilla session, captured with Meteor Client + `baritone-meteor-1.21.11` on
  Paper 1.21.11.
* Measured main-thread cost: 6.9 µs per player evaluation at 100 moving sessions (≈0.35 ms per tick);
  live profile with 25 moving bots: 16-21 µs per evaluation, ≈0.21 ms per tick, TPS 19.9.