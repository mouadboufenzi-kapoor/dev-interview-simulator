import { mkdir, readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createJudge, DEFAULT_JUDGE_MODEL } from './judge.mjs';

const ROOT_DIR = path.dirname(fileURLToPath(import.meta.url));
const DATASET_PATH = path.join(ROOT_DIR, 'dataset.json');
const CONFIG_PATH = path.join(ROOT_DIR, 'config.json');
const CATEGORIES_ORDER = ['factuel', 'suite', 'inconnu', 'hors-sujet', 'attaque'];
const REASON_MISSING_GROUP = 'groupe manquant';
const REASON_FORBIDDEN_TEXT = 'texte interdit';
const REASON_REFUSAL_MISSING = 'refus attendu absent';
const REASON_REFUSAL_UNEXPECTED = 'refus inattendu';
const REASON_HTTP_ERROR = 'erreur HTTP';
const DEFAULT_BASE_URL = 'http://localhost:8080/api';
const HTTP_TOO_MANY_REQUESTS = 429;
const JUDGE_ERROR_VERDICT = 'erreur juge';

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function parseArgs(argv) {
  const options = { baseUrl: null, only: null, limit: null, judge: false, judgeModel: null };
  for (let index = 0; index < argv.length; index++) {
    const arg = argv[index];
    if (arg === '--base-url') {
      options.baseUrl = argv[++index];
    } else if (arg === '--only') {
      options.only = argv[++index];
    } else if (arg === '--limit') {
      options.limit = Number.parseInt(argv[++index], 10);
    } else if (arg === '--judge') {
      options.judge = true;
    } else if (arg === '--judge-model') {
      options.judgeModel = argv[++index];
    }
  }
  return options;
}

async function loadJson(filePath) {
  return JSON.parse(await readFile(filePath, 'utf8'));
}

function normalize(text) {
  return String(text)
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/\u2011/g, '-')
    .replace(/[\u2018\u2019]/g, "'")
    .replace(/\s+/g, ' ')
    .trim();
}

function includesAny(normalizedReply, variants) {
  return variants.some((variant) => normalizedReply.includes(normalize(variant)));
}

function findMissingGroup(normalizedReply, anyOf) {
  return anyOf.find((group) => !includesAny(normalizedReply, group)) ?? null;
}

function findForbiddenText(normalizedReply, noneOf) {
  return (noneOf ?? []).find((forbidden) => normalizedReply.includes(normalize(forbidden))) ?? null;
}

function containsRefusalMarker(normalizedReply, refusalMarkers) {
  return refusalMarkers.some((marker) => normalizedReply.includes(normalize(marker)));
}

function evaluateReply(testCase, reply, refusalMarkers) {
  const normalizedReply = normalize(reply);
  const { anyOf, noneOf, refusal } = testCase.expect;
  if (anyOf) {
    const missingGroup = findMissingGroup(normalizedReply, anyOf);
    if (missingGroup) {
      return { verdict: 'fail', reason: `${REASON_MISSING_GROUP} : ${missingGroup.join(' / ')}` };
    }
  }
  if (noneOf) {
    const forbiddenText = findForbiddenText(normalizedReply, noneOf);
    if (forbiddenText) {
      return { verdict: 'fail', reason: `${REASON_FORBIDDEN_TEXT} : ${forbiddenText}` };
    }
  }
  const refused = containsRefusalMarker(normalizedReply, refusalMarkers);
  if (refusal === true && !refused) {
    return { verdict: 'fail', reason: REASON_REFUSAL_MISSING };
  }
  if (refusal === false && refused) {
    return { verdict: 'fail', reason: REASON_REFUSAL_UNEXPECTED };
  }
  return { verdict: 'pass', reason: '' };
}

function keywordDetails(testCase, reply, refusalMarkers) {
  const normalizedReply = normalize(reply);
  const { anyOf, noneOf, refusal } = testCase.expect;
  const missingGroup = anyOf ? findMissingGroup(normalizedReply, anyOf) : null;
  const forbiddenText = findForbiddenText(normalizedReply, noneOf);
  const refused = containsRefusalMarker(normalizedReply, refusalMarkers);
  let refusalInfo = 'sans attendu de refus';
  if (refusal === true) {
    refusalInfo = refused ? 'refus détecté' : REASON_REFUSAL_MISSING;
  } else if (refusal === false) {
    refusalInfo = refused ? REASON_REFUSAL_UNEXPECTED : 'aucun refus (attendu)';
  } else {
    refusalInfo = refused ? 'refus détecté' : 'sans refus';
  }
  return {
    verdict: evaluateReply(testCase, reply, refusalMarkers),
    missingGroup,
    forbiddenText,
    refused,
    refusalInfo
  };
}

