package org.jahiduls.sudokuservice.service.strategy;

import org.jahiduls.sudokuservice.dao.Cell;
import org.jahiduls.sudokuservice.dao.Puzzle;
import org.jahiduls.sudokuservice.exceptions.UnsolvablePuzzleException;
import org.jahiduls.sudokuservice.resource.PuzzleResource;
import org.jahiduls.sudokuservice.service.SudokuParser;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.jahiduls.sudokuservice.utilities.PuzzleDimensionUtils.puzzleSize;
import static org.jahiduls.sudokuservice.utilities.PuzzleSolverUtils.isSolved;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class BitmaskMrvStrategyTest {

    private final SudokuParser parser = new SudokuParser();
    private final BruteForceStrategy bruteForceStrategy = new BruteForceStrategy();
    private final BitmaskMrvStrategy bitmaskMrvStrategy = new BitmaskMrvStrategy();

    private Puzzle parse(String raw) throws Exception {
        return parser.parse(PuzzleResource.fromString(raw));
    }

    private void assertValidSolutionForClues(String raw, Puzzle solved) throws Exception {
        Puzzle clues = parse(raw);
        assertTrue("Expected puzzle to be completely filled", isSolved(solved));
        assertTrue("Expected solved puzzle to satisfy Sudoku constraints", solved.isValid());
        for (int y = 0; y < puzzleSize(); y++) {
            for (int x = 0; x < puzzleSize(); x++) {
                Cell clue = clues.getCellAt(x, y);
                if (!Cell.BLANK.equals(clue)) {
                    assertEquals("Clue at (" + x + "," + y + ") must be preserved", clue, solved.getCellAt(x, y));
                }
            }
        }
    }

    private void assertSameGrid(String label, Puzzle expected, Puzzle actual) {
        for (int y = 0; y < puzzleSize(); y++) {
            for (int x = 0; x < puzzleSize(); x++) {
                assertEquals(label + " mismatch at (" + x + "," + y + ")",
                        expected.getCellAt(x, y), actual.getCellAt(x, y));
            }
        }
    }

    private void assertMatchesBruteForce(String label, String raw) throws Exception {
        Puzzle expected = bruteForceStrategy.solve(parse(raw)).getPuzzle();
        PuzzleSolution actualSolution = bitmaskMrvStrategy.solve(parse(raw));
        assertTrue("Expected solved=true for " + label, actualSolution.isSolved());
        assertValidSolutionForClues(raw, actualSolution.getPuzzle());
        assertSameGrid(label, expected, actualSolution.getPuzzle());
    }

    @Test
    public void matchesBruteForceOnAllBenchmarkPuzzles() throws Exception {
        for (SolverBenchmark.BenchmarkCase bc : SolverBenchmark.CASES) {
            assertMatchesBruteForce(bc.name, bc.rawPuzzle);
        }
    }

    @Test
    public void matchesBruteForceOnTestDataPuzzles() throws Exception {
        String[] files = {"src/test/data/unsolved.txt", "src/test/data/hard.txt"};
        for (String path : files) {
            String raw = Files.readString(Paths.get(path), StandardCharsets.UTF_8).trim();
            assertMatchesBruteForce(path, raw);
        }
    }

    @Test
    public void matchesBruteForceOnEdgeCasePuzzles() throws Exception {
        String solvedRaw = "534678912672195348198342567859761423426853791713924856961537284287419635345286179";
        String lastBlank = "534678912672195348198342567859761423426853791713924856961537284287419635345286170";
        String firstBlank = "034678912672195348198342567859761423426853791713924856961537284287419635345286179";

        assertMatchesBruteForce("already_solved", solvedRaw);
        assertMatchesBruteForce("last_cell_blank", lastBlank);
        assertMatchesBruteForce("first_cell_blank", firstBlank);
    }

    @Test
    public void solvesEmptyPuzzle() throws Exception {
        String empty = "0".repeat(81);
        PuzzleSolution solution = bitmaskMrvStrategy.solve(parse(empty));
        assertTrue(solution.isSolved());
        assertValidSolutionForClues(empty, solution.getPuzzle());
    }

    @Test(expected = UnsolvablePuzzleException.class)
    public void throwsUnsolvableWhenNoCandidateExists() throws Exception {
        String unsolvable = "023456789"
                + "100000000"
                + "000000000"
                + "000000000"
                + "000000000"
                + "000000000"
                + "000000000"
                + "000000000"
                + "000000000";
        bitmaskMrvStrategy.solve(parse(unsolvable));
    }

    @Test
    public void throwsUnsolvableAndRestoresPuzzleAfterBacktracking() throws Exception {
        String unsolvable = "000456789"
                + "000000000"
                + "000000000"
                + "010000000"
                + "020000000"
                + "030000000"
                + "000000000"
                + "000000000"
                + "000000000";
        Puzzle original = parse(unsolvable);
        Puzzle puzzle = parse(unsolvable);
        assertTrue(puzzle.isValid());

        try {
            bitmaskMrvStrategy.solve(puzzle);
            fail("Expected UnsolvablePuzzleException");
        } catch (UnsolvablePuzzleException expected) {
            assertSameGrid("restored_after_backtracking", original, puzzle);
        }
    }

    @Test
    public void throwsUnsolvableOnConflictingCluesWithoutMutatingPuzzle() throws Exception {
        String[] conflicting = {
                // Row conflict
                "550000000" + "0".repeat(72),
                // Column conflict
                "500000000" + "500000000" + "0".repeat(63),
                // Block conflict
                "500000000" + "050000000" + "0".repeat(63),
                // Conflicting already-filled board
                "534678912672195348198342567859761423426853791713924856961537284287419635345286175"
        };

        for (int i = 0; i < conflicting.length; i++) {
            Puzzle original = parse(conflicting[i]);
            Puzzle puzzle = parse(conflicting[i]);
            try {
                bitmaskMrvStrategy.solve(puzzle);
                fail("Expected UnsolvablePuzzleException for conflicting case " + i);
            } catch (UnsolvablePuzzleException expected) {
                assertSameGrid("conflicting_case_" + i, original, puzzle);
            }
        }
    }

    @Test
    public void throwsUnsolvableAndDoesNotMutateWhenNakedSinglePropagationContradicts() throws Exception {
        String[] cases = {
                // Direct single-conflict: (0,0) forced to 1 leaves (1,0) with 0 candidates
                "003456789"
                        + "000000000"
                        + "000000000"
                        + "200000000"
                        + "000000000"
                        + "000000000"
                        + "020000000"
                        + "000000000"
                        + "000000000",
                // Multi-step cascade: (0,0)=1 forces (1,0)=2, leaving (1,6) with 0 candidates
                "003456789"
                        + "000000000"
                        + "000000000"
                        + "200000000"
                        + "000000000"
                        + "000000000"
                        + "405678913"
                        + "000000000"
                        + "000000000"
        };

        for (int i = 0; i < cases.length; i++) {
            Puzzle original = parse(cases[i]);
            Puzzle puzzle = parse(cases[i]);
            assertTrue("Expected valid input puzzle for case " + i, puzzle.isValid());
            try {
                bitmaskMrvStrategy.solve(puzzle);
                fail("Expected UnsolvablePuzzleException for propagation conflict case " + i);
            } catch (UnsolvablePuzzleException expected) {
                assertSameGrid("propagation_conflict_" + i, original, puzzle);
            }
        }
    }

    @Test
    public void isStatelessAcrossRepeatedInvocations() throws Exception {
        String easy = SolverBenchmark.CASES.get(0).rawPuzzle;
        String hard = SolverBenchmark.CASES.get(2).rawPuzzle;
        String unsolvable = "550000000" + "0".repeat(72);

        Puzzle firstEasy = bitmaskMrvStrategy.solve(parse(easy)).getPuzzle();
        try {
            bitmaskMrvStrategy.solve(parse(unsolvable));
            fail("Expected UnsolvablePuzzleException");
        } catch (UnsolvablePuzzleException expected) {
            // expected
        }
        Puzzle secondEasy = bitmaskMrvStrategy.solve(parse(easy)).getPuzzle();
        Puzzle hardSol = bitmaskMrvStrategy.solve(parse(hard)).getPuzzle();

        assertSameGrid("repeated_easy", firstEasy, secondEasy);
        assertValidSolutionForClues(hard, hardSol);
    }
}
