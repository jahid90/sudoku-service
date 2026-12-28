package org.jahiduls.sudokuservice.service.strategy;

import lombok.extern.log4j.Log4j2;
import org.jahiduls.sudokuservice.dao.Cell;
import org.jahiduls.sudokuservice.dao.Puzzle;
import org.jahiduls.sudokuservice.exceptions.UnsolvablePuzzleException;

import static org.jahiduls.sudokuservice.utilities.PuzzleDimensionUtils.puzzleBlockSize;
import static org.jahiduls.sudokuservice.utilities.PuzzleDimensionUtils.puzzleSize;
import static org.jahiduls.sudokuservice.utilities.PuzzleSolverUtils.isBlank;

@Log4j2
public class BruteForceStrategy implements SolverStrategy {

    @Override
    public PuzzleSolution solve(Puzzle puzzle) throws UnsolvablePuzzleException {

        final boolean solved = solveFromPosition(puzzle, 0);

        if (solved) {
            final PuzzleSolution solution = PuzzleSolution.builder().puzzle(puzzle).solved(true).build();
            log.info("Puzzle is solved! \n{}", solution.getPuzzle());

            return solution;
        }

        log.info("Puzzle could not be solved!");

        throw UnsolvablePuzzleException.newException().withMessage("Puzzle can not be solved").build();
    }

    private boolean solveFromPosition(Puzzle puzzle, int position) {

        final int size = puzzleSize();
        final int totalCells = size * size;

        for (int pos = position; pos < totalCells; pos++) {
            final int x = pos % size;
            final int y = pos / size;

            if (isBlank(puzzle, x, y)) {
                if (log.isDebugEnabled()) {
                    log.debug("Cell is blank at ({}, {}). Trying with candidates.", x, y);
                }

                return solveWithCandidatesAt(puzzle, x, y, pos);
            }
        }

        return true;
    }

    private boolean solveWithCandidatesAt(Puzzle puzzle, int x, int y, int pos) {

        final int size = puzzleSize();
        final int used = usedValuesMask(puzzle, x, y);

        for (int candidate = 1; candidate <= size; candidate++) {
            if ((used & (1 << candidate)) != 0) {
                continue;
            }

            // Update current position with a candidate
            puzzle.setCellAt(x, y, Cell.of(candidate));

            if (log.isDebugEnabled()) {
                log.debug("Placed candidate: {} at ({}, {})", candidate, x, y);
            }

            if (solveFromPosition(puzzle, pos + 1)) {
                return true;
            }

            // If puzzle has not yet been solved, revert the cell back to blank and try the next candidate
            puzzle.setCellAt(x, y, Cell.BLANK);

            if (log.isDebugEnabled()) {
                log.debug("Restored blank at ({}, {}) after candidate: {}", x, y, candidate);
            }
        }

        return false;
    }

    private int usedValuesMask(Puzzle puzzle, int x, int y) {

        final int size = puzzleSize();
        final int blockSize = puzzleBlockSize();
        int used = 0;

        for (int i = 0; i < size; i++) {
            used |= 1 << puzzle.getCellAt(i, y).getValue();
            used |= 1 << puzzle.getCellAt(x, i).getValue();
        }

        final int blockStartX = (x / blockSize) * blockSize;
        final int blockStartY = (y / blockSize) * blockSize;
        for (int by = blockStartY; by < blockStartY + blockSize; by++) {
            for (int bx = blockStartX; bx < blockStartX + blockSize; bx++) {
                used |= 1 << puzzle.getCellAt(bx, by).getValue();
            }
        }

        return used;
    }

}
