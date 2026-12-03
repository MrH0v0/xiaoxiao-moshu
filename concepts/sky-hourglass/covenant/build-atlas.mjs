import { readFileSync, writeFileSync } from 'node:fs';

const source = new URL('./script.json', import.meta.url);
const { name, glyphs, clauses, translations, numbers } = JSON.parse(readFileSync(source, 'utf8'));
const escape = value => String(value).replace(/[&<>"']/g, character => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
})[character]);
const digits = numbers.order;
const entries = Object.entries(glyphs);
const roots = entries.filter(([id]) => !digits.includes(id));

const sealGroups = [
  { no: 'A', title: '方界尺', cue: '找四角量尺与三轴', ids: ['A1', 'A2'] },
  { no: 'B', title: '八叶时锁', cue: '找八枚相扣锁叶', ids: ['B'] },
  { no: 'C', title: '逆刻盘', cue: '找开放螺线与游标', ids: ['C'] },
  { no: 'D', title: '双扉冠', cue: '找对开冠扉与中缝', ids: ['D1', 'D2'] }
];
const digitsInClause = { A2: '10 区段', B: '8 秒', C: '20 秒' };

function sign(id, className = '') {
  if (!glyphs[id]) throw Error('Unknown glyph ' + id);
  return '<svg class="sign ' + className + '" viewBox="0 0 24 24" aria-hidden="true"><use href="#g-' + escape(id) + '"/></svg>';
}

function glyphPaths(glyph) {
  return glyph.paths.map(d => '<path d="' + escape(d) + '"/>').join('');
}

const defs = entries.map(([id, glyph]) => {
  if (!glyph.read || !glyph.gloss || !glyph.paths?.length) throw Error('Incomplete glyph ' + id);
  return '<symbol id="g-' + escape(id) + '" viewBox="0 0 24 24">' +
    glyphPaths(glyph) + '</symbol>';
}).join('');

// Each mark occupies its own cell, so it cannot be mistaken for a stroke of the next glyph.
const startStrokes = '<circle cx="5" cy="9" r="1.65"/><circle cx="5" cy="15" r="1.65"/><path d="M11 16l6-8"/>';
const endStroke = '<path d="M10 6v12"/>';
const start = '<svg class="sealmark" viewBox="0 0 22 24" aria-hidden="true">' + startStrokes + '</svg>';
const end = '<svg class="sealmark" viewBox="0 0 22 24" aria-hidden="true">' + endStroke + '</svg>';

function stamp(id, position, sequence) {
  const shortGloss = glyphs[id].gloss.split('（')[0];
  const mark = position === 0 ? start : position === sequence.length - 1 ? end : '';
  return '<div class="stamp">' + mark + sign(id) + '<strong>' + escape(shortGloss) +
    '</strong><span class="reading">' + escape(glyphs[id].read) + '</span></div>';
}

function sentence(id) {
  const sequence = clauses[id];
  if (!sequence?.length || !translations[id]) throw Error('Incomplete clause ' + id);
  const tokens = sequence.map(stamp).join('');
  return '<article class="sentence"><div class="sentence-id">' + escape(id) +
    '</div><div><div class="line">' + tokens + '</div><p class="translation">' +
    escape(translations[id]) + (digitsInClause[id] ? ' <small>〔' + digitsInClause[id] + '〕</small>' : '') +
    '</p></div></article>';
}

function rootEntry([id, g]) {
  return '<div class="root-entry">' + sign(id) + '<div><strong>' + escape(g.gloss) +
    '</strong><span class="reading">' + escape(g.read) + '</span></div></div>';
}

function numericExample(ids, unit, label) {
  return '<div class="numeric-eg"><div class="number-strip">' + ids.map(id => sign(id)).join('') +
    '<span class="unit">' + sign(unit) + '</span></div><strong>' + label + '</strong><span class="reading">' +
    [...ids, unit].map(id => escape(glyphs[id].read)).join(' · ') + '</span></div>';
}

const tokenGroup = sealGroups.map(g => '<section class="seal-group"><header><b>' + g.no +
  '</b><h3>' + g.title + '</h3><small class="cue">' + g.cue + '</small></header><div>' +
  g.ids.map(sentence).join('') + '</div></section>').join('');
const sample = clauses.A1.map(signId => '<span class="sample-cell">' + sign(signId) +
  '<span>' + escape(glyphs[signId].gloss) + '</span></span>').join('');

