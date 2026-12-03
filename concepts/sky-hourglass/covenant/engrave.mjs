import { readFileSync, writeFileSync } from 'node:fs';

const local = name => new URL(name, import.meta.url);
const language = JSON.parse(readFileSync(local('script.json'), 'utf8'));
const n = value => Number(value.toFixed(2));
const move = (x, y) => `translate(${n(x)} ${n(y)})`;
const tag = (id, attrs = '') => `<use href="#${id}" ${attrs}/>`;
const digits = value => Array.from(String(value), digit => 'D' + digit);
const isNumeral = id => /^D[0-9]$/.test(id ?? '');

const definitions = Object.entries(language.glyphs).map(([id, glyph]) =>
  `<g id="letter-${id}">${glyph.paths.map(d => `<path d="${d}"/>`).join('')}</g>`
).join('');

// All cut lines inherit their stroke. A narrow dark cut and a warm bevel remain legible
// even where the generated material crosses from shadow to reflected light.
const materials = {
  amber: {edge:'#ffda8d', bed:'#e0aa67', ink:'#44253a', rim:'#ffda95'},
  blue:  {edge:'#15132b', bed:'#2a2542', ink:'#ffe6a4', rim:'#fff3c6'},
  gate:  {edge:'#ffcf89', bed:'#c18d6c', ink:'#38324b', rim:'#e5ca9a'},
  ivory: {edge:'#19223e', bed:'#514559', ink:'#f5dfaa', rim:'#fff1b3'}
};
function impress(shape, metal) {
  const m = materials[metal];
  return `<g fill="none" stroke-linecap="square" stroke-linejoin="round" aria-hidden="true">
    ${tag(shape, `transform="translate(0 .8)" stroke="${m.rim}" stroke-width="3.6" opacity=".86"`)}
    ${tag(shape, `stroke="${m.edge}" stroke-width="3.35"`)}
    ${tag(shape, `stroke="${m.bed}" stroke-width="2.58"`)}
    ${tag(shape, `stroke="${m.ink}" stroke-width="1.85"`)}
  </g>`;
}

// The front edge of the ground ruler is only a few pixels deep. The band tapers
// back into its existing beam on both sides of the word, following the rail's slope.
function groundBevel(w) {
  const shoulder=w/2+8, end=shoulder+29;
  const face=`M${-end} 1 L${-shoulder} -9.5 Q0 -13 ${shoulder} -9.5 L${end} 1
    L${shoulder} 9.5 Q0 12 ${-shoulder} 9.5 Z`;
  return `<path d="${face}" fill="url(#ground-bronze)" stroke="#ecc27e" stroke-width="1.1"/>
    <path d="M${-end} 1L${-shoulder} -9.5 Q0 -13 ${shoulder} -9.5" fill="none" stroke="#ffe7ac" stroke-width=".9"/>`;
}
// The stride between two digits is tight, as in a single written number.
// A small arc follows the convex or concave face. Each sign turns with the local tangent.
function sentence(key, x, y, angle, scale, arc, metal, ground=false) {
  const words=language.clauses[key], offsets=[];
  let width=0;
  for(let i=0;i<words.length;i++) {
    offsets.push(width);
    width+=i===words.length-1?24:isNumeral(words[i]) && isNumeral(words[i+1])?25:31;
  }
  const half=width/2;
  function xy(at) {
    const dx=at-half;
    const height=arc*(1-(dx/half)**2);
    const slope=Math.atan(-2*arc*dx/(half*half))*180/Math.PI;
    return `${move(dx,height)} rotate(${n(slope)})`;
  }
  const signs=words.map((id,i) =>
    tag('letter-'+id,`data-token="${id}" transform="${xy(offsets[i]+12)} translate(-12 -12)"`)
  ).join('');
  const rule=`<g data-punctuation="start" transform="${xy(-10)}"><path d="M-4 -3.8h.9v.9h-.9z M-4 2.4h.9v.9h-.9z M.4 3.7l3.2-7.4"/></g>
              <path data-punctuation="end" transform="${xy(width+6)}" d="M0 -5v10"/>`;
  const mark='cut-'+key;
  return `<g data-clause="${key}" aria-label="${language.translations[key]}" transform="${move(x,y)} rotate(${angle}) scale(${scale})">
    <title>${language.translations[key]}</title>${ground?groundBevel(width+20):''}
    <defs><g id="${mark}">${rule}${signs}</g></defs>${impress(mark,metal)}</g>`;
}
function numberTag(value, x, y, angle, scale, metal, group) {
  const ids=digits(value), mark=`number-${group}-${value}`;
  const signs=ids.map((id,i) => tag('letter-'+id,
    `data-token="${id}" transform="${move((i-(ids.length-1)/2)*23-12,-12)}"`)).join('');
  return `<g data-ordinal="${value}" data-scale="${group}" aria-label="${value}" transform="${move(x,y)} rotate(${angle}) scale(${scale})">
    <defs><g id="${mark}">${signs}</g></defs>${impress(mark,metal)}</g>`;
}

