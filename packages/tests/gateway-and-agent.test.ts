import test from 'node:test';
import assert from 'node:assert/strict';
import { CampusError, redactLog } from '../campus-core/errors.ts';
import { encodeJwglPassword } from '../campus-core/jwgl.ts';
import { createGatewayHandler } from '../gateway/app.ts';
import { MemoryGatewayStorage } from '../gateway/storage.ts';
import { createCampusAgentTools } from '../agent-mcp/tools.ts';

function fakeJwt(expSec: number): string {
  const h = Buffer.from(JSON.stringify({ alg: 'HS256' })).toString('base64url');
  const p = Buffer.from(JSON.stringify({ exp: expSec })).toString('base64url');
  return `${h}.${p}.sig`;
}

function basicHeader(user: string, pass: string): string {
  return `Basic ${Buffer.from(`${user}:${pass}`).toString('base64')}`;
}

function makeMockFetch(options: {
  requireCaptcha?: boolean;
  ocrFails?: boolean;
  failCourseId?: string;
  nowSec?: number;
} = {}) {
  const nowSec = options.nowSec ?? 1_800_000_000;
  let uploadCalls = 0;

  const mockFetch: typeof globalThis.fetch = async (input, init) => {
    const urlStr = typeof input === 'string' ? input : input instanceof URL ? input.toString() : input.url;
    const url = new URL(urlStr);
    const method = (init?.method ?? 'GET').toUpperCase();

    // ---- JWGL upstream ----
    if (url.hostname === 'jwglweixin.bupt.edu.cn') {
      if (url.pathname.endsWith('/login')) {
        const expectedPwd = encodeJwglPassword('correctPass!');
        if (url.searchParams.get('userNo') === '2099000001' && url.searchParams.get('pwd') === expectedPwd) {
          return Response.json({ code: 1, msg: 'ok', data: { token: 'jwgl_tok_1', name: '测试同学' } });
        }
        return Response.json({ code: 0, msg: '学号或密码错误' });
      }
      if (url.pathname.endsWith('/teachingWeek')) {
        return Response.json({ code: 1, data: [{ week: '1' }] });
      }
      if (url.pathname.endsWith('/student/curriculum')) {
        return Response.json({
          code: 1,
          data: [{
            date: [{ xqid: '1', mxrq: '2026-09-07' }],
            courses: [{ jx0404id: 'c1', courseName: '计算机网络', location: '教3-201', weekDay: '1', startTime: '09:50', endTIme: '11:25' }],
          }],
        });
      }
      if (url.pathname.endsWith('/todayClassrooms')) {
        return Response.json({
          code: 1,
          data: [{ NODENAME: '第1-2节', NODETIME: '08:00-09:35', CLASSROOMS: '教3-101,教3-102' }],
        });
      }
      if (url.pathname.endsWith('/currentTerm')) {
        return Response.json({ code: 1, data: { term: '2026-2027-1' } });
      }
      if (url.pathname.endsWith('/student/examinationArrangement')) {
        return Response.json({ code: 1, data: [{ examId: 'ex1', courseName: '计算机网络', examDate: '2026-12-20' }] });
      }
      if (url.pathname.endsWith('/student/termGPA')) {
        return Response.json({ code: 1, data: [{ courseName: '数据结构', score: '94', credit: '4.0' }] });
      }
    }

    // ---- CAS upstream ----
    if (url.hostname === 'auth.bupt.edu.cn') {
      if (url.pathname.endsWith('/captcha')) {
        return new Response(new Uint8Array([137, 80, 78, 71]), { status: 200 });
      }
      if (method === 'GET') {
        const capJs = options.requireCaptcha ? `config.captcha = { id: 'cap_77' };` : '';
        return new Response(`<input name="execution" value="exec_123" />${capJs}`, {
          status: 200,
          headers: { 'set-cookie': 'JSESSIONID=cas_sid_1; Path=/' },
        });
      }
      if (method === 'POST') {
        const body = String(init?.body ?? '');
        const params = new URLSearchParams(body);
        if (params.get('username') === '2099000001' && params.get('password') === 'correctPass!') {
          if (options.requireCaptcha && params.get('captcha') !== 'BUPT') {
            return new Response('<div class="alert alert-danger" id="errorDiv"><p>Invalid credentials.</p></div>', { status: 401 });
          }
          return new Response(null, {
            status: 302,
            headers: { location: 'https://ucloud.bupt.edu.cn/?ticket=ST-mock-9988' },
          });
        }
        return new Response('Unauthorized', { status: 401 });
      }
    }

    // ---- Optional OCR upstream ----
    if (url.hostname === 'ocr.byrdocs.org') {
      if (options.ocrFails) throw new Error(`Connection refused to ${urlStr}`);
      return Response.json({ text: 'BUPT' });
    }

    // ---- UCloud upstream ----
    if (url.hostname === 'apiucloud.bupt.edu.cn') {
      if (url.pathname === '/ykt-basics/oauth/token') {
        return Response.json({
          user_id: '1001',
          user_name: '2099000001',
          real_name: '测试同学',
          access_token: fakeJwt(nowSec + 3600),
          refresh_token: fakeJwt(nowSec + 86400),
        });
      }
      if (url.pathname === '/ykt-basics/userroledomaindept/listByUserId') {
        return Response.json({ data: [{ id: 'JS005:1528', roleName: '学生' }] });
      }
      if (url.pathname === '/ykt-site/site/list/student/current') {
        return Response.json({
          success: true,
          data: {
            records: [
              { id: '1902837465102938471', siteName: '计算机网络', teachers: [{ name: '张教授' }] },
              { id: '1902837465102938472', siteName: '故障课程', teachers: [{ name: '王老师' }] },
            ],
          },
        });
      }
      if (url.pathname === '/blade-chat/web/chat/myCourse') {
        return Response.json({
          success: true,
          data: [{ siteId: '1902837465102938471', startTime: '09:50', endTime: '11:25' }],
        });
      }
      if (url.pathname === '/ykt-site/site/student/undone') {
        return Response.json({
          success: true,
          data: {
            undoneNum: 2,
            undoneList: [
              { activityId: '1987654321098765401', activityName: '实验三', type: 3, endTime: '2026-12-07 23:59:00' },
              { activityId: '1987654321098765406', activityName: '过期不可补交', type: 3, endTime: '2026-12-01 23:59:00' },
            ],
          },
        });
      }
      if (url.pathname === '/ykt-site/work/student/list') {
        const body = JSON.parse(String(init?.body ?? '{}'));
        if (options.failCourseId && body.siteId === options.failCourseId) {
          return new Response('Upstream error', { status: 500 });
        }
        if (body.siteId === '1902837465102938471') {
          return Response.json({
            success: true,
            data: {
              records: [
                { id: '1987654321098765401', assignmentTitle: '实验三', assignmentStatus: 99, assignmentEndTime: '2026-12-07 23:59:00' },
                { id: '1987654321098765407', assignmentTitle: '实验二', assignmentStatus: 0, submitTime: '2026-12-02 18:00:00' },
              ],
            },
          });
        }
        return Response.json({ success: true, data: { records: [] } });
      }
      if (url.pathname === '/ykt-site/work/detail') {
        const id = url.searchParams.get('assignmentId');
        if (id === '1987654321098765406') {
          return Response.json({ success: true, data: { id, assignmentTitle: '过期不可补交', isOvertimeCommit: 1, assignmentStatus: 99 } });
        }
        return Response.json({ success: true, data: { id, assignmentTitle: '实验三', isOvertimeCommit: 0, assignmentStatus: 99 } });
      }
      if (url.pathname === '/ykt-site/work/submit-view') {
        return Response.json({ success: true, data: { assignmentComment: '教师评语合并成功' } });
      }
      if (url.pathname === '/blade-source/resource/upload/biz') {
        uploadCalls++;
        return Response.json({ success: true, data: `res_up_${uploadCalls}` });
      }
      if (url.pathname === '/blade-source/resource/preview-url') {
        return Response.json({ success: true, data: { previewUrl: 'https://apiucloud.bupt.edu.cn/preview/ok' } });
      }
      if (url.pathname === '/ykt-site/work/submit') {
        return Response.json({ success: true, msg: 'ok' });
      }
    }

    // ---- Remote file download for /upload tests ----
    if (url.hostname === 'files.example.org') {
      if (url.pathname === '/small.pdf') {
        return new Response(new Uint8Array([1, 2, 3, 4]), { status: 200 });
      }
      if (url.pathname === '/huge.bin') {
        return new Response(new Uint8Array(4096), { status: 200 });
      }
    }

    return new Response('Not Found', { status: 404 });
  };

  return { mockFetch, getUploadCalls: () => uploadCalls };
}

