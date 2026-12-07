import { createCipheriv, createDecipheriv, createHash, randomBytes } from 'node:crypto';
import type { CourseInfo, HomeworkCache, UcloudUserInfo } from '../campus-core/ucloud.ts';

export interface JwglSessionRecord {
  token: string;
  userNo: string;
  name?: string;
}

export interface GatewayStorage {
  // KV: JWGL sessions (24h TTL) & pending CAS captcha (5m TTL)
  getJwglSession(sid: string): Promise<JwglSessionRecord | null>;
  putJwglSession(sid: string, data: JwglSessionRecord, ttlSec?: number): Promise<void>;
  deleteJwglSession(sid: string): Promise<void>;

  getPendingCaptcha(id: string): Promise<{ cookie: string; execution: string; usernameHash: string } | null>;
  putPendingCaptcha(id: string, data: { cookie: string; execution: string; usernameHash: string }, ttlSec?: number): Promise<void>;
  deletePendingCaptcha(id: string): Promise<void>;

  // D1: Encrypted UCloud tokens (ZERO plaintext password persisted!)
  getEncryptedToken(usernameHash: string): Promise<string | null>;
  putEncryptedToken(usernameHash: string, ciphertext: string): Promise<void>;

  // D1: Homework -> Course cache
  homeworkCache: HomeworkCache;
}

export function hashUsername(username: string, pepper: string): string {
  return createHash('sha256').update(`${pepper}:${username}`).digest('hex');
}

export function encryptJsonAesGcm(obj: unknown, keyHex32Bytes: string): string {
  const key = createHash('sha256').update(keyHex32Bytes).digest();
  const iv = randomBytes(12);
  const cipher = createCipheriv('aes-256-gcm', key, iv);
  const plain = Buffer.from(JSON.stringify(obj), 'utf8');
  const enc = Buffer.concat([cipher.update(plain), cipher.final()]);
  const tag = cipher.getAuthTag();
  return `${iv.toString('base64url')}.${tag.toString('base64url')}.${enc.toString('base64url')}`;
}

export function decryptJsonAesGcm<T>(token: string, keyHex32Bytes: string): T {
  const [ivB64, tagB64, dataB64] = token.split('.');
  if (!ivB64 || !tagB64 || !dataB64) throw new Error('Invalid ciphertext');
  const key = createHash('sha256').update(keyHex32Bytes).digest();
  const decipher = createDecipheriv('aes-256-gcm', key, Buffer.from(ivB64, 'base64url'));
  decipher.setAuthTag(Buffer.from(tagB64, 'base64url'));
  const plain = Buffer.concat([decipher.update(Buffer.from(dataB64, 'base64url')), decipher.final()]);
  return JSON.parse(plain.toString('utf8')) as T;
}

/** In-memory storage adapter for local tests & zero-config dev runs. */
export class MemoryGatewayStorage implements GatewayStorage {
  readonly jwglSessions = new Map<string, { value: JwglSessionRecord; expiresAt: number }>();
  readonly pendingCaptchas = new Map<string, { value: { cookie: string; execution: string; usernameHash: string }; expiresAt: number }>();
  readonly ucloudTokens = new Map<string, string>();
  readonly homeworks = new Map<string, CourseInfo & { activityName?: string; endTime?: string }>();
  private readonly nowMs: () => number;

  constructor(nowMs: () => number = Date.now) {
    this.nowMs = nowMs;
  }

  async getJwglSession(sid: string): Promise<JwglSessionRecord | null> {
    const hit = this.jwglSessions.get(sid);
    if (!hit || hit.expiresAt <= this.nowMs()) {
      this.jwglSessions.delete(sid);
      return null;
    }
    return hit.value;
  }

  async putJwglSession(sid: string, data: JwglSessionRecord, ttlSec = 86400): Promise<void> {
    this.jwglSessions.set(sid, { value: data, expiresAt: this.nowMs() + ttlSec * 1000 });
  }

  async deleteJwglSession(sid: string): Promise<void> {
    this.jwglSessions.delete(sid);
  }

  async getPendingCaptcha(id: string) {
    const hit = this.pendingCaptchas.get(id);
    if (!hit || hit.expiresAt <= this.nowMs()) {
      this.pendingCaptchas.delete(id);
      return null;
    }
    return hit.value;
  }

  async putPendingCaptcha(id: string, data: { cookie: string; execution: string; usernameHash: string }, ttlSec = 300) {
    this.pendingCaptchas.set(id, { value: data, expiresAt: this.nowMs() + ttlSec * 1000 });
  }

  async deletePendingCaptcha(id: string) {
    this.pendingCaptchas.delete(id);
  }

  async getEncryptedToken(usernameHash: string): Promise<string | null> {
    return this.ucloudTokens.get(usernameHash) ?? null;
  }

  async putEncryptedToken(usernameHash: string, ciphertext: string): Promise<void> {
    this.ucloudTokens.set(usernameHash, ciphertext);
  }

  readonly homeworkCache: HomeworkCache = {
    get: async (activityId: string) => {
      const hit = this.homeworks.get(activityId);
      return hit ? { id: hit.id, name: hit.name, teachers: hit.teachers } : null;
    },
    setBatch: async (entries) => {
      for (const e of entries) {
        this.homeworks.set(e.id, { ...e.info, activityName: e.activityName, endTime: e.endTime });
      }
    },
  };
}
