import { memo, useEffect, useState } from 'react';

type Mark = 'X' | 'O';
type Cell = Mark | null;
type Outcome = { winner: Mark | null; line: number[] } | null;

const LINES = [
  [0, 1, 2], [3, 4, 5], [6, 7, 8],
  [0, 3, 6], [1, 4, 7], [2, 5, 8],
  [0, 4, 8], [2, 4, 6],
];

const MISTAKE_RATE = 0.25;
const LABOBO_DELAY_MS = 450;

const LINES_BY_EVENT = {
  playerStarts: ['À toi, tu as les X.', 'Vas-y, je te regarde jouer 👀', 'Premier coup pour toi.'],
  laboboStarts: ['Je commence. Prépare-toi 😏', 'Mon tour d\'abord.', 'Je prends le centre ? On verra.'],
  playerWins: ['Bien joué… je te laisse celle-là.', 'OK, t\'as gagné. Revanche ?', 'Pas mal du tout 👀'],
  laboboWins: ['Je t\'ai eu 😏', 'Trop facile. Encore une ?', 'À retravailler, comme on dit.'],
  draw: ['Égalité. Même niveau, toi et moi ?', 'Match nul, personne ne lâche.', 'Nul. Je m\'attendais à mieux 🧐'],
};

const pickLine = (lines: string[]) => lines[Math.floor(Math.random() * lines.length)];

const outcomeOf = (board: Cell[]): Outcome => {
  for (const line of LINES) {
    const [a, b, c] = line;
    if (board[a] && board[a] === board[b] && board[a] === board[c]) {
      return { winner: board[a], line };
    }
  }
  return board.every(Boolean) ? { winner: null, line: [] } : null;
};

const emptyCells = (board: Cell[]) => board.flatMap((cell, index) => (cell ? [] : [index]));

const minimax = (board: Cell[], turn: Mark, depth: number): number => {
  const outcome = outcomeOf(board);
  if (outcome) {
    if (outcome.winner === 'O') return 10 - depth;
    if (outcome.winner === 'X') return depth - 10;
    return 0;
  }
  const scores = emptyCells(board).map((index) => {
    const next = [...board];
    next[index] = turn;
    return minimax(next, turn === 'O' ? 'X' : 'O', depth + 1);
  });
  return turn === 'O' ? Math.max(...scores) : Math.min(...scores);
};

const laboboMove = (board: Cell[]): number => {
  const free = emptyCells(board);
  if (Math.random() < MISTAKE_RATE) return free[Math.floor(Math.random() * free.length)];
  let best = free[0];
  let bestScore = -Infinity;
  for (const index of free) {
    const next = [...board];
    next[index] = 'O';
    const score = minimax(next, 'X', 1) + Math.random() * 0.5;
    if (score > bestScore) {
      bestScore = score;
      best = index;
    }
  }
  return best;
};

const EMPTY_BOARD: Cell[] = Array(9).fill(null);

interface Props {
  onFirstMove: () => void;
}

export const WakeupGame = memo(({ onFirstMove }: Props) => {
  const [board, setBoard] = useState<Cell[]>(EMPTY_BOARD);
  const [laboboFirst, setLaboboFirst] = useState(false);
  const [line, setLine] = useState(() => pickLine(LINES_BY_EVENT.playerStarts));
  const [score, setScore] = useState({ player: 0, labobo: 0, draw: 0 });
  const outcome = outcomeOf(board);
  const filled = board.filter(Boolean).length;
  const laboboTurn = !outcome && (laboboFirst ? filled % 2 === 0 : filled % 2 === 1);

  useEffect(() => {
    if (!laboboTurn) return;
    const timer = window.setTimeout(() => {
      const next = [...board];
      next[laboboMove(board)] = 'O';
      const result = outcomeOf(next);
      if (result) {
        setLine(pickLine(result.winner === 'O' ? LINES_BY_EVENT.laboboWins : LINES_BY_EVENT.draw));
        setScore((s) => (result.winner === 'O' ? { ...s, labobo: s.labobo + 1 } : { ...s, draw: s.draw + 1 }));
      }
      setBoard(next);
    }, LABOBO_DELAY_MS);
    return () => window.clearTimeout(timer);
  }, [laboboTurn, board]);

  const play = (index: number) => {
    if (outcome || laboboTurn || board[index]) return;
    onFirstMove();
    const next = [...board];
    next[index] = 'X';
    const result = outcomeOf(next);
    if (result) {
      setLine(pickLine(result.winner === 'X' ? LINES_BY_EVENT.playerWins : LINES_BY_EVENT.draw));
      setScore((s) => (result.winner === 'X' ? { ...s, player: s.player + 1 } : { ...s, draw: s.draw + 1 }));
    }
    setBoard(next);
  };

  const replay = () => {
    const nextLaboboFirst = !laboboFirst;
    onFirstMove();
    setLaboboFirst(nextLaboboFirst);
    setBoard(EMPTY_BOARD);
    setLine(pickLine(nextLaboboFirst ? LINES_BY_EVENT.laboboStarts : LINES_BY_EVENT.playerStarts));
  };

  const winningCells = new Set(outcome?.line ?? []);

  return (
    <div className="flex w-full max-w-[340px] flex-col items-center">
      <div className="relative w-full border-2 border-border bg-card px-3 py-2 text-center shadow-[4px_4px_0_var(--color-shadow)]">
        <p aria-live="polite" className="min-h-5 text-[14px] font-semibold text-text">
          {laboboTurn ? 'Labobo réfléchit…' : line}
        </p>
        <span aria-hidden="true" className="absolute -bottom-[9px] left-1/2 h-4 w-4 -translate-x-1/2 rotate-45 border-b-2 border-r-2 border-border bg-card" />
      </div>

      <div
        role="grid"
        aria-label="Morpion contre Labobo"
        className="mt-5 grid w-full grid-cols-3 gap-2"
      >
        {board.map((cell, index) => {
          const winning = winningCells.has(index);
          return (
            <button
              key={index}
              type="button"
              role="gridcell"
              aria-label={cell ? `Case ${index + 1} : ${cell === 'X' ? 'toi' : 'Labobo'}` : `Case ${index + 1}, libre`}
              disabled={Boolean(cell) || Boolean(outcome) || laboboTurn}
              onClick={() => play(index)}
              className={`flex aspect-square cursor-pointer items-center justify-center border-2 border-border font-mono text-[40px] font-bold leading-none shadow-[3px_3px_0_var(--color-shadow)] transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent disabled:cursor-default md:text-[46px] ${winning ? 'bg-selected' : 'bg-card hover:bg-selected/60'} ${cell === 'X' ? 'text-brand' : 'text-accent'}`}
            >
              {cell === 'X' ? '✕' : cell === 'O' ? '◯' : ''}
            </button>
          );
        })}
      </div>

      <div className="mt-4 flex w-full items-center justify-between gap-3">
        <p className="font-mono text-[11.5px] font-bold uppercase tracking-[0.06em] text-muted">
          <span className="text-brand">Toi {score.player}</span>
          {' · '}
          <span className="text-accent-text">Labobo {score.labobo}</span>
          {' · '}
          Nul {score.draw}
        </p>
        <button
          type="button"
          onClick={replay}
          className={`shrink-0 cursor-pointer border-2 border-border px-3 py-1.5 text-[13px] font-bold transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent ${outcome ? 'bg-accent text-text' : 'bg-card text-text hover:bg-selected'}`}
        >
          {outcome ? 'Revanche' : 'Recommencer'}
        </button>
      </div>
    </div>
  );
});

WakeupGame.displayName = 'WakeupGame';
