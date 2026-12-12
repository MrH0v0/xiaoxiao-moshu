#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform int Wet;
uniform float Clock;
uniform float Opacity;
in vec2 lake;
out vec4 fragColor;

void main() {
    vec2 pixel = 1.0/vec2(textureSize(Sampler0,0));
    vec2 uv = gl_FragCoord.xy*pixel;
    float wave = 0.0;
    if (Wet == 1) {
        wave = sin(dot(lake,vec2(.53,4.4))-Clock*.105)
             + .52*sin(dot(lake,vec2(1.44,-8.5))+Clock*.147);
        uv += vec2(.00077*wave,.00168*wave);
    }
    vec4 c = texture(Sampler0,uv);
    if (c.a < .01) discard;
    // Mirror depths belong to the virtual bridge, not the lake bottom.
    // Keep the silhouette on the actual plane. Bias only depth so float roundoff
    // cannot stipple a coplanar reflection or move its outline up the bank.
    gl_FragDepth = max(0.0,(Wet == 1 ? gl_FragCoord.z : texture(Sampler1,uv).r)-.00000012);
    vec2 stepUV = pixel*1.35;
    float border = min(min(texture(Sampler0,uv+vec2(stepUV.x,0)).a,texture(Sampler0,uv-vec2(stepUV.x,0)).a),
                       min(texture(Sampler0,uv+vec2(0,stepUV.y)).a,texture(Sampler0,uv-vec2(0,stepUV.y)).a));
    float rim = clamp(c.a-border,0.0,1.0);
    float beat = .5+.5*cos(Clock*.31415927);
    float coverage = Wet == 1 ? .72+.055*wave : .34+.105*beat;
    vec3 hue = c.rgb+vec3(.14,.16,.17)*(Wet == 1 ? max(0.0,wave-.55) : 0.0);
    hue = mix(hue,vec3(1.0,.84,.50),rim*(.45+.30*beat));
    fragColor = vec4(hue,Opacity*c.a*min(.94,coverage+.37*rim));
}
