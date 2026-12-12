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

// The first fireball folds under itself as it rises. Its outer rim turns into a
// torus, while the updraft stays connected to the crater.
float cloudShape(vec3 q, float t, float radius, float head) {
    float h=q.y-head, r=length(q.xz);
    float fold=smoothstep(13.,65.,t);
    float ball=length(vec2(r,h*1.09))-radius;
    float torus=length(vec2(r-radius*.704,h*1.46))-radius*.296;
    float dome=length(vec2(r*.55,(h-radius*.105)*1.34))-radius*.42;
    float cap=mix(ball,min(torus,dome),fold);
    float neck=clamp(q.y/head,0.,1.);
    float flare=neck*neck*neck;
    float stem=length(q.xz-vec2(2.1,1.45)*sin(neck*5.+t*.033))
             - (4.4+2.5*fold+radius*.32*flare+2.*(1.-smoothstep(-5.,12.,q.y)));
    stem=max(stem,max(h,-q.y-16.))+16.*(1.-smoothstep(15.,32.,t));
    return min(cap,stem);
}

// Turn the noise field over the lip. Larger cells define the silhouette, smaller
// ones break its edge into curling tongues. The stem convects independently.
float cloudDensity(vec3 q, float shape, float t, float radius, float head, vec2 spin) {
    float r=max(length(q.xz),.01);
    vec2 offset=vec2(r-.63*radius,q.y-head);
    vec2 rolled=mat2(spin.x,spin.y,-spin.y,spin.x)*offset;
    vec3 edge=q;
    edge.xz*=max(.15,.63*radius+rolled.x)/r;
    edge.y=rolled.y;
    vec3 updraft=q-vec3(.085*t,.52*t,0.);
    updraft.xz+=2.6*sin(vec2(updraft.y*.14,updraft.y*.095+1.57));
    float rim=smoothstep(.3,.68,r/radius)*smoothstep(-.59,-.29,offset.y/radius);
    vec3 field=mix(updraft,edge,rim);
    float scale=min(radius,38.);
    float grain=1./(4.+scale*.33);
    float n=.51*volumeNoise(field*grain)+.28*volumeNoise(field*(2.21*grain)+8.)
           +.16*volumeNoise(updraft*.42)+.05*volumeNoise(updraft*.93);
    float erosion=18.*smoothstep(180.,256.,t);
    return shape+(n-.5)*(.61*scale+1.5)+erosion;
}

