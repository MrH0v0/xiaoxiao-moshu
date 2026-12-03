import { readFile, writeFile } from 'node:fs/promises';
import { makeSigns } from './signs.mjs';

const here = new URL('./', import.meta.url);
const resource = '../../src/main/resources/assets/cleavetime/runes/';
const json = async path => JSON.parse(await readFile(new URL(path, here), 'utf8'));
const [foundation, strokes, spells, script] = await Promise.all([
  json(resource + 'foundation.json'), json(resource + 'strokes.json'),
  json(resource + 'spells.json'), json('../sky-hourglass/covenant/script.json')
]);
const signs = makeSigns(foundation, strokes);
const definitions = /^\s*<defs[\s>]/.test(signs.defs) ? signs.defs : '<defs>'+signs.defs+'</defs>';
const symbols = Object.fromEntries([
  ...foundation.primitives.map(p => [p.id, signs.root(p.id)]),
  ...foundation.runes.map(r => [r.id, signs.rune(r.id)])
]);
const data = { foundation, spells: spells.spells, script, symbols };

function boot({ foundation, spells, script, symbols }) {
  const { primitives, runes } = foundation;
  const groups = { rune: runes, root: primitives, spell: spells };
  const titles = { rune: '成符', root: '原痕', spell: '法术' };
  const types = { point:'位置', origin:'空间原点', length:'长度', region:'空间范围', hold:'连续守持', duration:'时长', permit:'执行许可', release_edge:'主动松手事件', release_instant:'获准松手时刻', instant:'目标时刻', world_change:'世界状态变更', break_edge:'断契事件', no_change:'世界保持原状', stroke_stream:'有序笔迹样本', directed_path:'有向轨迹' };
  const find = (kind,id) => groups[kind].find(x => x.id === id);
  const route = (kind,id,section,target) =>
    '#'+[kind,id,section,target].filter(Boolean).map(encodeURIComponent).join('/');
  const esc = v => String(v).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const icon = id => '<svg aria-hidden="true" viewBox="0 0 64 64">'+symbols[id]+'</svg>';
  const button = (kind,id,inner,cls='',extra='') => '<button type="button" data-kind="'+kind+'" data-id="'+esc(id)+'" class="'+cls+'" '+extra+'>'+inner+'</button>';
  const heading = t => '<h3>'+t+'</h3>';
  const slots = ['母形','内印','脚注'];
  const wordRow = words => '<div class="words">'+words.map(id=>{
    const g = script.glyphs[id];
    return '<div><svg aria-hidden="true" viewBox="0 0 24 24">'+g.paths.map(d=>'<path d="'+esc(d)+'"/>').join('')+'</svg><span><b>'+esc(g.read)+'</b><small>'+esc(g.gloss)+'</small></span></div>';
  }).join('')+'</div>';
  const chip = (kind,id) => button(kind,id,icon(id)+esc(find(kind,id).name),'chip');
  const ports = obj => Object.entries(obj).map(([id,type])=>'<li>'+esc(types[type] || type)+' <code>'+esc(id)+'</code></li>').join('');
  const source = (sp,node) => node.clauses.map(c=>'<details><summary>铭句 '+esc(c)+'</summary><p>'+esc(script.translations[c])+'</p>'+wordRow(script.clauses[c])+'<a href="../sky-hourglass/covenant/script.json">查看铭句原文 ↗</a></details>').join('')+(node.basis==='design'?'<p class="stamp"><a href="../../src/main/resources/assets/cleavetime/runes/spells.json">设计补充 · '+esc(sp.id)+'.'+esc(node.id)+' ↗</a></p>':'');
  function spellView(sp) {
    const evidenceKinds = { inscription:'铭文', design:'设计补充', implementation:'现行实现', test:'行为测试', config:'配置', rules:'术式规则', runtime:'运行逻辑', code:'现行代码' };
    const evidenceLinks = row => (row.evidence ?? []).map(id=>{
      const index=sp.evidence.findIndex(e=>e.id===id);
      if(index<0) throw new Error('Unknown evidence '+sp.id+'.'+id);
      return '<a href="'+route('spell',sp.id,'evidence',id)+'">依据 '+(index+1)+'</a>';
    }).join(' · ');
    const bindings = Object.entries(sp.bindings).map(([id,b])=>'<li id="binding-'+esc(id)+'"><b>'+esc(b.label)+'</b> '+esc(b.value ?? '')+esc(({second:'秒',section:'区段',block:'格'})[b.unit]||'')+' <code>'+esc(b.config || id)+'</code><small>'+esc(b.source)+' '+evidenceLinks(b)+'</small></li>').join('');
    const nodes = sp.nodes.map((n,i)=>{
      const refs = Object.entries(n.inputs).map(([port,ref])=>{
        if(ref.startsWith('$')) return esc(port)+' ← <a href="'+route('spell',sp.id,'binding',ref.slice(1))+'">'+esc(sp.bindings[ref.slice(1)].label)+'</a>';
        const [src,out]=ref.split('.');
        const upstream=sp.nodes.find(x=>x.id===src);
        return esc(port)+' ← <a href="'+route('spell',sp.id,'node',src)+'">'+esc(find('rune',upstream.rune).name)+'.'+esc(out)+'</a>';
      }).join(' · ');
      return '<article id="node-'+esc(n.id)+'" class="node"><small>节点 '+(i+1)+' · '+esc(n.id)+'</small><h4>'+chip('rune',n.rune)+'</h4><p>'+esc(n.note)+'</p><p class="refs">'+refs+'</p>'+source(sp,n)+'<p class="refs">'+evidenceLinks(n)+'</p></article>';
    }).join('');
    const evidence=sp.evidence.map((e,i)=>'<li id="evidence-'+esc(e.id ?? i)+'"><b>依据 '+(i+1)+' · '+esc(evidenceKinds[e.kind] ?? e.kind ?? '项目资料')+'</b><br>'+esc(e.note)+'<small><a href="../../'+esc(e.file)+'">'+esc(e.file)+'</a></small><small>定位　<code>'+esc(e.anchor)+'</code></small>'+(e.file.endsWith('/covenant/script.json')?'<a href="../sky-hourglass/covenant/atlas.html">查看契文字谱 ↗</a>':'')+'</li>').join('');
    return heading('施法流程')+nodes+heading('输入取值')+'<ul class="bindings">'+bindings+'</ul>'+heading('出口')+'<ul>'+Object.entries(sp.outcomes).map(([k,v])=>'<li>'+({success:'施法完成',cancelled:'散阵'})[k]+' · <code>'+esc(v)+'</code></li>').join('')+'</ul>'+heading('依据与原文')+'<ul class="bindings">'+evidence+'</ul>';
  }
  function runeView(r) {
    const uses=spells.flatMap(sp=>sp.nodes.filter(n=>n.rune===r.id).map(n=>button('spell',sp.id,esc(sp.name)+' · '+esc(n.id)+' ↗','jump','data-node="'+esc(n.id)+'"')+'<p>'+esc(n.note)+'</p>'+source(sp,n)));
    return heading('拆读笔形')+'<div class="parts">'+r.parts.map((id,i)=>button('root',id,icon(id)+'<small>'+slots[i]+'</small><b>'+esc(find('root',id).name)+'</b>','part')).join('')+'</div><p>'+esc(r.derivation)+'</p>'+heading('契文对读')+wordRow(r.words)+heading('输入与输出')+'<div class="ports"><div><small>输入</small><ul>'+ports(r.inputs)+'</ul></div><div><small>输出</small><ul>'+ports(r.outputs)+'</ul></div></div>'+heading('用于法术')+uses.join('');
  }
  function rootView(r) {
    return heading('取形之源')+'<p>'+esc(r.origin)+'</p>'+heading('形义不变量')+'<p>'+esc(r.invariant)+'</p>'+heading('见于成符')+'<div class="chips">'+runes.filter(x=>x.parts.includes(r.id)).map(x=>chip('rune',x.id)).join('')+'</div>'+heading('契文对读')+wordRow(r.words);
  }
  const menu=document.querySelector('#menu'), panel=document.querySelector('#panel');
  const field=document.querySelector('#query');
  let kind='rune', id='past';
  function drawMenu() {
    const needle=field.value.trim().toLowerCase();
    const hits=groups[kind].filter(x=>{
      const parts=(x.parts||[]).map(p=>find('root',p).name);
      const terms=(x.words||[]).flatMap(w=>[w,script.glyphs[w].read,script.glyphs[w].gloss]);
      const nodeNames=(x.nodes||[]).map(n=>find('rune',n.rune).name);
      return [x.name,x.id,x.meaning,x.summary,...parts,...terms,...nodeNames].join(' ').toLowerCase().includes(needle);
    });
    menu.innerHTML=hits.map(x=>button(kind,x.id,(kind==='spell'?'<span class="spot">◇</span>':icon(x.id))+'<b>'+esc(x.name)+'</b><span>'+esc(x.id)+'</span>','entry','aria-pressed="'+(x.id===id)+'"')).join('')||'<p>未找到对应条目。</p>';
    document.querySelectorAll('[data-group]').forEach(b=>b.setAttribute('aria-pressed',b.dataset.group===kind));
  }
  function draw() {
    const x=find(kind,id);
    const mainSign=kind==='spell'?x.nodes.find(n=>n.id===x.outcomes.success.split('.')[0]).rune:id;
    panel.innerHTML='<div class="hero"><div class="sign">'+icon(mainSign)+'</div><div><small>'+titles[kind]+' / '+esc(id.toUpperCase())+'</small><h2>'+esc(x.name)+'</h2><p>'+esc(x.meaning || x.summary)+'</p></div></div><div class="body">'+({rune:runeView,root:rootView,spell:spellView})[kind](x)+'</div>';
    drawMenu();
  }
  function openRoute(scroll=false) {
    const [nextKind,nextId,section,target]=location.hash.slice(1).split('/');
    const known=Object.hasOwn(groups,nextKind) && find(nextKind,nextId);
    kind=known?nextKind:'rune';
    id=known?nextId:'past';
    field.value=''; draw();
    const focus=kind==='spell' && ['node','binding','evidence'].includes(section)
      ? document.getElementById(section+'-'+target) : null;
    if(focus) {
      focus.classList.add('linked');
      focus.scrollIntoView({block:'center'});
    } else if(scroll) {
      panel.focus({preventScroll:true});
      if(matchMedia('(max-width:720px)').matches || panel.getBoundingClientRect().bottom<0) panel.scrollIntoView();
      else if(panel.getBoundingClientRect().top < 0) panel.scrollIntoView({block:'start'});
    }
  }
  field.addEventListener('input',drawMenu);
  document.addEventListener('click',event=>{
    const b=event.target.closest('button');
    if(!b) return;
    const k=b.dataset.group || b.dataset.kind;
    if(!Object.hasOwn(groups,k)) return;
    const selected=b.dataset.group?groups[k][0].id:b.dataset.id;
    const next=route(k,selected,b.dataset.node?'node':null,b.dataset.node);
    if(location.hash===next) openRoute(true);
    else location.hash=next;
  });
  window.addEventListener('hashchange',()=>openRoute(true));
  openRoute();
}