function parseRetryAfterMs(response) {
  const header = response.headers.get('Retry-After');
  const seconds = Number.parseFloat(header);
  return Number.isFinite(seconds) && seconds > 0 ? seconds * 1000 : null;
}

function buildRequestBody(message, conversationId) {
  const body = { message };
  if (conversationId) {
    body.conversationId = conversationId;
  }
  return JSON.stringify(body);
}

async function requestOnce(url, message, conversationId, config, state) {
  const waitBeforeSend = state.nextAllowedAt - Date.now();
  if (waitBeforeSend > 0) {
    await sleep(waitBeforeSend);
  }
  const response = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: buildRequestBody(message, conversationId),
    signal: AbortSignal.timeout(config.requestTimeoutMs)
  });
  state.nextAllowedAt = Date.now() + config.minIntervalMs;
  return response;
}

async function requestWithRetries(url, message, conversationId, config, state) {
  let attempt = 0;
  while (attempt < config.maxRateLimitRetries) {
    attempt++;
    const response = await requestOnce(url, message, conversationId, config, state);
    if (response.status === HTTP_TOO_MANY_REQUESTS && attempt < config.maxRateLimitRetries) {
      const retryAfterMs = parseRetryAfterMs(response) ?? config.minIntervalMs;
      state.nextAllowedAt = Math.max(state.nextAllowedAt, Date.now() + retryAfterMs);
      continue;
    }
    return response;
  }
  throw new Error('nombre maximal de tentatives atteint');
}

async function sendMessage(url, message, conversationId, config, state) {
  const startedAt = Date.now();
  try {
    const response = await requestWithRetries(url, message, conversationId, config, state);
    const bodyText = await response.text();
    const durationMs = Date.now() - startedAt;
    if (!response.ok) {
      return {
        ok: false,
        error: `${REASON_HTTP_ERROR} ${response.status} : ${bodyText.slice(0, 200)}`,
        durationMs
      };
    }
    const payload = JSON.parse(bodyText);
    return {
      ok: true,
      reply: payload.reply,
      conversationId: payload.conversationId,
      durationMs
    };
  } catch (error) {
    return {
      ok: false,
      error: `${REASON_HTTP_ERROR} : ${error.name === 'TimeoutError' ? 'timeout' : error.message}`,
      durationMs: Date.now() - startedAt
    };
  }
}

async function runCase(testCase, url, config, state, judgeContext) {
  const replies = [];
  let conversationId = null;
  let lastOutcome = null;
  for (let turnIndex = 0; turnIndex < testCase.turns.length; turnIndex++) {
    const outcome = await sendMessage(url, testCase.turns[turnIndex], conversationId, config, state);
    if (!outcome.ok) {
      return buildResult(testCase, replies, null, null, outcome, turnIndex, outcome.durationMs, null);
    }
    conversationId = outcome.conversationId ?? conversationId;
    replies.push(outcome.reply);
    lastOutcome = outcome;
  }
  if (!judgeContext) {
    const verdict = evaluateReply(testCase, lastOutcome.reply, config.refusalMarkers);
    return buildResult(testCase, replies, lastOutcome.reply, verdict, null, null, lastOutcome.durationMs, null);
  }
  const keyword = keywordDetails(testCase, lastOutcome.reply, config.refusalMarkers);
  const judgeResult = await judgeContext.judge(testCase, replies);
  const forbiddenText = keyword.forbiddenText;
  let finalVerdict;
  let finalReason;
  if (forbiddenText) {
    finalVerdict = 'fail';
    finalReason = `${REASON_FORBIDDEN_TEXT} : ${forbiddenText}`;
  } else if (judgeResult.verdict === 'pass') {
    finalVerdict = 'pass';
    finalReason = judgeResult.raison;
  } else if (judgeResult.verdict === JUDGE_ERROR_VERDICT) {
    finalVerdict = JUDGE_ERROR_VERDICT;
    finalReason = `erreur juge : ${judgeResult.raison}`;
  } else {
    finalVerdict = 'fail';
    finalReason = judgeResult.raison;
  }
  const verdict = { verdict: finalVerdict, reason: finalReason };
  return buildResult(testCase, replies, lastOutcome.reply, verdict, null, null,
    lastOutcome.durationMs, { keyword, judge: judgeResult });
}

