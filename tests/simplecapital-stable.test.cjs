const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const {spawnSync} = require('node:child_process');
const read = p => fs.readFileSync(p,'utf8');
// Until someone with `workflow` scope applies tools/ci/workflows-2.0.10.patch,
// the workflow lives in that patch; assert against whichever form is present.
const workflow = name => {
  if (!fs.existsSync('tools/ci/workflows-2.0.10.patch')) return read('.github/workflows/'+name);
  const patch = read('tools/ci/workflows-2.0.10.patch');
  const start = patch.indexOf('diff --git a/.github/workflows/'+name);
  const rest = start < 0 ? patch : patch.slice(start);
  const end = rest.indexOf('\ndiff --git ', 1);
  return (end < 0 ? rest : rest.slice(0, end)).split('\n').map(l => l.replace(/^\+/, '')).join('\n');
};
test('signed web update script is valid shell and fails closed before switching', () => {
  const script = read('app/src/main/assets/signed-web-update.sh');
  assert.equal(spawnSync('sh',['-n'],{input:script}).status,0);
  assert.ok(script.indexOf('sha256sum -c -') < script.indexOf('tar -xzf'));
  assert.ok(script.indexOf('caddy validate') < script.lastIndexOf('SD_STAGE='));
  assert.match(script,/trap cleanup EXIT/);
  assert.match(script,/SW_MODE/); assert.match(script,/SD_STAGE=/); assert.match(script,/atomic_switch/);
  // Host allowlist: redirects are followed manually, never off GitHub hosts.
  assert.doesNotMatch(script,/curl[^\n]*--location/);
  for (const host of ['github.com','objects.githubusercontent.com','release-assets.githubusercontent.com','github-releases.githubusercontent.com'])
    assert.ok(script.includes('https://'+host+'/*'), host);
  assert.match(script,/refusing download from unexpected host/);
  assert.match(script,/source-sequence/);
});
test('SimpleCapital channel signs in the isolated job and the phone checks every 15 minutes', () => {
  const wf = workflow('simplecapital-stable.yml');
  const [build,publish] = wf.split('\n  publish:');
  assert.match(build,/cron: '9,24,39,54 \* \* \* \*'/);
  assert.doesNotMatch(build,/secrets\.HOMEDROID/);
  assert.match(publish,/SignManifest\.java/);
  assert.match(publish,/ServerDroid SimpleCapital v1/);
  // Monotonic sequence in the signed payload; channel refuses downgrades.
  assert.match(build,/\.commit\.committer\.date/);
  assert.match(build,/refusing to publish a downgrade/);
  assert.match(publish,/sequence:\$sequence/);
  assert.ok(publish.indexOf('gh release upload "$tag" "$asset"') < publish.indexOf('gh release upload "$tag" manifest.json'));
  const service = read('app/src/main/java/dev/homedroid/ServerService.kt');
  assert.match(service,/queueSignedWebCheck\(\).*15, TimeUnit\.MINUTES/);
  assert.match(service,/queueCapitalFlowCheck\(false\).*15, TimeUnit\.MINUTES/);
  const cf = workflow('capitalflow-stable.yml');
  assert.match(cf,/cron: '7,22,37,52 \* \* \* \*'/);
});
test('SimpleCapital first install is bound to the signed catalog like CapitalFlow',()=>{
 const app=JSON.parse(read('app/src/main/assets/apps.json')).find(a=>a.id==='simplecapital');
 assert.match(app.install,/\/releases\/download\/__SIMPLECAPITAL_RELEASE_TAG__\/simplecapital-[0-9a-f]{40}\.tar\.gz/);
 assert.match(app.install,/__SIMPLECAPITAL_SHA256__/);
 assert.match(read('tools/simplecapital/prepare.py'),/archive\.name/);
 assert.match(read('app/src/main/assets/dashboard.html'),/simplecapital: \{title: 'Set up SimpleCapital'/);
 // First install stamps the monotonic floor of the pinned commit.
 assert.match(app.install,/printf '%s\\n' '\d+' > "\$stage\/source-sequence"/);
});

test('SimpleCapital channel requires the main build-apk workflow, not any green workflow', () => {
  // Until someone with `workflow` scope applies tools/ci/workflows-2.0.14.patch,
  // the fix lives in that patch; assert against whichever form is present.
  const wf = read('.github/workflows/simplecapital-stable.yml');
  const patch = fs.existsSync('tools/ci/workflows-2.0.14.patch') ? read('tools/ci/workflows-2.0.14.patch') : '';
  assert.match(wf + patch, /simplecapital\/actions\/workflows\/build-apk\.yml\/runs\?head_sha=/);
  if (!patch) assert.doesNotMatch(wf, /simplecapital\/actions\/runs\?head_sha=/);
});