const css = `
*{box-sizing:border-box}html{scroll-padding-top:1rem}body{margin:0;background:#ece7d8;color:#292e27;font:16px/1.65 system-ui,"Microsoft YaHei",sans-serif}
header{background:#142b2b;color:#f6eedb;border-bottom:5px solid #ab935a}header>div,main,footer{max-width:1170px;margin:auto}header>div{padding:40px 34px 31px;display:flex;align-items:end;justify-content:space-between;gap:24px}header small,.hero small,#menu span,code,.node>small{font-family:Consolas,monospace;letter-spacing:.05em}
h1,h2,h3,h4,.entry b,.part b{font-family:"Songti SC",SimSun,serif}h1{font-size:clamp(36px,5vw,66px);letter-spacing:.07em;margin:0;line-height:1.3}header small{color:#d0b97f;font-size:.74rem;letter-spacing:.19em}a{color:#805634;text-underline-offset:.22em;overflow-wrap:anywhere}header nav{display:flex;gap:18px;flex-wrap:wrap}header a{color:#e6d8b4;font-size:.88rem}main{display:grid;grid-template-columns:minmax(230px,31%) 1fr;gap:28px;padding:32px}aside,#panel{align-self:start}aside{padding:18px;background:#f9f6ec;border-top:3px solid #817044}aside h2{font-size:20px;margin:0 0 12px}input{width:100%;padding:10px 12px;border:1px solid #a6a38f;background:#fffdf4;font:inherit}button{font:inherit;color:inherit;cursor:pointer}button:hover{border-color:#a16d50;background:#ede2c9}button:focus-visible,a:focus-visible,input:focus-visible{outline:3px solid #a3482c;outline-offset:2px}.tabs{display:flex;margin:14px 0 8px;gap:4px}.tabs button{flex:1;background:none;border:0;border-bottom:2px solid transparent;padding:7px}.tabs [aria-pressed=true]{border-color:#995138;color:#843e28;font-weight:bold}
.entry{display:flex;align-items:center;gap:12px;width:100%;padding:8px 10px;border:0;border-top:1px solid #dbd4c3;background:transparent;text-align:left}.entry svg,.spot{width:32px;height:32px;color:#7b6948}.entry span:last-child{margin-left:auto;font-size:.72rem;color:#6d705e}.entry[aria-pressed=true]{background:#203736;color:#fff5df}.entry[aria-pressed=true] svg,.entry[aria-pressed=true] span{color:#dac193!important}
#panel{background:#faf7ee;border:1px solid #cec6b2;min-width:0}.hero{background:#213733;color:#f3e8d2;display:grid;grid-template-columns:minmax(120px,37%) 1fr;align-items:center;gap:24px;padding:26px}.hero small{color:#ddc18b}.hero h2{font-size:clamp(38px,5vw,64px);line-height:1.25;letter-spacing:.07em;margin:.15em 0}.hero p{margin:.4em 0}.sign{display:grid;place-items:center;aspect-ratio:1;border:1px solid #8f825e;background:repeating-linear-gradient(0deg,transparent 0 23px,#d8c48d12 24px),repeating-linear-gradient(90deg,transparent 0 23px,#d8c48d12 24px)}.sign svg{width:86%;height:86%;color:#e3c783}.body{padding:8px clamp(16px,3vw,32px) 24px}.body h3{font-size:1.23rem;letter-spacing:.08em;padding-top:16px;border-top:1px solid #cfc4ac;margin:22px 0 12px}.body h3:first-child{border:0;margin-top:0}p{margin:.7em 0}.parts,.chips,.words{display:flex;flex-wrap:wrap;gap:8px}.part,.chip,.jump{background:#f6f0df;border:1px solid #c2b699}.part{display:grid;place-items:center;min-width:83px;padding:7px 13px}.part svg{width:50px;height:50px}.part small,.stamp{color:#924a32}.chip,.jump{padding:5px 10px}.chip{display:inline-flex;align-items:center;gap:5px}.chip svg,.words svg{width:32px;height:32px}.words>div{display:flex;gap:6px;align-items:center;padding:5px 9px;background:#efeada}.words svg{fill:none;stroke:currentColor;stroke-width:1.3}.words b,.words small,.bindings small{display:block}.words b{font:600 .9rem Consolas,monospace}.words small{font-size:.78rem}.ports{display:grid;grid-template-columns:1fr 1fr;gap:8px}.ports>div{padding:10px 14px;background:#f0ebdd}.ports ul,ul.bindings{padding-left:18px}.ports ul{margin:0}code,.refs,.bindings small{font-size:.81rem;overflow-wrap:anywhere;color:#635e50}.node{padding:12px 0 12px 16px;border-left:2px solid #b3a079;border-bottom:1px solid #e1d9c7}.node h4{margin:6px 0}.node>small,.stamp{font-size:.8rem}details{border-bottom:1px solid #e1d9c7;padding:5px 0}summary{cursor:pointer;color:#74472e}.bindings li{margin:.5em 0}footer{padding:0 32px 24px;color:#666657;font-size:.8rem}
@media(max-width:720px){header>div{align-items:start;flex-direction:column;padding:22px 18px 15px;gap:10px}main{grid-template-columns:1fr;padding:14px;gap:14px}aside{padding:12px}#menu{display:flex;overflow-x:auto;gap:5px}.entry{min-width:88px;width:auto;border:1px solid #d4ccb6;gap:3px}.entry span:last-child{display:none}.hero{gap:16px;padding:18px;grid-template-columns:32% 1fr}.hero h2{font-size:36px}.hero p{font-size:.9rem}.part{min-width:70px;padding:5px 8px}.ports{grid-template-columns:1fr}.body{padding:4px 14px 18px}}
`;
const html = `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>符文基础图谱 · 劈斩与回溯</title><style>${css}
.linked{outline:2px solid #b38d55;outline-offset:3px}aside,#panel,.body,.ports>div{min-width:0}#panel:focus:not(:focus-visible){outline:none}
</style><body>
<svg aria-hidden="true" width="0" height="0" style="position:absolute;overflow:hidden">${definitions}</svg>
<header><div><div><small>劈斩与回溯　／　魔法基础</small><h1>符文基础图谱</h1></div><nav aria-label="参考资料"><a href="poster.png">总谱 ↗</a><a href="die.png">逆取印模 ↗</a><a href="FOUNDATION.md">扩展规则 ↗</a><a href="../sky-hourglass/covenant/atlas.html">契文字谱 ↗</a></nav></div></header>
<main><aside><h2>查阅索引</h2><input id="query" aria-label="搜索当前类别" type="search" placeholder="按名称、释义或词根检索"><div class="tabs" role="group" aria-label="索引类别"><button type="button" data-group="rune">成符</button><button type="button" data-group="root">原痕</button><button type="button" data-group="spell">法术</button></div><div id="menu"></div></aside><section id="panel" aria-label="选中条目" tabindex="-1"></section></main>
<footer>符文母谱　／　v${foundation.version}</footer>
<script>(${boot.toString()})(${JSON.stringify(data).replace(/</g,'\\u003c')});</script></body></html>`;
await writeFile(new URL('index.html',here),html);
