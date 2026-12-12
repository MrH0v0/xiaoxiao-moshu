#version 150
uniform sampler2D DiffuseSampler;
uniform vec2 OutSize;
uniform float StrikeX,StrikeY,Radius,Contact,Age,Strength,AxisX,AxisY,FaceOn;
in vec2 texCoord;
out vec4 fragColor;

float luma(vec3 c) { return dot(c,vec3(.23,.66,.11)); }
float h(float n) { return fract(sin(9.17+n*87.63)*17436.27); }
float grain(float t) {
    float f=fract(t);
    return mix(h(floor(t)),h(floor(t)+1.),f*f*(3.-2.*f));
}
float brush(vec2 d,vec2 dir,float start,float width,float bend,float seed) {
    dir=normalize(dir);
    float along=dot(d,dir)-start;
    float taper=max(0.,along);
    float across=dot(d,vec2(-dir.y,dir.x))-bend*taper*taper;
    float split=grain(taper*12.+seed)-.5;
    float edge=abs(across+.13*width*taper*split)-width*taper*(.61+.70*grain(taper*5.+seed));
    return (1.-smoothstep(-.001,max(.002,fwidth(edge)),edge))*smoothstep(-.01,.055,along);
}

void main() {
    vec3 scene=texture(DiffuseSampler,texCoord).rgb;
    vec2 d=(texCoord-vec2(StrikeX,StrikeY))*vec2(OutSize.x/OutSize.y,1.)/Radius;
    vec2 axis=vec2(AxisX,AxisY);
    d=vec2(dot(d,axis),dot(d,vec2(-axis.y,axis.x)));
    float r=length(d),light=luma(scene),heat=scene.r-.5*scene.g-.45*scene.b;
    vec2 px=1.8/OutSize;
    float edge=abs(light-luma(texture(DiffuseSampler,texCoord+vec2(px.x,0)).rgb))
              +abs(light-luma(texture(DiffuseSampler,texCoord+vec2(0,px.y)).rgb));
    float ink, split;
    if(Contact<.5) {
        float a=atan(d.y,d.x+.000001);
        float fibres=grain(71.*a+3.*r)+.48*grain(129.*a-2.*r);
        ink=smoothstep(.94,1.26,fibres)*smoothstep(.22,.88,r)*.60;
        float fissure=d.y-.041*d.x*sin(9.*d.x)-.095*abs(d.x)*(grain(14.*d.x+6.)-.5);
        split=exp(-abs(fissure)*(.36+abs(d.x))*128.)*(1.-smoothstep(.15,1.14,abs(d.x)));
    } else {
        // A slab breaks away sideways and a secondary jet punches up from the contact point.
        float fault=d.y+.14*d.x+.115*abs(d.x)+.073*abs(d.x)*(grain(d.x*13.+7.)-.5);
        ink=max(brush(d,vec2(-1.,.22),.03,.25,-.18,27.),brush(d,vec2(.96,.17),.08,.19,.24,11.));
        ink=max(ink,brush(d,vec2(.30,.95),.20,.14,-.25,2.));
        ink=max(ink,brush(d,vec2(-.68,.82),.31,.065,.18,29.));
        ink=max(ink,(1.-smoothstep(.003,.022,abs(fault+.043*abs(d.x))))*smoothstep(.11,.44,abs(d.x)));
        split=exp(-125.*abs(fault))*(1.-smoothstep(.33,1.25,abs(d.x)));
    }
    float core=exp(-58.*r);
    float silhouette=smoothstep(.30,.64,light+.36*heat);
    vec3 red=mix(vec3(.135,.003,.029),vec3(1.,.042,.047),.22+.78*silhouette);
    red=mix(red,vec3(1.,.41,.105),.31*smoothstep(.13,.30,edge));
    red=mix(red,vec3(1.,.94,.69),max(core,split));
    float contour=smoothstep(.032,.19,edge);
    float molten=smoothstep(.14,.44,heat)*smoothstep(.24,.60,light);
    float envelope=length(vec2(d.x*(d.x>0.?.64:.87),d.y))-.15*contour-.10*molten;
    if(Contact>.5) {
        // Daylight and the original block silhouettes remain in the landing exposure.
        float ground=(1.-smoothstep(.12,1.34,envelope))*Strength*(1.-smoothstep(.118,.32,Age));
        vec3 rim=vec3(1.,.53,.17)*(.66*split+.42*contour+.29*exp(-3.*r));
        vec3 bounce=scene*(1.+.33*vec3(1.,.42,.08))+rim*(.38+.62*silhouette);
        fragColor=vec4(mix(scene,min(vec3(1.),bounce),ground),1.);
        return;
    }
    // Grazing ignition. Let the actual colour of the depth-tested column
    // drive the incandescent edge. Preserve the intervening clouds and ground.
    vec3 sideView=scene;
    if(FaceOn<.999) {
        float snap=smoothstep(.0,.028,Age)*(1.-smoothstep(.078,.235,Age));
        float trail=smoothstep(.008,.058,Age)*(1.-smoothstep(.155,.345,Age));
        float gate=Strength*(1.-smoothstep(.41,1.37,envelope));
        float lead=smoothstep(-.1,.17,d.x)*(1.-smoothstep(.22+Age*2.,.32+Age*4.,d.x));
        float seam=exp(-abs(d.y)*27./(.63+max(0.,d.x)))*lead;
        float bright=smoothstep(.14,.57,heat+.43*light)*smoothstep(.03,.24,heat);
        float filament=exp(-44.*abs(d.y)-4.*abs(d.x))+.47*exp(-65.*abs(d.x)-8.*abs(d.y));
        float scatter=exp(-4.3*length(vec2(d.x*(d.x>0.?.57:1.2),d.y)));
        vec3 backlit=scene*(1.-.28*snap*(1.-bright));
        backlit+=vec3(1.,.12,.037)*scatter*(.52*trail+.28*snap);
        backlit+=vec3(1.,.72,.35)*(.81*snap*filament+trail*(.39*seam+.48*bright));
        sideView=mix(scene,min(vec3(1.),backlit),gate);
        if(FaceOn<.001) { fragColor=vec4(sideView,1.); return; }
    }
    float black=clamp((1.-smoothstep(.24,.58,light+.38*molten))+.68*contour+ink,0.,1.);
    vec3 paper=mix(vec3(.986,.974,.968),vec3(.028,.012,.035),smoothstep(.27,.73,black));
    // One held silhouette of the actual scene. Scarlet pours back outward from
    // the original seam; the rectified exposure never pulses a second time.
    float fork=abs(d.y-.38*abs(d.x)-.08*sin(11.*d.x)*smoothstep(.0,.22,abs(d.x)));
    float arc=exp(-61.*fork-3.6*r)*smoothstep(.0,.15,abs(d.x));
    float horizontal=exp(-88.*abs(d.y)-2.1*abs(d.x));
    float spear=exp(-abs(d.y)*39./(.44+abs(d.x)))*smoothstep(-.08,.06,d.x);
    float crossRay=exp(-86.*abs(d.x)-8.*abs(d.y));
    // An oblique dark-red cross bites into the advancing incandescent wave.
    // Its circumference tears first, then opens along the actual firing axis.
    float open=smoothstep(.048,.235,Age);
    float angle=atan(d.y,d.x+.00001);
    float teeth=grain(55.*angle+.31*grain(102.*angle));
    float front=.046+.245*smoothstep(.005,.177,Age)+.185*open*open;
    float relative=r/front;
    float radial=relative+.057*(teeth-.5)*smoothstep(.78,1.,relative);
    float disk=1.-smoothstep(.93,1.035,radial);
    float hot=smoothstep(.0,.28,relative)*(1.-smoothstep(.47,1.01,relative));
    float fire=grain(8.*relative+.63*grain(9.*angle)+23.*Age);
    float angleOffset=.34-.41*open;
    vec2 cut=mat2(cos(angleOffset),-sin(angleOffset),sin(angleOffset),cos(angleOffset))*d;
    float arms=min(abs(cut.x),abs(cut.y))/front;
    float blade=(.028+.052*exp(-5.*relative)+.021*teeth)*(1.-.74*open);
    float bite=1.-smoothstep(blade,blade+.018,arms);
    float rim=1.-smoothstep(.014,.047,abs(radial-(.545+.135*open)));
    float ring=1.-smoothstep(.024,.066,abs(radial-.96));
    vec3 sun=mix(vec3(1.,.093,.016),vec3(1.,.676,.062),(.70+.28*fire)*hot);
    sun=mix(sun,vec3(1.,.96,.64),open*(1.-smoothstep(.25,.93,radial))*(.52+.48*fire));
    sun=mix(sun,vec3(.99,.005,.009),max(bite,max(rim,ring))*(1.-.72*open));
    // Keep the firing axis, not a distant cloud contour, as the strongest ink stroke.
    paper*=.27+.73*max(molten,exp(-5.2*r));
    vec3 plate=mix(paper,vec3(.97,.015,.068),clamp(.40*molten+.66*split,0.,1.));
    float fall=smoothstep(.104,.242,Age-.042*min(r,1.));
    vec3 crimson=mix(scene,red,(.20+.43*exp(-4.*r))*(1.-smoothstep(.055,.35,Age)));
    crimson+=vec3(.94,.045,.065)*(horizontal+.70*arc)*(1.-smoothstep(.16,.35,Age));
    plate=mix(plate,min(crimson,vec3(1.)),fall);
    float iris=smoothstep(.008,.071,Age)*(1.-smoothstep(.18,.275,Age));
    float tail=bite*(1.-smoothstep(.89,1.8,relative))*.83;
    plate=mix(plate,vec3(.99,.009,.032),tail*iris);
    plate=mix(plate,sun,disk*iris);
    float streaks=1.-iris*.91;
    plate+=streaks*(vec3(1.,.78,.42)*max(horizontal,1.23*core)+vec3(.45,.025,.03)*(spear+.55*crossRay));
    plate=mix(plate,vec3(1.,.965,.866),max(core,split*.73)*(1.-fall*.64)*streaks);
    float mask=(1.-smoothstep(.16,.88,envelope))*Strength*(1.-smoothstep(.27,.355,Age));
    fragColor=vec4(mix(sideView,mix(scene,plate,mask),FaceOn),1.);
}
