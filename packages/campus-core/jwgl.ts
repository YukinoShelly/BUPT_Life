import { createCipheriv } from 'node:crypto';
import { CampusError } from './errors.ts';

export const JWGL_API_BASE = 'https://jwglweixin.bupt.edu.cn/bjyddx';
const JWGL_AES_KEY = 'qzkj1kjghd=876&*';

export const CLASSROOM_CAMPUSES = [
  { campusId: '01', campusName: '西土城校区' },
  { campusId: '04', campusName: '沙河校区' },
] as const;

export const ALLOWED_PROXY_PATHS = new Set([
  'teachingWeek',
  'Get_sjkbms',
  'student/curriculum',
  'student/examinationArrangement',
  'currentTerm',
  'student/termGPA',
  'todayClassrooms',
]);

export interface FetchDeps {
  fetch?: typeof globalThis.fetch;
  signal?: AbortSignal;
  jwglBaseUrl?: string;
}

/** Exact byte-for-byte JWGL password encoder: JSON.stringify -> AES-128-ECB/PKCS7 -> double Base64. */
export function encodeJwglPassword(password: string): string {
  const cipher = createCipheriv('aes-128-ecb', Buffer.from(JWGL_AES_KEY, 'utf8'), null);
  cipher.setAutoPadding(true);
  const encrypted = Buffer.concat([
    cipher.update(Buffer.from(JSON.stringify(password), 'utf8')),
    cipher.final(),
  ]);
  return Buffer.from(encrypted.toString('base64'), 'ascii').toString('base64');
}

export async function fetchJwglUpstream(
  path: string,
  params: Record<string, string | number | undefined | null>,
  token?: string,
  deps: FetchDeps = {},
): Promise<{ status: number; data: any }> {
  const fetchImpl = deps.fetch ?? globalThis.fetch;
  const base = (deps.jwglBaseUrl ?? JWGL_API_BASE).replace(/\/$/, '');
  const url = new URL(`${base}${path.startsWith('/') ? path : `/${path}`}`);
  const isLogin = path === '/login';
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null && (String(v) !== '' || isLogin)) {
      url.searchParams.set(k, String(v));
    }
  }
  const headers: Record<string, string> = {
    Accept: 'application/json, text/plain, */*',
    'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
    Origin: 'https://jwglweixin.bupt.edu.cn',
    Referer: 'https://jwglweixin.bupt.edu.cn/',
  };
  if (token) headers.token = token;

  const resp = await fetchImpl(url.toString(), {
    method: 'POST',
    headers,
    signal: deps.signal,
  });
  let payload: any;
  try {
    payload = await resp.json();
  } catch {
    throw new CampusError(
      resp.status === 401 || resp.status === 403 ? 'session-expired' : 'upstream-error',
      `移动教务返回非 JSON（HTTP ${resp.status}）`,
      resp.status === 401 || resp.status === 403 ? 401 : 502,
    );
  }
  return { status: resp.status, data: payload };
}

export function normalizeTodayClassroomItem(item: Record<string, unknown>) {
  const rawRooms = item.CLASSROOMS ?? item.classrooms;
  const classrooms = Array.isArray(rawRooms)
    ? rawRooms.map((r) => String(r).trim()).filter(Boolean)
    : typeof rawRooms === 'string'
      ? rawRooms.split(',').map((r) => r.trim()).filter(Boolean)
      : [];
  return {
    nodeName: String(item.NODENAME ?? item.nodeName ?? ''),
    nodeTime: String(item.NODETIME ?? item.nodeTime ?? ''),
    classrooms,
    classroomCount: classrooms.length,
    previewClassrooms: classrooms.slice(0, 6),
    raw: item,
  };
}

function escapeIcsText(text: string): string {
  return text
    .replace(/\\/g, '\\\\')
    .replace(/\r\n|\r|\n/g, '\\n')
    .replace(/;/g, '\\;')
    .replace(/,/g, '\\,');
}

function foldIcsLine(line: string): string {
  const encoder = new TextEncoder();
  let out = '';
  let bytes = 0;
  for (const ch of line) {
    const w = encoder.encode(ch).byteLength;
    if (bytes + w > 75) {
      out += '\r\n ';
      bytes = 1;
    }
    out += ch;
    bytes += w;
  }
  return out;
}

export async function generateJwglIcs(
  token: string,
  kbjcmsid?: string,
  deps: FetchDeps = {},
): Promise<string> {
  const weeksResp = await fetchJwglUpstream('/teachingWeek', {}, token, deps);
  const weeksRaw = Array.isArray(weeksResp.data?.data) ? weeksResp.data.data : [];
  const weeks: number[] = weeksRaw
    .map((w: any) => Number(w?.week ?? w?.weekNumber ?? w?.zc))
    .filter((n: number) => Number.isInteger(n) && n > 0 && n <= 60);

  if (weeks.length === 0) {
    throw new CampusError('parse-error', '学校未返回有效教学周', 502);
  }

  const lines: string[] = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//BUPT Life v2//JWGL Timetable//ZH-CN',
    'CALSCALE:GREGORIAN',
    'METHOD:PUBLISH',
  ];

  for (const week of weeks) {
    const weekResp = await fetchJwglUpstream('/student/curriculum', { week, kbjcmsid }, token, deps);
    const payload = Array.isArray(weekResp.data?.data) ? weekResp.data.data[0] : null;
    if (!payload) continue;

    const dateMap = new Map<string, string>();
    for (const d of Array.isArray(payload.date) ? payload.date : []) {
      if (d?.xqid && d?.mxrq) dateMap.set(String(d.xqid), String(d.mxrq));
    }

    const courses = Array.isArray(payload.courses) ? payload.courses : [];
    for (const c of courses) {
      const date = dateMap.get(String(c?.weekDay ?? c?.xqid ?? ''));
      const startTime = String(c?.startTime ?? c?.kssj ?? '');
      const endTime = String(c?.endTIme ?? c?.endTime ?? c?.jssj ?? '');
      if (!date || !startTime || !endTime) continue;

      const [y, m, d] = date.split('-');
      const [sh, sm] = startTime.split(':');
      const [eh, em] = endTime.split(':');
      const summary = escapeIcsText(String(c?.courseName ?? c?.kcmc ?? '课程'));
      const location = escapeIcsText(String(c?.location ?? c?.classroomName ?? ''));
      const uid = `${c?.jx0404id ?? summary}-${date}-${startTime}`.replace(/\s+/g, '');

      lines.push('BEGIN:VEVENT');
      lines.push(foldIcsLine(`UID:${escapeIcsText(uid)}`));
      lines.push(foldIcsLine(`SUMMARY:${summary}`));
      if (location) lines.push(foldIcsLine(`LOCATION:${location}`));
      lines.push(`DTSTART;TZID=Asia/Shanghai:${y}${m}${d}T${sh}${sm}00`);
      lines.push(`DTEND;TZID=Asia/Shanghai:${y}${m}${d}T${eh}${em}00`);
      lines.push('END:VEVENT');
    }
  }
  lines.push('END:VCALENDAR');
  return lines.join('\r\n') + '\r\n';
}
