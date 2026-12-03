// The optional guide supplies unlettered perspective geometry to the material painting pass.
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { formation } from './geometry.mjs';
import { writeEngraved } from './engrave.mjs';

const local = (name) => new URL(name, import.meta.url);
function writeGuide() {
  const picture = readFileSync(local('valley.png')).toString('base64');
  const f = (n) => +n.toFixed(2);
  const rad = (n) => n*Math.PI/180;
  const sin = (n) => Math.sin(rad(n));
  const cos = (n) => Math.cos(rad(n));
  const translate = (x,y) => `translate(${f(x)} ${f(y)})`;
  const rotate = (x,y,angle) => [x*cos(angle)-y*sin(angle), x*sin(angle)+y*cos(angle)];

  // Each level has a separate projection onto the valley scene.
  const planes = {
    A:{name:'方界尺',x:968,y:876,sx:6.55,sy:1.13,az:28,roll:-2.6,ink:'#ffc373'},
    B:{name:'八叶时锁',x:966,y:658,sx:5.40,sy:.79,az:0,roll:2.5,ink:'#ffb951'},
    C:{name:'逆刻盘',x:959,y:399,sx:5.70,sy:1.04,az:0,roll:-9.2,ink:'#ffdc91'},
    D:{name:'双扉冠',x:961,y:133,sx:8.06,sy:1.10,az:0,roll:0,ink:'#ffe6a9'}
  };
  function point(id,u,v) {
    const s=planes[id], [a,b]=rotate(u,v,s.az);
    const [x,y]=rotate(a*s.sx,b*s.sy,s.roll);
    return [s.x+x,s.y+y];
  }
  function matrix(id) {
    const o=point(id,0,0), x=point(id,1,0), y=point(id,0,1);
    return `matrix(${[x[0]-o[0],x[1]-o[1],y[0]-o[0],y[1]-o[1],...o].map(n=>+n.toFixed(5)).join(' ')})`;
  }
  function poly(points,close=false) {
    return points.map(([x,y],i)=>(i?'L':'M')+f(x)+' '+f(y)).join(' ')+(close?'Z':'');
  }
  function use(ref,attrs='') {return `<use href="#${ref}" ${attrs}/>`;}
  function diamond(x,y,rx,ry,attrs) {
    return `<path d="${poly([[x-rx,y],[x,y-ry],[x+rx,y],[x,y+ry]],true)}" ${attrs}/>`;
  }
  function glint(x,y,r,alpha=1) {
    return `<g opacity="${alpha}" transform="${translate(x,y)}"><circle r="${r*3.7}" fill="url(#spark)"/>
      ${diamond(0,0,r*1.25,r*.65,'fill="#ffdc94"')}${diamond(0,0,r*.29,r*1.6,'fill="#fff2cd"')}
      <circle r="${f(r*.21)}" fill="#fff9de"/></g>`;
  }
  function projection(id) {
    const s=planes[id], g='plane-'+id;
    return `<g aria-label="${s.name}" ${id==='C'?'mask="url(#glass-mask)"':id==='A'?'mask="url(#cliff-mask)"':''}>
      <g color="${s.ink}" opacity=".43" filter="url(#halo)">${use(g)}</g>
      <g color="#60330f" opacity=".92" transform="translate(0 2.8)">${use(g)}</g>
      <g color="${s.ink}">${use(g)}</g>
    </g>`;
  }
  const surfaces=Object.keys(planes).map(id=>
    `<g id="plane-${id}" class="lines" stroke="currentColor" transform="${matrix(id)}">${formation(id)}</g>`
  ).join('');

  function pins() {
    const corners=[[-90,-90],[90,-90],[90,90],[-90,90]];
    const dots=corners.map(([u,v])=>glint(...point('A',u,v),4.4,.91));
    for(let i=0;i<8;i++){
      const [u,v]=rotate(-6,-89,45*i);
      dots.push(glint(...point('B',u,v),i===7?4.2:2.35,.86));
    }
    for(const [u,v] of [[-86,-9],[86,-9],[-21,-67],[21,-67],[0,6]])dots.push(glint(...point('D',u,v),4.1,.91));
    return dots.join('');
  }
  const svg=`<svg xmlns="http://www.w3.org/2000/svg" width="1920" height="1080" viewBox="0 0 1920 1080" role="img" aria-labelledby="title description">
    <title id="title">契文 · 超位回溯</title><desc id="description">金色倒沙漏高悬河谷。四处阵形自下而上依次为方界尺、八叶时锁、逆刻盘、双扉冠。六条刻带依字谱写入定位、界域、蓄成、取刻、释放和打断。</desc>
    <defs>
      <style>.lines path{vector-effect:non-scaling-stroke;stroke-linejoin:bevel;stroke-linecap:round}.lines .major{stroke-width:3.1}.lines .minor{stroke-width:1.75}.lines .detail{stroke-width:1.2}</style>
      <filter id="halo" x="-16%" y="-60%" width="132%" height="220%" color-interpolation-filters="sRGB"><feGaussianBlur stdDeviation="5"/></filter>
      <radialGradient id="spark"><stop stop-color="#ffde88" stop-opacity=".65"/><stop offset=".35" stop-color="#ffc25c" stop-opacity=".27"/><stop offset="1" stop-color="#ffc25c" stop-opacity="0"/></radialGradient>
      <mask id="glass-mask" maskUnits="userSpaceOnUse" x="0" y="0" width="1920" height="1080"><rect width="1920" height="1080" fill="white"/><path fill="black" d="M829 260L837 226L848 249Q906 224 945 229L960 193L974 230Q1038 230 1069 248L1080 227L1090 262L1081 321L1072 287Q1056 345 964 400Q1065 477 1066 531L1077 539L1077 557Q960 580 843 557L843 539L852 532Q853 477 956 400Q866 344 850 286L840 324Z"/></mask>
      <mask id="cliff-mask" maskUnits="userSpaceOnUse" x="0" y="0" width="1920" height="1080"><rect width="1920" height="1080" fill="white"/><path fill="black" d="M0 716H86V735H126V783H157V798H192V831H221V852H279V877H320V892H346V918H413V949H491V982H552V1016H633V1060H699V1080H0Z"/></mask>
      ${surfaces}
    </defs>
    <image width="1920" height="1080" preserveAspectRatio="none" href="data:image/png;base64,${picture}"/>
    ${projection('A')}${projection('B')}${projection('D')}${projection('C')}
    ${pins()}
  </svg>`;
  const work = new URL('../../../.tools/covenant-proof/',import.meta.url);
  mkdirSync(work,{recursive:true});
  writeFileSync(new URL('guide.svg',work),svg);
}

if (process.argv.includes('--guide')) writeGuide();
else writeEngraved();
