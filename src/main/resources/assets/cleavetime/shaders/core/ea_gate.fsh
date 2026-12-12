#version 150
in vec2 flow;
in vec4 pigment;
in vec3 fromEye;
out vec4 result;

void main() {
    vec3 n=normalize(pigment.rgb*2.-1.);
    vec3 eye=normalize(-fromEye);
    float face=clamp(dot(n,eye),0.,1.);
    if(flow.y>1.5) {
        // The dark inner well silhouettes the grip while the moving lip catches the light.
        float t=flow.x*.025;
        vec3 p=n*3.8+vec3(.13*t,-.23*t,.31*t);
        vec3 fold=p+.64*sin(p.yzx*1.6+.55*cos(p.zxy*2.3));
        float grain=.50+.21*sin(fold.x*3.1+sin(fold.y*4.7))+.18*cos(fold.z*3.7-fold.y)+.10*sin(7.1*fold.x+fold.z);
        float radial=abs(dot(n,eye));
        float lit=clamp(.22+.72*(1.-radial*radial)+.18*n.y+.46*(grain-.5),0.,1.);
        vec3 fire=mix(vec3(.31,.048,.018),vec3(1.,.75,.22),smoothstep(.16,.58,lit));
        fire=mix(fire,vec3(1.,.982,.80),smoothstep(.47,.94,lit));
        fire+=vec3(.7,.59,.32)*exp(-59.*abs(radial-.80+.067*grain));
        result=vec4(fire,.78+.19*smoothstep(.25,.80,lit));return;
    }
    if(flow.y>.5) {
        result=vec4(1.,.54,.11,.11*smoothstep(.03,.75,face)); return;
    }
    vec3 lamp=normalize(vec3(-.46,.77,-.42));
    vec3 halfVec=normalize(eye+lamp);
    float gloss=max(0.,dot(n,halfVec));
    float t=flow.x*.028;
    // Wide gold caustics turn through the glass. The front remains transmissive at the grip.
    vec3 p=n+.19*sin(n.zxy*3.7+vec3(.21*t,-t,.36*t));
    float fold=sin(4.1*p.y+2.9*p.x+2.1*sin(2.7*p.z+.48*t));
    float second=sin(3.8*p.z-2.1*p.x+.7*t+1.3*fold);
    float edge=1.-smoothstep(.06,.52,face);
    float thread=(1.-smoothstep(.008,.095,abs(fold+.19)))*smoothstep(-.65,.38,second);
    float reflection=smoothstep(.62,.91,gloss);
    float crescent=smoothstep(.13,.83,.46+.41*n.y-.33*n.x+.19*second);
    float band=1.-smoothstep(.028,.17,abs(face-.37-.035*fold));
    float white=clamp(.78*reflection+.56*pow(gloss,46.)+.62*band*crescent+.30*thread,0.,1.);
    vec3 amber=mix(vec3(.96,.32,.035),vec3(1.,.77,.23),.32+.55*crescent+.12*fold);
    vec3 color=mix(amber,vec3(1.,.98,.82),white);
    float opacity=.09+.67*edge+.33*reflection+.18*band*crescent+.14*thread;
    result=vec4(color,min(.95,opacity));
}
