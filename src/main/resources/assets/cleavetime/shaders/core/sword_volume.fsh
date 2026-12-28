#version 150
uniform sampler2D Sampler0; // scene depth
uniform sampler2D Sampler1; // seamless, independent octave fields
uniform mat4 ClipToWorld;
uniform int Kind;           // held blade, travelling wake, landing, charge
uniform vec3 Origin, Axis, Across;
uniform vec4 Params;        // length/height, age (gold path: distance left), flow clock, strength
uniform vec3 Style;
in vec2 uv;
out vec4 fragColor;

const vec3 amber=vec3(1.0,.39,.045), gold=vec3(1.0,.77,.15), ivory=vec3(1.0,.995,.90);
const vec3 red=vec3(.99,.035,.16), violet=vec3(.47,.065,.84), pink=vec3(1.0,.72,.95);
float sat(float x){return clamp(x,0.,1.);}
float fade(float a,float b,float x){return 1.-smoothstep(a,b,x);}
float sq(float x){return x*x;}
vec3 world(vec2 u,float depth){
    vec4 p=ClipToWorld*vec4(u*2.-1.,depth*2.-1.,1.);
    return p.xyz/p.w;
}
vec3 basis(vec3 p){return vec3(dot(p,Across),dot(p,cross(Axis,Across)),dot(p,Axis))/vec3(Style.z,Style.z,Kind==2?Style.z:1.); }
float hash(vec2 p){return fract(52.9829189*fract(dot(p,vec2(.06711056,.00583715))));}
vec3 flow(vec3 q,float time){
    vec2 cut=q.xy*.053+vec2(q.z*.027,-q.z*.057+time*.020);
    vec3 coarse=texture(Sampler1,cut).rgb;
    vec2 fold=q.xy*.155+vec2(q.z*.088,-q.z*.112+time*.043)+coarse.rg*.23;
    return .66*coarse+.34*texture(Sampler1,fold).gbr;
}
vec2 box(vec3 ro,vec3 rd,vec3 low,vec3 high){
    vec3 safe=vec3(rd.x<0.?-1.:1.,rd.y<0.?-1.:1.,rd.z<0.?-1.:1.)/max(abs(rd),vec3(.00001));
    vec3 a=(low-ro)*safe,b=(high-ro)*safe;
    vec3 nearV=min(a,b), farV=max(a,b);
    return vec2(max(max(nearV.x,nearV.y),nearV.z),min(min(farV.x,farV.y),farV.z));
}
// A straight view down the sword and a grazing view of the same skin use the same density.
float bladeWidth(float s,float sweep,bool dark){
    s=max(s,0.);
    float raised=dark?.115+19.*pow(sat(s/142.),.83):.10+24.*pow(sat(s/176.),.88);
    float fallen=dark?.15+1.72*smoothstep(.3,10.,s)+.040*min(s,60.)
                     :.13+1.49*smoothstep(.3,10.,s)+.031*min(s,72.);
    return mix(raised,fallen,sat(sweep));
}
// Each slice of the strike is picked up by the moving front as it passes that slice.
float cutFeed(float s,float head,float age){
    float ahead=smoothstep(0.,7.6,s-head);
    return (1.-smoothstep(-.3,5.8,head-s))*(1.-(.25+.43*ahead)*smoothstep(.06,1.65,age));
}
vec4 blade(vec3 p,float t,float len,bool dark,float sweep){
    float u=sat(p.z/max(len,.08)), r=length(p.xy);
    if(sweep<-.5) {
        float a=atan(p.y,p.x), w=.09+.14*sin(3.1416*u)+.026*cos(2.*a-p.z*9.+t*.30);
        float d=r/max(.045,w);
        float wrap=.5+.5*cos(a*2.-u*10.8+t*.40);
        float lap=exp(-sq((d-.93)/.26))*smoothstep(.04,.77,wrap);
        float edge=fade(.45,1.18,d), fadeEnd=fade(.91,1.04,u)*smoothstep(-.06,.08,p.z);
        return vec4(mix(vec3(1.,.69,.11),ivory,sat(.64*edge+.91*lap)),(edge+lap*2.3)*fadeEnd);
    }
    float width=bladeWidth(p.z,sweep,dark);
    // The cut remains long. Its distal edge breaks into a thin, hot score ahead of the heavy crest.
    float chisel=1.-.71*smoothstep(.84,1.012,u);
    float leading=1.-.82*smoothstep(.71,1.,u);
    width*=mix(leading,chisel,sat(sweep));
    if(Kind==4)
        width*=1.-.61*smoothstep(.08,1.65,Params.y)*smoothstep(.1,9.,p.z-Style.y);
    // Even at maximum edge noise, the last rib is below 3e-8 here.
    if (r>4.4*width || p.z<=-.16 || (Kind==4 && Style.y-p.z>=5.8))return vec4(0.);
    vec3 n=flow(vec3(p.xy*.78,p.z*.69),t);
    float a=atan(p.y,p.x), jets=cos(4.*a+4.*n.g-.044*p.z+t*.16);
    float edge=width*(.71+.32*n.r+.10*jets);
    float d=r/edge;
    float envelope=smoothstep(-.16,.18,p.z)*fade(.94,1.02,u);
    float shell=fade(.48,1.17,d)*(.56+.44*n.g);
    float ribs=exp(-5.8*abs(d-(.42+.38*n.b+.1*jets)));
    float density=envelope*(.64*shell+.85*ribs+.16*exp(-1.3*d*d));
    vec3 col;
    if(dark) {
        float edgeMark=abs(abs(p.x)/width-.46-.07*sin(p.z*.12-t*.26));
        float seam=exp(-15.*edgeMark)*fade(.17,.81,abs(p.y)/width);
        float cut=jets+3.3*(n.r-.50);
        col=mix(vec3(.028,.007,.046),vec3(.45,.008,.14),smoothstep(-.20,.30,cut));
        col=mix(col,vec3(.98,.045,.21),smoothstep(.71,.86,cut));
        col=mix(col,vec3(1.,.93,.98),sat(2.5*seam));
    } else {
        float stroke=sin(a*3.+p.z*.067-t*.20+2.45*n.g);
        float leaf=smoothstep(-.32,-.10,stroke+.46*(1.-d));
        col=mix(vec3(.88,.29,.034),gold,.21+.73*leaf);
        col=mix(col,ivory,sat(1.42*fade(.10,.52,d)+.76*leaf*ribs));
    }
    return vec4(col,density/(.72+width*.36));
}
// Resolve the fast, narrow edges on the blade once per ray. Spacing the strokes
// in sqrt(length) keeps them short near the guard and long towards the sky.
// The laid-down cut carries the same current until its travelling front passes.
vec4 movingBevel(vec3 p,float len,float clock,float sweep,bool dark){
    float s=p.z,u=sat(s/len);
    float w=bladeWidth(s,sweep,dark)
           *mix(1.-.82*smoothstep(.71,1.,u),1.-.71*smoothstep(.84,1.012,u),sweep);
    float live=smoothstep(.20,1.8,s)*fade(.90,1.,u);
    if(Kind==4){
        w*=1.-.61*smoothstep(.08,1.65,Params.y)*smoothstep(.1,9.,s-Style.y);
        live*=cutFeed(s,Style.y,Params.y);
    }
    float r=length(p.xy)/w;
    if(r>1.32 || live<.002)return vec4(0.);
    float a=atan(p.y,p.x+.00001);
    // Complete turns on the wrapped flow clock avoid a jump during a long hold.
    float flowPhase=6.2831853*fract(clock/32.);
    float z=sqrt(max(0.,s))*(1.54+.36*sweep);
    float shear=sin(a+z-flowPhase)+.28*cos(2.*a-1.78*z+2.*flowPhase);
    float skim=sin(3.*a+2.73*z-3.*flowPhase);
    float tip=smoothstep(.11,.86,.60*shear+.56*skim);
    float rim=.72+.19*shear+.074*skim;
    float slice=fade(.018,.028+.104*tip,abs(r-rim))*tip;
    float stroke=fade(.03,.12,abs(r-.53+.21*shear))*(.78+.22*skim);
    if(dark){
        float fork=abs(r-.24-.028*shear);
        float white=fade(.058,.108+.023*skim,fork);
        vec3 face=mix(vec3(.94,.009,.088),vec3(1.21,1.17,1.19),white);
        float band=fade(.31,.50,r);
        float ink=fade(.020,.13+.11*tip,abs(r-rim))*(.69+.31*tip);
        vec3 wake=mix(vec3(.026,.005,.046),vec3(.47,.046,.69),stroke);
        return vec4(mix(wake,face,band),live*sat(band+ink+.55*stroke));
    }
    float band=fade(.38,.74+.11*shear,r);
    vec3 pigment=mix(vec3(1.,.44,.017),vec3(1.16,.97,.057),band);
    vec3 face=mix(pigment,vec3(1.19,1.15,.91),sat(slice+.94*stroke));
    return vec4(face,live*sat(.78*band+stroke+.96*slice));
}
// The white-hot core is continuous along the caster's aim. Terrain contact has its own mesh and clock.
float goldPoint(float remaining){
    float loaded=smoothstep(2.,8.,Style.z);
    return 1.-.93*loaded*fade(0.,1.72*Style.z,remaining);
}
vec4 goldBeam(vec3 p,float clock,float remaining,float front,float closeView){
    float s=p.z+Style.y, behind=front-p.z;
    if (p.z<0. || behind<0.) return vec4(0.);
    float feed=mix(1.,smoothstep(0.,3.6,p.z),smoothstep(0.,1.2,Style.y));
    float fled=smoothstep(.3,10.,s);
    float broad=smoothstep(3.,12.,Style.z);
    float bevel=mix(.30+.70*smoothstep(0.,2.2,behind),
                    .10+.90*sat(behind/9.4),broad);
    float radius=(.10+1.04*fled)*bevel*(.06+.94*feed);
    // Give the foreshortened wave a point even when its width exceeds
    // its length. The last packet runs into the splash without a blunt cap.
    float taper=goldPoint(remaining+behind);
    radius*=taper;
    vec2 xy=p.xy/vec2(radius,radius*mix(.76,.29,broad));
    float d=length(xy), a=atan(xy.y,xy.x), downstream=s-4.6*clock;
    vec3 n=flow(vec3(1.2*xy,downstream*.49),clock*.43);
    float fold=sin(2.*a+.12*downstream+2.2*n.g);
    float edge=.88+.17*fold+.10*n.r;
    float slab=fade(edge-.16,edge+.11,d);
    float line=1.-smoothstep(.055,.17,abs(d-(.55+.25*fold)));
    float spine=exp(-5.*dot(xy,xy));
    float amberFace=smoothstep(-.59,-.26,fold+n.r*.43);
    vec3 col=mix(vec3(.93,.29,.026),vec3(1.,.83,.29),amberFace);
    col=mix(col,ivory,sat(1.42*spine+.88*line));

    // The wave travels in world blocks, while basis() already scales its
    // cross section by power. At high charge spend that growth on a long
    // swept-back lip, keeping the vertical silhouette for the actual impact.
    float run=mix(6.4,19.,broad);
    float rake=sat(behind/run);
    float shoulder=smoothstep(0.,.33,rake)*fade(.33,1.,rake);
    float crest=sin(3.14159*rake)*(.30+.70*rake);
    float wedge=rake*fade(.64,.99,rake)*(1.05+.18*fold+.14*n.g);
    float lift=mix(crest,wedge,broad)*(.45+4.65*fled)*sqrt(taper)
               /mix(1.,sqrt(Style.z)*1.42,broad);
    float crown=p.y/max(.035,lift), width=taper*(.14+.91*shoulder)*(1.-.73*sat(crown));
    float bias=.16*sin(1.17*behind+.34*clock)*sat(crown);
    float across=abs(p.x-bias)/width;
    float knife=fade(.40,1.15,across)*smoothstep(-.10,.13,crown)*fade(.66,1.02,crown)
              *smoothstep(.04,.6,lift)*feed;
    float incision=exp(-sq((crown-(.71+.13*fold))/.12))*fade(.62,1.26,across);
    float bladeLight=knife*(.85+.85*incision);
    // A broken amber underside leaves the white cutting edge readable.
    float lip=exp(-sq((crown-.82-.07*fold)/.085))*fade(.36,.96,across);
    bladeLight+=broad*lip*feed*smoothstep(.04,.26,lift);
    float mass=slab*(.70+.88*line)+1.32*spine;
    vec3 hot=mix(gold,ivory,sat(.40+.57*incision+.60*fade(.08,.61,across)));
    hot=mix(hot,mix(vec3(1.,.44,.025),ivory,sat(.24+lip+incision+.48*crown)),broad);
    // When looking into an overcharged stroke, separate the upright white
    // cutter from its wide translucent mantle. Broadside keeps the full slab.
    if(closeView>.001){
        float keel=abs(xy.x+.075*(n.g-.5))/(.11+.10*sat(xy.y+.45));
        float edgeLight=exp(-sq(keel));
        float rakeLine=sin(30.*a+1.8*fold+4.*n.b+.17*downstream);
        float glint=smoothstep(.87,.99,rakeLine)*smoothstep(.16,.63,d)*smoothstep(.33,.62,n.r);
        mass*=mix(1.,.045+.05*line+.14*glint+1.45*edgeLight,closeView);
        bladeLight*=mix(1.,.24+1.08*fade(.08,.36,across),closeView);
        vec3 mantle=mix(vec3(.90,.235,.022),gold,sat(.33*line+.45*n.b+1.15*glint));
        col=mix(col,mix(mantle,ivory,sat(1.6*edgeLight)),closeView);
    }
    return vec4((col*mass+hot*bladeLight)/max(.0001,mass+bladeLight),
                (mass+bladeLight)*feed*smoothstep(0.,.25,behind));
}
// Two pale cutting edges ride a dense, ink-dark stream. The ground wake is sampled on the actual terrain.
vec4 path(vec3 p,float t,float len,bool dark,float axial){
    if(!dark)return goldBeam(p,Params.z,t,len,axial);
    float s=p.z+Style.y,left=len-p.z;
    if(p.z<0. || left<0.)return vec4(0.);
    float rear=mix(1.,smoothstep(0.,3.6,p.z),smoothstep(0.,1.2,Style.y));
    float f=smoothstep(.5,18.,s);
    float rad=(.080+1.74*f)*(.22+.78*smoothstep(0.,2.4,left))*(.06+.94*rear);
    vec2 q=p.xy/(rad*vec2(1.,mix(.63,.87,axial)));
    float d=length(q);
    if(d>2.55)return vec4(0.);
    vec3 n=flow(vec3(q*2.1,(s-3.8*t)*.64),t);
    float a=atan(q.y,q.x);
    float hook=sin(a*3.+(s-4.2*t)*.145+2.65*(n.r-.5));
    float edge=.95+.18*hook+.18*sin(5.*a-.19*s+t*.41);
    float husk=fade(edge-.14,edge+.08,d);
    float fissure=abs(abs(q.x+.05*sin(.25*s-.54*t))-(.31+.08*n.r));
    float seam=exp(-12.*fissure)*fade(.13,.66,abs(q.y-.3*q.x));
    float razor=1.-smoothstep(.035,.12,abs(d-edge));
    float tear=sin(3.*a+.28*(s-3.2*t)+3.2*n.b);
    vec3 col=mix(vec3(.017,.008,.04),vec3(.26,.014,.19),smoothstep(-.55,.26,tear));
    col=mix(col,red,smoothstep(.49,.72,tear)*(.29+.71*d));
    col=mix(col,vec3(.86,.11,.36),razor*(.23+.56*smoothstep(.12,.81,tear)));
    col=mix(col,vec3(1.,.94,.99),sat(2.4*seam));
    // From behind, overlapping folds otherwise hide the cutting edges in
    // two blunt black lobes. Let the rails shine through the ink end-on.
    float fork=abs(q.x+.11*(n.b-.5))-.22*max(0.,q.y+.80);
    float width=.045+.058*smoothstep(-.8,.42,q.y)+.042*n.g;
    float rail=fade(.32*width,width,abs(fork))*fade(.68,1.18,abs(q.y));
    vec3 edgeOn=mix(vec3(.36,.009,.052),red,fade(.07,.59,abs(fork)));
    edgeOn=mix(edgeOn,vec3(1.,.97,1.),rail);
    col=mix(col,edgeOn,axial);
    // Once the front reaches the ground, the rear of the current empties first.
    // This exposes the growing amber core to the caster looking straight down the beam.
    float air=exp(-sq((d-1.14)/.52))*(.016+.041*f)*rear;
    float mass=(husk*(.89+.78*seam)+.57*razor)*rear;
    mass*=mix(1.,.04+.95*fade(.10,.45,abs(fork))+rail,axial);
    float density=air+mass;
    return vec4((col*mass+vec3(.81,.033,.29)*air)/max(.0001,density),density*smoothstep(-.20,.35,left));
}
// A fast thin leading tongue is followed by a heavier sheet. Both gain height from the point of contact.
vec4 goldenLanding(vec3 p,float t){
    float y=p.z;
    float base=y+Style.y;
    if(base<-.82)return vec4(0.);
    float h=max(0.,y), local=t-h*.105;
    if(h>=105. || local>=43. || dot(p.xy,p.xy)>sq(16.))return vec4(0.);
    float free=smoothstep(8.,25.,local);
    float wall=2.55+.019*h+(.68+2.45*free)*pow(smoothstep(.20,1.,h/57.),1.35);
    wall+=.83*exp(-.93*max(base,0.));
    vec2 xy=p.xy/wall;
    float r=length(xy);
    if(r>1.82)return vec4(0.);
    float adv=y-7.2*t, a=atan(xy.y,xy.x);
    vec3 n=flow(vec3(xy*3.6,adv*.46),t*.56);
    float fold=sin(3.*a+.074*adv+2.75*(n.g-.5)+.41*sin(.14*adv-2.*a));
    float lamina=smoothstep(-.54,.21,fold+1.45*(n.b-.5));
    // Every azimuth has its own pointed front. Light enters from the foot before the mantle follows.
    float speed=7.8+3.55*fold, head=max(0.,t-.25-.54*(1.-lamina))*speed;
    float slender=clamp((head-h)/(3.2+.12*h),0.,1.);
    float tipWidth=mix(.13,1.,smoothstep(0.,1.,slender));
    float d=r/max(.12,tipWidth);
    float lip=.77+.15*fold+.09*(n.r-.49);
    float sheet=exp(-sq((d-lip)/(.11+.065*free)));
    float live=smoothstep(-.15,1.15,head-h)*smoothstep(.08,1.44,t);
    float face=fade(.35,.92,d)*(.32+.68*lamina)*fade(13.,26.,local);
    float line=exp(-sq((d-(.47+.18*fold))/.092));
    float roll=.5+.5*cos(.20*adv+2.9*a+2.0*n.g);
    float frayed=mix(1.,smoothstep(.31,.69,n.g+.22*fold),smoothstep(13.,32.,local));
    float skin=live*((sheet*(.24+1.02*lamina)+line*.47)*frayed*fade(25.,43.,local)+face);
    // A material highlight runs up each edge. The dying column becomes separate glowing strands.
    vec3 metal=mix(vec3(1.,.52,.028),vec3(1.24,1.09,.08),lamina);
    metal=mix(metal,ivory,sat(.88*line+.57*sheet*lamina+.22*roll*face));
    vec2 pilot=xy-vec2(.13*sin(.12*adv),.10*cos(.10*adv));
    float pilotHeight=max(0.,t)*14.7;
    float tip=fade(pilotHeight-3.,pilotHeight+.15,h);
    float lead=exp(-20.*dot(pilot,pilot))*smoothstep(.04,.80,t)*fade(15.,29.,local)*tip;
    // White-hot packets lift inside a continuous mantle. The last packets leave through the crown.
    float pulse=.5+.5*cos(.29*h-1.73*t+1.38*xy.x);
    vec2 streak=xy-vec2(.14*sin(.073*adv),.12*cos(.09*adv));
    float throat=.43+.10*pulse+.055*fold;
    float inner=live*fade(throat*.63,throat*1.24,length(streak))*fade(13.,27.,local);
    float sail=sheet*smoothstep(-.20,.61,fold)*live*fade(19.,40.,local);
    vec3 panel=mix(vec3(1.,.60,.025),vec3(1.,.98,.55),pulse*.72+.21);
    float flare=smoothstep(.60,.83,n.r+.24*fold+.16*roll)*exp(-sq((r-.98)/.31));
    flare*=live*(.15+.36*free)*fade(21.,38.,local);
    float hot=skin+lead+inner*1.52+sail*.84+flare;
    vec3 flame=mix(vec3(1.,.42,.04),vec3(1.10,1.,.36),roll);
    return vec4((metal*skin+ivory*(lead+inner*1.52)+panel*sail*.84+flame*flare)/max(.0001,hot),
                1.28*hot*smoothstep(-.82,-.28,base)*fade(99.,105.,h)*fade(47.,53.,t));
}
// Both surfaces of the pressure ribbon have depth: the far side disappears behind the shaft.
void plumeCrests(vec3 eye,vec3 dir,float nearT,float farT,float t,
                 out float frontZ,out vec4 front,out float backZ,out vec4 back){
    frontZ=-1.;backZ=-1.;front=vec4(0.);back=vec4(0.);
    for(int i=0;i<3;i++){
        float k=float(i),age=t-(1.35+8.3*k+1.26*k*k);
        if(age<=0. || age>=17.4)continue;
        float u=age/17.4,phase=.96+2.4*k;
        float radius=2.25+(13.8+1.8*k)*(1.-exp(-4.1*u));
        vec2 drift=vec2(.34*sin(phase),.25*cos(phase))*age*.21;
        vec2 o=(eye.xy-drift)/vec2(radius,.88*radius),d=dir.xy/vec2(radius,.88*radius);
        float dd=dot(d,d);
        if(dd<.0000001)continue;
        float along=-dot(o,d)/dd,chord=(1.-dot(o+d*along,o+d*along))/dd;
        if(chord<=0.)continue;
        for(int face=0;face<2;face++){
            float z=along+(face==0?-sqrt(chord):sqrt(chord));
            if(z<nearT || z>farT)continue;
            vec2 radial=o+d*z;
            float a=atan(radial.y,radial.x);
            float bend=sin(a+phase)+.56*sin(2.*a-phase*.8)+.18*sin(4.*a+phase);
            float centre=1.15+2.4*k+age*(.84+.17*k)+(.42+.20*age)*bend;
            float whip=.5+.5*sin(2.*a+phase+.76*sin(3.*a-.18*age));
            vec3 paint=flow(vec3(radial*13.,(eye.z+dir.z*z-centre)*1.8),age*.53);
            float barb=sin(13.*a+phase-age*.40+paint.g*4.);
            float whipEdge=.55+.26*sin(7.*a+phase+1.7*paint.g)+.28*paint.b+.24*barb*barb*barb;
            float width=(.65+1.60*whip)*whipEdge*(1.+.17*k)*(.32+.68*sin(3.14159*u));
            float across=(eye.z+dir.z*z-centre)/max(width,.10);
            if(abs(across)>1.)continue;
            float rag=.53+.40*whip+.14*sin(7.*a+phase-.19*age)+.58*(paint.g-.50);
            float holes=smoothstep(.12+.40*u,.44+.44*u,rag);
            float shear=sin(across*14.+paint.b*4.9+6.*a);
            float alpha=smoothstep(0.,1.20,age)*fade(.57,1.,u)*fade(.57+.16*shear,1.,abs(across))*holes;
            if(alpha<.005)continue;
            vec3 tint=mix(vec3(1.,.80,.028),vec3(1.18,1.15,.89),
                          sat(.26+.52*whip+.64*abs(across)+.13*shear));
            vec4 surface=vec4(tint,alpha);
            if(frontZ<0. || z<frontZ){backZ=frontZ;back=front;frontZ=z;front=surface;}
            else if(backZ<0. || z<backZ){backZ=z;back=surface;}
        }
    }
}

