import {
  CampusError,
  DEFAULT_MAX_UPLOAD_BYTES,
  assertSafeRemoteUrl,
  readBoundedBytes,
} from './errors.ts';

export const UCLOUD_API_BASE = 'https://apiucloud.bupt.edu.cn';
export const CAS_SERVICE = 'https://ucloud.bupt.edu.cn';
export const CAS_LOGIN_URL = `https://auth.bupt.edu.cn/authserver/login?service=${CAS_SERVICE}`;
export const OCR_ENDPOINT = 'https://ocr.byrdocs.org/ocr';
export const PORTAL_BASIC = 'Basic cG9ydGFsOnBvcnRhbF9zZWNyZXQ=';
export const STUDENT_IDENTITY = 'JS005:1528800428957896705';
export const TOKEN_SKEW_SECONDS = 60;
export const MAX_EXPIRED_LOOKUPS = 20;
export const URGENT_WINDOW_MS = 24 * 3_600_000;

export interface UcloudUserInfo {
  user_id: string;
  user_name?: string;
  real_name?: string;
  access_token: string;
  refresh_token: string;
  roles?: Array<{ id: string; roleName: string }>;
}

export interface CasPendingSession {
  cookie: string;
  execution: string;
  captchaId?: string;
  captchaUrl?: string;
}

export interface UcloudDeps {
  fetch?: typeof globalThis.fetch;
  signal?: AbortSignal;
  apiBaseUrl?: string;
  casLoginUrl?: string;
  ocrEndpoint?: string;
  nowMs?: () => number;
  maxUploadBytes?: number;
  allowLocalhostUploadForTest?: boolean;
}

export interface CourseInfo {
  id: string;
  name: string;
  teachers: string;
}

export interface HomeworkCache {
  get(activityId: string): Promise<CourseInfo | null>;
  setBatch(entries: Array<{ id: string; info: CourseInfo; activityName?: string; endTime?: string }>): Promise<void>;
}

const MIME_BY_EXT: Record<string, string> = {
  '.pdf': 'application/pdf',
  '.doc': 'application/msword',
  '.docx': 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  '.xls': 'application/vnd.ms-excel',
  '.xlsx': 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  '.ppt': 'application/vnd.ms-powerpoint',
  '.pptx': 'application/vnd.openxmlformats-officedocument.presentationml.presentation',
  '.zip': 'application/zip',
  '.rar': 'application/vnd.rar',
  '.7z': 'application/x-7z-compressed',
  '.txt': 'text/plain',
  '.md': 'text/markdown',
  '.csv': 'text/csv',
  '.json': 'application/json',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.py': 'text/x-python',
  '.java': 'text/x-java',
  '.ts': 'text/typescript',
  '.js': 'text/javascript',
};

export function mimeForName(name: string): string {
  const m = /\.[A-Za-z0-9]+$/.exec(name);
  return m ? (MIME_BY_EXT[m[0].toLowerCase()] ?? 'application/octet-stream') : 'application/octet-stream';
}

export function isJwtExpired(token: string | undefined, skewSeconds = TOKEN_SKEW_SECONDS, nowMs = Date.now()): boolean {
  if (!token) return true;
  try {
    const part = token.split('.')[1];
    if (!part) return true;
    const norm = part.replace(/-/g, '+').replace(/_/g, '/');
    const padded = norm + '='.repeat((4 - (norm.length % 4)) % 4);
    const payload = JSON.parse(Buffer.from(padded, 'base64').toString('utf8')) as { exp?: number };
    return typeof payload.exp !== 'number' || payload.exp < nowMs / 1000 + skewSeconds;
  } catch {
    return true;
  }
}

export function parseBeijingMillis(raw?: string): number | null {
  if (!raw || !raw.trim()) return null;
  const s = raw.trim();
  if (/^\d{13}$/.test(s)) return Number(s);
  const iso = s.includes('T') ? s : s.replace(' ', 'T');
  const withTz = /(?:Z|[+-]\d{2}:\d{2})$/.test(iso) ? iso : `${iso}+08:00`;
  const ms = Date.parse(withTz);
  return Number.isNaN(ms) ? null : ms;
}

