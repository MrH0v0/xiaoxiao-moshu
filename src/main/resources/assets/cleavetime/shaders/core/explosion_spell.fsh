#version 150
uniform sampler2D Inscription, WorldDepth, Turbulence, WorldColor;
uniform mat4 ClipToWorld, WorldToClip;
uniform vec3 Center, Across;
uniform vec4 Pass; // material, age in ticks, development (or cooling), stable layer seed
uniform float Alpha;
in vec2 p;
flat in vec4 rock;
out vec4 fragColor;

float hash(vec2 v) { return fract(sin(dot(v,vec2(127.1,311.7)))*43758.5453); }
float noise(vec2 v) {
    vec2 i=floor(v), u=fract(v); u=u*u*(3.-2.*u);
    return mix(mix(hash(i),hash(i+vec2(1,0)),u.x),mix(hash(i+vec2(0,1)),hash(i+1.),u.x),u.y);
}
float band(float x,float width) { return 1.-smoothstep(width,width+max(fwidth(x)*1.1,.002),abs(x)); }
vec4 ink(vec3 col,float a) { a=clamp(a*Alpha,0.,1.); return vec4(col*a,a); }

// Emission outside a shape adds to the scene without covering the silhouettes behind it.
vec4 glow(vec3 rgb) { return vec4(rgb*Alpha,0.); }
float sparks(vec2 point, float t) {
    vec2 tile=floor(point);
    float s=hash(tile);
    vec2 d=fract(point)-(.12+.76*vec2(s,hash(tile+5.7)));
    return exp(-length(d)*28.)*pow(.5+.5*sin(t*.18+s*36.),3.);
}

vec4 fireCel(float t,float seed) {
    // Rolled cloud faces change on twos. The outer plume rises continuously.
    float k=floor(t*.75)/.75;
    vec2 q=p*1.26;
    vec2 flow=q+vec2(seed*2.71,-k*.017);
    float broad=noise(flow*3.2), fine=noise(flow*6.9+vec2(4.,broad*1.85));
    float detail=noise(flow*18.+fine*1.6);
    float d=length(q)+.29*(broad-.47)+.13*(fine-.46)+.042*(detail-.5);
    float cover=1.-smoothstep(.93-max(fwidth(d),.007),.951,d);
    float body=sqrt(max(0.,1.-dot(q,q)));
    float heat=.16*body-.14*q.y+.33*broad+.36*fine+.105*detail+.105;
    float bright=smoothstep(1.,6.,t)*(1.-smoothstep(15.,31.,t));
    heat+=bright*(.11+.20*body);
    float shadow=smoothstep(33.,51.,t)*(1.-smoothstep(83.,102.,t));
    heat-=shadow*(.068+.082*max(q.y,0.));
    vec3 col=mix(vec3(.93,.08,.024),vec3(1.,.40,.035),smoothstep(.25,.32,heat));
    col=mix(col,vec3(1.,.71,.07),smoothstep(.37,.42,heat));
    col=mix(col,vec3(1.,.97,.29),smoothstep(.48,.53,heat));
    col=mix(col,vec3(1.,.99,.64),smoothstep(.63,.67,heat));
    col=mix(col,vec3(1.,1.,.95),smoothstep(.72,.77,heat));
    col=mix(col,vec3(.25,.058,.05),shadow*(1.-smoothstep(.15,.24,heat)));
    float aura=exp(-max(0.,d-.94)*12.)*(1.-cover);
    return ink(col,cover)+glow(vec3(.95,.24,.015)*aura);
}

// Consecutive z slices share a texel. R is a periodic noise tile, G is the same tile offset (37,17).
float volumeNoise(vec3 q) {
    vec3 a=floor(q), f=fract(q);
    f=f*f*(3.-2.*f);
    vec2 uv=a.xy+vec2(37.,17.)*a.z+f.xy;
    vec2 slices=textureLod(Turbulence,(uv+.5)/128.,0.).rg;
    return mix(slices.r,slices.g,f.z);
}

