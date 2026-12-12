#version 150
in vec2 uv;
uniform sampler2D Sampler0, Sampler1;
uniform mat4 ClipToWorld, Centers;
uniform vec4 Decks, Motion, Pressure;
uniform int Count;
uniform float Day, Exposure;
out vec4 result;

float hash(vec2 p) {
    vec3 q=fract(p.xyx*vec3(.1031,.11369,.13787));
    q+=dot(q,q.yzx+19.19);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p) {
    vec2 i=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
               mix(hash(i+vec2(0,1)),hash(i+1.),f.x),f.y);
}
vec2 rotateBy(vec2 p,vec2 cs) { return vec2(p.x*cs.x-p.y*cs.y,p.x*cs.y+p.y*cs.x); }

float volumeNoise(vec3 p) {
    vec3 cell=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    vec2 uv=cell.xy+vec2(37.,17.)*cell.z+f.xy+.5;
    vec2 layers=textureLod(Sampler1,uv/128.,0.).rg;
    return mix(layers.x,layers.y,f.z);
}

// Light the windward face, belly and torn leeward edge of the same finite bank.
// Both the observer on the ground and the wielder inside the eye trace this world-space volume.
vec4 wall(vec3 ray,vec3 center,float scene,float force,float stored) {
    float pull=force*(.52+.48*stored);
    float outer=156.+57.*pull;
    vec3 extent=vec3(outer,39.,outer),mid=center+vec3(0,27.,0);
    vec3 o=-mid/extent,v=ray/extent;
    float a=dot(v,v),b=dot(o,v),disc=b*b-a*(dot(o,o)-1.);
    if(disc<=0.) return vec4(0);
    float root=sqrt(disc),near=max(0.,(-b-root)/a),far=min(scene,(-b+root)/a);
    if(far<=near) return vec4(0);
    float stepSize=(far-near)/16.;
    vec3 light=vec3(0);float trans=1.;
    for(int i=0;i<16;i++) {
        vec3 at=ray*(near+(float(i)+.5)*stepSize)-center;
        float r=length(at.xz);
        float eye=mix(57.,10.,pull);
        float skirt=smoothstep(eye,eye+14.,r)*(1.-smoothstep(.80*outer,outer,r));
        if(skirt<.015) continue;
        float twist=(.86+1.14*pull)*log(1.+.045*r);
        vec2 q=rotateBy(rotateBy(at.xz,Motion.xy),vec2(cos(twist),sin(twist)));
        q+=q/max(r,1.)*(pull*21.);
        float broad=volumeNoise(vec3(q*.034,at.y*.039+2.4));
        float detail=volumeNoise(vec3(q*.094+2.15*broad,at.y*.085+Motion.w*.43));
        float phi=atan(q.y,q.x);
        float spiral=.5+.5*cos(3.*phi+.021*r+2.65*broad+.59*detail);
        float crest=smoothstep(.10,.88,spiral);
        float height=mix(20.,6.,pull)+.147*r+(.5-broad)*11.+crest*4.;
        // Inward rolling cloud lip, lower against the eye and breaking into a
        // few large crests instead of filling the whole horizon with grey fog.
        float lip=exp(-.00086*(r-eye-31.)*(r-eye-31.))*pull;
        height-=lip*(.4+3.5*crest);
        float thick=(4.3+10.5*crest+5.*broad)*(.71+.43*pull);
        float vertical=(at.y-height)/thick;
        float body=1.-abs(vertical)+.67*(detail-.5);
        if(body<=-.10) continue;
        float mass=skirt*smoothstep(-.10,.48,body)*(.22+.78*crest)*smoothstep(-2.,5.,at.y);
        // An outside observer sees the near bank edge on. Keep gaps between
        // its rolling crests instead of integrating them into a grey screen.
        mass*=1.-.61*smoothstep(26.,78.,length(center.xz))*(1.-smoothstep(5.,23.,at.y));
        mass*=1.+lip*crest*.54;
        float opacity=1.-exp(-mass*force*(.041+.043*pull)*stepSize);
        float top=smoothstep(-.66,.90,vertical+.54*(detail-.5));
        vec3 under=mix(vec3(.064,.073,.157),vec3(.157,.192,.275),Day);
        vec3 sun=mix(vec3(.32,.38,.60),vec3(.60,.66,.77),Day);
        float shelf=smoothstep(.38,.82,crest)*smoothstep(-.32,.65,vertical);
        vec3 color=mix(under*(1.-.46*pull),sun,.035+.32*top+.12*broad+.07*detail+.14*shelf);
        float ridge=exp(-10.*abs(vertical+.55+.24*(detail-.5)));
        color+=lip*ridge*(.25+.75*crest)*vec3(.24,.20,.39);
        color+=vec3(.16,.012,.077)*lip*smoothstep(.52,1.,stored)*crest*(1.-top);
        color+=vec3(.033,.059,.095)*shelf*smoothstep(.42,.83,detail);
        light+=trans*opacity*color;trans*=1.-opacity;
        if(trans<.025) break;
    }
    return vec4(light,1.-trans);
}

