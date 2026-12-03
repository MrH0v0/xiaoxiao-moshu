import { readFileSync, writeFileSync } from 'node:fs';
import { makeSigns } from './signs.mjs';

const local = file => new URL(file, import.meta.url);
const json = file => JSON.parse(readFileSync(local(file), 'utf8'));
const assets = '../../src/main/resources/assets/cleavetime/runes/';
const foundation = json(assets + 'foundation.json');
const strokes = json(assets + 'strokes.json');
const spells = json(assets + 'spells.json').spells;
const contract = json('../sky-hourglass/covenant/script.json');
const signs = makeSigns(foundation, strokes);
const roots = new Map(foundation.primitives.map(root => [root.id,root]));
const rules = new Map(foundation.runes.map(rune => [rune.id,rune]));
const esc = text => String(text).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('"','&quot;');
const g = (x,y,scale,fragment) => `<g transform="translate(${x} ${y}) scale(${scale})">${fragment}</g>`;
const text = (x,y,content,attrs='') => `<text x="${x}" y="${y}" ${attrs}>${esc(content)}</text>`;
const line = (x1,y1,x2,y2,stroke,other='') => `<path d="M${x1} ${y1}L${x2} ${y2}" fill="none" stroke="${stroke}" ${other}/>`;
const familyOrder = ['bound','gate','flow'];
const familyLabels = {bound:'空间与边界',gate:'条件与许可',flow:'轨迹与先后'};

