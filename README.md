# AntiBaritone

Packet-level **Baritone / pathfinding-automation detection** for Paper 1.21.11 (Java 21, PacketEvents 2.15.0).
AntiBaritone is the automation-detection module of the ServerDev "Anti" stack: it reads the player
packet stream, recognises the geometry that Baritone (upstream and the Meteor fork) produces, and reports
it through chat/console with an evidence score, or forwards it to GrimAC when that build exposes the
external-check API. It never cancels packets and never modifies the world.

```
mvn clean package            # unit tests + jar -> target/AntiBaritone-1.1.0.jar
cp target/AntiBaritone-1.1.0.jar <server>/plugins/   # PacketEvents plugin also required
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
them into seven independent families and requires several of them, a score threshold and one
high-confidence family before it reports anything.

| Family | Weight | What it keys on |
|---|---|---|
| `block-aim` | 1.5 | mining aimed within a sensitivity-scaled tolerance of the block centre, held or snapped, 4 distinct blocks |
| `placement-aim` | 1.5 | crosshair hit vector at local `y = 0.25`/`0.75` on a horizontal face, 4 distinct placements |
| `traverse-pitch` | 1.5 | sprinting, both blocks of a column mined, feet block at 26° with a flat pitch and a moving yaw, 3 columns |
| `pitch-leveling` | 0.5 | ≥8 consecutive 1°/tick pitch steps towards `[-20, 10]` |
| `rotation-noise` | 1.0 | ≥3° white-noise aim while moving (negative lag-1 autocorrelation) — the shape of `randomLooking113` |
| `heading-grid` | 1.0 | ≥72 % of 60 moving ticks within 0.6° of a 45° path-grid heading, ≥2 heading bins, ≥8 blocks |
| `path-aim` | 1.5 | ≥85 % of 60 moving ticks with the velocity line through block centres, ≥3 distinct centres, ≥2 heading bins |

See [`docs/DETECTION.md`](docs/DETECTION.md) for the exact formulas, tolerances and the Baritone source
functions they come from, and [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for the threading model.

## False-positive discipline

* A family emits a **strike** only when its complete condition is met, never per packet.
* An alert needs `alert-threshold` (default 1.75), at least `min-families` (2) distinct families in
  `window-seconds` (90) and one strike from `high-confidence-families`.
* **Punishment is disabled by default.** Alerts are informational; a punish command is opt-in.
* Guards: TPS below 18, ping above 250 ms (timing families), 2 s warm-up after join/teleport/respawn/world
  change, creative/spectator, vehicles, gliding, swimming, death, Bedrock clients (Floodgate/Geyser) and the
  `antibaritone.bypass` permission.
* The legitimate-action suite (`tools/ab_legit_suite.js`, not shipped in the jar) performs long
  straight walking, mouse-look walking, face-centre mining, face-centre placing, strafing, sprint-jumping
  and digging down: it produces **0 strikes** on the reference build. Movement inside a one-block corridor
  is excluded from the movement families because collision forces the centring there.

## Requirements

* Paper 1.21.11 (or a compatible fork), Java 21
* [PacketEvents](https://github.com/retrooper/packetevents) 2.15.0 in `plugins/`
* Optional: a GrimAC build with the external-check API (ServerDev fork) for alert forwarding
* Optional: Floodgate/Geyser (Bedrock players are excluded when present), AntiCore (no dependency)

## Install

1. Put `packetevents-spigot-2.15.0.jar` and `AntiBaritone-1.1.0.jar` in `plugins/`.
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
| `families.path-aim.*` | 85 %, 2 bins, 8 blocks | velocity-through-centres evidence |
| `families.heading-grid.*` | 72 %, 0.6°, 2 bins | 45° path-grid heading evidence |
| `families.rotation-noise.*` | 3.0°, lag-1 -0.25 | white-noise aim evidence |
| `families.pitch-leveling.*` | 8 ticks, 1° | nudge evidence |
| `scoring.alert-threshold` | 1.75 | weighted score for an alert |
| `scoring.min-families` | 2 | independent families required |
| `scoring.window-seconds` | 90 | evidence window |
| `scoring.decay-per-second` | 0.002 | score decay |
| `scoring.punish.enabled` | false | opt-in punishment |
| `alerts.permission` | `antibaritone.alerts` | who receives alerts |
| `integrations.grim.enabled` | true | forward alerts to GrimAC when its external-check API is present |
| `integrations.grim.suppress-native-alerts` | false | let GrimAC own alerts/punishments after flags are accepted |
| `debug.record-on-join` | false | JSONL capture for calibration |

## GrimAC integration

AntiBaritone can forward its alerts to [GrimAC](https://github.com/GrimAnticheat/Grim) when the running
GrimAC build exposes the external-check API (the ServerDev GrimAC fork). The alerts are registered as the
`antibaritone` check (`AntiBaritone`); one alert records one violation whose verbose text names every
contributing family and its evidence, with the score and family count. GrimAC then owns alerts, violation
levels, history and punishment commands. See [`docs/GRIM.md`](docs/GRIM.md) for the contract and
punishment examples.

`integrations.grim.suppress-native-alerts` defaults to `false`: native AntiBaritone alerts stay visible
until GrimAC is configured. Set it to `true` after adding a group (for example `checks: [AntiBaritone]`)
with an `[alert]` command in GrimAC's `punishments.yml`; the plugin then stops sending its own alert and
skips `scoring.punish` for accepted flags. Without the external-check API the integration is skipped with
one informational log line and detection is unchanged. `/antibaritone status` reports
`GrimAC active|unavailable|disabled`.

## Commands and permissions

| Command | Permission | Purpose |
|---|---|---|
| `/antibaritone status` | `antibaritone.admin` | sessions, evaluations, alerts, punishes, average evaluation time, TPS, MSPT, GrimAC state |
| `/antibaritone stats [player]` | `antibaritone.admin` | score, strikes, families, ping, estimated mouse step |
| `/antibaritone check <player>` | `antibaritone.admin` | per-family strikes and counters |
| `/antibaritone record <player\|all> [seconds]` | `antibaritone.record` | toggle a JSONL packet capture |
| `/antibaritone reset <player\|all>` | `antibaritone.admin` | clear detector state |
| `/antibaritone reload` | `antibaritone.admin` | reload `config.yml`/`messages.yml` |
| — | `antibaritone.bypass` | player is never judged |

## Performance

Microbenchmark of the full evaluation pass (all seven families, one new rotation and position per tick,
evaluated every second tick; `EngineBenchmark`, Java 25, single thread):

| Sessions | Evaluations | Per evaluation | Main-thread cost at 20 TPS |
|---|---|---|---|
| 100 | 100 000 | 6.9 µs | ≈0.35 ms per tick (0.7 % of a 50 ms tick) |
| 500 | 250 000 | 11.6 µs | ≈2.9 ms per tick (5.8 % of a 50 ms tick) |

Live profile on Paper 1.21.11 with mineflayer bots walking, strafing and looking around (sampled every
5 s with `/antibaritone status`):

| Sessions | Evaluations/s | Average evaluation | Plugin cost | Server TPS | Server MSPT |
|---|---|---|---|---|---|
| 0 (idle) | 0 | - | 0 | 20.0 | 0.25-1.0 ms |
| 10 bots | ~100 | 22-25 µs | ≈0.12 ms per tick | 20.0 | ≈5.1 ms |
| 25 bots | ~250 | 16-21 µs | ≈0.21 ms per tick | 19.9 | ≈8.9 ms |

The distance between idle and loaded MSPT is the bot load itself (player entities, movement and chunk
sending), not the detector; the plugin's measured share at 25 sessions is about 0.2 ms per tick. The load
runs produced zero alerts.

The packet path only appends to fixed-size single-producer/single-consumer rings; it performs no Bukkit
calls and no analysis. Evaluation is bounded by `evaluation.budget-millis` and round-robins players when
the budget is exceeded.

## Limitations

* Bedrock players are excluded: their rotations are not produced by a Java mouse.
* `randomLooking` above ~0.2 defeats the tight pitch tolerances; `path-aim` and `heading-grid` still
  fire, and a large `randomLooking113` is itself caught by `rotation-noise`.
* Elytra, swimming, vehicles and creative flight are skipped by design (different eye model).
* AntiBaritone reports **automation**, not a specific client: aim-assist mods, macros and other
  pathfinders can trigger the same geometry. Alerts include the evidence detail so staff can judge.
* No packet is cancelled: the module is detection-only by design.
* Alert forwarding requires the ServerDev GrimAC build; stock GrimAC is detected and skipped.

## Related modules

AntiBaritone is the automation-detection module of the same ServerDev stack as
[AntiCore](https://github.com/csgo228cheese-blip/anticore) (terrain and visibility core),
[AntiFreecam](https://github.com/csgo228cheese-blip/AntiFreecam) (terrain hiding),
[AntiESP](https://github.com/csgo228cheese-blip/AntiESP) (entity visibility) and
[AntiOre](https://github.com/csgo228cheese-blip/AntiOre) (ore hiding). It shares only the PacketEvents
runtime with them; it does not require AntiCore and does not touch the chunk pipeline.

## Tests

`mvn test` runs 69 unit and regression tests, including the module tests in `src/test/java`, the
GrimAC bridge tests (stub API) and seven
replays of captured traffic (`src/test/resources/records`): a real Baritone `#goto` session, four
real Baritone sessions with tuned settings (`freeLook=false`, `antiCheatCompatibility=false`,
`randomLooking=4/randomLooking113=10`, and zero jitter with `legitMine`), a real vanilla session and a
synthetic Baritone mix of centre-aimed mining and 26° traverse mining.

## License

MIT. See [`LICENSE`](LICENSE).