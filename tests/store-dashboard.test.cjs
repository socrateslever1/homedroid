const {test} = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const html = fs.readFileSync('app/src/main/assets/dashboard.html', 'utf8');
const full = html.split('<script>')[1].split('</script>')[0];
const start = full.indexOf('function modCard(x)');
const end = full.indexOf('// Typical memory and CPU use', start);
assert.ok(start >= 0 && end > start);
const context = vm.createContext({
  modules: {job: {running: false}}, COLORS: {}, GUIDES: {},
  esc: s => String(s).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('"', '&quot;'),
  badge: s => s, icon: () => '', modResources: () => '', videoGuideLink: () => '', modUpdateBtn: () => '',
  appUrl: p => 'http://localhost:' + p
});
vm.runInContext(full.slice(start,end), context);
const app = {id:'immich',name:'Immich',kind:'app',installed:false,enabled:true,state:'stopped',port:2283,description:'Photos'};
const render = extra => context.modCard({...app,...extra});
test('dashboard JavaScript parses', () => assert.doesNotThrow(() => new vm.Script(full)));
test('incompatible service cannot be installed in the web store', () => {
  const card = render({installAllowed:false, installBlock:'<CPU incompatível>'});
  assert.match(card, /data-act="install"[^>]*disabled/);
  assert.match(card, /&lt;CPU incompatível>/);
  assert.doesNotMatch(card, /<CPU incompatível>/);
});
test('compatible service can be installed when no job is running', () => {
  assert.doesNotMatch(render({installAllowed:true}), /data-act="install"[^>]*disabled/);
  context.modules.job.running = true;
  try { assert.match(render({installAllowed:true}), /data-act="install"[^>]*disabled/); }
  finally { context.modules.job.running = false; }
});
test('opening an installed service requires a confirmed response', () => {
  const running = {installed:true,state:'running'};
  assert.doesNotMatch(render(running), /href="http:\/\/localhost:2283"/);
  assert.doesNotMatch(render({...running,responding:false}), /href="http:\/\/localhost:2283"/);
  assert.match(render({...running,responding:true}), /href="http:\/\/localhost:2283"/);
  assert.doesNotMatch(render({...running,responding:true,enabled:false}), /href="http:\/\/localhost:2283"/);
  assert.doesNotMatch(render({...running,responding:true,openable:false}), /href="http:\/\/localhost:2283"/);
});
test('built-in services retain their existing open behavior', () => {
  assert.match(render({kind:'core',id:'web',installed:true,state:'running'}), /href="http:\/\/localhost:2283"/);
});

test('CapitalFlow link is restricted to a verified private HTTPS origin',()=>{
 const cf={id:'capitalflow-cloud',name:'CapitalFlow',port:3005,installed:true,state:'running',responding:true};
 assert.doesNotMatch(render(cf),/href="http:\/\/localhost:3005"/);
 assert.match(render({...cf,remoteUrl:'https://phone.tail1234.ts.net:8443'}),/href="https:\/\/phone.tail1234.ts.net:8443"/);
 assert.doesNotMatch(render({...cf,remoteUrl:'https://evil.example:8443'}),/href="https:\/\/evil/);
});

test('SimpleCapital link is restricted to its verified private HTTPS origin (10000)',()=>{
 const sc={id:'simplecapital',name:'SimpleCapital',port:3006,installed:true,state:'running',responding:true};
 assert.doesNotMatch(render(sc),/href="http:\/\/localhost:3006"/);
 assert.match(render({...sc,remoteUrl:'https://phone.tail1234.ts.net:10000'}),/href="https:\/\/phone.tail1234.ts.net:10000"/);
 assert.doesNotMatch(render({...sc,remoteUrl:'https://evil.example:10000'}),/href="https:\/\/evil/);
 assert.match(render({...sc,remoteUrl:'https://phone.tail1234.ts.net:10000'}),/Abrir/);
});