function poster() {
  const width=1600, margin=60, cell=(width-2*margin)/7;
  const topExtra=(Math.ceil(foundation.primitives.length/7)-1)*184;
  const families=[...new Set([...familyOrder,...foundation.runes.map(r=>r.parts[0])])];
  const bands=[];
  for(const id of families) {
    const entries=foundation.runes.filter(row=>row.parts[0]===id).sort((a,b)=>a.parts.length-b.parts.length);
    for(let i=0;i<entries.length;i+=3) bands.push({id,entries:entries.slice(i,i+3)});
  }
  const height=1110+topExtra+(bands.length-3)*164;
  const fields=foundation.primitives.map((root,i) => {
    const column=i%7, x=margin+column*cell, middle=x+cell/2;
    const words=root.meaning.replace(/[。]$/,'');
    return `<g data-entry="${root.id}" transform="translate(0 ${Math.floor(i/7)*184})">
      ${column?line(x,194,x,367,'#b9ae8f','stroke-dasharray="2 5"'):''}
      <g color="#24443d">${g(middle-42,196,1.31,signs.root(root.id))}</g>
      ${text(middle,308,root.name,'class="root-name" text-anchor="middle"')}
      ${text(middle,341,words,'class="gloss" text-anchor="middle"')}
    </g>`;
  }).join('');
  const rows=bands.map(({id,entries},index) => {
    const y=481+topExtra+index*164;
    const marks=entries.map((row,i) => {
      const x=357+i*399, formula=row.parts.map(p=>roots.get(p).name).join(' · ');
      return `<g data-entry="${row.id}">${g(x+3,y+17,1.65,signs.rune(row.id))}
        ${text(x+133,y+70,row.name,'class="rune-name"')}
        ${text(x+134,y+104,formula,'class="recipe"')}</g>`;
    }).join('');
    return `<g>
      ${line(60,y,1540,y,'#667366','opacity=".72"')}
      ${text(72,y+67,roots.get(id).name+'为母形','class="family-name"')}
      ${text(73,y+101,familyLabels[id] || roots.get(id).name,'class="family-detail"')}
      ${line(304,y+27,304,y+132,'#718073','opacity=".5"')}
      ${marks}
    </g>`;
  }).join('');
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width} ${height}" width="${width}" height="${height}" lang="zh-CN" role="img" aria-labelledby="title desc">
    <title id="title">符文母谱 · ${roots.size} 原痕与 ${rules.size} 成符</title>
    <desc id="desc">上半页逐一写出原痕，下半页按母形排列。每枚成符旁标出全部原痕。</desc>
    <defs>${signs.defs}</defs>
    <style>
      text{font-family:"Microsoft YaHei","Noto Sans CJK SC",sans-serif}
      .title,.root-name,.family-name,.rune-name{font-family:"SimSun","Songti SC","Noto Serif CJK SC",serif;font-weight:700}
      .title{font-size:70px;fill:#183b34;letter-spacing:4px}.sup{font-size:17px;fill:#805139;letter-spacing:2px}
      .small{font-size:18px;fill:#5a6554}.section{font-size:24px;font-weight:700;fill:#704230;letter-spacing:2px}
      .root-name{font-size:33px;fill:#244038}.gloss{font-size:16px;fill:#48554b}
      .family-name{font-size:30px;fill:#f0ddad}.family-detail{font-size:20px;fill:#bccabd}
      .rune-name{font-size:35px;fill:#fff1ce;letter-spacing:2px}.recipe{font-size:19px;fill:#d1d7c5}
      .inverse{fill:#ead296}.code{font:18px Consolas,monospace;fill:#6c6348}.footer{font-size:21px;fill:#eae5d1}
    </style>
    <rect width="1600" height="${height}" fill="#f4edda"/><rect width="1600" height="10" fill="#a9824b"/>
    ${text(61,49,'劈斩与回溯　／　魔法构形','class="sup"')}
    ${text(59,130,'符文母谱','class="title"')}
    ${text(1540,53,'v'+foundation.version,'class="code" text-anchor="end"')}
    ${text(1540,111,'母形定作用对象，内印定操作，脚注补足约束。','class="small" text-anchor="end"')}
    ${line(60,155,1540,155,'#ac9470')}
    ${text(62,184,'原痕','class="section"')}${fields}
    <rect y="${389+topExtra}" width="1600" height="${height-389-topExtra}" fill="#172f2e"/>
    <rect y="${389+topExtra}" width="1600" height="4" fill="#b4935d"/>
    ${text(66,451+topExtra,'成符','class="section inverse"')}
    ${text(1538,445+topExtra,'母形　／　内印　／　脚注','class="family-detail" text-anchor="end"')}
    <g style="--rune-body:#e2ba71;--rune-heart:#fff1cd;--rune-foot:#f1a689" color="#ebcc8a">${rows}</g>
    ${line(60,height-137,1540,height-137,'#667366')}
    ${text(72,height-68,'同一枚断楔，落在闩口则散阵，落在径脉则沿迹分开。','class="footer"')}
    ${text(1538,height-68,'原痕 '+roots.size+'　·　成符 '+rules.size,'class="family-detail" text-anchor="end"')}
  </svg>`;
}

function spriteSheet() {
  const {order,cell,columns}=strokes.spriteSheet;
  const rows=Math.ceil(order.length/columns);
  // Keep a power-of-two atlas and fixed per-ID slot as more cells are appended.
  const width=columns*cell, height=2**Math.ceil(Math.log2(rows*cell));
  const cells=order.map((id,i)=>g(i%columns*cell,Math.floor(i/columns)*cell,
    cell/strokes.grid,roots.has(id)?signs.root(id):signs.rune(id))).join('');
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 ${width} ${height}"><defs>${signs.defs}</defs><g color="white">${cells}</g></svg>`;
}

function die() {
  const backing=readFileSync(local('die-blank.png')).toString('base64');
  const rewind=spells.find(spell=>spell.id==='rewind');
  const node=rewind.nodes.find(item=>item.rune==='past');
  const clause=node.clauses.find(id=>contract.clauses[id].includes('TARGET'));
  const words=contract.clauses[clause];
  const stride=30, left=-(words.length-1)*stride/2;
  const writing=words.map((word,i)=>`<g data-word="${word}" transform="translate(${left+i*stride-12} -12)">${contract.glyphs[word].paths.map(d=>`<path d="${d}"/>`).join('')}</g>`).join('');
  return `<svg xmlns="http://www.w3.org/2000/svg" width="1672" height="941" viewBox="0 0 1672 941" role="img" aria-label="逆取印模与对应的取刻铭">
    <defs>
      ${signs.defs}
      <g id="inlay" transform="translate(955 205) scale(5.9)">${signs.rune(node.rune)}</g>
      <g id="lettering" data-clause="${clause}" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="square" stroke-linejoin="round" transform="translate(1128 646) scale(1.62)">
        ${writing}<g transform="translate(${left-25} 0)"><circle cx="-2" cy="-3" r=".9"/><circle cx="-2" cy="3" r=".9"/><path d="M2 4l5-8"/></g>
        <path d="M${-left+19} -5v10"/>
      </g>
      <mask id="cut" maskUnits="userSpaceOnUse" x="930" y="214" width="410" height="505"><g color="white"><use href="#inlay"/><use href="#lettering"/></g></mask>
      <linearGradient id="electrum" x1="0" x2=".65" y1="0" y2="1"><stop stop-color="#fff0b2"/><stop offset=".18" stop-color="#ca8b40"/><stop offset=".32" stop-color="#fff0ab"/><stop offset=".47" stop-color="#dfb269"/><stop offset=".61" stop-color="#f6db94"/><stop offset=".76" stop-color="#9b5b35"/><stop offset=".88" stop-color="#ebc282"/><stop offset="1" stop-color="#c28e50"/></linearGradient>
      <pattern id="metal-grain" width="61" height="51" patternUnits="userSpaceOnUse"><path d="M0 0H24L12 9H0Z M29 36h25l-8 5H28Z" fill="#fffad5" opacity=".2"/><path d="M32 14h22l-4 21-18 3Z" fill="#81502f" opacity=".17"/><path d="M1 48l17-8m33-30 8-4" fill="none" stroke="#ffefba" stroke-width=".7" opacity=".48"/></pattern>
      <filter id="shadow" x="-10%" y="-10%" width="120%" height="120%"><feGaussianBlur stdDeviation="2"/></filter>
    </defs>
    <image width="1672" height="941" href="data:image/png;base64,${backing}"/>
    <g color="#02070d" transform="translate(3 5)" filter="url(#shadow)"><use href="#inlay"/><use href="#lettering"/></g>
    <g color="#663c25" transform="translate(1.8 2.1)"><use href="#inlay"/><use href="#lettering"/></g>
    <g color="#fff0b5" transform="translate(-1.15 -1.4)"><use href="#inlay"/><use href="#lettering"/></g>
    <g mask="url(#cut)"><rect x="963" y="231" width="341" height="444" fill="url(#electrum)"/><rect x="934" y="227" width="392" height="465" fill="url(#metal-grain)"/></g>
  </svg>`;
}
writeFileSync(local('poster.svg'),poster());
writeFileSync(local('sprites.svg'),spriteSheet());
writeFileSync(local('die.svg'),die());
