# AntiBaritone

Packet-level **Baritone / pathfinding-automation detection** for Paper 1.21.11 (Java 21, PacketEvents 2.15.0).
AntiBaritone is the automation-detection module of the ServerDev "Anti" stack: it reads the player
packet stream, recognises the geometry that Baritone (upstream and the Meteor fork) produces, and reports
it through chat/console with an evidence score. It never cancels packets and never modifies the world.

```
mvn clean package            # unit tests + jar -> target/AntiBaritone-1.0.0.jar
cp target/AntiBaritone-1.0.0.jar <server>/plugins/   # PacketEvents plugin also required
```

## Why these signals

Baritone does not hide its packets; it hides the **camera**. The server still receives:

* the aim it computes — the **centre of the mined block** (`RotationUtils.reachableCenter`), quantised to
  whole mouse pixels, with `randomLooking`/`randomLooking113` jitter;
* the **quarter-height point** it uses to place against a horizontal face
  (`MovementHelper.attemptToPlaceABlock`, local `y = 0.25`);
* the hard-coded **26° pitch** used while preparing a two-block traverse (`MovementTraverse`);
* the **one-degree pitch nudge** towards `[-20, 10]` when a look target ignores pitch;
* a velocity vector that is re-aimed at the **centre of the next path node** every tick.

Each of those is a geometric invariant that a human mouse does not reproduce reliably. AntiBaritone turns
them into six independent families and requires several of them, a score threshold and one
high-confidence family before it reports anything.

| Family | Weight | What it keys on |
|---|---|---|
| `block-aim` | 1.5 | mining aimed within a sensitivity-scaled tolerance of the block centre, held or snapped, 4 distinct blocks |
| `placement-aim` | 1.5 | crosshair hit vector at local `y = 0.25`/`0.75` on a horizontal face, 4 distinct placements |
| `traverse-pitch` | 1.5 | sprinting, both blocks of a column mined, feet block at 26° with a flat pitch and a moving yaw, 3 columns |
| `heading-grid` | 1.0 | ≥72 % of 60 moving ticks within 0.6° of a 45° path-grid heading, ≥3 heading bins, ≥8 blocks |
| `path-aim` | 1.5 | ≥85 % of 60 moving ticks with the velocity line through block centres, ≥3 distinct centres, ≥3 heading bins |
| `pitch-leveling` | 0.5 | ≥5 consecutive 1°/tick pitch steps towards `[-20, 10]` |

