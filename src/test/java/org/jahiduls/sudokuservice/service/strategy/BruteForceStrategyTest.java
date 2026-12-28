package org.jahiduls.sudokuservice.service.strategy;

import org.jahiduls.sudokuservice.dao.Cell;
import org.jahiduls.sudokuservice.dao.Puzzle;
import org.jahiduls.sudokuservice.exceptions.UnsolvablePuzzleException;
import org.jahiduls.sudokuservice.resource.PuzzleResource;
import org.jahiduls.sudokuservice.service.SudokuParser;
import org.junit.Test;

import static org.jahiduls.sudokuservice.utilities.PuzzleDimensionUtils.puzzleSize;
import static org.jahiduls.sudokuservice.utilities.PuzzleSolverUtils.isSolved;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class BruteForceStrategyTest {

    private final SudokuParser parser = new SudokuParser();
    private final BruteForceStrategy strategy = new BruteForceStrategy();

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

    @Test
    public void solvesAllStandardBenchmarkPuzzles() throws Exception {
        for (SolverBenchmark.BenchmarkCase bc : SolverBenchmark.CASES) {
            Puzzle puzzle = parse(bc.rawPuzzle);
            PuzzleSolution solution = strategy.solve(puzzle);
            assertTrue("Expected solved=true for " + bc.name, solution.isSolved());
            assertValidSolutionForClues(bc.rawPuzzle, solution.getPuzzle());
        }
    }

    @Test
    public void returnsAlreadySolvedPuzzleUnchanged() throws Exception {
        String solvedRaw = "534678912672195348198342567859761423426853791713924856961537284287419635345286179";
        Puzzle puzzle = parse(solvedRaw);
        PuzzleSolution solution = strategy.solve(puzzle);
        assertTrue(solution.isSolved());
        assertValidSolutionForClues(solvedRaw, solution.getPuzzle());
    }

    @Test
    public void solvesPuzzleWithOnlyLastCellBlank() throws Exception {
        String lastBlank = "534678912672195348198342567859761423426853791713924856961537284287419635345286170";
        Puzzle puzzle = parse(lastBlank);
        PuzzleSolution solution = strategy.solve(puzzle);
        assertTrue(solution.isSolved());
        assertEquals(Cell.NINE, solution.getPuzzle().getCellAt(8, 8));
        assertValidSolutionForClues(lastBlank, solution.getPuzzle());
    }

    @Test
    public void solvesPuzzleWithOnlyFirstCellBlank() throws Exception {
        String firstBlank = "034678912672195348198342567859761423426853791713924856961537284287419635345286179";
        Puzzle puzzle = parse(firstBlank);
        PuzzleSolution solution = strategy.solve(puzzle);
        assertTrue(solution.isSolved());
        assertEquals(Cell.FIVE, solution.getPuzzle().getCellAt(0, 0));
        assertValidSolutionForClues(firstBlank, solution.getPuzzle());
    }

    @Test(expected = UnsolvablePuzzleException.class)
    public void throwsUnsolvableWhenNoCandidateExists() throws Exception {
        // Cell (0,0) is blank, while row 0 + col 0 + block 0 already contain 1..9
        String unsolvable = "023456789"
                + "100000000"
                + "000000000"
                + "000000000"
                + "000000000"
                + "000000000"
                + "000000000"
                + "000000000"
                + "000000000";
        Puzzle puzzle = parse(unsolvable);
        strategy.solve(puzzle);
    }

    @Test
    public void throwsUnsolvableAndRestoresPuzzleAfterBacktracking() throws Exception {
        // Valid puzzle where (0,0) has candidates 1, 2, 3, each failing at (1,0) because column 1 has 1, 2, 3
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
            strategy.solve(puzzle);
            fail("Expected UnsolvablePuzzleException");
        } catch (UnsolvablePuzzleException expected) {
            for (int y = 0; y < puzzleSize(); y++) {
                for (int x = 0; x < puzzleSize(); x++) {
                    assertEquals("Cell at (" + x + "," + y + ") must be restored after backtracking",
                            original.getCellAt(x, y), puzzle.getCellAt(x, y));
                }
            }
        }
    }
}