export function classifyDeadline(endTime: string | undefined, nowMs: number) {
  const at = parseBeijingMillis(endTime);
  if (at === null) return { state: 'none' as const, remainingMs: null };
  const remaining = at - nowMs;
  if (remaining < 0) return { state: 'expired' as const, remainingMs: remaining };
  if (remaining <= URGENT_WINDOW_MS) return { state: 'urgent' as const, remainingMs: remaining };
  return { state: 'future' as const, remainingMs: remaining };
}

function studentHeaders(token: string): Record<string, string> {
  return {
    Authorization: PORTAL_BASIC,
    'Blade-Auth': token,
    identity: STUDENT_IDENTITY,
    'tenant-id': '000000',
    Referer: 'https://ucloud.bupt.edu.cn/',
  };
}

export async function openCasSession(deps: UcloudDeps = {}): Promise<CasPendingSession> {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const casUrl = deps.casLoginUrl ?? CAS_LOGIN_URL;
  const resp = await fetchImpl(casUrl, { signal: deps.signal });
  const cookie = resp.headers.get('set-cookie')?.split(';')?.[0];
  if (!cookie) throw new CampusError('bad-credentials', '统一认证未返回会话 Cookie', 502);
  const html = await resp.text();
  const execution = /<input name="execution" value="(.*?)"/.exec(html)?.[1];
  if (!execution) throw new CampusError('parse-error', '统一认证页面缺少 execution 参数', 502);
  const captchaId = /config\.captcha[^{]*\{[^}]*id:\s*'(.*?)'/.exec(html)?.[1];
  if (!captchaId) return { cookie, execution };
  const captchaUrl = `https://auth.bupt.edu.cn/authserver/captcha?captchaId=${captchaId}&r=${Math.random().toString().slice(2, 7)}`;
  return { cookie, execution, captchaId, captchaUrl };
}

async function solveCaptchaViaOcr(
  captchaUrl: string,
  cookie: string,
  ocrToken: string,
  deps: UcloudDeps,
): Promise<string> {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const endpoint = deps.ocrEndpoint ?? OCR_ENDPOINT;
  let lastReason = '未知错误';
  for (let i = 0; i < 3; i++) {
    try {
      const qs = new URLSearchParams({ url: captchaUrl, token: ocrToken, cookie });
      const r = await fetchImpl(`${endpoint}?${qs}`, { signal: deps.signal });
      const data = (await r.json().catch(() => undefined)) as { text?: string; detail?: string } | undefined;
      if (data?.text) return data.text;
      lastReason = data?.detail || '识别结果为空';
    } catch {
      // Never echo error object (may contain URL with ocrToken)
      lastReason = '无法连接验证码识别服务';
    }
  }
  throw new CampusError('ocr-failed', `验证码识别失败：${lastReason}`, 502);
}

export async function submitCasAndExchangeToken(
  casSession: CasPendingSession,
  username: string,
  password: string,
  captcha: string | undefined,
  deps: UcloudDeps = {},
): Promise<UcloudUserInfo> {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const casUrl = deps.casLoginUrl ?? CAS_LOGIN_URL;
  const apiBase = (deps.apiBaseUrl ?? UCLOUD_API_BASE).replace(/\/$/, '');

  const formBody = `username=${encodeURIComponent(username)}&password=${encodeURIComponent(password)}`
    + (captcha ? `&captcha=${encodeURIComponent(captcha)}` : '')
    + `&submit=%E7%99%BB%E5%BD%95&type=username_password&execution=${encodeURIComponent(casSession.execution)}&_eventId=submit`;

  const casResp = await fetchImpl(casUrl, {
    method: 'POST',
    headers: {
      'content-type': 'application/x-www-form-urlencoded',
      cookie: casSession.cookie,
      referer: casUrl,
    },
    body: formBody,
    redirect: 'manual',
    signal: deps.signal,
  });

  if (casResp.status !== 302) {
    throw new CampusError(
      'bad-credentials',
      captcha ? '学号/密码或验证码不正确' : '学号或密码错误',
      401,
    );
  }
  const location = casResp.headers.get('location') ?? '';
  const ticket = new URL(location, CAS_SERVICE).searchParams.get('ticket');
  if (!ticket || !/^ST-[A-Za-z0-9._~-]+$/.test(ticket)) {
    throw new CampusError('bad-credentials', '未取得有效 CAS ticket', 401);
  }

  const exchangeResp = await fetchImpl(`${apiBase}/ykt-basics/oauth/token`, {
    method: 'POST',
    headers: {
      Authorization: PORTAL_BASIC,
      'Content-Type': 'application/x-www-form-urlencoded',
      'tenant-id': '000000',
    },
    body: `ticket=${encodeURIComponent(ticket)}&grant_type=third`,
    signal: deps.signal,
  });
  if (!exchangeResp.ok) {
    throw new CampusError('upstream-error', `换取教学云令牌失败 HTTP ${exchangeResp.status}`, 502);
  }
  const initial = (await exchangeResp.json()) as UcloudUserInfo;

  const rolesResp = await fetchImpl(`${apiBase}/ykt-basics/userroledomaindept/listByUserId`, {
    headers: { Authorization: PORTAL_BASIC, 'Blade-Auth': initial.refresh_token },
    signal: deps.signal,
  });
  const rolesBody = (await rolesResp.json()) as { data?: Array<{ id: string; roleName: string }> };
  const roles = Array.isArray(rolesBody?.data) ? rolesBody.data : [];
  if (roles.length === 0) {
    throw new CampusError('bad-credentials', '该账号在教学云没有任何角色', 403);
  }
  const studentRole = roles.find((r) => r.roleName.includes('学生') || r.id.startsWith('JS005')) ?? roles[0];
  const scoped = await refreshUcloudToken(initial.refresh_token, studentRole.id, deps);
  return { ...scoped, roles };
}

export async function refreshUcloudToken(
  refreshToken: string,
  identityRoleId?: string,
  deps: UcloudDeps = {},
): Promise<UcloudUserInfo> {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const apiBase = (deps.apiBaseUrl ?? UCLOUD_API_BASE).replace(/\/$/, '');
  const form = new FormData();
  form.append('grant_type', 'refresh_token');
  form.append('refresh_token', refreshToken);
  if (identityRoleId) form.append('identity', identityRoleId);
  const resp = await fetchImpl(`${apiBase}/ykt-basics/oauth/token`, {
    method: 'POST',
    headers: { Authorization: PORTAL_BASIC },
    body: form,
    signal: deps.signal,
  });
  if (!resp.ok) throw new CampusError('session-expired', `刷新令牌失败 HTTP ${resp.status}`, 401);
  const data = (await resp.json()) as UcloudUserInfo;
  return { ...data, refresh_token: data.refresh_token || refreshToken };
}

export async function beginUcloudLogin(
  username: string,
  password: string,
  ocrToken?: string,
  deps: UcloudDeps = {},
): Promise<{ kind: 'done'; userinfo: UcloudUserInfo } | { kind: 'captcha'; session: CasPendingSession; imageBase64: string }> {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const session = await openCasSession(deps);
  if (!session.captchaId || !session.captchaUrl) {
    const userinfo = await submitCasAndExchangeToken(session, username, password, undefined, deps);
    return { kind: 'done', userinfo };
  }
  if (ocrToken) {
    const code = await solveCaptchaViaOcr(session.captchaUrl, session.cookie, ocrToken, deps);
    const userinfo = await submitCasAndExchangeToken(session, username, password, code, deps);
    return { kind: 'done', userinfo };
  }
  const imgResp = await fetchImpl(session.captchaUrl, {
    headers: { cookie: session.cookie },
    signal: deps.signal,
  });
  const bytes = new Uint8Array(await imgResp.arrayBuffer());
  return { kind: 'captcha', session, imageBase64: Buffer.from(bytes).toString('base64') };
}

export async function listCurrentSites(userinfo: UcloudUserInfo, deps: UcloudDeps = {}): Promise<CourseInfo[]> {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const apiBase = (deps.apiBaseUrl ?? UCLOUD_API_BASE).replace(/\/$/, '');
  const url = `${apiBase}/ykt-site/site/list/student/current?size=999&current=1&userId=${encodeURIComponent(userinfo.user_id)}&siteRoleCode=2`;
  const resp = await fetchImpl(url, {
    headers: studentHeaders(userinfo.access_token),
    signal: deps.signal,
  });
  const body = (await resp.json()) as any;
  const records = Array.isArray(body?.data?.records) ? body.data.records : [];
  return records.map((r: any) => ({
    id: String(r.id),
    name: String(r.siteName ?? ''),
    teachers: Array.isArray(r.teachers)
      ? r.teachers.map((t: any) => (typeof t === 'string' ? t : t?.name ?? '')).filter(Boolean).join(', ')
      : String(r.teacherNames ?? ''),
  }));
}

export async function getGoingSites(userinfo: UcloudUserInfo, siteIds?: string[], deps: UcloudDeps = {}) {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const apiBase = (deps.apiBaseUrl ?? UCLOUD_API_BASE).replace(/\/$/, '');
  const courses = await listCurrentSites(userinfo, deps);
  const siteMap = new Map(courses.map((c) => [c.id, c]));
  const ids = siteIds && siteIds.length > 0 ? siteIds : courses.map((c) => c.id);
  if (ids.length === 0) return { count: 0, siteIds: [], list: [] };

  const resp = await fetchImpl(`${apiBase}/blade-chat/web/chat/myCourse?siteIds=${encodeURIComponent(ids.join(','))}`, {
    method: 'POST',
    headers: {
      Authorization: PORTAL_BASIC,
      'Blade-Auth': userinfo.access_token,
      'Content-Type': 'application/json;charset=UTF-8',
    },
    body: '{}',
    signal: deps.signal,
  });
  const body = (await resp.json()) as any;
  const records = Array.isArray(body?.data) ? body.data : [];
  return {
    count: records.length,
    siteIds: ids,
    list: records.map((item: any) => {
      const sid = String(item.siteId ?? '');
      const courseInfo = siteMap.get(sid);
      return {
        siteId: sid,
        courseName: String(item.courseName ?? item.siteName ?? courseInfo?.name ?? ''),
        teachers: courseInfo?.teachers ?? '',
        startTime: String(item.startTime ?? ''),
        endTime: String(item.endTime ?? ''),
      };
    }),
  };
}

async function fetchSiteHomeworks(userinfo: UcloudUserInfo, siteId: string, deps: UcloudDeps, keyword?: string): Promise<any[]> {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const apiBase = (deps.apiBaseUrl ?? UCLOUD_API_BASE).replace(/\/$/, '');
  const resp = await fetchImpl(`${apiBase}/ykt-site/work/student/list`, {
    method: 'POST',
    headers: {
      ...studentHeaders(userinfo.access_token),
      'Content-Type': 'application/json;charset=UTF-8',
    },
    body: JSON.stringify(keyword ? { siteId, keyword, current: 1, size: 5 } : { siteId, current: 1, size: 9999 }),
    signal: deps.signal,
  });
  if (!resp.ok) throw new CampusError('upstream-error', `课程作业拉取失败 HTTP ${resp.status}`, 502);
  const body = (await resp.json()) as any;
  return Array.isArray(body?.data?.records) ? body.data.records : [];
}

export async function searchCourseByKeyword(
  userinfo: UcloudUserInfo,
  activityId: string,
  keyword: string,
  deps: UcloudDeps = {},
): Promise<CourseInfo | null> {
  const courses = await listCurrentSites(userinfo, deps);
  const wanted = String(activityId);
  for (let i = 0; i < courses.length; i += 5) {
    const batch = courses.slice(i, i + 5);
    const results = await Promise.all(batch.map((c) => fetchSiteHomeworks(userinfo, c.id, deps, keyword).catch(() => [])));
    for (let j = 0; j < results.length; j++) {
      if (results[j].some((r: any) => String(r.id ?? r.assignmentId) === wanted)) {
        return batch[j];
      }
    }
  }
  return null;
}

export async function getUndoneListTriaged(
  userinfo: UcloudUserInfo,
  cache?: HomeworkCache,
  deps: UcloudDeps = {},
) {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const apiBase = (deps.apiBaseUrl ?? UCLOUD_API_BASE).replace(/\/$/, '');
  const nowMs = (deps.nowMs ?? Date.now)();

  const resp = await fetchImpl(`${apiBase}/ykt-site/site/student/undone?userId=${encodeURIComponent(userinfo.user_id)}`, {
    headers: { ...studentHeaders(userinfo.access_token), pragma: 'no-cache' },
    signal: deps.signal,
  });
  const body = (await resp.json()) as any;
  if (!body?.success) throw new CampusError('upstream-error', body?.msg ?? '获取未完成列表失败', 502);

  const raw: any[] = Array.isArray(body?.data?.undoneList) ? body.data.undoneList : [];
  const items = raw.map((it) => ({
    activityId: String(it.activityId ?? it.id),
    activityName: String(it.activityName ?? it.title ?? ''),
    type: Number(it.type ?? 3),
    siteId: String(it.siteId ?? ''),
    siteName: String(it.siteName ?? ''),
    endTime: String(it.endTime ?? ''),
    courseInfo: undefined as CourseInfo | undefined,
    deadlineState: classifyDeadline(it.endTime, nowMs).state,
    isOvertimeCommit: null as number | null,
    canLateSubmit: null as boolean | null,
  }));

  // Resolve missing courseInfo from cache first, then reverse search
  const missing: typeof items = [];
  for (const item of items) {
    const cached = cache ? await cache.get(item.activityId) : null;
    if (cached) {
      item.courseInfo = cached;
      if (!item.siteId) item.siteId = cached.id;
      if (!item.siteName) item.siteName = cached.name;
    } else if (!item.siteId || !item.siteName) {
      missing.push(item);
    }
  }
  if (missing.length > 0) {
    const courses = await listCurrentSites(userinfo, deps);
    const wanted = new Set(missing.map((m) => m.activityId));
    const found = new Map<string, CourseInfo>();
    for (let i = 0; i < courses.length && wanted.size > 0; i += 5) {
      const batch = courses.slice(i, i + 5);
      const lists = await Promise.all(batch.map((c) => fetchSiteHomeworks(userinfo, c.id, deps).catch(() => [])));
      for (let j = 0; j < lists.length; j++) {
        for (const rec of lists[j]) {
          const rid = String(rec.id ?? rec.assignmentId);
          if (wanted.delete(rid)) found.set(rid, batch[j]);
        }
      }
    }
    const toCache: Array<{ id: string; info: CourseInfo; activityName: string; endTime: string }> = [];
    for (const item of missing) {
      const info = found.get(item.activityId);
      if (info) {
        item.courseInfo = info;
        item.siteId = info.id;
        item.siteName = info.name;
        toCache.push({ id: item.activityId, info, activityName: item.activityName, endTime: item.endTime });
      }
    }
    if (cache && toCache.length > 0) await cache.setBatch(toCache);
  }

  // Bounded expired detail probe (<= 20) — ONLY for HOMEWORK (type === 3)
  const expired = items.filter((i) => i.type === 3 && i.deadlineState === 'expired').slice(0, MAX_EXPIRED_LOOKUPS);
  for (let i = 0; i < expired.length; i += 5) {
    const batch = expired.slice(i, i + 5);
    const details = await Promise.all(
      batch.map((it) =>
        fetchImpl(`${apiBase}/ykt-site/work/detail?assignmentId=${encodeURIComponent(it.activityId)}`, {
          headers: studentHeaders(userinfo.access_token),
          signal: deps.signal,
        }).then((r) => r.json()).catch(() => undefined),
      ),
    );
    for (let j = 0; j < details.length; j++) {
      const d = (details[j] as any)?.data;
      if (d) {
        batch[j].isOvertimeCommit = typeof d.isOvertimeCommit === 'number' ? d.isOvertimeCommit : Number(d.isOvertimeCommit);
        batch[j].canLateSubmit = batch[j].isOvertimeCommit === 0;
      }
    }
  }

  const urgent = items.filter((i) => i.deadlineState === 'urgent');
  const blocked = items.filter((i) => i.deadlineState === 'expired' && i.canLateSubmit === false);
  const todo = items.filter((i) => !blocked.includes(i));

  return {
    undoneNum: items.length,
    urgentCount: urgent.length,
    todoCount: todo.length,
    expiredBlockedCount: blocked.length,
    urgent,
    todo,
    expiredBlocked: blocked,
    undoneList: items,
  };
}

export async function listAllWorksPatrol(
  userinfo: UcloudUserInfo,
  filter: 'all' | 'submitted' | 'unsubmitted' = 'all',
  courseNeedle = '',
  deps: UcloudDeps = {},
) {
  const courses = await listCurrentSites(userinfo, deps);
  const submitted: any[] = [];
  const unsubmitted: any[] = [];
  const failures: Array<{ course: string; message: string }> = [];

  for (let i = 0; i < courses.length; i += 5) {
    const batch = courses.slice(i, i + 5);
    const results = await Promise.all(
      batch.map(async (c) => {
        try {
          return await fetchSiteHomeworks(userinfo, c.id, deps);
        } catch (err) {
          failures.push({ course: c.name, message: err instanceof Error ? err.message : String(err) });
          return undefined;
        }
      }),
    );
    for (let j = 0; j < results.length; j++) {
      const recs = results[j];
      if (!recs) continue;
      const c = batch[j];
      for (const r of recs) {
        const row = {
          activityId: String(r.id ?? r.assignmentId),
          title: String(r.assignmentTitle ?? r.title ?? ''),
          courseName: c.name,
          teachers: c.teachers,
          endTime: String(r.assignmentEndTime ?? r.endTime ?? ''),
          submitTime: r.submitTime ? String(r.submitTime) : null,
        };
        if (courseNeedle && !row.courseName.includes(courseNeedle)) continue;
        if (row.submitTime || String(r.assignmentStatus) === '0') submitted.push(row);
        else unsubmitted.push(row);
      }
    }
  }
  submitted.sort((a, b) => String(b.submitTime ?? '').localeCompare(String(a.submitTime ?? '')));
  unsubmitted.sort((a, b) => String(a.endTime).localeCompare(String(b.endTime)));

  return {
    courses: courses.length,
    submittedCount: submitted.length,
    unsubmittedCount: unsubmitted.length,
    failures,
    submitted: filter === 'unsubmitted' ? [] : submitted,
    unsubmitted: filter === 'submitted' ? [] : unsubmitted,
  };
}

export async function getHomeworkDetailAggregated(
  userinfo: UcloudUserInfo,
  assignmentId: string,
  cache?: HomeworkCache,
  deps: UcloudDeps = {},
) {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const apiBase = (deps.apiBaseUrl ?? UCLOUD_API_BASE).replace(/\/$/, '');

  const [detailResp, submitViewResp] = await Promise.all([
    fetchImpl(`${apiBase}/ykt-site/work/detail?assignmentId=${encodeURIComponent(assignmentId)}`, {
      headers: studentHeaders(userinfo.access_token),
      signal: deps.signal,
    }).then((r) => r.json()) as Promise<any>,
    fetchImpl(`${apiBase}/ykt-site/work/submit-view?assignmentId=${encodeURIComponent(assignmentId)}`, {
      headers: { Authorization: PORTAL_BASIC, 'Blade-Auth': userinfo.access_token },
      signal: deps.signal,
    }).then((r) => r.json()).catch(() => undefined) as Promise<any>,
  ]);

  if (!detailResp?.success || !detailResp?.data) {
    throw new CampusError('upstream-error', detailResp?.msg ?? '获取作业详情失败', 502);
  }
  const merged = {
    ...(submitViewResp?.success && submitViewResp?.data ? submitViewResp.data : {}),
    ...detailResp.data,
  };
  let courseInfo = cache ? await cache.get(assignmentId) : null;
  if (!courseInfo && merged.assignmentTitle) {
    courseInfo = await searchCourseByKeyword(userinfo, assignmentId, String(merged.assignmentTitle), deps);
    if (cache && courseInfo) {
      await cache.setBatch([{ id: assignmentId, info: courseInfo, activityName: String(merged.assignmentTitle), endTime: String(merged.assignmentEndTime ?? '') }]);
    }
  }
  return { ...merged, courseInfo };
}

export async function uploadFromRemoteUrl(
  userinfo: UcloudUserInfo,
  payload: { url: string; filename?: string; mimeType?: string },
  deps: UcloudDeps = {},
) {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const apiBase = (deps.apiBaseUrl ?? UCLOUD_API_BASE).replace(/\/$/, '');
  const maxBytes = deps.maxUploadBytes ?? DEFAULT_MAX_UPLOAD_BYTES;

  const safeUrl = assertSafeRemoteUrl(payload.url, deps.allowLocalhostUploadForTest);
  const downloadResp = await fetchImpl(safeUrl.toString(), { redirect: 'error', signal: deps.signal });
  if (!downloadResp.ok) {
    throw new CampusError('upload-failed', `下载待上传文件失败 HTTP ${downloadResp.status}`, 502);
  }
  const bytes = await readBoundedBytes(downloadResp, maxBytes);
  const filename = payload.filename || decodeURIComponent(safeUrl.pathname.split('/').filter(Boolean).pop() || 'attachment');
  const mimeType = payload.mimeType || mimeForName(filename);

  const form = new FormData();
  form.append('file', new Blob([bytes], { type: mimeType }), filename);
  form.append('userId', userinfo.user_id);
  form.append('bizType', '3');

  const upResp = await fetchImpl(`${apiBase}/blade-source/resource/upload/biz`, {
    method: 'POST',
    headers: { Authorization: PORTAL_BASIC, 'Blade-Auth': userinfo.access_token },
    body: form,
    signal: deps.signal,
  });
  const body = (await upResp.json()) as any;
  if (!upResp.ok || !body?.success || !body?.data) {
    throw new CampusError('upload-failed', body?.msg ?? `上传附件失败 HTTP ${upResp.status}`, 502);
  }
  const resourceId = String(body.data);
  const previewUrl = await fetchImpl(`${apiBase}/blade-source/resource/preview-url?resourceId=${encodeURIComponent(resourceId)}`, { signal: deps.signal })
    .then((r) => r.json())
    .then((p: any) => String(p?.data?.previewUrl ?? ''))
    .catch(() => '');

  return { success: true, resourceId, previewUrl, filename, mimeType };
}

export async function submitHomework(
  userinfo: UcloudUserInfo,
  payload: {
    assignmentId: string;
    assignmentContent?: string;
    attachmentIds?: string[];
    assignmentType?: number;
    groupId?: string;
    commitId?: string;
  },
  deps: UcloudDeps = {},
) {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const apiBase = (deps.apiBaseUrl ?? UCLOUD_API_BASE).replace(/\/$/, '');
  if (!payload.assignmentId?.trim()) {
    throw new CampusError('invalid-arguments', 'assignmentId 不能为空', 400);
  }
  const assignmentType = payload.assignmentType ?? 0;
  const resp = await fetchImpl(`${apiBase}/ykt-site/work/submit`, {
    method: 'POST',
    headers: {
      ...studentHeaders(userinfo.access_token),
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      assignmentId: payload.assignmentId,
      assignmentType,
      assignmentContent: (payload.assignmentContent ?? '').trimEnd(),
      attachmentIds: payload.attachmentIds ?? [],
      userId: userinfo.user_id,
      groupId: assignmentType === 1 ? (payload.groupId ?? '') : '',
      commitId: payload.commitId ?? '',
    }),
    signal: deps.signal,
  });
  const body = (await resp.json()) as any;
  if (!resp.ok || !body?.success) {
    throw new CampusError('submit-failed', body?.msg ?? '提交作业失败', 502);
  }
  return { success: true, assignmentId: payload.assignmentId };
}
