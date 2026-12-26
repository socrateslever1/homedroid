const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const crypto = require('node:crypto');
const {spawnSync} = require('node:child_process');

// Functional regression for "atualizar por cima": prepare beside the running
// version, atomic switch, rollback, resume of a prepared package and discard
// of incomplete stages — without uninstalling. Only transport (curl) and the
// caddy binary are stubbed; digest/size/stamp checks run for real.
function harness() {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'sd-update-'));
  const base = path.join(root, 'opt', 'testapp');
  const old = path.join(base, '.release.old1');
  fs.mkdirSync(path.join(old, 'site'), {recursive: true});
  fs.writeFileSync(path.join(old, 'site/index.html'), '<html>old</html>');
  fs.writeFileSync(path.join(old, 'site/version.json'), '{"buildId":"old"}');
  fs.writeFileSync(path.join(old, 'Caddyfile'), 'http://:3005 { respond "ok" }');
  fs.writeFileSync(path.join(old, 'source-commit'), 'c'.repeat(40) + '\n');
  fs.symlinkSync('.release.old1', path.join(base, 'current'));

  // New package tarball.
  const pkg = path.join(root, 'pkg');
  fs.mkdirSync(pkg, {recursive: true});
  const commit = 'a'.repeat(40);
  fs.writeFileSync(path.join(pkg, 'index.html'), '<html>new</html>');
  fs.writeFileSync(path.join(pkg, 'version.json'), JSON.stringify({commit}));
  const archive = path.join(root, 'bundle.tar.gz');
  assert.equal(spawnSync('tar', ['-czf', archive, '-C', pkg, '.']).status, 0);
  const digest = crypto.createHash('sha256').update(fs.readFileSync(archive)).digest('hex');

  let script = fs.readFileSync('app/src/main/assets/signed-web-update.sh', 'utf8');
  script = script.replace('base="/opt/$SW_ID"', `base="${base}"`);
  script = script.replace('/usr/sbin/caddy validate', 'true # caddy validate');
  const lines = script.split('\n');
  const dl = lines.findIndex(l => l.includes('code=$(curl --silent'));
  assert.ok(dl >= 0);
  lines[dl] = `  cp "${archive}" "$archive"; code=200`;
  script = lines.join('\n');

  const env = {
    ...process.env, SW_ID: 'testapp', SW_CHANNEL: 'testapp-stable',
    SW_DIGEST: digest, SW_COMMIT: commit, SW_SIZE: String(fs.statSync(archive).size),
    SW_PORT: '3005', SW_SEQUENCE: '2000', SW_BUNDLE: 'testapp', SW_BUILD: '',
  };
  const run = extra => spawnSync('sh', ['-euc', script], {env: {...env, ...extra}, encoding: 'utf8'});
  const current = () => fs.readlinkSync(path.join(base, 'current'));
  return {root, base, env, run, current, digest, commit};
}

test('prepare does not touch current; switch is atomic; rollback restores', () => {
  const h = harness();
  const prep = h.run({SW_MODE: 'prepare'});
  assert.equal(prep.status, 0, prep.stderr);
  assert.match(prep.stdout, /SD_PHASE=download/);
  const stage = /SD_STAGE=(\S+)/.exec(prep.stdout)[1];
  assert.equal(h.current(), '.release.old1', 'running version untouched during prepare');

  const sw = h.run({SW_MODE: 'switch', SW_STAGE: stage});
  assert.equal(sw.status, 0, sw.stderr);
  assert.match(sw.stdout, /SD_OLD=\.release\.old1/);
  assert.equal(h.current(), stage);
  assert.equal(fs.readFileSync(path.join(h.base, 'current/site/index.html'), 'utf8'), '<html>new</html>');

  const rb = h.run({SW_MODE: 'rollback', SW_TARGET: '.release.old1'});
  assert.equal(rb.status, 0, rb.stderr);
  assert.equal(h.current(), '.release.old1');
});

test('prepared package is reused on retry; incomplete stage is discarded', () => {
  const h = harness();
  const first = h.run({SW_MODE: 'prepare'});
  const stage = /SD_STAGE=(\S+)/.exec(first.stdout)[1];
  // Simulate a crash leaving an incomplete stage behind.
  const junk = path.join(h.base, '.release.junk9');
  fs.mkdirSync(junk, {recursive: true});
  fs.writeFileSync(path.join(junk, '.incomplete'), '');
  const second = h.run({SW_MODE: 'prepare'});
  assert.equal(second.status, 0, second.stderr);
  assert.match(second.stdout, /SD_REUSED=1/);
  assert.equal(/SD_STAGE=(\S+)/.exec(second.stdout)[1], stage);
  assert.ok(!fs.existsSync(junk), 'incomplete stage discarded');
  assert.equal(h.current(), '.release.old1');
});

test('corrupt digest fails in prepare and keeps the installed version', () => {
  const h = harness();
  const bad = h.run({SW_MODE: 'prepare', SW_DIGEST: '0'.repeat(64)});
  assert.notEqual(bad.status, 0);
  assert.equal(h.current(), '.release.old1');
  // No half-prepared stage is left to confuse the next attempt.
  const leftovers = fs.readdirSync(h.base).filter(n => n.startsWith('.release.') && n !== '.release.old1');
  assert.deepEqual(leftovers, []);
});

test('switch refuses a stage whose stamps do not match the signed manifest', () => {
  const h = harness();
  const prep = h.run({SW_MODE: 'prepare'});
  const stage = /SD_STAGE=(\S+)/.exec(prep.stdout)[1];
  const bad = h.run({SW_MODE: 'switch', SW_STAGE: stage, SW_SEQUENCE: '1999'});
  assert.notEqual(bad.status, 0);
  assert.equal(h.current(), '.release.old1');
});

test('store update path has deadlines, phases and retry (no silent stuck state)', () => {
  const signed = fs.readFileSync('app/src/main/java/dev/homedroid/SignedWebUpdates.kt', 'utf8');
  assert.doesNotMatch(signed, /Start \$\{app\.name\} before updating/);
  assert.match(signed, /prepareDeadlineMs/);
  assert.match(signed, /hooks\.pause\(\)/);
  assert.match(signed, /LiveDecision\.ROLLBACK/);
  const alpine = fs.readFileSync('app/src/main/java/dev/homedroid/Alpine.kt', 'utf8');
  assert.match(alpine, /timeoutMs/);
  assert.match(alpine, /return 124/);
  const store = fs.readFileSync('app/src/main/java/dev/homedroid/AppsActivity.kt', 'utf8');
  assert.match(store, /Tentar de novo/);
  assert.match(store, /canAttemptUpdate/);
  const script = fs.readFileSync('app/src/main/assets/signed-web-update.sh', 'utf8');
  assert.match(script, /--speed-limit 1024 --speed-time 30/);
  assert.match(script, /SD_PHASE=download/);
});
