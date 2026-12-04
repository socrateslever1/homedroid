const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const {spawnSync} = require('node:child_process');
const read = p => fs.readFileSync(p,'utf8');
test('CapitalFlow update script is valid shell and fails closed before switching', () => {
  const script = read('app/src/main/assets/capitalflow-update.sh');
  assert.equal(spawnSync('sh',['-n'],{input:script}).status,0);
  assert.ok(script.indexOf('sha256sum -c -') < script.indexOf('tar -xzf'));
  assert.ok(script.indexOf('caddy validate') < script.indexOf('switched=1'));
  assert.match(script,/trap cleanup EXIT/);
  assert.match(script,/cmp -s "\$stage\/served-version"/);
  assert.match(script,/ln -s "\$old" "\$next" && mv -Tf/);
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
