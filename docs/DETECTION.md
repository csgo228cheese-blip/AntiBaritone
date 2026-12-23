# Detection model

AntiBaritone reads the client packet stream and looks for geometry that a human mouse cannot produce
reliably. Every family is independent; an alert needs several of them, a minimum weighted score and at
least one high-confidence family.

## `block-aim` — mining a block through its exact centre

Baritone removes a block by aiming at the **centre of its collision shape**
(`RotationUtils.reachableCenter` → `VecUtils.calculateBlockCenter`), not at the visible face. If the
crosshair already hits the block and `remainWithExistingLookDirection` is `true` (default), Baritone
keeps the current look and only adds `0.0001` to the pitch; otherwise it snaps to the centre. The aim is
then quantised to whole mouse pixels by `AbstractAimProcessor.calculateMouseMove`, so the residual is at
most half a sensitivity step plus `randomLooking`.

The detector takes every `DIG_START`, finds the rotation closest in time (the rotation packet can arrive
before or after the interaction packet inside the same tick), and computes the angular error to the
centre of the dug block. A target counts when:

* the block is within reach (`1.0 – 5.5` blocks),
* yaw error ≤ `yaw-tolerance-deg` (+ half a sensitivity step) — defaults to 1.35°, which covers
  `randomLooking113 = 2` (yaw noise up to ~1.0°) plus quantisation,
* pitch error ≤ `pitch-tolerance-deg` (+ half a step) — defaults to 0.20°, which covers
  `randomLooking = 0.01` (±0.005°),
* the previous look was either already on the centre (held aim) or at least `snap-previous-error-deg`
  away (a snap), so a one-tick coincidence is rejected.

`required-targets` (default 4) distinct blocks must match inside the window before the family emits a
strike. Two guards keep ordinary mining out of this family:

* **Face-centre rejection.** For a head-height block 4–5 blocks away, the ray to the centre of the
  visible face is only 0.1–0.25° away from the ray to the block centre, inside the pitch tolerance. The
  detector compares the actual look against both points using the face carried by `DIG_START`; when the
  two hypotheses are separated by more than half a mouse step and the look is closer to the face centre,
  the dig is not counted. Baritone aims at the block centre, so it stays closer to the centre ray.
* **Precision ratio.** `min-precision-ratio` (default 0.25) is the minimum share of eligible digs in the
  window that must be precise. A player mining hundreds of blocks per minute crosses the narrow
  centre-aim band only occasionally; Baritone aims at the centre for essentially every block.

## `placement-aim` — the quarter-height placement point

Baritone places against a horizontal face at the point

```
x = (placeAt.x + against.x + 1.0) / 2
y = (placeAt.y + against.y + 0.5) / 2
z = (placeAt.z + against.z + 1.0) / 2
```

which is local **y = 0.25** on the side face (and 0.75 for the alternative builder point). The
`USE_ITEM_ON` packet carries the crosshair hit vector, so the check needs no eye model: the family
requires the hit vector to be 0.25 or 0.75 ± `cursor-tolerance` with the other horizontal axis at
0.5, plus the angular aim to the same point. Vertical faces are ignored: Baritone's builder aims at the
face centre there, exactly like a human. Four distinct placed blocks are required.

## `traverse-pitch` - 26 degrees while breaking the feet block

`MovementTraverse` in `PREPPING` (walking into an obstruction, `walkWhileBreaking = true`) overrides the
pitch with a hard-coded **26°** while the yaw tracks the destination. The head block of a tree trunk is
broken first while sprinting, the feet block afterwards once sprinting has already stopped, so only one
dig of a real column starts with `sprint=true`. A one-block-high obstruction (a flat grass/soil layer)
has no head block at all; that dig carries `sprint=true` itself and the block above it is air.
`traverse-pitch` pairs `DIG_START`/`DIG_FINISH`, collects the rotation samples in between and requires:

* a block at feet or feet+1 level within 0.8-4.2 blocks,
* at least `min-samples` (5) rotation samples at a flat pitch (spread ≤ 0.30°), yaw movement ≥ 2.5°,
* feet block: mean pitch within `pitch-tolerance-deg` of 26°, and at least one of the two digs of the
  column started while sprinting,
* the matching head block of the same column (`x:z`) inside the window, or for a one-block-high break
  `sprint=true` at the start and no solid block above (checked through the world probe),
* one column/break per strike (`required-targets: 1`), with a 10 s cooldown.

## `pitch-lock` - a flat off-centre pitch with oscillating yaw

Baritone does not re-aim at the block centre for every break. During a traverse preparation it holds
the pitch at 26°; when the shaft continues upwards it keeps the existing look direction as long as the
ray still hits the next block (`remainWithExistingLookDirection` / `reachable`), so several different
heights are broken at the **same bit-identical pitch**. While the pitch is flat, `randomLooking113`
changes the yaw every tick, so the yaw oscillates with small reversals and the crosshair sits away from
the centre. A human mining a block either sends no rotation packets while the mouse rests, or moves the
mouse smoothly in one direction.