See [`docs/DETECTION.md`](docs/DETECTION.md) for the exact formulas, tolerances and the Baritone source
functions they come from, and [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for the threading model.

## False-positive discipline

* A family emits a **strike** only when its complete condition is met, never per packet.
* An alert needs `alert-threshold` (default 2.0), at least `min-families` (2) distinct families in
  `window-seconds` (90) and one strike from `high-confidence-families`.
* **Punishment is disabled by default.** Alerts are informational; a punish command is opt-in.
* Guards: TPS below 18, ping above 250 ms (timing families), 2 s warm-up after join/teleport/respawn/world
  change, creative/spectator, vehicles, gliding, swimming, death, Bedrock clients (Floodgate/Geyser) and the
  `antibaritone.bypass` permission.
* The bundled legitimate-action suite (`tools/ab_legit_suite.js`, not shipped in the jar) performs long
  straight walking, mouse-look walking, face-centre mining, face-centre placing, strafing, sprint-jumping
  and digging down: it produces **0 strikes** on the reference build.

## Requirements

* Paper 1.21.11 (or a compatible fork), Java 21
* [PacketEvents](https://github.com/retrooper/packetevents) 2.15.0 in `plugins/`
* Optional: Floodgate/Geyser (Bedrock players are excluded when present), AntiCore (no dependency)

## Install

1. Put `packetevents-spigot-2.15.0.jar` and `AntiBaritone-1.0.0.jar` in `plugins/`.
2. Restart the server. `plugins/AntiBaritone/config.yml` and `messages.yml` are created.
3. Give staff `antibaritone.alerts`; the console receives alerts by default.

## Configuration

`config.yml` is documented inline and carries `config-version`. The main knobs:

| Key | Default | Meaning |
|---|---|---|
| `evaluation.interval-ticks` | 2 | detector cadence |
| `evaluation.budget-millis` | 2 | soft main-thread budget per pass (round-robin when exceeded) |
| `evaluation.min-tps` | 18.0 | pause below this TPS |
| `evaluation.max-ping-millis` | 250 | disable timing-sensitive families above this ping |
| `evaluation.warmup-millis` | 2000 | no judgement after join/teleport/respawn/world change |
| `families.block-aim.*` | 1.35°/0.20°, 4 targets | centre-aim tolerances and evidence count |
| `families.placement-aim.*` | cursor 0.06, 4 targets | quarter-height placement evidence |
| `families.traverse-pitch.*` | 26° ±0.75°, 3 columns | traverse evidence |
| `families.path-aim.*` | 85 %, 3 bins, 8 blocks | velocity-through-centres evidence |
| `families.heading-grid.*` | 72 %, 0.6°, 3 bins | 45° path-grid heading evidence |
| `families.pitch-leveling.*` | 5 ticks, 1° | nudge evidence |
| `scoring.alert-threshold` | 2.0 | weighted score for an alert |
| `scoring.min-families` | 2 | independent families required |
| `scoring.window-seconds` | 90 | evidence window |
| `scoring.decay-per-second` | 0.005 | score decay |
| `scoring.punish.enabled` | false | opt-in punishment |
| `alerts.permission` | `antibaritone.alerts` | who receives alerts |
| `debug.record-on-join` | false | JSONL capture for calibration |

## Commands and permissions

| Command | Permission | Purpose |
|---|---|---|
| `/antibaritone status` | `antibaritone.admin` | sessions, evaluations, alerts, punishes, average evaluation time |
| `/antibaritone stats [player]` | `antibaritone.admin` | score, strikes, families, ping, estimated mouse step |
| `/antibaritone check <player>` | `antibaritone.admin` | per-family strikes and counters |
| `/antibaritone record <player\|all> [seconds]` | `antibaritone.record` | toggle a JSONL packet capture |
| `/antibaritone reset <player\|all>` | `antibaritone.admin` | clear detector state |
| `/antibaritone reload` | `antibaritone.admin` | reload `config.yml`/`messages.yml` |
| — | `antibaritone.bypass` | player is never judged |

## Performance

Microbenchmark of the full evaluation pass (all five families, one new rotation and position per tick,
evaluated every second tick; `EngineBenchmark`, Java 25, single thread):

| Sessions | Evaluations | Per evaluation | Main-thread cost |
|---|---|---|---|
| 100 | 100 000 | 7.8 µs | ≈0.78 ms per second of server time |
| 500 | 250 000 | 11.5 µs | ≈5.8 ms per second (0.58 % of a 50 ms tick budget) |

The packet path only appends to fixed-size single-producer/single-consumer rings; it performs no Bukkit
calls and no analysis. Evaluation is bounded by `evaluation.budget-millis` and round-robins players when
the budget is exceeded.

## Limitations

* Bedrock players are excluded: their rotations are not produced by a Java mouse.
* `randomLooking` above ~0.2 defeats the tight pitch tolerances; the other families continue to work.
* Elytra, swimming, vehicles and creative flight are skipped by design (different eye model).
* AntiBaritone reports **automation**, not a specific client: aim-assist mods, macros and other
  pathfinders can trigger the same geometry. Alerts include the evidence detail so staff can judge.
* No packet is cancelled: the module is detection-only by design.

## Related modules

AntiBaritone is the automation-detection module of the same ServerDev stack as
[AntiCore](https://github.com/csgo228cheese-blip/anticore) (terrain and visibility core),
[AntiFreecam](https://github.com/csgo228cheese-blip/AntiFreecam) (terrain hiding),
[AntiESP](https://github.com/csgo228cheese-blip/AntiESP) (entity visibility) and
[AntiOre](https://github.com/csgo228cheese-blip/AntiOre) (ore hiding). It shares only the PacketEvents
runtime with them; it does not require AntiCore and does not touch the chunk pipeline.

## Tests

`mvn test` runs 49 unit and regression tests, including the module tests in `src/test/java` and three
replays of captured traffic (`src/test/resources/records`): a real Baritone `#goto` session, a real
vanilla session and a synthetic Baritone mix of centre-aimed mining and 26° traverse mining.

## License

MIT. See [`LICENSE`](LICENSE).