const originFor = {video:"https://www.youtube.com", music:"https://music.youtube.com"};
const local = "http://127.0.0.1:38761";

async function connect({tab,code}) {
  const url = new URL((await chrome.tabs.get(tab)).url);
  const kind = Object.keys(originFor).find(k => originFor[k] === url.origin);
  if (!kind) throw Error("Open YouTube or YouTube Music in this tab first.");
  const check = await fetch(local+"/pair", {
    method:"POST", headers:{"X-Blocktime":code}, redirect:"error", signal:AbortSignal.timeout(3000)
  });
  if (!check.ok) throw Error("Check the phone code and try again.");
  if (!(await chrome.runtime.getContexts({contextTypes:["OFFSCREEN_DOCUMENT"]})).length) {
    await chrome.offscreen.createDocument({
      url:"link.html", reasons:["USER_MEDIA"],
      justification:"Show the selected YouTube tab's player on the local Blocktime handset."
    });
  }
  await chrome.runtime.sendMessage({type:"remove",kind});
  const streamId = kind==="video" ? await chrome.tabCapture.getMediaStreamId({targetTabId:tab}) : null;
  return await chrome.runtime.sendMessage({type:"start",kind,tab,code,streamId});
}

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
  if (message.type==="connect") connect(message).then(reply,e=>reply(e.message));
  else if (message.type==="inspect") inspect(message).then(reply,()=>reply(null));
  else if (message.type==="disconnect") chrome.offscreen.closeDocument().then(()=>reply(true),()=>reply(false));
  else return;
  return true;
});
chrome.tabs.onUpdated.addListener((tab,change)=>{
  if (change.status==="loading") chrome.runtime.sendMessage({type:"loading",tab}).catch(()=>{});
});
chrome.tabs.onRemoved.addListener(tab=>chrome.runtime.sendMessage({type:"closed",tab}).catch(()=>{}));
