#version 150
in vec2 flow;
in vec4 pigment;
in vec3 fromEye;
out vec4 result;

void main() {
    float u=flow.x, v=flow.y;
    // Faceted pressure has a dark folded back, a fine hot seam, then a cooler parallel echo.
    float relief=v+.017*sin(2.1*u+4.*v)+.007*sin(5.7*u-6.*v);
    float hot=1.-smoothstep(.007,.033,abs(relief-.505));
    float echo=1.-smoothstep(.004,.019,abs(relief-.668));
    float streak=.5+.5*cos(3.7*u+21.*v+sin(2.2*u));
    vec3 ink=mix(pigment.rgb,vec3(1.,.91,.78),hot*(.36+.57*streak));
    ink=mix(ink,vec3(.99,.29,.25),echo*(.44+.27*streak));
    float alpha=pigment.a*(.86+.14*streak)*smoothstep(.65,1.55,length(fromEye));
    if(alpha<.009) discard;
    result=vec4(ink,alpha);
}
