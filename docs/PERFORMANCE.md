# Performance

## Design budget

* Packet path (Netty, PacketEvents `MONITOR`): one ring append and a few volatile writes per packet; no
  Bukkit calls, no analysis, no allocation beyond the PacketEvents wrapper itself.
* Analysis (main thread): every `evaluation.interval-ticks` (default 2). Only samples newer than each
  family's cursor are processed. The pass is bounded by `evaluation.budget-millis` (default 2 ms) and
  round-robins players when the budget is exhausted.
* Memory per session: three fixed rings (`512` rotations, `512` positions, `128` actions) plus a small
  amount of family state — roughly 50 KB per online player.

## Microbenchmark

`EngineBenchmark` (test sources) creates N sessions, feeds one new rotation and position per tick and
runs all eight families every second tick - the live engine's workload without Bukkit or PacketEvents.
Java 25, single thread, after 200 warm-up passes:

At 20 TPS each session is evaluated 10 times per second (every second tick), so the live main-thread
cost follows directly from the per-evaluation figure:

| Sessions | Ticks | Evaluations | Elapsed | Per evaluation | Main-thread cost at 20 TPS |
|---|---|---|---|---|---|
| 100 | 2 000 | 100 000 | 686 ms | 6.9 µs | ≈0.35 ms per tick (0.7 % of a 50 ms tick) |
| 500 | 1 000 | 250 000 | 2 908 ms | 11.6 µs | ≈2.9 ms per tick (5.8 % of a 50 ms tick) |

The per-evaluation cost grows slightly with the session count (cache footprint), not linearly with time.

## Live measurements

`tools/ab_profile.js N 60` spawns N mineflayer bots that walk, strafe and look around on a flat world
(no Baritone), samples `/antibaritone status` every 5 seconds and records `elapsed_s,sessions,evaluated,
alerts,avg_us,tps,mspt`. Results on the reference Paper 1.21.11 clone (4 vCPU/8 GB VM, flat world,
view distance 8, simulation distance 6):

| Sessions | Evaluations/s | Average evaluation | Plugin cost per tick | Server TPS | Server MSPT |
|---|---|---|---|---|---|
| 0 (idle) | 0 | - | 0 | 20.0 | 0.25-1.0 ms |
| 10 bots | ~100 | 22-25 µs | ≈0.12 ms | 20.0 | ≈5.2 ms (4.4-6.7) |
| 25 bots | ~250 | 16-21 µs | ≈0.21 ms | 19.9 | ≈9.0 ms (8.6-9.9) |

The first sample after connect is discarded (JIT warm-up and chunk sending). The MSPT growth from idle
to 10/25 bots is the bots' own load (player entities, movement, chunk sending), not the detector: the
plugin's share is the average evaluation multiplied by the evaluation rate, about 0.2 ms of a 50 ms tick
at 25 moving players. The 10-bot and 25-bot runs produced 0 alerts. Raw samples:
[`measurements/perf-10-bots.csv`](measurements/perf-10-bots.csv) and
[`measurements/perf-25-bots.csv`](measurements/perf-25-bots.csv).

`/antibaritone status` reports the average evaluation pass measured by the engine itself (`totalNanos /
evaluations`). The first minute after a cold start is dominated by JIT warm-up (70-160 µs); after
warm-up it settles to the figures above. `/antibaritone check` shows family counters so a live regression
can be attributed to one detector.

## What is not measured here

The cost of PacketEvents decoding itself (one wrapper per received packet) is shared with every other
PacketEvents consumer on the server and is not part of this plugin's budget. The module does not send or
rewrite packets, so it adds no serialization work.