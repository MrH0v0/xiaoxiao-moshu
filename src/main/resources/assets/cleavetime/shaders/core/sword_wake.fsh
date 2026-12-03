#version 150
uniform sampler2D Sampler0;
in vec2 st;
in vec4 ink;
out vec4 fragColor;
void main() {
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
    float cut=u*.91+.67*sin(u*.61-t*.10)+1.85*coarse.g;
    float lash=sin(4.65*cut-2.40*v-2.9*v*v+t*.24+1.7*(fine.g-.48));
    float shoulder=.19+.31*coarse.r+.22*fine.g+.25*smoothstep(-.59,.82,lash);
    float spray=clamp(shoulder+.13*sin(1.93*cut+t*.16),.14,.96);
    float body=1.-smoothstep(spray-.16,spray+.03,v);
    float root=exp(-v*7.5)*smoothstep(.18,.65,coarse.g+.15*lash);
    float line=1.-smoothstep(.012,.066,abs(v-spray+.064));
    float fold=smoothstep(-.28,.51,lash+1.9*(fine.b-.49));
    float gaps=smoothstep(.18,.54,.62*coarse.b+.38*fine.r+.34*root);
    vec3 tint;
    if(ink.r<.5) {
        tint=mix(vec3(.91,.36,.025),vec3(1.,.78,.11),fold);
        tint=mix(tint,vec3(1.,.99,.74),clamp(root+.85*line+.35*fold,0.,1.));
    } else {
        tint=mix(vec3(.075,.013,.12),vec3(.89,.04,.21),fold);
        tint=mix(tint,vec3(1.,.63,.84),clamp(root*.73+line*.8,0.,1.));
    }
    float fleck=smoothstep(.65,.83,fine.g)*exp(-20.*abs(v-spray-.085))*smoothstep(.25,.80,lash);
    float coverage=(body*gaps+fleck*.74)*ink.a;
    if(coverage<.012)discard;
    fragColor=vec4(tint,min(1.,coverage));
}
