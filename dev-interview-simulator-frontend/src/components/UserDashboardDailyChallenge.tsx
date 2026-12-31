import { useCallback, useEffect, useState } from 'react';
import { ArrowRight, ChevronDown, RotateCcw } from 'lucide-react';
import { dailyChallengeApi, type DailyChallenge, type DailyChallengeReason } from '../api/dailyChallengeApi';
import { trackEvent } from '../api/events';
import { panelCard } from '../styles/ui';
import { DIFFICULTY_LABELS } from '../utils/resultAnalysis';
import { LABOBO_START_SIMULATION_EVENT, type LaboboStartSimulationDetail } from '../utils/laboboIntro';
import { Button } from './common/Button';
import { CodeBlock } from './common/CodeBlock';
import { LaboboAvatar } from './LaboboAvatar';

const LETTERS = ['A', 'B', 'C', 'D', 'E', 'F'];
const WEEK_DAYS = ['L', 'M', 'M', 'J', 'V', 'S', 'D'];

const REASON_PREFIX: Record<DailyChallengeReason, string> = {
  WEAK_POINT: 'Ton point faible',
  DISCOVERY: 'Pour faire connaissance',
  MASTERED: 'Tout est au vert ? Vérifions',
  RANDOM: 'Question surprise',
};

const subtitle = (challenge: DailyChallenge) => {
  const prefix = challenge.reason ? REASON_PREFIX[challenge.reason] : 'Une question piège';
  const parts = [challenge.categoryName, challenge.difficulty ? DIFFICULTY_LABELS[challenge.difficulty] : null]
    .filter(Boolean)
    .join(' · ');
  return parts ? `${prefix} : ${parts}` : prefix;
};

const hoursUntilTomorrow = () => {
  const now = new Date();
  const midnight = new Date(now);
  midnight.setHours(24, 0, 0, 0);
  return Math.ceil((midnight.getTime() - now.getTime()) / 3_600_000);
};

const nextChallengeLabel = () => {
  const hours = hoursUntilTomorrow();
  return hours <= 1 ? 'Prochain défi dans moins d’une heure' : `Prochain défi dans ${hours} h`;
};

const startRevision = (challenge: DailyChallenge) => {
  if (challenge.categoryId == null) return;
  trackEvent('daily_challenge_revise_clicked', { metadata: { reason: challenge.reason ?? 'NONE' } });
  window.dispatchEvent(
    new CustomEvent<LaboboStartSimulationDetail>(LABOBO_START_SIMULATION_EVENT, {
      detail: {
        simulation: {
          mode: 'SITUATIONAL_QCM',
          difficulty: challenge.difficulty ?? undefined,
          profileId: challenge.profileId ?? undefined,
          categoryIds: [challenge.categoryId],
        },
      },
    })
  );
};

const Streak = ({ streak }: { streak: number }) =>
  streak > 0 ? (
    <span className="ml-auto shrink-0 whitespace-nowrap rounded border-2 border-border bg-selected px-2 py-0.5 font-mono text-[11px] font-bold text-ink">
      🔥 {streak} {streak > 1 ? 'jours' : 'jour'}
    </span>
  ) : null;

const Week = ({ challenge }: { challenge: DailyChallenge }) => (
  <div>
    <p className="mb-1 font-mono text-[10px] font-bold uppercase tracking-[0.08em] text-ink-muted">
      Ta série cette semaine
    </p>
    <div className="flex gap-1.5">
      {WEEK_DAYS.map((day, index) => (
        <div key={`${day}-${index}`} className="flex-1 text-center font-mono text-[10px] font-bold text-ink-muted">
          {day}
          <span
            className={`mt-1 block h-5 rounded-sm border-2 border-border ${
              challenge.week[index] ? 'bg-accent' : 'bg-card'
            } ${index === challenge.todayIndex ? 'ring-2 ring-selected' : ''}`}
          />
        </div>
      ))}
    </div>
  </div>
);

const optionTone = (challenge: DailyChallenge, optionId: number, selected: number | null) => {
  const result = challenge.result;
  if (!result) {
    return optionId === selected
      ? 'border-2 border-border bg-canvas-subtle'
      : 'border border-border-subtle bg-card hover:border-border';
  }
  if (optionId === result.correctOptionId) return 'border-2 border-success bg-success-soft';
  if (optionId === result.selectedOptionId) return 'border-2 border-danger bg-danger-soft';
  return 'border border-border-subtle bg-card opacity-50';
};

