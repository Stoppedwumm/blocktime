const originFor = {video:"https://www.youtube.com", music:"https://music.youtube.com"};
const local = "http://127.0.0.1:38761";
const alarm = "blocktime-reconnect";
let timer, lastRequest, lastAttempt, pending=Promise.resolve();

// Serialize changes so an automatic reconnect cannot replace a manual video share.
function serial(work) {
  const result=pending.then(work);
  pending=result.catch(()=>{});
  return result;
}

async function request(path,token) {
  const response=await fetch(local+"/"+path, {
    method:"POST", headers:token ? {"X-Blocktime":token} : {}, redirect:"error",
    cache:"no-store", signal:AbortSignal.timeout(2500)
  });
  if (!response.ok) throw Error(path==="pair" ? "Check the phone code and try again." : "Link unavailable");
  if (response.status!==204) return response.json();
}

async function offscreen() {
  return (await chrome.runtime.getContexts({contextTypes:["OFFSCREEN_DOCUMENT"]})).length>0;
}

async function attach(kind,tab,token,share=false) {
  if (!await offscreen()) {
    await chrome.offscreen.createDocument({
      url:"link.html", reasons:["USER_MEDIA"],
      justification:"Show the selected YouTube tab's player on the local Blocktime handset."
    });
  }
  const current=await chrome.runtime.sendMessage({type:"attached",kind});
  if (current?.tab===tab && (!share || current.sharing)) return "Connected";
  await chrome.runtime.sendMessage({type:"remove",kind});
  let streamId=null;
  if (share) {
    try { streamId=await chrome.tabCapture.getMediaStreamId({targetTabId:tab}); }
    catch { /* Playback controls work even when Chrome denies capture. */ }
  }
  const result=await chrome.runtime.sendMessage({type:"start",kind,tab,code:token,streamId});
  if (share && !streamId) return "Controls connected. Click Share video on the YouTube tab to retry.";
  return result;
}

async function demand(token) {
  // Check that this is the paired Minecraft instance before sending the secret.
  if (await request("identity")!==token.slice(0,16)) throw Error("Different instance");
  return request("demand",token);
}

async function ensureTab(token,kind,id) {
  if (!originFor[kind]) return;
  const tabs=await chrome.tabs.query({url:originFor[kind]+"/*"});
  if (await offscreen()) {
    const current=await chrome.runtime.sendMessage({type:"attached",kind});
    if (current && tabs.some(t=>t.id===current.tab)) {
      lastRequest=id;
      return;
    }
  }
  // Closing a tab deliberately should not trigger a loop. Reopening the phone
  // app creates a fresh request, even if it is the same site.
  if (!tabs.length && lastRequest===id) return;
  let tab=tabs.find(t=>t.audible) || tabs.find(t=>t.active) || tabs[0];
  if (!tab) {
    tab=await chrome.tabs.create({url:originFor[kind]+"/",active:false});
  }
  lastRequest=id;
  if (tab.discarded) await chrome.tabs.reload(tab.id);
  if (!tab.url || tab.status==="loading" || tab.discarded) return;
  await attach(kind,tab.id,token);
}

async function reconnect() {
  clearTimeout(timer);
  const {token}=await chrome.storage.local.get("token");
  if (!token) return;
  try {
    const state=await demand(token);
    if (state.kind) await ensureTab(token,state.kind,state.request);
    lastAttempt=true;
  } catch {
    // Minecraft is usually closed. Keep the saved link for the next launch.
    lastAttempt=false;
  }
  timer=setTimeout(()=>serial(reconnect),lastAttempt ? 1200 : 2000);
}

async function connect({tab,code}) {
  let {token}=await chrome.storage.local.get("token");
  if (code) {
    token=await request("pair",code);
    if (!/^[a-f0-9]{64}$/.test(token)) throw Error("Update the Blocktime mod.");
    await chrome.storage.local.set({token});
    if (await offscreen()) await chrome.offscreen.closeDocument();
    lastRequest=null;
    await chrome.alarms.create(alarm,{periodInMinutes:1});
  }
  if (!token) throw Error("Enter the code from the phone.");
  const state=await demand(token);
  const info=await chrome.tabs.get(tab);
  const kind=Object.keys(originFor).find(k=>info.url?.startsWith(originFor[k]+"/"));
  try {
    if (kind) {
      const result=await attach(kind,tab,token,kind==="video");
      if (state.kind===kind) lastRequest=state.request;
      return result;
    }
    await ensureTab(token,state.kind,state.request);
    return "Paired. For video, click Share video on the YouTube tab.";
  } finally {
    clearTimeout(timer);
    timer=setTimeout(()=>serial(reconnect),1200);
  }
}

async function disconnect() {
  clearTimeout(timer);
  await chrome.alarms.clear(alarm);
  const {token}=await chrome.storage.local.get("token");
  await chrome.storage.local.remove("token");
  if (await offscreen()) await chrome.offscreen.closeDocument();
  if (token) {
    try {
      if (await request("identity")===token.slice(0,16)) await request("forget",token);
      else return "Forgot browser pairing. Press Right on the phone's reconnect screen to clear its key.";
    } catch { return "Forgot browser pairing. Press Right on the phone's reconnect screen to clear its key."; }
  }
  return "Pairing removed";
}

