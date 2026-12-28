# Performance Verification Receipt

This document tracks measured solver latency and heap allocation receipts across the 4-PR optimization roadmap for `sudoku-service`.

## Roadmap

| PR | Focus |
| --- | --- |
| PR 1 | Fix `BruteForceStrategy` Y-bounds check, add solver unit tests, repeatable Gradle `benchmark` task & baseline receipt |
| PR 2 | Eliminate per-node `isSolved()` full-board scan and `Set<Integer>` / `PuzzleSolution` allocation churn in `BruteForceStrategy` |
| PR 3 | Add bitmask + MRV (minimum remaining values) `SolverStrategy` verified against `BruteForceStrategy` |
| PR 4 | Add naked-single constraint propagation and wire fast default strategy in `StrategyConfig` |

## Reproduce Locally

```sh
./gradlew test benchmark --no-daemon
```

## PR #1 Baseline (`BruteForceStrategy`)

- Environment: Rootless Podman `docker.io/library/maven:3.9-eclipse-temurin-17` (ARM64), Gradle 7.6.6
- All 60 unit tests passing (`./gradlew test --no-daemon`)

| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |
| --- | ---: | ---: | ---: | ---: |
| easy | 20 | 1615.549 | 80.777 | 16055.8 |
| medium | 20 | 99.690 | 4.985 | 251.4 |
| hard | 5 | 62136.013 | 12427.203 | 3345952.2 |
| backtrack_heavy | 3 | 597.091 | 199.030 | 38118.8 |

## PR #2 — Eliminate Per-Node `isSolved` Scan & `Set`/`PuzzleSolution` Churn (`BruteForceStrategy`)

- Environment: Rootless Podman `docker.io/library/maven:3.9-eclipse-temurin-17` (ARM64), Gradle 7.6.6
- All 62 unit tests passing (`./gradlew clean test build jacocoTestReport benchmark --no-daemon`)
- Changes: replaced per-node `isSolved(puzzle)` scan, `candidatesForCell` `Set<Integer>` allocations, and per-node `PuzzleSolution` wrapper allocations with primitive `boolean` backtracking, iterative blank skipping, a bitmask candidate check over row/column/block, and `log.isDebugEnabled()` guards on hot-path debug logs.
- Note: before/after deltas below use a fresh same-session baseline run captured immediately before editing `BruteForceStrategy.java` (allocation counts matched the PR #1 baseline identically; wall-clock timings are lower than the earlier PR #1 session due to host variance).

### Before vs After (Same-Session)

| Case | Iters | Before (ms/iter) | After (ms/iter) | Speedup | Before (KiB/iter) | After (KiB/iter) | Alloc Reduction |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| easy | 20 | 56.598 | 6.173 | 9.17x | 16055.8 | 48.1 | -99.70% (333.8x) |
| medium | 20 | 1.872 | 1.658 | 1.13x | 251.4 | 48.1 | -80.87% (5.2x) |
| hard | 5 | 6724.993 | 340.419 | 19.76x | 3345952.2 | 48.1 | -99.999% (69562.4x) |
| backtrack_heavy | 3 | 77.921 | 4.656 | 16.73x | 38118.8 | 48.1 | -99.87% (792.5x) |

Speedups are computed from unrounded `Total (ms)` ratios. The constant `48.1 KiB/iter` across all four cases is consistent with zero per-node allocation during recursion; the remaining per-iteration allocation comes from non-recursive overhead such as `Puzzle.from(template)` and `isValid()` in `SolverBenchmark` plus the single `PuzzleSolution` builder/instance returned by `BruteForceStrategy.solve()` (`log.info` is suppressed under default Log4j2 `ERROR` level in the standalone `JavaExec` benchmark).

### PR #2 Raw Output (`:benchmark` task from `./gradlew clean test build jacocoTestReport benchmark --no-daemon`)

| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |
| --- | ---: | ---: | ---: | ---: |
| easy | 20 | 123.453 | 6.173 | 48.1 |
| medium | 20 | 33.154 | 1.658 | 48.1 |
| hard | 5 | 1702.097 | 340.419 | 48.1 |
| backtrack_heavy | 3 | 13.969 | 4.656 | 48.1 |
