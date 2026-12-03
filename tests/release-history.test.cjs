const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
test('bundled release history covers the exact Android version and both languages',()=>{
 const history=JSON.parse(read('app/src/main/assets/release-history.json'));
 const gradle=read('app/build.gradle.kts');
 const version=gradle.match(/versionName\s*=\s*"([^"]+)"/)[1];
 assert.equal(history[0].version,version);
 assert.equal(new Set(history.map(x=>x.version)).size,history.length);
 const compare=(a,b)=>{const x=a.split('-')[0].split('.').map(Number),y=b.split('-')[0].split('.').map(Number);for(let i=0;i<4;i++){const n=(x[i]||0)-(y[i]||0);if(n)return n;}return Number(!a.includes('-'))-Number(!b.includes('-'));};
 for(let i=0;i<history.length;i++){
  const r=history[i];
  assert.match(r.version,/^\d+\.\d+\.\d+(?:\.\d+)?(?:-beta)?$/);
  assert.ok(fs.existsSync('docs/releases/v'+r.version+'.md'));
  if(i)assert.ok(compare(history[i-1].version,r.version)>0);
  for(const lang of ['pt','en']){
   assert.ok(r[lang].title.trim());
   assert.ok(r[lang].notes.length>0);
   assert.ok(r[lang].notes.every(x=>typeof x==='string'&&x.trim()));
  }
 }
 assert.ok(!version.endsWith('-beta'));
 const credits=read('app/src/main/java/dev/homedroid/EditionAbout.kt');
 assert.match(credits,/Sócrates Lever/);
 assert.match(read('app/src/main/java/dev/homedroid/SettingsActivity.kt'),/EditionAbout.addCredits/);
 assert.match(read('app/src/main/java/dev/homedroid/ReleaseHistoryActivity.kt'),/EditionAbout.addImprovements/);
 assert.match(read('app/src/main/AndroidManifest.xml'),/android:name="\.ReleaseHistoryActivity" android:exported="false"/);
 assert.match(read('app/src/main/java/dev/homedroid/SettingsActivity.kt'),/Intent\(this, ReleaseHistoryActivity::class\.java\)/);
});
