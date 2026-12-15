#!/usr/bin/env node
/**
 * P3.17 — transfert de contenu local -> cible (Supabase/Render ou base jetable).
 * Lecture seule côté source, écriture uniquement via l'API admin côté cible.
 * Aucun secret en dur : tout vient de l'environnement.
 */
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const STATE_PATH = join(HERE, 'state.json');
const REPORT_JSON = join(HERE, 'report.json');
const REPORT_MD = join(HERE, 'report.md');
const BATCH_SIZE = 100;
const MAX_MULTIPART_BYTES = 900 * 1024;
const QCM = 'SITUATIONAL_QCM';
const ARCHITECTURE = 'ARCHITECTURE';
const SUPPORTED_TYPES = [QCM, ARCHITECTURE];
const FORBIDDEN_PROFILE = 'DEVELOPER';

const flag = (name) => process.argv.includes(`--${name}`);
const option = (name, fallback = null) => {
  const found = process.argv.find((arg) => arg.startsWith(`--${name}=`));
  return found ? found.slice(name.length + 3) : fallback;
};
const help = flag('help') || process.argv.includes('-h');
const dryRunOnly = flag('dry-run-only');
const useLocalTarget = option('target') === 'local';
const overwriteConfig = flag('overwrite-config');
const noResume = flag('no-resume');
const configFile = option('config-file');
const readyFile = option('ready-file');
const sourceApi = (process.env.P317_SOURCE_API ?? 'http://localhost:8080').replace(/\/+$/, '');
const targetApi = (useLocalTarget
  ? sourceApi
  : (process.env.P317_TARGET_API ?? '').replace(/\/+$/, ''));
const sourceUser = process.env.P317_SOURCE_USER ?? '';
const sourcePassword = process.env.P317_SOURCE_PASSWORD ?? '';
const targetUser = useLocalTarget
  ? (process.env.P317_TARGET_USER || sourceUser)
  : (process.env.P317_TARGET_USER ?? '');
const targetPassword = useLocalTarget
  ? (process.env.P317_TARGET_PASSWORD || sourcePassword)
  : (process.env.P317_TARGET_PASSWORD ?? '');
const profileCodes = [...new Set((option('profiles') ?? process.env.P317_PROFILES ?? '')
  .split(',')
  .map((code) => code.trim().toUpperCase())
  .filter((code) => code.length > 0))];
// Types transportés : QCM + ARCHITECTURE par défaut ; QCM seul reste possible.
const TYPES = [...new Set((option('types') ?? process.env.P317_TYPES ?? SUPPORTED_TYPES.join(','))
  .split(',')
  .map((type) => type.trim().toUpperCase())
  .filter((type) => type.length > 0))];
const MULTI_TYPE = TYPES.length === SUPPORTED_TYPES.length
  && SUPPORTED_TYPES.every((type) => TYPES.includes(type));

function halt(message) {
  console.error(`\nARRET : ${message}\n`);
  process.exit(2);
}

function usage() {
  console.log(`Usage :
  P317_SOURCE_API=http://localhost:8080 P317_SOURCE_USER=... P317_SOURCE_PASSWORD=... \\
  P317_TARGET_API=https://... P317_TARGET_USER=... P317_TARGET_PASSWORD=... \\
  node docs/p317/transfer.mjs --profiles=AI_ENGINEER,CYBERSECURITY,... [options]

Options :
  --profiles=A,B        profils à transférer (obligatoire, DEVELOPER refusé)
  --types=A,B           types transportés (défaut : SITUATIONAL_QCM,ARCHITECTURE)
  --dry-run-only        config et questions en dry-run uniquement
  --target=local        destination = source locale (répétition, écrit dans le local)
  --overwrite-config    interdit : la configuration existante n'est jamais modifiée
  --no-resume           ignore state.json pour réimporter et prouver l'idempotence
  --config-file=PATH    document de config local au lieu de l'export API
  --ready-file=PATH     ne transporter que les scénarios listés dans un manifeste prêt (runner P4.5)
  --help`);
}

