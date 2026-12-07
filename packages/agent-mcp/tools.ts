import { randomBytes } from 'node:crypto';
import { CampusError, jsonSafe } from '../campus-core/errors.ts';
import {
  encodeJwglPassword,
  fetchJwglUpstream,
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
  type CasPendingSession,
  type HomeworkCache,
  type UcloudDeps,
  type UcloudUserInfo,
} from '../campus-core/ucloud.ts';

export interface AgentToolDefinition {
  name: string;
  description: string;
  isConcurrencySafe: boolean;
  execute(args: Record<string, any>): Promise<Record<string, unknown>>;
}

export interface AgentCredentials {
  username: string;
  password: string;
  ocrToken?: string;
}

export interface AgentContext {
  credentials: () => AgentCredentials;
  cache?: HomeworkCache;
  jwglDeps?: FetchDeps;
  ucloudDeps?: UcloudDeps;
}

/**
 * Full 13-Tool MCP / DSH Agent Registry:
 * - 8 exact dsh-bupt-ucloud tools (ucloud_account, ucloud_login, ucloud_undone_list, ucloud_works,
 *   ucloud_homework, ucloud_search, ucloud_upload, ucloud_submit)
 * - 1 real-time class tool (ucloud_going_site)
 * - 4 JWGL campus tools (jwgl_timetable, jwgl_exams, jwgl_grades, jwgl_classrooms)
 */
