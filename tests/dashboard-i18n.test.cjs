'use strict';
const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const read=p=>fs.readFileSync(p,'utf8');
const source=read('app/src/main/assets/dashboard.html');
const cat=JSON.parse(read('app/src/main/assets/dashboard-pt-BR.json'));
const baseline=JSON.parse(read('tests/dashboard-i18n-baseline.json'));
const boundary=source.indexOf('<body>');
const body=source.slice(boundary);
const patches=new Map(cat.patches);
const regexEscape=x=>x.replace(/[.*+?^$\x7b\x7d()|[\]\\]/g,'\\$&');
function render(){
  const pattern=new RegExp([...patches.keys()].sort((a,b)=>b.length-a.length).map(regexEscape).join('|'),'g');
  return source.slice(0,boundary).replace('<html lang="en">','<html lang="pt-BR">')+body.replace(pattern,m=>patches.get(m));
}
test('reviewed dashboard catalogue matches source and does not alter route identities',()=>{
  assert.equal(cat.schema,1);
  assert.equal(patches.size,cat.patches.length);
  for(const [from,to] of patches){assert.ok(body.includes(from), 'stale: '+from);assert.ok(to.trim());}
  const pt=render();
  assert.match(pt,/<html lang="pt-BR">/);
  assert.match(pt,/>Visão geral</);
  assert.match(pt,/>Configurações</);
  assert.match(pt,/>Entrar</);
  assert.match(pt,/>Atualizar</);
  const routeKeys=s=>[...s.matchAll(/\b(?:data-tab|data-view|data-act|id)="([^"]+)"/g)].map(m=>m[0]);
  assert.deepEqual(routeKeys(pt),routeKeys(source));
  for(const m of pt.matchAll(/<script(?:\s[^>]*)?>([\s\S]*?)<\/script>/g)) new vm.Script(m[1]);
});
test('new static UI text requires a reviewed Portuguese translation or documented technical exception',()=>{
  const staticHtml=body.slice(0,body.indexOf('<script>'));
  const pt=render().slice(render().indexOf('<body>'));
  const ptStatic=pt.slice(0,pt.indexOf('<script>'));
  const translated=new Set(cat.patches.map(([from,to])=>from===to?'':from));
  for(const m of staticHtml.matchAll(/>([^<>{}\n]+)</g)){
    const value=m[1].trim();
    if(!/[A-Za-z]{2}/.test(value))continue;
    assert.ok(translated.has(m[0])||baseline.text.includes(value),'Unreviewed static UI text: '+value);
  }
  for(const m of staticHtml.matchAll(/\b(?:title|aria-label|placeholder|alt)="([^"]+)"/g)){
    if(!/[A-Za-z]{2}/.test(m[1]))continue;
    assert.ok(translated.has(m[0])||baseline.attributes.includes(m[1]),'Unreviewed UI attribute: '+m[1]);
  }
  assert.doesNotMatch(ptStatic,/>Overview<|>Settings<|>Log in<|aria-label="Close navigation"/);
});
test('language microcopy is concise and uses the actual default',()=>{
  for(const dir of ['values','values-pt-rBR']){
    const xml=read('app/src/main/res/'+dir+'/strings.xml');
    const copy=xml.match(/<string name="settings_language_body">([^<]+)<\/string>/)[1];
    assert.ok(copy.length<=80);
    assert.doesNotMatch(copy,/English is selected by default|Inglês é o padrão|still in English|ainda estão em inglês/i);
  }
  assert.match(read('app/src/main/java/dev/homedroid/LocaleCore.kt'),/const val DEFAULT = PORTUGUESE_BRAZIL/);
  const dashboard=read('app/src/main/java/dev/homedroid/Dashboard.kt');
  assert.match(dashboard,/LocaleCore\.effective\(cfg\.language/);
  assert.match(dashboard,/lastUpdateTime\}-\$language/);
});
test('home server toggle is Portuguese in both states',()=>{
  const pt=render();
  const fn=pt.slice(pt.indexOf('function renderHomeServer'),pt.indexOf('async function renderSettings'));
  assert.match(fn,/h\.mode \? 'Desligar' : 'Ligar servidor em casa'/);
  assert.doesNotMatch(fn,/'Turn off'|'Turn on home server'/);
});
