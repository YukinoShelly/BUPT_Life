export type ErrorCode =
  | 'missing-username'
  | 'missing-password'
  | 'invalid-arguments'
  | 'network-unreachable'
  | 'upstream-timeout'
  | 'session-expired'
  | 'bad-credentials'
  | 'captcha-required'
  | 'captcha-expired'
  | 'ocr-failed'
  | 'rate-limited'
  | 'file-too-large'
  | 'domain-forbidden'
  | 'parse-error'
  | 'upload-failed'
  | 'submit-failed'
  | 'upstream-error';

export class CampusError extends Error {
  readonly code: ErrorCode;
  readonly status: number;
  readonly details?: Record<string, unknown>;

  constructor(code: ErrorCode, message: string, status = 500, details?: Record<string, unknown>) {
    super(message);
    this.name = 'CampusError';
    this.code = code;
    this.status = status;
    this.details = details;
  }
}

/** Lossless JSON normalizer (replaces every undefined property/element with null). */
export function jsonSafe<T>(value: T): unknown {
  if (value === undefined) return null;
  if (Array.isArray(value)) return value.map((item) => jsonSafe(item));
  if (value !== null && typeof value === 'object') {
    const out: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(value as Record<string, unknown>)) {
      out[k] = jsonSafe(v);
    }
    return out;
  }
  return value;
}

const SENSITIVE_RE = /(password|pwd|access_token|refresh_token|blade-auth|authorization|set-cookie|cookie|ticket|ocr_?token|token)(\s*[:=]\s*["']?)([^"'\s&;,}]+)/gi;
const STUDENT_ID_RE = /(?<!\d)(20\d{2})(\d{4})(\d{2})(?!\d)/g;

export function redactLog(input: string): string {
  return input
    .replace(SENSITIVE_RE, '$1$2[REDACTED]')
    .replace(STUDENT_ID_RE, '$1****$3');
}

export function isPrivateOrReservedHost(host: string): boolean {
  const clean = host.trim().replace(/^\[|\]$/g, '').toLowerCase();
  if (clean === 'localhost' || clean.endsWith('.local') || clean.endsWith('.internal')) return true;
  const ipv4 = /^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/.exec(clean);
  if (ipv4) {
    const a = Number(ipv4[1]);
    const b = Number(ipv4[2]);
    if (a === 127 || a === 10 || a === 0) return true;
    if (a === 169 && b === 254) return true;
    if (a === 192 && b === 168) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 100 && b >= 64 && b <= 127) return true;
    return false;
  }
  if (clean === '::1' || clean.startsWith('fc') || clean.startsWith('fd') || clean.startsWith('fe80:')) {
    return true;
  }
  return false;
}

export function assertSafeRemoteUrl(rawUrl: string, allowLocalhostForTest = false): URL {
  let url: URL;
  try {
    url = new URL(rawUrl);
  } catch {
    throw new CampusError('domain-forbidden', '非法的远程 URL', 400);
  }
  if (allowLocalhostForTest && (url.hostname === 'localhost' || url.hostname === '127.0.0.1')) {
    return url;
  }
  if (url.protocol !== 'https:' || url.username || url.password) {
    throw new CampusError('domain-forbidden', '远程文件源仅支持 HTTPS 且禁止内嵌凭据', 403);
  }
  if (isPrivateOrReservedHost(url.hostname)) {
    throw new CampusError('domain-forbidden', `SSRF 防护：拒绝访问内网或回环地址 ${url.hostname}`, 403);
  }
  return url;
}

export const DEFAULT_MAX_UPLOAD_BYTES = 100 * 1024 * 1024;

export async function readBoundedBytes(response: Response, maxBytes = DEFAULT_MAX_UPLOAD_BYTES): Promise<Uint8Array> {
  if (!response.body) return new Uint8Array(0);
  const reader = response.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      total += value.byteLength;
      if (total > maxBytes) {
        throw new CampusError('file-too-large', `文件超过上限（${maxBytes} 字节）`, 413);
      }
      chunks.push(value);
    }
  } finally {
    try {
      await reader.cancel();
    } catch {
      // ignore cancel errors
    }
  }
  const merged = new Uint8Array(total);
  let offset = 0;
  for (const c of chunks) {
    merged.set(c, offset);
    offset += c.byteLength;
  }
  return merged;
}
