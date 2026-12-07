import { randomBytes } from 'node:crypto';
import { CampusError, jsonSafe } from '../campus-core/errors.ts';
import {
  ALLOWED_PROXY_PATHS,
  CLASSROOM_CAMPUSES,
  encodeJwglPassword,
  fetchJwglUpstream,
  generateJwglIcs,
  normalizeTodayClassroomItem,
  type FetchDeps,
} from '../campus-core/jwgl.ts';
import {
  beginUcloudLogin,
  getGoingSites,
  getHomeworkDetailAggregated,
  getUndoneListTriaged,
  isJwtExpired,
  listAllWorksPatrol,
  refreshUcloudToken,
  searchCourseByKeyword,
  submitCasAndExchangeToken,
  submitHomework,
  uploadFromRemoteUrl,
  type UcloudDeps,
  type UcloudUserInfo,
} from '../campus-core/ucloud.ts';
import {
  decryptJsonAesGcm,
  encryptJsonAesGcm,
  hashUsername,
  type GatewayStorage,
  type JwglSessionRecord,
} from './storage.ts';

export interface GatewayConfig {
  storage: GatewayStorage;
  encryptionKey: string;
  pepper?: string;
  ocrToken?: string;
  jwglDeps?: FetchDeps;
  ucloudDeps?: UcloudDeps;
}

function jsonResp(body: unknown, status = 200, extraHeaders: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(jsonSafe(body)), {
    status,
    headers: { 'Content-Type': 'application/json; charset=utf-8', ...extraHeaders },
  });
}

function parseBasicAuth(header: string | null): { username: string; password: string } | null {
  if (!header || !header.startsWith('Basic ')) return null;
  try {
    const decoded = Buffer.from(header.slice(6).trim(), 'base64').toString('utf8');
    const idx = decoded.indexOf(':');
    if (idx <= 0) return null;
    const username = decoded.slice(0, idx).trim();
    const password = decoded.slice(idx + 1);
    if (!username || !password) return null;
    return { username, password };
  } catch {
    return null;
  }
}

function parseCookieSid(header: string | null): string | null {
  if (!header) return null;
  for (const part of header.split(';')) {
    const [k, ...rest] = part.trim().split('=');
    if (k === 'sid') return rest.join('=').trim() || null;
  }
  return null;
}

async function readJsonBody(request: Request): Promise<Record<string, any>> {
  const ct = request.headers.get('content-type') ?? '';
  if (!ct.includes('application/json')) return {};
  try {
    return (await request.json()) as Record<string, any>;
  } catch {
    throw new CampusError('invalid-arguments', '请求体不是有效 JSON', 400);
  }
}

