package org.jahiduls.sudokuservice.service.strategy;

import org.jahiduls.sudokuservice.dao.Cell;
import org.jahiduls.sudokuservice.dao.Puzzle;
import org.jahiduls.sudokuservice.resource.PuzzleResource;
import org.jahiduls.sudokuservice.service.SudokuParser;
import org.jahiduls.sudokuservice.service.SudokuSolver;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import static org.jahiduls.sudokuservice.utilities.PuzzleDimensionUtils.puzzleSize;
import static org.jahiduls.sudokuservice.utilities.PuzzleSolverUtils.isSolved;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(SpringRunner.class)
@SpringBootTest
public class StrategyConfigTest {

    @Autowired
    private SolverStrategy defaultStrategy;

    @Autowired
    @Qualifier("bruteForceStrategy")
    private SolverStrategy bruteForceStrategy;

    @Autowired
    private SudokuSolver sudokuSolver;

    private final SudokuParser parser = new SudokuParser();

    @Test
    public void defaultSolverStrategyIsBitmaskMrvStrategy() {
        assertTrue("Expected default SolverStrategy bean to be BitmaskMrvStrategy",
                defaultStrategy instanceof BitmaskMrvStrategy);
    }

    @Test
    public void bruteForceStrategyBeanRemainsAvailable() {
        assertTrue("Expected bruteForceStrategy bean to remain BruteForceStrategy",
                bruteForceStrategy instanceof BruteForceStrategy);
    }

    @Test
    public void sudokuSolverUsesDefaultStrategyToSolvePuzzle() throws Exception {
        String raw = SolverBenchmark.CASES.get(2).rawPuzzle;
        Puzzle clues = parser.parse(PuzzleResource.fromString(raw));
        Puzzle input = parser.parse(PuzzleResource.fromString(raw));

        Puzzle solved = sudokuSolver.solve(input);
        Puzzle expected = bruteForceStrategy.solve(parser.parse(PuzzleResource.fromString(raw))).getPuzzle();

        assertTrue("Expected solved puzzle to be completely filled", isSolved(solved));
        assertTrue("Expected solved puzzle to satisfy Sudoku constraints", solved.isValid());
        for (int y = 0; y < puzzleSize(); y++) {
            for (int x = 0; x < puzzleSize(); x++) {
                Cell clue = clues.getCellAt(x, y);
                if (!Cell.BLANK.equals(clue)) {
                    assertEquals("Clue at (" + x + "," + y + ") must be preserved", clue, solved.getCellAt(x, y));
                }
                assertEquals("Solution mismatch against BruteForceStrategy at (" + x + "," + y + ")",
                        expected.getCellAt(x, y), solved.getCellAt(x, y));
            }
        }
    }

}
