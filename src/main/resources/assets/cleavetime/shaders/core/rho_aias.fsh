#version 150
uniform sampler2D Corolla;
uniform vec4 Surface, Motion;
uniform vec3 Contact, Bloom;
in vec2 p;
in float edgeRadius;
in vec3 viewPosition;
out vec4 fragColor;
const float PI=3.14159265, TAU=6.28318531, PITCH=6.28318531/7.0;
float hash(vec2 n){return fract(sin(dot(n,vec2(127.1,311.7)))*43758.5453);}
float line(float d,float w){return exp(-abs(d)/w);}
float band(float t,float lo,float hi,float edge){return smoothstep(lo,lo+edge,t)*(1.0-smoothstep(hi-edge,hi,t));}
vec4 paint(vec2 q) {
    vec2 uv=vec2(.5+.49*q.x,.5-.49*q.y);
    if(any(lessThan(uv,vec2(0)))||any(greaterThan(uv,vec2(1))))return vec4(0);
    return texture(Corolla,uv);
}
// Hollow floral calyx with changing broken lips and bent, unequal crossing rays.
float calyx(vec2 v,float t){
    float ink=0.0;
    for(int i=0;i<6;i++){
        float f=float(i),a=f*1.0472+.18*sin(f*4.3)+.15;
        vec2 d=vec2(cos(a),sin(a)); vec2 q=vec2(dot(v,d),dot(v,vec2(-d.y,d.x)));
        q.x-=.133+.021*sin(f);
        float rim=length(q/vec2(.145+.024*sin(f*3.0),.074+.016*cos(f*1.5)))-1.0;
        rim+=.13*sin(q.x*90.0+q.y*70.0+t*.33);
        ink+=line(rim,.165)*(.52+.48*smoothstep(-.10,.10,q.x))+.12*exp(-dot(q,q)*68.0);
    }
    for(int i=0;i<8;i++){
        float f=float(i),a=f*2.39996+.34*sin(f*7.2);
        vec2 d=vec2(cos(a),sin(a));float u=dot(v,d), w=dot(v,vec2(-d.y,d.x));
        float bend=.083*sin(u*7.1+f+t*.03)*u+.016*sin(u*20.0+f)*u;
        float tip=.41+.51*hash(vec2(f,8.3));
        ink+=line(w-bend,.006+.006*(1.0-clamp(u,0.0,1.0)))*band(u,-.016,tip,.085);
    }
    return ink;
}
void main(){
    float r=length(p), layer=Surface.z, age=Bloom.x, opening=Bloom.y, pov=Bloom.z, t=Motion.x;
    float a=atan(p.y,p.x), coverage=0.0, transmit=.68;
    vec3 color=vec3(1);
    if(layer<6.5){
        float da=abs(mod(a-PI*.5-layer*PITCH+PI,TAU)-PI);
        float own=mix(1.0/7.0,1.0-smoothstep(PITCH*.34,PITCH*.66,da),smoothstep(.045,.31,r));
        if(own<.002 || r>1.15)discard;
        vec2 q=p+vec2(sin(p.y*5.0-t*.038),cos(p.x*4.1+t*.035))*.0055*r;
        vec4 paper=paint(q);
        vec4 haze=paint(q*.93);
        float pigment=max(paper.r,paper.b), crest=smoothstep(.49,.90,paper.g);
        float edgeGlow=haze.a*(1.0-paper.a)*(.32+.48*haze.g);
        color=mix(haze.rgb,paper.rgb,paper.a);
        color=mix(color,vec3(.18,.14,.89),.16*(1.0-smoothstep(.4,.82,color.r)));
        color*=1.10+crest*.28;
        float fold=sin(21.0*r-3.0*a-t*.14);
        color+=vec3(.062,.025,.10)*smoothstep(.43,1.0,fold)*(.35+.65*(1.0-r));
        float disk=(.43+.47*smoothstep(.14,.83,r)+.17*crest)*paper.a;
        vec2 sight=(q-vec2(.29,.09))/vec2(.38,.26);
        float port=exp(-dot(sight,sight));
        float window=mix(1.0,.76-.62*port,pov);
        coverage=own*(disk*window+edgeGlow+.07*pigment*paper.a);
        float turning=(1.0-opening)*smoothstep(.06,.30,opening);
        color+=vec3(.68,.32,.43)*turning*pow(max(0.0,cos(a*7.0-r*5.5)),4.0);
    } else if(layer>8.5 && layer<15.5){
        float i=layer-9.0, lip=r-edgeRadius;
        // Local grazing angles trace the silhouette of the actual displaced surface.
        vec3 normal=cross(dFdx(viewPosition),dFdy(viewPosition));
        float facingEye=abs(dot(normal,normalize(viewPosition)))/max(length(normal),1e-8);
        float tangent=exp(-19.0*facingEye);
        float width=max(.007,.80*fwidth(lip));
        if(lip>.065)discard;
        float skin=1.0-smoothstep(-.028,.012,lip);
        float facing=Surface.w, grazing=1.0-abs(facing);
        float exposed=smoothstep(-.15,.85,-facing);
        float oblique=clamp(grazing*1.2+.64*exposed,0.0,1.0);
        vec4 ink=paint(p*.93);
        float gleam=ink.g*ink.a;
        float rim=.58*line(lip,width)+.21*line(lip,.025);
        float shoulder=exp(-abs(lip+.061)*10.0)*(.68+.32*sin(a*2.0-t*.028+i*.43));
        float fold=ink.a*max(ink.r,ink.b);
        float rosy=.5+.5*sin(a*1.8+r*2.5-i*.28);
        color=mix(vec3(.32,.14,.90),vec3(.94,.25,.73),rosy);
        color=mix(color,ink.rgb,.54*ink.a);
        color=mix(color,vec3(1.0,.80,.98),clamp(.91*rim+.36*shoulder+.22*gleam,0.0,1.0));
        // Side views can see both halves of each arch. Keep the seven folds distinct.
        float body=(.032+.105*fold+.05*gleam+.17*shoulder)*skin;
        coverage=(.009*skin+(body+rim*(.72+.22*gleam))*(.035+.965*oblique))*mix(1.0,.34,pov);
        float arc=skin*(.56*tangent+.09*exp(-4.5*facingEye))*oblique;
        color=mix(color,vec3(1.0,.78,1.0),min(1.0,arc*1.6));
        coverage+=arc*(1.0-.94*pov);
        transmit=.76;
    } else if(layer<7.5){
        vec2 v=p*vec2(.85,1.05);
        float silk=calyx(v,t),r2=dot(v,v);
        color=mix(vec3(.98,.18,.68),vec3(1.0,.96,1.0),clamp(silk*1.08,0.0,1.0));
        coverage=.26*exp(-r2*5.4)+silk+exp(-r2*375.0);
    } else if(layer<8.5){
        float fleck=1.0+.030*sin(a*9.0+t*.12)+.018*sin(a*17.0-t*.11);
        float core=exp(-r*r*25.0*fleck), halo=exp(-r*r*4.9);
        color=mix(vec3(1.0,.14,.53),vec3(1.0,.93,.96),smoothstep(.19,.77,halo));
        color=mix(color,vec3(1.0,.97,.63),smoothstep(.41,.85,core));
        coverage=.75*halo+core*1.32;
    } else if(layer<16.5){
        float goldR=.13+.81*smoothstep(0.0,5.7,age);
        float gold=(line(r-goldR,.012)+.55*line(p.x+.36*p.y,.008)+.52*line(p.y-.36*p.x,.008))
                 *band(age,-.6,7.1,1.5)*(1.0-smoothstep(.67,1.04,r));
        float trace=0.0;
        for(int j=0;j<4;j++){
            float f=float(j),u=clamp((age-3.0-f*1.05)/8.6,0.0,1.0),a0=f*1.92+u*.69;
            vec2 center=vec2(cos(a0),sin(a0))*(.22+.25*u);
            float radius=.03+.52*u;
            trace+=line(length(p-center)-radius,.013)*(1.0-smoothstep(.63,1.0,u))*smoothstep(0.0,.16,u);
        }
        color=mix(vec3(.93,.58,1.0),vec3(1.0,.88,.45),clamp(gold*1.8,0.0,1.0));
        coverage=gold+trace;
    } else if(layer<17.5){
        float tHit=max(0.0,Motion.z);
        float rays=calyx(p*1.24,t+tHit*2.0);
        float shock=line(r-(.075+.066*tHit),.016+.0016*tHit)*(1.0-smoothstep(2.0,11.0,tHit));
        color=mix(vec3(1.0,.18,.64),vec3(1.0,.98,.96),clamp(rays+shock,0.0,1.0));
        coverage=(rays+exp(-r*r*45.0))*(.45+.55*exp(-tHit*.28))+shock*.78;
    } else {
        float sweep=.08+1.0*smoothstep(19.0,37.5,age);
        coverage=line(r-sweep,.019)*(1.0-smoothstep(25.0,38.0,age))*.46;
        color=vec3(1.0,.65,.88);
    }
    if(Motion.z>=0.0 && Contact.z>0.0){
        float hit=Motion.z,d=length(p-Contact.xy);
        float wave=line(d-hit*.088,.022)*exp(-hit*.15)*Contact.z;
        color+=vec3(.75,.50,.66)*wave; coverage+=wave*.38;
    }
    if(Motion.y>=0.0){
        float loss=Motion.y;vec2 rel=p-Contact.xy;
        float dist=length(rel)+.023*sin(p.x*49.0+p.y*33.0);
        float rip=dist-loss*.142;
        float hot=line(rip,.038)*min(1.0,coverage*3.0);
        coverage*=smoothstep(-.025,.085,rip)*(1.0-smoothstep(4.0,13.0,loss));
        color+=vec3(.88,.62,.93)*hot;coverage+=hot*.7;
        float chips=0.0;
        for(int j=0;j<10;j++){
            float f=float(j),ang=f*2.39996+layer*.37;vec2 ray=vec2(cos(ang),sin(ang));
            vec2 q=rel-ray*(.055+loss*(.037+.025*hash(vec2(f,layer))))+vec2(0,.0016*loss*loss);
            float d=abs(dot(q,vec2(-ray.y,ray.x)))+.24*abs(dot(q,ray));
            chips+=1.0-smoothstep(.003,.011,d);
        }
        chips*=band(loss,0.0,13.0,2.6);color=mix(color,vec3(1.0,.84,1.0),min(1.0,chips));coverage=max(coverage,chips*.9);
    }
    float alpha=clamp(coverage*Motion.w,0.0,1.0);
    if(alpha<.003)discard;
    fragColor=vec4(color*alpha,alpha*transmit);
}
