#!/usr/bin/env node
import { readFileSync, writeFileSync, existsSync, mkdirSync, renameSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const TMP_DIR = join(HERE, 'tmp');

const argOf = (name) => {
  const prefix = `--${name}=`;
  const hit = process.argv.find((arg) => arg.startsWith(prefix));
  return hit ? hit.slice(prefix.length) : '';
};

const API = (argOf('api') || process.env.P316_API || 'http://localhost:8080').replace(/\/+$/, '');
const IS_LOCAL = /^https?:\/\/(localhost|127\.0\.0\.1)(:|\/|$)/.test(API);
const RUN_TYPE = (argOf('type') || process.env.P316_TYPE || 'SITUATIONAL_QCM').toUpperCase();
const RUN_TAG = `${IS_LOCAL ? '' : '-prod'}${RUN_TYPE === 'ARCHITECTURE' ? '-arch' : ''}`;
const STATE_PATH = argOf('state') ? resolve(argOf('state')) : join(HERE, `state${RUN_TAG}.json`);
const REPORT_JSON = join(HERE, `report${RUN_TAG}.json`);
const REPORT_MD = join(HERE, `report${RUN_TAG}.md`);
const ADMIN_USER = process.env.P316_ADMIN_USER || process.env.P317_TARGET_USER || '';
const ADMIN_PASSWORD = process.env.P316_ADMIN_PASSWORD || process.env.P317_TARGET_PASSWORD || '';
const readKeys = (...names) => [...new Set(names
  .flatMap((name) => String(process.env[name] ?? '').split(/[\s,;]+/))
  .map((key) => key.trim())
  .filter((key) => key.length > 0))];
const GROQ_SLOTS = [1, 2, 3, 4, 5].flatMap((slot) => [`GROQ_API_KEY_${slot}`, `GROQ_API_KEY${slot}`]);
const PROVIDER_KEYS = {
  groq: readKeys(...GROQ_SLOTS, 'GROQ_API_KEYS', 'GROQ_API_KEY'),
  gemini: readKeys('GEMINI_API_KEYS', 'GEMINI_API_KEY'),
  openrouter: readKeys('OPENROUTER_API_KEYS', 'OPENROUTER_API_KEY'),
};
const PROVIDER_MODELS = { groq: 'openai/gpt-oss-120b', gemini: 'gemini-3.5-flash-lite', openrouter: 'openrouter/free' };
const PROVIDER_ORDER = ['groq', 'gemini', 'openrouter'];

const TARGET_ARG = Number(argOf('target'));
const TARGET_PER_CELL = Number.isInteger(TARGET_ARG) && TARGET_ARG > 0 ? TARGET_ARG : (IS_LOCAL ? 22 : 60);
const USE_COVERAGE = process.argv.includes('--no-coverage')
  ? false
  : (process.argv.includes('--coverage') || !IS_LOCAL);
const VERIFY = !process.argv.includes('--no-verify');
const GUARD_DEVELOPER = !process.argv.includes('--no-developer-guard');
const MAX_LETTER_RATIO = 0.4;
const BATCH_SIZE = 14;
const MAX_CALLS_PER_CELL = 8;
const MAX_CONSECUTIVE_FAILURES = 3;
// Même liste en local et en prod : DEVOPS_CLOUD est visé partout (ses
// questions d'origine sont conservées, vérifiées par baselinePreserved).
const DEFAULT_TARGET_CODES = ['AI_ENGINEER', 'DEVOPS_CLOUD', 'DATA_SCIENCE', 'CYBERSECURITY', 'IT_PROJECT_MANAGER'];
const TARGET_CODES = (argOf('profiles') || process.env.P316_PROFILES || '')
  .split(/[\s,;]+/)
  .map((code) => code.trim().toUpperCase())
  .filter((code) => code.length > 0);
// Une cible imposée par --profiles doit exister ; une cible par défaut peut
// manquer sur un environnement donné (elle est alors ignorée avec un message).
const EXPLICIT_TARGETS = TARGET_CODES.length > 0;
if (TARGET_CODES.length === 0) TARGET_CODES.push(...DEFAULT_TARGET_CODES);
const PILOT = { code: TARGET_CODES[0], position: 1 };
const ARCH = 'ARCHITECTURE';
const ARCH_STEPS = 5;
// Cible : 6 scénarios par niveau et par profil (90 au total pour 5 profils).
const PER_CELL_ARG = Number(argOf('per-cell'));
const ARCH_TARGET = Number.isInteger(PER_CELL_ARG) && PER_CELL_ARG > 0
  ? PER_CELL_ARG
  : (Number.isInteger(TARGET_ARG) && TARGET_ARG > 0 ? TARGET_ARG : 6);
const READY_FILE = argOf('ready') ? resolve(argOf('ready')) : join(HERE, 'ready-arch.json');
const EXCLUDED_FILE = join(HERE, 'scenarios-a-relire.json');
const GROQ_AUDIT_MODEL = process.env.GROQ_MODEL || PROVIDER_MODELS.groq;
const GEMINI_AUDIT_MODEL = PROVIDER_MODELS.gemini;
const ARCH_DIFFICULTIES = (argOf('difficulty') || process.env.P316_DIFFICULTY || 'JUNIOR,INTERMEDIATE,ADVANCED')
  .split(',')
  .map((difficulty) => difficulty.trim().toUpperCase())
  .filter((difficulty) => ['JUNIOR', 'INTERMEDIATE', 'ADVANCED'].includes(difficulty));
if (ARCH_DIFFICULTIES.length === 0) ARCH_DIFFICULTIES.push('JUNIOR', 'INTERMEDIATE', 'ADVANCED');
const BANNED = [
  'toutes les réponses',
  'toutes les propositions',
  'aucune des réponses',
  'aucune de ces réponses',
  'toutes ces réponses',
  'aucune réponse',
];
const SKILLS_BY_PROFILE = {
  CYBERSECURITY: ['Threat Modeling', 'Incident Response', 'Risk Assessment', 'Communication'],
  DATA_SCIENCE: ['Data Literacy', 'Model Evaluation', 'Communication'],
  IT_PROJECT_MANAGER: ['Communication', 'Risk Assessment'],
  AI_ENGINEER: ['Prompt Design', 'Model Evaluation', 'Communication'],
  DEVOPS_CLOUD: ['Problem Solving', 'Trade-off Analysis', 'Communication'],
};
// Bloc « mise en situation » ajouté aux consignes, sans modifier de migration.
// Les quatre autres profils portent le même bloc dans docs/p315-profiles.json.
const ARCH_QUALITY_RULES = 'Les 3 mauvaises options sont des erreurs crédibles qu\'un candidat junior choisirait réellement, de longueur et de précision comparables à la bonne réponse ; aucune option absurde, aucune option absolutiste (« tout », « jamais », « désactiver », « supprimer »). La bonne réponse change de position et n\'est pas la plus longue dans plus de 2 étapes sur 5.';
const ARCH_PROFILE_GUIDELINES = {
  DEVOPS_CLOUD: `Mise en situation : un scénario d'exploitation en 5 étapes (incident, déploiement, capacité), une seule bonne action par étape, avec un repère concret et un compromis assumé. Pas de commande à réciter, pas de détail propre à un fournisseur, pas de titre déjà utilisé par le profil DEVELOPER. ${ARCH_QUALITY_RULES}`, 
  CYBERSECURITY: `Mise en situation : un scénario de réponse à incident ou de conception sécurisée en 5 étapes, une seule bonne action par étape, repère concret et compromis assumé. Pas d'exploit offensif, pas de question de certification, pas de titre déjà utilisé par DEVELOPER. ${ARCH_QUALITY_RULES}`,
  DATA_SCIENCE: `Mise en situation : un scénario de projet data en 5 étapes (qualité des données, choix de modèle, évaluation, mise en production), une seule bonne action par étape, repère concret et compromis assumé. Pas de formule à réciter, pas de détail de version de bibliothèque. ${ARCH_QUALITY_RULES}`,
  IT_PROJECT_MANAGER: `Mise en situation : un scénario de pilotage projet en 5 étapes (cadrage, risque, planning, parties prenantes, recette), une seule bonne action par étape, repère concret et compromis assumé. Pas de définition de manuel, pas d'outil imposé. ${ARCH_QUALITY_RULES}`,
  AI_ENGINEER: `Mise en situation : un scénario de mise en production d'un service IA en 5 étapes (prompt, RAG, évaluation, coûts, sécurité), une seule bonne action par étape, repère concret et compromis assumé. Pas de détail de fournisseur, pas de titre déjà utilisé par DEVELOPER. ${ARCH_QUALITY_RULES}`,
};

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const clip = (value, max) => {
  const text = String(value ?? '').replace(/\s+/g, ' ').trim();
  if (text.length <= max) return text;
  const cut = text.slice(0, max);
  const space = cut.lastIndexOf(' ');
  return space > max * 0.6 ? cut.slice(0, space) : cut;
};
const normalizeText = (value) => String(value ?? '').toLowerCase().normalize('NFD')
  .replace(/[\u0300-\u036f]/g, '').replace(/\s+/g, ' ').trim();
const sha256 = (value) => createHash('sha256').update(value).digest('hex');

function halt(message) {
  console.error(`\nARRET : ${message}\n`);
  process.exit(2);
}

function requireKeys() {
  const missing = PROVIDER_ORDER.filter((provider) => PROVIDER_KEYS[provider].length === 0);
  if (missing.length === PROVIDER_ORDER.length) {
    halt('aucune clé fournisseur : exporte GROQ_API_KEY_1..5 (ou GROQ_API_KEY), GEMINI_API_KEY et/ou OPENROUTER_API_KEY dans le terminal. Aucune clé n\'a été lue ni affichée.');
  }
  if (PROVIDER_KEYS.groq.length > 0) {
    console.log(`Groq : ${PROVIDER_KEYS.groq.length} clé(s) en rotation.`);
  }
  if (missing.length > 0) {
    console.log(`Fournisseurs sans clé (non utilisés) : ${missing.join(', ')}`);
  }
}

function requireAdmin() {
  if (!ADMIN_USER || !ADMIN_PASSWORD) {
    halt(`identifiants admin absents : renseigne P316_ADMIN_USER / P316_ADMIN_PASSWORD, ou P317_TARGET_USER / P317_TARGET_PASSWORD (cible : ${API}).`);
  }
}

async function api(path, options = {}) {
  const { method = 'GET', body, token, raw } = options;
  const headers = {};
  if (body && !raw) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = `Bearer ${token}`;
  const response = await fetch(`${API}${path}`, {
    method,
    headers,
    body: body ? (raw ? body : JSON.stringify(body)) : undefined,
  });
  const text = await response.text();
  if (!response.ok) {
    throw new Error(`${method} ${path} -> HTTP ${response.status} : ${text.slice(0, 400)}`);
  }
  return { data: text ? JSON.parse(text) : null, headers: response.headers };
}

async function login() {
  const { data } = await api('/api/auth/login', {
    method: 'POST',
    body: { usernameOrEmail: ADMIN_USER, password: ADMIN_PASSWORD },
  });
  const token = data?.token ?? data?.accessToken;
  if (!token) throw new Error('Réponse de connexion sans jeton.');
  return token;
}

async function loadProfiles(token) {
  const { data } = await api('/api/admin/profiles', { token });
  return data;
}

async function loadPositions(token, profileId) {
  const { data } = await api(`/api/admin/profiles/${profileId}/placement-positions`, { token });
  return data.positions.map((position) => ({
    position: position.displayOrder,
    difficulty: position.difficulty,
    type: position.challengeType,
    category: position.categories[0]?.name ?? '',
  }));
}

async function loadSkills() {
  const { data } = await api('/api/skills');
  return data;
}

async function exportQuestions(token, codes, status) {
  const collected = [];
  let page = 0;
  for (;;) {
    const { data, headers } = await api(
      `/api/admin/challenges/export?profileCodes=${encodeURIComponent(codes.join(','))}&status=${status}&page=${page}&size=100`,
      { token },
    );
    const questions = data?.questions ?? [];
    collected.push(...questions);
    const total = Number(headers.get('X-Total') ?? collected.length);
    if (collected.length >= total || questions.length === 0) break;
    page += 1;
  }
  return collected;
}

function cellKey(code, position) {
  return `${code}#${position}`;
}

function questionCell(question) {
  const profile = (question.profiles ?? [])[0];
  const category = (question.categories ?? [])[0];
  return { profile, category, difficulty: question.difficulty };
}

function letterOf(question) {
  const options = [...(question.options ?? [])].sort((a, b) => a.displayOrder - b.displayOrder);
  return options.findIndex((option) => option.correct);
}

function countForCell(questions, cell) {
  const matched = questions.filter((question) => {
    const owner = questionCell(question);
    return owner.profile === cell.code
      && owner.category === cell.category
      && owner.difficulty === cell.difficulty;
  });
  const letters = [0, 0, 0, 0];
  matched.forEach((question) => {
    const letter = letterOf(question);
    if (letter >= 0) letters[letter] += 1;
  });
  return { questions: matched, count: matched.length, letters };
}

function tokens(value) {
  return new Set(normalizeText(value).replace(/[^a-z0-9 ]/g, ' ').split(' ')
    .filter((word) => word.length > 3));
}

function similar(a, b) {
  const left = tokens(a);
  const right = tokens(b);
  if (left.size === 0 || right.size === 0) return false;
  let common = 0;
  left.forEach((word) => {
    if (right.has(word)) common += 1;
  });
  return common / (left.size + right.size - common) >= 0.9;
}

function seeded(seed) {
  let state = Number.parseInt(sha256(seed).slice(0, 8), 16) || 1;
  return () => {
    state ^= state << 13;
    state ^= state >>> 17;
    state ^= state << 5;
    return (state >>> 0) / 4294967296;
  };
}

function shuffled(values, random) {
  const copy = [...values];
  for (let index = copy.length - 1; index > 0; index -= 1) {
    const swap = Math.floor(random() * (index + 1));
    [copy[index], copy[swap]] = [copy[swap], copy[index]];
  }
  return copy;
}

function parseJson(text) {
  if (!text || typeof text !== 'string') throw new Error('Réponse vide.');
  const cleaned = text.replace(/```json/gi, '').replace(/```/g, '').trim();
  const start = cleaned.indexOf('{');
  const end = cleaned.lastIndexOf('}');
  if (start < 0 || end <= start) throw new Error('Aucun objet JSON dans la réponse.');
  return JSON.parse(cleaned.slice(start, end + 1));
}

class QuotaDailyError extends Error {
  constructor(provider, key, body) {
    super(`${provider} : quota journalier épuisé`);
    this.provider = provider;
    this.key = key;
    this.daily = true;
    this.body = body;
  }
}

class QuotaMinuteError extends Error {
  constructor(provider, waitMs) {
    super(`${provider} : limite par minute`);
    this.provider = provider;
    this.minute = true;
    this.waitMs = waitMs;
  }
}

class AllProvidersExhausted extends Error {
  constructor() {
    super('tous les fournisseurs sont épuisés pour la journée');
    this.exhausted = true;
  }
}

const todayKey = () => new Date().toISOString().slice(0, 10);

function isDailyQuota(body) {
  return /per day|per-day|perday|daily|requests per day|\(rpd\)|rpd\b|free-models-per-day/i.test(String(body ?? ''));
}

function keyFingerprint(key) {
  return sha256(String(key ?? '')).slice(0, 16);
}

function exhaustedFingerprints(state, provider) {
  const entry = state.providers?.[provider];
  if (!entry || entry.exhaustedOn !== todayKey() || !Array.isArray(entry.keys)) return [];
  return entry.keys;
}

const minuteCooldowns = new Map();
const rotationCursor = { groq: 0, gemini: 0, openrouter: 0 };

function keyCooldownMs(provider, key) {
  return (minuteCooldowns.get(`${provider}:${keyFingerprint(key)}`) ?? 0) - Date.now();
}

function availableKeys(state, provider) {
  const exhausted = exhaustedFingerprints(state, provider);
  return PROVIDER_KEYS[provider].filter((key) => !exhausted.includes(keyFingerprint(key)));
}

function nextKey(state, provider) {
  const keys = state ? availableKeys(state, provider) : PROVIDER_KEYS[provider];
  if (keys.length === 0) return null;
  const start = rotationCursor[provider] % keys.length;
  for (let offset = 0; offset < keys.length; offset += 1) {
    const key = keys[(start + offset) % keys.length];
    if (keyCooldownMs(provider, key) <= 0) {
      rotationCursor[provider] = (start + offset + 1) % keys.length;
      return key;
    }
  }
  return null;
}

function shortestCooldownMs(state, provider) {
  const waits = availableKeys(state, provider)
    .map((key) => keyCooldownMs(provider, key))
    .filter((ms) => ms > 0);
  return waits.length > 0 ? Math.min(...waits) : 0;
}

function activeKey(state, provider) {
  return availableKeys(state, provider)[0] ?? null;
}

function providerUsable(state, provider) {
  return activeKey(state, provider) !== null;
}

function usableProviders(state) {
  return PROVIDER_ORDER.filter((provider) => providerUsable(state, provider));
}

function markDailyExhausted(state, provider, key, body) {
  if (!key) return;
  state.providers = state.providers ?? {};
  const current = state.providers[provider];
  const keys = current?.exhaustedOn === todayKey() && Array.isArray(current.keys) ? [...current.keys] : [];
  const fingerprint = keyFingerprint(key);
  if (!keys.includes(fingerprint)) keys.push(fingerprint);
  state.providers[provider] = { exhaustedOn: todayKey(), keys, reason: String(body ?? '').slice(0, 240) };
}

async function providerCall(provider, prompt, maxTokens, state, model = PROVIDER_MODELS[provider]) {
  const delays = [5000, 15000, 30000, 60000];
  const maxAttempts = delays.length + 1;
  let attempt = 0;
  let minuteWaits = 0;
  let rotations = 0;
  for (;;) {
    const key = state ? nextKey(state, provider) : (PROVIDER_KEYS[provider][0] ?? '');
    if (!key) {
      const wait = state ? shortestCooldownMs(state, provider) : 0;
      if (wait > 0) {
        minuteWaits += 1;
        if (minuteWaits > 3) throw new QuotaMinuteError(provider, wait);
        console.log(`  ${provider} : toutes les clés en pause quota minute, attente ${Math.ceil(wait / 1000)} s`);
        await sleep(wait + 500);
        continue;
      }
      throw new QuotaDailyError(provider, null, 'aucune clé active');
    }
    attempt += 1;
    const keyIndex = PROVIDER_KEYS[provider].indexOf(key) + 1;
    const keyTotal = PROVIDER_KEYS[provider].length;
    const request = provider === 'gemini'
      ? {
        url: `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`,
        headers: { 'Content-Type': 'application/json', 'x-goog-api-key': key },
        body: {
          contents: [{ parts: [{ text: prompt }] }],
          generationConfig: { responseMimeType: 'application/json', temperature: 0.6, maxOutputTokens: maxTokens },
        },
      }
      : {
        url: provider === 'groq'
          ? 'https://api.groq.com/openai/v1/chat/completions'
          : 'https://openrouter.ai/api/v1/chat/completions',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${key}` },
        body: {
          model,
          messages: [{ role: 'user', content: prompt }],
          response_format: { type: 'json_object' },
          temperature: 0.6,
          max_completion_tokens: maxTokens,
        },
      };
    let response;
    console.log(`  -> ${provider} ${model} (tentative ${attempt}/${maxAttempts}, clé ${keyIndex}/${keyTotal})`);
    try {
      response = await fetch(request.url, {
        method: 'POST',
        headers: request.headers,
        body: JSON.stringify(request.body),
        signal: AbortSignal.timeout(90000),
      });
    } catch (error) {
      console.error(`  ${provider} : ${error.name === 'TimeoutError' ? 'délai 90 s dépassé' : error.message}`);
      if (attempt >= maxAttempts) throw error;
      console.log(`  ${provider} : nouvelle tentative dans ${Math.round(delays[attempt - 1] / 1000)} s`);
      await sleep(delays[attempt - 1]);
      continue;
    }
    const body = await response.text();
    if (response.status === 429) {
      if (isDailyQuota(body)) throw new QuotaDailyError(provider, key, body);
      const retryAfter = Number(response.headers.get('retry-after'));
      const wait = Number.isFinite(retryAfter) && retryAfter > 0
        ? Math.min(retryAfter * 1000, 120000)
        : [15000, 45000, 90000][Math.min(minuteWaits, 2)];
      minuteCooldowns.set(`${provider}:${keyFingerprint(key)}`, Date.now() + wait);
      rotations += 1;
      if (rotations > 20) throw new QuotaMinuteError(provider, wait);
      const ready = state ? availableKeys(state, provider).filter((candidate) => keyCooldownMs(provider, candidate) <= 0).length : 0;
      if (ready > 0) {
        console.log(`  ${provider} 429 par minute : clé ${keyIndex}/${keyTotal} en pause ${Math.round(wait / 1000)} s, bascule immédiate`);
        continue;
      }
      minuteWaits += 1;
      if (minuteWaits > 3) throw new QuotaMinuteError(provider, wait);
      console.log(`  ${provider} 429 par minute : attente ${Math.round(wait / 1000)} s`);
      await sleep(wait);
      continue;
    }
    if (response.status >= 500) {
      if (attempt >= maxAttempts) throw new Error(`${provider} HTTP ${response.status}`);
      console.log(`  ${provider} HTTP ${response.status} : nouvelle tentative dans ${Math.round(delays[attempt - 1] / 1000)} s`);
      await sleep(delays[attempt - 1]);
      continue;
    }
    if (!response.ok) throw new Error(`${provider} HTTP ${response.status} : ${body.slice(0, 200)}`);
    const parsed = JSON.parse(body);
    const content = provider === 'gemini'
      ? (parsed?.candidates?.[0]?.content?.parts ?? []).map((part) => part.text ?? '').join('')
      : parsed?.choices?.[0]?.message?.content;
    if (!content) throw new Error(`Réponse ${provider} vide.`);
    return content;
  }
}

async function callWithFallback(preferred, prompt, maxTokens, state) {
  const order = [preferred, ...PROVIDER_ORDER.filter((provider) => provider !== preferred)]
    .filter((provider) => providerUsable(state, provider));
  if (order.length === 0) throw new AllProvidersExhausted();
  let lastError = null;
  for (const provider of order) {
    while (providerUsable(state, provider)) {
      try {
        return { provider, text: await providerCall(provider, prompt, maxTokens, state) };
      } catch (error) {
        if (error.daily) {
          markDailyExhausted(state, provider, error.key, error.body ?? error.message);
          saveState(state);
          const next = providerUsable(state, provider);
          console.error(`  quota journalier épuisé : ${provider} clé retirée${next ? ', clé suivante' : ', fournisseur arrêté pour la journée'}`);
          lastError = error;
          if (next) continue;
          break;
        }
        lastError = error;
        break;
      }
    }
  }
  if (usableProviders(state).length === 0) throw new AllProvidersExhausted();
  throw lastError;
}

function difficultyRule(difficulty) {
  if (difficulty === 'JUNIOR') {
    return 'Vocabulaire simple et professionnel, on teste les fondamentaux et le raisonnement. Explique brièvement tout terme avancé nécessaire.';
  }
  if (difficulty === 'INTERMEDIATE') {
    return 'Niveau professionnel attendu d\'une personne ayant déjà une pratique réelle du domaine. Le jargon technique pertinent est autorisé, sans empiler les termes inutiles.';
  }
  return 'Précision technique bienvenue lorsqu\'elle correspond au problème. Évite le jargon décoratif et les phrases inutilement longues.';
}

function buildPrompt(cell, count, existingTitles) {
  const skills = cell.skills.join(', ');
  const avoid = existingTitles.length
    ? `\nNe reprends aucune de ces questions déjà présentes (sujets et angles différents) :\n${existingTitles.slice(0, 60).map((title) => `- ${title}`).join('\n')}\n`
    : '';
  return `Tu conçois des questions d'entretien technique pour InterviewLab, une plateforme de préparation aux entretiens.

Profil : ${cell.profileName} (${cell.code}).
Domaine : ${cell.profileDescription}
Consignes du profil : ${cell.guidelines}

Lot demandé : exactement ${count} questions de type SITUATIONAL_QCM, difficulté ${cell.difficulty}.
Catégorie technique unique : ${cell.category}
Compétences autorisées (noms exacts) : ${skills}

Règles éditoriales :
- Rédige tout en français, ton professionnel, sans emoji, lisible sur téléphone : phrases courtes, une idée par phrase.
- Titre court et direct, moins de 120 caractères, jamais un titre de documentation.
- Contexte : 2 à 5 phrases, uniquement les informations utiles pour comprendre le problème.
- Question explicite : on comprend immédiatement ce qui est demandé. Pas de double négation.
- Exactement 4 options, une seule correcte. Les 3 distracteurs sont crédibles et correspondent à des erreurs ou compromis plausibles. Même longueur, même ton, même niveau de détail entre les options.
- La bonne réponse ne doit pas être reconnaissable par sa longueur, sa précision, un absolu (« toujours », « jamais ») ou la reprise littérale de l'énoncé.
- Explication obligatoire, factuelle et concise (au moins 40 caractères) : elle justifie la bonne réponse et écarte les autres.
- Chaque question teste un angle différent ; aucune reformulation d'une autre question du lot.
- ${difficultyRule(cell.difficulty)}
- N'utilise jamais les formules « toutes les réponses », « aucune des réponses », « toutes ces réponses ».
${avoid}
Format JSON exact, sans aucun autre champ, sans externalId, sans profiles inventés :
{"questions":[{"title":"...","type":"SITUATIONAL_QCM","difficulty":"${cell.difficulty}","selectionType":"SINGLE_CHOICE","context":"...","question":"...","codeSnippet":null,"codeLanguage":null,"explanation":"...","revealedInformation":null,"tradeoff":null,"estimatedTimeSeconds":120,"points":10,"categories":["${cell.category}"],"skills":["${cell.skills[0]}"],"profiles":["${cell.code}"],"scenario":null,"stepOrder":null,"options":[{"content":"...","correct":false,"severity":null,"explanation":null,"displayOrder":0},{"content":"...","correct":true,"severity":null,"explanation":null,"displayOrder":1},{"content":"...","correct":false,"severity":null,"explanation":null,"displayOrder":2},{"content":"...","correct":false,"severity":null,"explanation":null,"displayOrder":3}]}]}

Réponds uniquement avec le JSON, sans markdown ni texte autour.`;
}

function normalizeQuestion(raw, cell) {
  if (!raw || typeof raw !== 'object') return null;
  const title = clip(raw.title, 120);
  const context = clip(raw.context, 1000);
  const question = clip(raw.question, 400);
  const explanation = clip(raw.explanation, 900);
  if (!title || !context || !question || !explanation) return null;
  if (title.length < 10 || context.length < 60 || question.length < 15) return null;
  if (explanation.length < 40) return null;
  const blob = normalizeText(`${context} ${question} ${explanation}`);
  if (BANNED.some((phrase) => blob.includes(normalizeText(phrase)))) return null;
  const options = Array.isArray(raw.options) ? raw.options : [];
  if (options.length !== 4) return null;
  const cleaned = options.map((option) => ({
    content: clip(typeof option === 'string' ? option : option?.content, 260),
    correct: Boolean(typeof option === 'object' && option?.correct),
  }));
  if (cleaned.some((option) => option.content.length < 5)) return null;
  if (new Set(cleaned.map((option) => normalizeText(option.content))).size !== 4) return null;
  if (cleaned.some((option) => BANNED.some((phrase) => normalizeText(option.content).includes(normalizeText(phrase))))) return null;
  const correct = cleaned.filter((option) => option.correct);
  if (correct.length !== 1) return null;
  const literal = normalizeText(`${question} ${correct[0].content}`);
  const declared = Array.isArray(raw.skills)
    ? raw.skills.filter((name) => cell.skills.includes(name))
    : [];
  return {
    title,
    context,
    question,
    explanation,
    correctContent: correct[0].content,
    distractors: cleaned.filter((option) => !option.correct).map((option) => option.content),
    type: 'SITUATIONAL_QCM',
    difficulty: cell.difficulty,
    category: cell.category,
    profile: cell.code,
    skills: declared.length ? [declared[0]] : [cell.skills[0]],
    literal,
  };
}

function rotateOptions(question, letters, seed) {
  let target = 0;
  for (let index = 1; index < 4; index += 1) {
    if (letters[index] < letters[target]) target = index;
  }
  letters[target] += 1;
  const random = seeded(seed);
  const distractors = shuffled(question.distractors, random);
  const ordered = [];
  let cursor = 0;
  for (let index = 0; index < 4; index += 1) {
    ordered.push(index === target ? question.correctContent : distractors[cursor++]);
  }
  question.correctIndex = target;
  question.options = ordered.map((content, index) => ({
    content,
    correct: index === target,
    severity: null,
    explanation: null,
    displayOrder: index,
  }));
}

async function verifyBatch(questions, cell, state, generatorProvider) {
  if (!VERIFY) return questions.map(() => ({ ok: true, issues: [] }));
  const payload = questions.map((question, index) => ({
    i: index,
    q: question.question,
    o: question.options.map((option) => option.content),
    c: question.correctIndex,
    e: question.explanation,
  }));
  const prompt = `Tu es relecteur qualité de questions d'entretien (${cell.profileLabel}, catégorie « ${cell.category} », difficulté ${cell.difficulty}).
Pour chaque question, vérifie : exactement une bonne réponse (l'index indiqué), l'explication justifie bien cette option, l'énoncé est sans ambiguïté, la réponse est techniquement correcte, les distracteurs sont plausibles, aucune formule du type « toutes les réponses » ou « aucune des réponses ».
Réponds uniquement en JSON, au format {"verdicts":[{"i":0,"ok":true,"issues":[]}]}, pour toutes les questions, dans l'ordre, avec au maximum deux problèmes courts par question.
Questions : ${JSON.stringify(payload)}`;
  const alternate = PROVIDER_ORDER.find((provider) => provider !== generatorProvider && providerUsable(state, provider));
  let text;
  if (alternate) {
    text = (await callWithFallback(alternate, prompt, 4000, state)).text;
  } else if (generatorProvider === 'groq') {
    text = await providerCall('groq', prompt, 4000, state, 'openai/gpt-oss-20b');
  } else {
    throw new Error('seconde passe impossible : aucun second fournisseur disponible');
  }
  const parsed = parseJson(text);
  const verdicts = new Map();
  for (const verdict of parsed?.verdicts ?? []) {
    const index = Number(verdict?.i);
    if (Number.isInteger(index)) verdicts.set(index, { ok: verdict.ok === true, issues: verdict.issues ?? [] });
  }
  return questions.map((question, index) => {
    const verdict = verdicts.get(index);
    if (!verdict) return { ok: false, issues: ['verdict absent'] };
    return verdict;
  });
}

function toImported(question, externalId) {
  return {
    externalId,
    title: question.title,
    type: 'SITUATIONAL_QCM',
    difficulty: question.difficulty,
    selectionType: 'SINGLE_CHOICE',
    context: question.context,
    question: question.question,
    codeSnippet: null,
    codeLanguage: null,
    explanation: question.explanation,
    revealedInformation: null,
    tradeoff: null,
    estimatedTimeSeconds: 120,
    points: 10,
    categories: [question.category],
    skills: [question.skills[0]],
    profiles: [question.profile],
    scenario: null,
    stepOrder: null,
    options: question.options,
  };
}

async function importQuestions(token, questions, dryRun) {
  const form = new FormData();
  form.append('file', new Blob([JSON.stringify({ questions })], { type: 'application/json' }), 'batch.json');
  form.append('status', 'VALIDATED');
  form.append('dryRun', String(dryRun));
  form.append('allowInactiveProfiles', 'true');
  const response = await fetch(`${API}/api/admin/challenges/import`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
    body: form,
  });
  const text = await response.text();
  if (!response.ok) {
    throw new Error(`IMPORT ${dryRun ? 'dry-run' : 'réel'} -> HTTP ${response.status} : ${text.slice(0, 400)}`);
  }
  return JSON.parse(text);
}

async function prepareImport(token, questions) {
  let current = [...questions];
  for (let attempt = 0; attempt < 3; attempt += 1) {
    const report = await importQuestions(token, current, true);
    const rejected = new Map();
    for (const error of report.errors ?? []) rejected.set(error.index, error.reason);
    for (const duplicate of report.duplicates ?? []) rejected.set(duplicate.index, `doublon ${duplicate.existingId}`);
    if (rejected.size === 0) return { questions: current, dryRun: report, removed: 0 };
    current = current.filter((_, index) => !rejected.has(index));
    if (current.length === 0) return { questions: [], dryRun: report, removed: rejected.size };
  }
  return { questions: current, dryRun: null, removed: questions.length - current.length };
}

function loadState() {
  if (!existsSync(STATE_PATH)) {
    return { version: 1, startedAt: new Date().toISOString(), cells: {}, fingerprints: {}, baseline: {} };
  }
  return JSON.parse(readFileSync(STATE_PATH, 'utf8'));
}

function saveState(state) {
  state.updatedAt = new Date().toISOString();
  const temporary = `${STATE_PATH}.tmp`;
  writeFileSync(temporary, JSON.stringify(state, null, 2));
  renameSync(temporary, STATE_PATH);
}

async function fingerprint(token, profileId) {
  const parts = [];
  let page = 0;
  for (;;) {
    const { data } = await api(`/api/admin/challenges?profileId=${profileId}&page=${page}&size=100`, { token });
    for (const item of data.content ?? []) {
      parts.push({ id: item.id, title: item.title, question: item.question, status: item.status, updatedAt: item.updatedAt });
    }
    if (data.last || (data.content ?? []).length === 0) break;
    page += 1;
  }
  parts.sort((left, right) => left.id - right.id);
  return { count: parts.length, hash: sha256(JSON.stringify(parts)) };
}

async function loadCoverage(token, profileId) {
  try {
    const { data } = await api(
      `/api/admin/coverage?profileId=${profileId}&type=SITUATIONAL_QCM&dimension=CATEGORY`,
      { token },
    );
    const positions = new Map();
    for (const row of data?.positions ?? []) {
      positions.set(`${row.displayOrder}#${row.category}`, {
        count: Number(row.count ?? 0),
        sameTypeCount: Number(row.sameTypeCount ?? 0),
      });
    }
    return { positions, threshold: Number(data?.threshold ?? 0) };
  } catch (error) {
    console.log(`  couverture indisponible pour le profil ${profileId} : ${error.message}`);
    return null;
  }
}

