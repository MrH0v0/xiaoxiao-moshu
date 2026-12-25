#version 150
in vec2 flow;
in vec4 pigment;
in vec3 fromEye;
out vec4 result;
uniform vec3 ColumnRoot, ColumnAxis;
uniform vec4 ColumnShape;
uniform vec3 ColumnView; // rear blend, depth at the tip, short path correction

float hash(vec2 g) {
    vec3 n=fract(vec3(g.xyx)*vec3(.1231,.1127,.0863));
    n+=dot(n,n.yzx+26.33);
    return fract((n.x+n.y)*n.z);
}
float noise(vec2 p) {
    vec2 cell=floor(p),s=fract(p);
    s=s*s*(3.-2.*s);
    return mix(mix(hash(cell),hash(cell+vec2(1,0)),s.x),
               mix(hash(cell+vec2(0,1)),hash(cell+1.),s.x),s.y);
}

float coldDust(vec2 grid, vec2 drift) {
    grid+=drift;
    vec2 cell=floor(grid);
    float id=hash(cell+17.);
    vec2 pos=.22+.56*vec2(hash(cell+3.3),hash(cell+8.7));
    vec2 delta=fract(grid)-pos;
    vec2 pixel=min(vec2(.95),fwidth(grid));
    float width=.048+.055*id;
    vec2 footprint=vec2(width)+.48*pixel;
    vec2 q=delta/footprint;
    return smoothstep(.918,.970,id)*exp(-2.3*dot(q,q))
            *min(1.,width*width/(footprint.x*footprint.y)*2.7);
}

float fractureLine(float x) {
    return .57+.19*x+.077*sin(12.*x)+.095*(noise(vec2(24.*x,7.))-.5)
            +.071*(noise(vec2(59.*x,2.))-.5);
}

// The seam passes through the reached point; both winding arms attach to it.
float redSeam(float x,vec2 spin) {
    float t=spin.y*1.8;
    float wave=.095*(sin(5.6*x+t)-sin(t))+.073*x*spin.x;
    float chips=(noise(vec2(x*9.+t,3.7))-.5)*.118+.023*sin(37.*x+spin.x);
    return .037*x+(wave+chips)*smoothstep(.19,.56,abs(x));
}

// Optical depth across the projected volume. At grazing angles a surface normal alone
// paints the entire shaft as a red outline. Looking down the bore must expose its hot core.
float radiusAt(float d) {
    float full=(.12+1.73*(1.-exp(-d/2.75))+.57*(1.-exp(-d/5.5))+.035*d/(1.+d/94.))*ColumnShape.y;
    float nearHilt=.24*(1.-smoothstep(15.,42.,length(ColumnRoot)));
    float lit=length(ColumnRoot+ColumnAxis*d)*(.086+.049*ColumnShape.y)*(.10+.90*(1.-exp(-d/1.65)))*(.86+.14*exp(-d/8.));
    full=mix(full,min(1.34*full,lit),nearHilt);
    float eye=ColumnView.y;
    float throat=.032+.047*(1.-exp(-d/(.078*eye)));
    float stream=throat*(eye+d)*(.70+.30/(1.+d/(2.35*eye)))*(.54+.25*ColumnShape.y);
    return mix(full,min(full,stream),ColumnView.x);
}
// Two independent advection speeds move long filaments over slower pockets of incandescent gas.
// s is signed distance across the projected shaft in radii, so the hot core survives a grazing view.
vec4 plasma(float station, float s, vec2 face) {
    float age=ColumnShape.z, rad=abs(s);
    vec2 belt=vec2(.124*station-.274*age,3.25*s);
    float bend=noise(belt*vec2(.63,.77)+vec2(1.8,4.7)+.24*face);
    float roll=noise(belt*vec2(1.25,1.53)+vec2(.31*face.y,2.6*bend));
    float grain=noise(vec2(.43*station-.91*age,16.*s+3.7*roll)+face*.53);
    float edge=rad+.123*(bend-.51)+.056*(grain-.5);
    float vein=abs(s-.55*(2.*roll-1.)-.22*sin(.098*station-.15*age+2.*bend));
    float sheet=smoothstep(.37,.71,roll+.20*(grain-.5));
    vec3 oxblood=mix(vec3(.32,.008,.045),vec3(.80,.019,.073),.26+.67*grain);
    vec3 flare=mix(vec3(1.,.095,.032),vec3(1.,.49,.075),roll);
    vec3 amber=mix(vec3(1.,.52,.115),vec3(1.,.84,.41),bend*.41+roll*.59);
    vec3 color=mix(oxblood,flare,1.-smoothstep(.68,.97,edge+.12*sheet));
    color=mix(color,amber,1.-smoothstep(.37,.74,edge+.13*(.5-roll)));
    float light=1.-smoothstep(.16,.52,edge+.24*(.53-roll));
    float jet=(1.-smoothstep(.035,.23,vein))*smoothstep(.18,.68,grain+.42*roll);
    color=mix(color,vec3(1.,.974,.76),light*.92);
    color=mix(color,vec3(1.,1.,.95),max(jet*.78,light*smoothstep(.24,.68,roll)));
    // Crimson folds roll in from the wall, leaving windows of gold between them.
    float swept=.56+.18*(bend-.38)+.16*sin(.119*station-.21*age+2.6*roll+2.3*sign(s));
    float fold=(1.-smoothstep(.025,.115,abs(rad-swept)))*sheet;
    color=mix(color,mix(oxblood,vec3(1.,.13,.024),grain*.81),.88*fold);
    // Break the symmetric cross-section with a hot slipstream and long oblique shear planes.
    // The slower outer mantle shears over the brighter core instead of boiling in place.
    float drift=.068*station-.121*age;
    float scroll=noise(vec2(drift,3.2*s)+.64*face);
    float path=s+.29*sin(drift+1.65*scroll)+.28*(scroll-.45);
    float strata=noise(vec2(.15*station-.33*age,12.*path+2.4*scroll));
    float flank=smoothstep(.19,.55,rad)*(1.-smoothstep(.84,1.,rad));
    float split=smoothstep(.52,.80,strata+.23*sheet)*flank;
    color=mix(color,mix(vec3(.56,.009,.042),vec3(1.,.16,.027),scroll),.89*split);
    float hot=smoothstep(.33,.83,roll+.42*strata)*(1.-smoothstep(.04,.53,abs(path+.12)));
    color=mix(color,vec3(1.,1.,.96),.89*hot);
    // Long red banks contain a continuous incandescent interior. The folds
    // remain visible at its edge without cutting the column into separate blobs.
    float track=abs(s+.071*(roll-.5)+.043*(grain-.5));
    float ember=smoothstep(.28,.70,roll+.23*(grain-.5));
    vec3 filament=mix(vec3(1.,.75,.30),vec3(1.,.988,.79),ember);
    color=mix(color,filament,.71*(1.-smoothstep(.33,.83,track)));
    color=mix(color,vec3(1.,1.,.975),(.59+.37*ember)*(1.-smoothstep(.09,.47,track)));
    float rind=smoothstep(.62,.89,edge);
    color=mix(color,mix(vec3(.72,.019,.045),vec3(1.,.11,.048),bend),.80*rind);
    color+=vec3(.23,.09,.024)*(1.-smoothstep(.0,.046,abs(edge-.77)))*sheet;
    // Irregular white-hot slip lines travel under the red margin.
    float sheetLine=abs(rad-.58-.16*(scroll-.5)-.14*(strata-.5));
    color+=vec3(.4,.25,.145)*(1.-smoothstep(.015,.069,sheetLine))*smoothstep(.35,.72,roll);
    float thickness=1.-smoothstep(.92,1.055,edge);
    return vec4(color,thickness);
}

