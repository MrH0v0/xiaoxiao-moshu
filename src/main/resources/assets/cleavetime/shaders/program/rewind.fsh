#version 150
uniform sampler2D DiffuseSampler;
uniform sampler2D WorldDepth;
uniform sampler2D ItemDepth;
uniform sampler2D ParticleDepth;
uniform sampler2D WeatherDepth;
uniform sampler2D CloudDepth;
uniform vec2 OutSize;
uniform mat4 ClipToWorld;
uniform vec3 EyeInField;
uniform vec3 FocusInField;
uniform float HalfExtent;
uniform float FieldAge;
uniform float FieldFade;
uniform float LayeredDepth;
uniform float Strength;
in vec2 texCoord;
out vec4 fragColor;

float luma(vec3 c) { return dot(c,vec3(.2126,.7152,.0722)); }

float surfaceDepth(vec2 uv) {
    float d = texture(WorldDepth,uv).r;
    if (LayeredDepth > .5) {
        d = min(d,min(texture(ItemDepth,uv).r,texture(ParticleDepth,uv).r));
        d = min(d,min(texture(CloudDepth,uv).r,texture(WeatherDepth,uv).r));
    }
    return d;
}

// Return a distance to the nearest INSIDE face. Sky and surfaces beyond the box stay in colour.
float insideField(vec2 uv, out vec3 p) {
    float d = surfaceDepth(uv);
    vec4 h = ClipToWorld * vec4(uv*2.0-1.0, d*2.0-1.0, 1.0);
    if (d >= 1.0 || h.w <= 0.0) { p = vec3(0.0); return -1.0; }
    vec3 ray = h.xyz/h.w;
    p = EyeInField + ray;
    // A wall can sit exactly on a box face. Classify just behind the visible face
    // so that it belongs to the block on the solid side, viewed from either side.
    vec3 room = vec3(HalfExtent)-abs(p + normalize(ray)*.06);
    return min(room.x,min(room.y,room.z));
}

float noise(vec2 p) {
    vec3 s = fract(p.xyx*vec3(.1031,.11369,.13787));
    s += dot(s,s.yzx+19.19);
    return fract((s.x+s.y)*s.z);
}

void main() {
    vec4 scene = texture(DiffuseSampler,texCoord);
    vec3 point;
    float edge = insideField(texCoord,point);
    float edgePixel = clamp(fwidth(edge),.008,.38);
    if (edge <= 0.0 || Strength <= 0.0 || FieldFade <= 0.0) { fragColor=scene; return; }

    float amount = Strength*FieldFade*smoothstep(0.0,edgePixel,edge);
    float clock = FieldAge;
    float pitch = max(3.0,floor(OutSize.y/170.0+.5));
    float row = floor(gl_FragCoord.y/pitch);
    float scan = .5+.5*cos(6.2831853*gl_FragCoord.y/pitch);
    float tracking = 1.0-smoothstep(.004,.056,abs(fract(texCoord.y + clock*.014+.11)-.5));
    float distanceFromClock = length(point-FocusInField);
    float inward = 1.0-smoothstep(.018,.14,abs(fract(distanceFromClock/34.0 + clock*.029)-.5));

    // Local horizontal tracking tears. Reject a displaced sample from another object
    // across the boundary, including foreground blocks that hide the rewind field.
    float line = noise(vec2(row,floor(clock*.64)))-.5;
    float shift = tracking*5.2*line*(pitch/3.0)*amount;
    float grey = luma(scene.rgb);
    if (abs(shift) > .24) {
        vec2 uv = clamp(texCoord+vec2(shift/OutSize.x,0.0),vec2(.5)/OutSize,1.0-vec2(.5)/OutSize);
        vec3 other;
        if (insideField(uv,other) > 0.0)
            grey = mix(grey,luma(texture(DiffuseSampler,uv).rgb),smoothstep(.24,1.2,abs(shift)));
    }
    float grain = noise(floor(gl_FragCoord.xy*.65)+vec2(floor(clock*1.2),0))-.5;
    float signal = pow(grey,.78)*(.79+.23*scan) + .021 + .048*grain;
    signal += (.026+.074*tracking)*inward + tracking*(.080+.071*line);
    fragColor = vec4(mix(scene.rgb,vec3(clamp(signal,0.0,1.0)),amount),scene.a);
}
