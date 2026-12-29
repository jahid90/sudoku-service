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

## PR #3 — Bitmask + MRV `SolverStrategy` (`BitmaskMrvStrategy`)

- Environment: Rootless Podman `docker.io/library/maven:3.9-eclipse-temurin-17` (ARM64), Gradle 7.6.6
- All 70 unit tests passing (`./gradlew clean test build jacocoTestReport benchmark --no-daemon`), including 8 new tests in `BitmaskMrvStrategyTest` (3 verifying identical 81-cell solutions against `BruteForceStrategy` across benchmark, test-data, and edge-case puzzles, and 5 covering empty-board validity, unsolvable/backtracking non-mutation, conflicting clues, and statelessness).
- Changes: added stateless `BitmaskMrvStrategy` implementing `SolverStrategy` with precomputed row/column/block lookup tables, primitive `int[]` bitmasks, Minimum Remaining Values (MRV) cell selection with immediate dead-end pruning, zero mutation on unsolvable/conflicting inputs, and write-back of only the filled blank cells. Extended `SolverBenchmark` to benchmark both strategies back-to-back (plus optional `brute`/`bitmask` CLI arg) and assert cell-by-cell identical solutions. `StrategyConfig` remains unchanged (default switch is PR #4).

### Before (`BruteForceStrategy`) vs After (`BitmaskMrvStrategy`, Same-Session)

| Case | Iters | BruteForce (ms/iter) | BitmaskMRV (ms/iter) | Speedup | BruteForce (KiB/iter) | BitmaskMRV (KiB/iter) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| easy | 20 | 8.202 | 1.494 | 5.49x | 48.1 | 48.9 |
| medium | 20 | 1.375 | 0.690 | 1.99x | 48.1 | 48.9 |
| hard | 5 | 405.455 | 3.623 | 111.91x | 48.1 | 48.9 |
| backtrack_heavy | 3 | 5.345 | 0.705 | 7.58x | 48.1 | 48.9 |

Speedups are computed from unrounded `totalNs` ratios. Both strategies stay constant in per-iteration heap allocation across all four cases, confirming zero per-node allocation during recursion. The `+0.8 KiB/iter` increase in `BitmaskMrvStrategy` (`48.9` vs `48.1 KiB/iter`) comes from the flat per-call primitive arrays (`rowMask`, `colMask`, `blockMask`, `emptyCells`, `solution`, ~856 bytes total); the remaining `~48.1 KiB/iter` is non-recursive harness and return overhead (`Puzzle.from(template)`, `isValid()`, and the returned `PuzzleSolution`).

### PR #3 Raw Output (`:benchmark` task from `./gradlew clean test build jacocoTestReport benchmark --no-daemon`)

#### `BruteForceStrategy`

| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |
| --- | ---: | ---: | ---: | ---: |
| easy | 20 | 164.033 | 8.202 | 48.1 |
| medium | 20 | 27.506 | 1.375 | 48.1 |
| hard | 5 | 2027.276 | 405.455 | 48.1 |
| backtrack_heavy | 3 | 16.035 | 5.345 | 48.1 |

#### `BitmaskMrvStrategy`

| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |
| --- | ---: | ---: | ---: | ---: |
| easy | 20 | 29.880 | 1.494 | 48.9 |
| medium | 20 | 13.797 | 0.690 | 48.9 |
| hard | 5 | 18.116 | 3.623 | 48.9 |
| backtrack_heavy | 3 | 2.114 | 0.705 | 48.9 |
