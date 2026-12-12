#version 150
uniform sampler2D Sampler0,Sampler1;
uniform vec2 Viewport;
uniform vec3 Emitter,Flash;
in vec2 uv;
out vec4 fragColor;

float sq(float x){return x*x;}
float gate(float a,float b,float t){return 1.-smoothstep(a,b,t);}
vec2 axes(vec2 p,float angle){
    vec2 e=vec2(cos(angle),sin(angle));
    return vec2(dot(p,e),dot(p,vec2(-e.y,e.x)));
}
void over(inout vec4 dst,vec3 hue,float cover){
    float a=clamp(cover,0.,1.);
    dst=vec4(hue*a+dst.rgb*(1.-a),a+dst.a*(1.-a));
}
float visibleAt(vec2 offset,float bias){
    float z=texture(Sampler0,Emitter.xy+offset/Viewport).r;
    return smoothstep(Emitter.z-bias*1.7,Emitter.z-bias*.70,z);
}
void main(){
    float t=Flash.x, dist=Flash.z;
    float scale=clamp(61./max(1.,dist),.49,1.07);
    vec2 p=(uv-Emitter.xy)*vec2(Viewport.x/Viewport.y,1.)/scale;
    float pix=1./(Viewport.y*scale);
    float reach=length(p);
    if(reach>1.26){fragColor=vec4(0.);return;}
    float bias=max(.000006,.072/(dist*dist));
    float sight=.4*visibleAt(vec2(0.),bias)+.15*(visibleAt(vec2(-1.6,0),bias)
            +visibleAt(vec2(1.6,0),bias)+visibleAt(vec2(0,-1.6),bias)+visibleAt(vec2(0,1.6),bias));
    if(sight<.002){fragColor=vec4(0.);return;}
    float wash=smoothstep(-.20,-.031,t)*gate(.63,1.53,t);
    float pre=smoothstep(-.20,-.082,t)*gate(-.010,.038,t);
    float opening=smoothstep(.003,.029,t)*gate(.085,.119,t);
    float needle=smoothstep(.112,.147,t)*gate(.245,.327,t);
    float vapor=smoothstep(.20,.39,t)*gate(.83,1.54,t);
    vec4 col=vec4(0.);
    float diffusion=exp(-sq(p.x/.351)-sq(p.y/.235));
    over(col,vec3(.78,.012,.22),wash*diffusion*.76);
    over(col,vec3(.39,.055,.46),vapor*.31*exp(-sq(p.x/.66)-sq(p.y/.18)));
    float horizon=exp(-abs(p.y)/(.0021+.0032*exp(-sq(p.x/.16))))*exp(-sq(p.x/.65));
    over(col,vec3(.97,.22,.52),horizon*(.28*wash+.30*vapor));
    if(pre>.001){
        float seed=exp(-sq(reach/.064));
        float glint=exp(-abs(p.x)/(.0009+.0014*seed)-sq(p.y/.074))
                   +exp(-abs(p.y)/(.0012+.0014*seed)-sq(p.x/.058));
        over(col,vec3(.88,.026,.42),pre*seed*.65);
        over(col,vec3(1.,.85,.97),pre*(.79*glint+exp(-sq(reach/.008))));
    }

    // A single ink silhouette with concave sides and a broad white bevel at the waist.
    // The four asymmetrical points terminate gradually in the surrounding crimson exposure.
    if(opening>.001){
        float size=.82+.18*smoothstep(.009,.054,t);
        vec2 h=axes(p/size,.82);
        bool major=abs(h.x)>abs(h.y);
        float along=major?abs(h.x):abs(h.y), side=major?abs(h.y):abs(h.x);
        float len=major?(h.x>0.?.52:.46):(h.y>0.?.377:.413);
        float x=clamp(along/len,0.,1.);
        float width=.113*pow(1.-x,1.28)/(1.+13.2*along);
        float aa=max(pix,.63*fwidth(side-width));
        float cap=gate(len-aa,len+aa,along);
        float outline=gate(width-aa,width+aa,side)*cap;
        float blackWidth=width*(.54+.19*x);
        float ink=gate(blackWidth-aa,blackWidth+aa,side)*gate(len*.93,len*.957,along);
        float blur=.017+.067*(1.-x)*(1.-x);
        float fringe=exp(-sq(max(0.,side-width)/blur))*gate(len*.86,len+.026,along);
        over(col,vec3(.98,.012,.113),fringe*opening*.88);
        over(col,vec3(1.,.961,.949),outline*opening);
        over(col,vec3(.043,.006,.030),ink*opening);
        over(col,vec3(1.,.99,.98),gate(.0047,.0075,reach)*opening);
    }
    // Four separate, double-tapered slivers fly past the compact flash. The central hole stays open.
    if(needle>.001){
        float flight=smoothstep(.114,.325,t);
        vec2 h=axes(p,.252);
        bool major=abs(h.x)>abs(h.y);
        float along=major?abs(h.x):abs(h.y), side=major?abs(h.y):abs(h.x);
        float len=major?(h.x>0.?.90:.80):(h.y>0.?.56:.52);
        float gap=(major?.060:.051)+.194*flight;
        float x=clamp((along-gap)/len,0.,1.);
        float body=pow(max(0.,sin(3.14159265*x)),.85)*(1.-.45*x);
        float width=(major?.0252:.0169)*body;
        float aa=max(.62*pix,.61*fwidth(side-width));
        float ends=smoothstep(gap,gap+.011,along)*gate(gap+len-.015,gap+len,along);
        float shape=gate(width-aa,width+aa,side)*ends;
        float ink=gate(width*.50-aa,width*.50+aa,side)*ends*smoothstep(.014,.15,x)*gate(.78,.97,x);
        float mist=exp(-sq(side/(.006+.046*body)))*pow(body,.65)*ends;
        over(col,vec3(.98,.022,.13),mist*.96*needle);
        over(col,vec3(1.,.942,.961),shape*needle);
        over(col,vec3(.064,.005,.032),ink*needle);
        float rr=.043+.033*flight;
        float ring=exp(-sq((reach-rr)/max(.00185,1.28*pix)));
        over(col,vec3(1.,.85,.94),ring*needle*.94);
        vec2 q=abs(h);float star=max(q.x,q.y),crossed=min(q.x,q.y);
        float w=.009*pow(max(0.,1.-star/rr),2.);
        over(col,vec3(1.,.91,.98),gate(w-pix,w+pix,crossed)*gate(.88*rr,rr,star)*needle);
    }
    if(vapor>.001){
        // Pick up the small centre circle as the needles fly away. The
        // pressure front runs ahead of the much slower smoke at the source.
        float age=clamp((t-.24)/.94,0.,1.);
        vec2 n=texture(Sampler1,p*2.1+vec2(-.08*t,.11*t)).gb;
        vec2 warped=p+(.5-n)*.054;
        float clouds=texture(Sampler1,warped*5.7+n*.71+vec2(.04*t,-.16*t)).r;
        float r=length(warped);
        float shell=.077+.324*age*(2.-age);
        float delta=length(p)+.012*(n.g-.5)-shell;
        float rim=exp(-sq(delta/(.018+.027*age)))*(.74+.26*n.y);
        float fringe=exp(-sq(delta/(.038+.077*age)));
        float decay=vapor*gate(.66,1.15,t);
        float knots=smoothstep(.40,.68,clouds+.25*n.x)*exp(-sq((r-.047)/.061));
        over(col,vec3(.16,.013,.32),decay*.32*gate(.55*shell,shell,r));
        over(col,vec3(.78,.008,.20),fringe*decay*.27);
        over(col,vec3(.97,.04,.27),rim*decay*.61);
        over(col,mix(vec3(.58,.017,.30),vec3(.70,.13,.86),n.x),vapor*knots*.90);
        over(col,vec3(.96,.060,.38),vapor*exp(-sq(r/.037))*.89);
    }
    fragColor=col*(sight*Flash.y);
}