// Cross section of a domed rolling rim, a narrower updraft and an expanding ground cloud.
float cloudShape(vec3 q, float t, float radius, float head) {
    float h=q.y-head;
    float radial=length(q.xz);
    float torus=length(vec2(radial-radius*.63,h*1.24))-radius*.37;
    float dome=length(vec2(radial*.57,(h-radius*.14)*1.19))-radius*.37;
    float cap=min(torus,dome);
    float flare=pow(clamp(abs((q.y/head-.40)*2.),0.,1.),2.);
    float stem=radial-(11.4+15.*flare);
    stem=max(stem,max(h,-q.y-19.));
    float dustR=22.+62.*(1.-exp(-max(t-24.,0.)/51.));
    float dust=length(vec2(radial-dustR,(q.y+2.)*1.8))-10.+17.*smoothstep(86.,160.,t);
    return min(dust,min(cap,stem));
}

float cloudDensity(vec3 q, float shape, float t, float radius, float head, vec2 spin) {
    // Coordinates rise in the column and turn over the outer edge of the cap.
    float r=max(length(q.xz),.01);
    vec2 offset=vec2(r-.62*radius,q.y-head);
    vec2 rolled=mat2(spin.x,spin.y,-spin.y,spin.x)*offset;
    vec3 edge=q;
    edge.xz*=max(.15,.62*radius+rolled.x)/r;
    edge.y=rolled.y;
    vec3 updraft=q-vec3(0.,.46*t,0.);
    updraft.xz+=4.*sin(vec2(updraft.y*.087,updraft.y*.084+1.57));
    float rim=smoothstep(.35,.64,r/radius)*smoothstep(-.50,-.28,offset.y/radius);
    vec3 field=mix(updraft,edge,rim);
    vec3 wrinkles=q-vec3(.044*t,.19*t,.026*t);
    float n=.50*volumeNoise(field*.111)+.27*volumeNoise(field*.222+8.)
            +.16*volumeNoise(wrinkles*.388)+.07*volumeNoise(wrinkles*.83);
    float erosion=22.*smoothstep(192.,257.,t);
    return shape+(n-.51)*27.+erosion;
}

