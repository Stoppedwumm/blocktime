const statusLine = document.querySelector("output");
const field=document.querySelector("input");
async function refresh() {
  const {token}=await chrome.storage.local.get("token");
  const [tab]=await chrome.tabs.query({active:true,currentWindow:true});
  field.required=!token;
  field.placeholder=token ? "New code (optional)" : "00000000";
  field.style.letterSpacing=token ? "normal" : "3px";
  document.querySelector("#pair").textContent=!token ? "Pair this browser" :
    tab.url?.startsWith("https://www.youtube.com/") ? "Share video" : "Reconnect";
  document.querySelector("#stop").hidden=!token;
}
refresh();
document.querySelector("form").onsubmit = async event => {
  event.preventDefault();
  statusLine.textContent = "Connecting…";
  try {
    const [tab] = await chrome.tabs.query({active:true,currentWindow:true});
    const result = await chrome.runtime.sendMessage({
      type:"connect", tab:tab.id, code:document.querySelector("input").value
    });
    field.value="";
    await refresh();
    statusLine.textContent = result;
  } catch (e) { statusLine.textContent = e.message; }
};
document.querySelector("#stop").onclick = async () => {
  statusLine.textContent = await chrome.runtime.sendMessage({type:"disconnect"});
  await refresh();
};