vec4 wallLight(float d,float angle) {
    vec3 ray=normalize(fromEye);
    vec3 across=cross(ColumnAxis,ray);
    float norm=length(across), ca=dot(ray,ColumnAxis);
    float closest=clamp((dot(ColumnRoot,ray)*ca-dot(ColumnRoot,ColumnAxis))/max(.00001,norm*norm),0.,ColumnShape.x);
    vec3 center=ColumnRoot+closest*ColumnAxis;
    vec3 offset=ray*max(0.,dot(center,ray))-center;
    float side=dot(offset,across)/max(.0001,norm);
    float s=sign(side+.00001)*length(offset)/radiusAt(closest);
    vec2 face=vec2(cos(angle*6.283185),sin(angle*6.283185));
    vec4 light=plasma(mix(d,closest,smoothstep(.16,.52,norm)),s,face);
    float endOn=smoothstep(.86,.98,-dot(normalize(ColumnRoot),ColumnAxis))*ColumnShape.w;
    light.a*=1.-endOn;
    return light;
}

float foregroundDust() {
    vec3 ray=normalize(fromEye);
    float ca=dot(ray,ColumnAxis);
    float d=clamp((dot(ColumnRoot,ray)*ca-dot(ColumnRoot,ColumnAxis))/max(.0001,1.-ca*ca),0.,ColumnShape.x);
    vec3 c=ColumnRoot+d*ColumnAxis;
    float eyeDepth=dot(c,ray), width=radiusAt(d);
    float overlap=1.-smoothstep(.55,1.04,length(c-ray*eyeDepth)/width);
    return 1.-overlap*smoothstep(.0,width,length(fromEye)-eyeDepth);
}