async function buildCells(token) {
  const profiles = await loadProfiles(token);
  const skills = await loadSkills();
  const skillNames = new Set(skills.map((skill) => skill.name));
  const cells = [];
  for (const code of TARGET_CODES) {
    const profile = profiles.find((item) => item.code === code);
    if (!profile) {
      if (EXPLICIT_TARGETS) throw new Error(`Profil introuvable : ${code}`);
      console.log(`  profil ${code} absent de ${API} : ignoré (cible par défaut).`);
      continue;
    }
    const positions = await loadPositions(token, profile.id);
    const coverage = USE_COVERAGE ? await loadCoverage(token, profile.id) : null;
    if (coverage) coverageCache.set(profile.id, coverage.positions);
    for (const position of positions) {
      const covered = coverage?.positions.get(`${position.position}#${position.category}`);
      const mapped = (SKILLS_BY_PROFILE[code] ?? ['Communication']).filter((name) => skillNames.has(name));
      if (mapped.length === 0) throw new Error(`Aucune compétence disponible pour ${code}`);
      cells.push({
        code,
        profileId: profile.id,
        profileName: profile.name,
        profileLabel: profile.name,
        profileDescription: profile.description ?? '',
        guidelines: profile.generationGuidelines ?? '',
        position: position.position,
        difficulty: position.difficulty,
        category: position.category,
        skills: mapped,
        active: profile.active,
        coverage: covered?.sameTypeCount ?? covered?.count ?? 0,
        threshold: coverage?.threshold ?? 0,
      });
    }
  }
  return { profiles, cells };
}

