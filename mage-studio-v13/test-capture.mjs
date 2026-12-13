import fs from 'node:fs';
import assert from 'node:assert/strict';
globalThis.window=globalThis;
eval(fs.readFileSync(new URL('./download-capture.js',import.meta.url),'utf8'));
let count=0;
for(const type of ['image/png','video/mp4']){
  const bytes=Uint8Array.from({length:300000},(_,i)=>i%251);
  const url=URL.createObjectURL(new Blob([bytes],{type}));
  URL.revokeObjectURL(url);
  await assert.rejects(fetch(url)); count++;
  const b=await __mageReadDownload(url);
  assert.equal(b.type,type); count++;
  assert.deepEqual(new Uint8Array(await b.arrayBuffer()),bytes); count++;
}
for(const [url,bytes] of [
 ['data:image/png;base64,AAH+/w==',[0,1,254,255]],
 ['data:video/mp4,%00%FFa%80',[0,255,97,128]]
]){
  assert.deepEqual([...new Uint8Array(await (await __mageReadDownload(url)).arrayBuffer())],bytes); count++;
}
const u=URL.createObjectURL(new Blob(['alive']));
assert.equal(await (await __mageReadDownload(u)).text(),'alive');count++;
console.log('PASS '+count+' assertions');process.exit(0);