// Hot, optically thick gas. Let the light penetrate along the column through cooler
// surface eddies, so the dense core and the faster, ragged skin move independently.
vec4 bore(vec2 p, float stepLength) {
    float d=max(0.,dot(fromEye-ColumnRoot,ColumnAxis));
    float z=log(1.+d/ColumnView.y)*ColumnView.z;
    float age=ColumnShape.z;
    float t=1.43*z-.093*age;
    vec2 xy=p*vec2(1.14,1.2);
    if(dot(xy,xy)>1.58) discard;
    vec2 v=vec2(3.13*xy.x,2.51*xy.y-t);
    float roll=noise(v*vec2(.81,.76)+vec2(.24*t,5.));
    float fold=noise(v*1.61+vec2(1.7*roll-.22*t,1.6*roll));
    vec2 curl=vec2(fold-.5,roll-.5);
    float cell=noise(2.87*v+1.85*curl+vec2(.56*t,1.6*fold));
    float flame=noise(6.42*v+3.9*curl+vec2(1.5*cell,2.7*cell+1.2*t));
    float plume=noise(13.37*v+curl*7.+vec2(4.*cell+flame,2.*flame+2.8*t));
    float hot=dot(vec4(roll,fold,cell,flame)-.5,vec4(.43,.44,.31,.20))+.105*(plume-.5);
    vec2 normal=normalize(xy+vec2(.00001));
    vec2 tool=vec2(9.*normal.x,6.*normal.y)+vec2(2.1*t,.53*t)+1.8*curl;
    float rim=noise(tool);
    float line=noise(3.7*tool+3.*rim);
    float r=length(xy+.12*curl)+hot*.23+.061*(rim-.5)+.02*(line-.5);
    float energy=1.-r+.88*hot+.043*sin(11.*z+8.*xy.y-.57*age);
    float veil=smoothstep(.09,.36,z);
    r+=.24*max(0.,-xy.y);
    float body=1.-smoothstep(.56,.99,r);
    float haze=1.-smoothstep(.43,1.18,r);
    float thickness=body*8.9+.59*haze+7.6*smoothstep(.52,.89,energy);
    vec3 gas=mix(vec3(.83,.021,.008),vec3(1.,.275,.026),smoothstep(-.09,.18,energy));
    gas=mix(gas,vec3(1.,.61,.072),smoothstep(.19,.46,energy));
    gas=mix(gas,vec3(1.,.954,.46),smoothstep(.39,.65,energy));
    gas=mix(gas,vec3(1.,1.,.96),smoothstep(.51,.85,energy));
    float mantle=abs(r-.71+.20*hot);
    float peak=1.-smoothstep(.0,.087,mantle);
    gas=mix(gas,vec3(1.,.117,.012),peak*.83);
    gas+=vec3(.93,.05,.008)*smoothstep(.54,.9,r)*haze;
    thickness+=9.*peak*haze;
    float edge=noise(vec2(10.*normal.x+1.9*hot,normal.y*5.-2.3*t+.86*xy.x));
    float scorch=1.-smoothstep(.05,.2,abs(r-.77-.24*hot));
    gas=mix(gas,vec3(.32,.001,.004),.65*scorch*smoothstep(.48,.92,edge+.47*rim));
    gas=mix(gas,vec3(1.,.952,.577),.68*peak*smoothstep(.56,.96,line+.18*edge));
    float dart=smoothstep(.53,.90,line+.19*edge)*smoothstep(.31,.78,edge);
    gas+=vec3(.15,.23,.08)*dart;
    float peel=clamp(-xy.y*1.1,0.,1.);
    gas=mix(gas,vec3(1.,.081,.006),.34*peel*(1.-smoothstep(-.04,.48,energy)));
    thickness*=1.-.35*peel;
    return vec4(gas,1.-exp(-stepLength*ColumnView.z*thickness*veil));
}

// U spans [-1,1] on each strip. Three units between centres keeps the
// material index constant across both triangles of every quad.
vec4 skinFlow(float a, float z) {
    float age=ColumnShape.z;
    float side=floor((a+1.5)/3.);
    float u=a-3.*side;
    if(side>1.5) {
        float v=2.8*z-.22*age+side*2.123;
        float pull=.41*sin(8.1*z-.27*age+side);
        float bed=noise(vec2(u*2.2,v*2.45));
        float stream=noise(vec2(u*9.+1.82*bed,4.8*v));
        float brush=u+pull+.56*(bed-.5)+.18*(stream-.5);
        float flare=smoothstep(.09,.34,z)*(1.-smoothstep(.71,1.4,z));
        float fill=1.-smoothstep(.08,.24,abs(brush));
        float glint=1.-smoothstep(.01,.086,abs(brush-.35));
        float line=1.-smoothstep(.003,.056,abs(brush+.56));
        float grit=smoothstep(.37,.63,.72*stream+.49*bed);
        float lip=smoothstep(.07,.62,abs(brush));
        vec3 dye=mix(vec3(.74,.008,.009),vec3(1.,.34,.012),lip);
        dye=mix(dye,vec3(1.,.81,.42),glint*.86+.88*line);
        float alpha=max(max(fill*.95,glint*.87),line)*flare*(1.-smoothstep(.75,1.,abs(u)));
        return vec4(dye,alpha*(.05+.95*grit));
    }
    float t=z*3.75-.257*age+23.*side;
    float q=u+.22*sin(z*7.-age*.27+side*2.);
    float curl=noise(vec2(2.8*q,t));
    float tear=noise(vec2(8.*q+1.25*curl,t*1.93+.35*curl));
    float strand=noise(vec2(21.*q+2.43*tear,t*3.76+curl));
    float shred=noise(vec2(48.*q+2.23*strand,5.37*t+tear));
    float ink=q+.67*(curl-.5)+.34*(tear-.5)+.15*(strand-.5)+.074*(shred-.5);
    float body=abs(ink);
    float ramp=smoothstep(.066,.22,z)*(1.-smoothstep(.52,1.19,z+.18*curl));
    float band=1.-smoothstep(.02,.094,abs(ink-.13));
    float hot=smoothstep(.13,.72,body+.22*strand);
    float shine=1.-smoothstep(.012,.075,abs(ink+.41));
    float glint=1.-smoothstep(.006,.042,abs(ink-.52));
    float gold=1.-smoothstep(.01,.1,abs(ink+.65));
    vec3 color=mix(vec3(.49,.004,.008),vec3(1.,.060,.017),smoothstep(.2,.56,tear+strand*.28));
    color=mix(color,vec3(.21,.0,.011),.97*band*smoothstep(.38,.96,tear+curl*.55));
    color=mix(color,vec3(1.,.34,.032),.76*hot);
    color=mix(color,vec3(1.,.914,.53),.45*shine+.93*glint+.94*gold);
    float smoke=smoothstep(.39,.79,.48*tear+.37*curl+.32*strand+.13*shred);
    float opacity=.94*mix(.66,1.,smoke)*(1.-smoothstep(.25,.89,body))+.31*glint+.6*gold;
    float inner=1.-smoothstep(-.38,.056,ink+.09*tear);
    color=mix(color,vec3(1.,.67,.04),.76*inner*inner);
    float alpha=ramp*(1.-smoothstep(.69,1.,abs(u)))*opacity;
    float flash=1.-smoothstep(.002,.16,abs(t-3.5*floor(t/3.5+.5)+.28*q+.42*curl));
    float accent=flash*smoothstep(.25,.73,tear)*ramp;
    color+=vec3(.54,.48,.31)*accent;
    return vec4(color,alpha);
}

