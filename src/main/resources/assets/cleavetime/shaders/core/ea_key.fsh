#version 150
in vec2 flow;
in vec4 pigment;
in vec3 fromEye;
out vec4 result;

void main() {
    if(pigment.a<.015) discard;
    vec3 normal=normalize(cross(dFdx(fromEye),dFdy(fromEye)));
    vec3 reflected=reflect(normalize(fromEye),normal);
    float height=reflected.y+.11*reflected.x;
    float band=height+.94*(flow.y-.48)+.31*flow.x;
    float sky=smoothstep(-.44,.55,height);
    float darkSeam=1.-smoothstep(.025,.14,abs(band+.015));
    float brightEdge=1.-smoothstep(.025,.105,abs(band-.15));
    float mirror=smoothstep(.64,.94,dot(reflected,normalize(vec3(-.36,.63,.69))));
    vec3 gold=mix(vec3(.20,.052,.012),vec3(1.,.68,.17),smoothstep(.18,.83,sky))*(.45+.75*pigment.r);
    gold=mix(gold,vec3(.112,.027,.013),.88*darkSeam);
    gold=mix(gold,vec3(1.,.94,.65),clamp(brightEdge+.95*mirror+.64*pow(pigment.b,2.)+.56*smoothstep(.81,1.,sky),0.,1.));
    result=vec4(gold,pigment.a);
}
