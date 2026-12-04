import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import vm from 'node:vm';

const [java, classpath] = process.argv.slice(2);
const script = mode => execFileSync(java, ['-Dfile.encoding=UTF-8', '-cp', classpath,
  'com.mokui.buplife.homework.AuthNavigationCheck', mode], { encoding: 'utf8' });
const scan = script('scan');
const password = script('password');
const auth = new URL('https://auth.bupt.edu.cn/authserver/login');
const desktop = 'https://auth.bupt.edu.cn/authserver/cas/login-normal.html';
const mobile = 'https://auth.bupt.edu.cn/authserver/cas/login-mobile.html';
const clicked = [];
const tab = (textContent, selected = false, visible = true) => ({
  textContent,
  getClientRects: () => visible ? [1] : [],
  getAttribute: () => String(selected),
  click: () => clicked.push(textContent)
});
const frame = (href, tabs) => ({
  contentWindow: { location: { href } },
  contentDocument: { querySelectorAll: () => tabs }
});

function run(code, location, tabs, embedded = null) {
  const document = {
    querySelectorAll: () => tabs,
    getElementById: name => name === 'loginIframe' ? embedded : null
  };
  return vm.runInNewContext(code, { location, document, URL });
}

assert.equal(run(scan, auth, [tab('密码登录'), tab('扫码登录')]), true);
assert.deepEqual(clicked.splice(0), ['扫码登录']);
assert.equal(run(scan, auth, [tab('扫码登录', true)]), true);
assert.deepEqual(clicked.splice(0), []);
assert.equal(run(password, auth, [tab('扫码登录'), tab('密码登录')]), true);
assert.deepEqual(clicked.splice(0), ['密码登录']);

const campusLink = tab('mc-qr');
assert.equal(run(scan, auth, [campusLink], frame(desktop, [tab('扫码登录')])), true);
assert.deepEqual(clicked.splice(0), ['扫码登录']);
assert.equal(run(password, auth, [], frame(mobile, [tab('密码登录')])), true);
assert.deepEqual(clicked.splice(0), ['密码登录']);
assert.equal(run(scan, auth, [campusLink], frame(mobile, [tab('密码登录')])), false);
assert.equal(run(scan, auth, [campusLink], frame('about:blank', [tab('扫码登录')])), false);
assert.equal(run(scan, auth, [campusLink], frame(desktop, [tab('扫码登录', false, false)])), false);
assert.equal(run(scan, auth, [campusLink], frame(desktop.replace('.cn/', '.cn.example.com/'), [tab('扫码登录')])), false);
assert.equal(run(scan, auth, [campusLink], { contentDocument: null }), false);
assert.equal(run(scan, new URL('https://app.bupt.edu.cn/authserver/login'), [tab('扫码登录')]), false);
assert.equal(run(scan, new URL('https://auth.bupt.edu.cn/authserver/clientredirect'), [tab('扫码登录')]), false);
assert.equal(run(scan, auth, []), false);
assert.deepEqual(clicked, []);
console.log('Official login iframe, QR control and password fallback checks passed');