// =========================================================================
// 1. GATEWAY JWGL POSITIVE & NEGATIVE TESTS
// =========================================================================
test('Gateway JWGL positive flow (login -> cookie -> classrooms -> ics -> whitelist proxy -> logout) & negative rejections', async () => {
  const storage = new MemoryGatewayStorage();
  const { mockFetch } = makeMockFetch();
  const handle = createGatewayHandler({
    storage,
    encryptionKey: 'test-key-secret',
    jwglDeps: { fetch: mockFetch },
    ucloudDeps: { fetch: mockFetch },
  });

  // Negative: unauthenticated request -> 401
  const unauth = await handle(new Request('https://gw.test/api/classroom/today'));
  assert.equal(unauth.status, 401);

  // Negative: bad password -> 401
  const badLogin = await handle(new Request('https://gw.test/api/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ userNo: '2099000001', password: 'wrong' }),
  }));
  assert.equal(badLogin.status, 401);

  // Positive: login returns HttpOnly sid Cookie
  const login = await handle(new Request('https://gw.test/api/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ userNo: '2099000001', password: 'correctPass!' }),
  }));
  assert.equal(login.status, 200);
  const setCookie = login.headers.get('set-cookie') ?? '';
  assert.match(setCookie, /sid=[a-f0-9]{32}/);
  const sidCookie = setCookie.split(';')[0];

  // Positive: empty classrooms normalized
  const roomsResp = await handle(new Request('https://gw.test/api/classroom/today?campusId=01', {
    headers: { Cookie: sidCookie },
  }));
  assert.equal(roomsResp.status, 200);
  const roomsJson = (await roomsResp.json()) as any;
  assert.equal(roomsJson.query.campusName, '西土城校区');
  assert.equal(roomsJson.data[0].classroomCount, 2);

  // Positive: dynamic .ics calendar export
  const icsResp = await handle(new Request('https://gw.test/api/timetable/ics', {
    headers: { Cookie: sidCookie },
  }));
  assert.equal(icsResp.status, 200);
  assert.match(icsResp.headers.get('content-type') ?? '', /text\/calendar/);
  const icsText = await icsResp.text();
  assert.ok(icsText.includes('BEGIN:VCALENDAR'));
  assert.ok(icsText.includes('SUMMARY:计算机网络'));

  // Positive: whitelisted proxy allowed
  const proxyOk = await handle(new Request('https://gw.test/api/proxy/currentTerm', {
    headers: { Cookie: sidCookie },
  }));
  assert.equal(proxyOk.status, 200);

  // Negative: non-whitelisted proxy blocked with 403 domain-forbidden
  const proxyBlocked = await handle(new Request('https://gw.test/api/proxy/admin/dropAll', {
    headers: { Cookie: sidCookie },
  }));
  assert.equal(proxyBlocked.status, 403);
  assert.equal(((await proxyBlocked.json()) as any).error.code, 'domain-forbidden');

  // Positive + Negative: logout invalidates sid Cookie
  await handle(new Request('https://gw.test/api/logout', { method: 'POST', headers: { Cookie: sidCookie } }));
  const afterLogout = await handle(new Request('https://gw.test/api/classroom/today', {
    headers: { Cookie: sidCookie },
  }));
  assert.equal(afterLogout.status, 401);
});

