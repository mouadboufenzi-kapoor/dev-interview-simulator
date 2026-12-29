/* Coloration syntaxique légère, sans dépendance externe.
   Objectif : lisibilité des extraits « code review » (Java, SQL, JS/TS, JSON,
   YAML, shell, Dockerfile, .properties). Le tokeniseur est volontairement
   simple : commentaires, chaînes, nombres, mots-clés, types, appels.
   Les couleurs vivent dans index.css (.code-token-*), avec une variante sombre. */

export type CodeTokenKind =
  | 'plain'
  | 'comment'
  | 'string'
  | 'number'
  | 'keyword'
  | 'type'
  | 'func';

export interface CodeToken {
  text: string;
  kind: CodeTokenKind;
}

const JAVA_KEYWORDS = new Set([
  'abstract', 'assert', 'boolean', 'break', 'byte', 'case', 'catch', 'char',
  'class', 'const', 'continue', 'default', 'do', 'double', 'else', 'enum',
  'extends', 'final', 'finally', 'float', 'for', 'goto', 'if', 'implements',
  'import', 'instanceof', 'int', 'interface', 'long', 'native', 'new',
  'package', 'private', 'protected', 'public', 'record', 'return', 'sealed',
  'short', 'static', 'strictfp', 'super', 'switch', 'synchronized', 'this',
  'throw', 'throws', 'transient', 'try', 'var', 'void', 'volatile', 'while',
  'yield', 'true', 'false', 'null',
]);

const JS_KEYWORDS = new Set([
  'abstract', 'any', 'as', 'async', 'await', 'boolean', 'break', 'case',
  'catch', 'class', 'const', 'continue', 'declare', 'default', 'delete', 'do',
  'else', 'enum', 'export', 'extends', 'false', 'finally', 'for', 'from',
  'function', 'if', 'implements', 'import', 'in', 'instanceof', 'interface',
  'let', 'namespace', 'never', 'new', 'null', 'number', 'of', 'private',
  'protected', 'public', 'readonly', 'return', 'static', 'string', 'super',
  'switch', 'this', 'throw', 'true', 'try', 'type', 'typeof', 'undefined',
  'unknown', 'var', 'void', 'while', 'yield',
]);

const SQL_KEYWORDS = new Set([
  'add', 'all', 'alter', 'and', 'as', 'asc', 'avg', 'between', 'by', 'case',
  'cast', 'coalesce', 'column', 'count', 'create', 'cross', 'default',
  'delete', 'desc', 'distinct', 'drop', 'else', 'end', 'exists', 'false',
  'foreign', 'from', 'full', 'group', 'having', 'if', 'ilike', 'in', 'index',
  'inner', 'insert', 'into', 'is', 'join', 'key', 'left', 'like', 'limit',
  'max', 'min', 'not', 'null', 'offset', 'on', 'or', 'order', 'outer',
  'primary', 'references', 'returning', 'right', 'select', 'set', 'sum',
  'table', 'then', 'true', 'union', 'unique', 'update', 'values', 'view',
  'when', 'where', 'with',
]);

const SHELL_KEYWORDS = new Set([
  'apt', 'bash', 'case', 'cd', 'chmod', 'cp', 'curl', 'do', 'docker', 'done',
  'echo', 'else', 'esac', 'exit', 'export', 'fi', 'for', 'function', 'git',
  'if', 'in', 'local', 'mkdir', 'mv', 'npm', 'read', 'return', 'rm', 'run',
  'set', 'sh', 'source', 'sudo', 'then', 'unset', 'while', 'yarn',
]);

const DOCKER_KEYWORDS = new Set([
  'add', 'arg', 'cmd', 'copy', 'entrypoint', 'env', 'expose', 'from', 'healthcheck',
  'label', 'maintainer', 'onbuild', 'run', 'shell', 'stopsignal', 'user',
  'volume', 'workdir',
]);

const JSON_KEYWORDS = new Set(['true', 'false', 'null']);

const CSHARP_KEYWORDS = new Set([
  'abstract', 'as', 'async', 'await', 'base', 'bool', 'break', 'case', 'catch', 'class', 'const',
  'continue', 'decimal', 'default', 'delegate', 'do', 'double', 'else', 'enum', 'event', 'false',
  'finally', 'for', 'foreach', 'get', 'if', 'in', 'init', 'int', 'interface', 'internal', 'is',
  'lock', 'long', 'namespace', 'new', 'null', 'object', 'out', 'override', 'params', 'private',
  'protected', 'public', 'readonly', 'record', 'ref', 'return', 'sealed', 'set', 'static', 'string',
  'struct', 'switch', 'this', 'throw', 'true', 'try', 'typeof', 'using', 'var', 'virtual', 'void',
  'where', 'while', 'yield',
]);

const PHP_KEYWORDS = new Set([
  'abstract', 'array', 'as', 'break', 'case', 'catch', 'class', 'const', 'continue', 'default',
  'echo', 'else', 'elseif', 'enum', 'extends', 'false', 'final', 'finally', 'fn', 'for', 'foreach',
  'function', 'if', 'implements', 'instanceof', 'interface', 'match', 'namespace', 'new', 'null',
  'private', 'protected', 'public', 'readonly', 'return', 'self', 'static', 'switch', 'throw',
  'trait', 'true', 'try', 'use', 'while', 'yield',
]);

