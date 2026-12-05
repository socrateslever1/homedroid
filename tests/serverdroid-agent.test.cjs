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
