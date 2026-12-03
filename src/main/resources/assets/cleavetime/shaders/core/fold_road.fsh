#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 ClipToWorld;
uniform vec3 Origin;
uniform vec3 Axis;
uniform float Period;
uniform float Strength;
uniform int FloorOnly;
uniform vec2 Pixel;
uniform vec4 FogColor;
uniform float FogStart;
uniform float FogEnd;
in vec2 texCoord;
in vec4 lighting;
in vec3 moved;
in float sourceAlong;
in float destAlong;
out vec4 fragColor;

float coverage(vec3 p) {
    float s = dot(p,Axis);
    float r = length(p-Axis*s);
    return smoothstep(.35,1.22,s)*(1.0-smoothstep(Period-.9,Period,s))
        *(1.0-smoothstep(2.52,3.45,r));
}
void main() {
    vec3 normal=cross(dFdx(moved),dFdy(moved));
    float up=abs(normal.y)/max(length(normal),1e-8);
    if (sourceAlong<0.0 || sourceAlong>=Period || destAlong<0.0 || destAlong>=Period) discard;
    float alpha = coverage(moved)*Strength;
    if (FloorOnly!=0) {
        float height=moved.y-Axis.y*dot(moved,Axis);
        alpha *= smoothstep(.46,.75,up)*(1.0-smoothstep(-.50,-.20,height));
    }
    vec2 uv=gl_FragCoord.xy*Pixel;
    float oldDepth=texture(Sampler1,uv).r;
    gl_FragDepth=gl_FragCoord.z;
    if (FloorOnly!=0 || oldDepth < gl_FragCoord.z) {
        vec4 h=ClipToWorld*vec4(uv*2.0-1.0,oldDepth*2.0-1.0,1);
        vec3 old=h.xyz/h.w;
        // Competing copies of the same flat support use its exact depth throughout the turn.
        float gap=length(Origin+moved)-length(old);
        if (FloorOnly!=0 && abs(gap)<.025) gl_FragDepth=oldDepth;
        // A wall between the viewer and the corridor still hides the moving scenery.
        if (gap>.025) {
            if (FloorOnly!=0) discard;
            alpha *= coverage(old-Origin);
        }
    }
    if (alpha<.012) discard;
    vec4 albedo=texture(Sampler0,texCoord);
    if (albedo.a<.12) discard;
    vec3 lit=albedo.rgb*lighting.rgb;
    float seam=min(sourceAlong,Period-sourceAlong);
    float line=1.0-smoothstep(.012,.065,seam);
    float sheen=exp(-seam*5.0);
    vec3 opal=mix(vec3(.20,.76,.94),vec3(.93,.66,.36),smoothstep(.0,.20,seam));
    lit += opal*(.36*line+.09*sheen);
    float fog=clamp((length(Origin+moved)-FogStart)/max(.001,FogEnd-FogStart),0.0,1.0);
    fragColor=vec4(mix(lit,FogColor.rgb,fog*FogColor.a),alpha);
}