The detector evaluates every `DIG_FINISH` and requires:

* at least `min-samples` (5) rotation samples inside the break,
* pitch spread ≤ `max-pitch-spread-deg` (0.10°),
* yaw movement ≥ 2.5° with at least one sign reversal in the yaw deltas,
* the first look is not within `centre-yaw-tolerance-deg` / `centre-pitch-tolerance-deg`
  (1.5° / 0.5°) of the block centre - centre-aimed digs belong to `block-aim`,
* blocks are grouped by locked pitch (`pitch-match-deg` 0.05°) in a 60 s window. A strike needs either
  two distinct blocks at different heights with the same locked pitch, or three distinct blocks at the
  locked 26° traverse pitch (± 0.75°). Cooldown 10 s.

The detector is aimed at stationary chopping/mining that the movement families cannot see: a single
tree is mined in 1-2 s without any 60-tick movement window, so `path-aim`/`heading-grid` never fire and
`block-aim` only captures the rare rays that happen to pass through a block centre. Real captures of
Baritone `#mine oak_log` chopping one tree produce `traverse-pitch` + `pitch-lock` and alert on the
second log; flat `#mine grass_block` mining produces both families on the first few blocks.

## `pitch-leveling` - the one-degree nudge

When a look target ignores pitch, Baritone's aim processor keeps the current pitch and `nudgeToLevel`
moves it towards `[-20, 10]` by `+1` below and `-1` above the band, once per tick. The family detects
runs of at least 8 samples (≤150 ms apart) where the pitch changes by 1° ± tolerance towards the band
while the yaw changes at all. **Supporting evidence only** (weight 0.5): a steady vertical mouse move
also produces 1°/tick runs, so the family adds score but does not count toward
`scoring.min-families` (see `scoring.supporting-families`). It is disabled for players whose packet
timing is unreliable (high ping).

## `path-aim` — velocity through block centres while turning

Baritone's path executor recomputes the heading to the next node centre every tick
(`MovementHelper.moveTowards` → `calcRotationFromVec3d(playerHead, getBlockPosCenter(dest))`) and
chooses movement input relative to that heading, so the velocity vector passes through
`(x + 0.5, z + 0.5)` of the next block. A human holding a key keeps a constant camera heading: the line
only hits centres by coincidence and does not re-aim after a turn.

The detector samples every moving position packet, measures the perpendicular distance from the
velocity line to nearby block centres (≤ 0.12 blocks, 0.05-6 blocks ahead; the nearest centre ahead is
used so collinear centres no longer churn the target count) and keeps a rolling window of 60 moving
ticks. It fires when at least **90%** of the window is aimed at a centre, at least **10 distinct**
centres are visited **inside the same 60-tick window**, 8 blocks of travel are covered, **and the
velocity heading shows Baritone's steering micro-jitter** (see below).

The jitter gate replaces the old 45°-bin counter. Bins had boundaries exactly on the 45° multiples,
so a human holding W along an axis-aligned bridge/road at a block-centre line crossed the boundary
with a ±0.05° mouse quiver, produced 100% centre hits and two bins, and was flagged as pathfinding.
The gate instead measures how the velocity heading moves:

* per-tick heading-change standard deviation ≥ `min-heading-delta-sd-deg` (0.25°),
* at least `min-heading-reversals` (5) sign reversals of the heading change,
* lag-1 autocorrelation of the heading acceleration (second difference) ≤ `max-heading-accel-lag1`
  (-0.20), the white-noise shape of Baritone re-choosing its discrete movement input every tick.

Real `#goto` captures (default, `freeLook=false`, `antiCheatCompatibility=false`, high jitter) pass
this gate in 97-100% of windows; the velocity heading wobbles by 0.3-0.6° per tick. A human holding a
key has zero heading change; a human steering the mouse turns smoothly (positive acceleration
autocorrelation and few sign reversals); a sprint jump is a single monotonic turn. A player boxed in on
both sides of one axis (one-block corridor) is skipped. Like `heading-grid`, it requires the 60 moving
samples to span at most `max-span-ticks` (default 120) and is cleared while the player is placing
ordinary blocks.

With `randomLooking113 = 0` and `randomLooking = 0` a straight flat line has no camera or heading
jitter and is geometrically identical to a human sprinting on a bridge centreline; that shape is
intentionally not flagged by the movement families.

## `rotation-noise` — white-noise aim while moving

