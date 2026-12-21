const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
// CleanYourTV was removed from inside ServerDroid in 2.0.10 (its own repo/app
// is untouched). Historical release notes may still mention it; current
// surfaces must not.
test('CleanYourTV is not offered inside ServerDroid',()=>{
 for(const file of [
  'app/src/main/java/dev/homedroid/AppsActivity.kt',
  'app/src/main/AndroidManifest.xml',
  'app/src/main/assets/dashboard.html',
  'app/src/main/assets/dashboard-pt-BR.json',
  'tools/marketing/serverdroid-landing.mjs',
  'README.md',
 ]) assert.doesNotMatch(read(file),/cleanyourtv|tv\.cleanyour/i,file);
 const apps=JSON.parse(read('app/src/main/assets/apps.json'));
 assert.ok(!apps.some(a=>/clean.?your.?tv/i.test(a.id)));
});
