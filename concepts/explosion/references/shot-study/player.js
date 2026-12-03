"use strict";

const scenes = window.explosionStudy;
const byId = (id) => document.getElementById(id);
const video = byId("picture");
const audio = byId("listen");
const scrub = byId("scrub");
let scene;
let frame = 0;
let selectedCut = -1;
let selectedAudio = "";
let pending = null;

function timeAt(f) {
  return scene.ptsTicks[f - scene.start] / 16000;
}

function frameAt(t) {
  const ticks = Math.round(t * 16000);
  let lo = 0;
  let hi = scene.ptsTicks.length - 1;
  while (lo < hi) {
    const mid = Math.ceil((lo + hi) / 2);
    if (scene.ptsTicks[mid] <= ticks) lo = mid;
    else hi = mid - 1;
  }
  return Math.min(scene.end - 1, scene.start + lo);
}

function button(label, action) {
  const el = document.createElement("button");
  el.type = "button";
  el.textContent = label;
  el.addEventListener("click", action);
  return el;
}

function showFrame(f) {
  frame = f;
  scrub.value = f;
  byId("position").textContent = "F" + f + " · 片源 " + (scene.originalStart + timeAt(f)).toFixed(3) + " s";
  byId("cursor").style.left = (100 * (f - scene.start) / (scene.end - scene.start - 1)) + "%";
  byId("back").disabled = f === scene.start;
  byId("forward").disabled = f === scene.end - 1;
  const cut = scene.sections.findLastIndex((s) => s[0] <= f);
  if (cut === selectedCut) return;
  selectedCut = cut;
  const [, title, detail] = scene.sections[cut];
  byId("cut-title").textContent = title;
  byId("cut-detail").textContent = detail;
  Array.from(byId("markers").children).forEach((el, i) => el.setAttribute("aria-current", String(i === cut)));
}

function seekFrame(f) {
  f = Math.max(scene.start, Math.min(scene.end - 1, Math.round(f)));
  video.pause();
  pending = f;
  showFrame(f);
  if (video.readyState >= 1) {
    // The midpoint stays within this displayed frame on millisecond-quantized players.
    video.currentTime = (timeAt(f) + timeAt(f + 1)) / 2;
  }
}

function drawWave() {
  const el = byId("wave");
  const w = el.clientWidth;
  const h = el.clientHeight;
  if (!scene || !w || !h) return;
  const ratio = window.devicePixelRatio || 1;
  el.width = Math.round(w * ratio);
  el.height = Math.round(h * ratio);
  const ctx = el.getContext("2d");
  ctx.scale(ratio, ratio);
  const values = scene.wave;
  const top = Math.max(1, ...values);
  ctx.fillStyle = scene.key === "first" ? "#c79b7d" : "#80aebb";
  for (let x = 0; x < w; x++) {
    const first = Math.floor(x * values.length / w);
    const end = Math.max(first + 1, Math.floor((x + 1) * values.length / w));
    let value = 0;
    for (let i = first; i < end; i++) value = Math.max(value, values[i]);
    const height = Math.max(1, (h - 4) * value / top);
    ctx.fillRect(x, (h - height) / 2, 1, height);
  }
}

function selectAudio(name, play) {
  const cuePath = "audio/" + scene.key + "-" + name + ".wav";
  if (selectedAudio !== cuePath) {
    audio.src = cuePath;
    selectedAudio = cuePath;
  } else if (play) {
    audio.currentTime = 0;
  }
  for (const el of byId("cues").querySelectorAll("button")) {
    el.setAttribute("aria-pressed", String(el.dataset.audio === name));
  }
  if (play) {
    video.pause();
    audio.play().catch(() => { byId("media-status").textContent = "可从下方的 WAV 链接直接打开这段原声。"; });
  }
}

