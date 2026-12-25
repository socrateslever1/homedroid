const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const {spawnSync} = require('node:child_process');
const apps = JSON.parse(fs.readFileSync('app/src/main/assets/apps.json','utf8'));
const core = fs.readFileSync('app/src/main/java/dev/homedroid/StoreCore.kt','utf8');
const ids = ['navidrome','radicale','ntfy','mosquitto'];
test('expanded catalogue: unique IDs and ports, official projects and update metadata', () => {
  assert.equal(new Set(apps.map(a=>a.id)).size, apps.length);
  assert.equal(new Set(apps.map(a=>a.port)).size, apps.length);
  for (const id of ids) {
    const a = apps.find(a=>a.id===id);
    assert.ok(a, id);
    assert.ok(core.includes('"' + id + '" to Entry('), id);
    assert.ok(core.includes('"' + id + '" to "https://github.com/'), id);
    assert.equal(a.update.kind,'apk');
    assert.ok(a.install.includes('apk add --no-cache'));
    assert.ok(a.data.length);
    assert.equal(spawnSync('sh',['-n'], {input:a.install}).status,0,id);
    assert.ok(!a.install.includes('curl | sh'));
    if (id !== 'navidrome') {
      assert.match(a.install,/\/dev\/urandom/);
      assert.match(a.install,/umask 077/);
      assert.match(a.install,/\.initial-password/);
    }
  }
  assert.equal(apps.find(a=>a.id==='mosquitto').openable,false);
});

test('n8n is a pinned, preconfigured OCI app with assisted setup copy', () => {
  const a = apps.find(a=>a.id==='n8n');
  assert.ok(a, 'n8n in catalog');
  assert.equal(a.port, 5678);
  assert.deepEqual(a.arches, ['arm64','amd64']);
  assert.equal(a.update.kind, 'oci');
  assert.match(a.images.server, /^docker\.n8n\.io\/n8nio\/n8n:\d+\.\d+\.\d+$/);
  // Avisos do n8n de 23/12/2026 (GHSA-35pc-7m6h-6c56 e mais seis): a linha 3.x só está
  // corrigida a partir de 3.7.5 (estável) ou 3.8.1 (beta). Não voltar para uma imagem afetada.
  const [maj, min, pat] = a.images.server.split(':').pop().split('.').map(Number);
  const patched = maj > 3 || (maj === 3 && (min > 8 || (min === 8 && pat >= 1) || (min === 7 && pat >= 5)));
  assert.ok(patched, `n8n ${a.images.server} is below the patched 3.7.5 / 3.8.1`);
  assert.equal(a.services.length, 1);
  const svc = a.services[0];
  assert.equal(svc.image, 'server');
  assert.deepEqual(svc.binds, [['@data/config','/home/node/.n8n']]);
  assert.equal(svc.env.HOME, '/home/node');
  assert.equal(svc.env.GENERIC_TIMEZONE, 'America/Manaus');
  assert.equal(svc.env.TZ, 'America/Manaus');
  assert.equal(svc.env.N8N_PORT, '5678');
  assert.equal(svc.env.N8N_PROTOCOL, 'http');
  assert.equal(svc.env.N8N_SECURE_COOKIE, 'false');
  assert.equal(svc.env.N8N_DIAGNOSTICS_ENABLED, 'false');
  assert.equal(svc.env.N8N_ENCRYPTION_KEY, '{{secret}}');
  assert.equal(svc.env.N8N_ENFORCE_SETTINGS_FILE_PERMISSIONS, 'false');
  assert.equal(svc.env.NODE_OPTIONS, '--max-old-space-size=512');
  assert.ok(new RegExp(a.notice.pattern).test('Editor is now accessible via:'));
  assert.match(a.notice.text, /owner account/);
  assert.match(a.notice.text, /WEBHOOK_URL/);
  assert.ok(core.includes('"n8n" to Entry("Automação"'), 'PT-BR store entry');
  assert.ok(core.includes('"n8n" to "https://github.com/n8n-io/n8n"'), 'project link');
});

test('OCI pins stay at or above security-patched floors (audit 25/12/2026)', () => {
  const ver = (ref) => ref.split(':').pop().replace(/^v/, '').split('.').map(Number);
  const atLeast = (v, floor) => v[0] > floor[0] || (v[0] === floor[0] && (v[1] > floor[1] || (v[1] === floor[1] && v[2] >= floor[2])));
  // Immich 3.4.3 corrige CVE crítica de RCE via exiftool no upload (notas oficiais da
  // v3.4.3, 16/12/2026). A linha 4.x exige migração do Postgres: não pular sem caminho
  // testado, mas também não voltar para abaixo de 3.4.3.
  const immich = apps.find(a => a.id === 'immich');
  assert.ok(immich, 'immich in catalog');
  assert.equal(immich.update.kind, 'oci');
  assert.match(immich.images.server, /^ghcr\.io\/immich-app\/immich-server:v\d+\.\d+\.\d+$/);
  assert.ok(atLeast(ver(immich.images.server), [3, 4, 3]), `immich ${immich.images.server} below patched 3.4.3`);
  // Teto: a 4.x exige migração do Postgres (imagem 19-vectorchord...-upgrade + /cache).
  // Bump só de tag para 4.x sem caminho de migração testado deve falhar aqui; remover
  // este teto junto com a migração.
  assert.ok(ver(immich.images.server)[0] < 4, `immich ${immich.images.server}: 4.x requires the tested Postgres migration first`);
  // Seerr 3.5.2 corrige os avisos de 16/11/2026 (ex.: GHSA-849x-56wc-5rrv, alto,
  // image-proxy sem autenticação); afetadas eram <= 3.5.1.
  const seerr = apps.find(a => a.id === 'seerr');
  assert.ok(seerr, 'seerr in catalog');
  assert.equal(seerr.update.kind, 'oci');
  assert.match(seerr.images.server, /^ghcr\.io\/seerr-team\/seerr:v\d+\.\d+\.\d+$/);
  assert.ok(atLeast(ver(seerr.images.server), [3, 5, 2]), `seerr ${seerr.images.server} below patched 3.5.2`);
});

test('every catalogue app has a bilingual StoreCore.Entry without code backticks', () => {
  // Parse each `"id" to Entry(` block: six string arguments (PT category/description/setup, EN category/description/setup).
  const body = core.slice(core.indexOf('private val entries = mapOf('), core.indexOf('fun entry(id: String)'));
  const blocks = [...body.matchAll(/"([a-z0-9-]+)" to Entry\(([\s\S]*?)\)(?:,\n|\n\s*\))/g)];
  const byId = new Map(blocks.map(m => [m[1], [...m[2].matchAll(/"((?:[^"\\]|\\.)*)"/g)].map(x => x[1])]));
  for (const a of apps) {
    const parts = byId.get(a.id);
    assert.ok(parts, `apps.json id ${a.id} has no StoreCore.Entry`);
    assert.equal(parts.length, 6, `${a.id} needs PT and EN category, description and setup`);
    for (const t of parts) {
      assert.ok(t.trim().length > 0, `${a.id} has blank copy`);
      assert.ok(!t.includes('`'), `${a.id} copy has code backticks`);
    }
  }
});
