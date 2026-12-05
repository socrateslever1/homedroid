const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
test('CleanYourTV companion uses only its official releases and exact stable package',()=>{
 const native=read('app/src/main/java/dev/homedroid/AppsActivity.kt');
 const manifest=read('app/src/main/AndroidManifest.xml');
 const dashboard=read('app/src/main/assets/dashboard.html');
 const url='https://github.com/socrateslever1/cleanyourtv-app/releases/latest';
 assert.ok(native.includes(url));
 assert.ok(dashboard.includes('href="'+url+'" target="_blank" rel="noopener noreferrer"'));
 assert.ok(manifest.includes('<package android:name="tv.cleanyour.app.personal" />'));
 assert.ok(native.includes('getLaunchIntentForPackage("tv.cleanyour.app.personal")'));
 assert.ok(native.includes('openCleanYourTvRelease()'));
 const apps=JSON.parse(read('app/src/main/assets/apps.json'));
 assert.ok(!apps.some(a=>/clean.?your.?tv/i.test(a.id)));
});
