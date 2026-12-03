const cv=document.getElementById('view'), ctx=cv.getContext("2d",{alpha:false});
const buf=document.createElement('canvas');
buf.width=cv.width;buf.height=cv.height;
const gl=buf.getContext('webgl2',{alpha:true,antialias:true,depth:true});
if(!gl){document.getElementById('phase').textContent='请用支持 WebGL2 的浏览器打开';throw Error('WebGL2 unavailable')}
const program=gl.createProgram();
for(let [src,type] of [[vertex,gl.VERTEX_SHADER],[fragment,gl.FRAGMENT_SHADER]]){
    const sh=gl.createShader(type);
    gl.shaderSource(sh,src);gl.compileShader(sh);
    if(!gl.getShaderParameter(sh,gl.COMPILE_STATUS))throw Error(gl.getShaderInfoLog(sh));
    gl.attachShader(program,sh)
}
gl.linkProgram(program);
if(!gl.getProgramParameter(program,gl.LINK_STATUS))throw Error(gl.getProgramInfoLog(program));
gl.useProgram(program);gl.enable(gl.DEPTH_TEST);
const U=Object.fromEntries("grip basis tint field progress finish mode form".split(' ').map(key=>[key,gl.getUniformLocation(program,key)]));
const models=[false,true].map(staff=>build(staff).map((data,mode)=>{
    let vao=gl.createVertexArray();gl.bindVertexArray(vao);
    gl.bindBuffer(gl.ARRAY_BUFFER,gl.createBuffer());gl.bufferData(gl.ARRAY_BUFFER,data,gl.STATIC_DRAW);
    for(let [loc,size,offset] of [[0,3,0],[1,2,12],[2,1,20]]){
        gl.vertexAttribPointer(loc,size,gl.FLOAT,false,24,offset);
        gl.enableVertexAttribArray(loc);gl.vertexAttribDivisor(loc,mode)
    }
    return {vao,n:data.length/6}
}));
const shades=[[1,.694,.232],[1,.085,.24],[1,.508,.14]],times=[.40,.55,.70],lengths=[2,3,1.45];
const backgrounds=[], textures=[];
function pose(f,t,detail){
    if(detail){
        // Inspect the material assembly in model space, independent of hand motion.
        const a=norm([.90,.432,.04]),c=norm(cross(a,[0,-.26,-1])),z=cross(c,a);
        return [...c,...a,...z,...add([0,0,-2.96],mul(a,f===2?-.20:-.59)),0];
    }
    if(f===2){
        let lift=ease(t/.41),aim=ease((t-.7)/.75);
        let a=norm([.50+.065*aim,.83,-.138-.065*aim]),c=norm(cross(a, [.78,-.36,-.60]));
        return [...c,...a,...cross(c,a),.29-.066*aim+.16*(1-lift),-.458+.058*lift+.018*aim,-.86+.05*lift,0]
    }
    return assets.poses[f][Math.round(t*120)]
}
function matrix(b,o){gl.uniformMatrix3fv(U.basis,false,b.flat());gl.uniform3fv(U.grip,o)}
function arm(hand,sign){
    const dir=norm(sub(hand,[sign*.46,-.66,-.035]));
    const u=norm(cross(dir,[0,1,0])),v=cross(u,dir);
    matrix([mul(u,.239),mul(dir,1.55),mul(v,.23)],add(hand,mul(dir,-.697)));
    gl.uniform1i(U.mode,2);
    gl.bindVertexArray(null);
    gl.drawArrays(gl.TRIANGLES,0,36)
}
function rng(i){let n=Math.sin(i*124.688+7.66)*7861.31;return n-Math.floor(n)}
function rgba(c,a){return 'rgba('+c.map(v=>Math.floor(clamp(v)*255)).join(',')+','+clamp(a)+')'}
function haze(x,y,r,color,amount){
    if(amount<=0||r<=0)return;
    const g=ctx.createRadialGradient(x,y,0,x,y,r);
    for(let [s,v] of [[0,1],[.17,.55],[.45,.22],[1,0]])g.addColorStop(s,rgba(color,v*amount));
    ctx.fillStyle=g;ctx.fillRect(x-r,y-r,r*2,r*2)
}
function flash(x,y,r,c,amount){
    if(amount<=.005)return;
    haze(x,y,r*1.05,c,amount*.46);haze(x,y,r*.25,c,amount*.82);
    ctx.save();ctx.translate(x,y);ctx.rotate(-.19);ctx.fillStyle=rgba(lerp(c,[1,1,1],.85),amount);
    ctx.beginPath();
    for(let i=0;i<8;i++){
        const a=PI*i/4,len=r*(i%2?.031:i%4?.49:1);
        ctx.lineTo(Math.cos(a)*len,Math.sin(a)*len)
    }
    ctx.closePath();ctx.fill();ctx.restore()
}
function path(points,c,width,alpha){
    if(alpha<.01)return;
    ctx.beginPath();for(let p of points)ctx.lineTo(p[0],p[1]);
    ctx.strokeStyle=rgba(c,alpha);ctx.lineWidth=width;ctx.stroke();
}
function frame(f,t,detail=false){
    t=Math.max(0,Math.min(lengths[f],t));
    const staff=f===2, black=f===1,w=cv.width,h=cv.height, pal=shades[f], p=t/times[f],lift=ease((p-.94)/.58);
    const P=pose(f,t,detail),axis=P.slice(3,6),edge=P.slice(0,3),side=P.slice(6,9),g=P.slice(9,12),joined=P[12],basis=[edge,axis,side];
    const fov=detail?5.0:1/Math.tan(35*PI/180);
    const world=(x,y,z)=>add(g,add(mul(edge,x),add(mul(axis,y),mul(side,z))));
    const screen=v=>{let s=h*.5*fov/Math.max(.09,-v[2]);return [w*.5+v[0]*s,h*.5-v[1]*s,s]};
    const point=(x,y,z=0)=>screen(world(x,y,z));
    const orb=point(.050,.752);
    const proj=ease(p*12)*(1-ease((p-.86)/.16)), smax=staff?1.08:1.486;
    const front=Math.min(smax, (staff?0:.095)+Math.max(0,(p-.23)/.66)*1.40);
    ctx.globalCompositeOperation='source-over';
    if(detail){
        const grad=ctx.createLinearGradient(0,0,w,h);
        grad.addColorStop(0,'#0b0d18');grad.addColorStop(1,'#20283e');
        ctx.fillStyle=grad;ctx.fillRect(0,0,w,h);
        haze(w*.58,h*.47,w*.46,pal,.12)
    }else{
        ctx.drawImage(backgrounds[2],0,0,w,h);
        ctx.fillStyle=rgba([.03,.03,.09],.21+.085*proj+(black?.065*lift:0));ctx.fillRect(0,0,w,h)
    }
    // Thin energy streamers gather towards the object once its material has settled.
    const charge=staff?ease((p-.88)*2.8):ease((p-1)/1.3);
    if(!detail&&charge>0){
        const target=staff?orb:point(0,.30),endX=target[0],endY=target[1], stream=staff?[.27,.64,1]:pal;
        for(let i=0;i<(staff?4:8);i++){
            let sign=i%2?-1:1, length=(.24+.77*rng(i+8))*sign*w, phase=rng(i+73)*tau;
            let offset=h*((staff?.07:.27)+.52*(rng(i+3)-.5));
            function strand(u){return [endX+length*u, endY+u*offset+
                ((Math.sin(u*6+t*2.9+phase)*.115+.053)*Math.sin(u*2.8)+.12*Math.sin(phase+u*3)*u)*h]}
            let pts=Array.from({length:64},(_,j)=>strand(j/63));
            if(black){ctx.globalCompositeOperation='source-over';path(pts,[.092,.026,.15],5+i,charge*.34)}
            ctx.globalCompositeOperation='lighter';
            path(pts,stream,1.3,charge*.27);
            for(let j=0;j<13;j++){
                let u=(100+rng(i*17+j)-t*(.49+.24*rng(j)))%1,q=strand(u);
                let alpha=charge*(.38+.62*Math.sin(u*PI))*(1-u*.63);
                if(j===0){path(Array.from({length:8},(_,k)=>strand(u+k*.007)),stream,1.7,alpha*.72);flash(q[0],q[1],14,stream,alpha)}
                else{ctx.fillStyle=rgba(stream,alpha);ctx.fillRect(q[0],q[1]+22*(rng(j)-.5),2,2)}
            }
        }
    }
    // Starting signs have a short life and never outline an unbuilt blade.
    ctx.globalCompositeOperation='lighter';
    const contact=clamp(.5+Math.sin(Math.min(1,p)*PI))*(1-ease((p-.92)/.18))*ease(p/.08);
    for(let i=0;i<30;i++){
        let a=i*2.399+1.15*p, v=rng(73+i), r=.12+v*.16,y=front-.25+.56*rng(i+209);
        let q=point(Math.cos(a)*r,y,Math.sin(a)*r);
        const c=i%6===0?[.39,.80,1]:pal;
        if(i%8===0)flash(q[0],q[1],13,c,contact*.69);
        else{ctx.fillStyle=rgba(c,contact*(.48+.42*v));ctx.fillRect(q[0],q[1],2.4,2.4)}
    }
    gl.viewport(0,0,w,h);gl.clear(gl.COLOR_BUFFER_BIT|gl.DEPTH_BUFFER_BIT);
    gl.uniform1i(U.form,f);gl.uniform3fv(U.tint,pal);gl.uniform1f(U.field,fov);
    gl.uniform1f(U.progress,p);gl.uniform1f(U.finish,lift);
    gl.bindTexture(gl.TEXTURE_2D,textures[black?1:0]);
    if(!detail){
        const sign=side[0]>=0?1:-1;
        const hand=upper=>add(world(0,staff?0:(upper?.109:-.115),sign*(upper?.05:-.05)),[upper?.052:-.052,0,0]);
        arm(hand(true),1);
        if(joined>0)arm(lerp([-.40,-.69,-.55],hand(false),joined),-1)
    }
    matrix(basis,g);
    let [mesh,cubes]=models[staff?1:0];
    gl.bindVertexArray(mesh.vao);gl.uniform1i(U.mode,0);gl.drawArrays(gl.TRIANGLES,0,mesh.n);
    if(p<1.05){
        gl.bindVertexArray(cubes.vao);gl.uniform1i(U.mode,1);
        gl.drawArraysInstanced(gl.TRIANGLES,0,36,cubes.n)
    }
    ctx.globalCompositeOperation='source-over';ctx.drawImage(buf,0,0);
    ctx.globalCompositeOperation='lighter';
    // A pinpoint flare marks the closing surface. Keep the scattered cubes sharply legible.
    let center=point(0,front-.07);
    if(staff&&p>.56){
        const pts=[[0,.59],[-.14,.72],[-.13,.88],[.061,.95],[.018,1.045],[.050,.752]];
        let n=clamp((p-.56)/.28)*5,j=Math.min(4,Math.floor(n));center=point(...lerp(pts[j],pts[j+1],n-j))
    }
    haze(center[0],center[1],center[2]*.29,pal,proj*.29);
    flash(center[0],center[1],(.045+.041*(1+Math.sin(47*p)))*center[2],pal,proj*ease((p-.235)*19)*.82);
    const burst=Math.exp(-((p-.957)**2)/.004),tip=staff?orb:point(0,smax);
    flash(tip[0],tip[1],Math.min(tip[2]*.245,210),pal,burst);
    if(staff){
        const l=ease((p-.87)*14);
        haze(orb[0],orb[1],orb[2]*.31,[1,.04,.10],.38*l);
        flash(orb[0]-.015*orb[2],orb[1]-.024*orb[2],.091*orb[2],pal,.87*l)
    }else{
        const guard=point(0,.247);
        flash(guard[0],guard[1],.085*guard[2],pal,(1-ease(Math.abs(joined-.995)*27))*(1-ease((t-(f==1?.9:.65))/.14))*.85);
        let gain=ease((p-1.04)/.55);
        for(let j=0;j<14;j++){
            let q=point(0,.26+j*.091);
            haze(q[0],q[1],q[2]*.195,pal,.105*gain)
        }
        for(let i=0;i<2;i++){
            let pts=[];
            for(let j=0;j<=62;j++){
                let y=j/62,a=y*11-7.5*t+i*PI,r=.10*Math.sin(PI*y);
                pts.push(point(r*Math.cos(a),.215+1.27*y,r*Math.sin(a)))
            }
            const c=(black&&i===1)?[.52,.23,1.]:pal;
            path(pts,c,5,.092*gain);path(pts,c,1.7,.66*gain)
        }
    }
    ctx.globalCompositeOperation='source-over';
    if(!detail){
        ctx.strokeStyle='rgba(245,247,255,.62)';ctx.lineWidth=1.3;ctx.beginPath();
        ctx.moveTo(w*.5-6,h*.5);ctx.lineTo(w*.5+6,h*.5);ctx.moveTo(w*.5,h*.5-6);ctx.lineTo(w*.5,h*.5+6);ctx.stroke()
    }
}
const $=id=>document.getElementById(id);
let id=0, time=.24, run=false, last, detail=false;
function refresh(){
    frame(id,time,detail);
    $('play').textContent=run?'暂停':'播放';$('seek').max=Math.round(lengths[id]*1000);$('seek').value=Math.round(time*1000);
    $('read').textContent=time.toFixed(2)+' / '+lengths[id].toFixed(2)+' s';
    let t=time/times[id];
    $('phase').textContent=t===0?'空手':t<.23?'微方块出现':t<.79?'从握柄逐块凝实':t<1?(id===2?'宝珠成形':'剑尖闭合'):
      detail?'投影完成':id===2?'举杖吟唱':time<[.75,1.05][id]?'左手接握柄尾':'双手举剑蓄力'
}
function replay(){time=0;run=true;last=performance.now();refresh()}
function toggle(){if(time>=lengths[id])return replay();run=!run;last=performance.now();refresh()}
function select(f){
    id=f;document.querySelector('main').style.setProperty('--accent',['#f8d389','#ff97ad','#ffad80'][id]);
    for(let button of document.querySelectorAll('[data-id]'))button.setAttribute('aria-pressed',+button.dataset.id===id)
}
async function start(){
    for(let url of assets.images){let img=new Image();img.src=url;await img.decode();backgrounds.push(img)}
    for(let im of backgrounds.slice(0,2)){
        let tex=gl.createTexture();gl.bindTexture(gl.TEXTURE_2D,tex);
        gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,im);
        gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_MIN_FILTER,gl.LINEAR);
        gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_MAG_FILTER,gl.LINEAR);textures.push(tex)
    }
    select(0);refresh();
    for(let button of document.querySelectorAll('[data-id]'))button.onclick=()=>{select(+button.dataset.id);replay()};
    $('play').onclick=cv.onclick=toggle;$('again').onclick=replay;
    $('angle').onchange=()=>{detail=!!+$('angle').value;refresh()};
    $('seek').oninput=()=>{run=false;time=+$('seek').value/1000;refresh()};
    document.addEventListener('keydown',e=>{
        if(e.target.matches('select'))return;
        if(e.code==='Space'){e.preventDefault();toggle()}
        else if(['ArrowLeft','ArrowRight'].includes(e.code)){
            e.preventDefault();run=false;time=Math.max(0,Math.min(lengths[id],time+(e.code==='ArrowRight'?1:-1)/60));refresh()
        }
    });
    function tick(now){
        if(run){time=Math.min(lengths[id],time+Math.max(0,now-last)*.001*+$('speed').value);
            if(time>=lengths[id])run=false;refresh()}
        last=now;requestAnimationFrame(tick)
    }
    requestAnimationFrame(tick)
}
const ready=start();