async function refreshCounts(token, codes) {
  const questions = await exportQuestions(token, codes, 'VALIDATED');
  const byKey = new Map();
  for (const question of questions) {
    const owner = questionCell(question);
    const key = `${owner.profile}#${owner.category}#${owner.difficulty}`;
    if (!byKey.has(key)) byKey.set(key, []);
    byKey.get(key).push(question);
  }
  return { questions, byKey };
}

const questionsCache = new Map();
const coverageCache = new Map();

async function profileQuestions(token, code) {
  if (!questionsCache.has(code)) {
    console.log(`  chargement de la banque ${code} (une seule fois, ~2 min) ...`);
    const snapshot = await refreshCounts(token, [code]);
    questionsCache.set(code, snapshot.questions);
    console.log(`  banque ${code} chargée : ${snapshot.questions.length} questions.`);
  }
  return questionsCache.get(code);
}

async function cellCount(token, cell) {
  let positions = coverageCache.get(cell.profileId);
  if (!positions) {
    const coverage = await loadCoverage(token, cell.profileId);
    positions = coverage?.positions ?? new Map();
    coverageCache.set(cell.profileId, positions);
  }
  const entry = positions.get(`${cell.position}#${cell.category}`);
  return entry?.sameTypeCount ?? entry?.count ?? 0;
}

async function maxSequence(token, cell, prefix) {
  const snapshot = { questions: await profileQuestions(token, cell.code) };
  let max = 0;
  for (const question of snapshot.questions) {
    if (String(question.externalId ?? '').startsWith(prefix)) {
      max = Math.max(max, Number.parseInt(String(question.externalId).slice(prefix.length), 10) || 0);
    }
  }
  return max;
}

async function runCell(token, cell, state) {
  const key = cellKey(cell.code, cell.position);
  const prefix = `p316-${cell.code.toLowerCase()}-${cell.position}-`;
  const snapshot = { questions: await profileQuestions(token, cell.code) };
  const owned = snapshot.questions.filter((question) => {
    const owner = questionCell(question);
    return owner.profile === cell.code
      && owner.category === cell.category
      && owner.difficulty === cell.difficulty;
  });
  const letters = [0, 0, 0, 0];
  const known = new Set();
  let maxSeq = 0;
  for (const question of owned) {
    const letter = letterOf(question);
    if (letter >= 0) letters[letter] += 1;
  }
  for (const question of snapshot.questions) {
    const fingerprintTitle = normalizeText(`${question.title} ${question.question}`);
    if (fingerprintTitle) known.add(fingerprintTitle);
    if (String(question.externalId ?? '').startsWith(prefix)) {
      maxSeq = Math.max(maxSeq, Number.parseInt(String(question.externalId).slice(prefix.length), 10) || 0);
    }
  }
  const before = owned.length;
  state.cells[key] = state.cells[key] ?? {};
  const cellState = state.cells[key];
  cellState.baselineCount ??= before;
  cellState.baselineExternalIds ??= owned.map((question) => question.externalId).filter(Boolean).sort();
  let sequence = Math.max(maxSeq, cellState.sequence ?? 0);
  const titles = snapshot.questions.map((question) => question.title).filter(Boolean);
  const stats = {
    key,
    code: cell.code,
    position: cell.position,
    difficulty: cell.difficulty,
    category: cell.category,
    before,
    generated: 0,
    rejectedByVerifier: 0,
    duplicates: 0,
    invalid: 0,
    errors: 0,
    created: 0,
    calls: 0,
    failures: 0,
    status: 'running',
  };

  const generatorPreference = cell.position % 2 === 0 ? 'gemini' : 'groq';
  let lastProvider = generatorPreference;
  const gap = () => TARGET_PER_CELL - (before + stats.created);
  let consecutiveFailures = 0;

  while (gap() > 0 && stats.calls < MAX_CALLS_PER_CELL) {
    const need = gap();
    const ask = Math.min(BATCH_SIZE, need + 2);
    stats.calls += 1;
    console.log(`  ${key} lot ${stats.calls}/${MAX_CALLS_PER_CELL} : ${need} manquantes, ${ask} demandées`);
    let kept = [];
    let lettersBefore = null;
    try {
      if (stats.calls > 1) await sleep(3000 + Math.floor(Math.random() * 2000));
      const prompt = buildPrompt(cell, ask, titles);
      const generated = await callWithFallback(generatorPreference, prompt, 9000, state);
      lastProvider = generated.provider;
      const parsed = parseJson(generated.text);
      const candidates = Array.isArray(parsed?.questions) ? parsed.questions : [];
      stats.generated += candidates.length;
      const normalized = [];
      for (const candidate of candidates) {
        const question = normalizeQuestion(candidate, cell);
        if (question) normalized.push(question);
        else stats.invalid += 1;
      }
      if (normalized.length === 0) throw new Error('aucune question valide dans la réponse du modèle');
      lettersBefore = [...letters];
      normalized.forEach((question, index) => rotateOptions(question, letters, `${prefix}${sequence + index}`));
      const verdicts = await verifyBatch(normalized, cell, state, generated.provider);
      const survivors = normalized.filter((question, index) => {
        if (verdicts[index].ok) return true;
        stats.rejectedByVerifier += 1;
        return false;
      });
      console.log(`  ${key} lot ${stats.calls} : ${candidates.length} reçues, ${normalized.length} valides, ${survivors.length} validées par le relecteur`);
      for (const question of survivors) {
        if (known.has(normalizeText(`${question.title} ${question.question}`))) {
          stats.duplicates += 1;
          continue;
        }
        const fuzzy = [...known].some((existing) => similar(existing, normalizeText(`${question.title} ${question.question}`)));
        if (fuzzy) {
          stats.duplicates += 1;
          continue;
        }
        known.add(normalizeText(`${question.title} ${question.question}`));
        kept.push(question);
      }
      kept = kept.slice(0, Math.max(1, gap() + 1));
      if (kept.length === 0) throw new Error('aucune question retenue après contrôles');
      const payload = kept.map((question, index) => toImported(question, `${prefix}${String(sequence + index + 1).padStart(3, '0')}`));
      const prepared = await prepareImport(token, payload);
      if (prepared.questions.length === 0) throw new Error('toutes les questions ont été refusées au dry-run');
      const report = await importQuestions(token, prepared.questions, false);
      stats.errors += (report.errors ?? []).length;
      stats.created += report.executed?.created ?? 0;
      const cache = questionsCache.get(cell.code);
      if (cache) {
        cache.push(...kept.map((question, index) => ({
          ...toImported(question, `${prefix}${String(sequence + index + 1).padStart(3, '0')}`),
          status: 'VALIDATED',
          options: question.options.map((option, position) => ({
            content: option.content, correct: option.correct, displayOrder: position,
          })),
        })));
      }
      coverageCache.delete(cell.profileId);
      sequence += payload.length;
      titles.push(...kept.map((question) => question.title));
      consecutiveFailures = 0;
      cellState.sequence = sequence;
      cellState.stats = stats;
      saveState(state);
      console.log(`  ${key} +${report.executed?.created ?? 0} (total ${before + stats.created}/${TARGET_PER_CELL})`);
      if ((report.executed?.created ?? 0) === 0) throw new Error('import réel sans création');
    } catch (error) {
      if (error?.exhausted) {
        cellState.stats = stats;
        saveState(state);
        throw error;
      }
      if (lettersBefore) letters.splice(0, 4, ...lettersBefore);
      try {
        sequence = Math.max(sequence, await maxSequence(token, cell, prefix));
      } catch {
        sequence += BATCH_SIZE;
      }
      consecutiveFailures += 1;
      stats.failures += 1;
      console.error(`  ${key} échec ${consecutiveFailures}/${MAX_CONSECUTIVE_FAILURES} : ${error.message}`);
      cellState.stats = stats;
      cellState.failures = consecutiveFailures;
      saveState(state);
      if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
        stats.status = 'stopped';
        cellState.stats = stats;
        saveState(state);
        return { stats, stopped: true, letters };
      }
      await sleep(8000);
    }
  }
  const finalSnapshot = { questions: await profileQuestions(token, cell.code) };
  const finalQuestions = finalSnapshot.questions.filter((question) => {
    const owner = questionCell(question);
    return owner.profile === cell.code && owner.category === cell.category && owner.difficulty === cell.difficulty;
  });
  const finalLetters = [0, 0, 0, 0];
  finalQuestions.forEach((question) => {
    const letter = letterOf(question);
    if (letter >= 0) finalLetters[letter] += 1;
  });
  letters.splice(0, 4, ...finalLetters);
  stats.after = finalQuestions.length;
  stats.created = Math.max(0, stats.after - before);
  stats.letters = { A: letters[0], B: letters[1], C: letters[2], D: letters[3] };
  stats.status = stats.after >= TARGET_PER_CELL ? 'done' : 'short';
  stats.maxLetterRatio = stats.after ? Number((Math.max(...letters) / stats.after).toFixed(3)) : 0;
  stats.generator = lastProvider;
  cellState.stats = stats;
  cellState.failures = 0;
  saveState(state);
  return { stats, stopped: false, letters };
}

