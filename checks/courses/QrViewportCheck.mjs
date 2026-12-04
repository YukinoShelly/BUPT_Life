import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { mkdtemp, readFile, realpath, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';

const [scriptPath, executable = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe', fullPagePath] = process.argv.slice(2);
if (!scriptPath) {
  throw new Error('Usage: node QrViewportCheck.mjs <focused-script.js> [chrome.exe] [full-page-script.js]');
}

const origin = 'https://bupt-qr-fixture.test';
const officialOrigin = 'https://auth.bupt.edu.cn';
const desktopPath = '/authserver/cas/login-normal.html';
const viewport = [[320, 568], [360, 640], [390, 844], [640, 360], [640, 240]];
const profilePrefix = 'bupt-qr-chromium-';

async function fixtureScript(file) {
  const source = await readFile(file, 'utf8');
  assert(source.includes(officialOrigin), 'Expected the production school-origin check');
  return source.replaceAll(officialOrigin, origin);
}

const focused = await fixtureScript(scriptPath);
const wholePage = fullPagePath ? await fixtureScript(fullPagePath) : null;

function documentAt(address) {
  const url = new URL(address);
  const qr = url.searchParams.get('qr') === '1';
  if (url.pathname === '/authserver/login') {
    return `<!doctype html><meta name="viewport" content="width=device-width, initial-scale=1">
      <style>html,body{margin:0;width:100%;height:100%;overflow:hidden}iframe{border:0;width:100%;height:100%;display:block}</style>
      <iframe title="School sign-in fixture" id="loginIframe" src="${desktopPath}?qr=${qr ? '1' : '0'}"></iframe>`;
  }
  const graphic = (color) => 'data:image/svg+xml;base64,' + Buffer.from(
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><rect width="24" height="24" fill="white"/><path fill="${color}" d="M2 2h8v8H2zm12 0h8v8h-8zM2 14h8v8H2zm10-2h3v4h-3zm6 4h4v6h-4zm-5 3h3v3h-3z"/></svg>`
  ).toString('base64');
  return `<!doctype html><meta charset="utf-8">
    <style>
      html,body{margin:0;overflow:hidden} #desktop{position:relative;width:1280px;height:760px;min-width:1280px;overflow:hidden;background:#eff4fb}
      .login-panel{position:absolute;top:160px;left:952px;width:308px;background:white;text-align:center;padding:8px 0}
      #qrcodeImg{display:block;width:244px;height:244px;margin:10px auto;image-rendering:pixelated}
    </style>
    <main id="desktop"><section class="login-panel" id="login-panel">
      <button role="tab" aria-selected="${qr}">扫码登录</button><button role="tab">密码登录</button>
      ${qr ? `<div id="qrcode" class="qrcode">
      <img src="${graphic('black')}" id="qrcodeImg" alt="统一认证二维码">
      <p>请使用企业微信扫描二维码登录 “统一认证”</p>
      <button id="refresh">刷新二维码</button></div>
      <input type="password" hidden aria-label="切换到密码页时才显示">` : '<p id="password-fixture">密码登录占位</p>'}
    </section></main>
    <script>document.getElementById('refresh')?.addEventListener('click', () => {
      document.getElementById('qrcodeImg').src = '${graphic('navy')}';
    });</script>`;
}

function chrome(profile) {
  const process = spawn(executable, [
    '--headless', '--disable-gpu', '--remote-debugging-pipe', '--disable-background-networking',
    '--no-first-run', '--no-default-browser-check', `--user-data-dir=${profile}`, 'about:blank'
  ], { stdio: ['ignore', 'ignore', 'pipe', 'pipe', 'pipe'], windowsHide: true });
  const input = process.stdio[3];
  const output = process.stdio[4];
  const callbacks = new Map();
  const subscribed = new Map();
  let id = 0;
  let received = '';
  let errors = '';
  let stopped = false;

  function stop(reason) {
    stopped = true;
    for (const { reject, timeout } of callbacks.values()) {
      clearTimeout(timeout);
      reject(reason);
    }
    callbacks.clear();
  }

  process.stderr.setEncoding('utf8').on('data', chunk => { errors = (errors + chunk).slice(-3500); });
  process.on('error', stop);
  const exited = new Promise(resolve => process.once('close', code => {
    stop(new Error(`Chromium exited (${code})${errors ? `\n${errors}` : ''}`));
    resolve();
  }));
  input.on('error', stop);
  output.setEncoding('utf8').on('data', chunk => {
    received += chunk;
    for (let delimiter = received.indexOf('\0'); delimiter >= 0; delimiter = received.indexOf('\0')) {
      const message = JSON.parse(received.slice(0, delimiter));
      received = received.slice(delimiter + 1);
      if (message.id && callbacks.has(message.id)) {
        const callback = callbacks.get(message.id);
        callbacks.delete(message.id);
        clearTimeout(callback.timeout);
        if (message.error) callback.reject(new Error(message.error.message));
        else callback.resolve(message.result);
      } else if (message.method && subscribed.has(message.method)) {
        subscribed.get(message.method)(message);
      }
    }
  });

  return {
    request(method, params = {}, sessionId) {
      if (stopped) return Promise.reject(new Error(`Chromium is no longer running: ${errors}`));
      const requestId = ++id;
      return new Promise((resolve, reject) => {
        const timeout = setTimeout(() => {
          callbacks.delete(requestId);
          reject(new Error(`Chromium timed out running ${method}${errors ? `\n${errors}` : ''}`));
        }, 8000);
        callbacks.set(requestId, { resolve, reject, timeout });
        input.write(`${JSON.stringify({ id: requestId, method, params, sessionId })}\0`);
      });
    },
    on(method, listener) { subscribed.set(method, listener); },
    async close() {
      if (!stopped) {
        try { await this.request('Browser.close'); } catch { process.kill(); }
      }
      await exited;
    }
  };
}

const imageBounds = `(() => {
  const frame=document.getElementById('loginIframe'), qr=frame.contentDocument?.getElementById('qrcodeImg');
  const view=window.visualViewport, shell=frame.getBoundingClientRect();
  const css=getComputedStyle(frame);
  const scaleX=shell.width/frame.offsetWidth, scaleY=shell.height/frame.offsetHeight;
  const pageWidth=view.width, pageHeight=view.height;
  const qrRect=qr?.getBoundingClientRect();
  return {
    pageWidth,pageHeight, sameSource:frame.getAttribute('src')===window.fixtureSource,
    sameFrame:frame===window.fixtureFrame && frame.contentDocument===window.fixtureDocument,
    sameQr:qr===window.fixtureQr,
    ready:qr?.complete && qr.naturalWidth>0,
    pointerEvents:css.pointerEvents, visibility:css.visibility, clip:css.clipPath,
    frameLeft:shell.left, frameRight:shell.right,
    qr:qrRect ? {
      left:shell.left+(frame.clientLeft+qrRect.left)*scaleX, right:shell.left+(frame.clientLeft+qrRect.right)*scaleX,
      top:shell.top+(frame.clientTop+qrRect.top)*scaleY, bottom:shell.top+(frame.clientTop+qrRect.bottom)*scaleY
    } : null
  };
})()`;

function fullyVisible(snapshot, width, height) {
  const { qr } = snapshot;
  regularView(snapshot);
  assert(snapshot.ready && snapshot.sameQr && qr, 'The original live QR must be retained');
  assert(qr.left >= 8 && qr.top >= 8 && qr.right <= width - 8 && qr.bottom <= height - 8,
    `QR or its quiet margin is clipped: ${JSON.stringify(qr)} in ${width}x${height}`);
  assert(qr.right - qr.left >= 110 && qr.bottom - qr.top >= 110,
    `QR is too small to scan: ${JSON.stringify(qr)}`);
}

function regularView(snapshot) {
  assert(snapshot.sameFrame && snapshot.sameSource, 'The original sign-in frame must be preserved');
  assert.equal(snapshot.pointerEvents, 'auto', 'School controls should remain interactive');
  assert.equal(snapshot.clip, 'none', 'No extra mask should be applied to the school frame');
  assert.equal(snapshot.visibility, 'visible', 'School content should remain visible');
}

const tmp = await realpath(tmpdir());
const profile = await mkdtemp(path.join(tmp, profilePrefix));
let browser;
try {
  browser = chrome(profile);
  const { targetId } = await browser.request('Target.createTarget', { url: 'about:blank' });
  const { sessionId } = await browser.request('Target.attachToTarget', { targetId, flatten: true });
  const command = (method, params) => browser.request(method, params, sessionId);
  let serveError;
  browser.on('Fetch.requestPaused', message => {
    const { requestId, request } = message.params;
    if (!request.url.startsWith(`${origin}/`)) {
      command('Fetch.failRequest', { requestId, errorReason: 'BlockedByClient' })
        .catch(error => { serveError = error; });
      return;
    }
    command('Fetch.fulfillRequest', {
      requestId, responseCode: 200,
      responseHeaders: [{ name: 'Content-Type', value: 'text/html; charset=UTF-8' }],
      body: Buffer.from(documentAt(request.url)).toString('base64')
    }).catch(error => { serveError = error; });
  });
  await command('Fetch.enable', { patterns: [{ urlPattern: '*', requestStage: 'Request' }] });

  async function evaluate(expression) {
    if (serveError) throw serveError;
    const result = await command('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
    if (result.exceptionDetails) throw new Error(result.exceptionDetails.exception?.description ?? result.exceptionDetails.text);
    return result.result.value;
  }

  async function visit(qr) {
    const url = `${origin}/authserver/login?qr=${qr ? '1' : '0'}`;
    const navigation = await command('Page.navigate', { url });
    assert(!navigation.errorText, `Fixture navigation failed: ${navigation.errorText}`);
    for (let i = 0; i < 30; i++) {
      if (await evaluate(`(() => {
          const frame=document.getElementById('loginIframe');
          if (location.href!==${JSON.stringify(url)} || !frame?.contentDocument?.getElementById('desktop')) return false;
          const qr=frame.contentDocument.getElementById('qrcodeImg');
          if (qr && (!qr.complete || !qr.naturalWidth)) return false;
          window.fixtureFrame=frame;window.fixtureSource=frame.getAttribute('src');window.fixtureDocument=frame.contentDocument;window.fixtureQr=qr;
          return true;
        })()`)) return;
      await new Promise(resolve => setTimeout(resolve, 50));
    }
    throw new Error(`The test authentication iframe did not load: ${url}`);
  }

  for (const [width, height] of viewport) {
    await command('Emulation.setDeviceMetricsOverride', {
      width, height, deviceScaleFactor: 2, mobile: true, screenWidth: width, screenHeight: height
    });
    await visit(true);
    const before = await evaluate(imageBounds);
    assert.equal(Math.round(before.pageWidth), width, 'Actual viewport width');
    assert.equal(Math.round(before.pageHeight), height, 'Actual viewport height');
    assert(before.qr.right > width, 'The desktop fixture must reproduce clipping before the fix');
    assert.equal(await evaluate(focused), 'focused');
    fullyVisible(await evaluate(imageBounds), width, height);

    await evaluate(`(() => {
      const doc=window.fixtureDocument, qr=doc.getElementById('qrcodeImg');
      const before=qr.src;doc.getElementById('refresh').click();
      return qr.decode().then(() => { if (before===qr.src) throw new Error('QR did not refresh'); });
    })()`);
    assert.equal(await evaluate(focused), 'focused');
    fullyVisible(await evaluate(imageBounds), width, height);

    if (wholePage) {
      assert.equal(await evaluate(wholePage), 'full-page');
      const fit = await evaluate(imageBounds);
      regularView(fit);
      assert(fit.frameLeft >= -1 && fit.frameRight <= width + 1, 'The full page must fit the narrow width');
    }

    await visit(false);
    assert.equal(await evaluate(focused), 'full-page');
    const fallback = await evaluate(imageBounds);
    regularView(fallback);
    assert.equal(fallback.qr, null);
    console.log(`${width}x${height}: QR and margins fit, refreshed QR fits, school controls stay interactive`);
  }
} finally {
  if (browser) await browser.close();
  const verified = await realpath(profile);
  if (path.dirname(verified).toLowerCase() === tmp.toLowerCase()
      && path.basename(verified).startsWith(profilePrefix)) {
    await rm(verified, { recursive: true, force: true, maxRetries: 4, retryDelay: 150 });
  }
}