void main() {
    float u=flow.x,v=flow.y;
    float alpha=pigment.a;
    vec3 color=pigment.rgb;
    if(v>169.) {
        float s=v-170.;
        float gust=noise(vec2(u,3.*s-.18*ColumnShape.z));
        float crest=abs(s-.18-.19*gust);
        color=mix(vec3(1.,.16,.08),vec3(1.,.97,.82),exp(-8.*crest));
        alpha*=exp(-5.*crest)*(.37+.63*gust);
    } else if(v>159.) {
        float s=v-160., slip=.18*u-.43*ColumnShape.z;
        float curl=noise(vec2(slip,3.*s));
        float flute=noise(vec2(2.*slip+curl,10.*s+2.*curl));
        float edge=s-.21*(curl-.5)-.115*(flute-.5);
        float filament=exp(-28.*abs(edge-.74));
        float inner=1.-smoothstep(.18,.71,edge);
        color=mix(vec3(.57,.009,.044),vec3(1.,.16,.02),inner+.21*flute);
        color+=vec3(.82,.55,.12)*filament;
        alpha*=(1.-smoothstep(.77,1.,edge))*smoothstep(.09,.64,flute+.32*curl)*(.6+.4*inner);
    } else if(v>139.) {
        vec4 films=skinFlow(u,v-140.);
        color=films.rgb;
        alpha*=films.a;
    } else if(v>128.) {
        vec4 light=bore(1.28*vec2(u,v-130.),pigment.r);
        color=light.rgb;
        alpha*=light.a;
    } else if(v>118.) {
        // World-space advection carries hot pockets from the rotor down the shaft.
        float side=v-120., age=ColumnShape.z;
        // Parameterise advection by travel at the lip and depth in the distance.
        float travel=1.41*log(1.+u)+.062*u-.29*age;
        float fold=noise(vec2(.84*travel,1.8*side));
        float grain=noise(vec2(1.67*travel+fold,4.1*side));
        float ripple=noise(vec2(travel*.8,11.*side+2.3*grain));
        float bend=.093*(fold-.5)+.064*(ripple-.5);
        float rim=abs(side+bend);
        float fire=smoothstep(.27,.79,.56*grain+.30*fold+.14*ripple);
        float core=1.-smoothstep(.12,.58,rim+.18*(grain-.5)+.08*(ripple-.5));
        vec3 red=mix(vec3(.69,.005,.037),vec3(1.,.076,.01),grain);
        vec3 inner=mix(vec3(1.,.64,.14),vec3(1.,.96,.70),fire);
        color=mix(red,inner,1.-smoothstep(.50,.78,rim+.11*(grain-.5)));
        color=mix(color,vec3(1.,1.,.95),core*(.74+.25*fire));
        float edge=abs(rim-(.72+.13*(fold-.5)));
        color+=vec3(.35,.32,.15)*(1.-smoothstep(.01,.066,edge))*ripple;
        alpha*=1.-smoothstep(.83,1.02,rim);
    } else if(v>109.) {
        float d=max(0.,dot(fromEye-ColumnRoot,ColumnAxis)),t=.24*d-.34*ColumnShape.z;
        float n=noise(vec2(t*.82,3.7*u+.58*(v-112.)));
        float crosscut=v-112.+.20*(n-.5);
        float cut=1.-smoothstep(.52,.98,abs(crosscut));
        float edge=1.-smoothstep(.06,.34,abs(crosscut-.38));
        vec3 vein=mix(vec3(.40,.012,.047),vec3(.99,.068,.035),.34+.52*n);
        // At a grazing view a red edge can cross in front of the entire hot core.
        // Inside that projected core the turbulent gas is backlit by the shaft itself.
        vec3 normal=cross(ColumnRoot,ColumnAxis);
        float offset=abs(dot(fromEye,normal))/max(.001,length(normal));
        float flank=smoothstep(.15,.64,offset/max(.05,radiusAt(d)));
        color=mix(vec3(1.,.86+.07*n,.54),mix(vein,mix(vec3(1.,.51,.12),vec3(1.,.965,.68),n),edge),flank);
        alpha*=cut*(.19+.61*flank)*(.78+.21*n);
    } else if(v>100.) {
        vec2 p=1.26*vec2(u,v-103.);
        float d=max(0.,dot(fromEye-ColumnRoot,ColumnAxis)), age=ColumnShape.z;
        float adv=.13*d-.23*age;
        float broad=noise(2.7*p+vec2(adv,.29*adv));
        float broken=noise(7.4*p+vec2(2.1*broad+.8*adv,-.39*adv));
        float angle=atan(p.y,p.x+.00001), r=length(p);
        float radius=r+.15*(broad-.5)+.06*(broken-.5);
        float lip=.74+.13*sin(2.*angle+adv+2.8*broad);
        float hot=1.-smoothstep(.19,.57,radius+.10*(broken-.5));
        float curl=exp(-17.*abs(radius-lip))*(.32+.68*broken);
        float tongue=exp(-20.*abs(radius-lip+.19))*(.25+.75*broad);
        color=mix(vec3(.65,.009,.050),vec3(1.,.13,.040),.27+.49*broken+.24*curl);
        color=mix(color,vec3(1.,.63,.13),1.-smoothstep(.48,.78,radius+.075*broad));
        color=mix(color,vec3(1.,.91,.64),max(.72*tongue,.90*hot));
        color=mix(color,vec3(1.,.995,.92),hot*(.68+.32*broken));
        float edge=1.-smoothstep(.83,1.04,radius);
        float peel=smoothstep(.18,.83,.46+.35*sin(2.*angle+adv)+.33*(broken-.5));
        float wall=smoothstep(.49,.85,radius)*(1.-smoothstep(.73,1.,radius));
        float density=(.45*hot+.065+.13*wall+.06*broken+peel*(.27*curl+.18*tongue))*edge*(.70+.59*broad);
        alpha*=1.-exp(-8.*pigment.r*density);
    } else if(v>93.) {
        float t=abs(v-96.), pixel=min(.84,max(.018,fwidth(v)));
        float line=(1.-smoothstep(.056,.14+.40*pixel,t))/(1.+.58*pixel);
        color=mix(vec3(1.,.024,.101),vec3(1.,.76,.65),line);
        alpha*=max(line,.76*exp(-4.2*t))*(1.-smoothstep(.76,1.,t));
    } else if(v>83.) {
        vec2 uv=vec2(u,v-86.)*1.48;
        float d=max(0.,dot(fromEye-ColumnRoot,ColumnAxis)), time=ColumnShape.z;
        float z=clamp(d/112.,0.,1.);
        float adv=d*.092-time*.19;
        float bend=noise(1.9*uv+vec2(adv,.27*adv));
        vec2 p=uv+.17*(vec2(bend,noise(uv.yx*2.6+vec2(.38*adv,adv+9.)))-.5);
        float r=length(p),angle=atan(p.y,p.x+.00001);
        float roll=noise(3.2*p+vec2(.57*adv+1.3*bend,-.21*adv));
        float fine=noise(p*7.4+vec2(2.1*roll,1.3*bend)+vec2(adv,.37*adv));
        float wall=.61+.22*(bend-.46)+.14*(roll-.5);
        float arc=1.-smoothstep(.016,.11,abs(r-wall));
        arc*=smoothstep(.1,.75,.42+.37*cos(angle+adv*.29)+.61*(roll-.5));
        float core=exp(-13.*r*r), air=exp(-3.6*r*r);
        vec3 fire=mix(vec3(.85,.026,.073),vec3(1.,.41,.081),core);
        float white=exp(-15.*r*r)*(.22+.78*(1.-smoothstep(.02,.53,z)));
        color=mix(fire,vec3(1.,.99,.83),white);
        color=mix(color,vec3(.91,.06,.13),.68*arc);
        float density=(.42*core+.091*arc+.011*air)*(.67+.41*fine);
        density*=mix(1.,.045,smoothstep(.13,.96,z));
        alpha*=(1.-exp(-density*pigment.r*4.))*(1.-smoothstep(.88,1.15,r));
    } else if(v>72.) {
        float id=floor((u+.5)*.25);
        vec2 p=vec2(u-4.*id-1.,v-74.);
        vec3 slate=mix(vec3(.13,.093,.104),pigment.rgb*.64,.52);
        vec2 q=p*2.+id*vec2(3.2,4.7);
        float lobe=noise(q),detail=noise(q*2.8+1.8*lobe);
        float dist=length(p)+.41*(lobe-.52)+.12*(detail-.5);
        float crest=smoothstep(.35,.87,lobe+.29*detail-.25*p.y);
        color=mix(slate,mix(vec3(.69,.47,.39),pigment.rgb,.30),crest);
        color+=vec3(.18,.075,.019)*(1.-smoothstep(.18,.87,length(p+vec2(.34,.40))));
        alpha*=.76*(1.-smoothstep(.52,1.,dist))*(.67+.33*detail);
        alpha*=foregroundDust();
    } else if(v>65.) {
        float s=abs(v-68.), age=ColumnShape.z;
        float swirl=noise(vec2(.11*u-.12*age,(v-68.)*4.7));
        float haze=exp(-4.1*s*s)*(1.-smoothstep(.74,1.,s))*(.33+.21*swirl);
        float along=.15*u-.25*age, side=sign(v-68.);
        float pocket=noise(vec2(along*.54,4.7*side));
        float slip=noise(vec2(along*1.37+2.*pocket,2.3*side));
        float rim=.57+.14*pocket+.026*(slip-.5);
        float flake=1.-smoothstep(.008,.031+.014*pocket,abs(s-rim));
        flake*=smoothstep(.33,.69,pocket+.21*(slip-.5))*smoothstep(1.2,6.,u);
        color=mix(vec3(.98,.088,.045),vec3(1.,.48,.115),1.-smoothstep(.17,.76,s));
        color=mix(color,vec3(.76,.018,.064),.75*flake);
        float tail=noise(vec2(.19*u-.49*age,38.*s+5.*pocket));
        float peel=smoothstep(.54,.65,s)*(1.-smoothstep(.68,.87,s));
        float leaf=peel*smoothstep(.51,.76,tail+.27*(slip-.5));
        // Fragments of the red sheath are pulled out along the flow.
        float comb=fract(.061*u-.115*age+.31*pocket+.26*side);
        float wake=(1.-smoothstep(.009,.022+.044*(1.-comb),abs(s-(.54+.27*comb+.07*(slip-.5)))));
        wake*=smoothstep(.01,.19,comb)*(1.-smoothstep(.62,1.,comb))*smoothstep(1.1,5.2,u);
        leaf=max(leaf,wake);
        color=mix(color,vec3(1.,.33,.065),leaf);
        alpha*=max(haze,.74*flake+.82*leaf)*smoothstep(0.,.6,u);
    } else if(v>59.) {
        vec2 q=vec2(u,v-61.);
        float radius=length(q);
        float ray=max(exp(-26.*abs(q.y))*(1.-smoothstep(.02,1.,abs(q.x))),
                      exp(-31.*abs(q.x))*(1.-smoothstep(.06,.84,abs(q.y))));
        float pin=exp(-22.*radius), halo=exp(-4.7*radius);
        color=mix(vec3(1.,.022,.12),vec3(1.,.88,.73),clamp(.79*ray+pin,0.,1.));
        alpha*=clamp(.68*halo+ray+pin,0.,1.)*(1.-smoothstep(.71,1.04,radius));
    } else if(v>53.) {
        vec2 p=vec2(u,v-56.);
        float age=ColumnShape.z;
        vec2 drift=vec2(.038,-.067)*age;
        float bend=noise(p*2.85+drift);
        vec2 warped=p+vec2(bend-.5,noise(p*3.1-drift+9.)-.5)*.27;
        float r=length(warped);
        float churn=noise(warped*4.7-.62*drift+vec2(1.6*bend,.9*bend));
        float ribs=noise(warped*9.6+vec2(2.2*churn,1.2*bend)+drift);
        float rim=r+.24*(churn-.51)+.10*(ribs-.5);
        color=mix(vec3(.59,.012,.052),vec3(1.,.23,.038),1.-smoothstep(.69,1.03,rim));
        color=mix(color,vec3(1.,.68,.13),1.-smoothstep(.36,.83,rim-.11*ribs));
        color=mix(color,vec3(1.,.99,.80),1.-smoothstep(.21,.62,rim+.18*(.5-churn)));
        // Detached fragments of the folding front have no periodic spokes or circular painted outline.
        float curl=abs(r+.29*bend+.13*ribs-(.72+.13*warped.y));
        float tear=(1.-smoothstep(.028,.105,curl))*smoothstep(.25,.71,churn+.23*warped.x);
        color=mix(color,vec3(.87,.041,.049),tear*.91);
        color=mix(color,vec3(1.,1.,.95),.88*(1.-smoothstep(.055,.34,length(warped+.08))));
        alpha*=1.-smoothstep(.82,1.11,rim);
    } else if(v>42.) {
        float t=v-43.,a=u*6.283185,age=ColumnShape.z;
        vec2 q=vec2(3.1*cos(a)+.028*age,3.1*sin(a)-2.75*t);
        float n=noise(q)+.43*noise(2.8*q+vec2(.045*age,1.));
        float edge=smoothstep(.21,.69,n-.32*t);
        vec3 stone=mix(vec3(.13,.115,.13),pigment.rgb*.70,.42);
        color=mix(vec3(1.,.63,.28),mix(stone,vec3(.47,.43,.43),.38*n),smoothstep(.03,.67,t));
        alpha*=edge*.84*(1.-smoothstep(.36,1.,t));
    } else if(v>39.) {
        float t=v-40., a=u*6.283185, age=ColumnShape.z;
        float dust=noise(vec2(4.*cos(a)+.05*age,4.*sin(a)-t*3.));
        color=mix(vec3(1.,.995,.79),vec3(1.,.33,.05),smoothstep(.4,.97,t-.22*dust));
        alpha*= (1.-smoothstep(.56,1.,t+.22*(dust-.45)))*.83;
    } else if(v>31.) {
        vec4 light=wallLight(u,v-32.);
        color=light.rgb;
        alpha*=light.a;
    } else if(v>23.) {
        vec2 p=vec2(u,v-25.);
        float crack=abs(p.y-fractureLine(u));
        float mainTip=smoothstep(-.64,-.47,u)*(1.-smoothstep(.45,.61,u));
        float joint=.12;
        float branchY=fractureLine(joint)-.48*(u-joint)
                +.043*(sin(32.*(u-joint))+.5*sin(63.*(u-joint)));
        float fork=abs(p.y-branchY);
        float branchTip=smoothstep(-.36,-.23,u)*(1.-smoothstep(joint-.012,joint,u));
        float aa=clamp(fwidth(p.y)+.65*fwidth(p.x),.003,.10);
        float core=max((1.-smoothstep(.006,.012+.44*aa,crack))*mainTip,
                (1.-smoothstep(.002,.008+.42*aa,fork))*branchTip*.84);
        float halo=max(exp(-34.*crack)*mainTip,exp(-43.*fork)*branchTip*.69);
        color=mix(vec3(.63,.50,.96),vec3(.975,.94,1.),core);
        alpha*=max(core,.31*halo);
    } else if(v>13.5) {
        float k=v-14.;
        float dust=noise(vec2(.73*u,2.7*k));
        float curl=noise(vec2(1.8*u+.9*dust,7.5*k+dust*1.66));
        float crest=.43+.29*dust+.18*curl;
        float lit=exp(-23.*abs(crest-.09-k))*smoothstep(.34,.76,curl);
        color=color*(.55+.35*dust+.37*curl)+vec3(.56,.39,.21)*lit;
        alpha*=smoothstep(.17,.68,.67*dust+.49*curl)*(1.-smoothstep(crest-.13,crest+.11,k));
    } else if(v>10.) {
        vec2 p=vec2(u,v-12.),spin=pigment.rg*2.-1.;
        float r=length(p), ax=abs(p.x);
        float across=abs(p.y-redSeam(u,spin));
        float ends=smoothstep(.20,.63,ax);
        float tornEnd=smoothstep(.29,.63,noise(vec2(8.*u+spin.y*.66,1.1+spin.x*.68)));
        float reach=(1.-smoothstep(.52,.80,ax))*mix(1.,.62*tornEnd,ends);
        float side=sign(u), foot=side*.27;
        float forkNoise=noise(vec2(23.*(u-foot)+spin.x,6.));
        float forkPath=redSeam(foot,spin)+side*(u-foot)*(.93+.29*side)
                +(.25*forkNoise-.112)*smoothstep(.0,.12,abs(u-foot));
        float fork=abs(p.y-forkPath);
        float forkReach=pigment.b*smoothstep(.26,.30,ax)*(1.-smoothstep(.59,.83,ax));
        float spur=abs(p.y-redSeam(-.13,spin)+.96*(u+.13)
                -.17*(noise(vec2(23.*u+spin.y,7.))-.5)*smoothstep(.0,.09,abs(u+.13)));
        float spurReach=pigment.b*smoothstep(-.14,-.11,u)*(1.-smoothstep(.19,.39,u));
        float aa=clamp(fwidth(p.y)+.47*fwidth(p.x),.002,.095);
        float star=smoothstep(.008,.032,aa);
        float shoulder=max(star*.62,pigment.b);
        float broad=(.007+.069*exp(-7.*ax))*(.85+.15*spin.y);
        float mantle=reach*exp(-mix(5.25,2.8,shoulder)*ax-across/broad)+.56*forkReach*exp(-fork/.065)
                +.50*spurReach*exp(-spur/.063);
        float hot=reach*(1.-smoothstep(.002,.011+.43*aa,across))*exp(-mix(7.0,3.9,shoulder)*ax);
        float tendril=max(forkReach*(1.-smoothstep(.004,.022+.35*aa,fork)),
                spurReach*(1.-smoothstep(.005,.022+.35*aa,spur)));
        float upright=exp(-abs(u)*92.-abs(p.y)*5.8)*(1.-smoothstep(.18,.51,abs(p.y)));
        float blaze=max(hot,max(.77*tendril,upright));
        float pressure=max(mantle,1.20*upright);
        float emission=smoothstep(.046,.89,pressure);
        float grain=coldDust(vec2(u*29.,p.y*16.+sin(4.*u+spin.x)),spin*1.8)
                *smoothstep(.38,.65,r)*(1.-smoothstep(.76,.98,r));
        vec3 red=mix(vec3(.91,.009,.121),vec3(1.,.059,.142),clamp(mantle,0.,1.));
        vec3 filament=mix(vec3(1.,.39,.49),vec3(1.,.86,.84),exp(-5.*ax));
        color=mix(red,filament,blaze);
        color=mix(color,vec3(1.,.98,.955),clamp(1.4*exp(-30.*r)+.53*upright,0.,1.));
        float redAlpha=max(emission,blaze);
        float dustAlpha=grain*.76*(1.-redAlpha);
        float lit=redAlpha+dustAlpha;
        color=(color*redAlpha+vec3(.70,.80,1.)*dustAlpha)/max(.001,lit);
        alpha*=lit;
    } else if (v>7.) {
        float profile=1.-abs((v-8.)*2.-1.);
        alpha*=.22+.78*profile;
    } else if (v>4.5) {
        vec2 p=vec2(u*2.-1.,(v-5.)*2.-1.);
        float belly=p.y/(.18+.33*u);
        float dust=exp(-3.2*belly*belly-3.*(1.-u));
        vec2 head=vec2((p.x-.30)*2.5,p.y*1.8);
        float pin=exp(-4.1*dot(head,head));
        float rim=(1.-smoothstep(.72,1.,abs(p.x)))*(1.-smoothstep(.65,1.,abs(p.y)));
        vec3 tint=mix(vec3(.41,.62,.97),vec3(.74,.47,.93),smoothstep(.56,.92,pigment.b));
        color=mix(tint,vec3(.87,.93,1.),pin);
        alpha*=rim*(.64*dust+.81*pin);
    } else if (v>2.) {
        float h=v-3., layer=pigment.b;
        vec2 phase=pigment.rg*2.-1.;
        float stream=.56+.20*sin(12.*u+phase.x+8.*layer)+.12*sin(24.*u-1.3*phase.y);
        float d=abs(h-stream), aa=clamp(fwidth(h),.012,.24);
        float lip=1.-smoothstep(.029,.078+aa,d);
        float slip=abs(h-stream+.19+.083*sin(18.*u+2.*phase.x));
        float flicker=noise(vec2(14.*u+phase.y*1.2,21.*layer+phase.x*.6));
        float trace=(1.-smoothstep(.013,.041+aa,slip))*smoothstep(.48,.79,flicker);
        float beads=coldDust(vec2(96.*u,h*4.5+2.*stream),phase*.85+layer*9.);
        float run=smoothstep(.44,.74,flicker+.19*sin(23.*u+phase.y+layer*5.));
        float fracture=smoothstep(.25,.76,.5+.5*sin(38.*u+.96*phase.x+7.*layer));
        vec3 rim=mix(vec3(.49,.74,.99),vec3(.79,.56,.97),smoothstep(.55,.92,layer));
        color=mix(rim,vec3(.84,.90,1.),.48*lip*run+beads);
        alpha*=max(beads,run*fracture*max(.87*lip,.50*trace));
    } else {
        vec2 phase=pigment.rg*2.-1.;
        float layer=pigment.b,seed=31.*layer;
        // Material strokes run along the moving, folded sheet. Long cuts split its
        // leading edge into tapered streamers while the belly stays a legible silhouette.
        float large=noise(vec2(5.6*u+.46*phase.y,seed+.38*phase.x));
        float curl=noise(vec2(13.*u+.51*phase.x,seed+1.6*large+1.3*v));
        float eddy=noise(vec2(12.*u+.75*phase.x,v*3.8+seed+2.55*large));
        float flowLine=v+.39*(large-.5)+.19*(curl-.5)+.17*(eddy-.5)+.044*sin(8.*u+1.8*phase.x);
        float stroke=noise(vec2(u*12.8+.49*phase.y,flowLine*22.+seed+3.2*eddy));
        float fibre=noise(vec2(u*37.+.70*phase.x,flowLine*67.+seed+3.1*stroke));
        float rough=(stroke-.5)*.19+(fibre-.5)*.056;
        float edge=min(flowLine-.14,.84-flowLine)+rough;
        float aa=clamp(max(fwidth(flowLine),fwidth(u)),.003,.055);
        float body=smoothstep(-aa,aa+.072,edge);
        for(int j=0;j<5;j++) {
            float k=float(j),begin=.06+.13*k+.035*hash(vec2(seed,k));
            float run=(u-begin)/(.28+.12*hash(vec2(k,seed)));
            float along=clamp(run,0.,1.);
            float track=mix(.20+.105*k+.058*sin(seed+k),j%2==0?1.03:-.06,along*along);
            track+=.07*sin(5.2*along+seed+k)*along;
            float halfWidth=(.018+.11*along)*smoothstep(0.,.30,along);
            float cut=1.-smoothstep(halfWidth,halfWidth+aa+.007,abs(flowLine-track+rough*.48));
            body*=1.-cut*smoothstep(0.,.10,run)*(1.-smoothstep(.96,1.08,run));
        }
        float violet=smoothstep(.50,.98,layer);
        vec3 dark=mix(vec3(.077,.114,.224),vec3(.167,.088,.235),violet);
        vec3 mid=mix(vec3(.235,.395,.67),vec3(.45,.237,.58),violet);
        vec3 pale=mix(vec3(.59,.80,.96),vec3(.78,.63,.92),violet);
        float ridge=flowLine+.19*(eddy-.5)+.065*(stroke-.5);
        float crest=.61+.13*sin(8.*u+.88*phase.x+seed)+.064*(curl-.5);
        float bevel=ridge-crest;
        float facet=smoothstep(-.21,-.035,bevel)*(1.-smoothstep(.003,.065,bevel));
        float patch=smoothstep(.27,.70,.55*large+.30*curl+.22*stroke);
        float shade=.18+.32*eddy+.22*stroke+.11*fibre+.28*facet;
        color=mix(dark,mid,smoothstep(.30,.74,shade));
        color=mix(color,pale,facet*(.18+.69*patch));
        float lip=(1.-smoothstep(.009,.030+aa,abs(bevel)))*(.22+.78*patch);
        color=mix(color,pale,.91*lip);
        float torn=smoothstep(.15,.51,.48*eddy+.34*stroke+.18*fibre-.16*(1.-facet));
        body*=mix(.26,1.,torn);
        float mist=.18*exp(-27.*abs(edge+.041))*smoothstep(.29,.77,stroke);
        float sparks=coldDust(vec2(79.*u,15.*v+2.*large),phase*1.3+seed);
        color+=vec3(.27,.30,.46)*sparks;
        alpha*=max(mist,body*(.59+.33*facet+.08*patch))*smoothstep(0.,.07,u)*(1.-smoothstep(.92,1.,u));
    }
    alpha*=smoothstep(.65,1.9,length(fromEye));
    if(alpha<.008) discard;
    result=vec4(color,alpha);
}
