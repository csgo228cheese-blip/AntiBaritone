# AntiBaritone

Packet-level **Baritone / pathfinding-automation detection** for **Paper 1.21.0–26.4.0**. AntiBaritone reads
the player packet stream, recognises the geometry that Baritone (upstream and the Meteor fork) produces
and reports it with an evidence score. It never cancels packets and never modifies the world. Alerts can
optionally be forwarded to AntiCheat.

AntiBaritone is the automation-detection module of the ServerDev stack. It shares the PacketEvents
runtime with the visibility modules but does not depend on AntiCore:

| Module | Responsibility |
|---|---|
| [AntiCore](https://github.com/csgo228cheese-blip/AntiCore) | Terrain cache, ray tracing and visibility core |
| [AntiFreecam](https://github.com/csgo228cheese-blip/AntiFreecam) | Terrain and block visibility |
| [AntiESP](https://github.com/csgo228cheese-blip/AntiESP) | Entity visibility |
| [AntiXray](https://github.com/csgo228cheese-blip/AntiXray) | Ray-traced ore hiding |
| **AntiBaritone** (this plugin) | Baritone and pathfinding-automation detection (standalone) |
| [AntiScope](https://github.com/csgo228cheese-blip/AntiScope) | Client mod detection, device ids and persistent player statistics (standalone; shares only PacketEvents) |
| [AntiCheat](https://github.com/csgo228cheese-blip/AntiCheat) | Simulation anticheat with ServerDev detection extensions |

## Requirements

* Paper 1.21.0–26.4.0 (or a compatible fork)
* Java 21 for 1.21.x, Java 25 for 26.x
* PacketEvents 2.15.1 (installed as a server plugin)

26.4.1 is not supported until PacketEvents 2.15.2 is released. 1.20.x is not supported.
* Optional: AntiCheat with the external-check API for alert forwarding (the integration also accepts a
  legacy build whose plugin name is `GrimAC`)
* Optional: Floodgate/Geyser (Bedrock players are excluded when present)

## Build

```bash
mvn clean package
```

The plugin is written to `target/AntiBaritone-1.2.4.jar`.

```bash
mvn test
```

106 unit and regression tests, including replays of captured Baritone and vanilla traffic.

## Install

1. Put `packetevents-spigot-2.15.1.jar` and `AntiBaritone-1.2.4.jar` in `plugins/`.
2. Restart the server. `plugins/AntiBaritone/config.yml` and `messages.yml` are created on first start.
3. Give staff `antibaritone.alerts`; the console receives alerts by default.
4. Optional AntiCheat: install the ServerDev build and add a group with `checks: ["AntiBaritone"]` to
   `plugins/AntiCheat/punishments.yml` to enable punishment commands. AntiCheat migrates a legacy
   `plugins/GrimAC` data folder to `plugins/AntiCheat` automatically on first start; the `/grim` command
   and `grim.*` permissions are kept.

AntiBaritone does not require AntiCore, AntiCheat or Floodgate. PacketEvents is its only required external
plugin.

## How it works

Baritone does not hide its packets; it hides the **camera**. The server still receives:

* the aim it computes - the **centre of the mined block** (`RotationUtils.reachableCenter`), quantised to
  whole mouse pixels, with `randomLooking`/`randomLooking113` jitter;
* the **quarter-height point** it uses to place against a horizontal face
  (`MovementHelper.attemptToPlaceABlock`, local `y = 0.25`);
* the hard-coded **26 degree pitch** used while preparing a traverse (`MovementTraverse`);
* a **locked pitch** held for a whole break while `randomLooking113` jitters the yaw every tick and the
  crosshair sits off the block centre (traverse preparation and the shaft continuation above it);
* the **one-degree pitch nudge** towards `[-20, 10]` when a look target ignores pitch;
* a velocity vector that is re-aimed at the **centre of the next path node** every tick.

Each of those is a geometric invariant that a human mouse does not reproduce reliably. AntiBaritone turns
them into eight independent families:

| Family | Weight | What it keys on |
|---|---|---|
| `block-aim` | 1.5 | mining aimed within a sensitivity-scaled tolerance of the block centre, held or snapped, 4 distinct blocks, face-centre aim rejected, precision share ≥ 25% |
| `placement-aim` | 1.5 | crosshair hit vector at local `y = 0.25`/`0.75` on a horizontal face, 4 distinct placements |
| `traverse-pitch` | 1.5 | 26-degree flat-pitch break of the feet block with yaw movement, paired with the head block of the same column (or a one-block-high feet break with air above); one column/break suffices |
| `pitch-lock` | 1.5 | flat off-centre pitch for a whole break with oscillating yaw: 2 blocks at different heights with the same locked pitch, or 3 blocks at the locked 26-degree pitch |
| `pitch-leveling` | 0.5 | 8 consecutive 1 degree/tick pitch steps towards `[-20, 10]` (supporting evidence only) |
| `rotation-noise` | 1.0 | at least 0.35 degrees of white-noise aim while moving (negative lag-1 autocorrelation), the shape of `randomLooking113` at default settings |
| `heading-grid` | 1.0 | at least 72% of 60 moving ticks within 0.6 degrees of a 45 degree path-grid heading, 8 blocks, and white-noise steering micro-jitter (heading-delta sd ≥ 0.25°, ≥ 5 sign reversals, negative acceleration autocorrelation); wall slides, ordinary building, straight human walking and paused windows excluded |
| `path-aim` | 1.5 | at least 90% of 60 moving ticks with the velocity line through block centres, at least 10 distinct centres, 8 blocks, and the same steering micro-jitter gate; straight human walking on a bridge/road, ordinary building and paused windows excluded |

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
| `families.block-aim.*` | 1.35 deg / 0.20 deg, 4 targets, precision 25 % | centre-aim tolerances, evidence count and precision share |
| `families.placement-aim.*` | cursor 0.06, 4 targets | quarter-height placement evidence |
| `families.traverse-pitch.*` | 26 deg +/- 0.75 deg, 1 column | traverse evidence |
| `families.pitch-lock.*` | flat 0.10 deg, 2 heights or 3 blocks at 26 deg | locked-pitch mining evidence |
| `families.path-aim.*` | 90 %, 10 centres, 8 blocks, jitter 0.25 deg / lag-1 -0.20 / 5 reversals, span 120 ticks | velocity-through-centres + steering-jitter evidence |
| `families.heading-grid.*` | 72 %, 0.6 deg, 8 blocks, same jitter gate, span 120 ticks | 45 degree path-grid heading + steering-jitter evidence (wall slides, straight walking and ordinary building excluded) |
| `families.rotation-noise.*` | 0.35 deg, lag-1 -0.20 | white-noise aim evidence (default `randomLooking113` mini-jitter) |
| `families.pitch-leveling.*` | 8 ticks, 1 deg | nudge evidence (supporting only) |
| `scoring.alert-threshold` | 1.75 | weighted score for an alert |
| `scoring.min-families` | 2 | independent non-supporting families required |
| `scoring.supporting-families` | `pitch-leveling` | add score but do not count toward `min-families` |
| `scoring.window-seconds` | 90 | evidence window |
| `scoring.decay-per-second` | 0.002 | score decay |
| `scoring.alert-cooldown-seconds` | 120 | minimum interval between alerts |
| `scoring.punish.enabled` | false | opt-in punishment |
| `alerts.permission` | `antibaritone.alerts` | who receives alerts |
| `integrations.grim.enabled` | true | forward alerts to AntiCheat when its external-check API is present |
| `integrations.grim.suppress-native-alerts` | false | let AntiCheat own alerts/punishments after flags are accepted |
| `debug.record-on-join` | false | JSONL capture for calibration |

## AntiCheat integration

AntiCheat is the ServerDev fork of GrimAC 2.0. When AntiCheat with `ExternalCheckApi` is installed,
AntiBaritone registers one external check, `antibaritone` (`AntiBaritone`). The integration looks up the
`AntiCheat` plugin first and falls back to the legacy `GrimAC` plugin name, so an older build keeps
working. Every accepted alert records **one** violation; the verbose text names every contributing family
and its evidence, with the score and family count. AntiCheat then owns the alerts, violation level,
history and configured punishments.

Add a group to `plugins/AntiCheat/punishments.yml` (a legacy `plugins/GrimAC` data folder is migrated
automatically by AntiCheat on first start; the `/grim` command and `grim.*` permissions are unchanged):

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
visible until AntiCheat is configured. Set it to `true` after the group is set up; AntiBaritone then stops
sending its own alert and skips `scoring.punish` for accepted flags. A stock upstream GrimAC without the
API is detected and skipped with one informational log line; detection and native alerts continue.
`/antibaritone status` reports an `AntiCheat` state: `AntiCheat active`, `AntiCheat unavailable` or
`AntiCheat disabled`. See [`docs/GRIM.md`](docs/GRIM.md) for the contract and punishment details.

## Localization and per-world

`language: en_EN|ru_RU` selects `messages.yml` or `messages_ru_RU.yml`;
`player-locale: true` makes each player see messages in their own Minecraft locale
(`ru` → Russian, any other → English). Console/non-player senders use `language`.
`update-check: true` performs one asynchronous GitHub release check on startup and logs
a warning when a newer release exists; failures are silent at FINE level.

`worlds.<name>: false` disables evaluation in that world; world names are Bukkit names,
matching vanilla and Multiverse-Core (`/mv list`). Worlds not listed use the global
settings.

## Commands and permissions

| Command | Permission | Description |
|---|---|---|
| `/antibaritone help` | `antibaritone.command.help` | command list |
| `/antibaritone status` | `antibaritone.command.status` | sessions, evaluations, alerts, punishes, evaluation time, TPS, MSPT, AntiCheat state |
| `/antibaritone stats [player]` | `antibaritone.command.stats` | score, strikes, families, ping, estimated mouse step |
| `/antibaritone check <player>` | `antibaritone.command.check` | per-family strikes and counters |
| `/antibaritone record <player\|all> [seconds]` | `antibaritone.command.record` (legacy `antibaritone.record`) | toggle a JSONL packet capture |
| `/antibaritone reset <player\|all>` | `antibaritone.command.reset` | clear detector state |
| `/antibaritone reload` | `antibaritone.command.reload` | reload `config.yml`/`messages.yml` |

`antibaritone.admin` (default `op`) grants every `antibaritone.command.*` node as a child, so a
LuckPerms group can grant either the whole admin tree or one command. `antibaritone.bypass` (default
`false`) lets a player bypass every family. The console receives alerts by default; staff need
`antibaritone.alerts` for chat alerts. Aliases: `/ab`, `/antibar`.

## Compatibility notes

* **Bedrock players** are excluded: their rotations are not produced by a Java mouse.
* **Elytra, swimming, vehicles and creative flight** are skipped by design because the eye model differs.
* **`randomLooking` above ~0.2** defeats the tight pitch tolerances; `path-aim` and `heading-grid` still
  fire through the movement micro-jitter, and a large `randomLooking113` is caught by `rotation-noise`.
* **`randomLooking113 = 0`** removes the yaw noise; on a perfectly straight flat line the movement then
  matches a human sprinting along a bridge centreline and is intentionally not flagged by the movement
  families.
* AntiBaritone reports **automation**, not a specific client: aim-assist mods, macros and other
  pathfinders can trigger the same geometry. Alerts include the evidence detail so staff can judge.
* No packet is cancelled: the module is detection-only by design.
* **AntiCore** is not used; AntiBaritone only shares the PacketEvents runtime with the visibility stack.

## License

MIT - see `LICENSE`.