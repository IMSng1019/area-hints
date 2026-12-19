"use strict";

(() => {
// 这里都是为域名模组设计的试播值，依次为入场、停留、退场的毫秒数。
// 上方短标题沿用现有渲染器的阶段长度。位移和字形仅作示意。
const rhythms = {
  upper:    [500, 3000, 300, "原位渐显，离开时上移"],
  pin:      [220, 1900, 240, "定位标记随主行轻落"],
  crest:    [760, 2300, 550, "饰线展开，主副行依次变亮"],
  line:     [480, 2400, 460, "细线从中间展开，固定淡出"],
  block:    [200, 1600, 420, "粗字由大收稳，缓慢退隐"],
  band:     [360, 2000, 260, "横幅由中间展开再合拢"],
  discover: [420, 2100, 340, "先显示提示语，再显示地名"],
  corner:   [230, 1450, 240, "从角落侧移入场，原位淡出"],
  side:     [240, 1800, 210, "侧边滑入，沿原路撤出"],
  foot:     [320, 1800, 300, "两行字幕轻微上浮"],
  hud:      [190, 1500, 180, "短标牌从左侧揭开"],
  chapter:  [700, 2300, 650, "竖排逐渐显现，副行稍后出现"],
};

const studio = byId("studio");
const time = byId("time");
const styles = [byId("left"), byId("right")];
const stages = [...document.querySelectorAll(".stage")];
let tracks = [];
let ticker = null;
let previewStill = true;

function drawStage(stage, style) {
  const [enter, stay, exit, caption] = rhythms[style];
  const duration = enter + stay + exit;
  const title = byId("domain").value.trim() || "白鹭渡";
  const subtitle = byId("sub").value.trim();
  const label = el("div", "", "label " + style);
  const main = el("b", title);
  const sub = el("small", subtitle);
  const before = el("i");
  const after = el("i");
  const hasSub = subtitle && !["line", "block", "pin"].includes(style);
  label.append(before, main);
  if (hasSub) label.append(sub);
  label.append(after);
  stage.replaceChildren(label);
  const parts = [caption, "入 " + enter, "停 " + stay, "出 " + exit + " ms"];
  if (!hasSub && subtitle) parts.push("单行");
  stage.nextElementSibling.textContent = parts.join(" · ");

  // 依据真实字宽缩放，避免长域名被切掉。竖排按可用高度计算。
  main.style.whiteSpace = "nowrap";
  const vertical = style === "chapter";
  const size = parseFloat(getComputedStyle(main).fontSize);
  const room = stage.clientWidth * (vertical ? .41 : .79);
  const extent = vertical ? main.scrollHeight : main.scrollWidth;
  if (extent > room) main.style.fontSize = size * room / extent + "px";

  // 每层独立停在同一个时间点，文字与装饰的起始时机可以不同。
  function layer(node, from, to = {}, delay = 0) {
    const transform = node === label ? getComputedStyle(label).transform : "none";
    const still = {opacity: 1, transform};
    if (from.clipPath) still.clipPath = "inset(0%)";
    const animation = node.animate([
      {...still, opacity: 0, ...from, offset: 0, easing: "ease-out"},
      {...still, offset: (enter - delay) / (duration - delay)},
      {...still, offset: (enter + stay - delay) / (duration - delay), easing: "ease-in"},
      {...still, opacity: 0, ...to, offset: 1},
    ], {duration: duration - delay, delay, fill: "both"});
    animation.pause();
    tracks.push(animation);
  }

  const slide = (x, y) => ({transform: "translate(" + x + "," + y + ")"});
  if (style === "band" || style === "hud") {
    // 整体横幅以裁切显隐，保持原本定位用的 transform。
    const closed = style === "band" ? "inset(0 50%)" : "inset(0 100% 0 0)";
    layer(label, {clipPath: closed}, {clipPath: closed});
    return;
  }
  if (style === "side") {
    const offset = slide("-24%", "0");
    layer(label, offset, offset);
    return;
  }
  if (style === "line" || style === "crest") {
    for (const rule of [before, after]) layer(rule, {transform: "scaleX(.08)"});
  }
  const from = {
    block: {transform: "scale(1.16)"}, corner: slide("-9%", "0"), foot: slide("0", "35%"),
    pin: slide("0", "-28%"), discover: slide("0", "18%"),
  }[style] || {};
  const to = style === "upper" ? slide("0", "-55%") : {};
  layer(main, from, to, ["discover","crest"].includes(style) ? enter * .3 : 0);
  if (hasSub) layer(sub, from, to, style === "discover" ? 0 : enter * .42);
}

function seek(ms) {
  time.value = ms;
  for (const track of tracks) track.currentTime = Number(time.value);
  byId("clock").value = (time.value / 1000).toFixed(2) + " s";
}

function stop() {
  if (ticker !== null) cancelAnimationFrame(ticker);
  ticker = null;
  byId("play").textContent = "播放";
}

function playFrom(ms) {
  stop();
  previewStill = false;
  seek(ms);
  const start = performance.now() - ms;
  byId("play").textContent = "暂停";
  function step(now) {
    const t = Math.max(0, now - start);
    seek(t);
    if (t < Number(time.max)) ticker = requestAnimationFrame(step);
    else stop();
  }
  ticker = requestAnimationFrame(step);
}

function dispose() {
  stop();
  for (const track of tracks) track.cancel();
  tracks = [];
}

function refresh() {
  dispose();
  time.max = Math.max(...styles.map(s => rhythms[s.value].slice(0, 3).reduce((a,b) => a+b)));
  stages.forEach((stage, i) => drawStage(stage, styles[i].value));
  seek(900);
  previewStill = true;
}

for (const select of styles) {
  for (const [id, [name]] of Object.entries(families)) option(select, name, id);
  select.onchange = refresh;
}
styles[0].value = "crest";
styles[1].value = "corner";
byId("domain").oninput = byId("sub").oninput = refresh;
byId("play").onclick = () => {
  if (ticker !== null) stop();
  else playFrom(previewStill || time.value === time.max ? 0 : Number(time.value));
};
byId("again").onclick = () => playFrom(0);
time.oninput = () => { stop(); previewStill = false; seek(Number(time.value)); };
byId("preview").onclick = () => { studio.showModal(); refresh(); };
window.addEventListener("resize", () => { if (studio.open) refresh(); });
studio.onclose = dispose;
})();