vec4 mushroom(float t,float radius,float head) {
    float depth=texture(WorldDepth,p*.5+.5).r;
    vec4 view=ClipToWorld*vec4(p,2.*depth-1.,1.);
    vec3 surface=view.xyz/view.w;
    vec3 ray=normalize(surface), eye=-Center;
    float extent=radius+14.;
    vec3 inv=1./(ray+vec3(.0000001));
    vec3 a=(vec3(-extent,-24.,-extent)-eye)*inv;
    vec3 b=(vec3(extent,head+extent,extent)-eye)*inv;
    vec3 lo=min(a,b),hi=max(a,b);
    float begin=max(0.,max(lo.x,max(lo.y,lo.z)));
    float end=min(hi.x,min(hi.y,hi.z));
    if(depth<.999999) end=min(end,length(surface));
    if(begin>=end) return vec4(0.);

    float side=length(eye.xz);
    float nearby=1.-smoothstep(31.,57.,side);
    float inside=nearby*smoothstep(3.+side*.235,10.+side*.29,t)
                       *(1.-smoothstep(31.,59.,t)*smoothstep(11.,30.,side));
    float spinAngle=.024*t;
    vec2 spin=vec2(cos(spinAngle),sin(spinAngle));
    vec3 sun=normalize(vec3(-.55,.72,.51));
    float sunset=1.-smoothstep(43.,173.,t);
    float flash=1.-smoothstep(1.,24.,t);
    float stride=clamp(radius*.055,.47,1.35);
    vec4 sum=vec4(0.);
    float at=begin;
    for(int i=0;i<72;i++) {
        if(at>=end || sum.a>.984) break;
        vec3 q=eye+ray*at;
        float shape=cloudShape(q,t,radius,head);
        float margin=2.5+min(radius,38.)*.31;
        if(shape>margin) { at+=max(stride,(shape-margin)*.72); continue; }
        float d=cloudDensity(q,shape,t,radius,head,spin);
        if(d>1.3) { at+=max(stride,(d-1.)*.49); continue; }
        float stepSize=min(stride,end-at);
        // Leave breathing room around an observer caught in the plume. Rays towards
        // the ceiling still see a dense underside, shallow rays see the far wall.
        float mist=smoothstep(.35,3.+inside*14.,at);
        // From inside, light comes through the opposite, turbulent skin of the flame.
        float skin=mix(1.,smoothstep(-5.2,-1.2,d),inside);
        float absorb=1.-exp(-max(0.,1.3-d)*stepSize*.25*mist*skin);
        vec3 lightSample=q+sun*3.65;
        float shadow=cloudDensity(lightSample,cloudShape(lightSample,t,radius,head),t,radius,head,spin);
        float lit=smoothstep(-.61,.91,(shadow-d)/3.65);
        float belly=1.-smoothstep(-.32,.46,(q.y-head)/radius);
        float gas=volumeNoise(q*.098-vec3(.03*t,.032*t,0.));
        float billow=volumeNoise(q*.203+vec3(gas*.75,-.067*t,1.6));
        float shade=lit*(1.-.39*belly);
        vec3 smoke=mix(vec3(.093,.062,.097),vec3(.43,.32,.34),smoothstep(.03,.41,shade));
        smoke=mix(smoke,vec3(.84,.74,.67),smoothstep(.48,.91,shade));
        float seam=exp(-abs(gas+.19*billow-.64)*38.);
        float flicker=volumeNoise(q*.42+vec3(billow,-t*.093,.3));
        float fuel=.51*gas+.48*billow+.14*flicker+.132*belly+.10*flash-.011*shape-.15*lit-.125;
        fuel+=.123*seam-.57*(1.-sunset);
        vec3 col=mix(smoke,vec3(.60,.048,.026),smoothstep(.19,.28,fuel));
        col=mix(col,vec3(1.,.17,.014),smoothstep(.31,.38,fuel));
        col=mix(col,vec3(1.11,.46,.036),smoothstep(.415,.46,fuel));
        col=mix(col,vec3(1.2,.83,.11),smoothstep(.49,.54,fuel));
        col=mix(col,vec3(1.28,1.06,.49),smoothstep(.59,.65,fuel));
        col=mix(col,vec3(1.28,1.20,.96),smoothstep(.735,.81,fuel));
        col+=vec3(.79,.31,.068)*sunset*seam*(.33+.67*belly);
        sum+=(1.-sum.a)*vec4(col,1.)*absorb;
        at+=stride;
    }
    float canopy=smoothstep(.035,.49,ray.y);
    float open=inside*(1.-.99*canopy);
    return sum*Alpha*(1.-open*(.83-.18*smoothstep(17.,42.,side)));
}