// =========================================================================
// 2. GATEWAY UCLOUD POSITIVE & NEGATIVE TESTS (ZERO PLAINTEXT PASSWORD, SSRF, SIZE CAP, CAPTCHA)
// =========================================================================
test('Gateway UCloud positive (goingSite, undone triage, cache, works, detail, upload, submit) & security negative guards', async () => {
  const fixedNowMs = Date.parse('2026-12-07T10:00:00+08:00');
  const storage = new MemoryGatewayStorage(() => fixedNowMs);
  const { mockFetch } = makeMockFetch({ failCourseId: '1902837465102938472', nowSec: Math.floor(fixedNowMs / 1000) });
  const handle = createGatewayHandler({
    storage,
    encryptionKey: 'super-secret-enc-key',
    ucloudDeps: { fetch: mockFetch, nowMs: () => fixedNowMs, maxUploadBytes: 1024 },
  });
  const auth = { Authorization: basicHeader('2099000001', 'correctPass!') };

  // Positive: goingSite
  const goingResp = await handle(new Request('https://gw.test/api/appucloud/goingSite', { headers: auth }));
  assert.equal(goingResp.status, 200);
  const going = (await goingResp.json()) as any;
  assert.equal(going.count, 1);
  assert.equal(going.list[0].courseName, '计算机网络');

  // Security assertion: ZERO plaintext password anywhere in persisted D1 token store!
  for (const [k, v] of storage.ucloudTokens.entries()) {
    assert.ok(!k.includes('2099000001'), 'username key must be salted hash');
    assert.ok(!v.includes('correctPass!'), 'plaintext password must NEVER be stored');
    assert.ok(!v.includes('eyJ'), 'token must be encrypted AES-256-GCM at rest');
  }

  // Positive: undoneList triages 24h urgent + expired blocked + populates cache
  const undoneResp = await handle(new Request('https://gw.test/undoneList', { headers: auth }));
  assert.equal(undoneResp.status, 200);
  const undone = (await undoneResp.json()) as any;
  assert.equal(undone.urgentCount, 1);
  assert.equal(undone.expiredBlockedCount, 1);
  assert.equal(undone.todoCount, 1);

  // Positive: cache hit
  const cacheResp = await handle(new Request('https://gw.test/cache?id=1987654321098765401'));
  assert.equal(cacheResp.status, 200);
  assert.equal(((await cacheResp.json()) as any).info.name, '计算机网络');

  // Positive: works patrol tolerates 1 failing course
  const worksResp = await handle(new Request('https://gw.test/api/v2/ucloud/works', { headers: auth }));
  assert.equal(worksResp.status, 200);
  const works = (await worksResp.json()) as any;
  assert.equal(works.submittedCount, 1);
  assert.equal(works.unsubmittedCount, 1);
  assert.equal(works.failures.length, 1);

  // Positive: homework detail merges detail + submit-view
  const hwResp = await handle(new Request('https://gw.test/homework?id=1987654321098765401', { headers: auth }));
  assert.equal(hwResp.status, 200);
  assert.equal(((await hwResp.json()) as any).assignmentComment, '教师评语合并成功');

  // Negative: SSRF private IP blocked with 403
  const ssrfResp = await handle(new Request('https://gw.test/upload', {
    method: 'POST',
    headers: { ...auth, 'Content-Type': 'application/json' },
    body: JSON.stringify({ url: 'https://169.254.169.254/latest/meta-data' }),
  }));
  assert.equal(ssrfResp.status, 403);
  assert.equal(((await ssrfResp.json()) as any).error.code, 'domain-forbidden');

  // Negative: oversized remote file blocked with 413
  const hugeResp = await handle(new Request('https://gw.test/upload', {
    method: 'POST',
    headers: { ...auth, 'Content-Type': 'application/json' },
    body: JSON.stringify({ url: 'https://files.example.org/huge.bin' }),
  }));
  assert.equal(hugeResp.status, 413);
  assert.equal(((await hugeResp.json()) as any).error.code, 'file-too-large');

  // Positive: valid HTTPS upload + submit
  const upResp = await handle(new Request('https://gw.test/upload', {
    method: 'POST',
    headers: { ...auth, 'Content-Type': 'application/json' },
    body: JSON.stringify({ url: 'https://files.example.org/small.pdf' }),
  }));
  assert.equal(upResp.status, 200);
  const upJson = (await upResp.json()) as any;
  assert.equal(upJson.resourceId, 'res_up_1');

  const subResp = await handle(new Request('https://gw.test/submit', {
    method: 'POST',
    headers: { ...auth, 'Content-Type': 'application/json' },
    body: JSON.stringify({ assignmentId: '1987654321098765401', assignmentContent: 'ok', attachmentIds: [upJson.resourceId] }),
  }));
  assert.equal(subResp.status, 200);
  assert.equal(((await subResp.json()) as any).success, true);
});