export function createCampusAgentTools(ctx: AgentContext): AgentToolDefinition[] {
  const pendingCaptchas = new Map<string, { session: CasPendingSession; expiresAt: number }>();
  let cachedUcloud: UcloudUserInfo | null = null;
  let cachedJwglToken: string | null = null;

  const nowMs = () => (ctx.ucloudDeps?.nowMs ?? Date.now)();

  async function ensureUcloud(force = false): Promise<UcloudUserInfo> {
    const { username, password, ocrToken } = ctx.credentials();
    if (!username) throw new CampusError('missing-username', '未配置学号', 400);
    if (!password) throw new CampusError('missing-password', '未配置密码', 400);
    if (!force && cachedUcloud && !isJwtExpired(cachedUcloud.refresh_token, 60, nowMs())) {
      if (!isJwtExpired(cachedUcloud.access_token, 60, nowMs())) return cachedUcloud;
      try {
        cachedUcloud = await refreshUcloudToken(cachedUcloud.refresh_token, undefined, ctx.ucloudDeps);
        return cachedUcloud;
      } catch {
        // Re-login below
      }
    }
    const started = await beginUcloudLogin(username, password, ocrToken, ctx.ucloudDeps);
    if (started.kind === 'captcha') {
      const captchaId = randomBytes(4).toString('hex');
      pendingCaptchas.set(captchaId, { session: started.session, expiresAt: nowMs() + 5 * 60_000 });
      throw new CampusError('captcha-required', `需要验证码，请读取图片后调用 ucloud_login(captchaId="${captchaId}")`, 428, {
        captchaId,
        imageBase64: started.imageBase64,
      });
    }
    cachedUcloud = started.userinfo;
    return cachedUcloud;
  }

  async function ensureJwglToken(): Promise<string> {
    if (cachedJwglToken) return cachedJwglToken;
    const { username, password } = ctx.credentials();
    if (!username || !password) throw new CampusError('missing-username', '未配置教务学号或密码', 400);
    const resp = await fetchJwglUpstream(
      '/login',
      { userNo: username, pwd: encodeJwglPassword(password), encode: '1', captchaData: '', codeVal: '' },
      undefined,
      ctx.jwglDeps,
    );
    const tok = resp.data?.data?.token;
    if ((resp.data?.code === 1 || resp.data?.code === '1') && tok) {
      cachedJwglToken = String(tok);
      return cachedJwglToken;
    }
    throw new CampusError('bad-credentials', resp.data?.msg ?? '移动教务登录失败', 401);
  }

  const rawTools: AgentToolDefinition[] = [
    {
      name: 'ucloud_account',
      description: 'Report configured BUPT UCloud account and optionally verify credentials.',
      isConcurrencySafe: true,
      async execute(args) {
        const creds = ctx.credentials();
        const configured = Boolean(creds.username && creds.password);
        if (args.verify !== true) {
          return { configured, username: creds.username, ocrTokenConfigured: Boolean(creds.ocrToken), verified: false };
        }
        try {
          const info = await ensureUcloud(true);
          return {
            configured: true,
            verified: true,
            userId: info.user_id,
            realName: info.real_name ?? '',
            roles: (info.roles ?? []).map((r) => r.roleName),
            accessTokenValid: !isJwtExpired(info.access_token, 60, nowMs()),
          };
        } catch (err) {
          if (err instanceof CampusError && err.code === 'captcha-required') {
            return { configured: true, verified: false, captchaRequired: true, ...err.details };
          }
          throw err;
        }
      },
    },
    {
      name: 'ucloud_login',
      description: 'Complete a pending CAS captcha login within 5 minutes.',
      isConcurrencySafe: false,
      async execute(args) {
        const captchaId = String(args.captchaId ?? '').trim();
        const captcha = String(args.captcha ?? '').trim();
        if (!captchaId || !captcha) throw new CampusError('invalid-arguments', 'captchaId 与 captcha 必填', 400);
        const pending = pendingCaptchas.get(captchaId);
        if (!pending || pending.expiresAt <= nowMs()) {
          pendingCaptchas.delete(captchaId);
          throw new CampusError('captcha-expired', '验证码会话不存在或已超过 5 分钟有效期', 410);
        }
        pendingCaptchas.delete(captchaId);
        const { username, password } = ctx.credentials();
        cachedUcloud = await submitCasAndExchangeToken(pending.session, username, password, captcha, ctx.ucloudDeps);
        return { verified: true, userId: cachedUcloud.user_id, realName: cachedUcloud.real_name ?? '' };
      },
    },
    {
      name: 'ucloud_undone_list',
      description: 'List unfinished activities with 24h urgent section and expired-blocked separation.',
      isConcurrencySafe: true,
      async execute() {
        const userinfo = await ensureUcloud();
        return await getUndoneListTriaged(userinfo, ctx.cache, ctx.ucloudDeps);
      },
    },
    {
      name: 'ucloud_works',
      description: 'Walk all current courses and split submitted vs unsubmitted assignments.',
      isConcurrencySafe: true,
      async execute(args) {
        const userinfo = await ensureUcloud();
        const filter = args.filter === 'submitted' || args.filter === 'unsubmitted' ? args.filter : 'all';
        return await listAllWorksPatrol(userinfo, filter, String(args.course ?? ''), ctx.ucloudDeps);
      },
    },
    {
      name: 'ucloud_homework',
      description: 'Read one homework detail, optionally dumping raw fields filtered by substring.',
      isConcurrencySafe: true,
      async execute(args) {
        const id = String(args.activityId ?? '').trim();
        if (!id) throw new CampusError('invalid-arguments', 'activityId 不能为空', 400);
        const userinfo = await ensureUcloud();
        const detail = await getHomeworkDetailAggregated(userinfo, id, ctx.cache, ctx.ucloudDeps);
        if (args.raw === true) {
          const filters: string[] = Array.isArray(args.fields) ? args.fields.map(String) : [];
          const filtered: Record<string, unknown> = {};
          for (const k of Object.keys(detail).sort()) {
            if (filters.length === 0 || filters.some((f) => k.includes(f))) {
              filtered[k] = (detail as any)[k];
            }
          }
          return { activityId: id, raw: filtered };
        }
        return detail;
      },
    },
    {
      name: 'ucloud_search',
      description: 'Reverse-search which course owns an activity by keyword.',
      isConcurrencySafe: true,
      async execute(args) {
        const id = String(args.activityId ?? '').trim();
        const keyword = String(args.keyword ?? '').trim();
        if (!id || !keyword) throw new CampusError('invalid-arguments', 'activityId 和 keyword 必填', 400);
        const userinfo = await ensureUcloud();
        const course = await searchCourseByKeyword(userinfo, id, keyword, ctx.ucloudDeps);
        return { activityId: id, found: Boolean(course), course };
      },
    },
    {
      name: 'ucloud_upload',
      description: 'Upload attachment from safe HTTPS URL (<=100MB) and return resourceId for confirmation.',
      isConcurrencySafe: true,
      async execute(args) {
        const url = String(args.url ?? '').trim();
        if (!url) throw new CampusError('invalid-arguments', '请提供远程 url', 400);
        const userinfo = await ensureUcloud();
        return await uploadFromRemoteUrl(userinfo, { url, filename: args.filename, mimeType: args.mimeType }, ctx.ucloudDeps);
      },
    },
    {
      name: 'ucloud_submit',
      description: 'Submit personal assignment after explicit user confirmation.',
      isConcurrencySafe: false,
      async execute(args) {
        const assignmentId = String(args.assignmentId ?? '').trim();
        if (!assignmentId) throw new CampusError('invalid-arguments', 'assignmentId 不能为空', 400);
        const userinfo = await ensureUcloud();
        return await submitHomework(
          userinfo,
          { assignmentId, assignmentContent: args.content, attachmentIds: args.attachmentIds },
          ctx.ucloudDeps,
        );
      },
    },
    {
      name: 'ucloud_going_site',
      description: 'Query currently ongoing classes on UCloud.',
      isConcurrencySafe: true,
      async execute(args) {
        const userinfo = await ensureUcloud();
        const siteIds = Array.isArray(args.siteIds) ? args.siteIds.map(String) : undefined;
        return await getGoingSites(userinfo, siteIds, ctx.ucloudDeps);
      },
    },
    {
      name: 'jwgl_timetable',
      description: 'Query personal timetable for a given week from JWGL.',
      isConcurrencySafe: true,
      async execute(args) {
        const token = await ensureJwglToken();
        const resp = await fetchJwglUpstream('/student/curriculum', { week: args.week ?? 1 }, token, ctx.jwglDeps);
        return resp.data;
      },
    },
    {
      name: 'jwgl_exams',
      description: 'Query exam arrangements from JWGL.',
      isConcurrencySafe: true,
      async execute() {
        const token = await ensureJwglToken();
        const resp = await fetchJwglUpstream('/student/examinationArrangement', {}, token, ctx.jwglDeps);
        return resp.data;
      },
    },
    {
      name: 'jwgl_grades',
      description: 'Query term grades and GPA from JWGL.',
      isConcurrencySafe: true,
      async execute(args) {
        const token = await ensureJwglToken();
        const resp = await fetchJwglUpstream('/student/termGPA', { semester: args.semester ?? '' }, token, ctx.jwglDeps);
        return resp.data;
      },
    },
    {
      name: 'jwgl_classrooms',
      description: 'Query today empty classrooms for Xitucheng (01) or Shahe (04).',
      isConcurrencySafe: true,
      async execute(args) {
        const token = await ensureJwglToken();
        const campusId = args.campusId === '04' ? '04' : '01';
        const resp = await fetchJwglUpstream('/todayClassrooms', { campusId }, token, ctx.jwglDeps);
        const list = Array.isArray(resp.data?.data) ? resp.data.data.map(normalizeTodayClassroomItem) : [];
        return { campusId, slots: list };
      },
    },
  ];

  // Wrap every tool exit with lossless jsonSafe() normalization (undefined -> null)
  return rawTools.map((tool) => ({
    ...tool,
    async execute(args) {
      const res = await tool.execute(args);
      return jsonSafe(res) as Record<string, unknown>;
    },
  }));
}
