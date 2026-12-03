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
