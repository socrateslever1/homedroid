const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
test('public edition and technical version agree',()=>{
  const b=JSON.parse(read('app/src/main/assets/brand-release.json'));
  const g=read('app/build.gradle.kts');
  assert.equal(b.product,'ServerDroid');
  assert.match(b.editionVersion,/^[1-5]\.0$/);
  assert.equal(g.match(/versionName = "([^"]+)"/)[1],b.technicalVersion);
  assert.ok(Number(g.match(/versionCode = (\d+)/)[1])>=10000);
  assert.match(g,/else "dev\.homedroid"/);
  for(const dir of ['values','values-pt-rBR']){
    const x=read('app/src/main/res/'+dir+'/strings.xml');
    assert.ok(x.includes('<string name="app_name">ServerDroid</string>'));
    assert.ok(x.includes('<string name="brand_edition">'+(dir==='values'?'Version ':'Versão ')+b.edition+' '+b.editionVersion+'</string>'));
  }
  const about=read('app/src/main/java/dev/homedroid/EditionAbout.kt');
  assert.match(about,/packageManager\.getPackageInfo\(context\.packageName, 0\)\.versionName/);
  assert.match(about,/getString\(R\.string\.brand_installed_version, version\)/);
  assert.equal(JSON.parse(read('app/src/main/assets/release-history.json'))[0].version,b.technicalVersion);
  assert.ok(fs.existsSync('docs/releases/v'+b.technicalVersion+'.md'));
});
test('shared vector mark and compatible protocol',()=>{
  const svg=read('app/src/main/assets/favicon.svg');
  assert.equal(svg,read('site/img/homedroid-mark.svg'));
  assert.equal(svg,read('docs/logo/homedroid-mark.svg'));
  assert.match(svg,/aria-label="ServerDroid"/);
  assert.match(read('app/src/main/res/drawable/ic_launcher_fg.xml'),/#91EF22/);
  const dash=read('app/src/main/assets/dashboard.html');
  assert.match(dash,/<title>ServerDroid<\/title>/);
  assert.match(dash,/X-Homedroid-Request/);
  assert.match(dash,/data-tab="overview"/);
});