export function createGatewayHandler(config: GatewayConfig) {
  const pepper = config.pepper ?? 'bupt-life-gateway-v2';

  async function requireJwgl(request: Request): Promise<{ session: JwglSessionRecord; setCookie?: string }> {
    const sid = parseCookieSid(request.headers.get('cookie'));
    if (sid) {
      const hit = await config.storage.getJwglSession(sid);
      if (hit) return { session: hit };
    }
    const basic = parseBasicAuth(request.headers.get('authorization'));
    if (!basic) {
      throw new CampusError('session-expired', '需要移动教务会话 Cookie 或 Basic Auth', 401);
    }
    const resp = await fetchJwglUpstream(
      '/login',
      { userNo: basic.username, pwd: encodeJwglPassword(basic.password), encode: '1', captchaData: '', codeVal: '' },
      undefined,
      config.jwglDeps,
    );
    const token = resp.data?.data?.token;
    if ((resp.data?.code === 1 || resp.data?.code === '1') && token) {
      const newSid = randomBytes(16).toString('hex');
      const record: JwglSessionRecord = { token: String(token), userNo: basic.username, name: resp.data?.data?.name };
      await config.storage.putJwglSession(newSid, record);
      return { session: record, setCookie: `sid=${newSid}; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=86400` };
    }
    throw new CampusError('bad-credentials', resp.data?.msg ?? '移动教务登录失败', 401);
  }

  async function requireUcloud(request: Request): Promise<UcloudUserInfo> {
    const basic = parseBasicAuth(request.headers.get('authorization'));
    if (!basic) {
      throw new CampusError('missing-username', '需要教学云 Basic Auth 鉴权', 401);
    }
    const uHash = hashUsername(basic.username, pepper);
    const nowMs = (config.ucloudDeps?.nowMs ?? Date.now)();
    const enc = await config.storage.getEncryptedToken(uHash);
    if (enc) {
      try {
        const cached = decryptJsonAesGcm<UcloudUserInfo>(enc, config.encryptionKey);
        if (!isJwtExpired(cached.access_token, 60, nowMs)) return cached;
        if (!isJwtExpired(cached.refresh_token, 0, nowMs)) {
          const refreshed = await refreshUcloudToken(cached.refresh_token, undefined, config.ucloudDeps);
          await config.storage.putEncryptedToken(uHash, encryptJsonAesGcm(refreshed, config.encryptionKey));
          return refreshed;
        }
      } catch {
        // Fall through to fresh login
      }
    }
    const started = await beginUcloudLogin(basic.username, basic.password, config.ocrToken, config.ucloudDeps);
    if (started.kind === 'captcha') {
      const captchaId = randomBytes(4).toString('hex');
      await config.storage.putPendingCaptcha(captchaId, {
        cookie: started.session.cookie,
        execution: started.session.execution,
        usernameHash: uHash,
      });
      throw new CampusError('captcha-required', '统一认证要求输入验证码', 428, {
        captchaId,
        imageBase64: started.imageBase64,
      });
    }
    // Store ONLY encrypted UCloud token — ZERO plaintext password!
    await config.storage.putEncryptedToken(uHash, encryptJsonAesGcm(started.userinfo, config.encryptionKey));
    return started.userinfo;
  }

  return async function handle(request: Request): Promise<Response> {
    try {
      const url = new URL(request.url);
      const path = url.pathname.replace(/\/+$/, '') || '/';
      const method = request.method.toUpperCase();

      // ==================== JWGL ROUTES (v2 + bupt-api-collected compat) ====================
      if ((path === '/api/v2/jwgl/login' || path === '/api/login') && method === 'POST') {
        const body = await readJsonBody(request);
        const userNo = String(body.userNo ?? '').trim();
        const password = String(body.password ?? '');
        if (!userNo || !password) throw new CampusError('invalid-arguments', 'userNo 和 password 必填', 400);
        const resp = await fetchJwglUpstream(
          '/login',
          {
            userNo,
            pwd: encodeJwglPassword(password),
            encode: '1',
            captchaData: String(body.captchaData ?? ''),
            codeVal: String(body.codeVal ?? ''),
          },
          undefined,
          config.jwglDeps,
        );
        const token = resp.data?.data?.token;
        if ((resp.data?.code === 1 || resp.data?.code === '1') && token) {
          const sid = randomBytes(16).toString('hex');
          await config.storage.putJwglSession(sid, { token: String(token), userNo, name: resp.data?.data?.name });
          return jsonResp(resp.data, 200, {
            'Set-Cookie': `sid=${sid}; Path=/; HttpOnly; Secure; SameSite=Lax; Max-Age=86400`,
          });
        }
        return jsonResp(resp.data, 401);
      }

      if ((path === '/api/v2/jwgl/logout' || path === '/api/logout') && method === 'POST') {
        const sid = parseCookieSid(request.headers.get('cookie'));
        if (sid) await config.storage.deleteJwglSession(sid);
        return jsonResp({ code: 1, msg: '已退出' }, 200, { 'Set-Cookie': 'sid=; Path=/; HttpOnly; Secure; Max-Age=0' });
      }

      if (path === '/api/v2/jwgl/classroom/campuses' || path === '/api/classroom/campuses') {
        return jsonResp({ code: 1, data: CLASSROOM_CAMPUSES });
      }

      if (path === '/api/v2/jwgl/classroom/today' || path === '/api/classroom/today' || path === '/api/todayClassrooms') {
        const { session, setCookie } = await requireJwgl(request);
        const campusId = url.searchParams.get('campusId')?.trim() || '01';
        const resp = await fetchJwglUpstream('/todayClassrooms', { campusId }, session.token, config.jwglDeps);
        const campus = CLASSROOM_CAMPUSES.find((c) => c.campusId === campusId);
        const list = Array.isArray(resp.data?.data)
          ? resp.data.data.map((i: Record<string, unknown>) => normalizeTodayClassroomItem(i))
          : [];
        return jsonResp(
          { ...resp.data, query: { campusId, campusName: campus?.campusName ?? '' }, data: list },
          200,
          setCookie ? { 'Set-Cookie': setCookie } : {},
        );
      }

      if (path === '/api/v2/jwgl/timetable/ics' || path === '/api/timetable/ics') {
        const { session, setCookie } = await requireJwgl(request);
        const ics = await generateJwglIcs(session.token, url.searchParams.get('kbjcmsid') ?? undefined, config.jwglDeps);
        return new Response(ics, {
          status: 200,
          headers: {
            'Content-Type': 'text/calendar; charset=utf-8',
            'Content-Disposition': 'attachment; filename="timetable.ics"',
            ...(setCookie ? { 'Set-Cookie': setCookie } : {}),
          },
        });
      }

      if (path === '/api/v2/jwgl/timetable' || path === '/api/timetable') {
        const { session, setCookie } = await requireJwgl(request);
        const resp = await fetchJwglUpstream(
          '/student/curriculum',
          { week: url.searchParams.get('week') ?? '', kbjcmsid: url.searchParams.get('kbjcmsid') ?? '' },
          session.token,
          config.jwglDeps,
        );
        return jsonResp(resp.data, 200, setCookie ? { 'Set-Cookie': setCookie } : {});
      }

      if (path === '/api/v2/jwgl/exam/list' || path === '/api/exam/list') {
        const { session, setCookie } = await requireJwgl(request);
        const resp = await fetchJwglUpstream('/student/examinationArrangement', {}, session.token, config.jwglDeps);
        return jsonResp(resp.data, 200, setCookie ? { 'Set-Cookie': setCookie } : {});
      }

      if (path === '/api/v2/jwgl/score/list' || path === '/api/score/list') {
        const { session, setCookie } = await requireJwgl(request);
        const resp = await fetchJwglUpstream('/student/termGPA', { semester: url.searchParams.get('semester') ?? '' }, session.token, config.jwglDeps);
        return jsonResp(resp.data, 200, setCookie ? { 'Set-Cookie': setCookie } : {});
      }

      if (path.startsWith('/api/v2/jwgl/proxy/') || path.startsWith('/api/proxy/')) {
        const sub = path.replace(/^\/api\/(?:v2\/jwgl\/)?proxy\//, '');
        if (!ALLOWED_PROXY_PATHS.has(sub)) {
          throw new CampusError('domain-forbidden', `白名单拒绝透传未登记路径：${sub}`, 403);
        }
        const { session, setCookie } = await requireJwgl(request);
        const params: Record<string, string> = {};
        url.searchParams.forEach((v, k) => { params[k] = v; });
        const resp = await fetchJwglUpstream(`/${sub}`, params, session.token, config.jwglDeps);
        return jsonResp(resp.data, 200, setCookie ? { 'Set-Cookie': setCookie } : {});
      }

      // ==================== UCLOUD ROUTES (v2 + YouXam/ucloud + bupt-api-collected + dsh compat) ====================
      if ((path === '/api/v2/ucloud/verify' || path === '/dsh-bupt-ucloud/verify') && method === 'POST') {
        const userinfo = await requireUcloud(request);
        return jsonResp({
          verified: true,
          userId: userinfo.user_id,
          realName: userinfo.real_name ?? '',
          roles: (userinfo.roles ?? []).map((r) => r.roleName),
        });
      }

      if (path === '/api/v2/ucloud/login/complete' && method === 'POST') {
        const basic = parseBasicAuth(request.headers.get('authorization'));
        if (!basic) throw new CampusError('missing-username', '需要 Basic Auth', 401);
        const body = await readJsonBody(request);
        const captchaId = String(body.captchaId ?? '').trim();
        const captcha = String(body.captcha ?? '').trim();
        if (!captchaId || !captcha) throw new CampusError('invalid-arguments', 'captchaId 与 captcha 必填', 400);
        const pending = await config.storage.getPendingCaptcha(captchaId);
        const uHash = hashUsername(basic.username, pepper);
        if (!pending || pending.usernameHash !== uHash) {
          throw new CampusError('captcha-expired', '验证码会话不存在或已过期（5 分钟）', 410);
        }
        await config.storage.deletePendingCaptcha(captchaId);
        const userinfo = await submitCasAndExchangeToken(pending, basic.username, basic.password, captcha, config.ucloudDeps);
        await config.storage.putEncryptedToken(uHash, encryptJsonAesGcm(userinfo, config.encryptionKey));
        return jsonResp({ verified: true, userId: userinfo.user_id, realName: userinfo.real_name ?? '' });
      }

      if (path === '/api/v2/ucloud/going-site' || path === '/api/appucloud/goingSite') {
        const userinfo = await requireUcloud(request);
        const siteIds = (url.searchParams.get('siteIds') ?? '').split(',').map((s) => s.trim()).filter(Boolean);
        return jsonResp(await getGoingSites(userinfo, siteIds, config.ucloudDeps));
      }

      if (path === '/api/v2/ucloud/undone' || path === '/undoneList' || path === '/api/appucloud/undoneList') {
        const userinfo = await requireUcloud(request);
        return jsonResp(await getUndoneListTriaged(userinfo, config.storage.homeworkCache, config.ucloudDeps));
      }

      if (path === '/api/v2/ucloud/works') {
        const userinfo = await requireUcloud(request);
        const filterRaw = url.searchParams.get('filter');
        const filter = filterRaw === 'submitted' || filterRaw === 'unsubmitted' ? filterRaw : 'all';
        const course = url.searchParams.get('course') ?? '';
        return jsonResp(await listAllWorksPatrol(userinfo, filter, course, config.ucloudDeps));
      }

      if (path === '/api/v2/ucloud/homework' || path === '/homework' || path === '/api/appucloud/homework') {
        const id = url.searchParams.get('id')?.trim();
        if (!id) throw new CampusError('invalid-arguments', '缺少参数 id', 400);
        const userinfo = await requireUcloud(request);
        return jsonResp(await getHomeworkDetailAggregated(userinfo, id, config.storage.homeworkCache, config.ucloudDeps));
      }

      if (path === '/api/v2/ucloud/search' || path === '/search') {
        const id = url.searchParams.get('id')?.trim();
        const keyword = url.searchParams.get('keyword')?.trim();
        if (!id || !keyword) throw new CampusError('invalid-arguments', 'id 与 keyword 必填', 400);
        const userinfo = await requireUcloud(request);
        const found = await searchCourseByKeyword(userinfo, id, keyword, config.ucloudDeps);
        if (found) await config.storage.homeworkCache.setBatch([{ id, info: found, activityName: keyword }]);
        return jsonResp({ found: Boolean(found), course: found });
      }

      if (path === '/api/v2/ucloud/cache' || path === '/cache' || path === '/api/appucloud/cache') {
        const id = url.searchParams.get('id')?.trim();
        if (!id) throw new CampusError('invalid-arguments', '缺少 id', 400);
        const hit = await config.storage.homeworkCache.get(id);
        if (!hit) return jsonResp({ error: { code: 'not-found', message: '缓存未命中' } }, 404);
        return jsonResp({ id, info: hit });
      }

      if ((path === '/api/v2/ucloud/upload' || path === '/upload' || path === '/api/appucloud/upload') && method === 'POST') {
        const userinfo = await requireUcloud(request);
        const body = await readJsonBody(request);
        const fileUrl = String(body.url ?? '').trim();
        if (!fileUrl) throw new CampusError('invalid-arguments', 'url 必填', 400);
        const res = await uploadFromRemoteUrl(
          userinfo,
          { url: fileUrl, filename: body.filename, mimeType: body.mime_type ?? body.mimeType },
          config.ucloudDeps,
        );
        return jsonResp(res);
      }

      if ((path === '/api/v2/ucloud/submit' || path === '/submit' || path === '/api/appucloud/submit') && method === 'POST') {
        const userinfo = await requireUcloud(request);
        const body = await readJsonBody(request);
        const assignmentId = String(body.assignmentId ?? '').trim();
        if (!assignmentId) throw new CampusError('invalid-arguments', 'assignmentId 必填', 400);
        const res = await submitHomework(
          userinfo,
          {
            assignmentId,
            assignmentContent: String(body.assignmentContent ?? ''),
            attachmentIds: Array.isArray(body.attachmentIds) ? body.attachmentIds.map(String) : [],
          },
          config.ucloudDeps,
        );
        return jsonResp(res);
      }

      return jsonResp({ error: { code: 'not-found', message: `未知路由 ${method} ${path}` } }, 404);
    } catch (err) {
      if (err instanceof CampusError) {
        return jsonResp({ error: { code: err.code, message: err.message, details: err.details } }, err.status);
      }
      return jsonResp({ error: { code: 'upstream-error', message: '网关内部错误' } }, 500);
    }
  };
}