vec4 mushroom(float t, float radius, float head) {
    float depth=texture(WorldDepth,p*.5+.5).r;
    vec4 view=ClipToWorld*vec4(p,2.*depth-1.,1.);
    vec3 surface=view.xyz/view.w;
    vec3 ray=normalize(surface), eye=-Center;
    vec3 inv=1./(ray+vec3(.0000001));
    vec3 a=(vec3(-103.,-24.,-103.)-eye)*inv;
    vec3 b=(vec3(103.,head+radius*.62,103.)-eye)*inv;
    vec3 lo=min(a,b), hi=max(a,b);
    float begin=max(0.,max(lo.x,max(lo.y,lo.z)));
    float end=min(hi.x,min(hi.y,hi.z));
    if(depth<.999999) end=min(end,length(surface));
    if(begin>=end) return vec4(0.);

    vec3 sun=normalize(vec3(-.49,.77,.41));
    vec2 spin=vec2(cos(t*.017),sin(t*.017));
    float heat=1.-smoothstep(52.,224.,t);
    vec4 sum=vec4(0.);
    float at=begin;
    for(int i=0;i<62;i++) {
        if(at>end || sum.a>.987) break;
        vec3 q=eye+ray*at;
        float shape=cloudShape(q,t,radius,head);
        if(shape>9.) { at+=max(1.9,(shape-8.)*.72); continue; }
        float d=cloudDensity(q,shape,t,radius,head,spin);
        if(d>1.6) { at+=max(1.5,d*.52); continue; }
        float stepSize=min(1.55,end-at);
        float mist=mix(.14,1.,smoothstep(3.,21.,at));
        float absorb=1.-exp(-max(0.,1.6-d)*stepSize*.127*mist);
        vec3 lightSample=q+sun*4.1;
        float shadow=cloudDensity(lightSample,cloudShape(lightSample,t,radius,head),t,radius,head,spin);
        float lit=smoothstep(-.82,.94,(shadow-d)/4.1);
        float belly=1.-smoothstep(-.27,.31,(q.y-head)/radius);
        vec3 smoke=mix(vec3(.095,.067,.095),vec3(.82,.68,.59),lit*(1.-.59*belly));
        // Bright pockets shine through the darker shell, first below the rim and later in the stem.
        float gas=volumeNoise(q*.074-vec3(0.,t*.026,0.));
        float fuel=heat*(.42+.27*belly+.62*gas-.23*lit-.034*shape);
        float dust=smoothstep(radius*.46,radius*.61,length(q.xz))*(1.-smoothstep(6.,14.,q.y));
        fuel*=1.-dust*.68;
        smoke=mix(smoke,vec3(.65,.37,.25)*(.29+.67*lit),dust*heat);
        vec3 fire=mix(vec3(.81,.064,.005),vec3(1.32,.40,.026),smoothstep(.58,.82,fuel));
        fire=mix(fire,vec3(1.45,1.11,.20),smoothstep(.82,1.09,fuel));
        fire=mix(fire,vec3(1.60,1.48,1.20),smoothstep(1.08,1.29,fuel));
        vec3 pigment=mix(smoke,fire,smoothstep(.42,.76,fuel));
        float seam=exp(-abs(gas-.52)*28.)*smoothstep(.56,.98,belly);
        pigment+=vec3(.94,.21,.03)*heat*(.25*belly+.89*seam);
        sum+=(1.-sum.a)*vec4(pigment,1.)*absorb;
        at+=1.55;
    }
    return sum*Alpha;
}

// The terrain and the storm sky use the same world ray. Nearby trunks remain dark against the flash.
vec4 atmosphere(bool bed,float t,float progress) {
    float depth=texture(WorldDepth,p*.5+.5).r;
    vec4 samplePos=ClipToWorld*vec4(p,depth*2.-1.,1.);
    vec3 surface=samplePos.xyz/samplePos.w;
    vec3 ray=normalize(surface);
    if(!bed) {
        if(depth<.999999) {
            float haze=smoothstep(60.,200.,length(surface));
            vec3 col=mix(vec3(.024,.021,.076),vec3(.14,.11,.23),haze);
            return ink(col,.71+.17*haze);
        }
        vec2 uv=ray.xz/(.27+max(0.,ray.y))*2.;
        float cloud=noise(uv)*.47+noise(uv*2.7)*.26+noise(uv*7.)*.17+noise(uv*16.)*.10;
        float dark=smoothstep(.41,.57,cloud)*smoothstep(-.06,.065,ray.y);
        vec3 sky=mix(vec3(.27,.17,.36),vec3(.052,.09,.21),smoothstep(-.05,.42,ray.y));
        sky=mix(sky,vec3(.013,.019,.069),dark);
        return ink(sky,.99)+glow(.6*vec3(.63,.67,1.)*sparks(uv*7.,t)*(1.-dark));
    }
    float r=length(Across), bloom=1.-exp(-t/8.);
    vec3 origin=Center+vec3(0.,12.+bloom*r*.46*smoothstep(7.,43.,t),0.);
    float distanceAlong=dot(origin,ray);
    vec3 gap=ray*max(0.,distanceAlong)-origin;
    float glowRadius=max(1.,r*bloom);
    float corona=exp(-dot(gap,gap)/(glowRadius*glowRadius*.79));
    float hide=smoothstep(distanceAlong-glowRadius*1.2,distanceAlong-glowRadius*.7,length(surface));
    float power=(1.-smoothstep(70.,117.,t))*bloom;
    vec3 light=vec3(1.45,.23,.06)*corona*hide*power;
    // The wave looses golden cinders after the flash. Their apparent motion quickens near the eye.
    float ash=smoothstep(22.,47.,t)*(1.-smoothstep(89.,132.,t));
    vec2 drift=(ray.xz+ray.y*vec2(.47,.89))*(33.-.13*t)+vec2(t*.055,-t*.042);
    light+=vec3(1.7,.79,.17)*sparks(drift,t)*ash*hide*sqrt(corona);
    if(depth<.999999) {
        vec3 d=surface-Center;
        float dist=length(d.xz);
        float field=1.-smoothstep(progress-.7,progress+2.5,dist);
        float height=1.-smoothstep(14.,40.,abs(d.y+4.));
        float flame=noise(d.xz*.76+vec2(0.,t*.044));
        float edge=exp(-abs(dist-progress)*.32);
        float heat=.62+.43*flame+.38*edge;
        light+=power*vec3(.83,.14,.02)*exp(-dot(d,d)/(r*r*1.38));
        light+=vec3(.91,.40,.075)*heat*height*field*(1.-smoothstep(66.,128.,t));
        light+=vec3(.76,.14,.01)*edge*height*(1.-smoothstep(59.,105.,t));
        float gust=exp(-abs(dist-Pass.w*t)*.32)*(1.-smoothstep(35.,56.,t));
        light+=vec3(.51,.29,.16)*gust*height;
    }
    return glow(light);
}