function renderCues() {
  const holder = byId("cues");
  holder.replaceChildren();
  for (const [name, from, to, title] of scene.cues) {
    const row = document.createElement("div");
    row.className = "cue";
    const label = scene.key === "first" && name === "impact" ? title + "（去配乐）" : title;
    const pick = button(label, () => selectAudio(name, true));
    pick.dataset.audio = name;
    const range = document.createElement("span");
    range.className = "num";
    range.textContent = "F" + from + "–" + (to - 1) + " · " + (timeAt(to) - timeAt(from)).toFixed(3) + " s";
    row.append(pick, range);
    for (const ext of ["wav", "ogg"]) {
      const link = document.createElement("a");
      link.href = "audio/" + scene.key + "-" + name + "." + ext;
      link.download = "";
      link.textContent = ext === "wav" ? "保存 WAV" : "保存 Ogg";
      row.append(link);
    }
    holder.append(row);
  }
  selectAudio(scene.cues[0][0], false);
}

function selectScene(next, initialFrame = next.start) {
  video.pause();
  audio.pause();
  scene = next;
  selectedCut = -1;
  selectedAudio = "";
  byId("media-status").textContent = "";
  document.documentElement.style.setProperty("--key", scene.key === "first" ? "#ffc48a" : "#a2e0ed");
  for (const el of byId("scenes").children) {
    el.setAttribute("aria-pressed", String(el.dataset.scene === scene.key));
  }
  byId("markers").replaceChildren(...scene.sections.map(([f, title]) => {
    const el = button("", () => seekFrame(f));
    const n = document.createElement("span");
    n.className = "num";
    n.textContent = "F" + f;
    el.append(n, document.createTextNode(title));
    return el;
  }));
  scrub.min = scene.start;
  scrub.max = scene.end - 1;
  byId("span").textContent = (scene.end - scene.start) + " 个连续发布帧 · " + scene.duration.toFixed(3) + " 秒";
  byId("rate").textContent = (scene.rate / 1000) + " kHz · 24-bit WAV · 双声道";
  byId("credit").textContent = scene.episode + "　" + scene.credits;
  byId("upload").href = scene.public;
  byId("official").href = scene.official;
  video.src = scene.video;
  video.playbackRate = Number(byId("speed").value);
  seekFrame(initialFrame);
  renderCues();
  drawWave();
}

for (const item of scenes) {
  const el = button(item.episode + " · " + item.title, () => selectScene(item));
  el.dataset.scene = item.key;
  byId("scenes").append(el);
}
byId("back").addEventListener("click", () => seekFrame(frame - 1));
byId("forward").addEventListener("click", () => seekFrame(frame + 1));
byId("speed").addEventListener("change", (e) => { video.playbackRate = Number(e.target.value); });
scrub.addEventListener("input", () => seekFrame(Number(scrub.value)));
document.addEventListener("keydown", (event) => {
  if (["INPUT", "SELECT", "AUDIO"].includes(event.target.tagName) || event.altKey || event.ctrlKey || event.metaKey) return;
  if (event.key === "ArrowLeft" || event.key === "ArrowRight") {
    event.preventDefault();
    seekFrame(frame + (event.key === "ArrowLeft" ? -1 : 1));
  }
}, true);
video.addEventListener("loadedmetadata", () => {
  if (pending !== null) seekFrame(pending);
});
video.addEventListener("seeked", () => {
  if (pending !== null && frameAt(video.currentTime) === pending) pending = null;
  if (pending === null) showFrame(frameAt(video.currentTime));
});
video.addEventListener("play", () => { pending = null; audio.pause(); });
audio.addEventListener("play", () => video.pause());
audio.addEventListener("playing", () => { byId("media-status").textContent = ""; });
video.addEventListener("timeupdate", () => {
  if (scene && pending === null && !video.seeking && (video.paused || !video.requestVideoFrameCallback)) {
    showFrame(frameAt(video.currentTime));
  }
});
if (video.requestVideoFrameCallback) {
  const onFrame = (_, info) => {
    if (scene && pending === null && !video.paused && !video.seeking) showFrame(frameAt(info.mediaTime));
    video.requestVideoFrameCallback(onFrame);
  };
  video.requestVideoFrameCallback(onFrame);
}
new ResizeObserver(drawWave).observe(byId("wave"));
const [key, rawFrame] = location.hash.slice(1).split("/");
const initial = scenes.find((s) => s.key === key) || scenes.find((s) => s.key === "first");
selectScene(initial, rawFrame && Number.isFinite(Number(rawFrame)) ? Number(rawFrame) : initial.start);