const html = `<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="light"><title>${escape(name)} · 阵文图谱</title>
<style>
:root { --ink:#20362f; --green:#173d34; --sage:#55685b; --fine:#c3c0aa; --paper:#f4f0df; --light:#faf7e9; --rust:#8d452d; --gold:#f0d697; --serif:"Songti SC","STSong","SimSun",Georgia,serif; --sans:"Microsoft YaHei","PingFang SC",system-ui,sans-serif; --mono:"Cascadia Code","Consolas",monospace }
* { box-sizing:border-box }
html { scroll-behavior:smooth }
body { margin:0; background:#e3dfce; color:var(--ink); font:16px/1.65 var(--sans) }
a { color:inherit; text-underline-offset:4px }
a:focus-visible { outline:3px solid #c77928; outline-offset:4px }
h1,h2,h3,p,figure { margin:0 }
h1,h2,h3,.specimen .caption,.numeral { font-family:var(--serif) }
main { max-width:1180px; margin:30px auto 40px; background:var(--paper); border:1px solid #a8a58f; box-shadow:0 12px 38px #353d2f15 }
.inside,.section { padding-inline:clamp(20px,5vw,72px) }
.mast { position:relative; background:var(--green); color:#fbf7e7; border-top:7px solid #ab8551; padding-top:24px; padding-bottom:35px }
.running,.contents,.eyebrow,.registration,.section-head,.sample-row,.sample-cell,.line,.number-strip,.root-entry { display:flex; align-items:center }
.running { font-size:13px; letter-spacing:.14em; justify-content:space-between; gap:12px; border-bottom:1px solid #839b81; padding-bottom:13px; color:#dfdfc7 }
.registration { font-family:var(--mono); font-weight:700; color:var(--gold); gap:9px }
.registration:before { content:""; display:inline-block; width:9px; height:9px; transform:rotate(45deg); border:1px solid currentColor }
.cover { display:grid; grid-template-columns:1fr minmax(260px,.82fr); gap:clamp(24px,5vw,72px); align-items:center; padding-top:36px }
.cover h1 { font-size:clamp(40px,5.7vw,79px); letter-spacing:.05em; line-height:1.18; font-weight:700 }
.cover .intro { margin-top:17px; color:#dce3d2; max-width:33em; font-size:16px }
.specimen { padding:14px 18px 12px; border:1px solid #8c9a77; position:relative; background:repeating-linear-gradient(90deg,transparent 0 22px,#a0b19110 22px 23px) }
.specimen:before,.specimen:after { content:""; position:absolute; width:8px; height:8px; border:1px solid var(--gold) }
.specimen:before { left:-1px; top:-1px; border-width:2px 0 0 2px }
.specimen:after { right:-1px; bottom:-1px; border-width:0 2px 2px 0 }
.plate-head,.plate-foot { font-size:12px; letter-spacing:.07em; display:flex; justify-content:space-between; gap:6px; color:#d8d9c2 }
.plate-head { padding-bottom:9px; border-bottom:1px solid #79907b }
.plate-foot { border-top:1px solid #79907b; padding-top:8px }
.sample-row { justify-content:space-around; gap:3px; margin:13px 0 12px }
.sample-cell { flex-direction:column; gap:2px; color:#faf4dc; font-size:12px }
.sample-cell .sign { width:clamp(32px,4.5vw,55px); height:auto; color:var(--gold) }
.sample-row>.sealmark { align-self:flex-start; margin-top:8px; color:var(--gold) }
.sign,.sealmark { display:block; flex:none; width:46px; height:46px; fill:none; stroke:currentColor; stroke-width:1.55; stroke-linejoin:round; stroke-linecap:round }
.sealmark { width:24px; height:24px; stroke-width:1.8 }
.sealmark circle { fill:currentColor; stroke:none }
.contents { flex-wrap:wrap; gap:8px 26px; padding-block:13px; border-bottom:1px solid #a7ab94; font-size:14px }
.contents a { text-decoration:none }
.contents a:hover { text-decoration:underline }
.contents .lead,.kicker,.sentence-id,.reading,.leaf { font-family:var(--mono) }
.contents .lead { color:var(--rust); font-weight:bold; letter-spacing:.12em }
.section { padding-top:38px; padding-bottom:9px; scroll-margin-top:10px }
.section-head { gap:14px; margin-bottom:17px }
.section-head h2 { font-size:clamp(26px,3vw,34px); line-height:1.28; letter-spacing:.03em }
.section-head:after { content:""; height:1px; background:var(--fine); flex:1 }
.kicker { font-size:15px; font-weight:600; color:var(--rust) }
.instructions { display:grid; grid-template-columns:1fr 1fr; gap:16px 32px }
.instructions p,.section-intro { color:#35483c }
.instructions strong { color:var(--rust) }
.inline-mark { display:inline-flex; vertical-align:middle; align-items:center; text-align:center; margin:0 2px; border:1px solid var(--fine); background:var(--light) }
.section-intro { margin:-3px 0 18px }
.seal-group { display:grid; grid-template-columns:minmax(104px,16%) 1fr; border-top:1px solid #7d8a74 }
.seal-group>header { padding:15px 9px 12px 1px }
.seal-group>header b { color:var(--sage); font:italic 28px Georgia,serif }
.seal-group h3 { margin-top:3px; font-size:20px }
.sentence { padding:15px 0 14px; display:grid; grid-template-columns:37px 1fr; gap:10px }
.sentence+.sentence { border-top:1px dotted #aaa990 }
.sentence-id { font-size:15px; line-height:1.2; color:var(--rust); font-weight:bold; padding-top:5px }
.line { align-items:flex-start; gap:12px 6px; flex-wrap:wrap }
.stamp { width:clamp(65px,7.3vw,86px); display:grid; justify-items:center; align-content:start; padding:2px 2px 5px; border-bottom:1px solid var(--fine) }
.stamp strong { font-size:14px; text-align:center; line-height:1.4 }
.reading { display:block; font-size:13px; line-height:1.35; color:var(--sage); overflow-wrap:anywhere }
.stamp .reading { margin-top:2px; text-align:center }
.translation { margin-top:9px; font-size:16px; line-height:1.55 }
.translation small { font-size:13px; color:var(--rust); white-space:nowrap }
.root-grid { display:grid; grid-template-columns:repeat(4,1fr); border-top:1px solid #7d8a74 }
.root-entry { gap:12px; border-bottom:1px solid var(--fine); padding:12px 7px 12px 0 }
.root-entry>div { min-width:0 }
.root-entry strong { font-size:16px }
.root-entry .reading { margin-top:2px }
.digit-grid { display:grid; grid-template-columns:repeat(10,1fr); gap:0; border:solid #7d8a74; border-width:1px 0 }
.digit { display:grid; justify-items:center; gap:3px; padding:11px 2px }
.numeral { font-size:21px; line-height:1 }
.number-examples { margin-top:16px; display:grid; grid-template-columns:1fr 1fr; gap:12px 22px }
.numeric-eg { border-left:3px solid #a88950; padding:3px 10px 5px; display:grid; grid-template-columns:auto 1fr; grid-template-rows:auto auto; gap:2px 14px; align-items:center }
.number-strip { grid-row:span 2; gap:0 }
.number-strip .sign { width:34px; height:34px }
.unit { border-left:1px dotted #aaa990; margin-left:3px; padding-left:5px }
.numeric-eg strong { line-height:1.24 }
.note { margin:14px 0 0; font-size:15px; color:var(--sage) }
.portable { padding-bottom:35px }
.portable .sentence { border-block:1px solid #7d8a74 }
.footer { border-top:1px solid var(--fine); padding-block:14px; color:var(--sage); display:flex; justify-content:space-between; gap:16px; font-size:13px }
@media(max-width:800px) {
  main { margin:0 auto; border:0 }
  .cover { grid-template-columns:1fr .8fr; gap:20px }
  .instructions { gap:12px 20px }
  .root-grid { grid-template-columns:repeat(3,1fr) }
  .digit-grid { grid-template-columns:repeat(5,1fr) }
  .digit:nth-child(-n+5) { border-bottom:1px dotted var(--fine) }
  .number-examples { gap:12px }
  .numeric-eg { grid-template-columns:1fr }
  .number-strip { grid-row:auto }
}
@media(max-width:600px) {
  .mast { padding-top:16px; padding-bottom:22px }
  .running { font-size:11px }
  .cover { grid-template-columns:1fr; padding-top:23px }
  .cover h1 { font-size:44px }
  .cover .intro { margin-top:10px }
  .specimen { padding:9px 12px }
  .sample-row { margin:8px 0 }
  .sample-cell .sign { width:37px }
  .contents { gap:4px 16px; font-size:13px }
  .section { padding-top:28px }
  .section-head { gap:9px }
  .instructions { grid-template-columns:1fr }
  .seal-group { display:block }
  .seal-group>header { display:flex; align-items:baseline; gap:12px; padding:11px 0 2px }
  .seal-group>header b { font-size:21px }
  .seal-group h3 { font-size:19px; margin-top:0 }
  .sentence { grid-template-columns:26px 1fr; gap:4px; padding:11px 0 }
  .line { gap:9px 3px }
  .stamp { width:62px }
  .stamp strong { font-size:13px }
  .stamp .sign { width:37px; height:37px }
  .stamp .reading { font-size:12px }
  .root-grid { grid-template-columns:repeat(2,1fr) }
  .root-entry { gap:7px; padding-block:10px }
  .root-entry .sign { width:40px; height:40px }
  .digit .sign { width:37px; height:37px }
  .footer { flex-wrap:wrap; gap:3px 12px }
}
@media(prefers-reduced-motion:reduce) {
  html { scroll-behavior:auto }
}
@media print {
  @page { size:A4; margin:14mm }
  body,main { background:white }
  .mast { background:#fff; color:var(--ink); border-color:var(--ink) }
  .mast * { color:var(--ink)!important }
  .inside,.section { padding-inline:0 }
  main { margin:0; box-shadow:none; border:0 }
  .contents { display:none }
  .cover h1 { font-size:38px }
  .cover { padding-top:15px }
  .section { padding-top:20px }
  .stamp,.sentence,.root-entry,.specimen,.numeric-eg { break-inside:avoid }
  .section-head,.seal-group>header { break-after:avoid }
  .footer { margin-top:8px }
}
.cue { display:block; margin-top:4px; color:var(--sage); font-size:13px; line-height:1.5 }
.stamp { position:relative }
.stamp:first-child { margin-left:14px }
.stamp:last-child { margin-right:14px }
.stamp>.sealmark { position:absolute; top:13px; width:20px; height:20px; color:var(--rust) }
.stamp:first-child>.sealmark { left:-15px }
.stamp:last-child>.sealmark { right:-15px }
</style></head><body>
<svg width="0" height="0" aria-hidden="true" style="position:absolute"><defs>${defs}</defs></svg>
<main id="top">
<header class="mast inside"><div class="running"><span>天穹沙漏　／　阵盘刻文</span><span class="registration">契文校样</span></div>
<div class="cover"><div><h1>${escape(name)}<br>阵文图谱</h1><p class="intro">由谷底向天顶，四座阵盘共刻六句。找到环上的双点，从它旁边的第一个字开始读。</p></div>
<figure class="specimen"><figcaption class="plate-head"><span>A1 · 方界尺第一句</span><span>刻带展开</span></figcaption>
<div class="sample-row">${start}${sample}${end}</div><div class="plate-foot"><span>双点与短斜刻　起读</span><span>单竖　收句</span></div></figure></div></header>
<nav class="contents inside" aria-label="图谱索引"><span class="lead">索引</span><a href="#grammar">读环法</a><a href="#clauses">四阵六句</a><a href="#roots">字根表</a><a href="#digits">数刻</a><a href="#extension">另术用例</a></nav>
<section id="grammar" class="section"><div class="section-head"><span class="kicker">01</span><h2>读环法</h2></div>
<div class="instructions"><p><strong>从双点起读。</strong> ${'<span class="inline-mark">' + start + '</span>'} 标句首。从双点端沿刻带逐字读，到 ${'<span class="inline-mark">' + end + '</span>'} 收句。字头朝环外或侧面金边的上缘。即使阵盘倒悬，找到双点就知道从哪一端读。</p>
<p><strong>先读动作，再找限定。</strong> “锚定”给出动作，“杖指的方块”给出位置，“起手”限定取位时刻。“逆数”从前一个字指定的时刻倒数，后面跟时长。</p>
<p><strong>读出施法条件。</strong> “并且”（em）要求左右两项同时成立。“则”（ra）引出结果。“成阵，并且释手，则复原”要求法阵就绪且施法者松手，两项缺一便不能复原。</p>
<p><strong>先合数，再读单位。</strong> 相邻数刻按位连读，随后接“秒”或“区段”。锁叶用 1–8 编号，逆刻盘用 5、10、15、20 标记四组刻度。独立数签都省去句首与句尾。</p></div></section>
<section id="clauses" class="section"><div class="section-head"><span class="kicker">02</span><h2>四阵六句</h2></div>
<p class="section-intro">每个符形下方列字义与读音。首两句规定空间，中间两句规定时间，末两句裁定术式能否生效。</p>
${tokenGroup}
<p class="note">以起手时杖指的方块为中心，长、宽、高各取 10 个区段，每段 16 格，每轴共 160 格。按住右键满 8 秒后阵盘就绪。实际松手时，区内复原至松手前 20 秒。提早松手只会散阵。</p></section>
<section id="roots" class="section"><div class="section-head"><span class="kicker">03</span><h2>字根表</h2></div><div class="root-grid">${roots.map(rootEntry).join('')}</div></section>
<section id="digits" class="section"><div class="section-head"><span class="kicker">04</span><h2>数刻与连写</h2></div>
<p class="section-intro">${escape(numbers.construction)}</p>
<div class="digit-grid">${digits.map((id,i) => '<div class="digit"><b class="numeral">' + i + '</b>' + sign(id) + '<span class="reading">' + escape(glyphs[id].read) + '</span></div>').join('')}</div>
<p class="note">${escape(numbers.notation)}</p>
<div class="number-examples">${numericExample(['D1','D0'],'SECTION','10 区段 · 每轴 160 方块')}${numericExample(['D2','D0'],'SECOND','20 秒 · 回推时长')}</div></section>
<section id="extension" class="section portable"><div class="section-head"><span class="kicker">05</span><h2>另术用例</h2></div>
<p class="section-intro">空间斩也能用这套字根。“则”仍然引出动作，换入“描画”“轨迹”“切开”，就能写出另一道术令。</p>${sentence('E')}</section>
<footer class="inside footer"><span>天穹沙漏　／　阵文图谱</span><a href="#top">回到页首 ↑</a></footer></main></body></html>`;

