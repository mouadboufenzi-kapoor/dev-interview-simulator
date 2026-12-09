#!/usr/bin/env node
import { readFileSync, writeFileSync, existsSync, mkdirSync, renameSync } from 'node:fs';
import { createHash } from 'node:crypto';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const STATE_PATH = join(HERE, 'state.json');
const REPORT_JSON = join(HERE, 'report.json');
const REPORT_MD = join(HERE, 'report.md');
const TMP_DIR = join(HERE, 'tmp');

const API = process.env.P316_API ?? 'http://localhost:8080';
const ADMIN_USER = process.env.P316_ADMIN_USER ?? '';
const ADMIN_PASSWORD = process.env.P316_ADMIN_PASSWORD ?? '';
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
const PROVIDER_MODELS = { groq: 'openai/gpt-oss-120b', gemini: 'gemini-3.8-flash', openrouter: 'openrouter/free' };
const PROVIDER_ORDER = ['groq', 'gemini', 'openrouter'];

const TARGET_ARG = Number((process.argv.find((arg) => arg.startsWith('--target=')) ?? '').split('=')[1]);
const TARGET_PER_CELL = Number.isInteger(TARGET_ARG) && TARGET_ARG > 0 ? TARGET_ARG : 22;
const MAX_LETTER_RATIO = 0.4;
const BATCH_SIZE = 14;
const MAX_CALLS_PER_CELL = 8;
const MAX_CONSECUTIVE_FAILURES = 3;
const TARGET_CODES = ['AI_ENGINEER', 'DEVOPS_CLOUD', 'DATA_SCIENCE', 'CYBERSECURITY', 'IT_PROJECT_MANAGER'];
const INACTIVE_CODES = ['AI_ENGINEER', 'CYBERSECURITY', 'DATA_SCIENCE', 'IT_PROJECT_MANAGER'];
const PILOT = { code: 'AI_ENGINEER', position: 1 };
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
  if (missing.length > 0) {
    console.log(`Fournisseurs sans clé (non utilisés) : ${missing.join(', ')}`);
  }
}

function requireAdmin() {
  if (!ADMIN_USER || !ADMIN_PASSWORD) {
    halt('P316_ADMIN_USER et P316_ADMIN_PASSWORD doivent être exportées dans le terminal.');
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
    ? `\nNe reprends aucune de ces questions déjà présentes (sujets et angles différents) :\n${existingTitles.slice(0, 30).map((title) => `- ${title}`).join('\n')}\n`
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

async function buildCells(token) {
  const profiles = await loadProfiles(token);
  const skills = await loadSkills();
  const skillNames = new Set(skills.map((skill) => skill.name));
  const cells = [];
  for (const code of TARGET_CODES) {
    const profile = profiles.find((item) => item.code === code);
    if (!profile) throw new Error(`Profil introuvable : ${code}`);
    const positions = await loadPositions(token, profile.id);
    for (const position of positions) {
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

async function maxSequence(token, cell, prefix) {
  const snapshot = await refreshCounts(token, [cell.code]);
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
  const snapshot = await refreshCounts(token, [cell.code]);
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
    known.add(normalizeText(`${question.title} ${question.question}`));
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
  const titles = owned.map((question) => question.title).filter(Boolean);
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
  const finalSnapshot = await refreshCounts(token, [cell.code]);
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
  const snapshot = await refreshCounts(token, TARGET_CODES);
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
  const developerId = profiles.find((profile) => profile.code === 'DEVELOPER')?.id;
  if (!developerId) throw new Error('Profil DEVELOPER introuvable.');
  const current = await fingerprint(token, developerId);
  if (!state.fingerprints.developerBefore) state.fingerprints.developerBefore = current;
  const inactiveOk = INACTIVE_CODES.every((code) => profiles.find((profile) => profile.code === code)?.active === false);
  const devOk = current.hash === state.fingerprints.developerBefore.hash;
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
      developerFingerprintBefore: state.fingerprints.developerBefore,
      developerFingerprintAfter: current,
      developerUnchanged: devOk,
      inactiveProfilesUnchanged: inactiveOk,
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
    `Empreinte DEVELOPER inchangée : ${devOk ? 'oui' : 'non'} (${current.count} questions).`,
    `Profils CYBERSECURITY / DATA_SCIENCE / IT_PROJECT_MANAGER / AI_ENGINEER toujours inactifs : ${inactiveOk ? 'oui' : 'non'}.`,
    `Questions DEVOPS_CLOUD d'origine conservées : ${rows.filter((row) => row.profile === 'DEVOPS_CLOUD').every((row) => row.baselinePreserved !== false) ? 'oui' : 'non'}.`,
    '',
  ];
  writeFileSync(REPORT_MD, lines.join('\n'));
  return report;
}

async function countCellNow(token, cell) {
  const snapshot = await refreshCounts(token, [cell.code]);
  return snapshot.questions.filter((question) => {
    const owner = questionCell(question);
    return owner.profile === cell.code && owner.category === cell.category && owner.difficulty === cell.difficulty;
  }).length;
}

async function printSummary(token, cells) {
  const snapshot = await refreshCounts(token, TARGET_CODES);
  const complete = [];
  const inProgress = [];
  let missing = 0;
  for (const cell of cells) {
    const total = snapshot.questions.filter((question) => {
      const owner = questionCell(question);
      return owner.profile === cell.code && owner.category === cell.category && owner.difficulty === cell.difficulty;
    }).length;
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
  const snapshot = await refreshCounts(token, TARGET_CODES);
  console.log('Cellules et manques :');
  for (const cell of cells) {
    const matched = snapshot.questions.filter((question) => {
      const owner = questionCell(question);
      return owner.profile === cell.code && owner.category === cell.category && owner.difficulty === cell.difficulty;
    });
    const gap = Math.max(0, TARGET_PER_CELL - matched.length);
    console.log(`  ${cell.code} pos ${cell.position} ${cell.difficulty} « ${cell.category} » : ${matched.length} VALIDATED, manque ${gap}`);
  }
  console.log(`Profils inactifs : ${INACTIVE_CODES.map((code) => `${code}=${profiles.find((profile) => profile.code === code)?.active}`).join(' ')}`);
  console.log(`DEVELOPER présent dans les cibles : ${TARGET_CODES.includes('DEVELOPER')}`);
}

async function main() {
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
  state.fingerprints.developerBefore ??= await fingerprint(token, developerId);
  saveState(state);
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
  console.log(`Profils : ${TARGET_CODES.join(', ')} — cible ${TARGET_PER_CELL}/cellule.`);

  const pilot = cells.find((cell) => cell.code === PILOT.code && cell.position === PILOT.position);
  const ordered = [pilot, ...cells.filter((cell) => cell !== pilot)];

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

  for (const code of TARGET_CODES) {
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
  console.log(`DEVELOPER inchangé : ${report.audit.developerUnchanged}; profils inactifs : ${report.audit.inactiveProfilesUnchanged}.`);
}

main().catch((error) => {
  console.error(`ERREUR : ${error.message}`);
  process.exit(1);
});
