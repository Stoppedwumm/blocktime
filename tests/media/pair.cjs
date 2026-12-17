// Run from the repository root with PairFixture, a built client JAR and Gson on CLASSPATH.
const assert=require("node:assert/strict");
const fs=require("node:fs"), vm=require("node:vm");
const child=require("node:child_process").spawn("java",["net.stoppedwumm.blocktime.PairFixture"],
  {stdio:["pipe","pipe","inherit"]});
const lines=require("node:readline").createInterface({input:child.stdout})[Symbol.asyncIterator]();
async function phone(command) {
  child.stdin.write(command+"\n");
  const line=await lines.next();
  assert.ok(!line.done);
  return line.value;
}

const storage={}, tabs=[], sessions={};
let captures=0, creates=0;
const noop=()=>{}, event={addListener:noop};
const chrome={
  runtime:{onMessage:event,onStartup:event,getContexts:async()=>[{}],sendMessage:async m=>{
    if(m.type==="attached") return sessions[m.kind];
    if(m.type==="remove") delete sessions[m.kind];
    if(m.type==="start") sessions[m.kind]={tab:m.tab,sharing:!!m.streamId};
  }},
  offscreen:{closeDocument:async()=>{for(const k of Object.keys(sessions)) delete sessions[k];}},
  tabCapture:{getMediaStreamId:async()=>{captures++;return "stream";}},
  alarms:{onAlarm:event,create:noop,clear:noop},
  storage:{local:{get:async()=>storage,set:async v=>Object.assign(storage,v),
    remove:async k=>delete storage[k],setAccessLevel:noop}},
  tabs:{onUpdated:event,onRemoved:event,
    query:async({url})=>tabs.filter(t=>t.url.startsWith(url.slice(0,-1))),
    get:async id=>tabs.find(t=>t.id===id) || {url:"https://example.org/"},
    create:async({url})=>{const t={id:++creates,url,status:"complete"};tabs.push(t);return t;}}
};

function worker() {
  const ctx=vm.createContext({chrome,AbortSignal,URL,setTimeout:noop,clearTimeout:noop,
    fetch:(url,opts)=>fetch(url,{...opts,headers:{...opts.headers,Origin:"chrome-extension://"+"a".repeat(32)}})});
  vm.runInContext(fs.readFileSync("media-link/worker.js","utf8"),ctx);
  return ctx;
}

(async()=>{
  let w=worker();
  const [code,paired]=(await phone("video")).split(" ");
  assert.equal(paired,"false");
  await w.serial(()=>w.connect({tab:99,code}));
  const track={query:"",title:"Test",artist:"Fixture",results:[],picture:true,sharing:true};
  const post=(path,body,token)=>fetch("http://127.0.0.1:38761/"+path,{method:"POST",
    headers:{"X-Blocktime":token,Origin:"chrome-extension://"+"a".repeat(32)},body});
  assert.equal((await post("video",JSON.stringify(track),code)).status,403);
  assert.equal((await post("video",JSON.stringify(track),storage.token)).status,200);
  assert.equal((await post("frame",new Uint8Array(108*61*4),storage.token)).status,204);
  assert.equal(creates,1);
  assert.equal(tabs[0].url,"https://www.youtube.com/");
  assert.equal(captures,0);
  await w.connect({tab:1});
  assert.equal(captures,1);
  await w.reconnect();
  assert.equal(creates,1);
  await phone("music");
  await w.reconnect();
  assert.equal(creates,2);
  assert.equal(tabs[1].url,"https://music.youtube.com/");
  await phone("hide");
  tabs.pop();
  delete sessions.music;
  await w.reconnect();
  assert.equal(creates,2);
  await phone("restart");
  assert.match(await phone("music"),/ true$/);
  await chrome.offscreen.closeDocument();
  w=worker();
  await w.serial(w.reconnect);
  assert.equal(creates,3);
  tabs.pop();
  delete sessions.music;
  await w.reconnect();
  assert.equal(creates,3);
  await phone("video");
  await w.reconnect();
  assert.equal(creates,3);
  assert.equal(sessions.video.tab,1);
  assert.equal(captures,1);
  await phone("music");
  await new Promise(resolve=>setTimeout(resolve,5100));
  assert.equal(await phone("fallback"),"true");
  assert.equal(await phone("fallback"),"false");
  const old=storage.token;
  await w.disconnect();
  assert.equal(storage.token,undefined);
  await assert.rejects(w.request("demand",old));
  await phone("restart");
  assert.match(await phone("video"),/ false$/);
  console.log("Pairing, app switching, restart, reuse, fallback and revocation passed");
})().catch(err=>{console.error(err);process.exitCode=1;}).finally(()=>child.stdin.end("quit\n"));