function groundRuler() {
  const corners=[[232,742],[577,654],[1580,691],[996,856]];
  const marks=[];
  for(let s=0;s<4;s++) {
    const [x0,y0]=corners[s], [x1,y1]=corners[(s+1)%4];
    const dx=x1-x0, dy=y1-y0, len=Math.hypot(dx,dy);
    for(let i=1;i<=9;i++) {
      const reach=i===5?8:5, x=x0+dx*i/10, y=y0+dy*i/10;
      const d=`M${n(x+dy/len*1.3)} ${n(y-dx/len*1.3)} l${n(-dy/len*reach)} ${n(dx/len*reach)}`;
      marks.push(`<g data-feature="division"><path d="${d}" stroke="#5f3b3c" stroke-width="2.4"/><path d="${d}" stroke="#fff2b8" stroke-width="1.05"/></g>`);
    }
  }
  function intersection(a,b,c,d) {
    const rx=b[0]-a[0], ry=b[1]-a[1], sx=d[0]-c[0], sy=d[1]-c[1];
    const t=((c[0]-a[0])*sy-(c[1]-a[1])*sx)/(rx*sy-ry*sx);
    return [a[0]+t*rx,a[1]+t*ry];
  }
  const [x,y]=intersection(corners[0],corners[2],corners[1],corners[3]);
  marks.push(`<g data-feature="survey-axes" transform="${move(x,y)}" fill="none" stroke-linejoin="round">
    <path d="M0 0v-13m-2 4 2-4 2 4M0 0l-14 4 3-3m-3 3h5M0 0l15 2-4-2m4 2-4 1" stroke="#694540" stroke-width="2.8"/>
    <path d="M0 0v-13m-2 4 2-4 2 4M0 0l-14 4 3-3m-3 3h5M0 0l15 2-4-2m4 2-4 1" stroke="#ffdda0" stroke-width="1.1"/>
    <path d="M-3 0l3-2.1L3 0 0 2.1Z" fill="#fff3b1"/></g>`);
  return '<g data-formation="A">'+marks.join('')+'</g>';
}
const leaves=[[818,514,1],[1065,531,3],[1232,581,-4],[1143,625,-5],
  [936,626,-10],[520,597,6],[434,554,4],[558,512,-4]];
function clockScales() {
  const groups=[
    {points:[[1248,258],[1200,250],[1151,248],[1096,248],[1044,251]],out:[-1,-7],number:[1041,235,-2]},
    {points:[[672,296],[644,303],[615,311],[580,322],[550,337]],out:[-4,-6],number:[533,322,-13]},
    {points:[[505,399],[536,407],[569,412],[603,415],[642,415]],out:[2,7],number:[651,432,0]},
    {points:[[935,371],[960,365],[983,357],[1002,348],[1021,339]],out:[-4,-6],number:[1026,322,-10]}
  ];
  return groups.map(({points,out,number},i) => {
    const strokes=points.map(([x,y],j) => {
      const k=j===4?1.27:1;
      const d=`M${x} ${y}l${n(out[0]*k)} ${n(out[1]*k)}`;
      return `<g data-feature="time-tick"><path d="${d}" stroke="#342841" stroke-width="3.2"/><path d="${d}" stroke="#fae9bd" stroke-width="1.5"/></g>`;
    }).join('');
    return `<g data-feature="five-ticks" data-group="${i+1}">${strokes}${numberTag(5*(i+1),...number,.71,'ivory','spiral')}</g>`;
  }).join('');
}

export function writeEngraved() {
  const picture=readFileSync(local('goldwork.png')).toString('base64');
  const clauses=[
    sentence('A1',563,793,8.6,.90,0,'blue',true),
    sentence('A2',1286,779,-15.8,.90,0,'blue',true),
    sentence('B',841,644,0,.95,2.6,'amber'),
    sentence('C',1164,328,-15.5,.97,-2.8,'blue'),
    sentence('D1',485,146,1.1,1.16,1.5,'amber'),
    sentence('D2',1160,145,-1.4,1.17,1.5,'gate'),
  ];
  const sky=`<svg xmlns="http://www.w3.org/2000/svg" width="1920" height="1080" viewBox="0 0 1672 941" preserveAspectRatio="none" role="img" aria-labelledby="title desc">
    <title id="title">契文 · 超位回溯</title><desc id="desc">倒沙漏高悬山谷。方界尺划出术域，八叶时锁计满八秒，逆刻盘回数二十秒，双扉冠掌管复原与撤销。六条铭文均采用契文折刻体。</desc>
    <defs><linearGradient id="ground-bronze" x1="0" x2="0" y1="0" y2="1"><stop stop-color="#ca9660"/><stop offset=".16" stop-color="#694d48"/><stop offset=".49" stop-color="#514253"/><stop offset=".79" stop-color="#614741"/><stop offset="1" stop-color="#c99557"/></linearGradient>${definitions}</defs>
    <image width="1672" height="941" href="data:image/png;base64,${picture}" preserveAspectRatio="none"/>
    ${groundRuler()}<g data-formation="B">${leaves.map(([x,y,a],i)=>numberTag(i+1,x,y,a,.68,'amber','leaf')).join('')}</g>
    <g data-formation="C">${clockScales()}</g>${clauses.join('')}</svg>`;
  writeFileSync(local('hero.svg'), sky);
}