async function audit(token, state, cells, reason) {
  const { profiles } = await buildCells(token);
  const auditQuestions = [];
  for (const code of TARGET_CODES) auditQuestions.push(...await profileQuestions(token, code));
  const snapshot = { questions: auditQuestions };
  const rows = [];
  for (const cell of cells) {
    const matched = snapshot.questions.filter((question) => {
      const owner = questionCell(question);
      return owner.profile === cell.code && owner.category === cell.category && owner.difficulty === cell.difficulty;
    });
    const letters = [0, 0, 0, 0];
    let emptyExplanations = 0;
    for (const question of matched) {
      const letter = letterOf(question);
      if (letter >= 0) letters[letter] += 1;
      if (!String(question.explanation ?? '').trim()) emptyExplanations += 1;
    }
    const total = matched.length;
    const worst = Math.max(...letters);
    const baseline = state.cells[cellKey(cell.code, cell.position)]?.baselineExternalIds ?? [];
    const baselinePreserved = baseline.length === 0
      ? null
      : baseline.every((externalId) => matched.some((question) => question.externalId === externalId));
    rows.push({
      profile: cell.code,
      position: cell.position,
      difficulty: cell.difficulty,
      category: cell.category,
      total,
      letters: { A: letters[0], B: letters[1], C: letters[2], D: letters[3] },
      maxLetterRatio: total ? Number((worst / total).toFixed(3)) : 0,
      emptyExplanations,
      baselinePreserved,
      ok: total >= TARGET_PER_CELL && total > 0 && worst / total <= MAX_LETTER_RATIO && emptyExplanations === 0,
    });
  }
  let current = null;
  if (GUARD_DEVELOPER) {
    const developerId = profiles.find((profile) => profile.code === 'DEVELOPER')?.id;
    if (!developerId) throw new Error('Profil DEVELOPER introuvable.');
    current = await fingerprint(token, developerId);
    if (!state.fingerprints.developerBefore) state.fingerprints.developerBefore = current;
  }
  const inactiveTargets = TARGET_CODES.filter((code) => profiles.find((profile) => profile.code === code)?.active === false);
  const activeTargets = TARGET_CODES.filter((code) => profiles.find((profile) => profile.code === code)?.active === true);
  const devOk = GUARD_DEVELOPER ? current.hash === state.fingerprints.developerBefore.hash : null;
  const report = {
    generatedAt: new Date().toISOString(),
    api: API,
    mode: reason,
    targetPerCell: TARGET_PER_CELL,
    cells: rows,
    totals: {
      questions: rows.reduce((sum, row) => sum + row.total, 0),
      cellsOk: rows.filter((row) => row.ok).length,
      cells: rows.length,
      createdByRun: Object.values(state.cells).reduce((sum, cell) => sum + (cell.stats?.created ?? 0), 0),
    },
    audit: {
      allCellsAtTarget: rows.every((row) => row.total >= TARGET_PER_CELL),
      letterDistributionOk: rows.every((row) => row.maxLetterRatio <= MAX_LETTER_RATIO),
      explanationsOk: rows.every((row) => row.emptyExplanations === 0),
      developerFingerprintBefore: state.fingerprints.developerBefore ?? null,
      developerFingerprintAfter: current,
      developerUnchanged: devOk,
      targetProfiles: { active: activeTargets, inactive: inactiveTargets },
    },
  };
  writeFileSync(REPORT_JSON, JSON.stringify(report, null, 2));
  const lines = [
    '# P3.16 — Génération des questions (rapport par cellule)',
    '',
    `Mode : ${reason}. Cible : ${TARGET_PER_CELL} VALIDATED par cellule.`,
    '',
    '| Profil | Pos | Difficulté | Catégorie | Total | A | B | C | D | Max lettre | Explications vides | OK |',
    '|---|---|---|---|---|---|---|---|---|---|---|---|',
    ...rows.map((row) => `| ${row.profile} | ${row.position} | ${row.difficulty} | ${row.category} | ${row.total} | ${row.letters.A} | ${row.letters.B} | ${row.letters.C} | ${row.letters.D} | ${(row.maxLetterRatio * 100).toFixed(1)} % | ${row.emptyExplanations} | ${row.ok ? 'oui' : 'non'} |`),
    '',
    `Total : ${report.totals.questions} questions VALIDATED, ${report.totals.cellsOk}/${report.totals.cells} cellules au seuil.`,
    `Empreinte DEVELOPER inchangée : ${devOk === null ? 'non vérifiée (--no-developer-guard)' : devOk ? 'oui' : 'non'}${current ? ` (${current.count} questions)` : ''}.`,
    `Profils visés actifs : ${activeTargets.join(', ') || '—'}${inactiveTargets.length > 0 ? ` ; inactifs : ${inactiveTargets.join(', ')}` : ''}.`,
    `${(() => {
      const devopsRows = rows.filter((row) => row.profile === 'DEVOPS_CLOUD');
      if (devopsRows.length === 0) return 'Profil DEVOPS_CLOUD non visé : aucune question d\'origine touchée par construction.';
      return `Questions DEVOPS_CLOUD d'origine conservées : ${devopsRows.every((row) => row.baselinePreserved !== false) ? 'oui' : 'non'}.`;
    })()}`,
    '',
  ];
  writeFileSync(REPORT_MD, lines.join('\n'));
  return report;
}

async function countCellNow(token, cell) {
  return cellCount(token, cell);
}

async function printSummary(token, cells) {
  const complete = [];
  const inProgress = [];
  let missing = 0;
  for (const cell of cells) {
    const total = await cellCount(token, cell);
    if (total >= TARGET_PER_CELL) {
      complete.push(cellKey(cell.code, cell.position));
    } else {
      missing += TARGET_PER_CELL - total;
      inProgress.push(`${cellKey(cell.code, cell.position)} (${total}/${TARGET_PER_CELL})`);
    }
  }
  console.log('\n| Cellules complètes | Cellules en cours | Questions manquantes |');
  console.log('|---|---|---|');
  console.log(`| ${complete.length}/${cells.length} | ${inProgress.slice(0, 4).join(', ') || '—'}${inProgress.length > 4 ? ` (+${inProgress.length - 4})` : ''} | ${missing} |`);
}

async function checkMode() {
  requireAdmin();
  const token = await login();
  const { profiles, cells } = await buildCells(token);
  console.log('Cellules et manques (source : /api/admin/coverage) :');
  let totalQuestions = 0;
  let totalMissing = 0;
  for (const cell of cells) {
    const matched = await cellCount(token, cell);
    const gap = Math.max(0, TARGET_PER_CELL - matched);
    totalQuestions += matched;
    totalMissing += gap;
    console.log(`  ${cell.code} pos ${cell.position} ${cell.difficulty} « ${cell.category} » : ${matched} VALIDATED, manque ${gap}`);
  }
  console.log(`Total : ${totalQuestions} questions sur ${cells.length} cellules, ${totalMissing} à générer pour la cible ${TARGET_PER_CELL}/cellule.`);
  console.log(`Profils visés actifs : ${TARGET_CODES.map((code) => `${code}=${profiles.find((profile) => profile.code === code)?.active}`).join(' ')}`);
  console.log(`DEVELOPER présent dans les cibles : ${TARGET_CODES.includes('DEVELOPER')}`);
}

// ===== Mode ARCHITECTURE : un scénario par appel, 5 étapes, comptage par scénarios =====

function architectureGuidelines(profile) {
  const base = String(profile.generationGuidelines ?? '').trim();
  const block = ARCH_PROFILE_GUIDELINES[profile.code] ?? '';
  return [base, block].filter(Boolean).join(' ');
}

const ARCH_LONGEST_MAX_STEPS = 2;
const ARCH_MIN_POSITIONS = 3;
const ARCH_ABSOLUTIST = [
  'tous', 'toutes', 'jamais', 'toujours', 'systematiquement',
  'uniquement', 'aucun', 'aucune', 'desactiver', 'supprimer', 'ignorer', 'bloquer',
];
const TITLE_STOPWORDS = new Set([
  'avec', 'pour', 'dans', 'des', 'les', 'une', 'aux', 'sur', 'par', 'est', 'que', 'qui',
  'sans', 'plus', 'apres', 'avant', 'entre', 'chez', 'leur', 'leurs', 'cette', 'ces',
  'son', 'sa', 'ses', 'comme', 'etre', 'avoir', 'faire', 'tout', 'tous', 'toute', 'toutes',
  'de', 'du', 'la', 'le', 'un', 'et', 'en', 'au', 'ce', 'dun', 'dune',
]);

const titleKey = (value) => normalizeText(value);

function titleTaken(title, titles) {
  const key = titleKey(title);
  return [...titles].some((candidate) => titleKey(candidate) === key);
}

function makeUniqueTitle(title, titles) {
  let candidate = title;
  let suffix = 2;
  while (titleTaken(candidate, titles)) {
    candidate = clip(`${title} (${suffix})`, 180);
    suffix += 1;
  }
  return candidate;
}

function titleTokens(value) {
  const raw = String(value ?? '');
  const withoutPrefix = raw.includes(' — ') ? raw.split(' — ').slice(1).join(' ') : raw;
  return normalizeText(withoutPrefix)
    .split(/[^a-z0-9]+/)
    .filter((token) => token.length > 3 && !TITLE_STOPWORDS.has(token));
}

function similarTitle(left, right) {
  const a = new Set(titleTokens(left));
  const b = new Set(titleTokens(right));
  if (a.size === 0 || b.size === 0) return false;
  let common = 0;
  for (const token of a) {
    if (b.has(token)) common += 1;
  }
  const union = a.size + b.size - common;
  return common / union >= 0.65 || common / Math.min(a.size, b.size) >= 0.85;
}

function archRejection(reason, detail) {
  const error = new Error(detail ? `${reason} : ${detail}` : reason);
  error.rejection = reason;
  return error;
}

function sentenceCount(text) {
  return (String(text ?? '').match(/[.!?](?=\s|$)/g) ?? []).length;
}

function architectureQuality(steps) {
  const longestSteps = [];
  const problems = [];
  for (const [index, step] of steps.entries()) {
    const correct = step.options[step.correctIndex];
    const wrong = step.options.filter((option) => !option.correct);
    const longestWrong = Math.max(...wrong.map((option) => option.content.length));
    if (correct.content.length > longestWrong) longestSteps.push(index + 1);
    for (const option of wrong) {
      const tokens = normalizeText(option.content).split(/[^a-z0-9]+/);
      const absolutist = tokens.find((token) => ARCH_ABSOLUTIST.includes(token));
      if (absolutist) {
        problems.push(`étape ${index + 1} : mot « ${absolutist} » dans « ${clip(option.content, 70)} »`);
      }
      const ratio = option.content.length / Math.max(correct.content.length, 1);
      if (option.content.length < 25 || ratio < 0.5 || ratio > 1.9) {
        problems.push(`étape ${index + 1} : longueur déséquilibrée`);
      }
    }
  }
  return {
    longestSteps,
    longestTotal: longestSteps.length,
    problems,
    positions: new Set(steps.map((step) => step.correctIndex)).size,
  };
}

function buildArchitecturePrompt(cell, cellTitles, feedback = null) {
  const avoid = cellTitles.length > 0
    ? `Thèmes déjà traités pour ce profil et ce niveau (interdits, même approche ou même cas) :\n${cellTitles.slice(0, 30).map((title) => `- ${title}`).join('\n')}`
    : 'Aucun scénario n\'existe encore pour ce profil et ce niveau.';
  const repair = feedback
    ? `\nLa tentative précédente a été refusée pour ce motif : ${feedback.problems}.\nVoici le JSON refusé. Corrige uniquement les options signalées : garde la même erreur crédible, mais retire le mot interdit, aligne la longueur sur celle de la bonne réponse et garde exactement une bonne réponse par étape. Sans changer le thème ni la structure :\n${JSON.stringify(feedback.previous)}\n`
    : '';
  return `Tu conçois une mise en situation d'entretien technique pour InterviewLab, une plateforme de préparation aux entretiens.

Profil : ${cell.profileName} (${cell.code}).
Domaine : ${cell.profileDescription}
Consignes du profil : ${cell.guidelines}

Objet demandé : UN scénario de type ARCHITECTURE, difficulté ${cell.difficulty}, catégorie technique unique « ${cell.category} », compétence « ${cell.skill} ».

