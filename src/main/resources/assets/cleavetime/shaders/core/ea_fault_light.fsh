#version 150
uniform sampler2D Sampler0, Sampler1;
uniform mat4 ClipToWorld, Origins[8], Plans[8];
uniform int Count;
uniform float Strength;
in vec2 uv;
out vec4 result;

void main() {
    float depth=texelFetch(Sampler1,ivec2(gl_FragCoord.xy),0).r;
    if(depth>=.9999995) discard;
    vec4 p=ClipToWorld * vec4(uv*2.-1.,depth*2.-1.,1.);
    if(abs(p.w)<1.e-7) discard;
    vec3 surface=p.xyz/p.w;
    float shade=0., flash=0., ember=0., fissure=0.;
    for(int i=0;i<Count;i++) {
        vec4 o=Origins[i/4][i%4], spec=Plans[i/4][i%4];
        vec3 v=surface-o.xyz;
        float broad=max(spec.z,spec.w);
        if(abs(v.y)>broad*2.+13. || dot(v.xz,v.xz)>(broad*2.3+22.)*(broad*2.3+22.)) continue;
        float halfRun=length(spec.xy);
        vec2 dir=spec.xy/max(.01,halfRun);
        float across=dot(v.xz,vec2(-dir.y,dir.x)), along=dot(v.xz,dir);
        float radius=max(2.,across>0.?spec.w:spec.z);
        float over=max(0.,abs(along)-halfRun);
        float flank=abs(across)/radius, h=v.y/radius;
        float age=o.w-.24*clamp(along,-halfRun,halfRun);
        float column=exp(-over*over/(28.+.26*radius*radius));
        float shadow=(1.-smoothstep(.65,2.25,flank))*(1.-smoothstep(.6,2.1,abs(h)))
                     *smoothstep(-1.,2.5,age)*(1.-smoothstep(5.,20.,age));
        shade=max(shade,shadow*column);
        // A moving high-contrast line sweeps across grass, tree crowns and the exposed terraces.
        float front=.12+1.55*smoothstep(0.,10.5,age);
        float ring=exp(-6.7*abs(flank-front)-max(0.,abs(v.y)-1.5)/(.58*radius));
        float ignition=smoothstep(-.6,.85,age)*(1.-smoothstep(7.,18.,age));
        flash=max(flash,column*ignition*(.10+1.04*ring)*(1.-smoothstep(1.3,2.2,flank))
                        *(1.-smoothstep(.77,2.2,abs(h))));
        // Even a narrow first incision throws light onto the slope facing the caster. A branch
        // gets its own short-lived bounce when its actual section arrives.
        vec3 spread=vec3(over/(10.+.62*radius),across/(9.+.84*radius),v.y/(8.+.43*radius));
        float spill=exp(-dot(spread,spread));
        flash=max(flash,.38*spill*ignition);
        float wall=exp(-.86*abs(flank-.63)-max(v.y-.6,0.)/(.32*radius));
        float wake=(1.-smoothstep(.92,1.45,flank))*(1.-smoothstep(1.28,2.25,abs(h)));
        ember=max(ember,column*wall*wake*smoothstep(1.,7.,age)*(1.-smoothstep(23.,84.,age)));
        float low=smoothstep(.55,3.5,-v.y)*(1.-smoothstep(.97,1.23,flank));
        float floorLine=abs(abs(across)-radius*.26-1.2*sin(.37*along+.35*v.y));
        float bedding=abs(fract((-v.y-.32*across+.32*sin(.74*along))*.215)-.5)*4.65;
        float crack=max(exp(-2.1*floorLine),exp(-3.9*bedding)*smoothstep(.26,.72,flank)*.73);
        float flow=smoothstep(.29,.87,.5+.5*cos(.38*along-.44*age-.16*v.y));
        float cooling=smoothstep(.7,4.,age)*(1.-smoothstep(24.,74.,age));
        fissure=max(fissure,low*column*crack*(.32+.68*flow)*cooling);
    }
    float alpha=clamp(max(.86*fissure,max(.64*shade,max(.91*flash,.56*ember)))*Strength,0.,.93);
    if(alpha<.004) discard;
    vec3 raw=texture(Sampler0,uv).rgb;
    float luma=dot(raw,vec3(.30,.55,.15));
    vec3 shaded=raw*vec3(.41,.24,.28)+vec3(.04,.004,.01);
    vec3 glow=raw*vec3(.62,.29,.32)+vec3(.61,.043,.065)*(.47+.83*luma);
    vec3 fire=raw*vec3(.92,.49,.25)+vec3(1.,.50,.19)*(.38+.94*luma);
    vec3 col=mix(shaded,glow,clamp(ember*1.35,0.,1.));
    col=mix(col,fire,clamp(1.23*flash,0.,1.));
    col=mix(col,vec3(1.,.37,.078)+.30*raw,clamp(fissure*1.19,0.,1.));
    result=vec4(col,alpha);
}
