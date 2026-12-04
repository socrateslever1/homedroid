const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
test('new landing page distinguishes published APKs from planned edition',async()=>{
 const {renderLanding}=await import('../tools/marketing/serverdroid-landing.mjs');
 const {selectAndroidRelease}=await import('../tools/marketing/android-release.mjs');
 const brand=JSON.parse(fs.readFileSync('app/src/main/assets/brand-release.json','utf8'));
 const release=selectAndroidRelease(JSON.parse(fs.readFileSync('tools/marketing/published-android.json','utf8')));
 const html=renderLanding(brand,release);
 assert.match(html,/Heitor 1\.0 · Em preparação/);
 assert.ok(html.includes('HomeDroid '+release.version));
 for(const a of release.apk) assert.ok(html.includes(a.url));
 assert.doesNotMatch(html,/\/releases\/download\/v1\.0\.0\//);
 assert.match(html,/Sudipta Goswami/);
 assert.match(html,/Sócrates Lever/);
 assert.match(html,/\/homedroid\/serverdroid\.css/);
 assert.match(renderLanding(brand,{...release,version:brand.technicalVersion}),/Heitor 1\.0 · Disponível/);
});