const letterTone = (challenge: DailyChallenge, optionId: number, selected: number | null) => {
  const result = challenge.result;
  if (!result) return optionId === selected ? 'border-border bg-ink text-card' : 'border-border text-ink';
  if (optionId === result.correctOptionId) return 'border-success bg-success text-white';
  if (optionId === result.selectedOptionId) return 'border-danger bg-danger text-white';
  return 'border-border-subtle text-ink-muted';
};

interface BodyProps {
  challenge: DailyChallenge;
  onAnswered: (challenge: DailyChallenge) => void;
}

const ChallengeBody = ({ challenge, onAnswered }: BodyProps) => {
  const [selected, setSelected] = useState<number | null>(null);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const question = challenge.question;
  const result = challenge.result;

  if (challenge.state === 'EMPTY' || !question) {
    return (
      <div className="flex flex-1 flex-col gap-3">
        <p className="rounded bg-canvas-subtle px-3 py-2.5 text-sm leading-relaxed text-ink">
          Pas de défi aujourd’hui : tu as déjà vu toutes les questions disponibles sur ce profil. Change de profil ou
          reviens demain. 😏
        </p>
        {challenge.streak > 0 && <Week challenge={challenge} />}
      </div>
    );
  }

  const submit = async () => {
    if (selected == null || challenge.dailyChallengeId == null || sending) return;
    setSending(true);
    setError(null);
    try {
      const answered = await dailyChallengeApi.answer(challenge.dailyChallengeId, selected);
      trackEvent('daily_challenge_answered', {
        metadata: { correct: Boolean(answered.result?.correct), reason: answered.reason ?? 'NONE' },
      });
      onAnswered(answered);
    } catch {
      setError('Ta réponse n’est pas partie. Réessaie dans un instant.');
    } finally {
      setSending(false);
    }
  };

  return (
    <div className="flex flex-1 flex-col gap-3">
      {result && (
        <span
          className={`self-start rounded border-2 px-2 py-0.5 font-mono text-[11px] font-bold tracking-[0.1em] ${
            result.correct ? 'border-success bg-success-soft text-success' : 'border-danger bg-danger-soft text-danger'
          }`}
        >
          {result.correct ? 'RÉUSSI' : 'RATÉ'}
        </span>
      )}

      {!result && question.context && (
        <p className="border-l-[3px] border-accent bg-canvas-subtle px-2.5 py-2 text-[13px] leading-relaxed text-ink">
          {question.context}
        </p>
      )}
      {!result && question.codeSnippet && (
        <CodeBlock code={question.codeSnippet} language={question.codeLanguage} className="text-xs" />
      )}
      <p className={`font-bold leading-snug text-ink ${result ? 'text-[13px]' : 'text-sm'}`}>{question.question}</p>

      <div className="flex flex-col gap-1.5" role={result ? undefined : 'radiogroup'} aria-label="Réponses">
        {question.options.map((option, index) => (
          <button
            key={option.id}
            type="button"
            role={result ? undefined : 'radio'}
            aria-checked={result ? undefined : option.id === selected}
            disabled={Boolean(result) || sending}
            onClick={() => setSelected(option.id)}
            className={`flex items-center gap-2.5 rounded px-2.5 py-2 text-left text-[13px] leading-snug text-ink transition ${optionTone(
              challenge,
              option.id,
              selected
            )}`}
          >
            <span
              className={`flex h-5 w-5 shrink-0 items-center justify-center rounded-sm border-[1.5px] font-mono text-[11px] font-bold ${letterTone(
                challenge,
                option.id,
                selected
              )}`}
            >
              {LETTERS[index] ?? index + 1}
            </span>
            <span>{option.content}</span>
          </button>
        ))}
      </div>

      {result && (
        <div className="flex items-start gap-2">
          <LaboboAvatar size={28} className="shrink-0" />
          <p className="rounded bg-ink px-3 py-2 text-[13px] leading-relaxed text-card">{result.laboboLine}</p>
        </div>
      )}
      {result?.correct && <Week challenge={challenge} />}
      {error && <p className="text-xs font-semibold text-danger">{error}</p>}

      <div className="mt-auto flex flex-wrap items-center justify-between gap-2 pt-1">
        <span className="font-mono text-[11px] text-ink-muted">
          {result ? nextChallengeLabel() : '1 question · zéro pression'}
        </span>
        {!result && (
          <Button
            type="button"
            size="sm"
            onClick={submit}
            disabled={selected == null || sending}
            rightIcon={<ArrowRight className="h-4 w-4" />}
          >
            {sending ? 'Envoi…' : 'Valider'}
          </Button>
        )}
        {result && challenge.categoryId != null && (
          <Button
            type="button"
            size="sm"
            variant={result.correct ? 'outline' : 'primary'}
            onClick={() => startRevision(challenge)}
            rightIcon={<ArrowRight className="h-4 w-4" />}
          >
            {result.correct ? 'Une simulation' : 'Réviser'} {challenge.categoryName}
          </Button>
        )}
      </div>
    </div>
  );
};

