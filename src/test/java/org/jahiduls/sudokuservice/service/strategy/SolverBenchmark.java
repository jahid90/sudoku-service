package org.jahiduls.sudokuservice.service.strategy;

import com.sun.management.ThreadMXBean;
import org.jahiduls.sudokuservice.dao.Puzzle;
import org.jahiduls.sudokuservice.resource.PuzzleResource;
import org.jahiduls.sudokuservice.service.SudokuParser;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.jahiduls.sudokuservice.utilities.PuzzleDimensionUtils.puzzleSize;

/**
 * Repeatable CLI benchmark for SolverStrategy implementations.
 * Run with: ./gradlew benchmark
 * Optional arg: "brute", "bitmask", or "all" (default).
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

    private static final class BenchmarkResult {
        final BenchmarkCase benchmarkCase;
        final long totalNs;
        final long allocBytesPerIter;
        final Puzzle lastSolution;

        BenchmarkResult(BenchmarkCase benchmarkCase, long totalNs, long allocBytesPerIter, Puzzle lastSolution) {
            this.benchmarkCase = benchmarkCase;
            this.totalNs = totalNs;
            this.allocBytesPerIter = allocBytesPerIter;
            this.lastSolution = lastSolution;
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
        String mode = args.length > 0 ? args[0].toLowerCase(Locale.US) : "all";
        SudokuParser parser = new SudokuParser();
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        boolean allocSupported = bean.isThreadAllocatedMemorySupported();
        if (allocSupported && !bean.isThreadAllocatedMemoryEnabled()) {
            bean.setThreadAllocatedMemoryEnabled(true);
        }
        long tid = Thread.currentThread().getId();

        if ("brute".equals(mode)) {
            List<BenchmarkResult> bruteResults = runSuite(parser, new BruteForceStrategy(), bean, allocSupported, tid);
            printRawTable("BruteForceStrategy", bruteResults, allocSupported);
        } else if ("bitmask".equals(mode)) {
            List<BenchmarkResult> bitmaskResults = runSuite(parser, new BitmaskMrvStrategy(), bean, allocSupported, tid);
            printRawTable("BitmaskMrvStrategy", bitmaskResults, allocSupported);
        } else if ("all".equals(mode)) {
            List<BenchmarkResult> bruteResults = runSuite(parser, new BruteForceStrategy(), bean, allocSupported, tid);
            List<BenchmarkResult> bitmaskResults = runSuite(parser, new BitmaskMrvStrategy(), bean, allocSupported, tid);
            verifyIdenticalSolutions(bruteResults, bitmaskResults);

            printRawTable("BruteForceStrategy", bruteResults, allocSupported);
            System.out.println();
            printRawTable("BitmaskMrvStrategy", bitmaskResults, allocSupported);
            System.out.println();
            printComparisonTable(bruteResults, bitmaskResults, allocSupported);
        } else {
            throw new IllegalArgumentException("Unknown benchmark mode: " + mode + " (expected brute, bitmask, or all)");
        }
    }

    private static List<BenchmarkResult> runSuite(
            SudokuParser parser,
            SolverStrategy strategy,
            ThreadMXBean bean,
            boolean allocSupported,
            long tid
    ) throws Exception {
        List<BenchmarkResult> results = new ArrayList<>();

        for (BenchmarkCase bc : CASES) {
            Puzzle template = parser.parse(PuzzleResource.fromString(bc.rawPuzzle));

            for (int i = 0; i < bc.warmupIters; i++) {
                PuzzleSolution sol = strategy.solve(Puzzle.from(template));
                if (!sol.isSolved() || !sol.getPuzzle().isValid()) {
                    throw new IllegalStateException("Invalid warmup solution for " + bc.name);
                }
            }

            Puzzle lastSolution = null;
            long allocBefore = allocSupported ? bean.getThreadAllocatedBytes(tid) : -1;
            long startNs = System.nanoTime();
            for (int i = 0; i < bc.measuredIters; i++) {
                Puzzle copy = Puzzle.from(template);
                PuzzleSolution sol = strategy.solve(copy);
                if (!sol.isSolved() || !sol.getPuzzle().isValid()) {
                    throw new IllegalStateException("Invalid solution for " + bc.name);
                }
                lastSolution = sol.getPuzzle();
            }
            long elapsedNs = System.nanoTime() - startNs;
            long allocAfter = allocSupported ? bean.getThreadAllocatedBytes(tid) : -1;
            long allocBytesPerIter = allocSupported ? (allocAfter - allocBefore) / bc.measuredIters : -1;

            results.add(new BenchmarkResult(bc, elapsedNs, allocBytesPerIter, lastSolution));
        }

        return results;
    }

    private static void verifyIdenticalSolutions(
            List<BenchmarkResult> expectedResults,
            List<BenchmarkResult> actualResults
    ) {
        int size = puzzleSize();
        for (int i = 0; i < expectedResults.size(); i++) {
            BenchmarkResult expected = expectedResults.get(i);
            BenchmarkResult actual = actualResults.get(i);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    if (!expected.lastSolution.getCellAt(x, y).equals(actual.lastSolution.getCellAt(x, y))) {
                        throw new IllegalStateException(
                                "Solution mismatch for " + expected.benchmarkCase.name
                                        + " at (" + x + "," + y + "): expected "
                                        + expected.lastSolution.getCellAt(x, y)
                                        + ", got " + actual.lastSolution.getCellAt(x, y));
                    }
                }
            }
        }
    }

    private static void printRawTable(String label, List<BenchmarkResult> results, boolean allocSupported) {
        System.out.println("### " + label);
        System.out.println("| Case | Iters | Total (ms) | Per-iter (ms) | Alloc/iter (KiB) |");
        System.out.println("| --- | ---: | ---: | ---: | ---: |");

        for (BenchmarkResult r : results) {
            double totalMs = r.totalNs / 1_000_000.0;
            double perIterMs = totalMs / r.benchmarkCase.measuredIters;
            String allocStr = allocSupported
                    ? String.format(Locale.US, "%.1f", r.allocBytesPerIter / 1024.0)
                    : "n/a";
            System.out.printf(Locale.US, "| %s | %d | %.3f | %.3f | %s |%n",
                    r.benchmarkCase.name, r.benchmarkCase.measuredIters, totalMs, perIterMs, allocStr);
        }
    }

    private static void printComparisonTable(
            List<BenchmarkResult> beforeResults,
            List<BenchmarkResult> afterResults,
            boolean allocSupported
    ) {
        System.out.println("### Before (BruteForceStrategy) vs After (BitmaskMrvStrategy)");
        System.out.println("| Case | Iters | BruteForce (ms/iter) | BitmaskMRV (ms/iter) | Speedup | BruteForce (KiB/iter) | BitmaskMRV (KiB/iter) |");
        System.out.println("| --- | ---: | ---: | ---: | ---: | ---: | ---: |");

        for (int i = 0; i < beforeResults.size(); i++) {
            BenchmarkResult before = beforeResults.get(i);
            BenchmarkResult after = afterResults.get(i);
            double beforePerIterMs = (before.totalNs / 1_000_000.0) / before.benchmarkCase.measuredIters;
            double afterPerIterMs = (after.totalNs / 1_000_000.0) / after.benchmarkCase.measuredIters;
            double speedup = (double) before.totalNs / after.totalNs;
            String beforeAlloc = allocSupported
                    ? String.format(Locale.US, "%.1f", before.allocBytesPerIter / 1024.0)
                    : "n/a";
            String afterAlloc = allocSupported
                    ? String.format(Locale.US, "%.1f", after.allocBytesPerIter / 1024.0)
                    : "n/a";

            System.out.printf(Locale.US, "| %s | %d | %.3f | %.3f | %.2fx | %s | %s |%n",
                    before.benchmarkCase.name,
                    before.benchmarkCase.measuredIters,
                    beforePerIterMs,
                    afterPerIterMs,
                    speedup,
                    beforeAlloc,
                    afterAlloc);
        }
    }
}
