const add=(a,b)=>a.map((v,i)=>v+b[i]), mul=(a,s)=>a.map(v=>v*s),sub=(a,b)=>add(a,mul(b,-1)),lerp=(a,b,t)=>add(a,mul(sub(b,a),t));
const norm=a=>mul(a,1/Math.hypot(...a)),cross=(a,b)=>[a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]],clamp=t=>Math.max(0,Math.min(1,t)),ease=t=>{t=clamp(t);return t*t*(3-2*t)},PI=Math.PI;
const cell=.024, tau=2*PI;
function build(staff){
  const triangles=[], cells=new Map();
  function tri(a,b,c,mat=0){
    for(let pt of [a,b,c])triangles.push(...pt.slice(0,3),pt[3]||0,pt[4]||0,mat);
    const sides=[[a,b,c],[b,c,a],[c,a,b]],len=(p,q)=>Math.hypot(...sub(p,q).slice(0,3));
    [a,b,c]=sides.sort(([a,b],[c,d])=>len(a,b)-len(c,d))[0];
    const n=Math.max(1,Math.ceil(Math.max(len(a,c),len(b,c))/(cell*.24)));
    for(let i=0;i<=n;i++){
      const p=lerp(a,c,i/n),q=lerp(b,c,i/n),m=Math.max(1,Math.ceil(len(p,q)/(cell*.24)));
      for(let j=0;j<=m;j++){
        let v=lerp(p,q,j/m), k=v.slice(0,3).map(x=>Math.round(x/cell)),key=k.join();
        if(!cells.has(key))cells.set(key,[...k,v[3]||0,v[4]||0,mat]);
      }
    }
  }
  function quad(a,b,c,d,m){tri(a,b,c,m);tri(a,c,d,m)}
  function sweep(rows,mat=0){
    for(let i=1;i<rows.length;i++){
      const a=rows[i-1],b=rows[i];
      for(let j=0;j<a.length;j++){let k=(j+1)%a.length;quad(a[j],a[k],b[k],b[j],mat)}
    }
    for(let end of [rows[0],rows[rows.length-1]])
      for(let i=1;i<end.length-1;i++)tri(end[0],end[i],end[i+1],mat);
  }
  const list=(n,f)=>Array.from({length:n},(_,i)=>f(i));
  if(!staff){
    // SwordRelic.Pose.point in the local edge, axis, normal basis.
    const pt=(x,y,z,blade=false)=>[(x-128)*.00188,.20+(798-y)*(blade?.00148*1.105:y<=798?.00148:.00222),z*.00218,x/256,y/1024];
    sweep(assets.BLADE.map(([y,w,d])=>[[w,0],[0,d],[-w,0],[0,-d]].map(([x,z])=>pt(128+x,y,z,true))));
    sweep(assets.HILT.map(([y,w,d])=>list(12,i=>pt(128+w*Math.cos(i*tau/12),y,d*Math.sin(i*tau/12)))));
    sweep(assets.GUARD.map(([x,a,b])=>[pt(x,a,11),pt(x,b,11),pt(x,b,-11),pt(x,a,-11)]));
  }else{
    // Solid beveled, swept wood. The concave opening is in the aiming plane.
    function wood(nodes,mat,n=8){
      sweep(nodes.map(([x,y,r,d,angle=0])=>list(n,i=>{
        let theta=(i+.5)*tau/n,side=Math.cos(theta)*r;
        return [x+side*Math.cos(angle),y+side*Math.sin(angle),Math.sin(theta)*d];
      })),mat)
    }
    wood([[0,-.82,.005,.005],[0,-.73,.026,.023],[0,-.48,.021,.02],[0,.28,.027,.027],[0,.47,.034,.034],[.005,.57,.056,.042,.27],[-.13,.68,.045,.042,.72],[-.152,.84,.037,.036,-.10],[-.092,.92,.042,.034,-.85],[.082,.925,.03,.031,-1.42]],1);
    wood([[.07,.885,.012,.016],[.08,.939,.046,.033,.04],[.036,1.067,.064,.025,.38],[.007,1.085,.006,.012,.38]],1);
    for(let y of [-.22,.245,.458,.507]) {
      const r=y>.4?(y>.5?.047:.039):.035;
      wood([[0,y-.013,r-.003,r-.003],[0,y-.009,r,r],[0,y+.009,r,r],[0,y+.013,r-.003,r-.003]],2);
    }
    // Double gold wrap round the arc.
    for(let w of [.45,.73]){
      let x=.005-.135*w,y=.57+.11*w;
      wood([[x+.008,y-.007,.055,.045,.65],[x-.008,y+.007,.055,.045,.65]],2);
    }
    wood([[0,-.213,.029,.029],[0,.232,.029,.029]],3);
    sweep(list(7,j=>list(10,i=>{
      let a=(i+.5*(j%2))*tau/10,b=PI*(j/6-.5),r=.072*Math.cos(b);
      return [.050+r*Math.cos(a),.752+.073*Math.sin(b),r*Math.sin(a)]
    })),4);
  }
  return [new Float32Array(triangles),new Float32Array([...cells.values()].flat())]
}
