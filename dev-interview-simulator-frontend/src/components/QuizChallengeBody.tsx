import type { SimulationChallengeResponse } from '../types';
import { Badge } from './common/Badge';
import { CodeBlock } from './common/CodeBlock';
import { Code2 } from 'lucide-react';

interface Props {
  challenge: SimulationChallengeResponse;
  profileName?: string | null;
  showMultiChoiceHint: boolean;
  section?: 'all' | 'material' | 'question';
}

const PROFILE_SEPARATOR = ' — ';

const splitScenarioTitle = (title: string, profileName?: string | null) => {
  const profilePrefix = profileName ? `${profileName}${PROFILE_SEPARATOR}` : null;
  if (profilePrefix && title.startsWith(profilePrefix)) {
    return {
      title: title.slice(profilePrefix.length),
      profile: profileName,
    };
  }
  const separatorIndex = title.indexOf(PROFILE_SEPARATOR);
  if (separatorIndex > 0) {
    return {
      title: title.slice(separatorIndex + PROFILE_SEPARATOR.length),
      profile: profileName ?? title.slice(0, separatorIndex),
    };
  }
  return { title, profile: profileName ?? null };
};

export const QuizChallengeBody = ({
  challenge,
  profileName,
  showMultiChoiceHint,
  section = 'all',
}: Props) => {
  const showMaterial = section !== 'question';
  const showQuestion = section !== 'material';
  const scenario = challenge.scenarioTitle
    ? splitScenarioTitle(challenge.scenarioTitle, profileName)
    : null;

  return (
    <>
      {/* Architecture Scenario Context (if Architecture) */}
      {showMaterial && challenge.type === 'ARCHITECTURE' && scenario && (
        <header className="space-y-1.5 border-b border-border-subtle pb-4">
          <div className="flex items-center justify-between gap-2">
            <p className="font-mono text-[11px] font-semibold uppercase tracking-wider text-ink-muted">
              Scénario
            </p>
            {scenario.profile && (
              <span className="inline-flex shrink-0 items-center rounded border border-border bg-bg px-1.5 py-0.5 font-mono text-[9px] font-medium uppercase leading-none tracking-[0.06em] text-muted select-none">
                {scenario.profile}
              </span>
            )}
          </div>
          <p className="font-serif text-xl font-bold text-ink tracking-tight leading-snug break-words sm:text-2xl">
            {scenario.title}
          </p>
        </header>
      )}

      {/* Context box if available (le titre du challenge n'est plus affiché) */}
      {showMaterial && challenge.context && (
        <div className="rounded-none border-l-4 border-y-0 border-r-0 border-brand bg-canvas-subtle pl-4 py-3 text-sm text-ink-secondary leading-relaxed break-words">
          <div className="text-xs font-mono text-ink-muted uppercase tracking-wider mb-1 font-semibold">
            Mise en situation
          </div>
          <p className="not-italic text-ink font-sans text-base leading-[1.6] sm:text-lg sm:leading-relaxed lg:text-[17px]">
            {challenge.context}
          </p>
        </div>
      )}

      {/* Code Snippet for Code Review */}
      {showMaterial && challenge.codeSnippet && (
        <div className="space-y-2">
          <div className="flex items-center justify-between text-xs text-ink-secondary">
            <span className="font-sans font-medium flex items-center gap-1.5 text-navy-900">
              <Code2 className="w-4 h-4 text-crimson-700" />
              Extrait de code source à inspecter
            </span>
            {challenge.codeLanguage && (
              <Badge variant="mono" size="sm">
                {challenge.codeLanguage}
              </Badge>
            )}
          </div>

          <CodeBlock
            code={challenge.codeSnippet}
            language={challenge.codeLanguage}
            filename="SourceSnippet"
          />
        </div>
      )}

      {/* Question Prompt */}
      {showQuestion && (
      <div className={`space-y-2 pt-2 border-t border-border ${section === 'question' ? 'lg:pt-0 lg:border-t-0' : ''}`}>
        <div className="flex items-center gap-2">
          <span className="text-[11px] font-mono text-accent-text font-semibold tracking-wider uppercase">
            Question
          </span>
          {showMultiChoiceHint && (
            <Badge variant="crimson" size="sm">
              Sélectionnez toutes les options valides
            </Badge>
          )}
        </div>

        <p className="text-base sm:text-lg font-serif text-ink font-semibold leading-relaxed break-words">
          {challenge.question}
        </p>
      </div>
      )}
    </>
  );
};
