"use strict";

// 按画面结构分组。是否属于普通地名、发现、剧情或菜单另用 scene 区分。
const families = {
  upper: ["上方短标题", "以单行地名为主，危险度、时段等放小一号。对照第二行如何改变信息量。"],
  pin: ["图标与地名", "定位符放在左边可以压低高度，徽章放在上方可以容纳更宽的图形。"],
  crest: ["对称花饰", "外层饰线负责轮廓，标题、副字幕和装饰可以分别出现。"],
  line: ["居中细线", "比较线长与字宽，以及亮背景下暗衬的作用。"],
  block: ["大字登场", "观察单行大字与两行长名的遮挡范围，优先用于低频登场。"],
  band: ["横幅与底纹", "比较通栏、墨刷、短牌匾三种衬底对场景的遮挡。"],
  discover: ["发现提示", "先看发现、地名和奖励三者中，谁最醒目。"],
  corner: ["下角题签", "地名靠左或靠右，可以与小地图错开。双行适合交代上级域名。"],
  side: ["侧边标签", "一侧固定对齐，留出画面中央。留意任务栏与聊天框的位置。"],
  foot: ["下方字幕", "把地名放在水平中线下方，需给对白与快捷栏留空。"],
  hud: ["界面标识", "这里包括常驻界面、地图、相框和加载画面，只供位置和配色参考。"],
  chapter: ["章节字卡", "关注低频场景的回目、序号和地点。可单独用作剧情地图的参考。"],
};

const focusGames = ["gi", "hsr", "zzz", "hk", "ss", "end"];
const pairs = [
  ["地名与危险度", "gi-1", "ghost-1", "同为上方两行。《原神》把地名和警告一起染红，《对马岛之魂》保留浅色地名，只用小红条强调敌占状态。"],
  ["定位图标", "hsr-1", "returnal-1", "左边的图标紧贴一行地名，右边的图标照顾两行高度。用长域名试排时，记得把图标一起居中。"],
  ["街牌与关卡", "zzz-1", "sonic-1", "都把字和斜向色块做成一组。左侧是传送菜单，右侧是关卡卡片，只比较图形语言。"],
  ["花饰对照", "hk-1", "ss-1", "上下花饰夹住地名。德特茅斯有副行，灰沼把空间让给主行。只有左侧样本能直接观察花饰显现过程。"],
  ["同地大小标题", "hk-1", "hk-2", "同一地点、相同文字。左侧花饰先变清晰，右侧去掉花饰并缩到角落。可借此区分首次进入与重访。"],
  ["四号谷地与控制", "end-1", "control-1", "中央粗白字几乎成为画面主体。四号谷地排得松，Dead Letters 排得很紧。适用于首次揭示大区。"],
  ["魂系细线", "ds3-1", "er-1", "白字与下方细线的中心位置相近。右侧可看到移动时标题仍固定，随后淡出。"],
  ["左下题签", "botw-1", "totk-1", "两作都把白色衬线字压在左下，腾出角色和右侧小地图的位置。"],
  ["上下级域名", "destiny-1", "ff16-1", "两者都把局部地点写大，所属地域写小。适合用副行交代上级域名。"],
  ["两种横幅", "blasphemous-1", "bloodstained-1", "全宽半透明底、边线、居中地名。一个在中上，一个贴近画面中轴。"],
  ["同系列不同位置", "frlg-1", "sword-1", "都是进入道路或城镇时的地名牌，左上白底框与右下斜切带的占位截然不同。"],
];

// 长视频仅作回看线索，未用其标题或简介推断逐帧动效。
const leads = {
  gi: [["跑图线索 · 坠星山谷", "https://www.bilibili.com/video/BV1qe411b7EZ/"], ["地名分级资料", "https://www.bilibili.com/video/BV1yu4y1H7iS/"]],
  hsr: [["回看线索 · 开场到空间站", "https://www.bilibili.com/video/BV1oh411j7hm/"]],
  zzz: [["回看线索 · 六分街与光映广场", "https://www.bilibili.com/video/BV1Cw4m1a7S6/"]],
  ss: [["回看线索 · P5 灰沼初探索", "https://www.bilibili.com/video/BV1JmHizkEeS/?p=5"], ["初入大标题的社区说明", "https://www.nexusmods.com/hollowknightsilksong/mods/937?tab=description"]],
  end: [["回看线索 · 公测序章", "https://www.bilibili.com/video/BV1R3zpBDEjL/"]],
  control: [["字体设计解说", "https://www.youtube.com/watch?v=hjmZejLUSQE"]],
  rdr2: [["手动查看时间的操作", "https://www.powerpyx.com/red-dead-redemption-2-where-to-see-daytime-how-late-it-is/"]],
};