Règles du scénario :
- Exactement ${ARCH_STEPS} étapes numérotées de 1 à ${ARCH_STEPS}, toutes de difficulté ${cell.difficulty} (une seule difficulté par scénario).
- Chaque étape est une question à choix unique avec exactement 4 options, dont exactement une correcte. Les 3 mauvaises options sont des erreurs crédibles qu'un candidat junior choisirait réellement : même ton, même niveau de précision et longueur comparable à la bonne réponse.
- Chaque option fait entre 70 et 180 caractères (vise 90 à 150). Les 3 mauvaises options ne doivent pas être des variantes évidentes de la même erreur.
- N'emploie dans aucune option les mots suivants : tout, tous, toute, toutes, jamais, toujours, systématiquement, uniquement, aucun, aucune, désactiver, supprimer, ignorer, bloquer. Aucune option absurde ou hors sujet.
- La bonne réponse n'est pas la plus longue dans plus de ${ARCH_LONGEST_MAX_STEPS} étapes sur ${ARCH_STEPS} : dans au moins 3 étapes, au moins une mauvaise option doit être strictement plus longue que la bonne. Fais varier la position de la bonne réponse : utilise les positions 1, 2, 3 et 4 sur les ${ARCH_STEPS} étapes.
- Chaque étape porte un contexte de 2 à 3 phrases (400 caractères maximum), une question explicite, une explication factuelle de 350 caractères maximum, un repère concret (revealedInformation) et un compromis assumé (tradeoff) : ces deux champs sont obligatoires et font 300 caractères maximum.
- Les étapes racontent une seule histoire cohérente : la décision de l'étape N prépare l'étape N+1.
- Description du scénario : 2 à 3 phrases, 80 à 600 caractères, qui présentent le contexte, l'enjeu et le risque sans répéter le titre mot pour mot.
- Titre : commence exactement par « ${cell.profileName} — », reste unique et traite un thème différent de tous ceux déjà listés ci-dessous.
- ${avoid}
- Rédige en français, ton professionnel, sans emoji, sans code, sans commande à réciter, sans détail propre à un fournisseur ou à une version.
- N'utilise jamais les formules « toutes les réponses », « aucune des réponses », « toutes ces réponses ».

Exemple de forme attendue pour une étape (ne pas recopier, adapter au domaine) :
- « Vérifier la métrique de latence sur la fenêtre concernée avant de modifier le seuil d'alerte. » (faux, 90 caractères)
- « Modifier directement le seuil d'alerte puis relancer le service pour valider le correctif. » (faux, 89 caractères)
- « Comparer les journaux des deux versions sur la même fenêtre avant de décider du retour arrière. » (vrai, 96 caractères)
- « Attendre le prochain cycle de supervision sans toucher au seuil ni aux journaux. » (faux, 77 caractères)
Les quatre options ci-dessus ont une longueur comparable, ne contiennent aucun mot interdit, et la bonne réponse n'est pas la plus longue. Avant de répondre, vérifie chaque option sur ces trois points.
${repair}
Format JSON exact, sans aucun autre champ, sans externalId, sans profiles :
{"scenario":{"title":"${cell.profileName} — ...","description":"..."},"steps":[{"stepOrder":1,"title":"...","context":"...","question":"...","explanation":"...","revealedInformation":"...","tradeoff":"...","options":[{"content":"...","correct":true},{"content":"...","correct":false},{"content":"...","correct":false},{"content":"...","correct":false}]}]}

Réponds uniquement avec le JSON, sans markdown ni texte autour.`;
}

function normalizeArchitectureScenario(raw, cell, usedTitles, cellTitles) {
  if (!raw || typeof raw !== 'object') throw archRejection('format', 'JSON absent');
  const node = raw.scenario && typeof raw.scenario === 'object' ? raw.scenario : {};
  let baseTitle = clip(node.title ?? raw.scenarioTitle ?? raw.title, 180);
  const description = clip(node.description ?? raw.scenarioDescription ?? raw.description, 600);
  if (!baseTitle || baseTitle.length < 10) throw archRejection('format', 'titre absent');
  if (description.length < 80) throw archRejection('description', 'moins de 80 caractères');
  const sentences = sentenceCount(description);
  if (sentences < 2 || sentences > 3) {
    throw archRejection('description', `${sentences} phrase(s) au lieu de 2 à 3`);
  }
  const prefix = `${cell.profileName} — `;
  if (!normalizeText(baseTitle).startsWith(normalizeText(prefix))) {
    baseTitle = clip(`${prefix}${baseTitle}`, 180);
  }
  if (titleTaken(baseTitle, usedTitles)) throw archRejection('titre', 'titre déjà utilisé');
  if ([...cellTitles].some((existing) => similarTitle(baseTitle, existing))) {
    throw archRejection('titre', 'thème trop proche d\'un scénario existant');
  }
  const rawSteps = Array.isArray(raw.steps)
    ? raw.steps
    : (Array.isArray(raw.questions) ? raw.questions : []);
  if (rawSteps.length !== ARCH_STEPS) {
    throw archRejection('format', `${rawSteps.length} étape(s) au lieu de ${ARCH_STEPS}`);
  }
  const sorted = [...rawSteps].sort((left, right) =>
    Number(left?.stepOrder ?? 0) - Number(right?.stepOrder ?? 0));
  if (sorted.some((step, index) => Number(step?.stepOrder ?? index + 1) !== index + 1)) {
    throw archRejection('format', 'stepOrder non séquentiels');
  }
  const steps = [];
  for (const step of sorted) {
    const title = clip(step?.title, 120);
    const context = clip(step?.context, 1000);
    const question = clip(step?.question, 400);
    const explanation = clip(step?.explanation, 900);
    const revealedInformation = clip(step?.revealedInformation, 400);
    const tradeoff = clip(step?.tradeoff, 400);
    if (!title || title.length < 5) throw archRejection('format', 'titre d\'étape absent');
    if (!context || context.length < 60 || !question || question.length < 15) {
      throw archRejection('format', 'contexte ou question trop court');
    }
    if (!explanation || explanation.length < 40) throw archRejection('format', 'explication trop courte');
    if (!revealedInformation || revealedInformation.length < 15) {
      throw archRejection('format', 'repère manquant');
    }
    if (!tradeoff || tradeoff.length < 15) throw archRejection('format', 'compromis manquant');
    const options = Array.isArray(step?.options) ? step.options : [];
    if (options.length !== 4) throw archRejection('format', '4 options attendues');
    const cleaned = options.map((option) => ({
      content: clip(typeof option === 'string' ? option : option?.content, 260),
      correct: Boolean(typeof option === 'object' && option?.correct),
    }));
    if (cleaned.some((option) => option.content.length < 5)) {
      throw archRejection('format', 'option vide');
    }
    if (new Set(cleaned.map((option) => normalizeText(option.content))).size !== 4) {
      throw archRejection('format', 'options dupliquées');
    }
    if (cleaned.filter((option) => option.correct).length !== 1) {
      throw archRejection('format', 'une seule option correcte attendue');
    }
    const blob = normalizeText(`${context} ${question} ${explanation}`);
    if (BANNED.some((phrase) => blob.includes(normalizeText(phrase)))) {
      throw archRejection('format', 'formule interdite');
    }
    if (cleaned.some((option) => BANNED.some((phrase) =>
      normalizeText(option.content).includes(normalizeText(phrase))))) {
      throw archRejection('format', 'formule interdite dans une option');
    }
    steps.push({
      title,
      context,
      question,
      explanation,
      revealedInformation,
      tradeoff,
      options: cleaned,
      correctIndex: cleaned.findIndex((option) => option.correct),
    });
  }
  const quality = architectureQuality(steps);
  if (quality.longestTotal > ARCH_LONGEST_MAX_STEPS) {
    throw archRejection('longueur', `bonne réponse la plus longue sur ${quality.longestTotal}/${ARCH_STEPS} étapes`);
  }
  if (quality.problems.length > 0) {
    throw archRejection('options', [...new Set(quality.problems)].slice(0, 3).join(' ; '));
  }
  if (quality.positions < 2) {
    throw archRejection('positions', `${quality.positions} position(s) distincte(s) sur ${ARCH_STEPS}`);
  }
  return {
    title: makeUniqueTitle(baseTitle, usedTitles),
    description,
    steps,
    quality,
  };
}

async function verifyArchitectureScenario(scenario, cell, state, generatorProvider) {
  if (!VERIFY) return true;
  const proxy = scenario.steps.map((step) => ({
    question: step.question,
    options: step.options.map((option) => ({ content: option.content })),
    correctIndex: step.correctIndex,
    explanation: step.explanation,
  }));
  const verdicts = await verifyBatch(proxy, cell, state, generatorProvider);
  return verdicts.every((verdict) => verdict.ok);
}

function toImportedArchitecture(cell, scenario, runSeed, index) {
  return scenario.steps.map((step, stepIndex) => ({
    externalId: `p42-${cell.code.toLowerCase()}-${cell.difficulty.toLowerCase()}-${runSeed}-${String(index + 1).padStart(3, '0')}-${stepIndex + 1}`,
    title: step.title,
    type: ARCH,
    difficulty: cell.difficulty,
    selectionType: 'SINGLE_CHOICE',
    context: step.context,
    question: step.question,
    codeSnippet: null,
    codeLanguage: null,
    explanation: step.explanation,
    revealedInformation: step.revealedInformation,
    tradeoff: step.tradeoff,
    estimatedTimeSeconds: 90,
    points: 10,
    categories: [cell.category],
    skills: [cell.skill],
    profiles: [cell.code],
    scenario: scenario.title,
    scenarioDescription: scenario.description,
    stepOrder: stepIndex + 1,
    options: step.options.map((option, optionIndex) => ({
      content: option.content,
      correct: option.correct,
      severity: null,
      explanation: null,
      displayOrder: optionIndex + 1,
    })),
  }));
}

async function generateArchitectureScenario(token, cell, state, usedTitles, cellTitles, runSeed, index, feedback = null) {
  const prompt = buildArchitecturePrompt(cell, [...cellTitles], feedback);
  const preference = 'gemini';
  const generated = await callWithFallback(preference, prompt, 6000, state);
  let parsed;
  try {
    parsed = parseJson(generated.text);
  } catch {
    throw archRejection('format', 'JSON illisible');
  }
  let scenario;
  try {
    scenario = normalizeArchitectureScenario(parsed, cell, usedTitles, cellTitles);
  } catch (error) {
    error.previous = parsed;
    throw error;
  }
  if (!(await verifyArchitectureScenario(scenario, cell, state, generated.provider))) {
    const error = archRejection('relecture', 'scénario refusé par le vérificateur');
    error.previous = parsed;
    throw error;
  }
  const questions = toImportedArchitecture(cell, scenario, runSeed, index);
  const dry = await importQuestions(token, questions, true);
  if ((dry?.errors ?? []).length > 0 || (dry?.duplicates ?? []).length > 0) {
    const existing = (await architectureScenarios(token, cell.code, cell.difficulty)).size;
    if (existing > index) {
      usedTitles.add(scenario.title);
      cellTitles.add(scenario.title);
      questionsCache.delete(cell.code);
      return {
        title: scenario.title,
        description: scenario.description,
        steps: ARCH_STEPS,
        provider: generated.provider,
        longestTotal: scenario.quality.longestTotal,
        positions: scenario.quality.positions,
        recovered: true,
      };
    }
    const problem = (dry.errors ?? [])[0] ?? (dry.duplicates ?? [])[0];
    throw archRejection('serveur', JSON.stringify(problem).slice(0, 200));
  }
  const real = await importQuestions(token, questions, false);
  const created = real?.executed?.created ?? 0;
  if (created !== ARCH_STEPS) {
    const existing = (await architectureScenarios(token, cell.code, cell.difficulty)).size;
    if (existing > index) {
      usedTitles.add(scenario.title);
      cellTitles.add(scenario.title);
      questionsCache.delete(cell.code);
      return {
        title: scenario.title,
        description: scenario.description,
        steps: ARCH_STEPS,
        provider: generated.provider,
        longestTotal: scenario.quality.longestTotal,
        positions: scenario.quality.positions,
        recovered: true,
      };
    }
    throw archRejection('serveur', `${created}/${ARCH_STEPS} étape(s) créée(s)`);
  }
  usedTitles.add(scenario.title);
  cellTitles.add(scenario.title);
  questionsCache.delete(cell.code);
  return {
    title: scenario.title,
    description: scenario.description,
    steps: created,
    provider: generated.provider,
    longestTotal: scenario.quality.longestTotal,
    positions: scenario.quality.positions,
    externalIds: questions.map((question) => question.externalId),
  };
}

async function architectureScenarios(token, code, difficulty) {
  const questions = await profileQuestions(token, code);
  const scenarios = new Map();
  for (const question of questions) {
    if (question.type !== ARCH || question.difficulty !== difficulty) continue;
    if (!(question.profiles ?? []).includes(code)) continue;
    if (!question.scenario) continue;
    scenarios.set(question.scenario, (scenarios.get(question.scenario) ?? 0) + 1);
  }
  return scenarios;
}

async function loadScenarioTitles(token) {
  const titles = [];
  let page = 0;
  for (;;) {
    const { data } = await api(`/api/admin/scenarios?page=${page}&size=100`, { token });
    const content = data?.content ?? [];
    titles.push(...content.map((item) => item.title).filter(Boolean));
    if (data?.last || content.length === 0) break;
    page += 1;
  }
  return titles;
}

async function printArchitectureCheck(token, targets) {
  console.log(`\nScénarios ARCHITECTURE VALIDATED (cible ${ARCH_TARGET}/niveau/profil) :`);
  let missing = 0;
  for (const profile of targets) {
    for (const difficulty of ARCH_DIFFICULTIES) {
      const scenarios = await architectureScenarios(token, profile.code, difficulty);
      const gap = Math.max(0, ARCH_TARGET - scenarios.size);
      missing += gap;
      console.log(`  ${profile.code} ${difficulty} : ${scenarios.size}/${ARCH_TARGET} scénario(s), manque ${gap}`);
    }
  }
  console.log(`Total manquant : ${missing} scénario(s).`);
}

// ===== P4.5 : audit sémantique à deux modèles, réparation ciblée, lot prêt à transporter =====

function parseJsonFlexible(text) {
  const cleaned = String(text ?? '').replace(/```json/gi, '').replace(/```/g, '').trim();
  const candidates = [cleaned.indexOf('{'), cleaned.indexOf('[')].filter((index) => index >= 0);
  if (candidates.length === 0) throw new Error('JSON absent');
  const start = Math.min(...candidates);
  const opener = cleaned[start];
  const closer = opener === '[' ? ']' : '}';
  let depth = 0;
  let inString = false;
  let escaped = false;
  for (let index = start; index < cleaned.length; index += 1) {
    const char = cleaned[index];
    if (inString) {
      if (escaped) escaped = false;
      else if (char === '\\') escaped = true;
      else if (char === '"') inString = false;
      continue;
    }
    if (char === '"') {
      inString = true;
    } else if (char === opener) {
      depth += 1;
    } else if (char === closer) {
      depth -= 1;
      if (depth === 0) return JSON.parse(cleaned.slice(start, index + 1));
    }
  }
  throw new Error('JSON incomplet');
}

const auditCooldown = new Map();

async function auditGeminiCall(prompt, maxTokens = 3000) {
  for (let attempt = 1; attempt <= 8; attempt += 1) {
    const key = PROVIDER_KEYS.gemini[(attempt - 1) % PROVIDER_KEYS.gemini.length];
    const response = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${GEMINI_AUDIT_MODEL}:generateContent`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-goog-api-key': key },
      body: JSON.stringify({
        contents: [{ parts: [{ text: prompt }] }],
        generationConfig: { responseMimeType: 'application/json', temperature: 0.1, maxOutputTokens: maxTokens },
      }),
      signal: AbortSignal.timeout(120000),
    });
    const body = await response.text();
    if (response.status === 429 || response.status >= 500) {
      await sleep(response.status === 429 ? 15000 * attempt : 5000 * attempt);
      continue;
    }
    if (!response.ok) throw new Error(`Gemini HTTP ${response.status}`);
    const parsed = JSON.parse(body);
    const text = (parsed?.candidates?.[0]?.content?.parts ?? []).map((part) => part.text ?? '').join('');
    return parseJsonFlexible(text);
  }
  throw new Error('Gemini quota/échec persistant');
}