// Intersect a low annulus of rolling dust with the eye ray. The lip hugs the
// shock and breaks up against the terrain. A second, slower bank settles at the rim.
vec4 dustFront(vec3 ray,float limit,float radius,float t,float height,float intensity) {
    float a=dot(ray.xz,ray.xz);
    float b=dot(ray.xz,Center.xz);
    float c=dot(Center.xz,Center.xz)-radius*radius;
    float disc=b*b-a*c;
    if(disc<0. || a<.0001 || intensity<.01) return vec4(0.);
    float at=(b+(c>0.?-1.:1.)*sqrt(disc))/a;
    if(at<.05 || at>=limit) return vec4(0.);
    vec3 pos=ray*at-Center;
    vec2 uv=vec2(dot(pos.xz,vec2(.17,.13)),pos.y*.28-t*.098);
    float billow=.57*noise(uv)+.31*noise(uv*2.7)+.12*noise(uv*7.8);
    float h=(pos.y+.55)/height;
    float gap=h-.5*billow-.82*billow*billow;
    float alpha=(1.-smoothstep(-.27,.13,gap))*smoothstep(-.55,-.16,h)*smoothstep(.2,3.,at);
    float edge=exp(-abs(gap)*15.);
    vec3 dirt=mix(vec3(.19,.095,.137),vec3(.92,.51,.20),smoothstep(.3,.75,billow));
    vec3 rim=mix(vec3(1.3,.91,.42),vec3(.77,.52,.41),smoothstep(32.,66.,t));
    return ink(dirt+rim*edge,alpha*intensity)+glow(rim*edge*intensity*.28);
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
    float r=length(Across), bloom=1.-exp(-t/9.);
    vec3 origin=Center+vec3(0.,4.+r*.84*smoothstep(12.,77.,t),0.);
    float distanceAlong=dot(origin,ray);
    vec3 gap=ray*max(0.,distanceAlong)-origin;
    float glowRadius=max(1.,r*bloom);
    float corona=exp(-dot(gap,gap)/(glowRadius*glowRadius*.72));
    float hide=smoothstep(max(1.,distanceAlong-glowRadius*.85),max(2.,distanceAlong-.43*glowRadius),length(surface));
    float power=(1.-smoothstep(30.,98.,t))*bloom;
    float close=smoothstep(18.,69.,length(Center.xz));
    vec3 light=vec3(1.17,.24,.065)*corona*hide*power*mix(.16,1.,close);
    float limit=depth<.999999?length(surface):10000.;
    float shock=smoothstep(2.,9.,t)*(1.-smoothstep(31.,48.,t));
    float bank=smoothstep(13.,27.,t)*(1.-smoothstep(53.,108.,t));
    vec4 dust=dustFront(ray,limit,r*(.79+.39*smoothstep(13.,91.,t)),t,6.4,bank*.84);
    vec4 rim=dustFront(ray,limit,Pass.w*t,t,3.7,shock*.88);
    dust=rim+dust*(1.-rim.a);
    // Most embers are geometry. Keep a fine layer of distant, wind-blown sparks.
    float ash=smoothstep(8.,33.,t)*(1.-smoothstep(84.,133.,t));
    vec2 drift=(ray.xz+ray.y*vec2(.47,.89))*(29.-.091*t)+vec2(t*.083,-t*.084);
    light+=vec3(.62,.31,.085)*sparks(drift,t)*ash*hide*(.43+sqrt(corona));
    if(depth<.999999) {
        vec3 d=surface-Center;
        float dist=length(d.xz);
        float field=1.-smoothstep(progress-.7,progress+2.5,dist);
        float height=1.-smoothstep(6.,31.,abs(d.y+4.));
        float flame=noise(d.xz*.76+vec2(0.,t*.044));
        float edge=exp(-abs(dist-progress)*.48);
        float heat=.28+.47*flame+.35*edge;
        float embers=1.-smoothstep(23.,94.,t);
        light+=power*vec3(.34,.087,.019)*exp(-dot(d,d)/(r*r*1.26))*smoothstep(4.,21.,length(surface));
        light+=vec3(.69,.24,.047)*heat*height*field*embers;
        light+=vec3(.98,.32,.045)*edge*height*(1.-smoothstep(22.,57.,t));
        float gust=exp(-abs(dist-Pass.w*t)*.45)*(1.-smoothstep(34.,56.,t));
        light+=vec3(.68,.44,.25)*gust*height*(.25+flame);
    }
    return dust+glow(light*(1.-.83*dust.a));
}

float window(float t, float a, float b, float c, float d) {
    return smoothstep(a,b,t)*(1.-smoothstep(c,d,t));
}

