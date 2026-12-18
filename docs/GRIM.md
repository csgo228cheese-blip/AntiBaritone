# GrimAC integration

AntiBaritone can hand its alerts to [GrimAC](https://github.com/GrimAnticheat/Grim) so that one
anticheat owns the alert stream, violation levels, history and punishment commands. The integration is
optional: it activates only when GrimAC is installed **and** the running build exposes the
`ExternalCheckApi` contract (the ServerDev GrimAC fork in `grim-port`).

## What is registered

One aggregate external check:

| Stable id | Display name | Grim config name |
|---|---|---|
| `antibaritone` | `AntiBaritone` | `AntiBaritone` |

The definition is `setback=25`, `decay=0.05`, `experimental=false`. GrimAC reads optional overrides from
`AntiBaritone.decay`, `AntiBaritone.setbackvl`, `AntiBaritone.displayname` and
`AntiBaritone.description` in its own `config.yml`, exactly like a built-in check.

## When a flag is produced

AntiBaritone keeps its own evidence policy. A flag is sent only when the alert gate accepts the session:
score at or above `scoring.alert-threshold`, at least `scoring.min-families` independent families, one
high-confidence family and no active `scoring.alert-cooldown-seconds` cooldown. At that moment **one**
GrimAC violation is recorded on `antibaritone`. The verbose payload names every contributing family with
its evidence plus the score and family count, for example:

```
block-aim: 4 precise mining targets; path-aim: 95% of 60 moving ticks aimed at 17 block centres [score 4.5, 3 families]
```

The payload is truncated to the API limit (512 characters). Individual detector strikes that do not add
up to an alert are **not** sent to GrimAC, so GrimAC does not report single-family coincidences that
AntiBaritone itself would not report. This also means GrimAC sees one violation per AntiBaritone alert,
not one per family: the alert cooldown (120 s by default) is the flag rate.

## Punishments

Add a group to GrimAC's `punishments.yml`:

```yaml
Punishments:
  AntiBaritone:
    # One alert is one violation, so the window must cover several alerts. 300 s is too short for a
    # 120 s AntiBaritone cooldown; use at least 1800 s for a usable punishment count.
    remove-violations-after: 3600
    checks:
      - "AntiBaritone"
    commands:
      - "3:1 kick %player% [AntiBaritone] Automation detected"
      - "1:1 [alert]"
      - "1:1 [log]"
```

`3:1` means the third AntiBaritone violation runs the command, and every violation after that runs it
again; see GrimAC's own documentation for the threshold/interval syntax. Since one alert is one
violation, set the window long enough for the number of alerts you want to accumulate.

GrimAC matches a group by case-insensitive substring, so the stock `Misc` group's `Baritone` entry
already matches `AntiBaritone` and supplies its `[alert]`/`[log]` commands. Add the dedicated group when
you want a specific punishment threshold.

## Native alerts

`integrations.grim.suppress-native-alerts` defaults to `false`, so no alert is lost before GrimAC is
configured. Set it to `true` after the GrimAC group is set up to alert on the first violation. When
GrimAC accepts the forwarded flag and suppression is enabled:

* AntiBaritone does not send its own `alerts` chat/console message;
* `scoring.punish` is not run (GrimAC punishments own that decision);
* the `alerts` counter in `/antibaritone status` still increments.

Set it to `false` to keep AntiBaritone's alert message and `scoring.punish` in addition to GrimAC's
stream. Do not enable both punishment systems unless that is intentional.

## Without the API

Stock GrimAC does not contain `ExternalCheckApi`. AntiBaritone checks the API at enable time and on
GrimAC reload/enable events; if the API is missing it logs one informational line:

```
GrimAC is installed but does not expose the external-check API; AntiBaritone keeps using its own alerts.
```

Detection, native alerts, recording and commands continue unchanged. `/antibaritone status` reports
`GrimAC unavailable` in that case and `GrimAC active` when flags are being forwarded. Setting
`integrations.grim.enabled: false` reports `GrimAC disabled`.

## Implementation notes

* The API classes live in GrimAC's plugin class loader, so AntiBaritone does not compile against GrimAC
  and does not bundle it. `GrimBridge` loads `GrimAPIProvider` through the GrimAC plug-in class loader
  (accepting both the `getAPI()` alias and the API's original `get()`) and verifies that the returned
  object really implements `ExternalCheckApi`; a stock GrimAC or a different API version is rejected
  without a `ClassCastException`.
* Registration is idempotent. Re-registering the same id with the same definition is a no-op; a
  conflicting definition is rejected by GrimAC and rolled back by the bridge.
* Flags are submitted through `ExternalCheckApi.flag`, which schedules the actual violation on the
  player's Netty thread. The bridge is safe to call from the main thread and returns `false` for an
  offline player.
* GrimAC performs the violation level, alert, history and punishment work; AntiBaritone never writes
  GrimAC files directly.
* Every failure (missing API, registration error, rejected flag) is contained and logged; it never
  disables AntiBaritone detection.

## Testing

`GrimBridgeTest` uses a stub `GrimAPIProvider`/`ExternalCheckApi` in the test sources to verify
registration, rollback on a rejected registration, flag forwarding, verbose truncation, rejection of an
unsupported API and unregistration. `GrimIntegrationTest` pins the aggregate definition and the verbose
format. The live integration is exercised against the ServerDev GrimAC build with the synthetic
Baritone bot; the GrimAC `AntiBaritone` punishment group must fire and the console must show the
forwarded verbose text.