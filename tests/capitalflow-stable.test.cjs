const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const {spawnSync} = require('node:child_process');
const read = p => fs.readFileSync(p,'utf8');
test('CapitalFlow update script is valid shell and fails closed before switching', () => {
  const script = read('app/src/main/assets/signed-web-update.sh'); // common signed driver
  assert.equal(spawnSync('sh',['-n'],{input:script}).status,0);
  assert.ok(script.indexOf('sha256sum -c -') < script.indexOf('tar -xzf'));
  assert.ok(script.indexOf('caddy validate') < script.lastIndexOf('SD_STAGE='));
  assert.match(script,/trap cleanup EXIT/);
  assert.match(script,/SW_MODE/); assert.match(script,/SD_STAGE=/); assert.match(script,/atomic_switch/);
  assert.match(script,/mv -Tf "\$next" "\$base\/current"/);
});
test('stable publishing verifies production and CI before the isolated signing job', () => {
  const wf = read('.github/workflows/capitalflow-stable.yml');
  const [build,publish] = wf.split('\n  publish:');
  assert.match(build,/capflow\.pages\.dev\/version\.json/);
  assert.match(build,/quality-gates\.yml\/runs\?head_sha=/);
  assert.doesNotMatch(build,/secrets\.HOMEDROID/);
  assert.match(publish,/SignManifest\.java/);
  assert.ok(publish.indexOf('gh release upload "$tag" "$asset"') < publish.indexOf('gh release upload "$tag" manifest.json'));
  const service = read('app/src/main/java/dev/homedroid/ServerService.kt');
  assert.match(service,/queueCapitalFlowCheck\(false\).*15, TimeUnit.MINUTES/);
});

test('signed release installs the exact packaged asset and private HTTPS does not expose it via Funnel',()=>{
 const app=JSON.parse(read('app/src/main/assets/apps.json')).find(a=>a.id==='capitalflow-cloud');
 assert.match(app.install,/\/releases\/download\/__CAPITALFLOW_RELEASE_TAG__\//);
 assert.doesNotMatch(app.install,/\/releases\/download\/v0\.9\.9\.5\//);
 assert.match(read('tools/capitalflow-cloud/prepare.py'),/archive\.name/);
 const ts=read('app/src/main/java/dev/homedroid/Tailscale.kt');
 assert.match(ts,/c\.tailscaleServe == "tailnet"/);
 assert.match(ts,/PrivateApp\("capitalflow-cloud", 3005, 8443\)/);
 assert.match(ts,/PrivateApp\("simplecapital", 3006, 10000\)/);
 assert.equal(app.update.kind,'signed');
 assert.equal(app.update.channel,'capitalflow-cloud-stable');
 assert.equal(app.update.bundle,'capitalflow');
 assert.match(ts,/AllowFunnel/);
 assert.match(app.install,/bind 127\.0\.0\.1/);
});