writeFileSync(new URL('./atlas.html', import.meta.url), html, 'utf8');

const specimenWords = clauses.C.map((id, index) => {
  const glyph = glyphs[id];
  const x = 133 + index * 130;
  return `  <g class="word" data-token="${escape(id)}" transform="translate(${x},0)">
    <svg x="-35" y="50" width="70" height="70" viewBox="0 0 24 24" class="engraving">${glyphPaths(glyph)}</svg>
    <text y="146" class="gloss">${escape(glyph.gloss.split('（')[0])}</text>
    <text y="173" class="sound">${escape(glyph.read)}</text>
  </g>`;
}).join('\n');
const specimen = `<svg xmlns="http://www.w3.org/2000/svg" width="920" height="232" viewBox="0 0 920 232" role="img" aria-labelledby="title desc" lang="zh-CN" style="max-width:100%;height:auto">
  <title id="title">逆刻盘 · 取刻铭</title>
  <desc id="desc">从左侧双点斜刻逐字读至右侧竖刻。${escape(translations.C)}</desc>
  <style>
    text { font-family:"Microsoft YaHei","PingFang SC",sans-serif; fill:#f1dcad }
    .engraving,.punct { color:#f3d292; stroke:currentColor; fill:none; stroke-width:1.55; stroke-linejoin:round; stroke-linecap:round }
    .punct circle { fill:currentColor; stroke:none }
    .word { text-anchor:middle }
    .gloss { font-size:26px; fill:#f5ead3 }
    .sound { font:24px Georgia,serif; fill:#ddd0ae }
  </style>
  <rect width="920" height="232" fill="#111f31"/>
  <path d="M24 45H896M24 185H896" stroke="#52616e"/>
  <path d="M24 45h39m794 0h39M24 185h39m794 0h39" stroke="#c9ac76" stroke-width="2"/>
  <text x="25" y="33" font-size="30" font-weight="bold">逆刻盘 · 取刻铭</text>
  <text x="894" y="32" text-anchor="end" font-size="21">${escape(name)}　／　C</text>
  <g class="punct" data-boundary="start" transform="translate(37,65) scale(1.65)">${startStrokes}</g>
${specimenWords}
  <g class="punct" data-boundary="end" transform="translate(851,65) scale(1.65)">${endStroke}</g>
  <text x="26" y="219" font-size="25">${escape(translations.C)}</text>
</svg>\n`;
writeFileSync(new URL('./reading.svg', import.meta.url), specimen, 'utf8');