Baritone draws an independent `randomLooking`/`randomLooking113` offset every tick. At the default
`randomLooking113 = 2` this is about ±1° of yaw, so the yaw deltas are differences of independent
uniform variables with a standard deviation of roughly 0.8-1.0° and a negative lag-1 autocorrelation of
about -0.3…-0.4. The family samples yaw deltas only while the player is moving, keeps the last 100
deltas and fires when the standard deviation is at least 0.35° and the lag-1 autocorrelation is at most
-0.20. A human holding a key sends no rotation packets at all; a human turning the mouse produces
smooth deltas with positive autocorrelation. Raising the jitter makes the signal stronger.

## `heading-grid` — movement quantised to the 45-degree path grid

Baritone's A* path is eight-connected, so the direction to the next node centre is a multiple of 45°,
and the movement input is chosen relative to a yaw that is itself snapped to a 45° offset of that
direction (`MovementHelper.moveTowardsWithSlightRotation`). The resulting velocity heading is therefore
within a fraction of a degree of a 45° multiple. A human camera produces arbitrary headings.

The detector measures the world-space heading of every moving position sample and keeps a rolling window
of 60 moving ticks. It fires when at least 72 % of the window is within 0.6° of a 45° multiple, the
player covered at least 8 blocks **and the velocity heading carries the same white-noise steering
micro-jitter as `path-aim`** (heading-delta sd ≥ 0.25°, ≥ 5 sign reversals, acceleration lag-1 ≤ -0.20).
Grid alignment alone is not enough: a human walking along an axis-aligned bridge or road is also on the
grid. A player boxed in on both sides of one axis (one-block corridor) is skipped altogether because
collision forces the centring there.

Block collision also zeroes the velocity component into a wall, so a player brushing along a wall moves
exactly along a cardinal direction (0/90/180/270°) with no automation at all. Samples that are
axis-aligned while the player box touches a solid block side are therefore not counted as grid-quantised
movement (the check probes the world at feet and torso level). Diagonal headings cannot be produced by
block collision and are never excluded. Two further guards cover ordinary building:

* **Tick span.** The 60 moving samples must span at most `max-span-ticks` (default 120). Continuous
  pathfinding covers 60 moving ticks in about 60–85 ticks; building in short bursts with pauses stretches
  the window far beyond that.
* **Ordinary placements.** While a player has just placed a block that is not a canonical Baritone
  quarter-height placement (see `placement-aim`), movement evidence is cleared. Laying a straight bridge
  or road produces the same geometry as pathfinding; Baritone's own builder is recognised by
  `placement-aim` and is not suppressed.

This family uses positions only, so it is independent of `randomLooking`, `freeLook` and
`antiCheatCompatibility`; together with `path-aim` it keeps a rotation-noise-tuned `#goto` detectable.

## Scoring and guards

* Strike weights: `block-aim 1.5`, `placement-aim 1.5`, `traverse-pitch 1.5`, `pitch-lock 1.5`,
  `path-aim 1.5`, `heading-grid 1.0`, `rotation-noise 1.0`, `pitch-leveling 0.5`. High-confidence
  families: `block-aim`, `placement-aim`, `traverse-pitch`, `pitch-lock`, `path-aim`.
* Alert gate: score ≥ `alert-threshold` (1.75), ≥ 2 distinct non-supporting families in
  `window-seconds` (90), at least one `high-confidence-families` strike, cooldown 120 s.
  Families listed in `scoring.supporting-families` (default `pitch-leveling`) add score and appear in
  the evidence but do not count toward `min-families`.
* Score decay 0.002/s. The rolling-window families (pitch-leveling, heading-grid, rotation-noise,
  path-aim) have a 15 s cooldown after a strike; `traverse-pitch` and `pitch-lock` have a 10 s cooldown;
  the per-target families (block-aim, placement-aim) accumulate distinct targets in a 60 s window.
* Punishment is off by default.
* Guards: TPS < 18, ping > 250 ms (timing families), 2 s warmup after join/teleport/respawn/world
  change, creative/spectator, vehicles, gliding, swimming, death, Bedrock clients (Floodgate/Geyser),
  `antibaritone.bypass`. Movement families also ignore wall slides and the 20 ticks after an ordinary
  (non-canonical) block placement, and require their 60 moving samples to span at most 120 ticks.

## Known masking settings

| Setting | Effect |
|---|---|
| `randomLooking` > 0.2 | pitch jitter defeats tight pitch tolerances; the other families still work |
| `randomLooking113` = 0 | removes yaw noise and heading flutter; a straight flat line becomes indistinguishable from a human sprinting along a bridge centreline and is not flagged by movement families |
| `remainWithExistingLookDirection = false` | Baritone snaps to the centre more often (easier to catch) |
| `allowSwimming`, elytra | those states are skipped (different eye height/steering) |
| Bedrock clients | excluded: their rotations are not mouse-quantised |

`legitMine`, `antiCheatCompatibility` and `freeLook` do **not** hide the geometry used here: they change
what the camera shows, not the server-side aim or the movement vector.