// Four world-height slices of one advected cloud field. Horizontal rays
// fall outside its finite footprint before they can produce a hanging curtain.
vec4 cloud(vec3 ray,vec3 center,float deck,float scene,float force,float stored) {
    if(abs(ray.y)<.006) return vec4(0);
    vec3 light=vec3(0);float trans=1.;
    for(int j=0;j<4;j++) {
        float layer=ray.y>0.?float(j):3.-float(j);
        float h=deck-16.+layer*5.5;
        float depth=h/ray.y;
        if(depth<.01 || depth>min(scene,740.)) continue;
        vec2 rel=ray.xz*depth-center.xz;
        float r=length(rel);
        float pull=force*(.52+.48*stored);
        float eye=mix(48.,9.,pull);
        float cover=smoothstep(eye,eye+mix(30.,12.,pull),r)*(1.-smoothstep(157.+45.*pull,222.+48.*pull,r));
        if(cover<.005) continue;
        float turn=(.92+.76*pull)*log(1.+r*.038)+.065*layer;
        vec2 q=rotateBy(rotateBy(rel,Motion.xy),vec2(cos(turn),sin(turn)));
        // Sample farther upwind as the throat contracts. A fixed patch travels inward with its bank.
        q+=q/max(1.,r)*(25.*pull);
        vec2 p=.024*q+vec2(2.7,8.3);
        vec2 warp=vec2(noise(p+vec2(1.,7.)),noise(p+vec2(4.1,2.8)))-.5;
        float soft=noise(p*1.30+warp*2.8+layer*.047);
        float roll=noise(p*2.3+3.5*warp+vec2(.61*Motion.z,.61*Motion.w));
        float fibre=volumeNoise(vec3(q*.085+warp*4.8,1.7*soft+.26*layer));
        float angle=atan(q.y,q.x);
        float crest=.5+.5*cos(3.*angle+1.55*roll+.80*soft-.21*layer);
        float density=.39*soft+.27*roll+.16*fibre+.18*crest;
        float bank=smoothstep(.39+.022*layer-.12*pull,.66,density)*cover;
        float under=smoothstep(.27,.72,.42*roll+.34*fibre+.24*soft);
        vec3 shadow=mix(vec3(.079,.092,.174),vec3(.225,.268,.348),Day);
        vec3 silk=mix(vec3(.34,.385,.54),vec3(.736,.757,.805),Day);
        float rim=smoothstep(.48,.73,roll+.16*crest-.10*fibre);
        vec3 color=mix(shadow*(1.-.24*pull),silk,.065+.22*layer/3.+.34*under+.23*rim);
        float opacity=bank*force*(.57+.25*pull-.048*layer);
        light+=trans*opacity*color;trans*=1.-opacity;
    }
    return vec4(light,1.-trans);
}
void main() {
    float depth=texture(Sampler0,uv).r;
    vec4 wp=ClipToWorld*vec4(uv*2.-1.,depth*2.-1.,1.);
    if(abs(wp.w)<1.e-8) discard;
    vec3 point=wp.xyz/wp.w,ray=normalize(point);
    bool sky=depth>=.999999;
    float shade=0.;
    vec4 clouds=vec4(0);
    float stop=sky?760.:length(point);
    for(int i=0;i<Count;i++) {
        vec4 field=Centers[i];
        float stored=Pressure[i];
        vec4 medium=vec4(0);
        if(field.w>.008) {
            vec4 ceiling=cloud(ray,field.xyz,Decks[i],stop,field.w,stored);
            vec4 rolling=wall(ray,field.xyz,stop,field.w,stored);
            // An observer above the ceiling encounters those higher strata first.
            medium=Decks[i] < 0. ? ceiling+(1.-ceiling.a)*rolling : rolling+(1.-rolling.a)*ceiling;
        }
        if(medium.a>clouds.a) clouds=medium;
        // A distant spectator sees the world-space cloud shadow on ground. The
        // distant clear sky has no vertical mask in front of the caster.
        float r=length(point.xz-field.xz);
        float ground=(1.-smoothstep(49.+26.*stored,185.+44.*stored,r))*(1.-smoothstep(65.,118.,abs(point.y-field.y)));
        float localSky=1.-smoothstep(58.,205.,length(field.xz));
        shade=max(shade,(sky?(.31+.31*stored)*localSky:(.43+.28*stored)*ground)*field.w);
    }
    shade*=Day*Exposure;
    vec3 ambient=sky?vec3(.25,.28,.33):vec3(.055,.068,.088);
    if(shade+clouds.a<.002) discard;
    result=vec4(clouds.rgb+(1.-clouds.a)*shade*ambient,(1.-clouds.a)*(1.-shade));
}
