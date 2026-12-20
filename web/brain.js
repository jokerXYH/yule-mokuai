(function (root) {
  "use strict";

  var BOARD_SIZE = 7;
  var CELL_COUNT = BOARD_SIZE * BOARD_SIZE;
  var EMPTY = 0;
  var HUMAN = 1;
  var COMPUTER = 2;
  var INF = 1000000000;
  var TERMINAL_UNIT = 10000;
  var HARD_TIME_MS = 500;
  var RANDOM_NOISE = 8;

  function currentTime() {
    if (typeof performance !== "undefined" && typeof performance.now === "function") {
      return performance.now();
    }
    return Date.now();
  }

  // Precompute board geometry once at load time. ringAI itself keeps no state.
  var NEIGHBORS = [];      // Cells at Chebyshev distance 1 (copy destinations / flip area).
  var DISTANCE_TWO = [];   // Cells at Chebyshev distance exactly 2 (jump destinations).
  var POSITION_WEIGHT = new Int8Array(CELL_COUNT);
  var IS_CORNER = new Uint8Array(CELL_COUNT);

  (function buildGeometry() {
    var r, c, dr, dc, rr, cc, idx, dist;
    for (r = 0; r < BOARD_SIZE; r++) {
      for (c = 0; c < BOARD_SIZE; c++) {
        idx = r * BOARD_SIZE + c;
        var near = [];
        var far = [];
        for (dr = -2; dr <= 2; dr++) {
          for (dc = -2; dc <= 2; dc++) {
            if (dr === 0 && dc === 0) continue;
            rr = r + dr;
            cc = c + dc;
            if (rr < 0 || rr >= BOARD_SIZE || cc < 0 || cc >= BOARD_SIZE) continue;
            dist = Math.max(Math.abs(dr), Math.abs(dc));
            if (dist === 1) near.push(rr * BOARD_SIZE + cc);
            else if (dist === 2) far.push(rr * BOARD_SIZE + cc);
          }
        }
        NEIGHBORS.push(near);
        DISTANCE_TWO.push(far);

        var isEdge = r === 0 || r === BOARD_SIZE - 1 || c === 0 || c === BOARD_SIZE - 1;
        var isCorner = (r === 0 || r === BOARD_SIZE - 1) && (c === 0 || c === BOARD_SIZE - 1);
        IS_CORNER[idx] = isCorner ? 1 : 0;
        POSITION_WEIGHT[idx] = isCorner ? 6 : (isEdge ? 2 : 1);
      }
    }
  })();

  function copyBoard(a) {
    var b = new Uint8Array(CELL_COUNT);
    for (var i = 0; i < CELL_COUNT; i++) b[i] = a[i];
    return b;
  }

  function countAdjacentOpponents(board, to, opponent) {
    var cells = NEIGHBORS[to];
    var count = 0;
    for (var i = 0; i < cells.length; i++) {
      if (board[cells[i]] === opponent) count++;
    }
    return count;
  }

  // Each move is [from, to, distance (1=copy, 2=jump), flips, orderScore].
  function generateMoves(board, player) {
    var moves = [];
    var opponent = 3 - player;
    for (var from = 0; from < CELL_COUNT; from++) {
      if (board[from] !== player) continue;

      var near = NEIGHBORS[from];
      for (var i = 0; i < near.length; i++) {
        var to1 = near[i];
        if (board[to1] === EMPTY) {
          moves.push([from, to1, 1, countAdjacentOpponents(board, to1, opponent), 0]);
        }
      }

      var far = DISTANCE_TWO[from];
      for (var j = 0; j < far.length; j++) {
        var to2 = far[j];
        if (board[to2] === EMPTY) {
          moves.push([from, to2, 2, countAdjacentOpponents(board, to2, opponent), 0]);
        }
      }
    }
    return moves;
  }

  // Returns a new board; the input board is never modified.
  function applyMove(board, move) {
    var next = board.slice();
    var from = move[0];
    var to = move[1];
    var player = board[from];
    var opponent = 3 - player;

    if (move[2] === 2) next[from] = EMPTY;
    next[to] = player;

    var cells = NEIGHBORS[to];
    for (var i = 0; i < cells.length; i++) {
      var idx = cells[i];
      if (next[idx] === opponent) next[idx] = player;
    }
    return next;
  }

  function orderMoves(moves) {
    for (var i = 0; i < moves.length; i++) {
      var m = moves[i];
      var score = m[3] * 14 + POSITION_WEIGHT[m[1]] * 2;
      if (m[2] === 2) {
        score -= 5;
        if (IS_CORNER[m[0]]) score -= 4;
      }
      m[4] = score;
    }
    moves.sort(function (a, b) {
      return b[4] - a[4];
    });
  }

  // Static evaluation from the computer's (player 2) point of view.
  function evaluate(board) {
    var i, k, v, cells;
    var myStones = 0;
    var oppStones = 0;
    var positionScore = 0;
    var myFrontier = 0;
    var oppFrontier = 0;
    var myStable = 0;
    var oppStable = 0;

    for (i = 0; i < CELL_COUNT; i++) {
      v = board[i];
      if (v === EMPTY) continue;

      var exposed = false;
      cells = NEIGHBORS[i];
      for (k = 0; k < cells.length; k++) {
        if (board[cells[k]] === EMPTY) {
          exposed = true;
          break;
        }
      }

      if (v === COMPUTER) {
        myStones++;
        positionScore += POSITION_WEIGHT[i];
        if (exposed) myFrontier++;
        else myStable++;
      } else {
        oppStones++;
        positionScore -= POSITION_WEIGHT[i];
        if (exposed) oppFrontier++;
        else oppStable++;
      }
    }

    if (!myStones || !oppStones || myStones + oppStones === CELL_COUNT) return terminalScore(board);

    // Distinct empty cells that each side can reach in one move.
    var myMobility = 0;
    var oppMobility = 0;
    for (i = 0; i < CELL_COUNT; i++) {
      if (board[i] !== EMPTY) continue;

      var nearMe = false;
      var nearOpp = false;
      cells = NEIGHBORS[i];
      for (k = 0; k < cells.length; k++) {
        v = board[cells[k]];
        if (v === COMPUTER) nearMe = true;
        else if (v === HUMAN) nearOpp = true;
        if (nearMe && nearOpp) break;
      }

      if (!(nearMe && nearOpp)) {
        cells = DISTANCE_TWO[i];
        for (k = 0; k < cells.length; k++) {
          v = board[cells[k]];
          if (v === COMPUTER) nearMe = true;
          else if (v === HUMAN) nearOpp = true;
          if (nearMe && nearOpp) break;
        }
      }

      if (nearMe) myMobility++;
      if (nearOpp) oppMobility++;
    }

    return (myStones - oppStones) * 10 +
      positionScore * 2 +
      (oppFrontier - myFrontier) * 1.5 +
      (myStable - oppStable) * 2 +
      (myMobility - oppMobility) * 1.5;
  }

  function terminalScore(board) {
    var balance = 0;
    for (var i = 0; i < CELL_COUNT; i++) {
      if (board[i] === COMPUTER) balance++;
      else if (board[i] === HUMAN) balance--;
    }
    return balance * TERMINAL_UNIT;
  }

  function minimax(board, depth, turn, alpha, beta, context) {
    if (context.aborted) return 0;

    context.nodes++;
    if ((context.nodes & 127) === 0 && currentTime() >= context.deadline) {
      context.aborted = true;
      return 0;
    }

    if (depth <= 0) return evaluate(board);

    var moves = generateMoves(board, turn);
    if (moves.length === 0) {
      const other = 3 - turn;
      if (!board.includes(turn) || !generateMoves(board, other).length) return terminalScore(board);
      return minimax(board, depth, other, alpha, beta, context);
    }
    if (!board.includes(3 - turn)) return terminalScore(board);

    orderMoves(moves);
    var i, child, score;

    if (turn === COMPUTER) {
      var bestMax = -INF;
      for (i = 0; i < moves.length; i++) {
        child = applyMove(board, moves[i]);
        score = minimax(child, depth - 1, HUMAN, alpha, beta, context);
        if (context.aborted) return 0;
        if (score > bestMax) bestMax = score;
        if (bestMax > alpha) alpha = bestMax;
        if (alpha >= beta) break;
      }
      return bestMax;
    }

    var bestMin = INF;
    for (i = 0; i < moves.length; i++) {
      child = applyMove(board, moves[i]);
      score = minimax(child, depth - 1, COMPUTER, alpha, beta, context);
      if (context.aborted) return 0;
      if (score < bestMin) bestMin = score;
      if (bestMin < beta) beta = bestMin;
      if (alpha >= beta) break;
    }
    return bestMin;
  }

  function chooseHard(board) {
    var rootMoves = generateMoves(board, COMPUTER);
    if (rootMoves.length === 0) return null;

    orderMoves(rootMoves);

    var context = {
      deadline: currentTime() + HARD_TIME_MS,
      nodes: 0,
      aborted: false
    };

    var bestMove = rootMoves[0];
    var bestScore = -INF;

    for (var depth = 1; depth <= 10; depth++) {
      if (currentTime() >= context.deadline) break;

      context.aborted = false;
      var alpha = -INF;
      var iterBest = null;
      var iterScore = -INF;

      for (var i = 0; i < rootMoves.length; i++) {
        if (currentTime() >= context.deadline) {
          context.aborted = true;
          break;
        }

        var move = rootMoves[i];
        var child = applyMove(board, move);
        var score = minimax(child, depth - 1, HUMAN, alpha, INF, context);
        if (context.aborted) break;

        if (score > iterScore) {
          iterScore = score;
          iterBest = move;
        }
        if (score > alpha) alpha = score;
      }

      if (context.aborted || iterBest === null) break;

      bestMove = iterBest;
      bestScore = iterScore;

      // Keep the principal variation move first for the next iteration.
      var bestIndex = rootMoves.indexOf(iterBest);
      if (bestIndex > 0) {
        rootMoves.splice(bestIndex, 1);
        rootMoves.unshift(iterBest);
      }

      // A positive terminal score is a forced win, so deeper search is unnecessary.
      if (bestScore >= TERMINAL_UNIT) break;
    }

    return [bestMove[0], bestMove[1]];
  }

  function chooseHeuristic(board) {
    var moves = generateMoves(board, COMPUTER);
    if (moves.length === 0) return null;

    var bestMove = moves[0];
    var bestScore = -INF;
    for (var i = 0; i < moves.length; i++) {
      var move = moves[i];
      var child = applyMove(board, move);
      var score = evaluate(child) + Math.random() * RANDOM_NOISE;
      if (score > bestScore) {
        bestScore = score;
        bestMove = move;
      }
    }
    return [bestMove[0], bestMove[1]];
  }

  /**
   * Choose a move for the computer (player 2) on a 7x7 Ataxx board.
   *
   * @param {Array<number>|Uint8Array} a Row-major 49-cell board (0 empty, 1 player, 2 computer).
   * @param {boolean} hard Truthy: time-limited iterative-deepening minimax search;
   *                       falsy: heuristic evaluation with random tie-breaking noise.
   * @returns {[number, number]|null} [from, to] indices, or null if no legal move exists.
   */
  function ringAI(a, hard) {
    if (!a || typeof a.length !== "number" || a.length < CELL_COUNT) return null;

    var board = copyBoard(a);
    if (hard) return chooseHard(board);
    return chooseHeuristic(board);
  }

  root.ringAI = ringAI;

  if (typeof module !== "undefined" && module.exports) {
    module.exports = { ringAI: ringAI };
  }
})(typeof globalThis !== "undefined" ? globalThis : (typeof window !== "undefined" ? window : this));