async function auditGroqCall(prompt) {
  for (let round = 0; round < 8; round += 1) {
    for (let keyIndex = 0; keyIndex < PROVIDER_KEYS.groq.length; keyIndex += 1) {
      const key = PROVIDER_KEYS.groq[keyIndex];
      const fingerprint = keyFingerprint(key);
      if ((auditCooldown.get(fingerprint) ?? 0) > Date.now()) continue;
      const response = await fetch('https://api.groq.com/openai/v1/chat/completions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${key}` },
        body: JSON.stringify({
          model: GROQ_AUDIT_MODEL,
          messages: [{ role: 'user', content: prompt }],
          response_format: { type: 'json_object' },
          temperature: 0.1,
          max_completion_tokens: 2200,
        }),
        signal: AbortSignal.timeout(120000),
      });
      const body = await response.text();
      if (response.status === 429) {
        const retryAfter = Number(response.headers.get('retry-after'));
        const pause = Number.isFinite(retryAfter) && retryAfter > 0 ? retryAfter * 1000 : 30000;
        auditCooldown.set(fingerprint, Date.now() + pause);
        console.log(`  groq 429 clé ${keyIndex + 1}/${PROVIDER_KEYS.groq.length} : pause ${Math.round(pause / 1000)} s, clé suivante`);
        continue;
      }
      if (response.status >= 500) {
        auditCooldown.set(fingerprint, Date.now() + 5000);
        continue;
      }
      if (!response.ok) throw new Error(`Groq HTTP ${response.status}`);
      const parsed = JSON.parse(body);
      return parseJsonFlexible(parsed?.choices?.[0]?.message?.content);
    }
    const waits = PROVIDER_KEYS.groq
      .map((key) => (auditCooldown.get(keyFingerprint(key)) ?? 0) - Date.now())
      .filter((wait) => wait > 0);
    if (waits.length === 0) break;
    await sleep(Math.min(Math.min(...waits), 30000));
  }
  throw new Error('Groq quota/échec persistant');
}

function architectureAuditPrompt(scenario) {
  const steps = scenario.steps.map((step) => {
    const options = [...step.options]
      .sort((left, right) => left.displayOrder - right.displayOrder)
      .map((option, index) => `${index}. ${option.content}`)
      .join('\n');
    return `Étape ${step.stepOrder} — ${step.title}\nContexte : ${step.context}\nQuestion : ${step.question}\nOptions :\n${options}\nRepère : ${step.revealedInformation}\nCompromis : ${step.tradeoff}`;
  }).join('\n\n');
  return `Tu es un professionnel reconnu du domaine ${scenario.code}, niveau ${scenario.difficulty}. Évalue chaque étape. Ne te fie ni à l'ordre ni à la longueur.\nPour chaque étape : choisis indépendamment l'unique option réellement correcte (correctIndex 0-3), puis évalue keyDefensible (seule réponse défendable), distractorsInvalid (les 3 autres vraiment fausses ou nettement inférieures), hintsCoherent (repère et compromis cohérents avec la question et la bonne réponse).\nScénario : ${scenario.title}\nDescription : ${scenario.description ?? ''}\n${steps}\nRéponds uniquement en JSON, sans markdown : {"steps":[{"stepOrder":1,"correctIndex":0,"keyDefensible":true,"distractorsInvalid":true,"hintsCoherent":true,"issues":""}]}`;
}

function validateAuditAnswers(data, scenario) {
  const raw = Array.isArray(data) ? data : (data?.steps ?? data?.answers ?? data?.resultats ?? data?.results);
  let list = Array.isArray(raw) ? raw : (raw && typeof raw === 'object' ? Object.values(raw) : []);
  if (list.length !== ARCH_STEPS) {
    const find = (value, depth = 0) => {
      if (depth > 4 || !value || typeof value !== 'object') return null;
      if (Array.isArray(value) && value.length === ARCH_STEPS) return value;
      for (const child of Object.values(value)) {
        const found = find(child, depth + 1);
        if (found) return found;
      }
      return null;
    };
    list = find(data) ?? list;
  }
  if (!Array.isArray(list) || list.length !== ARCH_STEPS) throw new Error(`audit ${Array.isArray(list) ? list.length : 0}/${ARCH_STEPS}`);
  const truthy = (value) => value === true || value === 'true' || value === 1 || value === 'oui';
  return scenario.steps.map((step, position) => {
    const answer = list.find((entry) => Number(entry?.stepOrder ?? entry?.step_order ?? entry?.step) === step.stepOrder) ?? list[position];
    const index = Number(answer?.correctIndex ?? answer?.correct_index ?? answer?.index ?? answer?.selectedIndex);
    if (!Number.isInteger(index) || index < 0 || index > 3) throw new Error(`index invalide étape ${step.stepOrder}`);
    return {
      stepOrder: step.stepOrder,
      correctIndex: index,
      keyDefensible: truthy(answer?.keyDefensible ?? answer?.key_defensible),
      distractorsInvalid: truthy(answer?.distractorsInvalid ?? answer?.distractors_invalid ?? answer?.distractorsFalse),
      hintsCoherent: truthy(answer?.hintsCoherent ?? answer?.hints_coherent),
      issues: String(answer?.issues ?? '').slice(0, 400),
    };
  });
}

async function auditScenarioDual(scenario) {
  for (let attempt = 1; attempt <= 3; attempt += 1) {
    try {
      const prompt = architectureAuditPrompt(scenario);
      const [gemini, groq] = await Promise.all([
        auditGeminiCall(prompt, 1800).then((data) => validateAuditAnswers(data, scenario)),
        auditGroqCall(prompt).then((data) => validateAuditAnswers(data, scenario)),
      ]);
      return { gemini, groq };
    } catch (error) {
      if (attempt === 3) throw new Error(`audit deux modèles impossible : ${error.message}`);
      await sleep(3000 * attempt);
    }
  }
  throw new Error('audit deux modèles impossible');
}

function storedIndexFor(step) {
  return [...step.options].sort((left, right) => left.displayOrder - right.displayOrder)
    .findIndex((option) => option.correct);
}

function isStepValidated(storedIndex, geminiVerdict, groqVerdict) {
  const confirms = (verdict) => verdict.correctIndex === storedIndex
    && verdict.keyDefensible && verdict.distractorsInvalid && verdict.hintsCoherent;
  return confirms(geminiVerdict) && confirms(groqVerdict);
}

function evaluateAuditedScenario(scenario, verdicts) {
  const steps = scenario.steps.map((step, position) => {
    const storedIndex = storedIndexFor(step);
    const gemini = verdicts.gemini[position];
    const groq = verdicts.groq[position];
    return {
      stepOrder: step.stepOrder,
      externalId: step.externalId,
      storedIndex,
      gemini,
      groq,
      ok: isStepValidated(storedIndex, gemini, groq),
    };
  });
  const disputed = steps.filter((step) => !step.ok);
  return { ok: disputed.length === 0, steps, disputed };
}

function architectureRewritePrompt(scenario, disputedSteps) {
  const steps = disputedSteps.map((step) => {
    const options = [...step.options]
      .sort((left, right) => left.displayOrder - right.displayOrder)
      .map((option, index) => `${index}. ${option.content}`)
      .join('\n');
    return `Étape ${step.stepOrder} — ${step.title}\nContexte (à conserver) : ${step.context}\nQuestion (à conserver) : ${step.question}\nOptions actuelles :\n${options}\nRepère actuel : ${step.revealedInformation}\nCompromis actuel : ${step.tradeoff}\nExplication actuelle : ${step.explanation}\nProblèmes relevés : ${step.auditIssues}`;
  }).join('\n\n');
  return `Tu répares uniquement les étapes signalées d'un scénario d'entretien. Conserve exactement le titre, l'ordre, le contexte, la question et la situation. Réécris les options, la clé, le repère, le compromis et l'explication pour lever les problèmes.\n\nRègles :\n- exactement 4 options, une seule correcte, trois erreurs crédibles qu'un junior choisirait réellement ;\n- longueurs et précisions comparables, pas d'option absurde ni absolutiste ;\n- repère et compromis cohérents avec la question et la nouvelle bonne réponse ;\n- explication factuelle qui justifie la clé et écarte les autres.\n\nScénario : ${scenario.title}\nDescription : ${scenario.description ?? ''}\n\n${steps}\n\nRéponds uniquement avec ce JSON, sans markdown :\n{"steps":[{"stepOrder":1,"options":[{"content":"...","correct":true},{"content":"...","correct":false},{"content":"...","correct":false},{"content":"...","correct":false}],"revealedInformation":"...","tradeoff":"...","explanation":"..."}]}`;
}

function validateRewriteAnswers(data, disputedSteps) {
  const raw = Array.isArray(data) ? data : (data?.steps ?? data?.etapes ?? data?.answers);
  let list = Array.isArray(raw) ? raw : (raw && typeof raw === 'object' ? Object.values(raw) : []);
  if (list.length !== disputedSteps.length) {
    const find = (value, depth = 0) => {
      if (depth > 4 || !value || typeof value !== 'object') return null;
      if (Array.isArray(value) && value.length === disputedSteps.length) return value;
      for (const child of Object.values(value)) {
        const found = find(child, depth + 1);
        if (found) return found;
      }
      return null;
    };
    list = find(data) ?? list;
  }
  if (list.length !== disputedSteps.length) throw new Error(`réécriture ${list.length}/${disputedSteps.length}`);
  return disputedSteps.map((step, position) => {
    const node = list.find((entry) => Number(entry?.stepOrder) === step.stepOrder) ?? list[position];
    const options = Array.isArray(node?.options) ? node.options : [];
    if (options.length !== 4) throw new Error(`étape ${step.stepOrder} : 4 options attendues`);
    const cleaned = options.map((option) => ({
      content: String(option?.content ?? '').trim().slice(0, 260),
      correct: option?.correct === true,
    }));
    if (cleaned.some((option) => option.content.length < 20)) throw new Error(`étape ${step.stepOrder} : option trop courte`);
    if (new Set(cleaned.map((option) => option.content.trim().replace(/\s+/g, ' ').toLowerCase())).size !== 4) {
      throw new Error(`étape ${step.stepOrder} : options dupliquées`);
    }
    if (cleaned.filter((option) => option.correct).length !== 1) throw new Error(`étape ${step.stepOrder} : clé unique attendue`);
    const revealedInformation = String(node?.revealedInformation ?? '').trim().slice(0, 400);
    const tradeoff = String(node?.tradeoff ?? '').trim().slice(0, 400);
    const explanation = String(node?.explanation ?? '').trim().slice(0, 900);
    if (!revealedInformation || !tradeoff || !explanation) throw new Error(`étape ${step.stepOrder} : champs manquants`);
    return { stepOrder: step.stepOrder, options: cleaned, revealedInformation, tradeoff, explanation };
  });
}

const rewriteNormalize = (value) => String(value ?? '').trim().replace(/\s+/g, ' ').toLowerCase();

function rewriteContentHash(scenario, step, options) {
  const sorted = [...options].sort((left, right) => {
    const a = rewriteNormalize(left.content);
    const b = rewriteNormalize(right.content);
    if (a < b) return -1;
    if (a > b) return 1;
    return Number(left.correct) - Number(right.correct);
  });
  const optionsPayload = sorted.map((option) => `${rewriteNormalize(option.content)}|${option.correct ? 'true' : 'false'}`).join('|');
  const payload = [
    'ARCHITECTURE',
    step.context,
    step.question,
    step.codeSnippet,
    optionsPayload,
    scenario.title,
  ].map(rewriteNormalize).join('|');
  return createHash('sha256').update(payload, 'utf8').digest('hex');
}

function dollarQuote(value) {
  let tag = `$p45_${Math.random().toString(36).slice(2, 10)}$`;
  while (String(value).includes(tag)) tag = `$p45_${Math.random().toString(36).slice(2, 10)}$`;
  return `${tag}${value}${tag}`;
}

function applyLocalRewrite(scenario, step, rewrite) {
  if (!IS_LOCAL) throw new Error('réécriture ciblée autorisée en local uniquement');
  const hash = rewriteContentHash(scenario, step, rewrite.options);
  const lines = ['BEGIN;'];
  lines.push(`UPDATE challenges SET explanation = ${dollarQuote(rewrite.explanation)}, revealed_information = ${dollarQuote(rewrite.revealedInformation)}, tradeoff = ${dollarQuote(rewrite.tradeoff)}, content_hash = '${hash}' WHERE external_id = ${dollarQuote(step.externalId)};`);
  rewrite.options.forEach((option, index) => {
    lines.push(`UPDATE challenge_options SET content = ${dollarQuote(option.content)}, is_correct = ${option.correct} WHERE challenge_id = (SELECT id FROM challenges WHERE external_id = ${dollarQuote(step.externalId)}) AND display_order = ${index + 1};`);
  });
  lines.push('COMMIT;');
  execFileSync('docker', [
    'exec', '-i', 'dev-interview-postgres', 'psql', '-U', 'postgres', '-d', 'dev_interview_db',
    '-v', 'ON_ERROR_STOP=1', '-f', '-',
  ], { input: lines.join('\n'), stdio: ['pipe', 'pipe', 'pipe'] });
  return hash;
}

