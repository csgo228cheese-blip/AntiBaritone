# Changelog

## 1.0.0

First release.

* Packet-level capture of rotations, positions, digging, placements and client input through PacketEvents
  (Netty thread only appends to fixed-size rings; all analysis runs on the main thread).
* Six independent detection families: `block-aim`, `placement-aim`, `traverse-pitch`, `pitch-leveling`,
  `heading-grid`, `path-aim`.
* Evidence scoring with decay, a minimum number of independent families, a high-confidence requirement,
  a 120 s alert cooldown and **punishment disabled by default**.
* Guards for TPS, ping, warm-up after join/teleport/respawn/world change, game mode, vehicles, gliding,
  swimming, death, Bedrock clients (Floodgate/Geyser) and the `antibaritone.bypass` permission.
* `/antibaritone status|stats|reload|record|reset|check`, MiniMessage alerts in `messages.yml`.
* JSONL packet recorder for calibration and regression replay.
* 49 unit and regression tests, including replays of a real Baritone `#goto` session and a real vanilla
  session (captured with Meteor Client + `baritone-meteor-1.21.11` on Paper 1.21.11).
* Measured main-thread cost: 7.8 µs per player evaluation at 100 moving sessions (≈0.78 ms/s).