const byId = id => document.getElementById(id);
const unique = list => [...new Set(list)];
const gamesIn = list => unique(list.map(x => x.game));
const moving = sample => /\.(gif|mp4)$/.test(sample.file);
const samples = new Map(areaSamples.map(x => [x.file.split(".")[0], x]));
const sampleId = sample => sample.file.split(".")[0];
const countLabel = list => gamesIn(list).length + " 款游戏 · " + list.length + " 份素材";
const option = (select, title, value) => select.add(new Option(title, value));

function el(tag, text, className) {
  const out = document.createElement(tag);
  if (text) out.textContent = text;
  if (className) out.className = className;
  return out;
}

function button(title, handler) {
  const btn = el("button", title);
  btn.addEventListener("click", handler);
  return btn;
}

function link(title, url) {
  const a = el("a", title + " ↗");
  a.href = url;
  a.target = "_blank";
  a.rel = "noopener noreferrer";
  return a;
}

// 先用本地查阅副本。缺图时仍保留出处，由读者决定是否访问外站。
let loadRemote = false;
function picture(sample, detail = false) {
  const frame = el(detail ? "div" : "button", "", "frame");
  const src = "previews/" + sample.file;
  const poster = "previews/" + sampleId(sample) + "-poster.jpg";
  const video = sample.file.endsWith(".mp4") && (detail || loadRemote);
  const media = el(video ? "video" : "img");
  const label = sample.name + " · " + sample.place;
  if (!detail) {
    frame.setAttribute("aria-label", "查看 " + label);
    frame.onclick = () => inspect(sample);
  }
  if (video) {
    media.controls = detail;
    media.preload = detail ? "auto" : "metadata";
    media.playsInline = true;
    media.muted = true;
    media.poster = poster;
    media.setAttribute("aria-label", label);
  } else {
    media.alt = label;
    media.loading = detail ? "eager" : "lazy";
  }
  let remoteTried = false;
  media.onerror = () => {
    if (loadRemote && sample.media && !remoteTried) {
      remoteTried = true;
      media.src = sample.media;
      return;
    }
    if (!loadRemote) byId("fallback").hidden = false;
    frame.replaceChildren(el("span", "预览不可用 · " + (detail ? "请打开下方出处" : "查看资料与出处"), "hint"));
  };
  media.src = !video && !detail && moving(sample) ? poster : src;
  frame.append(media);
  return frame;
}

function tagLine(sample) {
  const tag = el("div", [families[sample.style][0], sample.at, sample.scene].join("　/　"), "tag");
  if (moving(sample)) tag.append(el("b", sample.file.endsWith(".mp4") ? "　▶ 片段" : "　▶ 动图"));
  return tag;
}

let scope = "all";
let visible = [];
const scopeTitles = {
  all: "点击画面放大。单帧只能确认排版，动画时长以标明的片段为准。",
  six: "六款逐一列出。街区菜单、剧情镜头和过界提示分别标注。",
  region: "保留地名、探索发现和区域状态，排除章节、菜单与常驻界面。",
  motion: "打开画面查看原片。时间点从各自片段的第一帧算起。",
};
const criteria = {
  all: () => true,
  six: x => focusGames.includes(x.game),
  region: x => ["地名", "发现", "状态"].includes(x.scene),
  motion: moving,
};

function card(group) {
  const [sample] = group;
  const item = el("article");
  const details = el("div", "", "info");
  const actions = el("div", "", "actions");
  const view = button(group.length > 1 ? "查看 " + group.length + " 例" : "放大", () => inspect(sample));
  actions.append(view, button("同类对比", () => inspect(sample, related(sample))),
    link("出处", sample.page));
  details.append(tagLine(sample), el("h3", sample.name), el("div", sample.place, "place"),
    el("p", sample.note, "note"), actions);
  item.append(picture(sample), details);
  return item;
}

function render() {
  const q = byId("search").value.trim().toLowerCase();
  const style = byId("style").value;
  const scene = byId("scene").value;
  visible = areaSamples.filter(x => criteria[scope](x) && (!style || x.style === style)
    && (!scene || x.scene === scene) && (!q || [x.name, x.keywords, x.at, x.place, x.note, families[x.style][0]]
      .join(" ").toLowerCase().includes(q)));
  const groups = new Map();
  for (const sample of visible) {
    if (!groups.has(sample.game)) groups.set(sample.game, []);
    groups.get(sample.game).push(sample);
  }
  byId("cards").replaceChildren(...Array.from(groups.values(), card));
  byId("count").textContent = visible.length ? countLabel(visible) : "没有匹配项，请调整筛选条件。";
  byId("export").disabled = !visible.length;
  byId("tip").textContent = style ? families[style][1] : scopeTitles[scope];
  for (const btn of document.querySelectorAll("[data-scope]")) {
    btn.setAttribute("aria-pressed", String(btn.dataset.scope === scope));
  }
}

