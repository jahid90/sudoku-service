package org.jahiduls.sudokuservice.service.strategy;

import com.sun.management.ThreadMXBean;
import org.jahiduls.sudokuservice.dao.Puzzle;
import org.jahiduls.sudokuservice.resource.PuzzleResource;
import org.jahiduls.sudokuservice.service.SudokuParser;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Repeatable CLI benchmark for SolverStrategy implementations.
 * Run with: ./gradlew benchmark
 */
public final class SolverBenchmark {

    public static final class BenchmarkCase {
        public final String name;
        public final String rawPuzzle;
        public final int warmupIters;
        public final int measuredIters;

        public BenchmarkCase(String name, String rawPuzzle, int warmupIters, int measuredIters) {
            this.name = name;
            this.rawPuzzle = rawPuzzle;
            this.warmupIters = warmupIters;
            this.measuredIters = measuredIters;
        }
    }

    public static final List<BenchmarkCase> CASES = Arrays.asList(
            new BenchmarkCase(
                    "easy",
                    "530070000600195000098000060800060003400803001700020006060000280000419005000080079",
                    5, 20),
            new BenchmarkCase(
                    "medium",
                    "000260701680070090190004500820100040004602900050003028009300074040050036703018000",
                    5, 20),
            new BenchmarkCase(
                    "hard",
                    "000600400700003600000091080000000000050180003000306045040200060903000000020000100",
                    2, 5),
            new BenchmarkCase(
                    "backtrack_heavy",
                    "005300000800000020070010500400005300010070006003200080060500009004000030000009700",
                    1, 3)
    );

    private SolverBenchmark() {
    }

    public static void main(String[] args) throws Exception {
        SudokuParser parser = new SudokuParser();
        SolverStrategy strategy = new BruteForceStrategy();
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        boolean allocSupported = bean.isThreadAllocatedMemorySupported();
        if (allocSupported && !bean.isThreadAllocatedMemoryEnabled()) {
            bean.setThreadAllocatedMemoryEnabled(true);
        }
        long tid = Thread.currentThread().getId();

        System.out.println("| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |");
        System.out.println("| --- | ---: | ---: | ---: | ---: |");

        for (BenchmarkCase bc : CASES) {
            Puzzle template = parser.parse(PuzzleResource.fromString(bc.rawPuzzle));

            for (int i = 0; i < bc.warmupIters; i++) {
                PuzzleSolution sol = strategy.solve(Puzzle.from(template));
                if (!sol.isSolved() || !sol.getPuzzle().isValid()) {
                    throw new IllegalStateException("Invalid warmup solution for " + bc.name);
                }
            }

            long allocBefore = allocSupported ? bean.getThreadAllocatedBytes(tid) : -1;
            long startNs = System.nanoTime();
            for (int i = 0; i < bc.measuredIters; i++) {
                Puzzle copy = Puzzle.from(template);
                PuzzleSolution sol = strategy.solve(copy);
                if (!sol.isSolved() || !sol.getPuzzle().isValid()) {
                    throw new IllegalStateException("Invalid solution for " + bc.name);
                }
            }
            long elapsedNs = System.nanoTime() - startNs;
            long allocAfter = allocSupported ? bean.getThreadAllocatedBytes(tid) : -1;

            double totalMs = elapsedNs / 1_000_000.0;
            double perIterMs = totalMs / bc.measuredIters;
            String allocStr = allocSupported
                    ? String.format(Locale.US, "%.1f", (allocAfter - allocBefore) / 1024.0 / bc.measuredIters)
                    : "n/a";

            System.out.printf(Locale.US, "| %s | %d | %.3f | %.3f | %s |%n",
                    bc.name, bc.measuredIters, totalMs, perIterMs, allocStr);
        }
    }
}