chrome.runtime.onStartup.addListener(()=>serial(reconnect));
chrome.alarms.onAlarm.addListener(a=>{if(a.name===alarm) serial(reconnect);});
chrome.storage.local.setAccessLevel({accessLevel:"TRUSTED_CONTEXTS"});
serial(reconnect);

// Executed only in the explicitly paired tab, in Chrome's isolated world.
function readPlayer(origin,command) {
  if (location.origin!==origin) return null;
  const music = location.hostname==="music.youtube.com";
  const get = selector => document.querySelector(selector);
  const media = get("video.html5-main-video") || get("video, audio");
  const player = get("#movie_player");
  const ad = player?.classList.contains("ad-showing");
  const action = command?.action;
  if (action==="search") {
    const path = music ? "/search?q=" : "/results?search_query=";
    location.assign(path+encodeURIComponent(command.value.slice(0,60)));
    return {loading:true};
  }
  if (action==="watch" && /^[a-zA-Z0-9_-]{11}$/.test(command.value)) {
    location.assign("/watch?v="+command.value);
    return {loading:true};
  }
  if (media) {
    if (action==="toggle") {
      if (media.paused) media.play().catch(()=>{});
      else media.pause();
    }
    if (action==="louder" || action==="quieter") {
      media.muted=false;
      media.volume=Math.max(0,Math.min(1,media.volume+(action==="louder" ? .1 : -.1)));
    }
    if (!ad && Number.isFinite(media.duration)) {
      if (action==="forward") media.currentTime=Math.min(media.duration,media.currentTime+10);
      if (action==="rewind") media.currentTime=Math.max(0,media.currentTime-10);
    }
    if (!ad && (action==="next" || action==="prev")) {
      const selector = music ? (action==="next" ? ".next-button" : ".previous-button") :
        (action==="next" ? ".ytp-next-button" : ".ytp-prev-button");
      const button=get((music ? "ytmusic-player-bar " : "#movie_player ")+selector);
      if (button && !button.disabled && button.getAttribute("aria-disabled")!=="true") button.click();
      else if (action==="prev") media.currentTime=0;
    }
  }
  const results=[];
  const links=music ? "ytmusic-responsive-list-item-renderer a[href*='watch?v='], ytmusic-card-shelf-renderer a[href*='watch?v=']" :
    "a#video-title, a#video-title-link, a.yt-lockup-metadata-view-model__title";
  for (const link of document.querySelectorAll(links)) {
    const id=new URL(link.href,location.href).searchParams.get("v");
    const title=(link.title || link.textContent).trim().slice(0,120);
    if (title && /^[a-zA-Z0-9_-]{11}$/.test(id || "") && !results.some(r=>r.id===id)) results.push({id,title});
    if (results.length===15) break;
  }
  const text = sel => get(sel)?.textContent.trim().slice(0,120);
  const rect=media?.getBoundingClientRect();
  const crop=!music && rect?.width>50 && rect.height>30 && rect.top>=-1 && rect.left>=-1 &&
    rect.right<=innerWidth+1 && rect.bottom<=innerHeight+1 ?
    [rect.left/innerWidth,rect.top/innerHeight,rect.width/innerWidth,rect.height/innerHeight] : null;
  return {
    title:(music ? text("ytmusic-player-bar .title") : text("ytd-watch-metadata h1")) || document.title.slice(0,120),
    artist:(music ? text("ytmusic-player-bar .byline") : text("#owner #channel-name")) || (music ? "YouTube Music" : "YouTube"),
    elapsed:Math.floor(media?.currentTime || 0), duration:Number.isFinite(media?.duration) ? Math.floor(media.duration) : 0,
    volume:media?.muted ? 0 : Math.round((media?.volume || 0)*100),playing:!!media && !media.paused,
    results,crop,picture:!!crop,query:new URL(location.href).searchParams.get(music ? "q" : "search_query") || ""
  };
}

async function inspect({tab,kind,command}) {
  const current=await chrome.tabs.get(tab);
  if (!current.url || new URL(current.url).origin!==originFor[kind]) return null;
  if (current.status==="loading") return {loading:true};
  const [response]=await chrome.scripting.executeScript({
    target:{tabId:tab},func:readPlayer,args:[originFor[kind],command || null]
  });
  return response.result;
}

chrome.runtime.onMessage.addListener((message,sender,reply)=>{
  if (sender.id!==chrome.runtime.id) return;
  if (message.type==="connect") serial(()=>connect(message)).then(reply,e=>reply(e.message));
  else if (message.type==="inspect") inspect(message).then(reply,()=>reply(null));
  else if (message.type==="disconnect") serial(disconnect).then(reply,e=>reply(e.message));
  else return;
  return true;
});
chrome.tabs.onUpdated.addListener((tab,change)=>{
  if (change.status==="loading") chrome.runtime.sendMessage({type:"loading",tab}).catch(()=>{});
});
chrome.tabs.onRemoved.addListener(tab=>chrome.runtime.sendMessage({type:"closed",tab}).catch(()=>{}));
