const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
test('public edition and technical version agree',()=>{
  const b=JSON.parse(read('app/src/main/assets/brand-release.json'));
  const g=read('app/build.gradle.kts');
  assert.equal(b.product,'ServerDroid');
  assert.equal(b.edition,'Heitor');
  assert.ok(!('editionVersion' in b),'edition has no number: Heitor only');
  assert.equal(g.match(/versionName = "([^"]+)"/)[1],b.technicalVersion);
  assert.equal(Number(g.match(/versionCode = (\d+)/)[1]),b.technicalVersion.split('.').reduce((a,n,i)=>a+Number(n)*[10000,100,10][i],0),'versionCode follows technicalVersion (2.0.8 -> 20080)');
  assert.match(g,/else "dev\.homedroid"/);
  for(const dir of ['values','values-pt-rBR']){
    const x=read('app/src/main/res/'+dir+'/strings.xml');
    assert.ok(x.includes('<string name="app_name">ServerDroid</string>'));
    assert.ok(x.includes('<string name="brand_edition">'+(dir==='values'?'Version ':'Versão ')+b.edition+'</string>'));
    assert.ok(x.includes('<string name="brand_installed_version">'+(dir==='values'?'Version ':'Versão ')+b.edition+' · %1$s</string>'));
  }
  const about=read('app/src/main/java/dev/homedroid/EditionAbout.kt');
  assert.match(about,/packageManager\.getPackageInfo\(context\.packageName, 0\)\.versionName/);
  assert.match(about,/getString\(R\.string\.brand_installed_version, version\)/);
  const history=JSON.parse(read('app/src/main/assets/release-history.json'));
  assert.equal(history[0].version,b.technicalVersion);
  assert.equal(history[0].pt.title,'ServerDroid — Heitor');
  assert.equal(history[0].en.title,'ServerDroid — Heitor');
  assert.ok(read('docs/releases/v'+b.technicalVersion+'.md').startsWith('# ServerDroid — Heitor ('+b.technicalVersion+')'));
  assert.ok(fs.existsSync('docs/releases/v'+b.technicalVersion+'.md'));
});
test('shared vector mark and compatible protocol',()=>{
  const svg=read('app/src/main/assets/favicon.svg');
  assert.equal(svg,read('site/img/homedroid-mark.svg'));
  assert.equal(svg,read('docs/logo/serverdroid-mark.svg'));
  assert.match(svg,/aria-label="ServerDroid"/);
  assert.match(read('app/src/main/res/drawable/ic_launcher_fg.xml'),/#91EF22/);
  const dash=read('app/src/main/assets/dashboard.html');
  assert.match(dash,/<title>ServerDroid<\/title>/);
  assert.match(dash,/X-Homedroid-Request/);
  assert.match(dash,/data-tab="overview"/);
});

test('no numbered edition on current surfaces (history keeps its titles)',()=>{
  // Ordem do mantenedor (19/12/2026): a edição é só "Heitor", sem número.
  // Títulos antigos em CHANGELOG, docs/releases/v*.md antigos e entradas
  // antigas do release-history.json são histórico e não entram aqui.
  const surfaces=[
    'README.md','desktop/README.md','desktop/src/ui.html','desktop/src/main.rs',
    'desktop/Cargo.toml','docs/BRAND_STANDARD.md','site/img/serverdroid-social.svg',
    'app/src/main/assets/brand-release.json',
    'app/src/main/res/values/strings.xml','app/src/main/res/values-pt-rBR/strings.xml',
    'tools/marketing/serverdroid-landing.mjs','tools/marketing/build-fork-site.mjs',
    'site/pt-br/index.html','docs/releases/v'+JSON.parse(read('app/src/main/assets/brand-release.json')).technicalVersion+'.md'
  ];
  for(const f of surfaces) assert.doesNotMatch(read(f),/heitor[\s-]+\d|editionVersion/i,f);
  assert.match(read('README.md'),/^# ServerDroid — Heitor$/m);
  // PENDENTE (token sem escopo workflow): em .github/workflows/release.yml,
  // trocar jq -r '.edition + " " + .editionVersion' por jq -r '.edition'
  // para o título sair "ServerDroid — Heitor (2.0.8)" sem espaço duplo.
  // Sem a troca, editionVersion ausente já impede o número no título.
});
