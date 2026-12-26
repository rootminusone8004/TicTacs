"use strict";
// The rules and the computer player: the same as game/ in the Android app.
// A square is an index 0..80: board * 9 + cell, both left to right, then top to bottom.

const Rules = (() => {
  const LINES = [[0, 1, 2], [3, 4, 5], [6, 7, 8], [0, 3, 6], [1, 4, 7], [2, 5, 8], [0, 4, 8], [2, 4, 6]];
  const MASKS = LINES.map((line) => line.reduce((mask, square) => mask | (1 << square), 0));
  const other = (player) => (player === "X" ? "O" : "X");

  /** boards and outcome are "" while open, then "X", "O" or "draw". forced is a board, or -1 for any. */
  const newGame = () => ({
    cells: Array(81).fill(""), boards: Array(9).fill(""), player: "X", forced: -1, last: -1, outcome: "",
  });

  const isBoardPlayable = (game, board) =>
    !game.outcome && !game.boards[board] && (game.forced < 0 || game.forced === board);

  const isLegal = (game, index) => Number.isInteger(index) && index >= 0 && index < 81 &&
    isBoardPlayable(game, Math.floor(index / 9)) && !game.cells[index];

  const legalMoves = (game) => game.cells.map((_, index) => index).filter((index) => isLegal(game, index));

  function outcomeAfterMove(squares, player) {
    if (LINES.some((line) => line.every((square) => squares[square] === player))) return player;
    return squares.every((square) => square) ? "draw" : "";
  }

  function play(game, index) {
    if (!isLegal(game, index)) throw new Error(`Illegal move: ${index}`);
    const board = Math.floor(index / 9);
    const cells = game.cells.with(index, game.player);
    const boards = game.boards.with(board, outcomeAfterMove(cells.slice(board * 9, board * 9 + 9), game.player));
    const outcome = outcomeAfterMove(boards, game.player);
    const next = index % 9;
    return {
      cells, boards, player: other(game.player), last: index, outcome,
      forced: outcome || boards[next] ? -1 : next,
    };
  }

  const replay = (moves) => moves.reduce(play, newGame());

  // ------------------------------------------------------------ the computer player

  const LEVELS = {
    easy: { depth: 1, randomChance: 0.4 },
    medium: { depth: 2, randomChance: 0 },
    hard: { depth: 12, randomChance: 0 },
  };
  const NODE_BUDGET = 200_000;
  const FULL = 0b111111111;
  const WIN = 1_000_000;
  const SQUARE_VALUE = [3, 2, 3, 2, 4, 2, 3, 2, 3];
  const IS_WIN = Array.from({ length: 512 }, (_, mask) => MASKS.some((line) => (mask & line) === line));

  /** Alpha-beta over bitboards. Side 0 is X, side 1 is O. */
  class Search {
    constructor(game) {
      this.cells = [Array(9).fill(0), Array(9).fill(0)];
      this.won = [0, 0];
      this.drawn = 0;
      this.forced = game.forced;
      this.side = game.player === "X" ? 0 : 1;
      this.nodes = 0;
      game.cells.forEach((player, index) => {
        if (player) this.cells[player === "X" ? 0 : 1][Math.floor(index / 9)] |= 1 << index % 9;
      });
      game.boards.forEach((outcome, board) => {
        if (outcome === "draw") this.drawn |= 1 << board;
        else if (outcome) this.won[outcome === "X" ? 0 : 1] |= 1 << board;
      });
    }

    /** The best of moves at this depth, or null if the node budget ran out first. */
    bestMove(moves, depth) {
      let best = null;
      let alpha = -2 * WIN;
      for (const move of moves) {
        const score = this.scoreAfter(Math.floor(move / 9), move % 9, depth, alpha, 2 * WIN, 1);
        if (this.nodes > NODE_BUDGET) return null;
        if (score > alpha) [alpha, best] = [score, move];
      }
      return best;
    }

    /** Plays a move, scores the result for the side that played it, and takes the move back. */
    scoreAfter(board, cell, depth, alpha, beta, ply) {
      const mover = this.side;
      const previousForced = this.forced;
      const bit = 1 << board;
      this.cells[mover][board] |= 1 << cell;
      if (IS_WIN[this.cells[mover][board]]) this.won[mover] |= bit;
      else if ((this.cells[0][board] | this.cells[1][board]) === FULL) this.drawn |= bit;
      const closed = this.won[0] | this.won[1] | this.drawn;
      this.forced = closed & (1 << cell) ? -1 : cell;
      this.side = 1 - mover;

      let score;
      if (IS_WIN[this.won[mover]]) score = WIN - ply;
      else if (closed === FULL) score = 0;
      else score = -this.negamax(depth - 1, -beta, -alpha, ply);

      this.side = mover;
      this.forced = previousForced;
      this.won[mover] &= ~bit;
      this.drawn &= ~bit;
      this.cells[mover][board] &= ~(1 << cell);
      return score;
    }

    negamax(depth, alpha, beta, ply) {
      this.nodes++;
      if (depth === 0 || this.nodes > NODE_BUDGET) return this.evaluate(this.side) - this.evaluate(1 - this.side);
      const closed = this.won[0] | this.won[1] | this.drawn;
      const [from, to] = this.forced < 0 ? [0, 8] : [this.forced, this.forced];
      let best = -2 * WIN;
      for (let board = from; board <= to; board++) {
        if (closed & (1 << board)) continue;
        const taken = this.cells[0][board] | this.cells[1][board];
        for (let cell = 0; cell < 9; cell++) {
          if (taken & (1 << cell)) continue;
          best = Math.max(best, this.scoreAfter(board, cell, depth, alpha, beta, ply + 1));
          alpha = Math.max(alpha, best);
          if (alpha >= beta) return best;
        }
      }
      return best;
    }

    evaluate(side) {
      const blocked = this.won[1 - side] | this.drawn;
      const closed = this.won[side] | blocked;
      let score = 25 * this.potential(this.won[side], blocked);
      for (let board = 0; board < 9; board++) {
        if (!(closed & (1 << board))) {
          score += SQUARE_VALUE[board] * this.potential(this.cells[side][board], this.cells[1 - side][board]);
        }
      }
      return score;
    }

    potential(mine, blocked) {
      let score = 0;
      for (let square = 0; square < 9; square++) if (mine & (1 << square)) score += SQUARE_VALUE[square];
      for (const line of MASKS) {
        if (line & blocked) continue;
        const held = line & mine;
        // One square is worth 1; two (more than one bit set) are worth 6.
        if (held) score += held & (held - 1) ? 6 : 1;
      }
      return score;
    }
  }

  function shuffled(items) {
    const result = [...items];
    for (let i = result.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [result[i], result[j]] = [result[j], result[i]];
    }
    return result;
  }

  function chooseMove(game, level) {
    const { depth: maxDepth, randomChance } = LEVELS[level];
    const moves = shuffled(legalMoves(game));
    if (moves.length === 1 || Math.random() < randomChance) return moves[0];
    const search = new Search(game);
    let best = moves[0];
    for (let depth = 1; depth <= maxDepth; depth++) {
      const found = search.bestMove([best, ...moves.filter((move) => move !== best)], depth);
      if (found === null) break;
      best = found;
    }
    return best;
  }

  return { newGame, play, replay, isLegal, isBoardPlayable, legalMoves, chooseMove };
})();
