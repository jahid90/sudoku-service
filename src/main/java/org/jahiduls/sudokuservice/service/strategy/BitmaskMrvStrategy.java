package org.jahiduls.sudokuservice.service.strategy;

import lombok.extern.log4j.Log4j2;
import org.jahiduls.sudokuservice.dao.Cell;
import org.jahiduls.sudokuservice.dao.Puzzle;
import org.jahiduls.sudokuservice.exceptions.UnsolvablePuzzleException;

import static org.jahiduls.sudokuservice.utilities.PuzzleDimensionUtils.puzzleBlockSize;
import static org.jahiduls.sudokuservice.utilities.PuzzleDimensionUtils.puzzleSize;

/**
 * Stateless backtracking solver using row/column/block bitmasks and
 * Minimum Remaining Values (MRV) cell selection with immediate dead-end pruning.
 */
@Log4j2
public class BitmaskMrvStrategy implements SolverStrategy {

    private static final int SIZE = puzzleSize();
    private static final int BLOCK_SIZE = puzzleBlockSize();
    private static final int TOTAL_CELLS = SIZE * SIZE;
    private static final int ALL_CANDIDATES_MASK = (1 << SIZE) - 1;

    private static final int[] ROW = new int[TOTAL_CELLS];
    private static final int[] COL = new int[TOTAL_CELLS];
    private static final int[] BLOCK = new int[TOTAL_CELLS];

    static {
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                final int cellIdx = y * SIZE + x;
                ROW[cellIdx] = y;
                COL[cellIdx] = x;
                BLOCK[cellIdx] = (y / BLOCK_SIZE) * BLOCK_SIZE + (x / BLOCK_SIZE);
            }
        }
    }

    @Override
    public PuzzleSolution solve(Puzzle puzzle) throws UnsolvablePuzzleException {

        final int[] rowMask = new int[SIZE];
        final int[] colMask = new int[SIZE];
        final int[] blockMask = new int[SIZE];
        final int[] emptyCells = new int[TOTAL_CELLS];
        final int[] solution = new int[TOTAL_CELLS];
        int emptyCount = 0;

        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                final int cellIdx = y * SIZE + x;
                final Cell cell = puzzle.getCellAt(x, y);
                final int value = (cell == null || cell.getValue() == null) ? 0 : cell.getValue();

                if (value == 0) {
                    emptyCells[emptyCount++] = cellIdx;
                } else if (value < 1 || value > SIZE) {
                    log.info("Puzzle could not be solved due to out-of-range value {} at ({}, {}).", value, x, y);
                    throw UnsolvablePuzzleException.newException().withMessage("Puzzle can not be solved").build();
                } else {
                    final int bit = 1 << (value - 1);
                    final int b = BLOCK[cellIdx];
                    if (((rowMask[y] | colMask[x] | blockMask[b]) & bit) != 0) {
                        log.info("Puzzle could not be solved due to conflicting clue {} at ({}, {}).", value, x, y);
                        throw UnsolvablePuzzleException.newException().withMessage("Puzzle can not be solved").build();
                    }
                    rowMask[y] |= bit;
                    colMask[x] |= bit;
                    blockMask[b] |= bit;
                }
            }
        }

        final boolean solved = search(0, emptyCount, emptyCells, rowMask, colMask, blockMask, solution);

        if (!solved) {
            log.info("Puzzle could not be solved!");
            throw UnsolvablePuzzleException.newException().withMessage("Puzzle can not be solved").build();
        }

        for (int i = 0; i < emptyCount; i++) {
            final int cellIdx = emptyCells[i];
            puzzle.setCellAt(COL[cellIdx], ROW[cellIdx], Cell.of(solution[cellIdx]));
        }

        final PuzzleSolution puzzleSolution = PuzzleSolution.builder().puzzle(puzzle).solved(true).build();
        log.info("Puzzle is solved! \n{}", puzzleSolution.getPuzzle());

        return puzzleSolution;
    }

    private boolean search(
            int depth,
            int emptyCount,
            int[] emptyCells,
            int[] rowMask,
            int[] colMask,
            int[] blockMask,
            int[] solution
    ) {
        if (depth == emptyCount) {
            return true;
        }

        int bestIdx = depth;
        int bestMask = 0;
        int bestCount = SIZE + 1;

        for (int i = depth; i < emptyCount; i++) {
            final int cellIdx = emptyCells[i];
            final int candidates = ALL_CANDIDATES_MASK
                    & ~(rowMask[ROW[cellIdx]] | colMask[COL[cellIdx]] | blockMask[BLOCK[cellIdx]]);

            if (candidates == 0) {
                return false;
            }

            final int count = Integer.bitCount(candidates);
            if (count < bestCount) {
                bestCount = count;
                bestMask = candidates;
                bestIdx = i;
                if (count == 1) {
                    break;
                }
            }
        }

        final int originalAtDepth = emptyCells[depth];
        final int chosenCell = emptyCells[bestIdx];
        emptyCells[depth] = chosenCell;
        emptyCells[bestIdx] = originalAtDepth;

        final int r = ROW[chosenCell];
        final int c = COL[chosenCell];
        final int b = BLOCK[chosenCell];

        for (int mask = bestMask; mask != 0; mask &= mask - 1) {
            final int bit = mask & -mask;
            final int digit = Integer.numberOfTrailingZeros(bit) + 1;

            rowMask[r] |= bit;
            colMask[c] |= bit;
            blockMask[b] |= bit;
            solution[chosenCell] = digit;

            if (search(depth + 1, emptyCount, emptyCells, rowMask, colMask, blockMask, solution)) {
                return true;
            }

            rowMask[r] ^= bit;
            colMask[c] ^= bit;
            blockMask[b] ^= bit;
        }

        emptyCells[depth] = originalAtDepth;
        emptyCells[bestIdx] = chosenCell;

        return false;
    }

}