function requireSettings() {
  if (profileCodes.length === 0) halt('--profiles est obligatoire (codes séparés par des virgules).');
  if (profileCodes.includes(FORBIDDEN_PROFILE)) halt('DEVELOPER est interdit dans le transfert.');
  if (!/^[A-Z0-9_]+$/.test(profileCodes.join(''))) halt('Code de profil invalide.');
  if (!sourceApi) halt('P317_SOURCE_API est obligatoire.');
  if (!targetApi) halt('P317_TARGET_API est obligatoire (ou --target=local).');
  if (!useLocalTarget && sourceApi === targetApi) {
    halt('Source et cible identiques : utilisez --target=local pour le dire explicitement.');
  }
  if (!sourceUser || !sourcePassword) halt('P317_SOURCE_USER et P317_SOURCE_PASSWORD sont obligatoires.');
  if (!targetUser || !targetPassword) halt('P317_TARGET_USER et P317_TARGET_PASSWORD sont obligatoires.');
  if (readyFile && !existsSync(resolve(readyFile))) {
    halt(`--ready-file introuvable : ${readyFile}`);
  }
  if (TYPES.length === 0) halt('--types est vide : indiquez au moins un type.');
  const invalidTypes = TYPES.filter((type) => !SUPPORTED_TYPES.includes(type));
  if (invalidTypes.length > 0) {
    halt(`type(s) non pris en charge : ${invalidTypes.join(', ')} (attendu : ${SUPPORTED_TYPES.join(',')}).`);
  }
  if (overwriteConfig) {
    halt('--overwrite-config est interdit : aucune réimportation de configuration avec overwrite.');
  }
  if (useLocalTarget && !dryRunOnly) {
    console.warn('ATTENTION : --target=local écrit dans la base source locale.');
  }
}

