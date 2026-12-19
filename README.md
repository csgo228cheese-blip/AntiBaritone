# AntiBaritone

Packet-level **Baritone / pathfinding-automation detection** for **Paper 1.21.11**. AntiBaritone reads
the player packet stream, recognises the geometry that Baritone (upstream and the Meteor fork) produces
and reports it with an evidence score. It never cancels packets and never modifies the world. Alerts can
optionally be forwarded to GrimAC.

AntiBaritone is the automation-detection module of the ServerDev stack. It shares the PacketEvents
runtime with the visibility modules but does not depend on AntiCore:

| Module | Responsibility |
|---|---|
| [AntiCore](https://github.com/csgo228cheese-blip/AntiCore) | Terrain cache, ray tracing and visibility core |
| [AntiFreecam](https://github.com/csgo228cheese-blip/AntiFreecam) | Terrain and block visibility |
| [AntiESP](https://github.com/csgo228cheese-blip/AntiESP) | Entity visibility |
| [AntiOre](https://github.com/csgo228cheese-blip/AntiOre) | Ore hiding |
| **AntiBaritone** (this plugin) | Baritone and pathfinding-automation detection (standalone) |
| [AntiHide](https://github.com/csgo228cheese-blip/AntiHide) | Client mod and translation-filter detection (standalone) |

## Requirements

* Paper 1.21.11 (or a compatible fork)
* Java 21
* PacketEvents 2.15.0 (installed as a server plugin)
* Optional: a GrimAC build with the external-check API for alert forwarding
* Optional: Floodgate/Geyser (Bedrock players are excluded when present)

## Build

```bash
mvn clean package
```

The plugin is written to `target/AntiBaritone-1.1.0.jar`.

```bash
mvn test
```

69 unit and regression tests, including replays of captured Baritone and vanilla traffic.

## Install

1. Put `packetevents-spigot-2.15.0.jar` and `AntiBaritone-1.1.0.jar` in `plugins/`.
2. Restart the server. `plugins/AntiBaritone/config.yml` and `messages.yml` are created on first start.
3. Give staff `antibaritone.alerts`; the console receives alerts by default.
4. Optional GrimAC: install the ServerDev build and add a group with `checks: ["AntiBaritone"]` to
   `plugins/GrimAC/punishments.yml` to enable punishment commands.

AntiBaritone does not require AntiCore, GrimAC or Floodgate. PacketEvents is its only required external
plugin.

## How it works

Baritone does not hide its packets; it hides the **camera**. The server still receives:

* the aim it computes - the **centre of the mined block** (`RotationUtils.reachableCenter`), quantised to
  whole mouse pixels, with `randomLooking`/`randomLooking113` jitter;
* the **quarter-height point** it uses to place against a horizontal face
  (`MovementHelper.attemptToPlaceABlock`, local `y = 0.25`);
* the hard-coded **26 degree pitch** used while preparing a two-block traverse (`MovementTraverse`);
* the **one-degree pitch nudge** towards `[-20, 10]` when a look target ignores pitch;
* a velocity vector that is re-aimed at the **centre of the next path node** every tick.

Each of those is a geometric invariant that a human mouse does not reproduce reliably. AntiBaritone turns
them into seven independent families:

| Family | Weight | What it keys on |
|---|---|---|
| `block-aim` | 1.5 | mining aimed within a sensitivity-scaled tolerance of the block centre, held or snapped, 4 distinct blocks |
| `placement-aim` | 1.5 | crosshair hit vector at local `y = 0.25`/`0.75` on a horizontal face, 4 distinct placements |
| `traverse-pitch` | 1.5 | sprinting, both blocks of a column mined, feet block at 26 degrees with a flat pitch and a moving yaw, 3 columns |
| `pitch-leveling` | 0.5 | 8 consecutive 1 degree/tick pitch steps towards `[-20, 10]` |
| `rotation-noise` | 1.0 | at least 3 degrees of white-noise aim while moving (negative lag-1 autocorrelation), the shape of `randomLooking113` |
| `heading-grid` | 1.0 | at least 72% of 60 moving ticks within 0.6 degrees of a 45 degree path-grid heading, at least 2 heading bins and 8 blocks |
| `path-aim` | 1.5 | at least 85% of 60 moving ticks with the velocity line through block centres, at least 3 distinct centres, 2 heading bins and 8 blocks |

### Evidence and guards

* A family emits a **strike** only when its complete condition is met, never per packet.
* An alert needs `scoring.alert-threshold` (default 1.75), at least `scoring.min-families` (2) distinct
  families in `scoring.window-seconds` (90) and one strike from `high-confidence-families`.
* **Punishment is disabled by default.** Alerts are informational; a punish command is opt-in.
* Guards: TPS below 18, ping above 250 ms (timing families), 2 s warm-up after join/teleport/respawn/world
  change, creative/spectator, vehicles, gliding, swimming, death, Bedrock clients (Floodgate/Geyser) and
  the `antibaritone.bypass` permission.
* Movement inside a one-block corridor is excluded from the movement families because collision forces
  the centring there.
* Packet threads only append to fixed-size rings; all analysis runs on the main thread under
  `evaluation.budget-millis` (default 2 ms) with round-robin scheduling.

See [`docs/DETECTION.md`](docs/DETECTION.md) for the exact formulas and Baritone source functions,
[`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for the threading model and
[`docs/PERFORMANCE.md`](docs/PERFORMANCE.md) for the measurements.

## Configuration

`config.yml` is documented inline and carries `config-version`. The main knobs:

| Key | Default | Meaning |
|---|---|---|
| `evaluation.interval-ticks` | 2 | detector cadence |
| `evaluation.budget-millis` | 2 | soft main-thread budget per pass (round-robin when exceeded) |
| `evaluation.min-tps` | 18.0 | pause below this TPS |
| `evaluation.max-ping-millis` | 250 | disable timing-sensitive families above this ping |
| `evaluation.warmup-millis` | 2000 | no judgement after join/teleport/respawn/world change |
| `families.block-aim.*` | 1.35 deg / 0.20 deg, 4 targets | centre-aim tolerances and evidence count |
| `families.placement-aim.*` | cursor 0.06, 4 targets | quarter-height placement evidence |
| `families.traverse-pitch.*` | 26 deg +/- 0.75 deg, 3 columns | traverse evidence |
| `families.path-aim.*` | 85 %, 2 bins, 8 blocks | velocity-through-centres evidence |
| `families.heading-grid.*` | 72 %, 0.6 deg, 2 bins | 45 degree path-grid heading evidence |
| `families.rotation-noise.*` | 3.0 deg, lag-1 -0.25 | white-noise aim evidence |
| `families.pitch-leveling.*` | 8 ticks, 1 deg | nudge evidence |
| `scoring.alert-threshold` | 1.75 | weighted score for an alert |
| `scoring.min-families` | 2 | independent families required |
| `scoring.window-seconds` | 90 | evidence window |
| `scoring.decay-per-second` | 0.002 | score decay |
| `scoring.alert-cooldown-seconds` | 120 | minimum interval between alerts |
| `scoring.punish.enabled` | false | opt-in punishment |
| `alerts.permission` | `antibaritone.alerts` | who receives alerts |
| `integrations.grim.enabled` | true | forward alerts to GrimAC when its external-check API is present |
| `integrations.grim.suppress-native-alerts` | false | let GrimAC own alerts/punishments after flags are accepted |
| `debug.record-on-join` | false | JSONL capture for calibration |

## GrimAC integration

When the ServerDev GrimAC build with `ExternalCheckApi` is installed, AntiBaritone registers one external
check, `antibaritone` (`AntiBaritone`). Every accepted alert records **one** violation; the verbose text
names every contributing family and its evidence, with the score and family count. GrimAC then owns the
alerts, violation level, history and configured punishments.

Add a group to `plugins/GrimAC/punishments.yml`:

```yaml
Punishments:
  AntiBaritone:
    remove-violations-after: 3600
    checks:
      - "AntiBaritone"
    commands:
      - "3:1 kick %player% [AntiBaritone] Automation detected"
      - "1:1 [alert]"
      - "1:1 [log]"
```

`integrations.grim.suppress-native-alerts` defaults to `false`, so native AntiBaritone alerts stay
visible until GrimAC is configured. Set it to `true` after the group is set up; AntiBaritone then stops
sending its own alert and skips `scoring.punish` for accepted flags. A stock GrimAC without the API is
detected and skipped with one informational log line; detection and native alerts continue.
`/antibaritone status` reports `GrimAC active`, `GrimAC unavailable` or `GrimAC disabled`. See
[`docs/GRIM.md`](docs/GRIM.md) for the contract and punishment details.

## Commands and permissions

| Command | Permission | Description |
|---|---|---|
| `/antibaritone status` | `antibaritone.admin` | sessions, evaluations, alerts, punishes, evaluation time, TPS, MSPT, GrimAC state |
| `/antibaritone stats [player]` | `antibaritone.admin` | score, strikes, families, ping, estimated mouse step |
| `/antibaritone check <player>` | `antibaritone.admin` | per-family strikes and counters |
| `/antibaritone record <player\|all> [seconds]` | `antibaritone.record` | toggle a JSONL packet capture |
| `/antibaritone reset <player\|all>` | `antibaritone.admin` | clear detector state |
| `/antibaritone reload` | `antibaritone.admin` | reload `config.yml`/`messages.yml` |

`antibaritone.bypass` (default `false`) lets a player bypass every family. The console receives alerts
by default; staff need `antibaritone.alerts` for chat alerts.

## Compatibility notes

* **Bedrock players** are excluded: their rotations are not produced by a Java mouse.
* **Elytra, swimming, vehicles and creative flight** are skipped by design because the eye model differs.
* **`randomLooking` above ~0.2** defeats the tight pitch tolerances; `path-aim` and `heading-grid` still
  fire, and a large `randomLooking113` is caught by `rotation-noise`.
* AntiBaritone reports **automation**, not a specific client: aim-assist mods, macros and other
  pathfinders can trigger the same geometry. Alerts include the evidence detail so staff can judge.
* No packet is cancelled: the module is detection-only by design.
* **AntiCore** is not used; AntiBaritone only shares the PacketEvents runtime with the visibility stack.

## License

MIT - see `LICENSE`.