// =========================================================================
// 3. 13 AI AGENT TOOLS POSITIVE & NEGATIVE TESTS (CAPTCHA 5-MIN HANDOFF, OCR SANITIZATION, LOSSLESS JSON)
// =========================================================================
test('13 AI Agent tools positive & negative (captcha handoff, 5m expiry, OCR token non-leakage, raw/fields, JWGL tools)', async () => {
  let clockMs = Date.parse('2026-12-07T10:00:00+08:00');
  const { mockFetch } = makeMockFetch({ requireCaptcha: true, nowSec: Math.floor(clockMs / 1000) });

  const tools = createCampusAgentTools({
    credentials: () => ({ username: '2099000001', password: 'correctPass!' }),
    jwglDeps: { fetch: mockFetch },
    ucloudDeps: { fetch: mockFetch, nowMs: () => clockMs, maxUploadBytes: 1024 },
  });
  assert.equal(tools.length, 13);
  const byName = new Map(tools.map((t) => [t.name, t]));

  // Captcha hand-off positive: verify returns captchaId + imageBase64
  const step1 = await byName.get('ucloud_account')!.execute({ verify: true });
  assert.equal(step1.captchaRequired, true);
  assert.ok(typeof step1.captchaId === 'string' && step1.captchaId.length > 0);
  assert.deepEqual(JSON.parse(JSON.stringify(step1)), step1); // lossless JSON!

  // Negative: wrong captcha rejected
  await assert.rejects(
    () => byName.get('ucloud_login')!.execute({ captchaId: step1.captchaId, captcha: 'WRONG' }),
    (e: any) => e instanceof CampusError && e.code === 'bad-credentials',
  );

  // Negative: expired captcha (> 5 min) rejected with captcha-expired
  const step2 = await byName.get('ucloud_account')!.execute({ verify: true });
  clockMs += 6 * 60_000;
  await assert.rejects(
    () => byName.get('ucloud_login')!.execute({ captchaId: step2.captchaId, captcha: 'BUPT' }),
    (e: any) => e instanceof CampusError && e.code === 'captcha-expired',
  );

  // Positive: valid captcha within 5 min completes login -> subsequent tools succeed!
  const step3 = await byName.get('ucloud_account')!.execute({ verify: true });
  const done = await byName.get('ucloud_login')!.execute({ captchaId: step3.captchaId, captcha: 'BUPT' });
  assert.equal(done.verified, true);

  // Positive: raw/fields inspector + goingSite + JWGL tools
  const rawHw = await byName.get('ucloud_homework')!.execute({ activityId: '1987654321098765401', raw: true, fields: ['Overtime'] });
  assert.equal((rawHw.raw as any).isOvertimeCommit, 0);
  assert.equal((rawHw.raw as any).assignmentTitle, undefined);

  const going = await byName.get('ucloud_going_site')!.execute({});
  assert.equal(going.count, 1);

  const exams = await byName.get('jwgl_exams')!.execute({});
  assert.equal((exams.data as any[]).length, 1);

  const rooms = await byName.get('jwgl_classrooms')!.execute({ campusId: '01' });
  assert.equal((rooms.slots as any[]).length, 1);

  // Negative: OCR failure MUST NEVER leak ocrToken into error message!
  const ocrFailMock = makeMockFetch({ requireCaptcha: true, ocrFails: true });
  const secretOcrToken = 'TOP_SECRET_OCR_TOKEN_XYZ';
  const ocrTools = createCampusAgentTools({
    credentials: () => ({ username: '2099000001', password: 'correctPass!', ocrToken: secretOcrToken }),
    ucloudDeps: { fetch: ocrFailMock.mockFetch },
  });
  await assert.rejects(
    () => ocrTools.find((t) => t.name === 'ucloud_account')!.execute({ verify: true }),
    (e: any) => e instanceof CampusError && e.code === 'ocr-failed' && !String(e.message).includes(secretOcrToken),
  );

  // Negative: log redactor masks secrets & student IDs
  const scrubbed = redactLog('user=2099000001 token=abc123 password=hello');
  assert.ok(!scrubbed.includes('abc123') && !scrubbed.includes('hello') && scrubbed.includes('2099****01'));
});
