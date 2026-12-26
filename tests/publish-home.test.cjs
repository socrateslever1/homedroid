'use strict';
// Guided publish (home / Tailscale / temporary public / domain), the
// Cloudflare Quick Tunnel wiring and the one-tap home-server mode.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const read = p => fs.readFileSync(p, 'utf8');
const html = read('app/src/main/assets/dashboard.html');
const a = html.indexOf('// ---- Console helpers'), b = html.indexOf('// ---- End console helpers');
const ctx = vm.createContext({bytes: n => n + ' B', URL, location: {hash: ''}});
vm.runInContext(html.slice(a, b) + `\nthis.api = {${[...html.slice(a, b).matchAll(/^(?:async )?(?:function|const) (\w+)/gm)].map(m => m[1]).join(',')}};`, ctx);
const H = ctx.api;
const plain = v => JSON.parse(JSON.stringify(v));

test('publish helpers: reaches, targets and body', () => {
  assert.deepEqual(plain(H.REACHES.map(x => x.id)), ['home', 'tailscale', 'quick', 'domain']);
  assert.equal(H.publishIsPublic('quick'), true);
  assert.equal(H.publishIsPublic('home'), false);
  assert.deepEqual(plain(H.publishBody({reach: 'quick', target: 'static:blog', port: '', host: 'x.example.com'})),
    {reach: 'quick', target: {type: 'static', path: 'blog'}});
  assert.deepEqual(plain(H.publishBody({reach: 'domain', target: 'app:n8n', host: ' Blog.Example.com '})),
    {reach: 'domain', target: {type: 'app', id: 'n8n'}, host: 'blog.example.com'});
  assert.deepEqual(plain(H.publishBody({reach: 'home', target: 'port:', port: '3000'})),
    {reach: 'home', target: {type: 'port', port: 3000}});
});

test('quick tunnel wiring: loopback Caddy listener, no token, never persisted on', () => {
  const core = read('app/src/main/java/dev/homedroid/PublishCore.kt');
  assert.match(core, /QUICK_LISTENER_PORT = 18080/);
  assert.match(core, /trycloudflare/);
  assert.doesNotMatch(core, /app\.id ==|id == "(jellyfin|n8n|capitalflow)/, 'no per-app branches');
  const services = read('app/src/main/java/dev/homedroid/Services.kt');
  assert.match(services, /QuickTunnel\.enabled/);
  assert.match(services, /"TUNNEL_TOKEN" to ""/);
  assert.match(services, /quick-tunnel-home/);
  const config = read('app/src/main/java/dev/homedroid/Config.kt');
  assert.match(config, /quick_tunnel_target/);
  assert.doesNotMatch(config, /quick_tunnel_enabled/, 'on/off must not survive a reboot');
  const domains = read('app/src/main/java/dev/homedroid/Domains.kt');
  assert.match(domains, /bind 127\.0\.0\.1/, 'quick front door binds loopback only');
  assert.doesNotMatch(domains, /http:\/\/127\.0\.0\.1:/, 'host-matched site would miss the public Host and leak to LAN');
  assert.match(domains, /@dot path/, 'published folders do not hand out dotfiles');
  const server = read('app/src/main/java/dev/homedroid/ServerService.kt');
  assert.match(server, /QuickTunnel\.disable\(\)/);
});

test('home server wiring: one tap, reversible, down alert', () => {
  const dash = read('app/src/main/java/dev/homedroid/Dashboard.kt');
  assert.match(dash, /homeServer/);
  assert.match(dash, /HomeServerCore\.enable/);
  assert.match(dash, /HomeServerCore\.disable/);
  const diag = read('app/src/main/java/dev/homedroid/ServerDiagnostics.kt');
  assert.match(diag, /shouldAlertDown/);
  const settings = read('app/src/main/java/dev/homedroid/SettingsActivity.kt');
  assert.match(settings, /homeSheet\(\)/);
  assert.match(settings, /openPublish\(\)/);
  for (const dir of ['values', 'values-pt-rBR']) {
    const xml = read('app/src/main/res/' + dir + '/strings.xml');
    for (const key of ['publish_title', 'home_title', 'home_enable', 'home_down_body', 'service_quick_tunnel']) {
      assert.ok(xml.includes(`name="${key}"`), dir + ' ' + key);
    }
  }
});

const {createMockServer} = require('./dashboard-mock/server.cjs');
async function mock(t) {
  const server = createMockServer({log() {}, delayMs: 10, jobStepMs: 1});
  await new Promise(r => server.listen(0, '127.0.0.1', r));
  t.after(() => { server.closeAllConnections(); server.close(); });
  const base = `http://127.0.0.1:${server.address().port}`;
  return async (route, method = 'GET', body) => {
    const res = await fetch(base + '/api/' + route, {method,
      headers: {Authorization: 'Bearer demo', ...(body === undefined ? {} : {'Content-Type': 'application/json'})},
      body: body === undefined ? undefined : JSON.stringify(body)});
    return {status: res.status, data: await res.json()};
  };
}

test('mock: guided publish in all four reaches', async t => {
  const r = await mock(t);
  const state = (await r('domains/publish')).data;
  assert.equal(state.quick.enabled, false);
  assert.ok(state.folders.includes('blog'));
  assert.equal((await r('domains/publish', 'POST', {reach: 'home', target: {type: 'static', path: 'blog'}})).data.address,
    'http://192.168.1.20:8080/blog/');
  assert.equal((await r('domains/publish', 'POST', {reach: 'tailscale', target: {type: 'app', id: 'n8n'}})).data.address,
    'http://serverdroid.example.ts.net:5678');
  assert.equal((await r('domains/publish', 'POST', {reach: 'quick', target: {type: 'port', port: 8800}})).status, 400);
  assert.equal((await r('domains/publish', 'POST', {reach: 'quick', target: {type: 'port', port: 18080}})).status, 400);
  const quick = (await r('domains/publish', 'POST', {reach: 'quick', target: {type: 'app', id: 'jellyfin'}})).data;
  assert.equal(quick.needs, 'starting');
  assert.match(quick.quick.url, /^https:\/\/[a-z0-9-]+\.trycloudflare\.com$/);
  const off = (await r('domains/publish', 'POST', {action: 'quick-off'})).data;
  assert.equal(off.quick.enabled, false);
  assert.equal(off.quick.url, null);
  const domain = (await r('domains/publish', 'POST', {reach: 'domain', host: 'site.example.com', target: {type: 'static', path: ''}})).data;
  assert.equal(domain.address, 'https://site.example.com/');
  assert.equal(domain.needs, 'named-tunnel');
  assert.ok((await r('domains')).data.domains.some(d => d.host === 'site.example.com'));
});

test('mock: home server toggle restores prior switches', async t => {
  const r = await mock(t);
  const before = (await r('settings')).data.homeServer;
  assert.equal(before.mode, false);
  assert.equal(before.autostart, true);
  assert.equal(before.healthAlerts, false);
  await r('settings', 'POST', {homeServer: true});
  const on = (await r('settings')).data.homeServer;
  assert.equal(on.mode, true);
  assert.equal(on.healthAlerts, true);
  assert.equal(on.healthRecovery, true);
  assert.equal(on.ready, false, 'battery step is still pending');
  await r('settings', 'POST', {homeServer: false});
  const after = (await r('settings')).data.homeServer;
  assert.equal(after.mode, false);
  assert.equal(after.autostart, true, 'autostart was already on and stays on');
  assert.equal(after.healthAlerts, false);
});
