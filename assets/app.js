const $ = id => document.getElementById(id);
const form = $("chatForm"), promptBox = $("prompt"), messages = $("chatMessages");
const sendBtn = $("sendBtn"), stopBtn = $("stopBtn"), activity = $("activity");
let controller = null, welcome = $("welcome");

function scrollBottom() { messages.scrollTop = messages.scrollHeight; }
function makeMessage(role, text = "") {
  const wrap = document.createElement("article");
  wrap.className = "message " + (role === "user" ? "user-message" : "assistant-message");
  const avatar = document.createElement("div");
  avatar.className = "avatar";
  avatar.textContent = role === "user" ? "तुम" : "B✦";
  const body = document.createElement("div");
  body.className = "message-body";
  const label = document.createElement("div");
  label.className = "message-label";
  label.textContent = role === "user" ? "आप" : "BIGGOJ";
  const content = document.createElement("div");
  content.className = "message-text";
  content.textContent = text;
  body.append(label, content);
  wrap.append(avatar, body);
  messages.appendChild(wrap);
  scrollBottom();
  return {wrap, content, body};
}
function addSources(parent, sources) {
  if (!Array.isArray(sources) || !sources.length) return;
  const section = document.createElement("section");
  section.className = "sources";
  const heading = document.createElement("b");
  heading.textContent = "वेब स्रोत";
  section.appendChild(heading);
  sources.forEach(source => {
    if (!source.url || !/^https?:\/\//i.test(source.url)) return;
    const link = document.createElement("a");
    link.href = source.url;
    link.target = "_blank";
    link.rel = "noopener noreferrer";
    link.textContent = source.title || source.source || source.url;
    const note = document.createElement("small");
    note.textContent = source.description || source.source || "";
    const item = document.createElement("div");
    item.className = "source-item";
    item.append(link, note);
    section.appendChild(item);
  });
  parent.appendChild(section);
}
function renderAnswer(target, data) {
  target.textContent = data.answer || "कोई जवाब नहीं मिला।";
  const mode = document.createElement("small");
  mode.className = "answer-mode";
  mode.textContent = data.mode === "instant-chat" ? "तुरंत जवाब · बिना सर्च" :
    data.mode === "web-extractive" ? "वेब स्रोतों से तैयार जवाब · बिना भारी AI मॉडल" :
    "वेब परिणाम उपलब्ध नहीं";
  target.appendChild(document.createElement("br"));
  target.appendChild(mode);
  addSources(target.parentElement, data.research);
  scrollBottom();
}
function addStep(title, detail) {
  activity.textContent = detail ? title + " — " + detail : title;
}
async function health() {
  try {
    const response = await fetch("/api/health");
    if (!response.ok) throw new Error();
    $("connection").textContent = "Python backend online";
    $("modelStatus").textContent = "वेब रिसर्च · बिना AI मॉडल";
  } catch {
    $("connection").textContent = "Backend से कनेक्शन नहीं";
    $("modelStatus").textContent = "Server offline";
  }
}
async function loadHistory() {
  try {
    const response = await fetch("/api/chat/history");
    const data = await response.json();
    const host = $("history");
    host.replaceChildren();
    (data.messages || []).slice(-30).reverse().forEach(item => {
      const button = document.createElement("button");
      button.className = "history-item";
      button.textContent = item.prompt;
      button.title = item.prompt;
      button.addEventListener("click", () => {
        if (welcome?.isConnected) welcome.remove();
        makeMessage("user", item.prompt);
        const assistant = makeMessage("assistant");
        assistant.content.textContent = item.answer || "";
        addSources(assistant.body, item.research || []);
        scrollBottom();
      });
      host.appendChild(button);
    });
    if (!host.children.length) host.innerHTML = '<p class="history-empty">आपकी चैट यहाँ सेव होगी।</p>';
  } catch {}
}
async function sendMessage(text) {
  const prompt = text.trim();
  if (!prompt || controller) return;
  if (welcome?.isConnected) welcome.remove();
  makeMessage("user", prompt);
  const assistant = makeMessage("assistant");
  const thinking = document.createElement("span");
  thinking.className = "thinking";
  thinking.textContent = "सोच रहा हूँ…";
  assistant.content.appendChild(thinking);
  controller = new AbortController();
  sendBtn.disabled = true;
  stopBtn.disabled = false;
  addStep("सवाल भेजा गया", "Biggoj काम कर रहा है");
  try {
    const response = await fetch("/api/run/stream", {
      method: "POST", headers: {"Content-Type": "application/json"},
      body: JSON.stringify({prompt}), signal: controller.signal
    });
    if (!response.ok) throw new Error("Server request failed");
    const reader = response.body.getReader(), decoder = new TextDecoder();
    let buffer = "";
    while (true) {
      const {value, done} = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, {stream: true});
      const chunks = buffer.split("\n\n");
      buffer = chunks.pop();
      for (const chunk of chunks) {
        const line = chunk.split("\n").find(row => row.startsWith("data:"));
        if (!line) continue;
        const event = JSON.parse(line.slice(5).trim());
        if (event.type === "step") addStep(event.title, event.detail);
        if (event.type === "result") renderAnswer(assistant.content, event.data);
        if (event.type === "error") assistant.content.textContent = event.message;
      }
    }
    if (thinking.isConnected) thinking.remove();
    activity.textContent = "जवाब पूरा हुआ। अगला सवाल पूछो।";
    loadHistory();
  } catch (error) {
    if (thinking.isConnected) thinking.remove();
    assistant.content.textContent = error.name === "AbortError" ? "यह जवाब रोक दिया गया।" : "कनेक्शन में समस्या आई। कृपया फिर कोशिश करें।";
    activity.textContent = "काम रुक गया।";
  } finally {
    controller = null;
    sendBtn.disabled = false;
    stopBtn.disabled = true;
    promptBox.focus();
  }
}
form.addEventListener("submit", event => {
  event.preventDefault();
  const value = promptBox.value;
  promptBox.value = "";
  promptBox.style.height = "auto";
  sendMessage(value);
});
promptBox.addEventListener("input", () => {
  promptBox.style.height = "auto";
  promptBox.style.height = Math.min(promptBox.scrollHeight, 150) + "px";
});
promptBox.addEventListener("keydown", event => {
  if (event.key === "Enter" && !event.shiftKey) {
    event.preventDefault();
    form.requestSubmit();
  }
});
stopBtn.addEventListener("click", () => controller?.abort());
$("newChat").addEventListener("click", () => {
  messages.replaceChildren();
  messages.appendChild(welcome);
  activity.textContent = "नई चैट शुरू हुई।";
  promptBox.focus();
});
document.querySelectorAll("[data-prompt]").forEach(button => {
  button.addEventListener("click", () => sendMessage(button.dataset.prompt));
});
health();
loadHistory();
