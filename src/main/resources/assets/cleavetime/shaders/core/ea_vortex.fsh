#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 ClipToWorld;
uniform vec3 Origin, Axis, Across;
uniform vec4 Motion;
uniform vec2 Travel;
in vec2 uv;
out vec4 result;

vec2 bounds(vec3 eye, vec3 ray, vec3 lo, vec3 hi) {
    vec3 inv = mix(vec3(-1), vec3(1), greaterThanEqual(ray, vec3(0))) / max(abs(ray), vec3(.00001));
    vec3 a = (lo-eye)*inv, b = (hi-eye)*inv;
    vec3 near = min(a,b), far = max(a,b);
    return vec2(max(near.x,max(near.y,near.z)), min(far.x,min(far.y,far.z)));
}

float bell(float v) { return exp(-v*v); }

void main() {
    float age = Motion.x, front = Motion.y;
    float onset = max(.85,clamp((age-16.)/Travel.y,0.,Travel.x));
    float fade = 1.-smoothstep(Travel.x*Travel.y,Travel.x*Travel.y+4.5,age);
    if (front <= onset+.15 || fade < .01) discard;
    float depth = texelFetch(Sampler0,ivec2(gl_FragCoord.xy),0).r;
    vec4 scene = ClipToWorld*vec4(uv*2.-1.,depth*2.-1.,1);
    if (abs(scene.w)<.000001) discard;
    vec3 hit=scene.xyz/scene.w;
    float limit=length(hit);
    vec3 look=hit/max(limit,.0001), up=cross(Across,Axis);
    vec3 eye=vec3(dot(-Origin,Across),dot(-Origin,up),dot(-Origin,Axis));
    vec3 ray=vec3(dot(look,Across),dot(look,up),dot(look,Axis));
    float bound=min(12.5,.3+front*1.35);
    vec2 interval=bounds(eye,ray,vec3(-bound,-bound,onset),vec3(bound,bound,front));
    float start=max(.83,interval.x),end=min(interval.y,limit);
    if(end<=start) discard;

    const int steps=20;
    float opacity=0.;
    vec3 sum=vec3(0);
    for(int i=0;i<steps;i++) {
        float a=float(i)/float(steps), b=float(i+1)/float(steps);
        a=mix(a,a*a,.50); b=mix(b,b*b,.50);
        float dt=(end-start)*(b-a), t=start+(end-start)*(a+b)*.5;
        vec3 p=eye+t*ray;
        float d=p.z, since=age-d*Travel.y, travel=max(0.,d-1.25);
        float pulse=.78+.36*bell((since-2.6)/1.65)+.17*bell((since-7.7)/2.);
        float size=(.075+1.05*travel/(1.+.11*travel))*pulse
                 *(.70+.30*smoothstep(5.,23.,d))*(.035+.965*smoothstep(0.,min(5.1,.30*front+.35),front-d));
        float radial=length(p.xy), norm=radial/max(.015,size);
        if(norm<.30 || norm>1.41) continue;
        float weight=0., light=0.;
        for(int layer=0;layer<3;layer++) {
            float n=float(layer);
            float signedDir=layer==1 ? -1. : 1.;
            float r=(layer==0?1.:layer==1?.76:.46)*(1.+.15*sin(.41*d-.49*age+n)+.075*sin(.83*d-.57*age-n));
            float offset=norm/r-1.;
            if(abs(offset)>.52) continue;
            // Follow the same three finite sweeps as the visible wind lips in EaStorm.
            float sweep=layer==0?2.73:layer==1?-2.10:1.64;
            float wind=.37*sin(.17*age+.13*Motion.z)+.047*clamp(since,0.,16.);
            float angle=(layer==0?2.42:layer==1?-.48:1.28)+sweep*(d/(d+13.)-.38)
                   -signedDir*wind+.19*sin(.25*d-.36*age+n+Motion.z*.21);
            vec2 direction=vec2(cos(angle),sin(angle));
            vec2 q=p.xy/(size*r)-vec2(.13*sin(.19*d-.25*age+n),.085*cos(.23*d-.31*age));
            offset = length(q)-1.;
            if(dot(q,direction)<.56) continue;
            float flank=dot(q,vec2(-direction.y,direction.x))*signedDir;
            float fold=abs(offset-.22*flank);
            float angular=1.-smoothstep(.12,.41,abs(flank));
            float split=.61*sin(d*(.65+n*.09)-age*(.99+n*.14)+.37*Motion.z+n)
                       +.39*sin(d*.30-age*.39+n*2.3);
            float station=layer==0?6.2:layer==1?3.9:1.85;
            float packet=(.025+.975*smoothstep(-.22,.30,split))*bell((since-station)/(4.8-n*.75));
            float skin=(1.-smoothstep(.06,.27,fold))*angular*packet;
            weight+=skin;
            light+=skin*(1.-smoothstep(.015,.10,abs(offset+.035)))*(.5+.5*cos(9.*flank+.4*d-.8*age));
        }
        if(weight<.003) continue;
        float textureFlow=texture(Sampler1,vec2(.068*d-.17*age,norm*.26+p.y*.029)).g;
        float lived=smoothstep(.75,2.15,d)*(1.-smoothstep(9.,16.,since))*smoothstep(.8,2.6,t);
        lived*=1.-(.28+.72*smoothstep(1.45,5.55,since))*(1.-smoothstep(5.,23.,d));
        float alpha=1.-exp(-weight*(.21+.20*textureFlow)*dt/max(.50,.33*size)*lived*fade*Motion.w);
        vec3 ink=mix(vec3(.30,.021,.091),vec3(.91,.11,.15),clamp(.27+light+.30*textureFlow,0.,1.));
        sum+=(1.-opacity)*alpha*ink;
        opacity+=(1.-opacity)*alpha;
    }
    if(opacity<.006) discard;
    result=vec4(sum/opacity,min(opacity,.44));
}
