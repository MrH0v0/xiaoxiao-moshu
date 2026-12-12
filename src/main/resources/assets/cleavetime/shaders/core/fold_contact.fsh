#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec4 Contact;
uniform vec4 Flight;
uniform float Bend;
in vec2 local;
out vec4 fragColor;

// The paired corners close around the point of contact. The outer crease carries the impact away.
float line(float d, float width, float aa) {
    return 1.0-smoothstep(width,width+aa,abs(d));
}

void main() {
    float age = Contact.w;
    float release = Flight.w;
    float pulse = exp(-.36*age);
    float rise = 1.0-exp(-.54*(age+.45));
    float size = (.42+.10*sin(2.85*rise)+.016*sin(.18*age))*(1.0-.82*release*release);
    vec2 p = local;
    vec2 a = abs(p);
    float diamond = a.x+a.y;
    float aa = max(.002, .82*length(fwidth(p)));
    float r = length(p);
    if (r>.99) discard;

    float notch = smoothstep(.07,.22,abs(a.x-a.y)/size);
    float rim = line(diamond-size,.004,aa)*notch;
    float inner = line(diamond-size*.77,.002,aa)*smoothstep(.20,.39,a.x/size);
    float halo = exp(-abs(diamond-size)*25.0)*notch;
    float crest = .17+.75*(1.0-exp(-.24*age));
    float wave = line(diamond-crest,.003,aa)*exp(-.16*age);
    float echo = line(diamond-crest*.87,.002,aa)*exp(-.21*age);

    // Small gold graduations on the two opposing edges keep the held direction legible.
    float along = (p.x-p.y)*.7071;
    float grad = abs(fract(along/.072+.5)-.5)*.072;
    float ticks = line(grad,.003,aa*.65)*line(abs(p.x+p.y)-size-.051,.014,aa);
    ticks *= 1.0-smoothstep(.17,.23,abs(along)/max(.25,size*2.0));
    vec2 tip = abs(vec2(a.x-size,p.y));
    float glint = exp(-48.0*tip.y-9.0*tip.x) + exp(-82.0*tip.x-19.0*tip.y);
    float flare = exp(-100.0*a.y-4.0*a.x) * pulse;
    float lit = .54+.18*sin(11.0*(p.x-p.y)-age*.20);
    vec3 pearl = mix(vec3(.19,.94,1.0),vec3(.74,.54,1.0),smoothstep(-.4,.4,p.x-p.y));
    vec3 gold = vec3(1.0,.71,.31);
    vec3 light = pearl*((rim+.20*halo)*lit + .32*inner + wave + .53*echo);
    light += gold*(.94*ticks+.48*glint) + vec3(.86,1.0,1.0)*flare;

    // Refract only the short band of glass between the two cuts, never a nearer wall.
    float glass = smoothstep(.52,.76,diamond/size)*(1.0-smoothstep(.95,1.0,diamond/size));
    vec2 pixel = 1.0/vec2(textureSize(Sampler0,0));
    vec2 uv = gl_FragCoord.xy*pixel;
    vec2 shift = vec2(sign(p.x),-sign(p.y))*(3.0+7.0*pulse)*pixel*Bend;
    vec2 sampleUV = clamp(uv+shift,pixel,1.0-pixel);
    if (texture(Sampler1,sampleUV).r < gl_FragCoord.z) glass = 0.0;
    float opacity = glass*(.42+.28*pulse)*Bend;
    vec3 pane = texture(Sampler0,sampleUV).rgb * vec3(.86,1.06,1.12);
    float fade = (1.0-release)*(1.0-smoothstep(.85,.99,r));
    fragColor = vec4(light + pane*opacity,opacity)*fade;
}