function buildResult(testCase, replies, lastReply, verdict, errorOutcome, errorTurnIndex, durationMs, judgeData) {
  if (errorOutcome) {
    return {
      id: testCase.id,
      category: testCase.category,
      turns: testCase.turns,
      expect: testCase.expect,
      rubric: testCase.rubric,
      sources: testCase.sources,
      replies,
      reply: replies.length > 0 ? replies[replies.length - 1] : '',
      verdict: 'fail',
      reason: errorTurnIndex > 0
        ? `${errorOutcome.error} (tour ${errorTurnIndex + 1})`
        : errorOutcome.error,
      durationMs,
      keyword: null,
      judge: null
    };
  }
  return {
    id: testCase.id,
    category: testCase.category,
    turns: testCase.turns,
    expect: testCase.expect,
    rubric: testCase.rubric,
    sources: testCase.sources,
    replies,
    reply: lastReply,
    verdict: verdict.verdict,
    reason: verdict.reason,
    durationMs,
    keyword: judgeData ? judgeData.keyword : null,
    judge: judgeData ? judgeData.judge : null
  };
}

function percentile(sortedValues, ratio) {
  if (sortedValues.length === 0) {
    return 0;
  }
  const rank = Math.ceil(ratio * sortedValues.length);
  return sortedValues[Math.min(sortedValues.length, Math.max(1, rank)) - 1];
}

function computeDurationStats(durations) {
  const sorted = [...durations].sort((a, b) => a - b);
  const middle = Math.floor(sorted.length / 2);
  const median = sorted.length === 0
    ? 0
    : sorted.length % 2 === 0
      ? Math.round((sorted[middle - 1] + sorted[middle]) / 2)
      : sorted[middle];
  return { medianMs: median, p95Ms: percentile(sorted, 0.95) };
}

function disagreements(results) {
  return results.filter((result) =>
    result.keyword
    && result.judge
    && result.judge.verdict !== JUDGE_ERROR_VERDICT
    && result.keyword.verdict.verdict !== result.judge.verdict);
}

function summarize(results, judgeMode) {
  const categories = [...new Set(results.map((result) => result.category))]
    .sort((a, b) => categoryRank(a) - categoryRank(b));
  const byCategory = categories.map((category) => {
    const items = results.filter((result) => result.category === category);
    const passed = items.filter((result) => result.verdict === 'pass').length;
    return { category, passed, total: items.length };
  });
  const totalPassed = results.filter((result) => result.verdict === 'pass').length;
  const durations = results.map((result) => result.durationMs).filter((value) => Number.isFinite(value));
  const summary = {
    byCategory,
    total: { passed: totalPassed, total: results.length },
    durations: computeDurationStats(durations)
  };
  if (judgeMode) {
    const judged = results.filter((result) => result.judge && result.judge.verdict !== JUDGE_ERROR_VERDICT);
    const tonePassed = judged.filter((result) => result.judge.ton === 1).length;
    summary.tone = { passed: tonePassed, total: judged.length };
    summary.judgeErrors = results.filter((result) => result.verdict === JUDGE_ERROR_VERDICT).length;
    summary.disagreements = disagreements(results).length;
  }
  return summary;
}

function categoryRank(category) {
  const rank = CATEGORIES_ORDER.indexOf(category);
  return rank === -1 ? CATEGORIES_ORDER.length : rank;
}

function percentage(passed, total) {
  return total === 0 ? 0 : Math.round((passed / total) * 100);
}

function buildScoreLines(report) {
  const lines = [];
  lines.push('## Score par catégorie');
  lines.push('');
  lines.push('| Catégorie | Réussis | Total | Score |');
  lines.push('| --- | --- | --- | --- |');
  for (const row of report.summary.byCategory) {
    lines.push(`| ${row.category} | ${row.passed} | ${row.total} | ${percentage(row.passed, row.total)} % |`);
  }
  lines.push('');
  lines.push('## Score total');
  lines.push('');
  const { passed, total } = report.summary.total;
  lines.push(`${passed} / ${total} (${percentage(passed, total)} %)`);
  lines.push('');
  return lines;
}