type Family = 'cLike' | 'sql' | 'hash' | 'dockerfile' | 'json' | 'none';

interface LanguageConfig {
  family: Family;
  keywords: Set<string>;
}

function resolveLanguage(language?: string | null): LanguageConfig {
  const lang = (language ?? '').trim().toLowerCase();

  if (lang === 'sql' || lang === 'postgres' || lang === 'postgresql' || lang === 'mysql') {
    return { family: 'sql', keywords: SQL_KEYWORDS };
  }
  if (lang === 'json') {
    return { family: 'json', keywords: JSON_KEYWORDS };
  }
  if (lang === 'dockerfile' || lang === 'docker') {
    return { family: 'dockerfile', keywords: DOCKER_KEYWORDS };
  }
  if (lang === 'yaml' || lang === 'yml') {
    return { family: 'hash', keywords: JSON_KEYWORDS };
  }
  if (lang === 'shell' || lang === 'bash' || lang === 'sh' || lang === 'zsh') {
    return { family: 'hash', keywords: SHELL_KEYWORDS };
  }
  if (lang === 'properties' || lang === 'conf' || lang === 'ini') {
    return { family: 'hash', keywords: new Set<string>() };
  }
  if (lang === 'javascript' || lang === 'js' || lang === 'typescript' || lang === 'ts' || lang === 'tsx' || lang === 'jsx') {
    return { family: 'cLike', keywords: JS_KEYWORDS };
  }
  if (lang === 'java' || lang === 'kotlin' || lang === 'c' || lang === 'cpp' || lang === 'go' || lang === 'rust') {
    return { family: 'cLike', keywords: JAVA_KEYWORDS };
  }
  if (lang === 'csharp' || lang === 'cs' || lang === 'c#') {
    return { family: 'cLike', keywords: CSHARP_KEYWORDS };
  }
  if (lang === 'php') {
    return { family: 'cLike', keywords: PHP_KEYWORDS };
  }
  return { family: 'none', keywords: new Set<string>() };
}

function buildPattern(family: Family): RegExp {
  const parts: string[] = [];

  if (family === 'sql') {
    parts.push('--[^\\n]*', '/\\*[\\s\\S]*?\\*/');
  } else if (family === 'hash') {
    parts.push('#[^\\n]*');
  } else if (family === 'cLike') {
    parts.push('//[^\\n]*', '/\\*[\\s\\S]*?\\*/');
  }

  parts.push(
    '"(?:\\\\.|[^"\\\\])*"',
    "'(?:\\\\.|[^'\\\\])*'",
    '`(?:\\\\.|[^`\\\\])*`',
    '\\b\\d+(?:\\.\\d+)?\\b',
    '[A-Za-z_$][\\w$]*',
  );

  return new RegExp(parts.join('|'), 'g');
}

function classify(
  raw: string,
  rest: string,
  config: LanguageConfig,
): CodeTokenKind {
  const first = raw[0];

  if (
    raw.startsWith('//') ||
    raw.startsWith('/*') ||
    raw.startsWith('#') ||
    raw.startsWith('--')
  ) {
    return 'comment';
  }
  if (first === '"' || first === "'" || first === '`') {
    return 'string';
  }
  if (/^\d/.test(raw)) {
    return 'number';
  }

  const normalized = raw.toLowerCase();
  if (config.keywords.has(normalized)) {
    return 'keyword';
  }
  if (rest.trimStart().startsWith('(')) {
    return 'func';
  }
  // Types / classes : identifiant capitalisé (Java, TS), hors SQL.
  if (config.family !== 'sql' && /^[A-Z][A-Za-z0-9_$]*$/.test(raw)) {
    return 'type';
  }
  return 'plain';
}

function tokenize(code: string, language?: string | null): CodeToken[] {
  const config = resolveLanguage(language);
  if (config.family === 'none' && config.keywords.size === 0) {
    return [{ text: code, kind: 'plain' }];
  }

  const pattern = buildPattern(config.family);
  const tokens: CodeToken[] = [];
  let lastIndex = 0;
  let match: RegExpExecArray | null;

  while ((match = pattern.exec(code)) !== null) {
    if (match.index > lastIndex) {
      tokens.push({ text: code.slice(lastIndex, match.index), kind: 'plain' });
    }
    const raw = match[0];
    const rest = code.slice(match.index + raw.length);
    tokens.push({ text: raw, kind: classify(raw, rest, config) });
    lastIndex = match.index + raw.length;
  }

  if (lastIndex < code.length) {
    tokens.push({ text: code.slice(lastIndex), kind: 'plain' });
  }

  return tokens;
}

/** Retourne les tokens ligne par ligne : un token multi-ligne (commentaire
    bloc, template string) est découpé pour rester aligné avec les numéros de ligne. */
export function highlightCode(code: string, language?: string | null): CodeToken[][] {
  const tokens = tokenize(code, language);
  const lines: CodeToken[][] = [[]];

  for (const token of tokens) {
    const pieces = token.text.split('\n');
    pieces.forEach((piece, index) => {
      if (index > 0) lines.push([]);
      if (piece) {
        lines[lines.length - 1].push({ text: piece, kind: token.kind });
      }
    });
  }

  return lines;
}