const closedLine = (challenge: DailyChallenge) => {
  if (challenge.state === 'EMPTY') return 'Pas de défi aujourd’hui';
  if (challenge.result?.correct) return 'Réussi ✓ Reviens demain pour le suivant';
  if (challenge.result) return 'Raté, la bonne réponse t’attend';
  return challenge.categoryName ? `Question piège sur ${challenge.categoryName}` : 'Une question piège t’attend';
};

interface Props {
  compact: boolean;
}

export const UserDashboardDailyChallenge = ({ compact }: Props) => {
  const [challenge, setChallenge] = useState<DailyChallenge | null>(null);
  const [failed, setFailed] = useState(false);
  const [open, setOpen] = useState(false);

  const load = useCallback(() => {
    let active = true;
    dailyChallengeApi
      .today()
      .then((data) => {
        if (active) setChallenge(data);
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => load(), [load]);

  const retry = (
    <button
      type="button"
      onClick={() => {
        setFailed(false);
        setChallenge(null);
        load();
      }}
      className="inline-flex items-center gap-1.5 text-xs font-bold text-ink underline-offset-2 hover:underline"
    >
      <RotateCcw className="h-3.5 w-3.5" />
      Réessayer
    </button>
  );

  if (compact) {
    if (failed) {
      return (
        <div className={`${panelCard} flex items-center justify-between gap-2 p-3 text-[13px] text-ink-muted`}>
          Le défi du jour n’a pas pu se charger.
          {retry}
        </div>
      );
    }
    if (!challenge) {
      return <div className={`${panelCard} h-[62px] animate-pulse`} aria-hidden="true" />;
    }
    return (
      <div className={`${panelCard} p-3`}>
        <button
          type="button"
          onClick={() => setOpen((current) => !current)}
          className="flex w-full items-center gap-2.5 text-left"
          aria-expanded={open}
        >
          <LaboboAvatar size={30} className="shrink-0" />
          <div className="min-w-0 flex-1 space-y-1">
            <div className="flex items-center gap-1.5">
              <span className="rounded border-2 border-border bg-selected px-1.5 py-px font-mono text-[10px] font-bold uppercase tracking-[0.08em] text-ink">
                Défi du jour
              </span>
              {challenge.streak > 0 && (
                <span className="font-mono text-[11px] font-bold text-ink">🔥 {challenge.streak}</span>
              )}
            </div>
            <p className="truncate text-[13px] leading-snug text-ink">{closedLine(challenge)}</p>
          </div>
          <ChevronDown
            className={`h-4 w-4 shrink-0 text-ink-muted transition-transform ${open ? 'rotate-180' : ''}`}
          />
        </button>
        {open && (
          <div className="mt-3 flex flex-col gap-3 border-t border-border-subtle pt-3">
            <p className="text-[11px] text-ink-muted">{subtitle(challenge)}</p>
            <ChallengeBody challenge={challenge} onAnswered={setChallenge} />
          </div>
        )}
      </div>
    );
  }

  return (
    <div className={`${panelCard} flex h-full flex-col gap-4 p-4 sm:p-5`}>
      <div className="flex items-center gap-2.5">
        <LaboboAvatar size={34} className="shrink-0" />
        <div className="min-w-0">
          <h2 className="font-serif text-base font-bold text-ink sm:text-lg">Le défi du jour</h2>
          <p className="text-[11px] leading-snug text-ink-muted">{challenge ? subtitle(challenge) : 'Labobo prépare ta question…'}</p>
        </div>
        {challenge && <Streak streak={challenge.streak} />}
      </div>

      {failed ? (
        <div className="flex flex-1 flex-col items-start gap-2 text-sm text-ink-muted">
          Le défi du jour n’a pas pu se charger.
          {retry}
        </div>
      ) : !challenge ? (
        <div className="space-y-2" aria-hidden="true">
          <div className="h-10 w-full animate-pulse rounded bg-canvas-subtle" />
          <div className="h-8 w-full animate-pulse rounded bg-canvas-subtle" />
          <div className="h-8 w-full animate-pulse rounded bg-canvas-subtle" />
          <div className="h-8 w-4/5 animate-pulse rounded bg-canvas-subtle" />
        </div>
      ) : (
        <ChallengeBody key={challenge.dailyChallengeId ?? 'empty'} challenge={challenge} onAnswered={setChallenge} />
      )}
    </div>
  );
};