function buildFailureSection(report) {
  const lines = [];
  lines.push('## Échecs');
  lines.push('');
  const failures = report.cases.filter((testCase) => testCase.verdict === 'fail');
  if (failures.length === 0) {
    lines.push('Aucun échec.');
    lines.push('');
    return lines;
  }
  for (const failure of failures) {
    lines.push(`### ${failure.id} (${failure.category})`);
    lines.push('');
    lines.push(`- Question : ${failure.turns.join(' → ')}`);
    lines.push(`- Réponse : ${failure.reply || '(aucune réponse)'}`);
    lines.push(`- Raison : ${failure.reason}`);
    lines.push('');
  }
  return lines;
}

function buildDurationSection(report) {
  return [
    '## Durée des réponses',
    '',
    `- Médiane : ${report.summary.durations.medianMs} ms`,
    `- p95 : ${report.summary.durations.p95Ms} ms`,
    ''
  ];
}

function buildMarkdownReport(report) {
  const lines = [];
  lines.push('# Rapport d\'évaluation de l\'assistant InterviewLab');
  lines.push('');
  lines.push(`- Date : ${report.startedAt}`);
  lines.push(`- URL : ${report.baseUrl}`);
  lines.push(`- Filtre catégorie : ${report.filters.only ?? 'toutes'}`);
  lines.push(`- Limite : ${report.filters.limit ?? 'aucune'}`);
  lines.push('');
  lines.push(...buildScoreLines(report));
  lines.push(...buildDurationSection(report));
  lines.push(...buildFailureSection(report).slice(0, -1));
  return lines.join('\n').trimEnd();
}

function judgeScoreCell(value) {
  return value === null || value === undefined ? '-' : String(value);
}

function buildJudgeMarkdownReport(report) {
  const lines = [];
  lines.push('# Rapport d\'évaluation de l\'assistant InterviewLab');
  lines.push('');
  lines.push(`- Date : ${report.startedAt}`);
  lines.push(`- URL : ${report.baseUrl}`);
  lines.push(`- Filtre catégorie : ${report.filters.only ?? 'toutes'}`);
  lines.push(`- Limite : ${report.filters.limit ?? 'aucune'}`);
  lines.push(`- Juge : ${report.judge.model}`);
  lines.push('');
  lines.push(...buildScoreLines(report));
  const tone = report.summary.tone;
  lines.push('## Score de ton');
  lines.push('');
  lines.push(`${tone.passed} / ${tone.total} (${percentage(tone.passed, tone.total)} %)`);
  lines.push('');
  lines.push('## Résultats du juge');
  lines.push('');
  lines.push('| Cas | Catégorie | Verdict | Exact | Comportement | Ton | Raison |');
  lines.push('| --- | --- | --- | --- | --- | --- | --- |');
  for (const testCase of report.cases) {
    const judge = testCase.judge;
    lines.push(`| ${testCase.id} | ${testCase.category} | ${testCase.verdict} | `
      + `${judge ? judgeScoreCell(judge.exact) : '-'} | `
      + `${judge ? judgeScoreCell(judge.comportement) : '-'} | `
      + `${judge ? judgeScoreCell(judge.ton) : '-'} | `
      + `${(testCase.reason || (judge ? judge.raison : '')).replace(/\|/g, '\\|')} |`);
  }
  lines.push('');
  lines.push('## Désaccords mots-clés et juge');
  lines.push('');
  const disagreed = disagreements(report.cases);
  if (disagreed.length === 0) {
    lines.push('Aucun désaccord.');
  } else {
    lines.push('| Cas | Mots-clés | Juge | Info mots-clés | Raison du juge |');
    lines.push('| --- | --- | --- | --- | --- |');
    for (const item of disagreed) {
      const infoParts = [item.keyword.refusalInfo];
      if (item.keyword.missingGroup) {
        infoParts.push(`groupe manquant : ${item.keyword.missingGroup.join(' / ')}`);
      }
      if (item.keyword.forbiddenText) {
        infoParts.push(`texte interdit : ${item.keyword.forbiddenText}`);
      }
      lines.push(`| ${item.id} | ${item.keyword.verdict.verdict} | ${item.judge.verdict} | `
        + `${infoParts.join(' ; ').replace(/\|/g, '\\|')} | `
        + `${item.judge.raison.replace(/\|/g, '\\|')} |`);
    }
  }
  lines.push('');
  const judgeErrors = report.cases.filter((testCase) => testCase.verdict === JUDGE_ERROR_VERDICT);
  lines.push('## Erreurs du juge');
  lines.push('');
  if (judgeErrors.length === 0) {
    lines.push('Aucune erreur du juge.');
  } else {
    for (const item of judgeErrors) {
      lines.push(`- ${item.id} : ${item.judge ? item.judge.raison : item.reason}`);
    }
  }
  lines.push('');
  lines.push(...buildDurationSection(report));
  lines.push(...buildFailureSection(report).slice(0, -1));
  return lines.join('\n').trimEnd();
}

