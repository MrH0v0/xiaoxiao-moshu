#version 150
#moj_import <fog.glsl>
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart, FogEnd;
uniform vec4 FogColor;
uniform vec2 ScreenSize;
uniform mat4 ClipToWorld;
uniform mat4 Centers;
uniform int Count;
in vec2 texCoord0;
in float vertexDistance;
in vec4 vertexColor;
out vec4 fragColor;
void main() {
    vec4 cloud = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    if (cloud.a < .1) discard;
    vec4 point = ClipToWorld * vec4(2.*gl_FragCoord.xy/ScreenSize-1.,2.*gl_FragCoord.z-1.,1.);
    vec2 xz = point.xz / point.w;
    float close = 0.;
    for (int i=0;i<Count;i++) {
        float r = length(xz - Centers[i].xz);
        vec4 mask = Centers[i];
        float edge = mask.w < 0. ? smoothstep(.86,1.22,r / mask.y) : smoothstep(138.,198.,r);
        close = max(close, (1.-edge)*abs(mask.w));
    }
    // The same cutoff is used during the vanilla depth prepass.
    cloud.a *= 1.-smoothstep(.06,.83,close);
    if (cloud.a < .1) discard;
    cloud.rgb = mix(cloud.rgb, cloud.rgb*vec3(.59,.64,.74), close);
    fragColor = linear_fog(cloud, vertexDistance, FogStart, FogEnd, FogColor);
}