float window(float t, float a, float b, float c, float d) {
    return smoothstep(a,b,t)*(1.-smoothstep(c,d,t));
}

// Several depths of four-pointed stars converge on the ring. Near ones sweep past the lens.
vec3 starfield(vec2 offset, float phase) {
    vec3 light=vec3(0.);
    for (int i=0; i<4; i++) {
        float z=fract(.25*float(i)+phase*.031);
        vec2 uv=offset*(1.1+5.1*z)+61.*float(i);
        vec2 tile=floor(uv);
        float pick=hash(tile+3.7);
        vec2 d=fract(uv)-.20-.60*vec2(hash(tile),hash(tile+3.21));
        float rot=pick*3.14+.012*phase;
        d=mat2(cos(rot),sin(rot),-sin(rot),cos(rot))*d;
        float pulse=.78+.22*sin(phase*.41+pick*40.);
        d*=.77/(pulse*mix(.23,.85,pick*pick));
        float flare=exp(-length(d)*22.)*.94+exp(-sqrt(abs(d.x*d.y))*52.)*exp(-length(d)*5.);
        float halo=exp(-length(d)*12.);
        vec3 color=.52+.48*cos(29.*pick+vec3(0.,2.1,4.2));
        color=mix(color,vec3(1.,.59,.05),window(phase,27.,40.,49.,60.)*.85);
        light+=window(z,0.,.09,.81,1.)*(color*(1.4*halo+2.1*flare)+.68*flare);
    }
    return light;
}

vec3 screen(vec2 uv) { return texture(WorldColor,clamp(uv,vec2(.001),vec2(.999))).rgb; }

