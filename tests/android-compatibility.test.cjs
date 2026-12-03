const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const read = f => fs.readFileSync(path.join(__dirname, '..', f), 'utf8');
test('native minimum API matches Android app minimum', () => {
  const gradle = read('app/build.gradle.kts');
  const api = Number(/\bminSdk\s*=\s*(\d+)/.exec(gradle)?.[1]);
  assert.equal(api, 28);
  for (const f of ['build.sh', 'build-proot.sh', 'build-ffmpeg.sh', 'build-llama.sh']) {
    assert.equal(Number(/^API=(\d+)$/m.exec(read('native/' + f))?.[1]), api, f);
  }
  assert.match(gradle, /targetSdk\s*=\s*36/);
});