function related(sample) {
  const id = sampleId(sample);
  const pair = pairs.find(([, a, b]) => a === id || b === id);
  if (pair) return samples.get(pair[1] === id ? pair[2] : pair[1]);
  return areaSamples.find(s => s.style === sample.style && s.game !== sample.game);
}

function panel(sample, onChange) {
  const box = el("section");
  const select = el("select");
  select.setAttribute("aria-label", "切换对照素材，当前为" + sample.name + sample.place);
  // 同作的其他样本紧随其后，便于检查同一地点的不同排版。
  const order = x => x.game === sample.game ? 0 : x.style === sample.style ? 1 : 2;
  for (const x of [...areaSamples].sort((a,b) => order(a) - order(b))) {
    option(select, x.name + " ／ " + x.place, sampleId(x));
  }
  select.value = sampleId(sample);
  select.onchange = () => onChange(samples.get(select.value));
  const actions = el("div", "", "row");
  actions.append(link("发布页", sample.page));
  if (sample.media) actions.append(link(moving(sample) ? "原片" : "原图", sample.media));
  for (const [label, url] of (leads[sample.game] || [])) actions.append(link(label, url));
  const same = areaSamples.filter(x => x.game === sample.game);
  if (same.length > 1) {
    const next = same[(same.indexOf(sample) + 1) % same.length];
    actions.prepend(button("同作下一例 " + (same.indexOf(sample) + 1) + "/" + same.length, () => onChange(next)));
  }
  box.append(select, picture(sample, true), tagLine(sample), el("p", sample.note), actions);
  return box;
}

function inspect(a, b) {
  const viewer = byId("viewer");
  byId("viewerTitle").textContent = b ? "并排对比" : "原始画面";
  const toggle = byId("toggleCompare");
  toggle.textContent = b ? "放大左图" : "同类对比";
  toggle.onclick = () => inspect(a, b ? undefined : related(a));
  const panels = byId("panels");
  panels.replaceChildren(panel(a, next => inspect(next, b)));
  if (b) panels.append(panel(b, next => inspect(a, next)));
  const pair = b && pairs.find(([,l,r]) => l === sampleId(a) && r === sampleId(b));
  byId("pairNote").textContent = pair ? pair[3] : families[a.style][1];
  if (!viewer.open) viewer.showModal();
  viewer.scrollTop = 0;
}

// 导出所有命中画面，包含同一游戏卡片下的次级样本。加 BOM 便于 Excel 识别中文。
function exportCsv() {
  const rows = [["游戏", "检索词", "排版", "场景", "位置", "样本", "依据", "观察", "发布页", "媒体", "本地文件"]];
  for (const x of visible) rows.push([x.name, x.keywords, families[x.style][0], x.scene, x.at, x.place,
    moving(x) ? "动态片段" : "单帧", x.note, x.page, x.media || "", "previews/" + x.file]);
  const csv = rows.map(row => row.map(s => '"' + s.replaceAll('"','""') + '"').join(",")).join("\r\n");
  const url = URL.createObjectURL(new Blob(["\ufeff", csv], {type:"text/csv;charset=utf-8"}));
  const save = el("a");
  save.href = url;
  save.download = "域名跳字参考-" + visible.length + ".csv";
  save.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

byId("summary").textContent = countLabel(areaSamples) + " · " + Object.keys(families).length + " 类排版";
for (const [title, a, b] of pairs) byId("pairs").append(button(title, () => inspect(samples.get(a), samples.get(b))));
for (const [id, [name]] of Object.entries(families)) option(byId("style"), name, id);
for (const type of unique(areaSamples.map(x => x.scene))) option(byId("scene"), type, type);
for (const btn of document.querySelectorAll("[data-scope]")) {
  btn.onclick = () => { scope = btn.dataset.scope; render(); };
}
for (const id of ["search","style","scene"]) byId(id).addEventListener("input", render);
byId("reset").onclick = () => {
  scope = "all";
  for (const id of ["search","style","scene"]) byId(id).value = "";
  render();
};
byId("export").onclick = exportCsv;
byId("online").onclick = () => {
  loadRemote = true;
  byId("fallback").hidden = true;
  render();
};
byId("viewer").onclose = () => byId("panels").replaceChildren();
for (const btn of document.querySelectorAll("[data-close]")) btn.onclick = () => btn.closest("dialog").close();
render();
