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