vec4 lens(float fire, float speed, float distance) {
    vec4 clip=WorldToClip*vec4(Center,1.);
    if(clip.w<=.001) discard;
    vec2 focus=clip.xy/clip.w;
    vec2 delta=p-focus, uv=p*.5+.5;
    ivec2 pixels=textureSize(WorldColor,0);
    vec2 offset=delta*vec2(float(pixels.x)/float(pixels.y),1.);
    float radius=length(offset);
    float edge=smoothstep(.26,1.62,radius);
    float flight=fire+76.;
    float kick=window(flight,0.,2.5,5.,14.);
    float converge=window(flight,3.,12.,57.,65.);
    float flash=window(fire,-.35,.7,1.9,6.);
    float arrival=fire-distance/speed;
    float push=window(arrival,-2.3,.8,2.,10.);
    float tail=window(arrival,2.,5.,7.,18.);

    // Distance from the view ray to the approaching spherical front, clipped by the terrain.
    float depth=texture(WorldDepth,uv).r;
    vec4 view=ClipToWorld*vec4(p,depth*2.-1.,1.);
    vec3 surface=view.xyz/view.w, ray=normalize(surface);
    vec3 origin=Center-vec3(0.,12.,0.);
    float nearest=clamp(dot(origin,ray),0.,depth<.999999?length(surface):10000.);
    float front=length(nearest*ray-origin)-speed*fire;
    float wave=smoothstep(2.,9.,fire)*(1.-smoothstep(0.,5.,arrival));
    float lip=exp(-abs(front)*.52)*wave;
    float refraction=cos(front*.38)*exp(-abs(front)*.22)*wave;

    float velocity=edge*(.058*kick+.014*converge+.077*flash+.107*push+.033*tail);
    vec2 bent=uv+delta*(refraction*.042-.012*push*radius*radius);
    vec2 stepUV=delta*velocity*.1;
    vec3 color=screen(bent)*.44;
    for(int i=1;i<=5;i++) color+=screen(bent-stepUV*float(i))*.112;
    vec2 fringe=delta*(.10*velocity+.0035*lip);
    color.r=mix(color.r,screen(bent+fringe).r,.35);
    color.b=mix(color.b,screen(bent-fringe).b,.35);

    float theta=atan(offset.y,offset.x)*40.;
    float streak=noise(vec2(theta*3.,fire*.12));
    float lines=smoothstep(.57,.9,streak)*smoothstep(.26+noise(vec2(theta,0.)),1.72,radius);
    float force=kick+.30*converge+flash+.79*push+.32*tail;
    color*=1.-min(.55,edge*force*.38);
    color+=vec3(1.,.84,.62)*(lines*force*.88+lip*.53+.12*push);
    if(converge>.001) {
        vec3 stars=starfield(offset,flight);
        color+=stars*converge*(.55+.84*edge);
    }
    // A short exposure dip immediately before the flash and again just before the wave hits.
    color*=1.-.52*window(flight,61.,65.,66.,67.)-.32*window(arrival,-5.,-3.,-2.,-.6);
    return ink(color,1.);
}

