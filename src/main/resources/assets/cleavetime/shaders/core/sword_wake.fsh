#version 150
uniform sampler2D Sampler0;
in vec2 st;
in vec4 ink;
out vec4 fragColor;
// The same phase spans the bank's individual terrain samples. Short white
// flames run up through a longer, curling mantle and break into flying flecks.
vec4 bankFire(float u,float v,float t,bool dark){
    vec3 wind=texture(Sampler0,vec2(.19*u-.031*t,.55*v-.081*t)).rgb;
    float bend=v*v*(dark?.52:.16);
    float x=u-bend+.13*sin(3.6*u+.38*t+2.*v)+.58*(wind.g-.5)*v;
    vec3 flare=texture(Sampler0,vec2(.46*x,.32*v-.119*t)).rgb;
    vec3 sparks=texture(Sampler0,vec2(1.82*x+.23*wind.r,1.54*v-.294*t)).rgb;
    float rush=sin(19.*x+1.3*wind.b+1.27*v+.41*t);
    float dart=smoothstep(.07,.92,.54*flare.b+.32*rush+.24*sparks.g);
    float lip=.49+.28*(wind.r-.5)+.29*dart+.15*(flare.r-.5);
    float behind=lip-v, aa=clamp(.63*fwidth(behind),.012,.14);
    float body=smoothstep(-aa,aa,behind);
    float bleed=exp(-11.*abs(behind))*(.61+.39*flare.r);
    float cinder=smoothstep(.65,.78,sparks.r+.23*(flare.g-.44))
                *smoothstep(.66,.88,wind.b+.31*dart);
    float heat=smoothstep(-.01,.24,behind)*(.42+.58*dart);
    vec3 hot=dark?vec3(1.,.93,1.):vec3(1.,1.,.91);
    vec3 color;
    if(dark){
        float ribbon=sin(6.3*x+5.5*v+6.1*wind.b-.23*t);
        float inkCut=smoothstep(.36,.67,ribbon+.62*(flare.r-.52));
        float arc=1.-smoothstep(.04,.15,abs(ribbon+.23*(sparks.g-.5)));
        color=mix(vec3(.32,.01,.18),vec3(1.,.023,.096),smoothstep(-.07,.11,behind));
        color=mix(color,vec3(.056,.007,.089),inkCut*smoothstep(.05,.32,v)*.97);
        color=mix(color,hot,clamp(.99*smoothstep(.62,.92,heat)+arc*.65+1.4*cinder,0.,1.));
    }else{
        color=mix(vec3(1.,.46,.035),vec3(1.,.91,.052),smoothstep(-.045,.075,behind));
        color=mix(color,hot,smoothstep(.25,.78,heat+.17*flare.g+cinder));
    }
    // Nearly edge-on, several tongues fit inside a pixel. Fade those crests
    // into the backlight instead of drawing isolated full-white needles.
    float grazing=smoothstep(.07,.29,fwidth(u));
    float cover=max(body,max(bleed,cinder))*(1.-smoothstep(.91,1.,v));
    cover*=1.-.79*grazing*smoothstep(.22,.65,v);
    return vec4(color,cover);
}
// Melee. A hard advancing bevel peels off into long, broken streamers.
// The outer lip stays continuous while the tail shreds along its flow.
vec4 edgeFlow(vec2 p,float t,bool dark) {
    float x=p.x, y=p.y;
    vec3 warp=texture(Sampler0,vec2(x*.71-t*.24,y*.19-t*.41)).rgb-.5;
    float sweep=x+(.026*sin(x*16.+t*4.)+.13*warp.g)*(1.-y);
    vec3 fiber=texture(Sampler0,vec2(sweep*2.16,y*.37-t*.89)).rgb;
    vec3 grit=texture(Sampler0,vec2(sweep*5.89,y*1.58-t*1.89)+warp.rg*.24).rgb;
    float rough=warp.r*.26+(fiber.g-.5)*.59+(grit.r-.5)*.21;
    float front=.878+.006*warp.b+.005*(fiber.b-.5);
    float d=front-y;
    float aa=clamp(fwidth(d),.006,.062);
    float strand=sin(sweep*107.+fiber.b*5.+y*1.8-t*3.);
    float tail=y-.245-rough-(.43+.12*strand)*smoothstep(.42,1.,t);
    float body=smoothstep(-aa,aa,d)*smoothstep(-.024,.018,tail);
    float torn=smoothstep(.54,.72,fiber.b+.17*grit.g+.15*strand)
                 *smoothstep(.024,.115,y)*smoothstep(.03,.11,d);
    float border=smoothstep(-.125,-.055,d)*smoothstep(-.19,.006,tail);
    float core=1.-smoothstep(.008,.022+aa,abs(d-.014));
    float band=exp(-12.*abs(d-.025));
    float inkCut=smoothstep(.24,.38,d)*smoothstep(.58,.79,.68*fiber.r+.33*grit.g+.16*strand);
    float fine=1.-smoothstep(.003,.012+aa,abs(d-.15-.11*warp.r-.044*grit.b));
    vec3 tint;
    if(dark){
        vec3 shell=mix(vec3(.036,.002,.078),vec3(.25,.004,.15),.24+fiber.b*.58);
        vec3 face=mix(vec3(.62,.002,.078),vec3(1.,.015,.082),clamp(.77+.36*warp.b-d*.82+band,0.,1.));
        tint=mix(shell,face,body*(1.-inkCut));
        tint+=vec3(.30,.005,.09)*band+vec3(.41,.16,.44)*fine*body;
        tint=mix(tint,vec3(1.,.78,.70),.93*core);
    }else{
        vec3 surf=mix(vec3(.025,.32,.57),vec3(.31,.86,1.),fiber.b);
        tint=mix(surf,vec3(1.,.66,.095),body*(.32+.68*smoothstep(.05,.43,y+rough)));
        tint=mix(tint,vec3(1.,1.,.89),clamp(core+band*.72+fine*.69,0.,1.));
    }
    float cover=max(body,max(border*(dark?.91:.42),torn*.92))*smoothstep(.0,.065,y);
    // Gaps race up the fibres as the wave sheds its trailing edge.
    float broken=.55*fiber.r+.22*grit.b+.17*strand+.14*warp.g;
    float curl=smoothstep(.08,.59,d)*smoothstep(.10,.53,t);
    cover*=1.-smoothstep(.41,.59,broken)*curl;
    cover*=1.-smoothstep(.51,.96,t)*smoothstep(.22,.47,broken+.36*d);
    cover*=1.-smoothstep(.89,.97,y);
    return vec4(tint,cover);
}
void main() {
    if(ink.b>.36 && ink.b<.39){
        vec4 edge=edgeFlow(st,ink.g,ink.r>.5);
        fragColor=vec4(edge.rgb,edge.a*ink.a);
        return;
    }
    if(ink.b<.05){
        vec4 fire=bankFire(st.x,ink.g,st.y,ink.r>.5);
        fragColor=vec4(fire.rgb,fire.a*ink.a);
        return;
    }
    float u=st.x,v=st.y,t=ink.g*46.;
    if(ink.b>.05 && ink.b<.14){
        // The cut has stopped widening; bright tongues of runoff converge on the crater.
        // Two advected noise bands tear the light into unequal, tapered strokes.
        vec3 n=texture(Sampler0,vec2(.091*u,.54*v)).rgb;
        vec3 q=texture(Sampler0,vec2(.231*u,.92*v)+.19*n.gb).rgb;
        float side=2.*v-1.;
        float bend=side+.22*sin(.93*u+2.*n.g)+.58*(n.b-.5);
        float streak=bend*(ink.r>.5?8.:6.)+5.3*(n.r-.5)+2.1*(q.r-.5);
        float rough=.47*n.g+.53*q.b;
        float tear=smoothstep(.29,.68,rough+.13*cos(u*2.+bend*3.));
        float fringe=1.-smoothstep(.54,.998,abs(side));
        float heat=exp(-1.1*abs(bend))*(.24+.71*tear);
        float f=abs(sin(streak)), aa=max(.045,fwidth(streak));
        float rim=(1.-smoothstep(.09,.18+aa,f))*(.17+.83*tear)/(1.+aa);
        float glow=.65*heat+.80*rim;
        vec3 base=ink.r>.5?vec3(.28,.006,.081):vec3(1.,.36,.038);
        vec3 face=ink.r>.5?vec3(.97,.046,.243):vec3(1.,.83,.25);
        vec3 hot=ink.r>.5?vec3(1.,.74,.94):vec3(1.,.99,.80);
        fragColor=vec4(mix(mix(base,face,tear),hot,clamp(rim*1.37,0.,1.)),
                       ink.a*fringe*clamp(glow,0.,1.));
        return;
    }
    vec2 uv=vec2(u*.29-v*(.22+v*.27)-t*.038,v*.56-t*.055);
    vec3 coarse=texture(Sampler0,uv).rgb;
    vec3 fine=texture(Sampler0,vec2(u*.92-.77*v,v*.81-t*.084)+coarse.gb*.25).rgb;
    if(ink.b>.75){
        float phase=ink.g;
        float edge=.76+.19*(coarse.r-.5)+.052*sin(8.*u-5.*phase+4.*coarse.g);
        float aa=max(.018,.92*fwidth(v));
        float rim=1.-smoothstep(.035,.120+aa,abs(v-edge));
        float roll=smoothstep(.09,edge,v)*(1.-smoothstep(edge,edge+.105+aa,v));
        float tear=smoothstep(.12,.61,.62*coarse.b+.38*fine.g+.21*(1.-phase));
        float wake=exp(-8.*abs(v-edge+.24))*smoothstep(.21,.68,fine.b)*roll;
        float opacity=ink.a*(roll*(.62+.54*coarse.g)+.91*rim+.39*wake)*(.35+.65*tear);
        if(opacity<.01)discard;
        vec3 body=ink.r>.5?vec3(.72,.16,.48):vec3(1.,.60,.16);
        vec3 hot=ink.r>.5?vec3(1.,.88,.99):vec3(1.,.97,.72);
        fragColor=vec4(mix(body,hot,clamp(.73*roll+.57*rim+.26*wake,0.,1.)),min(1.,opacity));
        return;
    }
    if(ink.b>.14 && ink.b<.37){
        // u follows the sword from guard to tip. v is the age of this particular pose.
        // Each strand tears away at a different age; the gaps reveal the scene through the stroke.
        vec3 grain=texture(Sampler0,vec2(2.8*u-.19*ink.g,.39*v+u*.18)).rgb;
        float curl=.10*sin(11.*u-2.*ink.g)+.13*(grain.g-.5);
        float phase=19.*v+10.*u*u-5.6*u+curl*11.+2.*grain.r;
        float ridge=.5+.5*cos(phase);
        float lifetime=.15+.46*grain.r+.22*ridge;
        float edge=exp(-8.5*v)*smoothstep(.015,.18,u);
        float streak=smoothstep(.61,.89,ridge)*smoothstep(.25,.69,grain.b+.19*sin(19.*u-4.*v));
        float pressure=smoothstep(.40,.92,ink.g);
        float fold=.14+.64*u+.10*sin(6.*u+grain.r*2.1);
        float belly=smoothstep(.016,.090,fold-v)*smoothstep(.11,.40,u)*
                    (1.-smoothstep(.55,.91,u))*(.56+.44*grain.g);
        float paint=(1.-smoothstep(lifetime*.46,lifetime,v))*(.08+.90*streak)+pressure*belly;
        float ends=smoothstep(0.,.12,u)*(1.-smoothstep(.80+.11*grain.g,1.,u));
        float coverage=ink.a*ends*min(1.,edge+.76*paint);
        if(coverage<.016)discard;
        vec3 base=ink.r>.5?vec3(.15,.012,.18):vec3(.98,.42,.035);
        vec3 flare=ink.r>.5?vec3(1.,.06,.25):vec3(1.,.81,.20);
        vec3 hot=ink.r>.5?vec3(1.,.88,.98):vec3(1.,.986,.73);
        float lip=pressure*exp(-27.*abs(fold-v))*smoothstep(.12,.49,u);
        vec3 face=mix(base,flare,clamp(streak+.55*belly,0.,1.));
        fragColor=vec4(mix(face,hot,clamp(.89*edge+.59*streak*(1.-v)+lip,0.,1.)),coverage);
        return;
    }
    if(ink.b>.63){
        float refraction=sin(9.4*u+v*3.8+3.7*coarse.g-t*.28);
        float reflected=smoothstep(.46,.90,.53*fine.r+.36*coarse.b+.23*refraction);
        float strands=exp(-8.*abs(refraction+.44*fine.b))*smoothstep(.20,.86,v);
        float weight=ink.a*smoothstep(.015,.49,v)*(.21+.38*coarse.r+.30*strands);
        vec3 cool=ink.r>.5?vec3(.23,.16,.32):vec3(.16,.35,.38);
        vec3 bounce=ink.r>.5?vec3(.84,.30,.52):vec3(.83,.79,.46);
        fragColor=vec4(mix(cool,bounce,clamp(.78*reflected+.39*strands,0.,1.)),weight);
        return;
    }
    if(ink.b>.37){
        // Reflecting water stays visible through the spray. Foam collects on the moving crest.
        float crest=.67+.21*coarse.r+.075*sin(5.4*u+5.6*fine.b-4.*ink.g);
        float aa=max(.012,fwidth(v));
        float distance=crest-v;
        float lip=1.-smoothstep(.025,.10+aa,abs(distance));
        float broken=smoothstep(.29,.71,.52*coarse.g+.48*fine.b+.10*sin(u*3.2));
        float scallop=exp(-max(0.,distance)*5.)*smoothstep(-.04,.08,distance)*broken;
        float spray=lip*(.27+.73*broken)+.55*scallop;
        float body=smoothstep(.04,.42,v)*smoothstep(-.01,.20,distance)*(.11+.17*fine.r);
        float coverage=ink.a*clamp(body+spray,0.,1.);
        if(coverage<.014)discard;
        fragColor=vec4(mix(vec3(.29,.49,.57),vec3(.94,1.,.96),clamp(spray,0.,1.)),coverage);
        return;
    }
    discard;
}
