const {test}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
test('agent memory is opt-in, private to the phone and local-model only',()=>{
 const m=read('app/src/main/java/dev/homedroid/Mcp.kt');
 const ui=read('app/src/main/assets/dashboard.html');
 assert.match(m,/useMemory && fromPeer/);
 assert.match(m,/AgentMemoryCore.requireLocal\(useMemory, target.local\)/);
 assert.match(m,/body.optBoolean\("useMemory", false\)/);
 assert.match(ui,/id="mcpUseMemory"/);
 assert.match(ui,/history, useMemory,/);
 assert.match(ui,/if \(useMemory && !selected\?\.local\)/);
});
test('scheduled routines pin the model and bound the queue',()=>{
 const r=read('app/src/main/java/dev/homedroid/Routines.kt');
 assert.match(r,/queued.size >= maxQueued \|\| !queued.add\(id\)/);
 assert.match(r,/ai.complete\(target,/);
 assert.doesNotMatch(r,/ai.chat\(model,/);
 assert.match(r,/sections.any \{ it.email \} && !target.local/);
});

test('local-only routine rejects cloud fallback and persists the choice',()=>{
 const r=read('app/src/main/java/dev/homedroid/Routines.kt');
 const ui=read('app/src/main/assets/dashboard.html');
 assert.match(r,/r.optBoolean\("localOnly", false\) && !target.local/);
 assert.match(r,/\.put\("localOnly", localOnly\)/);
 assert.match(r,/android.util.AtomicFile\(path\)/);
 assert.match(ui,/localOnly: f.localOnly.checked/);
 assert.match(ui,/name="localOnly"/);
});

test('agent chat sends strict local and lightweight flags and restores controls after a stale reply',async()=>{
 const vm=require('node:vm');
 const ui=read('app/src/main/assets/dashboard.html');
 const src=ui.slice(ui.indexOf('async function mcpAsk(text)'),ui.indexOf("$('#mcpForm').onsubmit"));
 const inputs={mcpUseMemory:{checked:false},mcpLocalOnly:{checked:true},mcpSimpleChat:{checked:true}};
 const mcpx={busy:false,model:'local/qwen',models:[{id:'local/qwen',local:true},{id:'cloud/test',local:false}],msgs:[],pending:[]};
 let sent,draws=0,warnings=0;
 const ctx=vm.createContext({mcpx,node:null,authed:true,$:id=>inputs[id.slice(1)],agentHistory:()=>[],drawMcpChat:()=>draws++,drawMcpPending:()=>{},toast:()=>warnings++,api:async(_p,o)=>{sent=o.body;ctx.node='another';mcpx.msgs=[];return {reply:'stale'};}});
 vm.runInContext(src,ctx);
 await ctx.mcpAsk('hello');
 assert.equal(sent.localOnly,true);assert.equal(sent.simpleChat,true);
 assert.equal(mcpx.busy,false);assert.equal(mcpx.msgs.length,0);assert.equal(draws,2);
 ctx.node=null;mcpx.model='cloud/test';sent=null;
 await ctx.mcpAsk('hello');assert.equal(sent,null);assert.equal(warnings,1);
});

test('Hermes action displays scoped local settings and supports explicit revocation',async()=>{
 const vm=require('node:vm');
 const ui=read('app/src/main/assets/dashboard.html');
 const start=ui.indexOf('  async mcpHermes(b) {'),end=ui.indexOf('  async mcpMemoryEdit()',start);
 const methods=ui.slice(start,end), requests=[], copied=[];
 const state={enabled:true,running:true,url:'http://127.0.0.1:8092/v1',model:'local/qwen',key:'fake-test-key'};
 let choice={checks:[false,false]};
 const ctx=vm.createContext({node:null,authed:true,mcpx:{busy:false},api:async(p,o)=>{requests.push([p,o]);return state;},ask:async()=>choice,esc:x=>x,copyText:async x=>copied.push(x),toast:()=>{}});
 const act=vm.runInContext('({'+methods+'})',ctx), button={disabled:false};
 await act.mcpHermes(button);
 assert.equal(JSON.parse(copied[0]).base_url,state.url);assert.equal(button.disabled,false);
 choice={checks:[false,true]};await act.mcpHermes(button);
 assert.equal(requests.at(-1)[1].body.action,'disable');
});
