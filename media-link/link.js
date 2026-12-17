const sessions=new Map();
const canvas=document.createElement("canvas");
canvas.width=108;
canvas.height=61;
const ctx=canvas.getContext("2d",{willReadFrequently:true});

function stop(s) {
  if (!s || sessions.get(s.kind)!==s) return;
  sessions.delete(s.kind);
  clearTimeout(s.timer);
  clearTimeout(s.frameTimer);
  s.video?.srcObject?.getTracks().forEach(t=>t.stop());
}

async function post(s,path,body) {
  const r=await fetch("http://127.0.0.1:38761/"+path,{
    method:"POST",headers:{"X-Blocktime":s.code},body,redirect:"error",signal:AbortSignal.timeout(2500)
  });
  if (!r.ok) throw Error("Disconnected");
  return r;
}

async function frame(s) {
  if (sessions.get(s.kind)!==s) return;
  const v=s.video;
  if (s.visible && s.crop && v.readyState>=2 && performance.now()-s.updated<600) {
    const [x,y,w,h]=s.crop;
    const width=w*v.videoWidth, height=h*v.videoHeight;
    const scale=Math.min(108/width,61/height);
    ctx.fillStyle="#000";
    ctx.fillRect(0,0,108,61);
    ctx.drawImage(v,x*v.videoWidth,y*v.videoHeight,width,height,
      (108-width*scale)/2,(61-height*scale)/2,width*scale,height*scale);
    try { await post(s,"frame",ctx.getImageData(0,0,108,61).data); }
    catch { stop(s); return; }
  }
  s.frameTimer=setTimeout(()=>frame(s),90);
}

async function poll(s) {
  if (sessions.get(s.kind)!==s) return;
  try {
    const state=await chrome.runtime.sendMessage({type:"inspect",tab:s.tab,kind:s.kind,command:s.command});
    if (!state || sessions.get(s.kind)!==s) return stop(s);
    s.command=null;
    s.crop=state.crop;
    s.updated=performance.now();
    if (!state.loading) {
      state.sharing=!!s.video;
      const response=await post(s,s.kind,JSON.stringify(state));
      const data=await response.json();
      s.visible=data.visible;
      s.command=data.command;
    }
    s.timer=setTimeout(()=>poll(s),s.command ? 10 : s.visible ? 250 : 850);
  } catch { stop(s); }
}

async function start(s) {
  sessions.set(s.kind,s);
  if (s.streamId) {
    s.video=document.createElement("video");
    s.video.muted=true;
    const stream=await navigator.mediaDevices.getUserMedia({audio:false,video:{
      mandatory:{chromeMediaSource:"tab",chromeMediaSourceId:s.streamId,maxFrameRate:12}
    }});
    if (sessions.get(s.kind)!==s) { stream.getTracks().forEach(t=>t.stop()); return "Cancelled"; }
    s.video.srcObject=stream;
    stream.getVideoTracks()[0].onended=()=>stop(s);
    await s.video.play();
    frame(s);
  }
  poll(s);
  return "Connected. Return to Minecraft.";
}

chrome.runtime.onMessage.addListener((msg,sender,reply)=>{
  if (msg.type==="attached") {
    const s=sessions.get(msg.kind);
    reply(s ? {tab:s.tab,sharing:!!s.video} : null);
    return;
  }
  if (msg.type==="remove") { stop(sessions.get(msg.kind)); reply(true); }
  if (msg.type==="loading" || msg.type==="closed") {
    for (const s of sessions.values()) if (s.tab===msg.tab) {
      s.crop=null;
      if (msg.type==="closed") stop(s);
    }
  }
  if (msg.type==="start") {
    start(msg).then(reply,e=>{stop(msg);reply(e.message);});
    return true;
  }
});
