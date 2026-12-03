const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const published=JSON.parse(fs.readFileSync('tools/marketing/published-android.json','utf8'));
test('Android release independent of desktop files, rejects missing and foreign assets',async()=>{
  const {selectAndroidRelease}=await import('../tools/marketing/android-release.mjs');
  const result=selectAndroidRelease(published);
  assert.equal(result.apk.length,4);
  assert.equal(result.tag,published[0].tag_name);
  assert.equal(selectAndroidRelease([{...published[0],draft:true}]),null);
  assert.equal(selectAndroidRelease([{...published[0],assets:published[0].assets.slice(1)}]),null);
  assert.equal(selectAndroidRelease([{...published[0],assets:published[0].assets.map(a=>({...a,browser_download_url:a.browser_download_url.replace('socrateslever1','other')}))}]),null);
  for(const a of result.apk) assert.ok(fs.readFileSync('README.md','utf8').includes(a.url));
});
