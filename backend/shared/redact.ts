const SENSITIVE_KEY_PATTERN =
  /(password|secret|token|api[-_]?key|authorization|cookie|private[-_]?key|encryption[-_]?key|refresh[-_]?token|access[-_]?token|raw[-_]?email|email[-_]?body)/i;

const JWT_PATTERN = /\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\b/g;

export function redactString(input: string): string {
  return input
    .replace(JWT_PATTERN, '[REDACTED_JWT]')
    .replace(/(Bearer\s+)[A-Za-z0-9._-]+/gi, '$1[REDACTED]');
}

export function redactForLog(value: unknown, depth = 0): unknown {
  if (depth > 6) return '[TRUNCATED]';
  if (value === null || value === undefined) return value;
  if (typeof value === 'string') return redactString(value);
  if (typeof value !== 'object') return value;
  if (Array.isArray(value)) return value.map((item) => redactForLog(item, depth + 1));

  const out: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(value as Record<string, unknown>)) {
    if (SENSITIVE_KEY_PATTERN.test(k)) {
      out[k] = '[REDACTED]';
    } else {
      out[k] = redactForLog(v, depth + 1);
    }
  }
  return out;
}
