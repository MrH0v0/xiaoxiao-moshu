#version 150
uniform sampler2D WorldDepth;
uniform mat4 ClipToWorld;
uniform vec3 Lamp,Facing;
uniform vec2 Energy;
in vec2 screen;
out vec4 fragColor;
void main(){
    float z=texture(WorldDepth,screen*.5+.5).r;
    if(z>=.999995)discard;
    vec4 h=ClipToWorld*vec4(screen,2.0*z-1.0,1);
    vec3 pos=h.xyz/h.w, toLamp=Lamp-pos;
    float d2=dot(toLamp,toLamp);
    if(d2>78.0)discard;
    vec3 n=cross(dFdx(pos),dFdy(pos));
    n/=max(.000001,length(n)); if(dot(n,-pos)<0.0)n=-n;
    float lit=max(0.0,dot(n,normalize(toLamp)));
    float edge=pow(1.0-abs(dot(n,normalize(-pos))),2.1);
    float back=smoothstep(-2.0,.9,dot(toLamp,Facing));
    float strength=Energy.x*exp(-d2*.095)*(1.0-smoothstep(53.0,78.0,d2));
    vec3 color=mix(vec3(.31,.12,.91),vec3(1.0,.16,.56),back*.64+lit*.36);
    vec3 spill=color*(.09+.39*lit+.47*edge)*strength;
    spill+=vec3(1.0,.44,.63)*strength*Energy.y*(.20+.64*lit);
    fragColor=vec4(spill,0.0);
}
