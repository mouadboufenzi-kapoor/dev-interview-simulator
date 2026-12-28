import { useEffect, useState } from 'react';
import { ArrowRight, ChevronDown } from 'lucide-react';
import { userStatsApi, type LaboboVerdict, type LaboboVerdictStamp } from '../api/userStatsApi';
import { trackEvent } from '../api/events';
import { panelCard } from '../styles/ui';
import {
  LABOBO_START_PLACEMENT_EVENT,
  LABOBO_START_SIMULATION_EVENT,
  toStartSimulationRequest,
  type LaboboStartPlacementDetail,
  type LaboboStartSimulationDetail,
} from '../utils/laboboIntro';
import { LaboboAvatar } from './LaboboAvatar';

const STAMP_TONE: Record<LaboboVerdictStamp, string> = {
  NEW: 'border-border text-ink-secondary',
  REJECTED: 'border-danger text-danger',
  ON_THE_FENCE: 'border-warning text-warning',
  HIRED: 'border-success text-success',
};

const Stamp = ({ verdict, small = false }: { verdict: LaboboVerdict; small?: boolean }) => (
  <span
    className={`inline-flex -rotate-3 items-center rounded-md border-2 font-mono font-black uppercase tracking-[0.12em] ${
      small ? 'px-1.5 py-0.5 text-[10px]' : 'px-2.5 py-1 text-xs'
    } ${STAMP_TONE[verdict.stamp]}`}
  >
    {verdict.stampLabel}
  </span>
);

const startNextStep = (verdict: LaboboVerdict) => {
  const nextStep = verdict.nextStep;
  if (!nextStep) return;
  trackEvent('labobo_next_step_clicked', { metadata: { kind: nextStep.kind, source: 'dashboard_verdict' } });
  if (nextStep.kind === 'PLACEMENT') {
    window.dispatchEvent(
      new CustomEvent<LaboboStartPlacementDetail>(LABOBO_START_PLACEMENT_EVENT, {
        detail: { profileId: nextStep.simulation?.profileId ?? undefined },
      })
    );
    return;
  }
  if (nextStep.simulation) {
    window.dispatchEvent(
      new CustomEvent<LaboboStartSimulationDetail>(LABOBO_START_SIMULATION_EVENT, {
        detail: { simulation: toStartSimulationRequest(nextStep.simulation) },
      })
    );
  }
};

const Points = ({ verdict }: { verdict: LaboboVerdict }) =>
  verdict.strong || verdict.weak ? (
    <div className="flex flex-wrap gap-1.5">
      {verdict.strong && (
        <span className="rounded-full border border-success-border bg-success-soft px-2 py-0.5 text-[11px] font-semibold text-success">
          Point fort · {verdict.strong}
        </span>
      )}
      {verdict.weak && (
        <span className="rounded-full border border-danger-border bg-danger-soft px-2 py-0.5 text-[11px] font-semibold text-danger">
          À travailler · {verdict.weak}
        </span>
      )}
    </div>
  ) : null;

const ActionButton = ({ verdict }: { verdict: LaboboVerdict }) =>
  verdict.nextStep ? (
    <button
      type="button"
      onClick={() => startNextStep(verdict)}
      className="inline-flex items-center gap-1.5 rounded-full bg-accent px-3.5 py-1.5 text-xs font-bold text-white transition hover:opacity-90"
    >
      {verdict.stamp === 'NEW' ? 'Relever le défi' : verdict.nextStep.label}
      <ArrowRight className="h-3.5 w-3.5" />
    </button>
  ) : null;

interface Props {
  compact: boolean;
}

export const UserDashboardVerdict = ({ compact }: Props) => {
  const [verdict, setVerdict] = useState<LaboboVerdict | null>(null);
  const [failed, setFailed] = useState(false);
  const [open, setOpen] = useState(false);

  useEffect(() => {
    let active = true;
    userStatsApi
      .getLaboboVerdict()
      .then((data) => {
        if (active) setVerdict(data);
      })
      .catch(() => {
        if (active) setFailed(true);
      });
    return () => {
      active = false;
    };
  }, []);

  if (failed) return null;

  if (compact) {
    if (!verdict) {
      return <div className={`${panelCard} h-[58px] animate-pulse`} aria-hidden="true" />;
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
            <Stamp verdict={verdict} small />
            <p className={`text-[13px] leading-snug text-ink ${open ? '' : 'truncate'}`}>{verdict.sentence}</p>
          </div>
          <ChevronDown
            className={`h-4 w-4 shrink-0 text-ink-muted transition-transform ${open ? 'rotate-180' : ''}`}
          />
        </button>
        {open && (
          <div className="mt-3 space-y-3 border-t border-border-subtle pt-3">
            <Points verdict={verdict} />
            <ActionButton verdict={verdict} />
          </div>
        )}
      </div>
    );
  }

  return (
    <div className={`${panelCard} flex h-full flex-col gap-4 p-4 sm:p-6`}>
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <LaboboAvatar size={34} />
          <div>
            <h2 className="font-serif text-base font-bold text-ink sm:text-lg">Le verdict de Labobo</h2>
            <p className="text-[11px] text-ink-muted">Ton recruteur IA, sans filtre</p>
          </div>
        </div>
        {verdict && <Stamp verdict={verdict} />}
      </div>

      {!verdict ? (
        <div className="space-y-2" aria-hidden="true">
          <div className="h-3 w-full animate-pulse rounded bg-canvas-subtle" />
          <div className="h-3 w-4/5 animate-pulse rounded bg-canvas-subtle" />
        </div>
      ) : (
        <>
          <p className="relative rounded-2xl rounded-tl-md bg-selected px-3.5 py-3 text-sm leading-relaxed text-ink">
            {verdict.sentence}
          </p>
          <Points verdict={verdict} />
          <div className="mt-auto">
            <ActionButton verdict={verdict} />
          </div>
        </>
      )}
    </div>
  );
};
