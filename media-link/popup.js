const statusLine = document.querySelector("output");
document.querySelector("form").onsubmit = async event => {
  event.preventDefault();
  statusLine.textContent = "Connecting…";
  try {
    const [tab] = await chrome.tabs.query({active:true,currentWindow:true});
    const result = await chrome.runtime.sendMessage({
      type:"connect", tab:tab.id, code:document.querySelector("input").value
    });
    statusLine.textContent = result;
  } catch (e) { statusLine.textContent = e.message; }
};
document.querySelector("#stop").onclick = async () => {
  await chrome.runtime.sendMessage({type:"disconnect"});
  statusLine.textContent = "Disconnected";
};
