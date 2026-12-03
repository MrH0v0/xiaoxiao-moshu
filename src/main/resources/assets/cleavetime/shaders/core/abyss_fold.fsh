#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 WorldToClip;
uniform mat4 ClipToWorld;
uniform float Lanes[192];
uniform float Travel[16];
uniform int LaneCount;
uniform float Clock;
uniform float Bend;
uniform vec2 Pixel;
in vec2 uv;
out vec4 fragColor;

vec2 projectUV(vec3 p) {
    vec4 h = WorldToClip * vec4(p, 1.0);
    return h.xy / max(h.w, 0.03) * 0.5 + 0.5;
}

vec3 surfaceAt(vec2 at, float depth) {
    vec4 h = ClipToWorld * vec4(at*2.0-1.0, depth*2.0-1.0, 1.0);
    return h.xyz/h.w;
}

float outsideCaster(vec3 p, vec4 body) {
    if (body.w <= 0.0) return 1.0;
    vec3 d = abs(p-body.xyz);
    return smoothstep(.0,.10,max(length(d.xz)-.60, d.y-body.w-.05));
}

void main() {
    float depth = texture(Sampler1, uv).r;
    vec3 surface = surfaceAt(uv, depth);
    vec3 normal = cross(dFdx(surface),dFdy(surface));
    float up = abs(normal.y)/max(length(normal),1e-8);
    vec3 ray = normalize(surface);
    float visible = length(surface);
    float best = 0.0, edge = 0.0, fold = 0.0, phase = 0.0;
    vec2 offset = vec2(0.0);
    float expected = visible, stone = 0.0;
    float bendMask = 1.0;
    vec4 caster = vec4(0.0);
    for (int i = 0; i < LaneCount; ++i) {
        int j = i * 12;
        vec3 a = vec3(Lanes[j], Lanes[j+1], Lanes[j+2]);
        vec3 b = vec3(Lanes[j+4], Lanes[j+5], Lanes[j+6]);
        vec3 run = b-a;
        float len = length(run);
        if (len < 0.1) continue;
        vec3 axis = run / len;
        float shortLane = mod(Lanes[j+7],2.0);
        bool floorOnly = Lanes[j+7] >= 2.0;
        // The closest point on the viewing ray draws the glass edges even across open air.
        float ar = dot(axis, ray);
        float along = clamp((ar * dot(a,ray) - dot(a,axis)) / max(1.0-ar*ar, 0.0001), 0.0,len);
        vec3 center = a + along*axis;
        float nearEye = dot(center,ray);
        float t = clamp(along/len, 0.0, 1.0);
        float envelope = sin(t*3.141593);
        float radius = 0.16 + 1.18 * pow(max(envelope,0.0),0.72);
        float radial = length(center - ray*nearEye);
        float lip = 0.0;
        if (nearEye > 0.18 && nearEye < visible+0.04) {
            float d = abs(radial-radius);
            lip = mix(.27,.72,shortLane)*exp(-d*32.0) + .14*exp(-abs(radial-radius*(.72+.12*t))*38.0);
            lip *= smoothstep(0.0,.17,envelope);
        }
        // Broken transverse creases give a head-on caster a measure of the folded distance.
        // They share the world's depth, so a nearer mine wall cuts each crease off.
        if (abs(ar) > .38) {
            vec3 basis = abs(axis.y) < .93 ? vec3(0,1,0) : vec3(1,0,0);
            vec3 side = normalize(cross(axis,basis)), up = cross(side,axis);
            for (int k = 1; k <= 4; ++k) {
                float f = shortLane>.5 ? float(k)*.20 : fract(float(k)*.25+Travel[i]/len);
                vec3 knot = a + run*f;
                float z = dot(knot,axis)/ar;
                if (z <= .3 || z > visible+.035) continue;
                vec3 d = ray*z-knot;
                vec2 v = vec2(dot(d,side)*.80, dot(d,up)*1.10);
                float r = max(max(abs(v.x),abs(v.y)),(abs(v.x)+abs(v.y))*.72);
                float corners = smoothstep(.24,.67,abs(v.x))*smoothstep(.13,.55,abs(v.y));
                float glint = (.43+.16*cos(f*7.0-Clock*.045))*smoothstep(.015,.16,f)*(1.-smoothstep(.85,1.,f));
                lip = max(lip,exp(-abs(r-.99)*44.0)*corners*glint);
            }
        }
        // Reproject the actual visible stone, sleepers and firelight. Foreground walls
        // outside this finite section preserve their own pixels and occlude the facets.
        float u = dot(surface-a,axis)/len;
        vec3 stoneAxis = a + axis*(u*len);
        float onStone = (depth < .99999 ? 1.0 : 0.0)
            * (1.0-smoothstep(1.45,2.8,length(surface-stoneAxis)))
            * smoothstep(-.06,.10,u)*(1.0-smoothstep(.90,1.06,u));
        if (floorOnly) onStone *= smoothstep(.46,.75,up)*(1.0-smoothstep(-.50,-.20,surface.y-stoneAxis.y));
        float strength = Lanes[j+3];
        vec4 body = vec4(Lanes[j+8], Lanes[j+9], Lanes[j+10], Lanes[j+11]);
        float clear = outsideCaster(surface,body);
        float weight = max(onStone*.93,lip*.90)*strength*clear;
        if (weight <= best || weight < .008) continue;
        best = weight;
        bendMask = floorOnly ? onStone : 1.0;
        fold = shortLane;
        float at = clamp(onStone > .035 ? u : t,0.0,1.0);
        vec3 samplePoint = onStone > .035 ? surface : ray*nearEye;
        float belly = sin(at*3.141593);
        float change = mix((.5-at)*.21, sin(at*15.70796)*.17,shortLane)*len*belly;
        vec2 shift = projectUV(samplePoint + axis*change) - projectUV(samplePoint);
        float scale = min(1.0,mix(.10,.079,shortLane)/max(length(shift),.0001))*strength;
        offset = shift*scale;
        expected = length(samplePoint+axis*change*scale*Bend);
        stone = onStone;
        caster = body;
        phase = at;
        edge = min(lip,1.0)*strength*clear;
    }
    if (best < .008) discard;
    vec2 lo = Pixel*.5, hi = 1.0-lo;
    vec2 displaced = clamp(uv+offset*Bend,lo,hi);
    vec3 sampled = surfaceAt(displaced,texture(Sampler1,displaced).r);
    float foreground = mix(1.0,smoothstep(-1.1,-.18,length(sampled)-expected),stone);
    float clean = bendMask*foreground*outsideCaster(sampled,caster);
    vec2 fringe = clamp(offset*.017/Pixel,vec2(-1.1),vec2(1.1))*Pixel*Bend;
    vec3 base = texture(Sampler0,uv).rgb;
    vec3 bent = vec3(texture(Sampler0,clamp(displaced+fringe,lo,hi)).r,
                     texture(Sampler0,clamp(displaced,lo,hi)).g,
                     texture(Sampler0,clamp(displaced-fringe,lo,hi)).b);
    float fire = smoothstep(.40,.86,max(max(bent.r,bent.g),bent.b));
    vec3 pearl = mix(vec3(.32,.87,.82),vec3(.73,.51,.96),.5+.5*cos(phase*9.0-Clock*.045));
    vec3 metal = mix(pearl,vec3(1.0,.58,.18),fold);
    vec3 color = mix(base,bent,min(best,1.0)*clean) + bent*metal*fire*best*clean*.14;
    color += metal*(edge*.70 + .032*best);
    fragColor = vec4(color,1.0);
}