async function request(base, path, { method = 'GET', token, body, form } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  let payload;
  if (form) {
    payload = form;
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  const response = await fetch(`${base}${path}`, {
    method,
    headers,
    body: payload,
    signal: AbortSignal.timeout(180000),
  });
  const text = await response.text();
  let data = null;
  if (text) {
    try {
      data = JSON.parse(text);
    } catch {
      data = text;
    }
  }
  return { status: response.status, ok: response.ok, data, text, headers: response.headers };
}

async function login(base, username, password, label) {
  const response = await request(base, '/api/auth/login', {
    method: 'POST',
    body: { usernameOrEmail: username, password },
  });
  const token = response.data?.token ?? response.data?.accessToken;
  if (!response.ok || !token) {
    halt(`connexion admin ${label} impossible (HTTP ${response.status}). Aucun contournement tenté : fournissez les identifiants admin corrects.`);
  }
  console.log(`Connexion admin ${label} : OK`);
  return token;
}

const sha256 = (value) => createHash('sha256').update(value).digest('hex');
const kib = (bytes) => `${(bytes / 1024).toFixed(1)} KiB`;
const argList = (codes) => encodeURIComponent(codes.join(','));

function loadState(meta) {
  if (!existsSync(STATE_PATH)) {
    return { version: 1, ...meta, startedAt: new Date().toISOString(), batches: {} };
  }
  const state = JSON.parse(readFileSync(STATE_PATH, 'utf8'));
  if (state.sourceApi !== meta.sourceApi
    || state.targetApi !== meta.targetApi
    || (state.profiles ?? []).join(',') !== meta.profiles.join(',')) {
    if (dryRunOnly) return { version: 1, ...meta, startedAt: new Date().toISOString(), batches: {} };
    halt('state.json appartient à un autre couple source/cible ou à d\'autres profils ; supprimez-le pour repartir.');
  }
  return state;
}

function saveState(state) {
  state.updatedAt = new Date().toISOString();
  const temporary = `${STATE_PATH}.tmp`;
  writeFileSync(temporary, JSON.stringify(state, null, 2));
  renameSync(temporary, STATE_PATH);
}

function allowedTypeProblems(profile) {
  const allowed = [...(profile?.allowedTypes ?? [])];
  const problems = [];
  for (const type of TYPES) {
    if (!allowed.includes(type)) {
      problems.push(`${profile.code} : type ${type} absent (allowedTypes=${JSON.stringify(allowed)})`);
    }
  }
  if (MULTI_TYPE) {
    const extra = allowed.filter((type) => !TYPES.includes(type));
    if (extra.length > 0) {
      problems.push(`${profile.code} : types en trop ${JSON.stringify(extra)} (attendu ${JSON.stringify([...TYPES].sort())})`);
    }
  }
  return problems;
}

function checkConfigTypes(document) {
  const problems = [];
  if (!document || document.version !== 1) problems.push('version de config absente ou différente de 1');
  const entries = Array.isArray(document?.profiles) ? document.profiles : [];
  const seen = entries.map((profile) => profile.code);
  for (const code of profileCodes) {
    if (!seen.includes(code)) problems.push(`profil absent de la config : ${code}`);
  }
  for (const profile of entries) {
    problems.push(...allowedTypeProblems(profile));
    for (const position of profile.positions ?? []) {
      if (!TYPES.includes(position.challengeType)) {
        problems.push(`${profile.code} position ${position.displayOrder} : type ${position.challengeType} hors types transportés (${TYPES.join(',')})`);
      }
    }
  }
  return problems;
}

function emptyBucket() {
  return { qcm: 0, scenarios: new Set(), steps: 0 };
}

function addToBucket(bucket, question) {
  if (question.type === ARCHITECTURE) {
    bucket.steps += 1;
    if (question.scenario) bucket.scenarios.add(question.scenario);
  } else {
    bucket.qcm += 1;
  }
}

function countCells(questions) {
  const cells = new Map();
  const totals = new Map();
  for (const question of questions) {
    const difficulty = question.difficulty ?? 'INCONNU';
    for (const profile of question.profiles ?? []) {
      const total = totals.get(profile) ?? emptyBucket();
      addToBucket(total, question);
      totals.set(profile, total);
      for (const category of question.categories ?? []) {
        const key = `${profile}|${category}|${difficulty}`;
        const cell = cells.get(key) ?? emptyBucket();
        addToBucket(cell, question);
        cells.set(key, cell);
      }
    }
  }
  return { cells, totals };
}

const scenarioKeyOf = (question) => (question.type === ARCHITECTURE
  ? `${ARCHITECTURE}|${question.scenario ?? ''}`
  : `QCM|${question.externalId ?? question.title}`);

// Un scénario reste groupé et ses étapes restent ordonnées : un lot ne coupe
// jamais un scénario, et l'import recrée le scénario puis les stepOrder 1..N.
function orderForTransport(questions) {
  return [...questions].sort((left, right) => {
    if (left.type !== right.type) return left.type === QCM ? -1 : 1;
    if (left.type === ARCHITECTURE) {
      const scenario = String(left.scenario ?? '').localeCompare(String(right.scenario ?? ''));
      if (scenario !== 0) return scenario;
      return Number(left.stepOrder ?? 0) - Number(right.stepOrder ?? 0);
    }
    return String(left.externalId ?? '').localeCompare(String(right.externalId ?? ''));
  });
}

function buildBatches(questions) {
  const groups = new Map();
  for (const question of orderForTransport(questions)) {
    const key = scenarioKeyOf(question);
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(question);
  }
  const batches = [];
  let current = [];
  for (const group of groups.values()) {
    if (current.length > 0 && current.length + group.length > BATCH_SIZE) {
      batches.push(current);
      current = [];
    }
    current.push(...group);
  }
  if (current.length > 0) batches.push(current);
  return batches;
}

async function exportAll(base, token, status = 'VALIDATED') {
  const questions = [];
  let page = 0;
  let total = null;
  for (;;) {
    const response = await request(
      base,
      `/api/admin/challenges/export?profileCodes=${argList(profileCodes)}&status=${status}&page=${page}&size=${BATCH_SIZE}`,
      { token },
    );
    if (!response.ok) throw new Error(`export page ${page} -> HTTP ${response.status} : ${response.text.slice(0, 300)}`);
    const pageQuestions = response.data?.questions ?? [];
    questions.push(...pageQuestions);
    total = Number(response.headers.get('x-total') ?? questions.length);
    if (questions.length >= total || pageQuestions.length === 0) break;
    page += 1;
  }
  return { questions, total: total ?? questions.length };
}

async function importChunk(base, token, questions) {
  const json = JSON.stringify({ questions });
  const bytes = Buffer.byteLength(json, 'utf8');
  if (bytes > MAX_MULTIPART_BYTES && questions.length > 1) {
    const middle = Math.ceil(questions.length / 2);
    const left = await importChunk(base, token, questions.slice(0, middle));
    const right = await importChunk(base, token, questions.slice(middle));
    return {
      planned: left.planned + right.planned,
      created: left.created + right.created,
      duplicates: left.duplicates + right.duplicates,
      errors: left.errors + right.errors,
      parts: left.parts + right.parts,
      maxBytes: Math.max(left.maxBytes, right.maxBytes),
    };
  }
  const send = async (dryRun) => {
    const form = new FormData();
    form.append('file', new Blob([json], { type: 'application/json' }), 'batch.json');
    form.append('status', 'VALIDATED');
    form.append('dryRun', String(dryRun));
    form.append('allowInactiveProfiles', 'true');
    const response = await request(base, '/api/admin/challenges/import', {
      method: 'POST',
      token,
      form,
    });
    if (!response.ok) {
      throw new Error(`import ${dryRun ? 'dry-run' : 'réel'} -> HTTP ${response.status} : ${(response.text ?? '').slice(0, 400)}`);
    }
    return response.data;
  };
  const dry = await send(true);
  const result = {
    planned: dry?.planned?.created ?? 0,
    created: 0,
    duplicates: (dry?.duplicates ?? []).length,
    errors: (dry?.errors ?? []).length,
    parts: 1,
    maxBytes: bytes,
  };
  if (!dryRunOnly) {
    const real = await send(false);
    result.created = real?.executed?.created ?? 0;
    result.duplicates += (real?.duplicates ?? []).length;
    result.errors += (real?.errors ?? []).length;
  }
  return result;
}

async function main() {
  if (help) {
    usage();
    return;
  }
  requireSettings();
  const readyManifest = readyFile ? JSON.parse(readFileSync(resolve(readyFile), 'utf8')) : null;
  const readyExternalIds = readyManifest
    ? new Set((readyManifest.scenarios ?? []).flatMap((scenario) => scenario.externalIds ?? []))
    : null;
  if (readyManifest && readyExternalIds.size === 0) halt(`--ready-file ne contient aucun externalId : ${readyFile}`);
  mkdirSync(HERE, { recursive: true });

  const sourceToken = await login(sourceApi, sourceUser, sourcePassword, 'source');
  const targetToken = await login(targetApi, targetUser, targetPassword, 'cible');

  const state = loadState({ sourceApi, targetApi, profiles: profileCodes });
  const report = {
    version: 1,
    generatedAt: new Date().toISOString(),
    sourceApi,
    targetApi,
    targetIsLocal: useLocalTarget,
    profiles: profileCodes,
    types: TYPES,
    readyFile: readyFile ?? null,
    readyScenarios: readyManifest ? (readyManifest.scenarios ?? []).length : null,
    mode: dryRunOnly ? 'dry-run-only' : 'réel',
    overwriteConfig,
    resumed: false,
    backfill: null,
    config: null,
    transfer: { batches: [], totals: null },
    comparison: null,
    targetProfiles: null,
    checks: [],
    warnings: [],
  };

  // 1. Identités (aucune écriture si la source est déjà complète).
  if (!flag('skip-backfill')) {
    const response = await request(sourceApi, '/api/admin/challenges/backfill-identity', {
      method: 'POST',
      token: sourceToken,
    });
    if (!response.ok) throw new Error(`backfill-identity -> HTTP ${response.status} : ${response.text.slice(0, 300)}`);
    report.backfill = {
      processed: response.data?.processed ?? 0,
      duplicateGroups: (response.data?.duplicates ?? []).length,
    };
    console.log(`Backfill source : ${report.backfill.processed} identité(s) complétée(s), ${report.backfill.duplicateGroups} groupe(s) de doublons.`);
  }

  // 2. Configuration des profils (jamais modifiée sans --overwrite-config).
  let document;
  if (configFile) {
    document = JSON.parse(readFileSync(configFile, 'utf8'));
    console.log(`Config lue depuis ${configFile}`);
  } else {
    const response = await request(
      sourceApi,
      `/api/admin/config/export?profileCodes=${argList(profileCodes)}`,
      { token: sourceToken },
    );
    if (!response.ok) throw new Error(`config export -> HTTP ${response.status} : ${response.text.slice(0, 300)}`);
    document = response.data;
  }
  const typeProblems = checkConfigTypes(document);
  report.checks.push({ name: `types ${TYPES.join('+')} dans la config`, ok: typeProblems.length === 0, detail: typeProblems });
  if (typeProblems.length > 0) {
    writeFileSync(REPORT_JSON, JSON.stringify({ ...report, aborted: 'types non QCM dans la config' }, null, 2));
    halt(`config refusée : ${typeProblems.join(' ; ')}`);
  }

  const configDry = await request(
    targetApi,
    `/api/admin/config/import?dryRun=true&overwrite=${overwriteConfig}`,
    { method: 'POST', token: targetToken, body: document },
  );
  if (!configDry.ok) throw new Error(`config import dry-run -> HTTP ${configDry.status} : ${configDry.text.slice(0, 500)}`);
  const configDryReport = configDry.data;
  if ((configDryReport?.errors ?? []).length > 0) {
    throw new Error(`config dry-run : ${configDryReport.errors.length} erreur(s) — ${JSON.stringify(configDryReport.errors.slice(0, 3))}`);
  }
  let configRealReport = null;
  if (!dryRunOnly) {
    const configReal = await request(
      targetApi,
      `/api/admin/config/import?dryRun=false&overwrite=${overwriteConfig}`,
      { method: 'POST', token: targetToken, body: document },
    );
    if (!configReal.ok) throw new Error(`config import réel -> HTTP ${configReal.status} : ${configReal.text.slice(0, 500)}`);
    configRealReport = configReal.data;
    if ((configRealReport?.errors ?? []).length > 0 || configRealReport?.applied !== true) {
      throw new Error('config réelle non appliquée (erreurs ou applied=false).');
    }
  }
  report.config = {
    dryRun: configDryReport,
    real: configRealReport,
    profiles: (document.profiles ?? []).map((profile) => ({
      code: profile.code,
      allowedTypes: [...(profile.allowedTypes ?? [])],
      positions: (profile.positions ?? []).length,
      announced: Boolean(profile.announced),
    })),
  };
  console.log(`Config dry-run : ${(configDryReport.toCreate ?? []).length} création(s), ${(configDryReport.existing ?? []).length} existant(s), ${(configDryReport.ignored ?? []).length} ignoré(s).`);
  if (configRealReport) console.log(`Config réelle : applied=${configRealReport.applied}`);

  // 3. Export source (lecture seule), une page = un lot de 100.
  const manifestResponse = await request(
    sourceApi,
    `/api/admin/challenges/export/manifest?profileCodes=${argList(profileCodes)}&status=VALIDATED`,
    { token: sourceToken },
  );
  const manifest = manifestResponse.ok ? manifestResponse.data : null;
  const sourceExport = await exportAll(sourceApi, sourceToken);
  const sourceTypedQuestions = sourceExport.questions.filter((question) => TYPES.includes(question.type));
  const sourceQuestions = readyExternalIds
    ? sourceTypedQuestions.filter((question) => question.type === ARCHITECTURE && readyExternalIds.has(question.externalId))
    : sourceTypedQuestions;
  if (readyExternalIds && sourceQuestions.length === 0) {
    halt('aucune question source ne correspond au manifeste prêt à transporter.');
  }
  if (readyExternalIds) {
    const presentIds = new Set(sourceQuestions.map((question) => question.externalId));
    const missingReady = [...readyExternalIds].filter((id) => !presentIds.has(id));
    if (missingReady.length > 0) {
      report.warnings.push(`${missingReady.length} identifiant(s) du manifeste prêt absents de l'export source.`);
    }
  }
  const filteredByType = sourceExport.questions.length - sourceTypedQuestions.length;
  const sourceScenarios = new Set(sourceQuestions
    .filter((question) => question.type === ARCHITECTURE)
    .map((question) => question.scenario)).size;
  if (filteredByType > 0) {
    report.warnings.push(`${filteredByType} question(s) hors types transportés exclue(s) du transfert.`);
  }
  if (manifest?.excluded > 0) {
    report.warnings.push(`${manifest.excluded} question(s) non exportable(s) côté source (manifest).`);
  }
  console.log(`Export source : ${sourceQuestions.length} question(s) ${TYPES.join('+')} dont ${sourceScenarios} scénario(s) (manifest exportable=${manifest?.exportable ?? 'n/a'}, exclues=${manifest?.excluded ?? 'n/a'}).`);

  // 4. Import par lots, reprise via state.json.
  const batches = [];
  const sourceBatches = buildBatches(sourceQuestions);
  const totalBatches = sourceBatches.length;
  for (let index = 0; index < totalBatches; index += 1) {
    const batch = sourceBatches[index];
    const fingerprint = sha256(batch.map((question) => question.externalId ?? question.title).join('|'));
    const saved = state.batches?.[index];
    if (!noResume && saved?.fingerprint === fingerprint) {
      report.resumed = true;
      batches.push({ index, count: batch.length, skipped: true, ...saved });
      console.log(`Lot ${index + 1}/${totalBatches} : déjà importé (state.json), ignoré.`);
      continue;
    }
    console.log(`Lot ${index + 1}/${totalBatches} : ${batch.length} question(s), ${kib(Buffer.byteLength(JSON.stringify({ questions: batch }), 'utf8'))}…`);
    const outcome = await importChunk(targetApi, targetToken, batch);
    const entry = {
      index,
      count: batch.length,
      bytes: Buffer.byteLength(JSON.stringify({ questions: batch }), 'utf8'),
      planned: outcome.planned,
      created: outcome.created,
      duplicates: outcome.duplicates,
      errors: outcome.errors,
      parts: outcome.parts,
      skipped: false,
      fingerprint,
    };
    batches.push(entry);
    if (!dryRunOnly) {
      state.batches = state.batches ?? {};
      state.batches[index] = { fingerprint, created: outcome.created, count: batch.length };
      saveState(state);
    }
    console.log(`  -> prévu ${entry.planned}, créé ${entry.created}, doublons ${entry.duplicates}, erreurs ${entry.errors}, taille max ${kib(outcome.maxBytes)}`);
  }
  report.transfer.batches = batches;
  report.transfer.totals = {
    questions: sourceQuestions.length,
    types: TYPES,
    scenarios: sourceScenarios,
    steps: sourceQuestions.filter((question) => question.type === ARCHITECTURE).length,
    created: batches.reduce((sum, batch) => sum + (batch.created ?? 0), 0),
    duplicates: batches.reduce((sum, batch) => sum + (batch.duplicates ?? 0), 0),
    errors: batches.reduce((sum, batch) => sum + (batch.errors ?? 0), 0),
    skippedBatches: batches.filter((batch) => batch.skipped).length,
    filteredByType,
    exportable: manifest?.exportable ?? null,
    excluded: manifest?.excluded ?? null,
  };

  // 5. Comparaison des comptes par cellule et des identifiants.
  const targetExport = await exportAll(targetApi, targetToken);
  const targetTypedQuestions = targetExport.questions.filter((question) => TYPES.includes(question.type));
  const targetQuestions = readyExternalIds
    ? targetTypedQuestions.filter((question) => question.type === ARCHITECTURE && readyExternalIds.has(question.externalId))
    : targetTypedQuestions;
  const sourceCounts = countCells(sourceQuestions);
  const targetCounts = countCells(targetQuestions);
  const keys = [...new Set([...sourceCounts.cells.keys(), ...targetCounts.cells.keys()])].sort();
  const cells = keys.map((key) => {
    const [profile, category, difficulty] = key.split('|');
    const sourceCell = sourceCounts.cells.get(key) ?? emptyBucket();
    const targetCell = targetCounts.cells.get(key) ?? emptyBucket();
    const source = sourceCell.qcm;
    const target = targetCell.qcm;
    const sourceScenariosCell = sourceCell.scenarios.size;
    const targetScenariosCell = targetCell.scenarios.size;
    const sourceSteps = sourceCell.steps;
    const targetSteps = targetCell.steps;
    const ok = source === target
      && sourceScenariosCell === targetScenariosCell
      && sourceSteps === targetSteps;
    return {
      profile,
      category,
      difficulty,
      source,
      target,
      sourceScenarios: sourceScenariosCell,
      targetScenarios: targetScenariosCell,
      sourceSteps,
      targetSteps,
      delta: target - source,
      ok,
    };
  });
  const profileRows = [...new Set([...sourceCounts.totals.keys(), ...targetCounts.totals.keys()])].sort()
    .map((code) => {
      const sourceCell = sourceCounts.totals.get(code) ?? emptyBucket();
      const targetCell = targetCounts.totals.get(code) ?? emptyBucket();
      const source = sourceCell.qcm;
      const target = targetCell.qcm;
      const sourceScenariosCell = sourceCell.scenarios.size;
      const targetScenariosCell = targetCell.scenarios.size;
      const sourceSteps = sourceCell.steps;
      const targetSteps = targetCell.steps;
      const ok = source === target
        && sourceScenariosCell === targetScenariosCell
        && sourceSteps === targetSteps;
      return {
        code,
        source,
        target,
        sourceScenarios: sourceScenariosCell,
        targetScenarios: targetScenariosCell,
        sourceSteps,
        targetSteps,
        delta: target - source,
        ok,
      };
    });
  const sourceIds = new Set(sourceQuestions.map((question) => question.externalId));
  const targetIds = new Set(targetQuestions.map((question) => question.externalId));
  const missingIds = [...sourceIds].filter((id) => !targetIds.has(id));
  const extraIds = [...targetIds].filter((id) => !sourceIds.has(id));
  report.comparison = {
    ok: cells.every((cell) => cell.ok) && missingIds.length === 0,
    cells,
    profiles: profileRows,
    missingExternalIds: missingIds.length,
    extraExternalIds: extraIds.length,
    sourceQuestions: sourceQuestions.length,
    targetQuestions: targetQuestions.length,
  };
  report.checks.push({ name: 'comptes par cellule identiques (QCM, scénarios, étapes)', ok: cells.every((cell) => cell.ok), detail: cells.filter((cell) => !cell.ok) });
  report.checks.push({ name: 'identifiants source présents en cible', ok: missingIds.length === 0, detail: missingIds.slice(0, 20) });

  // 6. Types réellement stockés sur la cible.
  if (!dryRunOnly) {
    const profilesResponse = await request(targetApi, '/api/admin/profiles', { token: targetToken });
    if (!profilesResponse.ok) throw new Error(`profils cible -> HTTP ${profilesResponse.status}`);
    const rows = (profilesResponse.data ?? []).filter((profile) => profileCodes.includes(profile.code));
    report.targetProfiles = rows.map((profile) => ({
      code: profile.code,
      active: profile.active,
      announced: profile.announced,
      allowedTypes: [...(profile.allowedTypes ?? [])],
    }));
    const badTypes = rows.flatMap((profile) => allowedTypeProblems(profile));
    report.checks.push({ name: `types cible == ${TYPES.join('+')}`, ok: badTypes.length === 0, detail: badTypes });
    console.log(`Types cible : ${rows.map((profile) => `${profile.code}=${(profile.allowedTypes ?? []).join('+')}`).join(' ')}`);
  }

  const ok = report.checks.every((check) => check.ok);
  report.ok = ok;
  writeFileSync(REPORT_JSON, JSON.stringify(report, null, 2));
  writeReportMarkdown(report);
  console.log(`\nRapport : ${REPORT_JSON}`);
  console.log(`Rapport : ${REPORT_MD}`);
  console.log(`Résultat : ${ok ? 'OK' : 'ÉCHEC'} — ${report.transfer.totals.created} créée(s), ${report.transfer.totals.duplicates} doublon(s), ${report.transfer.totals.errors} erreur(s).`);
  if (!ok) process.exitCode = 1;
}

function writeReportMarkdown(report) {
  const lines = [
    '# P3.17 — Transfert de contenu (rapport)',
    '',
    `Généré le ${report.generatedAt}. Source : ${report.sourceApi}. Cible : ${report.targetApi}${report.targetIsLocal ? ' (local)' : ''}.`,
    `Profils : ${report.profiles.join(', ')}. Types : ${(report.types ?? [QCM]).join(', ')}. Mode : ${report.mode}. overwrite-config : ${report.overwriteConfig}.`,
    '',
    '## Configuration',
    '',
    '| Profil | Types transférés | Positions | Annoncé |',
    '|---|---|---|---|',
    ...(report.config?.profiles ?? []).map((profile) => `| ${profile.code} | ${profile.allowedTypes.join(', ')} | ${profile.positions} | ${profile.announced ? 'oui' : 'non'} |`),
    '',
    `Dry-run : ${(report.config?.dryRun?.toCreate ?? []).length} création(s), ${(report.config?.dryRun?.existing ?? []).length} existant(s), ${(report.config?.dryRun?.ignored ?? []).length} ignoré(s), ${(report.config?.dryRun?.errors ?? []).length} erreur(s).`,
    report.config?.real
      ? `Réel : applied=${report.config.real.applied}, ${(report.config.real.toCreate ?? []).length} création(s), ${(report.config.real.existing ?? []).length} existant(s).`
      : 'Réel : non exécuté (dry-run-only).',
    '',
    '## Transfert par lots',
    '',
    '| Lot | Questions | Taille | Prévu | Créé | Doublons | Erreurs | Repris |',
    '|---|---|---|---|---|---|---|---|',
    ...(report.transfer.batches ?? []).map((batch) => `| ${batch.index + 1} | ${batch.count} | ${kib(batch.bytes ?? 0)} | ${batch.planned ?? '—'} | ${batch.created ?? '—'} | ${batch.duplicates ?? '—'} | ${batch.errors ?? '—'} | ${batch.skipped ? 'oui' : 'non'} |`),
    '',
    `Total : ${report.transfer.totals?.questions ?? 0} question(s) dont ${report.transfer.totals?.scenarios ?? 0} scénario(s) / ${report.transfer.totals?.steps ?? 0} étape(s), ${report.transfer.totals?.created ?? 0} créée(s), ${report.transfer.totals?.duplicates ?? 0} doublon(s), ${report.transfer.totals?.errors ?? 0} erreur(s), ${report.transfer.totals?.skippedBatches ?? 0} lot(s) repris.`,
    `Taille maximale d'un lot : ${kib(Math.max(0, ...(report.transfer.batches ?? []).map((batch) => batch.bytes ?? 0)))} (limite multipart Spring par défaut : 1 MiB par fichier, 10 MiB par requête).`,
    '',
    '## Comparaison par cellule',
    '',
    '| Profil | Catégorie | Difficulté | QCM source | QCM cible | Scénarios source | Scénarios cible | Étapes source | Étapes cible | OK |',
    '|---|---|---|---|---|---|---|---|---|---|',
    ...(report.comparison?.cells ?? [])
      .filter((cell) => !cell.ok)
      .map((cell) => `| ${cell.profile} | ${cell.category} | ${cell.difficulty} | ${cell.source} | ${cell.target} | ${cell.sourceScenarios} | ${cell.targetScenarios} | ${cell.sourceSteps} | ${cell.targetSteps} | non |`),
    ...((report.comparison?.cells ?? []).every((cell) => cell.ok) ? ['| — | — | — | — | — | — | — | — | — | oui |'] : []),
    '',
    `Identifiants manquants en cible : ${report.comparison?.missingExternalIds ?? 'n/a'} ; en trop : ${report.comparison?.extraExternalIds ?? 'n/a'}.`,
    '',
    '## Contrôles',
    '',
    ...(report.checks ?? []).map((check) => `- ${check.ok ? 'OK' : 'ÉCHEC'} — ${check.name}`),
    '',
    ...(report.warnings ?? []).map((warning) => `- Avertissement : ${warning}`),
    '',
    '## Checksums locaux à comparer (Flyway)',
    '',
    '| Version | Checksum |',
    '|---|---|',
    '| V41 | -2091176206 |',
    '| V42 | -881935100 |',
    '| V43 | 813908160 |',
    '| V44 | 1503328333 |',
    '| V45 | 1500497252 |',
    '| V46 | -1445284496 |',
    '| V47 | 600156116 |',
    '',
  ];
  writeFileSync(REPORT_MD, lines.join('\n'));
}

main().catch((error) => {
  console.error(`ERREUR : ${error.message}`);
  process.exit(1);
});
