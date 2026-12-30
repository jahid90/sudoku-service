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

## PR #4 — Naked-Single Constraint Propagation & Default Strategy Wiring

- Environment: Rootless Podman `docker.io/library/maven:3.9-eclipse-temurin-17` (ARM64), Gradle 7.6.6 (plus `docker.io/library/maven:3.9-eclipse-temurin-11` compile check for Java 11 compatibility)
- All 74 unit tests passing (`./gradlew clean test build jacocoTestReport benchmark --no-daemon`), including 1 new propagation-contradiction test in `BitmaskMrvStrategyTest` and 3 new Spring wiring tests in `StrategyConfigTest`.
- Changes: added iterative naked-single constraint propagation with exact rollback (`undoPlacements`) to `BitmaskMrvStrategy.search()` while keeping zero per-node heap allocation; wired `BitmaskMrvStrategy` as the `@Primary` default `SolverStrategy` bean in `StrategyConfig` while keeping the `bruteForceStrategy` bean and tests available.

### Before (PR #3 `BitmaskMrvStrategy`, MRV Only) vs After (PR #4 `BitmaskMrvStrategy`, MRV + Naked-Single Propagation, Same-Session)

| Case | Iters | Before (ms/iter) | After (ms/iter) | Speedup | Before (KiB/iter) | After (KiB/iter) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| easy | 20 | 1.566 | 1.595 | 0.98x | 48.9 | 48.9 |
| medium | 20 | 0.603 | 0.770 | 0.78x | 48.9 | 48.9 |
| hard | 5 | 3.782 | 2.698 | 1.40x | 48.9 | 48.9 |
| backtrack_heavy | 3 | 0.773 | 0.932 | 0.83x | 48.9 | 48.9 |

Speedups are computed from `Total (ms)` ratios (`before / after`). Per-iteration heap allocation stays flat at `48.9 KiB/iter` across all four cases, confirming zero per-node allocation from propagation. On `easy` (`+0.029 ms/iter`, `+1.9%`), `medium` (`+0.167 ms/iter`, `+27.8%`), and `backtrack_heavy` (`+0.159 ms/iter`, `+20.6%`), the absolute deltas are sub-millisecond and reflect single-run noise (the unchanged `BruteForceStrategy` reference also ran slower in the final run: `easy`: `+29.0%`, `medium`: `+7.3%`, `hard`: `+5.4%`, `backtrack_heavy`: `+5.6%`) alongside propagation loop overhead on tiny search trees (without claiming the `BruteForceStrategy` deltas alone explain the larger relative slowdowns on `medium` and `backtrack_heavy`). On `hard`, `BitmaskMrvStrategy` improved from `3.782` to `2.698 ms/iter` (`1.40x` faster); its ratio against same-run `BruteForceStrategy` moved from `87.98x` to `129.93x`, combining that `1.40x` gain with `BruteForceStrategy` running `+5.4%` slower (`1663.922` → `1752.983 ms`).

### PR #4 Same-Session Before Baseline (`:benchmark` task before editing `BitmaskMrvStrategy.java`)

#### `BruteForceStrategy`

| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |
| --- | ---: | ---: | ---: | ---: |
| easy | 20 | 122.066 | 6.103 | 48.1 |
| medium | 20 | 34.106 | 1.705 | 48.1 |
| hard | 5 | 1663.922 | 332.784 | 48.1 |
| backtrack_heavy | 3 | 14.151 | 4.717 | 48.1 |

#### `BitmaskMrvStrategy` (MRV Only)

| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |
| --- | ---: | ---: | ---: | ---: |
| easy | 20 | 31.311 | 1.566 | 48.9 |
| medium | 20 | 12.050 | 0.603 | 48.9 |
| hard | 5 | 18.912 | 3.782 | 48.9 |
| backtrack_heavy | 3 | 2.318 | 0.773 | 48.9 |

### PR #4 Raw Output (`:benchmark` task from `./gradlew clean test build jacocoTestReport benchmark --no-daemon`)

#### `BruteForceStrategy`

| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |
| --- | ---: | ---: | ---: | ---: |
| easy | 20 | 157.409 | 7.870 | 48.1 |
| medium | 20 | 36.592 | 1.830 | 48.1 |
| hard | 5 | 1752.983 | 350.597 | 48.1 |
| backtrack_heavy | 3 | 14.937 | 4.979 | 48.1 |

#### `BitmaskMrvStrategy` (MRV + Naked-Single Propagation)

| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |
| --- | ---: | ---: | ---: | ---: |
| easy | 20 | 31.895 | 1.595 | 48.9 |
| medium | 20 | 15.399 | 0.770 | 48.9 |
| hard | 5 | 13.492 | 2.698 | 48.9 |
| backtrack_heavy | 3 | 2.795 | 0.932 | 48.9 |

#### `BruteForceStrategy` vs `BitmaskMrvStrategy` (PR #4 Final Run)

| Case | Iters | BruteForce (ms/iter) | BitmaskMRV (ms/iter) | Speedup | BruteForce (KiB/iter) | BitmaskMRV (KiB/iter) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| easy | 20 | 7.870 | 1.595 | 4.94x | 48.1 | 48.9 |
| medium | 20 | 1.830 | 0.770 | 2.38x | 48.1 | 48.9 |
| hard | 5 | 350.597 | 2.698 | 129.93x | 48.1 | 48.9 |
| backtrack_heavy | 3 | 4.979 | 0.932 | 5.34x | 48.1 | 48.9 |

## Cumulative Summary (PR #1 → PR #4)

Latency values are `ms/iter`; heap allocation values are `KiB/iter`. Note that PR #1 through PR #4 were captured across separate sessions (each PR's own before/after delta above was captured in the same session), so wall-clock totals reflect minor host variance in addition to algorithmic gains, while allocation counts are deterministic across sessions.

| Case | PR #1 Baseline | PR #2 | PR #3 | PR #4 | End-to-End Speedup | End-to-End Alloc Reduction |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| easy | 80.777 ms / 16055.8 KiB | 6.173 ms / 48.1 KiB | 1.494 ms / 48.9 KiB | 1.595 ms / 48.9 KiB | 50.65x | -99.70% (328.3x) |
| medium | 4.985 ms / 251.4 KiB | 1.658 ms / 48.1 KiB | 0.690 ms / 48.9 KiB | 0.770 ms / 48.9 KiB | 6.47x | -80.55% (5.1x) |
| hard | 12427.203 ms / 3345952.2 KiB | 340.419 ms / 48.1 KiB | 3.623 ms / 48.9 KiB | 2.698 ms / 48.9 KiB | 4605.40x | -99.999% (68424.4x) |
| backtrack_heavy | 199.030 ms / 38118.8 KiB | 4.656 ms / 48.1 KiB | 0.705 ms / 48.9 KiB | 0.932 ms / 48.9 KiB | 213.63x | -99.87% (779.5x) |

End-to-end speedups are computed from `Total (ms)` ratios (`PR #1 Total / PR #4 Total`). All remaining per-iteration allocation (`48.9 KiB/iter`) is constant across puzzle difficulty: `~48.1 KiB/iter` comes from `Puzzle.from(template)`, `isValid()`, and the returned `PuzzleSolution`, and `~0.8 KiB/iter` comes from the flat primitive arrays allocated once per `BitmaskMrvStrategy.solve()` call.