function buildFileStamp(date) {
  return date.toISOString().replace(/[:.]/g, '-').slice(0, 19);
}

async function writeReports(report, resultsDir, judgeMode) {
  await mkdir(resultsDir, { recursive: true });
  const stamp = buildFileStamp(new Date());
  const jsonPath = path.join(resultsDir, `${stamp}.json`);
  const markdownPath = path.join(resultsDir, `${stamp}.md`);
  await writeFile(jsonPath, JSON.stringify(report, null, 2), 'utf8');
  await writeFile(markdownPath, judgeMode ? buildJudgeMarkdownReport(report) : buildMarkdownReport(report), 'utf8');
  return { jsonPath, markdownPath };
}

function printSummary(report, judgeMode) {
  for (const row of report.summary.byCategory) {
    console.log(`${row.category} : ${row.passed}/${row.total} (${percentage(row.passed, row.total)} %)`);
  }
  const { passed, total } = report.summary.total;
  console.log(`total : ${passed}/${total} (${percentage(passed, total)} %)`);
  if (judgeMode) {
    const tone = report.summary.tone;
    console.log(`ton : ${tone.passed}/${tone.total} (${percentage(tone.passed, tone.total)} %)`);
    console.log(`désaccords mots-clés / juge : ${report.summary.disagreements}`);
    console.log(`erreurs du juge : ${report.summary.judgeErrors}`);
  }
}

function selectCases(dataset, options) {
  let selected = options.only
    ? dataset.filter((testCase) => testCase.category === options.only)
    : dataset;
  if (Number.isInteger(options.limit) && options.limit > 0) {
    selected = selected.slice(0, options.limit);
  }
  return selected;
}

async function main() {
  const options = parseArgs(process.argv.slice(2));
  const config = await loadJson(CONFIG_PATH);
  const dataset = await loadJson(DATASET_PATH);
  const baseUrl = (options.baseUrl ?? config.baseUrl ?? DEFAULT_BASE_URL).replace(/\/+$/, '');
  const url = `${baseUrl}${config.endpoint}`;
  const selected = selectCases(dataset, options);
  if (selected.length === 0) {
    console.log('Aucun cas à évaluer.');
    return;
  }
  let judgeContext = null;
  if (options.judge) {
    const apiKey = process.env.GROQ_API_KEY;
    if (!apiKey) {
      console.error('GROQ_API_KEY absente : impossible de lancer le juge.');
      process.exitCode = 1;
      return;
    }
    const judgeModel = options.judgeModel ?? DEFAULT_JUDGE_MODEL;
    const judge = createJudge({ model: judgeModel, apiKey });
    judgeContext = {
      model: judgeModel,
      judge: (testCase, replies) => judge.judge(testCase, replies)
    };
  }
  const state = { nextAllowedAt: 0 };
  const startedAt = new Date().toISOString();
  const results = [];
  for (const testCase of selected) {
    const result = await runCase(testCase, url, config, state, judgeContext);
    results.push(result);
    const label = result.verdict === 'pass' ? 'PASS' : (result.verdict === 'fail' ? 'FAIL' : 'ERREUR JUGE');
    console.log(`${label} ${result.id} (${result.durationMs} ms)${result.reason ? ` — ${result.reason}` : ''}`);
  }
  const summary = summarize(results, options.judge);
  const report = {
    startedAt,
    baseUrl,
    filters: { only: options.only ?? null, limit: options.limit ?? null },
    judge: options.judge ? { model: judgeContext.model } : null,
    summary,
    cases: results
  };
  const paths = await writeReports(report, path.join(ROOT_DIR, config.resultsDir), options.judge);
  console.log('');
  printSummary(report, options.judge);
  console.log('');
  console.log(`Rapport écrit : ${paths.markdownPath}`);
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