void main() {
    int kind=int(Pass.x+.5);
    float t=Pass.y, progress=Pass.z, seed=Pass.w, r=length(p), theta=atan(p.y,p.x);
    vec4 c;
    if(kind==0) {
        vec2 uv=vec2(.5+.5*p.x,.5-.5*p.y);
        vec2 px=dFdx(uv)*.30, py=dFdy(uv)*.30;
        vec4 plate=(texture(Inscription,uv-px-py)+texture(Inscription,uv+px-py)
                  +texture(Inscription,uv-px+py)+texture(Inscription,uv+px+py))*.25;
        float front=progress*1.32-.15;
        float draw=1.-smoothstep(front,front+.10,r);
        float live=band(r-front,.022)*(1.-smoothstep(.86,1.,progress));
        float lick=noise(p*24.+vec2(seed,-t*.12));
        float shimmer=.005*sin(theta*19.+t*.14+seed)+.012*(lick-.5);
        float rim=abs(r-.898-shimmer);
        float petals=min(abs(r-.48-.235*cos(4.*theta+.46)),abs(r-.48-.235*cos(4.*theta-.46)));
        float spokes=min(min(rim,petals),min(abs(r-.677),abs(r-.274)));
        float knots=pow(.5+.5*cos(theta*8.),4.);
        float burn=(.48+.96*knots)*(.58+lick);
        float fringe=exp(-abs(r-.898-shimmer*2.)*55./burn);
        float corona=exp(-rim*28.)*burn+exp(-spokes*24.)*.42;
        float hot=exp(-spokes*122.)+fringe*.78+live*.6;
        float red=(1.-smoothstep(.80,.92,r))*(.07+.10*noise(p*5.+seed));
        vec4 flame=ink(vec3(.93,.04,.008),draw*(corona*.69+red));
        flame+=glow(draw*(vec3(.95,.07,.001)*corona+vec3(1.,.72,.11)*hot));
        vec4 letters=ink(min(plate.rgb*1.3+vec3(.26,.08,.025),1.),draw*plate.a);
        c=letters+flame*(1.-letters.a*.6);
        c+=glow(vec3(1.,.77,.30)*sparks(p*16.,t)*draw);
    } else if(kind==1 || kind==7) {
        float along=.5+.5*p.y;
        float taper=sin(along*3.14159);
        float bend=sin(along*6.3+t*.12+seed*1.7)*taper*(kind==1?.46:.095);
        float x=(p.x-bend)/(.09+.91*taper);
        float thread=abs(x+.14*sin(along*10.-t*.19+seed));
        float braid=abs(x-.31*sin(along*12.+t*.22+seed));
        float streak=.38+.72*pow(.5+.5*cos(along*13.-t*.28+seed),2.);
        float halo=exp(-abs(x)*(kind==1?3.8:7.));
        float main=exp(-thread*(kind==1?14.:22.));
        vec3 col=kind==1?vec3(.045,.16,1.):vec3(1.,.43,.04);
        if(kind==1 && seed>=10.) col=.51+.49*cos(vec3(0.,2.,4.)+seed*1.09);
        vec3 lit=kind==1?vec3(.42,.92,1.):vec3(1.,.97,.68);
        vec3 ribbon=col*(halo+main)*1.50+lit*main*streak;
        if(kind==1) {
            ribbon+=lit*exp(-braid*25.)*.52;
            ribbon+=vec3(.68,.85,1.)*sparks(vec2(x*3.+seed,along*14.-t*.21),t);
        }
        if(kind==1 && seed<10.) {
            // Blue in front of orange occludes the inscriptions at the centre of each current.
            c=ink(vec3(.025,.08,.54),(.61*halo+.30*main)*taper)
                    +glow(ribbon*vec3(.61,.77,.82)*taper);
        } else c=glow(ribbon*taper);
    } else if(kind==2) {
        float spike=exp(-min(abs(p.x),abs(p.y))*39.)*exp(-r*3.);
        float base=exp(-r*4.);
        vec3 edge=seed>=2.?vec3(.93,.80,1.):vec3(.81,.14,1.);
        float star=exp(-r*9.)*2.35+spike*1.62;
        if(seed==1.) star+=base*(.9+.5*sin(t*1.7));
        c=glow(base*edge*1.6+star*vec3(1.,.98,1.));
    } else if(kind==5 || (kind==3 && seed==0.)) {
        float angle=kind==5?0.:.68-progress*2.38;
        vec2 v=mat2(cos(angle),sin(angle),-sin(angle),cos(angle))*p;
        float spoke=min(abs(v.x),abs(v.y));
        float thick=kind==5?.018:.010;
        float ring=kind==5?1.:abs(r-(.142+.248*progress))+.5*smoothstep(.78,.93,progress);
        float d=min(ring,spoke), hot=exp(-d/thick)*1.9+exp(-r*24.)*1.45;
        vec3 col=kind==5?vec3(.83,.79,1.):vec3(1.,.73,.06);
        c=glow(col*(hot+.90*exp(-d*27.)));
    } else if(kind==3) {
        vec2 uv=p;
        if(seed==1.) uv.y=(p.y+progress)*.5;
        float angle=atan(uv.y,uv.x);
        float teeth=.5+.5*sin(angle*27.+2.*sin(angle*8.)+t*.07);
        float d=abs(length(uv)-.84-.026*pow(teeth,5.));
        float w=.014+.022*pow(teeth,3.)+.026*abs(uv.y);
        c=glow(vec3(.91,.77,.83)*(band(d,w)*.94+exp(-d*29.)*.72));
    } else if(kind==4) {
        c=fireCel(t,seed);
    } else if(kind==6) {
        float rough=noise(p*83.);
        float blot=1.-smoothstep(.052,.082,r+.04*(rough-.5));
        vec3 coal=mix(vec3(.20,.14,.28),vec3(.80,.79,.83),rough);
        c=ink(mix(vec3(1.),coal,blot*(.32+.68*rough)),1.);
    } else if(kind==8) {
        float y=p.y*.5+.5;
        float s=p.x/(1.34-.72*y);
        float x=abs(s);
        float wobble=sin(s*12.+t*.038)*.42+sin(s*21.-t*.022)*.26;
        float strokes=abs(fract(s*11.8+wobble)-.5)*2.;
        float foot=.17+.35*pow(strokes,.82)+.22*noise(vec2(s*15.,t*.055));
        float d=y-foot;
        float edge=1.-smoothstep(.66,.91,x);
        float blades=smoothstep(-.04,.045,d)*edge;
        float wash=exp(-abs(d)*6.)*edge;
        c=ink(vec3(1.,.98,.87),blades)+glow(vec3(1.,.19,.025)*wash);
    } else if(kind==9 || kind==10) {
        c=atmosphere(kind==9,t,progress);
    } else if(kind==15) {
        c=lens(t,progress,seed);
    } else if(kind==14) {
        float heat=rock.z;
        if(rock.w>.5) {
            float trail=exp(-abs(p.x)*3.)*pow(.5+.5*p.y,1.65);
            c=glow(vec3(1.9,.83,.15)*trail*heat*rock.y);
        } else {
            float grain=hash(floor(p*6.));
            vec3 stone=vec3(.078,.05,.058)*(.6+.7*grain);
            float rim=smoothstep(.87,1.,max(abs(p.x),abs(p.y)));
            stone+=vec3(1.,.41,.08)*(rim*.44+rock.x*(.62+.45*grain))*heat;
            c=ink(stone,rock.y);
        }
    } else if(kind==13) {
        c=mushroom(t,progress,seed);
    } else if(kind==12) {
        float cloud=noise(p*8.+vec2(1.,-.11*t));
        float outline=.66+.086*cos(theta*5.+.7)+.058*cos(theta*8.)+.054*(cloud-.5);
        float gap=r-outline;
        float cover=1.-smoothstep(-.04,.06,gap);
        vec3 hot=mix(vec3(1.,.93,.27),vec3(1.,.34,.01),smoothstep(-.20,.03,gap));
        float white=smoothstep(2.,6.,t)*(1.-smoothstep(.25,.62,r+.12*cloud));
        c=ink(mix(hot,vec3(1.,1.,.94),white),cover)
                +glow(vec3(.84,.23,.018)*exp(-abs(gap)*10.));
    } else if(kind==11) {
        float k=floor(t*.75);
        float tear=.029*noise(vec2(p.x*13.,k*.08))+.012*sin(p.x*31.+k*.12);
        float a=abs(p.y-(.27+.28*p.x-.59*p.x*p.x+.09*sin(5.4*p.x-k*.057)+tear));
        float b=abs(p.y-(-.30-.58*p.x+.28*p.x*p.x+.15*sin(3.8*p.x+k*.062)-tear));
        float taper=1.-smoothstep(.69,1.,abs(p.x));
        float slash=min(a,b+.006+.030*sin(p.x*3.6+k*.061));
        float core=(1.-smoothstep(.010,.027,slash))*taper;
        float halo=exp(-max(slash,0.)*27.)*taper;
        c=ink(mix(vec3(1.,.76,.09),vec3(1.,1.,.91),core),.53*halo+.90*core);
    } else {
        discard;
    }
    if(max(max(c.r,c.g),max(c.b,c.a))<.002) discard;
    fragColor=c;
}
