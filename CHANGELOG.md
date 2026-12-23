# Changelog

## 1.2.4

* False-positive fix for legitimate walking along straight aligned bridges/roads while keeping real
  Baritone pathfinding detected:
  * `path-aim` and `heading-grid` no longer count 45-degree **bins** (their boundaries sat exactly on
    the 45-degree multiples, so a straight walk along an axis or diagonal with a tiny mouse quiver hit
    two bins and reported 53-100% centre hits / 100% grid alignment). Both families now require the
    **steering micro-jitter** of Baritone's per-tick movement input: heading-delta standard deviation
    ≥ 0.25°, at least 5 sign reversals and acceleration lag-1 autocorrelation ≤ -0.20. A human holding
    W has no heading change; smooth mouse steering has positive autocorrelation; a sprint jump is one
    monotonic turn. Real Baritone `#goto` captures pass the gate in 97-100% of windows.
  * `path-aim` now selects the nearest centre ahead instead of the one with the smallest perpendicular
    distance, so collinear centres no longer churn the distinct-target count (live false positives
    reported 53-60 "centres" in 60 ticks).
  * `rotation-noise` now catches the default `randomLooking113 = 2` mini-jitter (`min-sd-deg` 3.0 →
    0.35, lag-1 -0.25 → -0.20); a human walking with the mouse still sends no rotation packets, and
    smooth mouse turns have positive autocorrelation.
  * tradeoff: with `randomLooking113 = 0` and `randomLooking = 0` a perfectly straight flat line is
    geometrically identical to a human walking a bridge centreline, so movement families intentionally
    do not flag that shape (`real-baritone-jitter-zero.jsonl` is kept as the documented fixture).
* `config-version: 5`; v1-v4 configs are migrated in place: `min-heading-bins` is removed, the three
  steering-jitter keys are added to `path-aim` and `heading-grid`, untouched old rotation-noise
  defaults move to the new values, administrator overrides are preserved.
* 106 tests: regressions for bridge walks with heading quiver across the old bin boundary, monotonic
  mouse sweeps, steering-jitter firing, plus all replay fixtures and the legitimate-suite recordings
  (0 strikes).

## 1.2.3

* Real Baritone tree chopping and stationary mining were missed (a single chosen tree produced no
  alert: `block-aim` only saw 1 of 5 digs, the movement families need 60 moving ticks, and the traverse
  pattern never paired a column):
  * new **`pitch-lock`** family (weight 1.5, high-confidence): detects a flat off-centre pitch held for
    a whole break while the yaw oscillates from `randomLooking113`. Fires on two distinct blocks at
    different heights with the same locked pitch (a chopped tree column), or three distinct blocks at
    the locked 26-degree traverse pitch (flat grass/soil mining). Smooth mouse sweeps, centre-aimed digs,
    pitch drift and single blocks are rejected.
  * **`traverse-pitch`** now matches real Baritone order: only the first (head) dig of a trunk column
    starts sprinting, the feet dig follows with sprint already released - one sprinting dig is enough
    for the pair. A one-block-high feet break with air above (flat grass) counts on its own when it
    started sprinting. `required-targets` lowered to 1 column/break and a 10 s cooldown added.
  * regression fixture `real-baritone-tree.jsonl` (real Meteor + baritone-meteor chopping one oak tree);
    replay asserts both `traverse-pitch` and `pitch-lock` fire and the session is alert-eligible.
* `config-version: 4`; v1-v3 configs are migrated in place: untouched `traverse-pitch.required-targets: 3`
  becomes 1, `traverse-pitch.cooldown-millis` and the `pitch-lock` section are added, and the old default
  `high-confidence-families` list gains `pitch-lock` (administrator overrides are preserved).
* 101 tests.

## 1.2.2

* False-positive fixes for ordinary building/mining, with all real Baritone captures still alerting:
  * `path-aim` and `heading-grid` clear their evidence during ordinary block placement (a confirmed
    placement that is not a canonical Baritone quarter-height placement) and require the 60 moving
    samples to span at most `max-span-ticks` (default 120). Continuous pathfinding covers 60 moving
    ticks in 60-85 ticks; laying bridges/roads in bursts with pauses spans much longer and no longer
    accumulates into a strike. Baritone's own builder still counts because its placements match
    `placement-aim`.
  * `block-aim` rejects digs whose look is better explained by aiming at the centre of the clicked
    face (head-height blocks at 4-5 blocks were inside the old pitch tolerance) and requires
    `min-precision-ratio` (default 0.25) of eligible digs in the window to be precise, so high-volume
    ordinary mining does not reach the target count by chance.
* `config-version: 3`; v1/v2 configs are migrated in place, preserving overrides.
* 88 tests: regression tests for paused/intermittent walking, ordinary vs canonical placements,
  head-level face-centre mining and rare precise digs, plus all seven Baritone/vanilla replay fixtures.

## 1.2.1

* False-positive fixes in the movement families, with all real Baritone captures still alerting:
  * `path-aim` now counts distinct block centres inside the same 60-tick window (no more 60 s TTL /
    saturated 128-target evidence) and requires `min-targets: 10` and `min-ratio: 0.90`. Real Baritone
    captures stay at 95-100% and 12-25 centres; ordinary straight walking peaks around 85% and 7 centres.
  * `heading-grid` no longer counts axis-aligned movement forced by collision with a block wall (players
    brushing along walls move at exact 0/90/180/270 degrees in normal play). Diagonal headings are
    unaffected.
  * `pitch-leveling` is supporting evidence only: its strikes still add score but do not count toward
    `scoring.min-families` (`scoring.supporting-families`, default `[pitch-leveling]`).
* `config-version: 2`; existing v1 configs are migrated in place on enable/reload, rewriting only
  untouched old defaults and preserving administrator overrides.
* 78 tests: regression tests for human straight walks, repeated few-centre walking, wall slides and
  supporting-only families, plus all seven Baritone/vanilla replay fixtures.

## 1.2.0

* One jar for **Paper 1.21.0-26.4.0** (Java 21 bytecode; 26.x on Java 25), compiled
  against the 1.21 API baseline. PacketEvents 2.15.1; 26.4.1 excluded until 2.15.2.
* LuckPerms-compatible permission tree: `antibaritone.admin` (children),
  `antibaritone.command.help|status|stats|reload|record|reset|check`, legacy
  `antibaritone.record`, `antibaritone.bypass`, `antibaritone.alerts`.
* `/antibaritone help` and per-subcommand permission checks; the command-level
  `antibaritone.admin` gate was removed so granular nodes work.
* Support for the renamed **AntiCheat** plugin: the integration resolves the `AntiCheat` plugin first and
  falls back to the legacy `GrimAC` plugin name, and the enable/disable events honour both names.
  Compatibility with existing GrimAC-named builds is preserved, and `plugin.yml` now soft-depends on both.
* The external-check contract is unchanged (`ac.grim.grimac.api.*`, `GrimAPIProvider`,
  `ExternalCheckApi`). A stock upstream GrimAC without `ExternalCheckApi` is still detected and skipped
  with one informational log line; detection and native alerts continue without errors.
* User-facing text now uses the AntiCheat name: integration log lines, the `/antibaritone status` label
  and the inline `config.yml` documentation. The `/grim` command and `grim.*` permissions are unchanged.
* Documentation now points at `plugins/AntiCheat/` (AntiCheat migrates a legacy `plugins/GrimAC` data
  folder automatically on first start).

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