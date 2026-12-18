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
runs all six families every second tick — the live engine's workload without Bukkit or PacketEvents.
Java 25, single thread, after 200 warm-up passes:

| Sessions | Ticks | Evaluations | Elapsed | Per evaluation | Main-thread cost |
|---|---|---|---|---|---|
| 100 | 2 000 | 100 000 | 779 ms | 7.8 µs | ≈0.78 ms per second |
| 500 | 1 000 | 250 000 | 2 875 ms | 11.5 µs | ≈5.8 ms per second (0.58 % of the tick budget) |

The per-evaluation cost grows slightly with the session count (cache footprint), not linearly with time.
A pass over 100 moving players therefore costs about 0.8 ms of main-thread time per second, i.e. 0.016 ms
per tick.

## Live measurements

`/antibaritone status` reports the average evaluation pass measured by the engine itself. On the local
Paper 1.21.11 clone with one or two clients it reads 70–160 µs per pass, which is dominated by the fixed
per-pass Bukkit lookups (player, ping, game mode, effects) and JIT warm-up; the per-player marginal cost
is the microbenchmark figure. `/antibaritone check` shows family counters so a live regression can be
attributed to one detector.

## What is not measured here

The cost of PacketEvents decoding itself (one wrapper per received packet) is shared with every other
PacketEvents consumer on the server and is not part of this plugin's budget. The module does not send or
rewrite packets, so it adds no serialization work.