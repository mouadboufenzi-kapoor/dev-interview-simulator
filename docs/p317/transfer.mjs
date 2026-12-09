#!/usr/bin/env node
/**
 * P3.17 — transfert de contenu local -> cible (Supabase/Render ou base jetable).
 * Lecture seule côté source, écriture uniquement via l'API admin côté cible.
 * Aucun secret en dur : tout vient de l'environnement.
 */
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const STATE_PATH = join(HERE, 'state.json');
const REPORT_JSON = join(HERE, 'report.json');
const REPORT_MD = join(HERE, 'report.md');
const BATCH_SIZE = 100;
const MAX_MULTIPART_BYTES = 900 * 1024;
const QCM = 'SITUATIONAL_QCM';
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
  --dry-run-only        config et questions en dry-run uniquement
  --target=local        destination = source locale (répétition, écrit dans le local)
  --overwrite-config    autorise la modification des profils existants
  --no-resume           ignore state.json pour réimporter et prouver l'idempotence
  --config-file=PATH    document de config local au lieu de l'export API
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

function checkConfigTypes(document) {
  const problems = [];
  if (!document || document.version !== 1) problems.push('version de config absente ou différente de 1');
  const entries = Array.isArray(document?.profiles) ? document.profiles : [];
  const seen = entries.map((profile) => profile.code);
  for (const code of profileCodes) {
    if (!seen.includes(code)) problems.push(`profil absent de la config : ${code}`);
  }
  for (const profile of entries) {
    const allowed = [...(profile.allowedTypes ?? [])];
    if (allowed.length !== 1 || allowed[0] !== QCM) {
      problems.push(`${profile.code} : allowedTypes=${JSON.stringify(allowed)} (attendu ${QCM} seul)`);
    }
    for (const position of profile.positions ?? []) {
      if (position.challengeType !== QCM) {
        problems.push(`${profile.code} position ${position.displayOrder} : type ${position.challengeType} interdit`);
      }
    }
  }
  return problems;
}

function countCells(questions) {
  const cells = new Map();
  const totals = new Map();
  for (const question of questions) {
    const difficulty = question.difficulty ?? 'INCONNU';
    for (const profile of question.profiles ?? []) {
      totals.set(profile, (totals.get(profile) ?? 0) + 1);
      for (const category of question.categories ?? []) {
        const key = `${profile}|${category}|${difficulty}`;
        cells.set(key, (cells.get(key) ?? 0) + 1);
      }
    }
  }
  return { cells, totals };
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
  report.checks.push({ name: 'types QCM uniquement dans la config', ok: typeProblems.length === 0, detail: typeProblems });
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
  const sourceQuestions = sourceExport.questions.filter((question) => question.type === QCM);
  const filteredByType = sourceExport.questions.length - sourceQuestions.length;
  if (filteredByType > 0) {
    report.warnings.push(`${filteredByType} question(s) non QCM exclue(s) du transfert.`);
  }
  if (manifest?.excluded > 0) {
    report.warnings.push(`${manifest.excluded} question(s) non exportable(s) côté source (manifest).`);
  }
  console.log(`Export source : ${sourceQuestions.length} question(s) QCM (manifest exportable=${manifest?.exportable ?? 'n/a'}, exclues=${manifest?.excluded ?? 'n/a'}).`);

  // 4. Import par lots, reprise via state.json.
  const batches = [];
  const totalBatches = Math.ceil(sourceQuestions.length / BATCH_SIZE);
  for (let index = 0; index < totalBatches; index += 1) {
    const batch = sourceQuestions.slice(index * BATCH_SIZE, (index + 1) * BATCH_SIZE);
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
  const targetQuestions = targetExport.questions.filter((question) => question.type === QCM);
  const sourceCounts = countCells(sourceQuestions);
  const targetCounts = countCells(targetQuestions);
  const keys = [...new Set([...sourceCounts.cells.keys(), ...targetCounts.cells.keys()])].sort();
  const cells = keys.map((key) => {
    const [profile, category, difficulty] = key.split('|');
    const source = sourceCounts.cells.get(key) ?? 0;
    const target = targetCounts.cells.get(key) ?? 0;
    return { profile, category, difficulty, source, target, delta: target - source, ok: target === source };
  });
  const profileRows = [...new Set([...sourceCounts.totals.keys(), ...targetCounts.totals.keys()])].sort()
    .map((code) => {
      const source = sourceCounts.totals.get(code) ?? 0;
      const target = targetCounts.totals.get(code) ?? 0;
      return { code, source, target, delta: target - source, ok: target === source };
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
  report.checks.push({ name: 'comptes par cellule identiques', ok: cells.every((cell) => cell.ok), detail: cells.filter((cell) => !cell.ok) });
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
    const badTypes = rows.filter((profile) => (profile.allowedTypes ?? []).length !== 1
      || profile.allowedTypes[0] !== QCM);
    report.checks.push({ name: 'types cible QCM uniquement', ok: badTypes.length === 0, detail: badTypes.map((profile) => profile.code) });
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
    `Profils : ${report.profiles.join(', ')}. Mode : ${report.mode}. overwrite-config : ${report.overwriteConfig}.`,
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
    `Total : ${report.transfer.totals?.questions ?? 0} question(s), ${report.transfer.totals?.created ?? 0} créée(s), ${report.transfer.totals?.duplicates ?? 0} doublon(s), ${report.transfer.totals?.errors ?? 0} erreur(s), ${report.transfer.totals?.skippedBatches ?? 0} lot(s) repris.`,
    `Taille maximale d'un lot : ${kib(Math.max(0, ...(report.transfer.batches ?? []).map((batch) => batch.bytes ?? 0)))} (limite multipart Spring par défaut : 1 MiB par fichier, 10 MiB par requête).`,
    '',
    '## Comparaison par cellule',
    '',
    '| Profil | Catégorie | Difficulté | Source | Cible | Écart | OK |',
    '|---|---|---|---|---|---|---|',
    ...(report.comparison?.cells ?? [])
      .filter((cell) => !cell.ok)
      .map((cell) => `| ${cell.profile} | ${cell.category} | ${cell.difficulty} | ${cell.source} | ${cell.target} | ${cell.delta} | non |`),
    ...((report.comparison?.cells ?? []).every((cell) => cell.ok) ? ['| — | — | — | — | — | 0 | oui |'] : []),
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