async function scenarioFromExport(token, code, difficulty, title) {
  questionsCache.delete(code);
  const questions = await profileQuestions(token, code);
  const steps = questions
    .filter((question) => question.type === ARCH && question.difficulty === difficulty
      && question.scenario === title && (question.profiles ?? []).includes(code))
    .sort((left, right) => Number(left.stepOrder ?? 0) - Number(right.stepOrder ?? 0));
  if (steps.length !== ARCH_STEPS) throw new Error(`export ${steps.length}/${ARCH_STEPS} pour « ${title} »`);
  return {
    code,
    difficulty,
    title,
    description: steps[0].scenarioDescription,
    steps,
  };
}

function recordExcludedScenario(record) {
  let document = { scenarios: [] };
  if (existsSync(EXCLUDED_FILE)) {
    try {
      document = JSON.parse(readFileSync(EXCLUDED_FILE, 'utf8'));
    } catch {
      document = { scenarios: [] };
    }
  }
  document.scenarios = Array.isArray(document.scenarios) ? document.scenarios : [];
  const found = document.scenarios.some((item) => item.title === record.title
    && item.profile === record.profile && item.difficulty === record.difficulty);
  if (!found) document.scenarios.push(record);
  writeFileSync(EXCLUDED_FILE, JSON.stringify(document, null, 2));
}

async function auditAndRepairScenario(token, state, record) {
  let scenario = await scenarioFromExport(token, record.profile, record.difficulty, record.title);
  let verdicts = await auditScenarioDual(scenario);
  let evaluated = evaluateAuditedScenario(scenario, verdicts);
  let attempts = record.attempts ?? 0;
  const repairedSteps = Array.isArray(record.repairedSteps) ? [...record.repairedSteps] : [];
  while (!evaluated.ok && attempts < 2) {
    const disputedSteps = evaluated.disputed.map((item) => {
      const position = scenario.steps.findIndex((step) => step.stepOrder === item.stepOrder);
      const step = scenario.steps[position];
      return {
        ...step,
        auditIssues: `Gemini: ${verdicts.gemini[position].issues || 'désaccord'} | Groq: ${verdicts.groq[position].issues || 'désaccord'}`,
      };
    });
    console.log(`  audit ${record.profile} ${record.difficulty} — « ${record.title} » : réparation ${attempts + 1}/2 sur ${disputedSteps.length} étape(s)`);
    const rewrite = validateRewriteAnswers(
      await auditGeminiCall(architectureRewritePrompt(scenario, disputedSteps), 5000),
      disputedSteps,
    );
    for (const item of rewrite) {
      const step = scenario.steps.find((candidate) => candidate.stepOrder === item.stepOrder);
      applyLocalRewrite(scenario, step, item);
      repairedSteps.push({ stepOrder: item.stepOrder, attempt: attempts + 1 });
    }
    attempts += 1;
    record.attempts = attempts;
    record.repairedSteps = repairedSteps;
    saveState(state);
    await sleep(500);
    scenario = await scenarioFromExport(token, record.profile, record.difficulty, record.title);
    verdicts = await auditScenarioDual(scenario);
    evaluated = evaluateAuditedScenario(scenario, verdicts);
  }
  return { ok: evaluated.ok, scenario, verdicts, evaluated, attempts, repairedSteps };
}

function writeReadyManifest(state) {
  const scenarios = Array.isArray(state.p45Ready) ? state.p45Ready : [];
  const manifest = {
    version: 1,
    generatedAt: new Date().toISOString(),
    api: API,
    type: ARCH,
    profiles: [...new Set(scenarios.map((scenario) => scenario.profile))],
    scenarios,
    totals: {
      scenarios: scenarios.length,
      steps: scenarios.reduce((sum, scenario) => sum + Number(scenario.steps ?? 0), 0),
    },
  };
  writeFileSync(READY_FILE, JSON.stringify(manifest, null, 2));
  return manifest;
}

async function processPendingArchitectureAudits(token, state, targets) {
  state.p45Ready = Array.isArray(state.p45Ready) ? state.p45Ready : [];
  const summary = {
    audited: 0,
    repairedScenarios: 0,
    repairedSteps: 0,
    ready: 0,
    excluded: [],
    readyFile: READY_FILE,
  };
  for (const profile of targets) {
    for (const difficulty of ARCH_DIFFICULTIES) {
      const key = `${profile.code}#${difficulty}`;
      const cellState = state.arch?.[key];
      const pending = [...(cellState?.pendingAudit ?? [])];
      if (!cellState || pending.length === 0) continue;
      for (const record of pending) {
        const outcome = await auditAndRepairScenario(token, state, record);
        summary.audited += 1;
        if (outcome.repairedSteps.length > 0) {
          summary.repairedScenarios += 1;
          summary.repairedSteps += outcome.repairedSteps.length;
        }
        if (outcome.ok) {
          summary.ready += 1;
          const entry = {
            profile: record.profile,
            difficulty: record.difficulty,
            title: outcome.scenario.title,
            description: outcome.scenario.description,
            externalIds: outcome.scenario.steps.map((step) => step.externalId),
            steps: outcome.scenario.steps.length,
            attempts: outcome.attempts,
            repairedSteps: outcome.repairedSteps,
            audits: {
              gemini: { model: GEMINI_AUDIT_MODEL, verdicts: outcome.verdicts.gemini },
              groq: { model: GROQ_AUDIT_MODEL, verdicts: outcome.verdicts.groq },
            },
            auditedAt: new Date().toISOString(),
          };
          const index = state.p45Ready.findIndex((item) => item.title === entry.title
            && item.profile === entry.profile && item.difficulty === entry.difficulty);
          if (index >= 0) state.p45Ready[index] = entry;
          else state.p45Ready.push(entry);
          console.log(`  ✓ audité par 2 modèles — « ${outcome.scenario.title} » prêt à transporter (${outcome.attempts} réparation(s)).`);
        } else {
          const excluded = {
            title: outcome.scenario.title,
            profile: record.profile,
            difficulty: record.difficulty,
            reason: 'étape(s) encore litigieuse(s) après 2 tentatives',
            attempts: outcome.attempts,
            disputedSteps: outcome.evaluated.disputed.map((item) => ({
              stepOrder: item.stepOrder,
              storedIndex: item.storedIndex,
              gemini: item.gemini,
              groq: item.groq,
            })),
          };
          summary.excluded.push(excluded);
          recordExcludedScenario(excluded);
          console.log(`  ✗ à relire — « ${outcome.scenario.title} » (non marqué prêt).`);
        }
        cellState.pendingAudit = (cellState.pendingAudit ?? []).filter((item) => item.title !== record.title);
        cellState.auditedAt = new Date().toISOString();
        saveState(state);
      }
    }
  }
  writeReadyManifest(state);
  return summary;
}

async function architectureAudit(token, state, targets, stats, reason, developerId) {
  const rows = [];
  let duplicateTitles = 0;
  const allLongest = [];
  for (const profile of targets) {
    for (const difficulty of ARCH_DIFFICULTIES) {
      const scenarios = await architectureScenarios(token, profile.code, difficulty);
      const cellState = state.arch?.[`${profile.code}#${difficulty}`] ?? {};
      const rejections = cellState.rejections ?? {};
      const rejected = Object.values(rejections).reduce((sum, value) => sum + value, 0);
      const attempts = cellState.attempts ?? 0;
      const longestTotals = cellState.longestTotals ?? [];
      allLongest.push(...longestTotals);
      const titles = [...scenarios.keys()];
      const uniqueTitles = new Set(titles.map(titleKey)).size;
      duplicateTitles += titles.length - uniqueTitles;
      rows.push({
        profile: profile.code,
        difficulty,
        scenarios: scenarios.size,
        steps: [...scenarios.values()].reduce((sum, count) => sum + count, 0),
        attempts,
        rejected,
        rejectionRate: attempts > 0 ? rejected / attempts : 0,
        rejections,
        longestMax: longestTotals.length > 0 ? Math.max(...longestTotals) : 0,
        longestStepsTotal: longestTotals.reduce((sum, value) => sum + value, 0),
        duplicateTitles: titles.length - uniqueTitles,
        target: ARCH_TARGET,
        ok: scenarios.size >= ARCH_TARGET,
      });
    }
  }
  let current = null;
  if (GUARD_DEVELOPER) current = await fingerprint(token, developerId);
  const developerUnchanged = GUARD_DEVELOPER
    ? current.hash === state.fingerprints.developerBefore.hash
    : null;
  const totalScenarios = rows.reduce((sum, row) => sum + row.scenarios, 0);
  const totalAttempts = rows.reduce((sum, row) => sum + row.attempts, 0);
  const totalRejected = rows.reduce((sum, row) => sum + row.rejected, 0);
  const longestDistribution = [0, 1, 2].map((value) => ({
    steps: value,
    count: allLongest.filter((entry) => entry === value).length,
  }));
  const report = {
    generatedAt: new Date().toISOString(),
    api: API,
    type: ARCH,
    mode: reason,
    targetPerLevel: ARCH_TARGET,
    difficulties: ARCH_DIFFICULTIES,
    rows,
    failures: stats.failures,
    generated: stats.scenarios,
    p45: stats.p45 ?? null,
    totals: {
      scenarios: totalScenarios,
      steps: rows.reduce((sum, row) => sum + row.steps, 0),
      attempts: totalAttempts,
      rejected: totalRejected,
      rejectionRate: totalAttempts > 0 ? totalRejected / totalAttempts : 0,
      uniqueTitles: totalScenarios - duplicateTitles,
      duplicateTitles,
      cellsOk: rows.filter((row) => row.ok).length,
      cells: rows.length,
    },
    lengthControl: {
      threshold: ARCH_LONGEST_MAX_STEPS,
      maxSteps: allLongest.length > 0 ? Math.max(...allLongest) : 0,
      distribution: longestDistribution,
      scenariosAtThreeOrMore: allLongest.filter((value) => value > ARCH_LONGEST_MAX_STEPS).length,
    },
    audit: {
      developerFingerprintBefore: state.fingerprints.developerBefore ?? null,
      developerFingerprintAfter: current,
      developerUnchanged,
    },
  };
  writeFileSync(REPORT_JSON, JSON.stringify(report, null, 2));
  const percent = (value) => `${(value * 100).toFixed(1)} %`;
  const lines = [
    '# P4.3 — Mises en situation par profil (rapport)',
    '',
    `Généré le ${report.generatedAt}. API : ${report.api}. Cible : ${ARCH_TARGET} scénario(s) de ${ARCH_STEPS} étapes par niveau et par profil.`,
    '',
    '| Profil | Niveau | Scénarios | Étapes | Tentatives | Rejets | Taux de rejet | Correcte la plus longue (max) | Titres en double | Cible | OK |',
    '|---|---|---|---|---|---|---|---|---|---|---|',
    ...rows.map((row) => `| ${row.profile} | ${row.difficulty} | ${row.scenarios} | ${row.steps} | ${row.attempts} | ${row.rejected} | ${percent(row.rejectionRate)} | ${row.longestMax}/${ARCH_STEPS} | ${row.duplicateTitles} | ${row.target} | ${row.ok ? 'oui' : 'non'} |`),
    '',
    `Total : ${report.totals.scenarios} scénario(s), ${report.totals.steps} étape(s), ${report.totals.cellsOk}/${report.totals.cells} cellules au seuil.`,
    `Rejets : ${report.totals.rejected}/${report.totals.attempts} tentative(s), soit ${percent(report.totals.rejectionRate)}.`,
    `Contrôle de longueur : ${report.lengthControl.scenariosAtThreeOrMore} scénario(s) accepté(s) avec la bonne réponse la plus longue sur plus de ${ARCH_LONGEST_MAX_STEPS} étapes (attendu : 0) ; maximum observé ${report.lengthControl.maxSteps}/${ARCH_STEPS} ; répartition ${longestDistribution.map((entry) => `${entry.steps} étape(s) : ${entry.count}`).join(', ')}.`,
    `Doublons de titre : ${duplicateTitles} (attendu : 0).`,
    stats.p45
      ? `P4.5 : ${stats.p45.ready} scénario(s) audité(s) par 2 modèles et prêt(s) à transporter (${stats.p45.repairedSteps} étape(s) réécrite(s), ${stats.p45.excluded.length} exclu(s)) — manifeste ${stats.p45.readyFile}.`
      : 'P4.5 : aucun scénario en attente d\'audit.',
    `DEVELOPER inchangé : ${developerUnchanged === null ? 'non vérifié' : developerUnchanged ? 'oui' : 'non'}.`,
    stats.failures.length > 0 ? `Échecs : ${stats.failures.join(', ')}.` : 'Aucun échec.',
    '',
  ];
  writeFileSync(REPORT_MD, lines.join('\n'));
  return report;
}