// For a landing, Params.z is the confinement ratio. Only the pressurised
// field uses it; the jet, excavation light and outer waves keep their size.
float fieldRadius(float fill,float pressure){
    return Params.z*(3.3+10.3*pressure)*fill;
}
float coreRadius(float fill,float pressure,float t){
    return Params.z*(1.+5.05*pressure)*fill*(1.-.35*smoothstep(10.85,12.28,t));
}
float coreHeight(float fill,float pressure){
    return Params.z*(.70+4.25*pressure)*fill;
}
vec4 binding(vec3 eye,vec3 dir,float nearT,float farT,float t,out float at){
    at=-1.;
    float fill=smoothstep(-.08,3.4,t),pressure=smoothstep(1.1,10.2,t);
    if(fill<.03 || t>13.)return vec4(0.);
    float radius=fieldRadius(fill,pressure);
    vec3 centre=vec3(0.,0.,.46*radius);
    vec3 size=radius*vec3(1.,1.,.94);
    vec3 o=(eye-centre)/size,d=dir/size;
    float dd=dot(d,d),z=-dot(o,d)/dd;
    vec3 closest=o+z*d;
    float facing2=1.-dot(closest,closest);
    if(facing2<=0.)return vec4(0.);
    float halfChord=sqrt(facing2/dd);
    float entry=z-halfChord;
    if(entry<nearT)entry=z+halfChord;
    if(entry<nearT || entry>farT)return vec4(0.);
    at=entry;
    vec3 normal=o+entry*d;
    float a=atan(normal.y,normal.x),latitude=normal.z;
    vec3 wind=flow(normal*9.8+vec3(1.18*t,-.61*t,-.37*t),t*.8);
    vec3 fine=flow(normal*25.+wind*6.,-1.12*t);
    float depth=sqrt(facing2);
    float drift=.39*(wind.g-.5)+.21*(fine.b-.5);
    float silver=sin(13.*(latitude+drift)+2.*a-t*.76);
    float cloud=smoothstep(.23,.83,silver)*smoothstep(.23,.76,.81*fine.r+.44*wind.b);
    float rim=exp(-sq((depth-.16)/.125));
    vec3 shadow=mix(vec3(.033,.009,.059),vec3(.18,.028,.31),wind.b);
    vec3 field=mix(shadow,vec3(.55,.20,.77),cloud);
    field+=rim*vec3(.96,.018,.21);
    float wire=abs(sin(a*3.+latitude*3.5+drift*3.3+.62*sin(6.*latitude-t*.74)));
    float pulse=smoothstep(.14,.66,sin(t*2.4+a*3.+latitude*2.));
    field+=pulse*(1.8*vec3(1.,.87,1.)*fade(.016,.044,wire)+.48*violet*exp(-wire*9.));
    // Leave a sightline into the incandescent centre from every angle.
    vec3 coreEye=eye-vec3(0.,0.,coreHeight(fill,pressure));
    float closestCore=length(coreEye+dir*max(0.,-dot(dir,coreEye)));
    float window=smoothstep(.90,1.08,closestCore/coreRadius(fill,pressure,t));
    float life=smoothstep(.04,.56,fill)*smoothstep(-.45,-.15,latitude);
    float opacity=mix(.045,.97,window)*life;
    // The crown burns away first. The edges follow through the impact frame.
    float breach=t+1.25*latitude+.42*drift;
    float burn=smoothstep(11.45,12.28,breach);
    field+=vec3(1.,.048,.19)*burn*(.62+cloud);
    field+=vec3(1.,.36,.62)*exp(-sq((breach-11.69)/.12))*(.25+.75*fine.b);
    opacity*=1.-burn;
    return vec4(field,opacity);
}
// Flames vent underneath the field. Looking across a sheet reveals its bright lip;
// looking down it leaves the inner storm visible.
vec4 vents(vec3 p,vec3 ray,vec3 n,float a,float t,float radius){
    vec2 section=vec2(length(p.xy),p.z)/radius;
    if(section.x<.74 || section.x>1.72 || section.y>.82)return vec4(0.);
    float crosswind=abs(dot(normalize(p.xy),ray.xy));
    float outer=smoothstep(.74,1.01,section.x)*fade(1.27,1.72,section.x);
    float wave=sin(6.*a+5.*section.x-4.*section.y-t*.46+4.1*(n.r-.5));
    float tongue=smoothstep(.05,.77,wave);
    float arch=.69*(section.x-.74)+.069*sin(17.*section.x-.78*t+3.7*a);
    float width=.025+.09*tongue+.035*n.g;
    float band=(section.y-arch-.19*(n.r-.50))/width;
    float crest=exp(-sq(band))+exp(-sq((band+1.77)*2.1))*.42;
    vec3 heat=mix(vec3(.98,.27,.016),vec3(1.28,1.04,.35),smoothstep(.2,.78,crest));
    heat+=vec3(.36,.37,.41)*smoothstep(.74,1.,crest)*tongue;
    return vec4(heat,crest*outer*tongue*fade(.51,.84,crosswind)*fade(11.0,12.12,t));
}
// Advect the paint outwards along rays from one hot root. As the field fills
// from below, only the raised edges are still burning. No per-lobe highlights.
vec4 impactFire(vec3 p, float t){
    if(t<=.02 || t>=6.4)return vec4(0.);
    float rise=1.-exp(-2.6*t), spread=rise*Params.z*(.94+.056*t);
    vec3 q=p/max(.03,spread);
    q.z=(q.z+.45)*.83;
    float r=length(q);
    if(r>8.35 || q.z<-.44)return vec4(0.);
    vec3 curl=flow(.94*q-vec3(.2,0.,1.8)*t,.25*t)-.5;
    vec3 d=normalize(q+curl*(.30+.26*r)+vec3(0.,0.,.001));
    vec3 brush=flow(d*(7.+.19*r)+.73*curl-vec3(0.,0.,.69*t),.25*t);
    float stroke=sat(.52+2.95*(brush.g-.5)+.84*curl.r);
    // Long diagonal tongues with a lower, incandescent seam between them.
    float fan=1.-smoothstep(.24,.65,abs(d.z-.55));
    float rim=1.8+1.21*fan+1.56*max(0.,d.z-.52)+stroke*stroke*(3.75+1.16*fan);
    rim=min(8.3,rim);
    float edge=r/rim;
    float density=fade(.84,1.,edge)*smoothstep(-.44,.43,q.z);
    float age=t-.24*r-1.7*curl.b;
    density*=smoothstep(.02,.34,t)*fade(1.6,3.54,age)*fade(5.1,6.4,t);
    float fold=sin(2.32*r+7.*curl.g+3.1*brush.r-3.17*t);
    float hot=1.13-.091*r+.38*(stroke-.62)+.61*curl.r+.19*fold
            -.38*smoothstep(.71,.98,edge)-.95*smoothstep(.82,3.32,age);
    vec3 heat=mix(vec3(.083,.011,.107),vec3(.75,.015,.043),smoothstep(.015,.24,hot));
    heat=mix(heat,vec3(1.24,.40,.044),smoothstep(.23,.44,hot));
    heat=mix(heat,vec3(1.20,.91,.24),smoothstep(.46,.61,hot));
    heat=mix(heat,vec3(1.31,1.20,1.06),smoothstep(.65,.82,hot));
    return vec4(heat,density*1.72);
}
vec4 blackLanding(vec3 p,vec3 ray,float t){
    float y=p.z,r=length(p.xy), fill=smoothstep(-.08,3.4,t), press=smoothstep(1.1,10.2,t);
    // Include the sphere, neck and widest vent before the breach. Afterwards
    // only the jet contributes (allow five band widths beyond its widest rim).
    float local=t-max(0.,y)*.046;
    if(y+Style.y<=-.82 || y>=115. || local>=42.)return vec4(0.);
    float flare=max(.12,fieldRadius(fill,press)*1.72);
    float jetLimit=1.84*1.24*(4.95+.026*max(0.,y));
    vec4 fire=impactFire(p,t);
    if(r>max(t<12.12?flare:0.,local>10.18?jetLimit:0.))return fire;
    float a=atan(p.y,p.x);
    vec3 n=flow(vec3(p.xy*.82,(y-2.2*t)*.72),t);
    float raw=0., base=y+Style.y;
    vec3 molten=vec3(0.);
    // The burn reaches the last visible corona by 12.18 + .18*1.65.
    if(t<12.5){
        vec3 centre=vec3(0.,0.,coreHeight(fill,press));
        vec3 corePoint=(p-centre)/max(.06,coreRadius(fill,press,t));
        float lat=atan(corePoint.z,max(.015,length(corePoint.xy)));
        float boil=.5+.5*sin(3.*a+2.8*lat-t*.62+2.7*n.g);
        float coreD=length(corePoint)+.075*sin(3.*a+lat*2.+t*.33)+.13*(n.g-.49);
        float burn=fade(11.06,12.18,t-.18*corePoint.z);
        raw=fade(.80,.99,coreD)*fill*burn;
        float crackle=exp(-8.*abs(sin(lat*5.6+1.5*a+3.7*n.r-t*.46)));
        float corona=exp(-sq((coreD-1.04)/.085))*fill*burn;
        float faces=smoothstep(.24,.72,.62*boil+.38*n.g);
        molten=mix(vec3(.90,.26,.021),vec3(1.,.79,.12),.24+.76*faces);
        molten=mix(molten,ivory,sat(.34*fade(.38,.91,coreD)+.68*crackle+.66*corona));
        raw+=.22*corona;
        // A trench can already be open while the golden core is still confined.
        // Its lower stream feeds the sphere from the bed and hands off to the crimson jet.
        float neck=Params.z*(1.+1.65*press)*fill*(.78+.43*n.g+.11*boil);
        raw+=fade(.21,.99,r/max(.08,neck))*fill*burn*fade(-.05,.88,y);
        molten=mix(molten,ivory,.78*smoothstep(10.45,11.8,t-.45*corePoint.z));
    }
    float jet=0.;
    vec3 erupt=vec3(0.);
    if(local>10.18){
        float jetR=(2.30+2.65*smoothstep(11.,14.2,local)+.026*max(y,0.))*
            mix(.29,1.,smoothstep(10.18,11.18,local));
        jetR*=1.+.24*exp(-.84*max(0.,base));
        vec2 xy=p.xy/jetR;
        float radial=length(xy), gesture=sin(3.*a+.077*(y-8.*t)+2.65*(n.b-.51));
        float rim=.89+.19*gesture;
        float band=exp(-sq((radial-rim)/.15)), torn=smoothstep(-.42,.40,gesture);
        jet=(fade(.43,1.,radial)*1.38+band*(.32+.68*torn))*
            smoothstep(10.18,11.31,local)*fade(25.,42.,local);
        float splitJet=abs(abs(xy.x+.19*sin(.087*(y-6.*t)))-(.29+.14*n.r));
        float slit=exp(-8.*splitJet)*fade(.26,.82,abs(xy.y));
        float vein=sin(3.*a+.059*y-1.18*local+1.47*(n.g-.5));
        float negativeSpace=smoothstep(.49,.72,vein)*fade(.80,1.31,radial);
        erupt=mix(vec3(.26,.004,.18),vec3(1.22,.014,.11),.67+.33*torn);
        float white=smoothstep(.66,.93,band*torn+.27*max(-vein,0.));
        erupt=mix(erupt,vec3(1.,.95,.995),sat(slit*1.62+.21*white));
        erupt=mix(erupt,vec3(.085,.005,.098),negativeSpace*.95);
    }
    vec4 wings=vec4(0.);
    if(t>1. && t<12.12)wings=vents(p,ray,n,a,t,fieldRadius(fill,press));
    float density=raw+jet+wings.a+fire.a;
    return vec4((molten*raw+erupt*jet+wings.rgb*wings.a+fire.rgb*fire.a)/max(.0001,density),
                density*smoothstep(-.82,-.28,base)*fade(105.,115.,y)*fade(46.,53.,t));
}
vec4 tail(vec3 p,float t,bool dark){
    float h=p.z,r=length(p.xy);
    float born=smoothstep(1.,7.,t), adv=max(0.,t-5.);
    // Only low steps reach either Gaussian. Bound both with the full noise range.
    if(h>4.85+adv*.14+4.5*(2.2+adv*.072) || h< -7.4)return vec4(0.);
    vec3 n=flow(vec3(p.xy*.83,h*.8),t*.72);
    float rim=dark?3.+adv*.45+3.4*n.r:2.1+adv*.22+1.8*n.r;
    float haze=exp(-sq((r-rim)/(2.7+adv*.082))-
                    sq((h-(.65+4.2*n.g+adv*.14))/(2.2+adv*.072)));
    float embers=smoothstep(.55,.86,n.b+.14*sin(r*1.4+h*.72-t*.27));
    float roll=smoothstep(.27,.71,n.g+.12*sin(r*.74-h*.62));
    float pressure=exp(-sq((r-(.8+t*1.92+2.75*(n.r-.5)))/(.85+t*.065)))
                  *exp(-sq((h-.68-1.3*roll)/(.63+1.14*roll)))*fade(2.,15.,t)*(.19+.81*roll);
    float fog=born*haze*(.16+.56*n.g)*fade(32.,52.8,t)*smoothstep(-1.,.4,h);
    vec3 col=dark?mix(vec3(.13,.056,.17),vec3(.77,.13,.29),embers):
                   mix(vec3(.39,.23,.089),vec3(1.,.66,.19),embers);
    col=mix(col,dark?pink:ivory,sat(pressure));
    float veil=fog*(dark?.21:.14)+pressure*.47;
    // The binding pulse is followed by a second blast as the crater opens.
    // Lift the ash from the rim in irregular crests; leave the jet itself clear.
    if(dark && t>11.4 && t<21. && r>6. && h<6.){
        float after=t-11.4-.098*r;
        float lag=after+.81*(n.b-.46);
        float height=.12+1.35*max(after,0.)*roll;
        float dust=smoothstep(-.56,.53,lag)*fade(1.3,5.3,lag)*smoothstep(6.,12.,r)
                  *fade(22.,33.,r)*exp(-sq((h-height)/(1.4+2.8*n.g)))*fade(4.,6.,h);
        dust*=.09+.18*roll;
        vec3 ash=mix(vec3(.038,.013,.056),vec3(.53,.017,.094),roll*roll);
        ash+=vec3(.81,.33,.17)*embers*fade(.0,2.9,lag);
        col=mix(col,ash,dust/max(.00001,dust+veil));
        veil+=dust;
    }
    return vec4(col,veil);
}
vec4 gather(vec3 p,float t,float charge,bool dark){
    float r=length(p.xy),y=p.z;
    vec3 n=flow(vec3(p.xy*.64,y),t);
    float base=exp(-sq((y-.52-.6*n.g)/1.6))*exp(-r/(10.+charge*13.));
    float spiral=cos(atan(p.y,p.x)*3.-r*.39+.63*sqrt(max(r,0.))+t*.10+3.*n.r);
    float silk=smoothstep(.44,.95,spiral)*base*(.25+.65*n.g);
    if(dark){
        float smoke=exp(-sq((y-.12-.93*n.r)/.95)-sq(r/5.6));
        float sky=exp(-sq((y-2.95-.77*n.g)/1.07)-sq(r/3.4))*charge;
        vec3 storm=mix(vec3(.014,.004,.021),vec3(.19,.013,.092),smoothstep(.53,.79,n.b));
        vec3 gleam=mix(vec3(.66,.13,.98),vec3(.86,.032,.20),smoothstep(.94,1.,charge)*n.r);
        float illumination=sky*(.049+.15*n.b);
        float shade=smoke*(.045+.42*silk);
        float sum=illumination+shade;
        return vec4((gleam*illumination+storm*shade)/max(sum,.0001),sum);
    }
    vec3 color=mix(gold,ivory,.28+.30*n.r+.30*silk);
    return vec4(color,(.006*base+.046*silk)*(.3+.70*charge)*smoothstep(-1.,.04,y));
}
// Broken white crests race out over the actual bank while sparks between them drift inwards.
vec3 footlight(vec3 p,float t,float charge,bool dark){
    float r=length(p.xy),extent=2.+11.*charge;
    if(abs(p.z)>2. || r>extent*1.54)return vec3(0.);
    vec3 n=flow(vec3(p.xy*1.38,r*.20-t*.22),t*.34);
    float a=atan(p.y,p.x);
    float h=1.52*r-t*.40+2.85*n.g+.57*sin(4.*a+1.7*n.b);
    float shoal=.5+.5*sin(h);
    float edge=smoothstep(.59,.91,shoal+.63*(n.b-.5));
    float threads=exp(-5.*abs(sin(2.9*h+12.*n.r+3.2*n.g)));
    float flecks=smoothstep(.51,.73,n.b+.16*sin(3.*h));
    float reach=fade(extent*.40,extent*1.49,r)*fade(.17,1.75,abs(p.z));
    reach*=smoothstep(.45,.76,r);
    float strength=smoothstep(.12,.93,charge)*reach*(.67+.33*shoal);
    if(dark){
        float vein=abs(sin(4.*a+.64*r+5.4*n.r+1.5*sin(3.*a-.22*r)+t*.037));
        float leak=exp(-vein*15.)*smoothstep(.26,.69,n.b);
        return strength*fade(2.,9.,r)*(vec3(.43,.007,.038)*leak+.052*red*edge);
    }
    return strength*(vec3(.82,.44,.066)*(.26+.56*shoal)+ivory*(.78*edge*(.30+.70*flecks)+.93*threads*flecks));
}
float closestToAxis(vec3 o,vec3 d,float start,float end,float zMax) {
    if(abs(d.z)>.00001){
        float a=-o.z/d.z,b=(zMax-o.z)/d.z;
        start=max(start,min(a,b));end=min(end,max(a,b));
    }
    if(end<=start)return -1.;
    float radial=dot(d.xy,d.xy);
    return radial<.00005?mix(start,end,.62):clamp(-dot(o.xy,d.xy)/radial,start,end);
}
// Thin crossing leaders on the outside of the red jet. The analytic intersection
// keeps the white filaments intact even where a volume step is wider than the arc.
vec4 jetLeaders(vec3 o,vec3 d,float start,float end,float t){
    if(t<=12. || t>=47.)return vec4(0.);
    float dd=dot(d.xy,d.xy);
    if(dd<.00001)return vec4(0.);
    float along=-dot(o.xy,d.xy)/dd;
    float h=max(0.,(o+d*clamp(along,start,end)).z);
    float radius=(2.3+2.65*smoothstep(11.,14.2,t-.046*h)+.026*h)*1.22;
    vec2 closest=o.xy+along*d.xy;
    float chord=(radius*radius-dot(closest,closest))/dd;
    if(chord<=0.)return vec4(0.);
    float z=along-sqrt(chord);
    if(z<start)z=along+sqrt(chord);
    if(z<start || z>end)return vec4(0.);
    vec3 p=o+d*z;
    float local=t-max(0.,p.z)*.046;
    float base=p.z+Style.y;
    float power=smoothstep(12.,13.65,local)*fade(30.,42.,local)*fade(43.,47.,t)
                *smoothstep(-.82,-.28,base)*fade(98.,113.,p.z);
    if(power<=.004)return vec4(0.);
    float a=atan(p.y,p.x);
    float travelling=p.z-5.3*t;
    float kick=.053*sin(travelling*.48)+.026*sin(travelling*1.18+.6);
    float kink=abs(fract(travelling*.31+.22*sin(a))-.5)-.25;
    kick+=kink*(.064+.27*fade(0.,7.,base));
    float leader=abs(sin(2.*a+.16*p.z+.073*t+kick));
    float branch=abs(sin(1.5*a-.134*p.z-.056*t+.33-.91*kick));
    float bite=.43+.57*smoothstep(-.52,.71,sin(.31*travelling+3.*a));
    float wire=min(leader,branch/bite);
    // Foreshortened wires cover less than one light-buffer texel near the silhouette.
    float facing=abs(dot(normalize(p.xy),normalize(d.xy)));
    float px=3.7*z/(float(textureSize(Sampler0,0).y)*radius*max(.09,facing));
    float aa=clamp(px,.033,.35);
    float flash=fade(.07-aa,.07+aa,wire)*min(1.,.10/aa);
    float fringe=.58*exp(-5.8*wire);
    // Tall, white incisions inside the arc cage. They narrow to pointed
    // streaks and detach upwards as the supply at the crater bed runs out.
    float rush=p.z-7.1*t;
    float rail=abs(sin(3.5*a+.19*sin(.12*rush+2.*a)+.054*sin(.39*rush-a)));
    float width=.41+.18*cos(.19*rush+4.*a)+.12*sin(.32*rush-2.*a);
    width-=.67*smoothstep(22.,39.,local);
    float white=fade(width-.063,width+.075,rail)*smoothstep(.64,.92,facing);
    float ink=smoothstep(.77,.97,rail)*smoothstep(.68,.95,facing);
    float live=sat(flash+white);
    vec3 colour=mix(vec3(.065,.004,.096),vec3(.75,.14,1.),sat(fringe*2.8));
    colour=mix(colour,vec3(1.22,1.13,1.25),live);
    return vec4(colour,power*smoothstep(.04,.22,facing)*sat(fringe+live+.62*ink*fade(23.,35.,local)));
}
// Hot air outside the opaque shaft. Work in the landing's world frame:
// both ignition and the final break-up move from the floor up to the crown.
vec4 risingLight(vec3 p,float t,bool dark){
    float h=max(p.z,0.),base=p.z+Style.y;
    float local=t-h*(dark?.046:.105);
    float life=dark?smoothstep(11.1,14.7,local)*fade(27.,42.,local)
                   :smoothstep(.48,3.8,local)*fade(19.,39.,local);
    life*=smoothstep(-.81,-.10,base)*fade(91.,dark?113.:104.,h)*fade(45.,51.,t);
    if(life<=.001)return vec4(0.);
    float width=dark?5.+.026*h:2.85+.033*h;
    float r=length(p.xy)/width;
    if(r>=6.)return vec4(0.);
    vec3 cloud=flow(vec3(.46*p.xy,.28*(p.z-3.1*t)),.28*t);
    float heat=exp(-1.35*max(0.,r-.80))*(.51+.87*cloud.b);
    float shadow=fade(.55,6.,r)*(.64+.36*cloud.r);
    vec3 flare=dark?vec3(.87,.006,.14):vec3(1.06,.41,.018);
    vec3 air=heat*flare;
    // Fine discontinuous tongues peel away just outside the turbulent edge.
    if(r<2.6){
        float travel=p.z-(dark?9.4:7.1)*t;
        vec3 fine=flow(vec3(p.xy*1.84,travel*.25),t*.23);
        float edge=1.23+.94*(cloud.g-.54)+.86*(fine.r-.48);
        float burn=fade(edge-.31,edge+.06,r)*smoothstep(.42,.74,fine.b+.19*cloud.r);
        vec3 tongue=dark?vec3(.42,.03,.24):vec3(.72,.65,.038);
        air+=tongue*burn+vec3(.68,.65,.60)*smoothstep(.73,.86,fine.b)*burn;
    }
    return vec4(air,shadow*(dark?.91:.62))*life;
}
// Streaks thrown off the lip of the jet. Intersect the two sides of a
// widening cone so a narrow streak doesn't flicker between volume steps.
vec3 ejectLight(vec3 o,vec3 d,float nearT,float farT,float t,bool dark,float opacity){
    float age=t-(dark?12.:.35);
    if(age<=0. || age>=39.)return vec3(0.);
    float heel=dark?5.43:2.7, slope=dark?.33:.39;
    o.z+=Style.y;
    float r=heel+slope*o.z,dr=slope*d.z;
    float a=dot(d.xy,d.xy)-dr*dr,b=dot(o.xy,d.xy)-dr*r,c=dot(o.xy,o.xy)-r*r;
    float disc=b*b-a*c;
    if(disc<=0.)return vec3(0.);
    // Use the product of the roots for the near-linear, grazing case.
    float q=-b+(b>=0.?-sqrt(disc):sqrt(disc));
    vec3 glow=vec3(0.);
    for(int side=0;side<2;side++){
        if(side==0 && abs(a)<.000001)continue;
        float at=side==0?q/a:c/q;
        if(at<nearT || at>farT)continue;
        vec3 p=o+d*at;
        float h=p.z;
        if(h<-.70 || h>31.)continue;
        float turn=atan(p.y,p.x);
        float fold=sin(3.*turn+.24*h-age*.18);
        float az=(turn+.046*fold+.047*sin(.29*h+4.*turn))*(35./6.283185);
        float lane=mod(floor(az),35.);
        float rand=fract(lane*(.5471+.3173*lane));
        float spread=.18+.80*rand;
        float launch=age-h/(2.6+1.5*rand);
        float live=smoothstep(.0,1.1,launch)*fade(dark?13.:17.,29.,launch);
        live*=smoothstep(-.70,.03,h)*fade(17.*spread,31.*spread,h);
        // A broken trail travels with its own crest instead of blinking in place.
        float phase=fract(launch*(.18+.17*rand)+lane*.61);
        float dart=sat(min(phase*25.,(spread*.36-phase)*5.));
        float burst=fade(0.,spread*(4.8+2.*fold),h)*(.77+.23*cos(2.3*age+az));
        float body=max(dart*.64,burst);
        float size=body*(.10+.22*rand);
        float x=abs(fract(az)-(.38+.22*rand));
        float aa=clamp(9.*at/(float(textureSize(Sampler0,0).y)*(heel+slope*h)),.025,.40);
        float mark=fade(size-aa,size+aa,x)*min(1.,size/aa);
        float filament=mark*body, glowEdge=body*exp(-6.*x);
        vec3 ember=dark?vec3(.95,.025,.20):vec3(1.,.48,.035);
        vec3 light=mix(ember,dark?vec3(1.,.81,1.):ivory,sat(.35+dart+fold));
        float front=dot(p.xy,d.xy)-slope*(heel+slope*h)*d.z;
        float grazing=smoothstep(.025,.31,abs(front)/(heel+slope*h));
        glow+=live*grazing*(front>0.?1.-opacity:1.)*(ember*.59*glowEdge+1.76*light*filament);
    }
    return glow;
}
// A folded splash flies out from ONE point of contact under the lifting jet.
// Solve the sloping sheet per ray. Long radial tears survive at half resolution.
vec4 goldDetonation(vec3 eye,vec3 dir,float nearT,float farT,float t,out float at){
    at=-1.;
    if(t<=.02 || t>=4.6)return vec4(0.);
    float advance=1.-exp(-1.04*t);
    float slope=2.62-.87*advance+.26*t;
    eye.z+=.12+.095*t*t;
    float r=slope*eye.z,dr=slope*dir.z;
    float a=dot(dir.xy,dir.xy)-dr*dr,b=dot(eye.xy,dir.xy)-dr*r,c=dot(eye.xy,eye.xy)-r*r;
    float disc=b*b-a*c;
    if(disc<=0.)return vec4(0.);
    float q=-b+(b>=0.?-sqrt(disc):sqrt(disc));
    vec4 surface=vec4(0.);
    for(int side=0;side<2;side++){
        if(side==0 && abs(a)<.000001)continue;
        float z=side==0?q/a:c/q;
        if(z<nearT || z>farT || (at>=0. && at<=z))continue;
        vec3 p=eye+dir*z;
        float distance=slope*p.z;
        if(distance<=.02 || distance>10.*advance)continue;
        vec2 spoke=p.xy/distance;
        // The short folds shear against the broad petals as the splash travels.
        // Circular coordinates keep the seam continuous from the opposite bank.
        float drift=.047*distance-.13*t;
        vec2 lane=spoke+vec2(-spoke.y,spoke.x)*drift;
        vec3 comb=texture(Sampler1,lane*.78).rgb;
        vec3 rake=texture(Sampler1,lane*2.13+.052*comb.rg).rgb;
        float barb=2.55*(comb.r-.49)+1.76*(rake.g-.48);
        float tooth=.5+.5*barb*inversesqrt(.29+barb*barb);
        float edge=advance*(2.82+6.82*tooth);
        float lip=distance/edge;
        float aa=clamp(3.*z/(float(textureSize(Sampler0,0).y)*edge),.017,.20);
        float tear=smoothstep(.82,3.96,t)*(.85+.63*comb.b);
        float body=smoothstep(tear-.26,tear+.10,lip)*fade(1.-aa,1.+aa,lip);
        float vein=smoothstep(.49,.73,rake.b+.14*comb.g);
        float heat=smoothstep(.46,.85,tooth+.28*(rake.b-.5))*(.15+.85*vein);
        float live=body*smoothstep(.02,.30,t)*fade(2.12,4.60,t);
        if(live<.016)continue;
        vec3 silk=mix(vec3(.61,.19,.008),vec3(1.16,.86,.03),tooth*.51+.49*vein);
        float white=max(heat,fade(.10,.30,lip));
        white=max(white,smoothstep(.90,.99,lip));
        at=z;
        surface=vec4(mix(silk,ivory*1.23,white),.95*live);
    }
    return surface;
}
// Insert the visible molten surface in depth order between the volume strata.
// Its projected thickness determines the colour of the rim. The violet shell can still occlude it.
vec4 moltenFace(vec3 eye,vec3 direction,float nearT,float farT,float t,out float at) {
    at=-1.;
    float fill=smoothstep(-.08,3.4,t), press=smoothstep(1.1,10.2,t);
    float size=coreRadius(fill,press,t);
    if(size<.16 || t>=12.37)return vec4(0.);
    vec3 relative=(eye-vec3(0.,0.,coreHeight(fill,press)))/size,d=direction/size;
    float dd=dot(d,d),along=-dot(relative,d)/dd;
    vec3 closest=relative+d*along;
    float halfChord2=(1.-dot(closest,closest))/dd;
    if(halfChord2<=0.)return vec4(0.);
    float halfChord=sqrt(halfChord2), start=max(nearT,along-halfChord);
    float thickness=min(farT,along+halfChord)-start;
    if(thickness<=.001)return vec4(0.);
    at=start;
    vec3 normal=relative+d*start;
    float facing=sat(halfChord*sqrt(dd)), latitude=asin(clamp(normal.z,-1.,1.));
    float azimuth=atan(normal.y,normal.x);
    vec3 n=flow(normal*8.4+vec3(0.,0.,-t*2.),t*.48);
    // Advect incandescent streaks to the crown. Keep an orange penumbra
    // inside the white corona, even at peak pressure.
    vec3 eddy=flow(normal*18.6+n*3.2+vec3(0.,0.,-t*3.9),t*.53);
    float boil=3.2*(n.g-.48)+1.7*(eddy.r-.49);
    float ripple=sin(4.*latitude-2.*azimuth+boil-t*.72);
    float seam=fade(.025,.19,abs(ripple+.30*eddy.b));
    float heat=sat((facing-.52)*1.82+.22*boil+.12*ripple);
    vec3 colour=mix(vec3(1.,.25,.024),vec3(1.14,1.,.09),smoothstep(.04,.63,heat));
    colour=mix(colour,ivory,.61*smoothstep(.51,.94,heat)+.38*seam);
    float rim=fade(.35,.56,facing+.053*boil);
    colour=mix(colour,vec3(1.24,.94,1.19),rim);
    // Heat runs up a narrow central channel before engulfing the flanks.
    float lateral=abs(dot(normal.xy,vec2(-direction.y,direction.x)))/max(.15,length(direction.xy));
    float leading=t-.71*normal.z-1.58*lateral+.13*boil;
    colour=mix(colour,vec3(1.28,1.11,1.07),smoothstep(9.96,10.69,leading));
    float opacity=(1.-exp(-2.4*thickness))*(.84+.16*sqrt(facing))*fade(11.06,12.18,t-.18*normal.z);
    return vec4(colour,opacity);
}
// Crossings and narrow spines need denser samples near the axis. Keep this
// mapping identical in the blade and landing loops.
float focusedDepth(float nearT,float farT,float centre,float u){
    float delta=mix(nearT,farT,u)-centre;
    float span=delta>0.?farT-centre:centre-nearT;
    return centre+delta*(.25+.75*sq(delta/max(.00001,span)));
}
void integrate(vec4 fx,float stepSize,float power,inout vec3 color,inout float alpha){
    float opacity=(1.-exp(-max(0.,fx.a)*stepSize*power))*(1.-alpha);
    color+=fx.rgb*opacity;alpha+=opacity;
}
// The heel of the cut sends a low roll back down both banks. Sample the scene
// itself: the front climbs steps, but only upward-facing ground retains veins.
vec3 recoilLight(vec3 point,float t,bool dark,bool wet){
    vec3 foot=Origin+Axis*2.2;
    foot.y=Origin.y+Style.y;
    vec3 delta=point-foot;
    float spread=1.+.24*(sqrt(Style.z)-1.);
    vec2 q=vec2(dot(delta,Across),dot(delta.xz,normalize(Axis.xz)))/spread;
    float r=length(q*vec2(.89,1.));
    if(r>33. || abs(delta.y)>4.5)return vec3(0.);
    vec3 normal=cross(dFdx(point),dFdy(point));
    float level=smoothstep(.68,.97,abs(normal.y)/max(.000001,length(normal)));
    vec3 field=texture(Sampler1,q*.047).rgb;
    vec3 grain=texture(Sampler1,q*vec2(.102,.164)+field.rg*.14).rgb;
    float roll=(dark?28.:24.)*(1.-exp(-.26*t));
    float back=roll-r+3.*(field.g-.50)+1.12*(grain.r-.5);
    float sweep=smoothstep(-1.,.25,back)*fade(1.,6.2,back);
    float sheet=exp(-sq((back-.77*grain.b)/(.19+1.24*sq(grain.g))))*smoothstep(.28,.69,field.b);
    float ember=smoothstep(.15,1.1,back)*fade(5.,18.,r);
    float seed=field.r+.32*(grain.b-.5)-.49;
    float veins=exp(-abs(seed)*58.)*smoothstep(.35,.62,grain.r+.22*field.b);
    float flank=.42+.58*smoothstep(.08,.62,abs(q.x)/(r+.05));
    float onset=smoothstep(0.,.64,t)*fade(2.1,10.8,t);
    float weight=flank*onset*fade(.25,4.5,abs(delta.y))*fade(20.,32.,r);
    vec3 tint=dark?vec3(.96,.02,.13):vec3(1.,.54,.043);
    vec3 hot=dark?vec3(1.,.31,.28):ivory;
    vec3 wash=tint*(.69*sweep+.38*ember)*(.55+grain.r);
    wash+=level*(hot*sheet+mix(tint,hot,.44)*veins*ember*(wet?.38:1.58));
    return weight*wash;
}
void main(){
    bool dark=Style.x>.5;float len=max(Params.x,.01),t=Params.y,clock=Params.z,power=Params.w;
    float depth=texture(Sampler0,uv).r;
    vec3 point=world(uv,depth), dir=normalize(world(uv,.9999));
    if(Kind==6){
        // Project short-lived reflected light onto the actual terrain and combatants.
        // Across follows the cut, not the viewer. A sweep lights a fan and a split lights a strip.
        vec3 q=point-Origin;
        float z=dot(q,Axis),x=dot(q,Across),y=dot(q,cross(Axis,Across));
        vec3 normal=cross(dFdx(point),dFdy(point));
        float ground=abs(normal.y)/max(.0000001,length(normal))*smoothstep(.5,1.1,-q.y);
        float along=clamp(z,.0,len), side=max(0.,abs(x)-Style.y*along);
        float r2=sq(side)+sq(y)+sq(z-along);
        if(r2>18. || depth>.999995){fragColor=vec4(0.);return;}
        float splash=exp(-r2*.49);
        float band=exp(-sq(length(vec2(x,z))-len)*2.8-abs(y)*.82)*fade(.2,1.35,side);
        vec3 noise=texture(Sampler1,vec2(.19*x,.23*z-.09*t)).rgb;
        float rise=smoothstep(-.35,1.95,z);
        float pulse=power*(.11+.89*rise)*(.32*splash+band*(.19+.24*noise.b));
        vec3 light=dark?vec3(.94,.006,.067):vec3(.86,.54,.083);
        vec3 rim=dark?vec3(.37,.005,.32):vec3(.054,.41,.68);
        // The moving crest skims upward-facing surfaces. The split leaves a narrow
        // wake under its own plane, while the hammer kicks an arc out past the feet.
        float skid=0.;
        if(clock>.5 && ground>.01) {
            float wave=length(vec2(x,z))-len;
            float delta=clock<1.5 ? y : wave;
            float streak=delta+.094*(noise.b-.5)+.21*(noise.r-.5);
            float mask=clock<1.5 ? fade(-.09,.25,z-len) : fade(.17,.79,side);
            float core=exp(-abs(streak)*26.);
            float spill=exp(-sq(streak*2.14))*(.17+.57*noise.g);
            skid=ground*mask*power*rise*(core+spill)*fade(1.65,3.,-q.y);
        }
        vec3 glow=light*(pulse+skid)+rim*(.59*skid+splash*(1.-splash)*power*rise*.41);
        fragColor=vec4(glow,(pulse+.48*skid)*(dark?.48:.23));
        return;
    }
    // Residual illumination uses the actual depth surface. It has no emissive axis in the air.
    if(Kind==5){
        if(depth>.999995){fragColor=vec4(0.);return;}
        vec3 s=basis(point-Origin);
        float z=clamp(s.z,0.,len), lived=t-z/(dark?10.:15.);
        float bank=smoothstep(2.0,13.,z);
        float glow=bank*smoothstep(-.3,.9,lived)*fade(9.,38.,lived)
                   *exp(-length(s-vec3(0.,-.65,z))/(2.+3.2*bank));
        float contact=smoothstep(-.1,.52,t)*fade(1.15,9.4,t)
                      *exp(-length(s-vec3(0.,-.80,.68))/3.7);
        vec3 reflected=dark?vec3(.73,.037,.17):vec3(.87,.43,.086);
        vec3 shine=reflected*(.42*glow+.28*contact);
        if(clock>.5 && len>=2.2 && t<11.2)
            shine+=recoilLight(point,max(0.,t-2.2/(dark?10.:15.)),dark,clock>1.5);
        fragColor=vec4(shine*power,0.);
        return;
    }
    float land=depth>.999995?4096.:max(0.,dot(point,dir));
    vec3 o=basis(-Origin), d=basis(dir);
    float rayScale=length(d);
    d/=rayScale;
    float axial=0.;
    if(Kind==1){
        // Use one sightline for the entire gold wave. Per-pixel alignment
        // switches the mantle back to white in a circle at a wide FOV.
        vec3 mid=Origin+Axis*(.5*len);
        axial=dark?smoothstep(.82,.98,dot(dir,Axis)):
             smoothstep(.80,.985,dot(mid,Axis)/max(.01,length(mid)))*smoothstep(3.,9.,Style.z);
    }
    vec3 lo,hi;
    bool cut=Kind==4;
    float sweep=cut?1.:Style.y;
    if(Kind==0 || cut){
        float width=bladeWidth(len,sweep,dark);
        float bound=sweep<-.5?.60:1.+1.38*width;
        lo=vec3(-bound,-bound,-.20);hi=vec3(bound,bound,len+1.);
    }
    else if(Kind==1){lo=vec3(-5.,-3.4,-.45);hi=vec3(5.,6.2,len+.65);}
    else if(Kind==2){
        float radius=dark?min(39.,6.+2.08*t):min(25.,4.5+1.7*t);
        float top=dark?max(9.+1.9*t,22.*(t-10.)+12.):max(2.4,14.7*t+1.);
        if(t<6.6)radius=max(radius,dark?10.*Params.z:10.*(1.-exp(-1.04*t)));
        lo=vec3(-radius,-radius,-2.4-Style.y);hi=vec3(radius,radius,min(dark?116.:108.,top));
    }
    else {lo=vec3(-42.,-42.,-1.6);hi=vec3(42.,42.,6.);}
    vec2 hit=box(o,d,lo,hi);
    float nearT=max(.18*rayScale,hit.x), farT=min((land+.06)*rayScale,hit.y);
    vec3 color=vec3(0.);float alpha=0.;
    // Keep the authored integration intervals, depth lighting and thin spines.
    // Behind the travelling front cutFeed is zero for the entire ray.
    bool spent=cut && Style.y-(o.z+max(d.z*nearT,d.z*farT))>=5.8;
    // The two unfocused fields need neither the crossing surfaces nor the
    // fine central strata. Keep their hot loop and register footprint small.
    if(farT>nearT && (Kind==3 || Kind==1)){
        float offset=.5+.32*(hash(floor(gl_FragCoord.xy))-.5), cursor=nearT;
        for(int i=0;i<24;i++){
            float next=mix(nearT,farT,float(i+1)/24.);
            vec3 p=o+d*mix(cursor,next,offset);
            vec4 fx=Kind==3?gather(p,clock,t,dark):path(p,t,len,dark,axial);
            integrate(fx,next-cursor,power,color,alpha);
            if(alpha>.986)break;
            cursor=next;
        }
    } else if(farT>nearT && (Kind==0 || cut) && !spent){
        float centre=clamp(-dot(o.xy,d.xy)/max(.0001,dot(d.xy,d.xy)),nearT,farT);
        float offset=.5+.047*(hash(floor(gl_FragCoord.xy))-.5), cursor=nearT;
        for(int i=0;i<24;i++){
            float next=focusedDepth(nearT,farT,centre,float(i+1)/24.);
            vec3 p=o+d*mix(cursor,next,offset);
            vec4 fx=blade(p,clock,len,dark,sweep);
            if(cut)fx.a*=cutFeed(p.z,Style.y,t);
            integrate(fx,next-cursor,power,color,alpha);
            if(alpha>.986)break;
            cursor=next;
        }
    } else if(farT>nearT && Kind==2){
        const int steps=32;
        float firstDepth=-1.,secondDepth=-1.;
        vec4 firstSurface=vec4(0.),secondSurface=vec4(0.);
        if(dark){
            firstSurface=binding(o,d,nearT,farT,t,firstDepth);
            secondSurface=moltenFace(o,d,nearT,farT,t,secondDepth);
            if(secondDepth>=0. && (firstDepth<0. || firstDepth>secondDepth)){
                float tempDepth=firstDepth;firstDepth=secondDepth;secondDepth=tempDepth;
                vec4 tempSurface=firstSurface;firstSurface=secondSurface;secondSurface=tempSurface;
            }
        }
        else plumeCrests(o,d,nearT,farT,t,firstDepth,firstSurface,secondDepth,secondSurface);
        float thirdDepth=-1.;
        vec4 thirdSurface=vec4(0.);
        if(!dark)thirdSurface=goldDetonation(o,d,nearT,farT,t,thirdDepth);
        if(thirdDepth>=0. && (secondDepth<0. || thirdDepth<secondDepth)){
            vec4 fire=thirdSurface;float at=thirdDepth;
            thirdSurface=secondSurface;thirdDepth=secondDepth;
            if(firstDepth<0. || at<firstDepth){
                secondDepth=firstDepth;secondSurface=firstSurface;
                firstDepth=at;firstSurface=fire;
            }else{secondDepth=at;secondSurface=fire;}
        }
        // Terrain clips the last sample, but must not shift the entire integration
        // grid. Otherwise every step in a crater cuts a band into the visible jet.
        float centre=clamp(-dot(o.xy,d.xy)/max(.0001,dot(d.xy,d.xy)),nearT,hit.y);
        float offset=.5+.047*(hash(floor(gl_FragCoord.xy))-.5);
        float cursor=nearT;
        for(int i=0;i<steps;i++){
            float next=min(farT,focusedDepth(nearT,hit.y,centre,float(i+1)/float(steps)));
            float stepSize=next-cursor,depthT=mix(cursor,next,offset);
            cursor=next;
            bool last=next>=farT || i==steps-1;
            if(firstDepth>=0. && (depthT>=firstDepth || last)){
                float coverage=(1.-alpha)*firstSurface.a*power;
                color+=firstSurface.rgb*coverage;alpha+=coverage;firstDepth=-1.;
            }
            if(secondDepth>=0. && (depthT>=secondDepth || last)){
                float coverage=(1.-alpha)*secondSurface.a*power;
                color+=secondSurface.rgb*coverage;alpha+=coverage;secondDepth=-1.;
            }
            if(thirdDepth>=0. && (depthT>=thirdDepth || last)){
                float coverage=(1.-alpha)*thirdSurface.a*power;
                color+=thirdSurface.rgb*coverage;alpha+=coverage;thirdDepth=-1.;
            }
            vec3 p=o+d*depthT;
            vec4 sampleFx=dark?blackLanding(p,d,t):goldenLanding(p,t);
            // Sparks and low smoke stay near the floor; the outer pressure can still roll over the rim.
            float lowFog=Style.y*fade(dark?5.:3.,dark?16.:10.,length(p.xy));
            vec4 dust=tail(p+vec3(0.,0.,lowFog),t,dark);
            float sum=sampleFx.a+dust.a;
            sampleFx=vec4((sampleFx.rgb*sampleFx.a+dust.rgb*dust.a)/max(.00001,sum),sum);
            integrate(sampleFx,stepSize,power,color,alpha);
            if(last || alpha>.986)break;
        }
        // The outer arcs already test against scene depth. Compositing them
        // directly keeps successive volume strata from banding their white face.
        if(dark){
            vec4 arcs=jetLeaders(o,d,nearT,farT,t);
            float cover=arcs.a*power;
            color=mix(color,arcs.rgb,cover);
            alpha+=(1.-alpha)*cover;
        }
    }
    if((Kind==0 || cut) && !spent && sweep>=0. && farT>nearT){
        float along=closestToAxis(o,d,nearT,farT,len);
        if(along>=0.){
            vec4 face=movingBevel(o+along*d,len,clock,sweep,dark);
            // Close to an axial view, the far end projects back over the guard.
            // Let the volume carry that part rather than closing the two edges into a loop.
            float cover=face.a*power*smoothstep(.025,.23,length(d.xy));
            color=mix(color,face.rgb,cover);
            alpha+=(1.-alpha)*cover;
        }
    }
    // Integrate the thin incandescent spine analytically; it can be narrower than a volume step.
    if(!dark && farT>nearT && (Kind==0 || cut || Kind==1 || Kind==2)){
        float limit=Kind==2?min(103.,14.7*max(t,0.)):len;
        float foot=Kind==2?Style.y+.55:0.;
        float along=closestToAxis(o+vec3(0.,0.,foot),d,nearT,farT,limit+foot);
        if(along>=0.){
            vec3 p=o+d*along;float s=max(0.,p.z), radius, feed;
            if(Kind==2){
                float local=t-s*.105;
                float head=smoothstep(0.,5.,limit-s);
                float pulse=.5+.5*cos(.34*s-1.82*t);
                radius=(.13+(1.02+.14*pulse)*smoothstep(.30,3.65,local))
                     *(.12+.88*head)*(1.-.73*smoothstep(11.,26.,local));
                feed=head*smoothstep(.20,1.95,local)*fade(15.,28.,local);
            } else if(Kind==1){
                feed=mix(1.,smoothstep(0.,3.6,s),smoothstep(0.,1.2,Style.y));
                radius=(.055+.32*smoothstep(.2,13.,s+Style.y))*(.46+.54*smoothstep(0.,.86,len-s))*(.06+.94*feed);
                radius*=(1.-.68*axial)*goldPoint(t+len-s);
            } else {
                radius=sweep<-.5 ? .037 : mix(.052+.041*s,.06+.26*bladeWidth(s,1.,false),sweep);
                radius*=1.-.72*sat(sweep)*smoothstep(.85,1.012,s/len);
                if(cut)radius*=1.-.63*smoothstep(.08,1.65,t)*smoothstep(.1,9.,s-Style.y);
                feed=cut?cutFeed(s,Style.y,t):1.;
            }
            float distance=length(p.xy)/max(.025,radius);
            float white=fade(Kind==2?.58:.27,1.30,distance)*feed*sat(power);
            color=mix(color,vec3(1.,1.,.955),white*.97);alpha=max(alpha,white);
        }
    }
    // Scene depth also gives the water, masonry, leaves and soil their local bounce lighting.
    if(depth<.999995){
        vec3 s=basis(point-Origin);float r=length(s.xy), glow=0.;
        if(Kind==3){
            glow=(dark?.06*t:.07+.18*t)*exp(-length(vec3(s.xy,s.z*4.4))/(4.+5.*t));
            vec3 normal=cross(dFdx(s),dFdy(s));
            float horizontal=smoothstep(.77,.95,abs(normal.z)/max(.00000001,length(normal)));
            color+=(1.-alpha)*footlight(s,clock,t,dark)*power*horizontal;
        }
        if(Kind==0 || cut){
            float z=clamp(s.z,0.,len);
            float radius=sweep<-.5 ? 1.4 : mix((dark?3.:1.3)+.085*z,1.75+.068*z,sweep);
            glow=mix(dark?.20:.39,dark?.95:.73,sat(sweep))*exp(-length(s-vec3(0.,0.,z))/radius);
            if(cut)glow*=cutFeed(z,Style.y,t);
        }
        if(Kind==1){
            float z=clamp(s.z,0.,len);
            float downstream=smoothstep(1.5,14.,z+Style.y);
            glow=(.28+.59*downstream)*exp(-length(s-vec3(0.,-.65,z))/(1.25+3.1*downstream));
        }
        if(Kind==2){
            float grown=(1.-exp(-t*1.5))*fade(27.,52.,t);
            glow=grown*exp(-length(vec3(s.xy,max(0.,max(s.z,-s.z-Style.y))*.60))/(8.+.26*t));
            if(t<3.8){
                float flash=smoothstep(.02,.62,t)*fade(.72,3.8,t);
                color+=(1.-alpha)*vec3(1.,.62,.094)*power*flash*exp(-length(s)/(7.*Params.z));
            }
            // The footprint lights real depth, including the exposed stair-step faces of the pit.
            float width=dark?5.2:3.5;
            float contact=exp(-.68*sq(r/width)-.72*max(0.,abs(s.z+Style.y)-.45));
            contact*=smoothstep(.04,1.8,t)*fade(21.,45.,t);
            color+=(1.-alpha)*contact*(dark?mix(vec3(1.,.5,.07),vec3(1.,.22,.38),smoothstep(10.8,12.8,t)):vec3(1.,.74,.18));
        }
        // On a large eruption the hot ground follows the area opened per tick.
        // Shade the depth surface itself so terraces catch the front below the old ground level.
        if(Kind==2 && Style.z>1.20){
            float age=t-(dark?12.10:0.);
            float radius=(dark?18.:12.)*Style.z;
            float dist=r/radius;
            if(age>0. && dist<1.04 && abs(s.z)<16.){
                float duration=max(4.,(dark?32.:14.5)*pow(Style.z/3.873,4.));
                vec3 n=flow(vec3(s.xy*.46,r*.16),age*1.8);
                float since=age-duration*sq(dist)-2.*(n.r-.5);
                float strength=smoothstep(1.20,2.,Style.z)*fade(.96,1.04,dist)
                    *fade(10.,16.,abs(s.z))*fade(42.,52.,t)*smoothstep(0.,.9,age);
                float flare=exp(-.48*abs(since))*(.24+1.18*n.g);
                float ash=exp(-.10*max(0.,since))*smoothstep(-1.,1.,since)*smoothstep(.44,.76,n.b);
                vec3 fire=dark?vec3(1.,.045,.18):vec3(1.,.45,.045);
                color+=(1.-alpha)*strength*(fire*(.92*flare+.60*ash)
                    +vec3(1.,.83,.55)*pow(max(0.,flare),4.)*.44);
            }
        }
        vec3 ground=dark?vec3(.90,.055,.30):vec3(1.,.56,.115);
        if(Kind==2)ground=dark?vec3(.93,.018,.16):vec3(1.,.62,.069);
        color+=(1.-alpha)*ground*(.76*glow*power);
    }
    // Dust lifted off a large ground impact. Sample three moving layers over the
    // expanding front, depth-tested against the scene, never a flat ring facing the eye.
    if (Kind==2 && t>(dark?12.10:0.) && o.z>1. && d.z<-.06 && (Style.z>2.2 || t<(dark?18.1:6.))) {
        float age=t-(dark?12.10:0.);
        float radius=(dark?18.:12.)*Style.z;
        float duration=max(4.,(dark?32.:14.5)*pow(Style.z/3.873,4.));
        for(int j=2;j>=0;j--){
            float layer=float(j);
            float at=(.52+layer*1.38-o.z)/d.z;
            if(at<.25 || at>land*rayScale)continue;
            vec3 p=o+d*at;
            float r=length(p.xy)/radius;
            if(r>1.04)continue;
            vec3 f=flow(vec3(p.xy*(.63-.009*age),2.2*layer),age*1.4);
            float lag=age-duration*r*r+3.1*(f.r-.5)-.58*layer;
            float wake=smoothstep(-1.,2.,lag)*fade(5.,15.,lag)*fade(.95,1.04,r);
            float density=smoothstep(2.2,3.,Style.z)*smoothstep(1.,7.,o.z)
                *fade(45.,52.,t)*smoothstep(0.,1.2,age)*wake;
            // The first gust outruns the descending floor and rolls over
            // the terraces even on a smaller strike. Its wake cools quickly.
            float fresh=age-duration*.32*r*r-.22*layer;
            float gust=smoothstep(-.32,.48,fresh+.96*(f.g-.49))*fade(.46,3.2,fresh);
            gust*=smoothstep(1.,4.,o.z)*fade(.76,1.04,r)*smoothstep(.03,.48,age)*fade(3.5,6.,age);
            density=max(density,(dark?.48:.64)*gust);
            float mist=density*sat(.76+1.35*(f.g-.47)-.19*layer);
            vec3 hot=dark?vec3(1.,.07,.19):vec3(1.,.65,.11);
            vec3 ash=dark?vec3(.13,.045,.11):vec3(.27,.16,.10);
            float temp=fade(2.,10.,lag)*(.48+f.b);
            vec3 dust=ash*(.55+f.r)+hot*temp+vec3(.95,.80,.60)*max(0.,temp-1.);
            if(gust>.001){
                // Stretch the brightest seams in the direction of expansion.
                vec2 lane=p.xy/max(.5,length(p.xy))*(1.1+.26*r-.029*age);
                float slash=texture(Sampler1,lane+.037*f.rg).r;
                dust+=gust*smoothstep(.47,.71,slash)*(dark?pink:ivory)*.94;
            }
            color+=(1.-alpha)*mist*dust;
            alpha+=(1.-alpha)*mist;
        }
    }
    if(Kind==2 && farT>nearT)
        color+=power*ejectLight(o,d,nearT,farT,t,dark,alpha);
    if(Kind==2 && alpha<.998){
        // Partial chords at the near bank have less hot air in front of them.
        float z=closestToAxis(o+vec3(0.,0.,Style.y+.78),d,.18*rayScale,land*rayScale,
                              (dark?115.:105.)+Style.y+.78);
        if(z>=0.){
            vec3 p=o+d*z;
            float behind=dot(p.xy,d.xy);
            float chord=smoothstep(-6.,0.,behind)*smoothstep(0.,1.5,land*rayScale);
            vec4 air=risingLight(p,t,dark)*(chord*power*(1.-alpha));
            color+=air.rgb;
            alpha+=air.a;
        }
    }
    fragColor=vec4(color,alpha);
}
