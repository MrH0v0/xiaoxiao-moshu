#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float Strength;
in vec2 texCoord;
out vec4 fragColor;

float luminance(vec3 color) {
    return dot(color, vec3(0.2126, 0.7152, 0.0722));
}

uniform float SkyTime;
uniform float CutAX;
uniform float CutAY;
uniform float CutBX;
uniform float CutBY;

float seed(float i) { return fract(sin(i*43.17+6.38)*4173.37); }
vec3 sampleSky(vec2 uv) { return texture(DiffuseSampler,clamp(uv,vec2(.001),vec2(.999))).rgb; }

// Tapered, irregular speed strokes in polar sectors. A stable seed keeps
// each splinter moving outwards instead of flickering between frames.
float splinters(vec2 p,float travel,float count) {
    float r=length(p);
    float a=(atan(p.y,p.x+0.00001)/6.283185+.5)*count;
    float id=floor(a);
    float s=seed(id);
    float tail=.045+s*s*.32+travel*(.28+.6*seed(id+71.));
    float t=(r-tail)/(.06+.42*seed(id+19.));
    float w=max(0.,1.-abs(2.*t-1.))*(.04+.24*s);
    float dist=abs(fract(a)-(.31+.38*seed(id+31.)));
    return (1.-smoothstep(w,w+.025,dist))*step(0.,t)*step(t,1.);
}

vec3 rupture(vec3 original) {
    vec2 aspect=vec2(OutSize.x/OutSize.y,1.);
    vec2 a=vec2(CutAX,CutAY), b=vec2(CutBX,CutBY);
    vec2 span=(b-a)*aspect;
    if(length(span)<.0001)return original;
    vec2 dir=normalize(span), n=vec2(-dir.y,dir.x);
    vec2 center=(a+b)*.5, q=(texCoord-center)*aspect;
    vec2 p=vec2(dot(q,dir),dot(q,n));
    float t=SkyTime;
    float hit=max(0.,t-.060);
    float kick=exp(-hit*10.);
    float tail=1.-smoothstep(.20,.50,t);
    float r=length(p);
    float radius=.05+1.1*(1.-exp(-hit*6.));
    float wave=r-radius;
    float pressure=exp(-abs(wave)*26.);
    float split=sign(p.y)*kick;
    vec2 shift=(dir*.036+n*.009)*split + q*(.19*kick+.10*pressure*sign(wave));
    vec2 uv=texCoord-shift/aspect*Strength;
    vec2 chroma=(dir*split*.005+q*.014*pressure)/aspect*Strength;
    vec3 col=vec3(sampleSky(uv+chroma).r,sampleSky(uv).g,sampleSky(uv-chroma).b);
    vec3 gold=vec3(1.,.46,.065), blue=vec3(.065,.64,1.);
    vec3 light=p.y>0.?blue:gold;
    float x=p.x/max(.32,length(span)*.60);
    float taper=max(0.,1.-abs(x)*.56);
    float y=abs(p.y);
    float streak=splinters(p,hit*2.4,128.);
    float shards=splinters(p*vec2(.73,1.35),hit*3.,49.);
    if(t<.060) {
        // A single negative exposure. The point runs from heel to tip.
        float head=mix(-.72,1.55,smoothstep(0.,.053,t));
        float trail=1.-smoothstep(head,head+.04,x);
        col=vec3(.012,.016,.045)+vec3(.12,.16,.22)*(1.-luminance(col));
        col+=vec3(.52,.65,.86)*streak*.45;
        col+=trail*taper*(light*exp(-y*95.)+vec3(2.)*exp(-y*370.));
        col+=vec3(1.8)*exp(-abs(x-head)*65.-y*14.);
    } else {
        col*=1.-tail*(.26+.32*smoothstep(.18,.65,r));
        col+=light*(pressure*.30+exp(-abs(wave)*220.)*.66)*tail;
        col+=mix(light,vec3(1.),.52)*(streak*.75+shards)*tail;
        // White-hot lips enclose a dark tear. They collapse onto the real cut.
        float width=.024*taper*taper*kick;
        float edge=abs(y-width);
        col=mix(col,vec3(.018,.008,.05),smoothstep(0.,.003,width-y)*tail);
        col+=taper*tail*(light*1.45*exp(-edge*51.)+vec3(2.)*exp(-edge*310.));
        col+=vec3(1.,.93,.76)*exp(-hit*25.)*(.22+1.6*exp(-r*9.));
    }
    return mix(original,col,Strength*(1.-smoothstep(.39,.52,t)));
}

void main() {
    if(SkyTime>=0.) {
        fragColor=vec4(rupture(texture(DiffuseSampler,texCoord).rgb),1.);
        return;
    }
    vec3 scene = texture(DiffuseSampler, texCoord).rgb;
    vec2 d = vec2(max(2.0, OutSize.y * 0.008)) / OutSize;
    // Group stone texels into masses while retaining the silhouette of the cut and timber.
    vec3 mass = scene * 0.28;
    mass += 0.12 * (texture(DiffuseSampler, texCoord + vec2(d.x, 0)).rgb
                  + texture(DiffuseSampler, texCoord - vec2(d.x, 0)).rgb
                  + texture(DiffuseSampler, texCoord + vec2(0, d.y)).rgb
                  + texture(DiffuseSampler, texCoord - vec2(0, d.y)).rgb);
    mass += 0.06 * (texture(DiffuseSampler, texCoord + d).rgb
                  + texture(DiffuseSampler, texCoord - d).rgb
                  + texture(DiffuseSampler, texCoord + vec2(d.x, -d.y)).rgb
                  + texture(DiffuseSampler, texCoord + vec2(-d.x, d.y)).rgb);
    float tone = luminance(mass) - 0.28 * max(mass.g - mass.r, 0.0);
    float ink = mix(0.06, 0.39, smoothstep(0.22, 0.47, tone));
    ink = mix(ink, 0.77, smoothstep(0.59, 0.70, tone));
    float sky = smoothstep(0.065, 0.22, scene.b - scene.r)
              * smoothstep(0.025, 0.13, scene.b - scene.g);
    ink = mix(ink, 0.82, sky);
    // Preserve the white edge and dark backing at the exact pixels occupied by the world blade.
    ink = mix(ink, 0.018, 1.0 - smoothstep(0.08, 0.18, luminance(scene)));
    ink = mix(ink, 1.0, smoothstep(0.78, 0.94, min(scene.r, min(scene.g, scene.b))));
    fragColor = vec4(mix(scene, vec3(ink), Strength), 1.0);
}