// A sparse gold field behind the tiers as they unfold.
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
        vec3 color=mix(vec3(1.,.36,.045),vec3(1.,.86,.54),pick);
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
    float converge=window(flight,7.,17.,31.,54.);
    float flash=window(fire,-.35,.7,1.9,6.);
    float arrival=fire-distance/speed;
    float push=window(arrival,-2.3,.8,2.,10.);
    float tail=window(arrival,2.,5.,7.,18.);

    // Distance from the view ray to the approaching spherical front, clipped by the terrain.
    float depth=texture(WorldDepth,uv).r;
    vec4 view=ClipToWorld*vec4(p,depth*2.-1.,1.);
    vec3 surface=view.xyz/view.w, ray=normalize(surface);
    vec3 origin=Center-vec3(0.,4.,0.);
    float nearest=clamp(dot(origin,ray),0.,depth<.999999?length(surface):10000.);
    float front=length(nearest*ray-origin)-speed*fire;
    float wave=smoothstep(2.,9.,fire)*(1.-smoothstep(0.,5.,arrival));
    float lip=exp(-abs(front)*.52)*wave;
    float refraction=cos(front*.38)*exp(-abs(front)*.22)*wave;

    float visible=depth>=.999999?1.:smoothstep(.54,.90,length(surface)/max(1.,distance));
    if(visible<=.001) discard;
    float velocity=edge*(.003*converge+.033*flash+.117*push+.025*tail);
    vec2 bent=uv+delta*(refraction*.065-.009*push*radius*radius);
    vec2 stepUV=delta*velocity*.13;
    vec3 color=screen(bent)*.44;
    for(int i=1;i<=5;i++) color+=screen(bent-stepUV*float(i))*.112;
    vec2 fringe=delta*(.074*velocity+.0055*lip);
    color.r=mix(color.r,screen(bent+fringe).r,.42);
    color.b=mix(color.b,screen(bent-fringe).b,.42);
    float force=.16*converge+flash+.81*push+.22*tail;
    color*=1.-min(.52,edge*force*.36);
    color+=vec3(1.,.88,.72)*(lip*.73+.075*push);
    if(converge>.001) color+=starfield(offset,flight)*converge*(.058+.11*edge);
    color*=1.-.67*window(flight,60.,64.,66.,67.)-.17*window(arrival,-4.,-2.5,-1.8,-.7);
    return ink(color,visible);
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
    } else if(kind==16) {
        float h=.5+.5*p.y;
        float width=mix(1.,progress,h);
        float u=h*progress/width;
        float x=p.x/width;
        float shape=sin(3.14159*u);
        float jitter=(noise(vec2(19.*u,t*.21))-.5)*shape;
        float strand=x+.27*shape+.091*jitter;
        float twist=sin(11.*u-.32*t)*shape;
        float wing=abs(strand-.71*twist);
        float vein=abs(strand+.48*twist+.11*jitter);
        float thread=band(strand,.024);
        float braid=.67*band(wing,.009)+.54*band(vein,.009);
        float light=exp(-abs(strand)*7.)+.25*exp(-wing*15.);
        c=glow(vec3(1.,.103,.012)*light+vec3(1.,.66,.13)*braid+vec3(1.,1.,.85)*thread);
    } else if(kind==17) {
        float h=.5+.5*p.y;
        float k=floor(t*1.5);
        float crack=noise(vec2(h*26.,k*.047))-.5;
        float turn=17.*h+t*.18;
        float sheath=sin(turn)*.22+.12*crack;
        float x=p.x+.067*crack;
        float a=abs(x),taper=1.-smoothstep(.78,1.,h);
        float ripple=noise(vec2(9.*p.x,h*6.+.22*t));
        float core=band(x,.030+.094*progress+.025*ripple);
        float coil=band(abs(x+sheath),.009)+.71*band(abs(x-.84*sheath),.014);
        float thunder=exp(-a*(6.2-2.7*progress))*(.93+.53*ripple);
        vec3 color=vec3(1.15,.103,.025)*thunder+vec3(1.,.62,.10)*coil*.65;
        c=glow((color+vec3(1.32,1.12,.94)*core)*taper);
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
        vec3 lit=kind==1?vec3(.42,.92,1.):vec3(1.,.97,.68);
        vec3 ribbon=col*(halo+main)*1.50+lit*main*streak;
        if(kind==1) {
            ribbon+=lit*exp(-braid*25.)*.52;
            ribbon+=vec3(.68,.85,1.)*sparks(vec2(x*3.+seed,along*14.-t*.21),t);
        }
        if(kind==1) {
            // Blue in front of orange occludes the inscriptions at the centre of each current.
            c=ink(vec3(.025,.08,.54),(.61*halo+.30*main)*taper)
                    +glow(ribbon*vec3(.61,.77,.82)*taper);
        } else c=glow(ribbon*taper);
    } else if(kind==2) {
        float spike=exp(-min(abs(p.x),abs(p.y))*39.)*exp(-r*3.);
        float base=exp(-r*4.);
        vec3 edge=seed==4.?vec3(1.,.28,.04):seed>=2.?vec3(.93,.80,1.):vec3(.81,.14,1.);
        float star=exp(-r*9.)*2.35+spike*1.62;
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
        float ripple=noise(vec2(uv.x*8.+t*.11,uv.y*4.));
        float d=length(uv)-.84-.019*sin(3.*angle+t*.07)-.011*ripple;
        float cut=sin(angle*3.+t*.08)+.35*sin(angle*7.+t*.14);
        float width=.004+.009*ripple+.01*abs(uv.y);
        float veil=band(d,width)+.44*band(d+.045,width*.41)*smoothstep(.45,.81,ripple);
        float fade=smoothstep(-.82,.13,cut)*(progress<0.?.34:1.);
        c=glow(vec3(.98,.90,.81)*fade*(veil+.48*exp(-abs(d)*27.)));
    } else if(kind==4) {
        c=fireCel(t,seed);
    } else if(kind==6) {
        float rough=noise(p*54.);
        float dist=r+.009*(rough-.5)+.014*sin(theta*7.)+.013*sin(theta*11.);
        float corona=smoothstep(.052,.069,dist);
        float blade=exp(-abs(p.y+.029*p.x)*390.)+exp(-abs(p.x-.18*p.y)*235.);
        vec3 neg=mix(vec3(.014,.004,.033),vec3(1.,.96,.82),corona);
        c=ink(neg+vec3(.94,.67,.37)*blade,.96);
    } else if(kind==8) {
        float h=p.y*.5+.5;
        float q=p.x+.17*sin(h*3.14)*sin(seed);
        float drag=noise(vec2(seed+h*13.-t*.46,p.x*5.));
        float filaments=noise(vec2(seed+h*5.-t*.31,p.x*19.));
        float tip=smoothstep(0.,.21,h)*(1.-smoothstep(.71,1.,h));
        float width=.013+.205*(1.-h)*tip;
        float thread=exp(-abs(q)/width)*tip;
        float grit=smoothstep(.53,.69,drag*.42+filaments*.58)
            *smoothstep(.05,.24,h)*(1.-smoothstep(.14,.72,abs(q)))*(1.-smoothstep(.62,1.,h));
        float heat=1.-smoothstep(3.,18.,t);
        vec3 burnt=mix(vec3(.33,.074,.033),vec3(1.,.59,.081),heat);
        c=ink(burnt,.73*grit+.77*thread)+glow(vec3(1.33,.74,.17)*thread*(.55+.84*heat));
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
        float jitter=noise(vec2(theta*16.,floor(t*1.5)));
        float lengthen=pow(.5+.5*cos(13.*theta+3.*jitter),6.)*.34;
        float edge=r-.36-.11*jitter-lengthen;
        float flash=(1.-smoothstep(-.035,.015,edge))*(1.-smoothstep(.21,.87,r));
        c=glow(vec3(1.,.76,.21)*(flash+exp(-abs(edge)*29.)*.75));
    } else if(kind==11) {
        float k=floor(t*.75);
        float fork=noise(vec2(p.x*31.,k*.123))-.5;
        float tear=.09*noise(vec2(p.x*8.,k*.11))+.033*fork;
        float a=abs(p.y-(.27+.28*p.x-.59*p.x*p.x+.09*sin(5.4*p.x-k*.057)+tear));
        float b=abs(p.y-(-.30-.58*p.x+.28*p.x*p.x+.15*sin(3.8*p.x+k*.062)-tear));
        float taper=1.-smoothstep(.65,.99,abs(p.x));
        float slash=min(a,b+.004+.012*sin(p.x*3.6+k*.31));
        float core=(1.-smoothstep(.003,.013,slash))*taper;
        float halo=exp(-max(slash,0.)*42.)*taper;
        float pulse=.73+.27*cos(k*1.46);
        c=ink(mix(vec3(1.,.62,.055),vec3(1.,1.,.88),core),(.59*halo+.98*core)*pulse);
    } else {
        discard;
    }
    if(max(max(c.r,c.g),max(c.b,c.a))<.002) discard;
    fragColor=c;
}