async function mainArchitecture() {
  requireAdmin();
  if (TARGET_CODES.includes('DEVELOPER')) halt('DEVELOPER figure dans les profils visés.');
  const perCellRaw = argOf('per-cell');
  if (perCellRaw && !(Number.isInteger(PER_CELL_ARG) && PER_CELL_ARG > 0)) {
    halt('--per-cell doit être un entier positif (nombre de scénarios par profil et par niveau).');
  }
  if (ARCH_TARGET < 1 || ARCH_TARGET > 50) {
    halt('--per-cell/--target doit être compris entre 1 et 50 scénarios par niveau et par profil.');
  }
  const token = await login();
  const profiles = await loadProfiles(token);
  const targets = [];
  for (const code of TARGET_CODES) {
    const profile = profiles.find((item) => item.code === code);
    if (!profile) {
      if (EXPLICIT_TARGETS) throw new Error(`Profil introuvable : ${code}`);
      console.log(`  profil ${code} absent de ${API} : ignoré (cible par défaut).`);
      continue;
    }
    const allowed = profile.allowedTypes ?? [];
    if (allowed.length > 0 && !allowed.includes(ARCH)) {
      throw new Error(`${code} : ARCHITECTURE absent de allowedTypes (migration V48 non appliquée ?).`);
    }
    targets.push(profile);
  }
  if (targets.length === 0) halt('aucun profil cible.');
  if (process.argv.includes('--check')) {
    await printArchitectureCheck(token, targets);
    return;
  }
  requireKeys();
  if (PROVIDER_KEYS.groq.length === 0 || PROVIDER_KEYS.gemini.length === 0) {
    halt('P4.5 : audit à deux modèles requis (GROQ_API_KEY... et GEMINI_API_KEY).');
  }
  const allSkills = await loadSkills();
  const skillNames = new Set(allSkills.map((skill) => skill.name));
  const skillFor = (code) => {
    const mapped = (SKILLS_BY_PROFILE[code] ?? ['Communication'])
      .filter((name) => skillNames.has(name));
    return mapped[0] ?? allSkills[0]?.name ?? 'Communication';
  };
  const state = loadState();
  state.arch = state.arch ?? {};
  const developerId = profiles.find((profile) => profile.code === 'DEVELOPER')?.id;
  if (!developerId) throw new Error('Profil DEVELOPER introuvable.');
  if (GUARD_DEVELOPER) {
    state.fingerprints.developerBefore ??= await fingerprint(token, developerId);
    saveState(state);
  }
  if (usableProviders(state).length === 0) {
    console.log('Tous les fournisseurs sont épuisés pour la journée.');
    await printArchitectureCheck(token, targets);
    return;
  }
  const usedTitles = new Set(await loadScenarioTitles(token));
  const runSeed = Date.now().toString(36);
  const stats = { failures: [], scenarios: [], attempts: 0, rejections: {} };
  const MAX_TRIES = 8;
  let aborted = null;
  console.log(`P4.3 ARCHITECTURE : ${targets.length} profil(s), ${ARCH_DIFFICULTIES.join(', ')}, cible ${ARCH_TARGET} scénario(s) de ${ARCH_STEPS} étapes par niveau.`);
  try {
    for (const profile of targets) {
      const positions = await loadPositions(token, profile.id);
      for (const difficulty of ARCH_DIFFICULTIES) {
        const categories = [...new Set(positions
          .filter((position) => position.difficulty === difficulty)
          .map((position) => position.category)
          .filter(Boolean))];
        if (categories.length === 0) {
          console.warn(`  ${profile.code} ${difficulty} : aucune catégorie de position, ignoré.`);
          continue;
        }
        const cellKey = `${profile.code}#${difficulty}`;
        const cellState = state.arch[cellKey] = {
          ...(state.arch[cellKey] ?? {}),
          target: ARCH_TARGET,
          rejections: state.arch[cellKey]?.rejections ?? {},
          longestTotals: state.arch[cellKey]?.longestTotals ?? [],
          attempts: state.arch[cellKey]?.attempts ?? 0,
        };
        const existing = await architectureScenarios(token, profile.code, difficulty);
        let count = existing.size;
        const cellTitles = new Set(existing.keys());
        cellState.count = count;
        console.log(`\n${profile.code} ${difficulty} : ${count}/${ARCH_TARGET} scénario(s), ${cellState.attempts} tentative(s) cumulée(s)`);
        while (count < ARCH_TARGET) {
          const category = categories[count % categories.length];
          const cell = {
            code: profile.code,
            profileName: profile.name,
            profileLabel: profile.name,
            profileDescription: profile.description ?? '',
            guidelines: architectureGuidelines(profile),
            difficulty,
            category,
            skill: skillFor(profile.code),
            index: count,
          };
          let created = null;
          let feedback = null;
          for (let attempt = 1; attempt <= MAX_TRIES && created === null; attempt += 1) {
            cellState.attempts += 1;
            stats.attempts += 1;
            try {
              created = await generateArchitectureScenario(
                token, cell, state, usedTitles, cellTitles, runSeed, count, feedback);
            } catch (error) {
              if (error?.exhausted || error?.minute) {
                saveState(state);
                throw error;
              }
              const reason = error?.rejection ?? 'reseau';
              cellState.rejections[reason] = (cellState.rejections[reason] ?? 0) + 1;
              stats.rejections[reason] = (stats.rejections[reason] ?? 0) + 1;
              if (error?.previous && ['options', 'longueur', 'positions', 'description', 'titre', 'format', 'relecture'].includes(reason)) {
                feedback = { problems: error.message, previous: error.previous };
              }
              console.error(`  ${profile.code} ${difficulty} rejet ${attempt}/${MAX_TRIES} [${reason}] : ${error.message}`);
            }
            saveState(state);
          }
          if (created === null) {
            stats.failures.push(cellKey);
            console.error(`  ${cellKey} : ${MAX_TRIES} rejets consécutifs, cellule laissée en l'état.`);
            break;
          }
          count += 1;
          cellState.count = count;
          cellState.longestTotals.push(created.longestTotal ?? 0);
          cellState.positions = cellState.positions ?? {};
          cellState.positions[created.positions ?? 0] = (cellState.positions[created.positions ?? 0] ?? 0) + 1;
          if (!created.recovered) {
            cellState.pendingAudit = Array.isArray(cellState.pendingAudit) ? cellState.pendingAudit : [];
            if (!cellState.pendingAudit.some((item) => item.title === created.title)) {
              cellState.pendingAudit.push({
                profile: profile.code,
                difficulty,
                title: created.title,
                createdAt: new Date().toISOString(),
                attempts: 0,
                repairedSteps: [],
              });
            }
            saveState(state);
          }
          stats.scenarios.push({
            profile: profile.code,
            difficulty,
            category,
            title: created.title,
            description: created.description,
            steps: created.steps,
            provider: created.provider,
            longestTotal: created.longestTotal,
            positions: created.positions,
            recovered: Boolean(created.recovered),
          });
          console.log(`  + « ${created.title} » (${created.steps} étapes, ${created.provider}, correcte la plus longue sur ${created.longestTotal}/5, ${created.positions} positions) — ${count}/${ARCH_TARGET}`);
        }
        cellState.count = count;
        cellState.target = ARCH_TARGET;
        cellState.updatedAt = new Date().toISOString();
        saveState(state);
      }
    }
  } catch (error) {
    if (!(error?.exhausted || error?.minute)) throw error;
    aborted = error.message;
    console.error(`\nARRET : ${error.message}. État sauvegardé ; relancer la même commande pour reprendre.`);
  }
  let p45 = { audited: 0, repairedScenarios: 0, repairedSteps: 0, ready: 0, excluded: [], readyFile: READY_FILE };
  if (!aborted) {
    try {
      p45 = await processPendingArchitectureAudits(token, state, targets);
    } catch (error) {
      saveState(state);
      aborted = `audit interrompu : ${error.message}`;
      console.error(`\nARRET : audit interrompu (${error.message}). État sauvegardé ; relancer la même commande pour reprendre.`);
    }
  }
  writeReadyManifest(state);
  stats.p45 = p45;
  const report = await architectureAudit(token, state, targets, stats, aborted ? 'quota' : 'run', developerId);
  console.log(`\nTerminé : ${report.totals.scenarios} scénario(s) VALIDATED, ${report.totals.cellsOk}/${report.totals.cells} cellules au seuil.`);
  console.log(`Rejets : ${report.totals.rejected}/${report.totals.attempts} (${(report.totals.rejectionRate * 100).toFixed(1)} %), doublons de titre : ${report.totals.duplicateTitles}.`);
  console.log(`P4.5 : ${p45.ready} scénario(s) prêt(s) à transporter, ${p45.excluded.length} exclu(s), manifeste ${READY_FILE}.`);
  console.log(`DEVELOPER inchangé : ${report.audit.developerUnchanged === null ? 'non vérifié' : report.audit.developerUnchanged ? 'oui' : 'non'}.`);
  if (aborted) console.log(`Reprise nécessaire : ${aborted}`);
}

async function main() {
  if (RUN_TYPE === 'ARCHITECTURE') {
    await mainArchitecture();
    return;
  }
  if (process.argv.includes('--check')) {
    await checkMode();
    return;
  }
  requireAdmin();
  const token = await login();
  const { profiles, cells } = await buildCells(token);
  if (TARGET_CODES.includes('DEVELOPER')) halt('DEVELOPER figure dans les profils visés.');
  if (process.argv.includes('--audit')) {
    const state = loadState();
    const report = await audit(token, state, cells, 'audit');
    console.log(`Audit : ${report.totals.questions} questions, ${report.totals.cellsOk}/${report.totals.cells} cellules au seuil.`);
    return;
  }
  requireKeys();
  mkdirSync(TMP_DIR, { recursive: true });
  const state = loadState();
  const developerId = profiles.find((profile) => profile.code === 'DEVELOPER')?.id;
  if (!developerId) throw new Error('Profil DEVELOPER introuvable.');
  if (GUARD_DEVELOPER) {
    state.fingerprints.developerBefore ??= await fingerprint(token, developerId);
    saveState(state);
  }
  const availableProviders = usableProviders(state);
  if (availableProviders.length === 0) {
    console.log('Tous les fournisseurs sont épuisés pour la journée.');
    await printSummary(token, cells);
    console.log('ARRET : reprise demain.');
    return;
  }
  const maskedKeys = (provider) => PROVIDER_KEYS[provider].map((key) => keyFingerprint(key).slice(0, 4)).join(' ');
  console.log(`Fournisseurs actifs : ${availableProviders.map((provider) => `${provider} (${PROVIDER_KEYS[provider].length} clé(s) : ${maskedKeys(provider)})`).join(', ')}`);
  const sidelined = PROVIDER_ORDER.filter((provider) => !providerUsable(state, provider));
  if (sidelined.length > 0) {
    console.log(`Écartés pour la journée (${todayKey()}) : ${sidelined.map((provider) => `${provider} (${PROVIDER_KEYS[provider].length} clé(s) : ${maskedKeys(provider)})`).join(', ')} — nouveau changement de clé ou reprise demain.`);
  }
  if (PROVIDER_KEYS.groq.length === 1) {
    console.log('Bouclage groq : renseigne GROQ_API_KEY_1 … GROQ_API_KEY_5 pour utiliser 5 clés en rotation.');
  }
  console.log('P3.16 : génération démarrée.');
  if (!TARGET_CODES.includes('DEVELOPER')) console.log('Garde-fou : DEVELOPER absent des cibles.');
  console.log(`Profils : ${TARGET_CODES.join(', ')} — cible ${TARGET_PER_CELL}/cellule — API ${API}.`);
  console.log(`Couverture : ${USE_COVERAGE ? 'oui (ordre par cellules les plus vides)' : 'non'} ; relecteur : ${VERIFY ? 'oui' : 'non'}.`);

  const pilot = cells.find((cell) => cell.code === PILOT.code && cell.position === PILOT.position);
  const ordered = USE_COVERAGE
    ? [...cells].sort((left, right) => left.coverage - right.coverage)
    : (pilot ? [pilot, ...cells.filter((cell) => cell !== pilot)] : [...cells]);
  if (USE_COVERAGE) {
    console.log('\nCouverture (API /api/admin/coverage), cellules les plus vides en premier :');
    for (const cell of ordered.slice(0, 12)) {
      console.log(`  ${cellKey(cell.code, cell.position)} « ${cell.category} » : ${cell.coverage}/${TARGET_PER_CELL}`);
    }
  }
  const coverageOf = (code) => cells
    .filter((cell) => cell.code === code)
    .reduce((sum, cell) => sum + cell.coverage, 0);
  const profileOrder = USE_COVERAGE
    ? [...TARGET_CODES].sort((left, right) => coverageOf(left) - coverageOf(right))
    : TARGET_CODES;

  const runOne = async (cell) => {
    const key = cellKey(cell.code, cell.position);
    const existing = state.cells[key]?.stats;
    const total = await countCellNow(token, cell);
    if (total >= TARGET_PER_CELL) {
      state.cells[key] = state.cells[key] ?? {};
      state.cells[key].stats = { ...(existing ?? {}), key, code: cell.code, position: cell.position, difficulty: cell.difficulty, category: cell.category, created: existing?.created ?? 0, status: 'done' };
      saveState(state);
      return { skipped: true, created: 0 };
    }
    console.log(`\n${key} ${cell.difficulty} « ${cell.category} » : ${total} -> ${TARGET_PER_CELL}`);
    const outcome = await runCell(token, cell, state);
    if (cell === pilot) {
      console.log('\nRAPPORT PILOTE');
      console.log(JSON.stringify(outcome.stats, null, 2));
    }
    return { skipped: false, created: outcome.stats.created ?? 0, stopped: outcome.stopped, cell };
  };

  for (const code of profileOrder) {
    const profileCells = ordered.filter((cell) => cell.code === code);
    let pass = 0;
    for (;;) {
      pass += 1;
      let createdThisPass = 0;
      for (const cell of profileCells) {
        let result;
        try {
          result = await runOne(cell);
        } catch (error) {
          if (error?.exhausted) {
            await printSummary(token, cells);
            const report = await audit(token, state, cells, 'fournisseurs épuisés');
            console.log(`\nARRET : tous les fournisseurs sont épuisés pour la journée. Reprise demain. ${report.totals.questions} questions VALIDATED.`);
            return;
          }
          throw error;
        }
        createdThisPass += result.created ?? 0;
        if (result.stopped) {
          await printSummary(token, cells);
          const report = await audit(token, state, cells, 'arrêt après 3 échecs consécutifs');
          console.log(`\nARRET : 3 échecs consécutifs sur ${cellKey(result.cell.code, result.cell.position)}. ${report.totals.questions} questions VALIDATED.`);
          return;
        }
      }
      const remaining = [];
      for (const cell of profileCells) {
        if (await countCellNow(token, cell) < TARGET_PER_CELL) remaining.push(cell);
      }
      if (remaining.length === 0) {
        console.log(`Profil ${code} complet (${profileCells.length}/${profileCells.length} cellules).`);
        break;
      }
      if (pass >= 3 || createdThisPass === 0) {
        await printSummary(token, cells);
        const report = await audit(token, state, cells, `profil ${code} incomplet`);
        console.log(`\nARRET : profil ${code} incomplet après ${pass} passes. ${report.totals.questions} questions VALIDATED.`);
        return;
      }
    }
  }
  await printSummary(token, cells);
  const report = await audit(token, state, cells, 'run');
  console.log(`\nTerminé : ${report.totals.questions} questions VALIDATED, ${report.totals.cellsOk}/${report.totals.cells} cellules au seuil.`);
  console.log(`DEVELOPER inchangé : ${report.audit.developerUnchanged === null ? 'non vérifié' : report.audit.developerUnchanged ? 'oui' : 'non'} ; profils visés : ${JSON.stringify(report.audit.targetProfiles)}.`);
}

main().catch((error) => {
  console.error(`ERREUR : ${error.message}`);
  process.exit(1);
});
