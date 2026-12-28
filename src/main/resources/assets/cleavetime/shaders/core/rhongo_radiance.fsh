#version 150
// Sampler0 is the current scene, Sampler1 the unmodified pre-hand terrain
// depth, Sampler2 a wrapping 128px noise tile. All field distances are blocks.
uniform sampler2D Sampler0,Sampler1,Sampler2;
uniform mat4 ClipToWorld,WorldToClip;
uniform vec3 Origin,End;
uniform int Kind;
uniform vec4 Dimensions; // warning radius, beam radius, flow clock or terrain phase, spare
uniform vec4 Motion; // tick, player scale or cloud height, strength, observer / caster / hand
in vec2 uv;
out vec4 fragColor;

const vec3 milk=vec3(1.,.87,.48);
const vec3 sun=vec3(1.,.485,.092);
const vec3 fire=vec3(1.,.112,.035);
const vec3 frost=vec3(.18,.81,1.);
const vec3 dusk=vec3(.148,.118,.337);
float sat(float x){return clamp(x,0.,1.);}
float bell(float x){return exp2(-1.442695*x*x);}
float lum(vec3 c){return dot(c,vec3(.233,.666,.101));}
float field(vec2 p){return textureLod(Sampler2,(p+.5)/128.,0.).r;}
vec2 rot(vec2 p,float a){float s=sin(a),c=cos(a);return mat2(c,s,-s,c)*p;}
float fb(vec2 p){
    mat2 r=mat2(1.62,1.23,-1.23,1.62);
    return .51*field(p)+.264*field(r*p+4.07)+.149*field(r*r*p+9.3)+.077*field(r*r*r*p);
}
float turbulent(vec2 p,float t) {
    vec2 d=vec2(field(p+vec2(t,0.)),field(p.yx+vec2(0.,-t)));
    return fb(p+2.53*d+vec2(t*.25,t));
}
float roll(float t,float a,float b,float c,float d){
    return smoothstep(a,b,t)*(1.-smoothstep(c,d,t));
}
vec3 readColor(vec2 p){return texture(Sampler0,clamp(p,vec2(.0002),vec2(.9998))).rgb;}
vec3 terrain(vec2 p) {
    vec4 h=ClipToWorld*vec4(p*2.-1.,texture(Sampler1,p).r*2.-1.,1.);
    return h.xyz/max(.000001,h.w);
}
vec2 screen(vec3 world){
    vec4 h=WorldToClip*vec4(world,1.);
    return .5+.5*h.xy/max(.001,h.w);
}
float visible(vec3 world,float allowance){
    vec4 h=WorldToClip*vec4(world,1.);
    if(h.w<=0.)return 0.;
    vec2 test=.5+.5*h.xy/h.w;
    if(any(lessThan(test,vec2(0.)))||any(greaterThan(test,vec2(1.))))return 0.;
    return 1.-smoothstep(.06,allowance,length(world)-length(terrain(test)));
}
vec3 shoulder(vec3 x) {
    // A warm roll-off keeps ridges in the core of the column readable.
    return min(x,vec3(.78))+.23*(1.-exp(-max(vec3(0.),x-.78)*4.45));
}
vec3 hot(vec3 x){return x*smoothstep(.57,.944,lum(x));}
vec3 halation(vec2 p,float scale) {
    vec2 px=scale/vec2(textureSize(Sampler0,0));
    vec3 halo=vec3(0.);
    // A golden-angle rotated disk. The radius grows quadratically so short
    // edges have a narrow bright penumbra before the far diffusion lobe.
    vec2 dir=vec2(1.,0.);
    for(int i=0;i<14;i++){
        float v=(float(i)+.5)/14.;
        vec2 off=dir*px*(1.3+26.*v*v);
        halo+=hot(readColor(p+off))*(1.-.53*v);
        dir=mat2(-.737369,.67549,-.67549,-.737369)*dir;
    }
    return halo*.096;
}
float line(vec2 p,vec2 a,vec2 b){
    vec2 w=b-a;
    return length(p-a-w*sat(dot(p-a,w)/max(.000001,dot(w,w))));
}

// A short catch along the blade, then thirteen separate pieces pulled back
// into the palm. The local hand pass is masked to the projected weapon.
vec3 handLight(vec3 c,float t,vec2 aspect) {
    vec2 p=(uv-.5)*aspect;
    vec2 g=.714074*Origin.xy/max(.04,-Origin.z);
    vec2 point=.714074*End.xy/max(.04,-End.z);
    float draw=Kind==0?roll(t,.6,5.,11.8,17.97):0.;
    float ritual=Kind==1?roll(t,12.,17.,54.,62.):0.;
    float fold=Kind==1?roll(t,16.,21.,26.,30.):0.;
    float gather=Kind==1?roll(t,22.,29.,31.,34.):0.;
    float breakOut=Kind==1?roll(t,33.9,34.32,34.86,38.7):0.;
    float tree=Kind==1?roll(t,33.92,34.56,53.,58.):Kind==2?roll(t,11.,14.,29.,36.):0.;
    float direct=Kind==4?roll(t,2.,19.,61.9,66.8):0.;
    float charge=Kind==2?roll(t,2.,14.,31.,41.99):0.;
    float enabled=max(max(draw,ritual),max(charge,direct));
    if(enabled<.001)return c;
    vec2 star=g+vec2(-.031,.098)*gather;
    vec2 v=p-star;
    float x=abs(v.x);
    float r=length(v);
    float nearPoint=length(p-point);
    float beam=line(p,g,point);
    float grip=bell(r/.17);
    float mask=max(bell(beam/.168),bell(nearPoint/.19));
    mask=max(mask,(tree+breakOut)*bell(x/.09));
    mask=max(mask,grip);
    if(mask<.002)return c;
    vec3 tint=mix(sun,frost,max(draw,fold));
    float intensity=lum(c);
    float wet=bell(r/.207)*(.64+intensity);
    float edge=smoothstep(.008,.08,length(fwidth(c)));
    vec3 viewed=c*(1.-.27*fold*grip);
    viewed+=tint*(.112+.32*edge)*wet*enabled;
    viewed+=hot(c)*tint*.17*enabled*mask;
    float wake=smoothstep(.038,.17,abs(v.y));
    vec3 bloom=halation(uv,max(1.,float(textureSize(Sampler0,0).y)/720.));
    viewed+=bloom*mask*enabled*(.31+.43*breakOut)*(1.-.68*intensity);
    // The catch star stays above the knuckles instead of drifting over the sleeve.
    float glare=bell((v.y-.067*v.x)/.00285)*exp(-7.*x)+.32*bell(r/.092);
    viewed+=gather*(sun*glare*.74+milk*bell(r/.018));
    viewed+=frost*draw*(.48*bell(nearPoint/.087)+.079*mask);
    viewed+=sun*direct*(.67*bell(nearPoint/.136)+.136*mask);
    vec3 core=(milk*bell(x/.012)+sun*.51*bell(x/.043)+fire*.23*bell(x/.114));
    float shaft=tree*wake*(.49+.12*sin(36.*v.y-1.84*t));
    viewed+=core*shaft+sun*.37*breakOut*grip;
    return mix(c,shoulder(viewed),min(1.,2.7*mask)*enabled);
}

// Lens on a column in world space, cropped by the actual opaque surface.
// This is an analytic line integral evaluated at its closest point.
void column(vec3 ray,float depth,vec3 root,float h,float size,out float dist,out float height,out float vis) {
    float along=clamp(dot(root.xz,ray.xz)/max(.0001,dot(ray.xz,ray.xz)),.0,depth+.015);
    vec3 at=ray*along-root;
    height=at.y;
    vec3 offset=at-vec3(0.,clamp(at.y,0.,h),0.);
    dist=length(offset)/size;
    vis=smoothstep(.05,.26,along)*(1.-smoothstep(depth-.06,depth+size*.25,along));
}

// Clouds curl in the middle distance and brighten from behind. Projecting
// real directions onto the far side of the field avoids a static vignette.
float bank(vec3 local,vec3 ray,float radius,float t,float strength) {
    float b=dot(-local.xz,ray.xz);
    float a=max(.0001,dot(ray.xz,ray.xz));
    float disc=b*b-a*(dot(local.xz,local.xz)-radius*radius);
    float z=(-b+sqrt(max(0.,disc)))/a;
    vec3 p=ray*z-local;
    float y=p.y;
    float fog=roll(y,-.15,.16,1.19,2.29)*smoothstep(.0,.21,disc)*step(.0,z);
    if(fog<.002)return 0.;
    vec2 belt=p.xz*.89;
    float mass=fb(belt*.74+vec2(.019*t,-.021*t));
    // Two orthogonal cross-sections prevent the bank stretching into
    // diagonal bands at tangent incidence. Advection lifts its wisps.
    vec2 flow=vec2(.041*t,3.21*y-.119*t);
    float warp=turbulent(belt*.93+vec2(-.047*t,.61*y),.091*t)-.5;
    float amp=dot(p.xz,p.xz);
    float facing=p.z*p.z/max(.01,amp);
    vec2 warp0=1.76*vec2(warp,warp*.844+mass-.572);
    vec2 cutX=vec2(p.x*3.14,0.)+flow+warp0;
    vec2 cutZ=vec2(p.z*3.14,0.)+flow-warp0;
    float n=mix(fb(cutZ),fb(cutX),facing);
    float thin=fb((p.xz+vec2(.19*y,.47*y))*6.38+flow*.93+vec2(n-1.,n)*3.38);
    float density=(.36+.43*mass)*smoothstep(.216,.64,(n*.63+thin*.37)-.43*(y-1.14));
    float rim=bell((density-.27)/.078)*thin*.41;
    return fog*strength*(rim+1.29*density)*(.69+mass*.41);
}

vec3 birth(vec3 scene,vec3 p,vec3 ray,float depth,float t,vec2 aspect,float vis) {
    float scale=max(.05,Motion.y);
    vec3 at=(p-Origin)/scale;
    float d=length(at.xz);
    bool crown=Kind==1;
    float time=crown?t:14.+(t-14.)*.75;
    float held=crown?roll(t,11.8,23.,53.,66.3):roll(t,4.,13.,31.,41.8);
    float haze=crown?roll(t,14.,28.5,51.,64.):roll(t,6.,15.,29.,41.);
    float cold=crown?roll(t,13.,14.7,22.,31.8):0.;
    float intake=crown?roll(t,18.,30.,31.8,33.83):0.;
    float pinch=crown?roll(t,30.,33.42,33.78,34.32):roll(t,26.,29.36,29.62,30.52);
    float entry=crown?34.:14.;
    float dt=t-entry;
    float shock=roll(dt,-.084,.46,1.18,6.33);
    float ignite=roll(dt,-.086,.34,.94,3.8);
    float lift=crown?roll(t,52.,54.8,56.,61.):roll(t,28.81,30.04,31.,36.5);
    float lit=crown?roll(t,33.88,34.82,53.7,60.6):roll(t,13.9,14.5,30.,38.);
    float wrap=1.-smoothstep(4.5,15.,d);
    float surround=vis*smoothstep(.0,2.49,depth/scale);
    float halo,height,beam;
    column(ray,depth,Origin,6.*scale,scale,halo,height,beam);
    float proximity=1.-smoothstep(3.1,8.,halo);
    float strength=vis*max(proximity,Motion.w>.5?.91:0.);
    float floorLight=exp(-abs(at.y)*3.77)*wrap;
    // Air pressure pushes the real entire image out very briefly at the front,
    // off the first few blocks of floor. No camera rotation or movement input.
    vec2 focus=Motion.w>.5 ? vec2(.52,.483) : screen(End);
    vec2 delta=(uv-focus)*aspect;
    float lens=length(delta);
    float rim=bell((lens-.072-.153*max(.0,dt))/.095)*shock;
    float rise=bell((lens-.048-.128*max(.0,t-13.9))/.046)*cold;
    float suction=bell((lens-.064-.093*max(0.,33.2-t))/.092)*intake;
    vec2 bend=delta/aspect/max(.045,lens)*(.0091*rim+.0037*rise-.004*suction)*strength;
    vec3 orig=readColor(uv-bend);
    vec3 c=orig;
    float l=lum(c);
    float silhouette=smoothstep(.17,.85,lum(c));
    float bg=smoothstep(-.16,1.52,(depth-length(Origin))/scale);
    float bed=floorLight*vis;
    // The moment before the flash is dark, with the silhouettes still visible.
    float night=(.48*haze+.31*pinch)*strength;
    c*=1.-night*(.52+.48*bg)*(1.-.96*silhouette);
    c=mix(c,c*vec3(.42,.45,.87)+dusk*.132*(1.-l),haze*bg*strength*.782*(1.-.96*silhouette));
    c+=dusk*(.076+.171*bg)*haze*surround*(1.-silhouette)*proximity;
    // Warm light reaches the caster and the near folds with a sharper rim.
    vec3 normal0=cross(dFdx(p),dFdy(p));
    vec3 norm=normal0/max(.00001,length(normal0));
    float rimLight=pow(1.-sat(abs(dot(ray,norm))),2.);
    float person=roll(at.y,-.12,.26,1.83,2.44)*bell(d/1.53)*vis;
    c+=person*(lit+.71*shock)*sun*((.089+.098*l)+.39*rimLight)*(1.-.66*silhouette);
    float rolloff=1.-smoothstep(3.,16.,halo);
    if(held>.001&&strength>.01) {
        float veil=bank(Origin/scale,ray,6.,t,haze);
        float farFog=bell((ray.y+.023)/.124)*surround*bg;
        c+=vec3(.917,.623,1.)*(.533*veil+.048*farFog)*haze*strength*bg*(1.-.92*shock);
    }
    // Form and disperse a thin luminous frost field between pieces of cover.
    float n=field(at.xz*2.66+vec2(t*.041));
    float ripple=bell((d-3.86*(1.-exp(-.52*max(0.,t-14.))))/.296);
    float fade=smoothstep(.26,1.14,d);
    c+=frost*bed*cold*(.054+.172*ripple+.076*n)*(.56+.67*l);
    c+=milk*intake*vis*bell(lens/.113)*.088;
    c+=sun*.096*bell(lens/.032)*intake*vis;
    // Warm reflection on real tiles, steps and the near side of the caster.
    float footprint=exp(-d*.483)*bed;
    float reflection=bell(halo/.76)*floorLight*vis*fade;
    vec3 surface=(sun*(.48+.32*lit)+milk*.16)*(.29+.71*l);
    float pulse=bell((d-4.9*(1.-exp(-max(0.,dt)*.49)))/.54);
    vec3 front=fire*(.37*shock+.087*ignite);
    float spray=fb(at.xz*1.78+vec2(-time*.027,0.));
    c+=surface*(lit+.48*lift)*footprint*(.23+spray*.73);
    c+=front*bed*(.31+.96*pulse)*(.33+.58*l+.31*n);
    c+=milk*(.11+.33*spray)*reflection*(.79*lit+.29*shock);
    float protect=smoothstep(.57,.84,l);
    float red=strength*shock*(1.-protect*.94);
    c=mix(c,c*vec3(1.21,.532,.54)+fire*(.062+.116*silhouette),red*.75);
    c+=sun*(.108*ignite+.073*lift)*surround*rolloff;
    c+=fire*rim*.11*strength;
    // Feathered, irregularly illuminated rolls of fine dust at ankle height.
    float ring=max(0.,dt);
    if(ring>.01 && ring<15. && strength>.001) {
        vec3 o=Origin/scale;
        float radius=.32+4.73*(1.-exp(-.294*ring));
        float a=max(.0001,dot(ray.xz,ray.xz)),b=dot(o.xz,ray.xz);
        float disc=b*b-a*(dot(o.xz,o.xz)-radius*radius);
        float fog=0.;
        for(int i=0;i<2;i++){
            float z=(b+(i==0?-1.:1.)*sqrt(max(.0,disc)))/a;
            vec3 q=ray*z-o;
            float height0=(.1+.96*(1.-exp(-.24*ring)));
            vec2 flow=vec2(q.x*.93+q.z*.66,q.y)-vec2(.022*ring,.092*ring);
            float billow=turbulent(flow*3.1,-ring*.066);
            float roll0=bell((q.y-(.32+.48*billow)*height0)/(.1+height0*.54));
            float f=smoothstep(.03,.32,z)*smoothstep(.0,.52,disc)
                   *(1.-smoothstep(depth/scale-.18,depth/scale+.27,z));
            fog+=roll0*f*smoothstep(.25,.83,billow);
        }
        c+=mix(vec3(.629,.677,.931),vec3(1.,.739,.512),shock)*fog*roll(ring,.01,2.48,5.1,14.81)*strength*.33;
    }
    if(Motion.w<.5) {
        // A narrow volatile core surrounded by falling orange flux.
        float fireLine=(lit+.48*ignite)*beam;
        float corona=bell(halo/.103)+.26*bell(halo/.387);
        float stream=field(vec2(height*4.46-.56*t,halo*6.71));
        c+=sun*(.38+.34*stream)*corona*fireLine;
        c+=vec3(1.,.988,.871)*bell(halo/.024)*fireLine*1.06;
        c+=sun*bell(lens/.097)*ignite*.59*vis;
    }
    float head=bell(lens/.204);
    c+=(sun*.076+milk*.04)*surround*head*(lit+lift);
    if(lit+shock+intake+lift+cold>.001 && strength>.001) {
        vec3 glow=halation(uv,max(.9,float(textureSize(Sampler0,0).y)/774.));
        c+=glow*(sun*.3+milk*.23+frost*.32*cold)*(1.-.65*l)*strength*held;
    }
    return mix(orig,shoulder(c),sat((held+lit+cold+shock+lift)*strength));
}

// Light under the cloud rim falls across facing terrain. The tilted axis
// matches RhongoSky, including the displacement between cloud and target.
// Two leading shock fronts and the returning dust bank are intersected in block space.
// The closest wall rolls over the observer instead of stretching with the viewport.
// Packed adjacent Z slices, from the same seamless 128px field as the overcast.
// One bilinear read supplies the lower and upper slices of each noise cell.
float cloud3(vec3 p) {
    vec3 cell=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    vec2 ij=cell.xy+vec2(37.,17.)*cell.z+f.xy+.5;
    vec2 n=textureLod(Sampler2,ij/128.,0.).rg;
    return mix(n.x,n.y,f.z);
}
float boil(vec3 p) {
    mat3 turn=mat3(0.,.8,.6,-.8,.36,-.48,-.6,-.48,.64);
    float base=cloud3(p);
    p=turn*p*2.14+base*1.23;
    float shape=cloud3(p);
    p=turn*p*2.08+shape*.91;
    return base*.506+shape*.291+cloud3(p)*.143+cloud3(turn*p*2.18)*.06;
}

// Integrate only the two sections of the ray that actually cross the toroidal
// blast. The near wall can occlude the far wall as the viewer is overtaken.
// The lit nose moves one radius every 15.5 ticks, then decelerates outside.
vec3 scour(vec3 color,vec3 ray,float depth,float t,float radius,float deck){
    float life=roll(t,.19,2.94,40.,85.);
    if(life<.001) return color;
    vec3 eye=-Origin;
    float speed=t<15.5?t/15.5:1.+.323*(1.-exp(-.152*(t-15.5)));
    float crest=max(.01,speed*radius);
    float lift=1.-exp(-.096*t);
    float extent=radius*(.019+.19*lift+.131*smoothstep(10.,66.,t));
    float height=min(deck*.76,radius*(.031+.36*lift+.18*smoothstep(23.,54.,t)));
    float aa=max(.00001,dot(ray.xz,ray.xz));
    float b=dot(eye.xz,ray.xz);
    float mid=-b/aa;
    float rr=dot(eye.xz,eye.xz)-b*b/aa;
    float outR=crest+.38*extent,inR=max(.0,crest-1.36*extent);
    if(rr>outR*outR)return color;
    float outer=sqrt(max(0.,(outR*outR-rr)/aa));
    float inner=sqrt(max(0.,(inR*inR-rr)/aa));
    float minY=-.35*height,maxY=height*1.34;
    float down=ray.y<.0?min(-.0001,ray.y):max(.0001,ray.y);
    float low=(minY-eye.y)/down,high=(maxY-eye.y)/down;
    float k0=max(.18,min(low,high)),k1=min(depth,max(low,high));
    if(k1<=k0)return color;
    float hot=1.-smoothstep(1.6,33.,t);
    float opacity=0.;
    vec3 mass=vec3(0.);
    for(int side=0;side<2;side++) {
        float from=max(k0,side==0 ? mid-outer:mid+inner);
        float to=min(k1,side==0 ? mid-inner:mid+outer);
        if (to<=from)continue;
        float stepLength=(to-from)/9.;
        for(int i=0;i<9;i++) {
            float k=from+(float(i)+.5)*stepLength;
            vec3 v=eye+ray*k;
            float r=length(v.xz),x=(r-crest)/extent;
            float y=v.y/height;
            vec2 normal=v.xz/max(.005,r);
            vec3 drift=vec3(normal.x,y,normal.y);
            vec3 p=drift*vec3(14.5,5.83,14.5);
            p.xz=rot(p.xz,.0012*t);
            p.xz+=normal*(3.6*x-.049*t);
            p.y-=.094*t;
            float cap=cloud3(vec3(normal*7.1,.024*t));
            // The shock curls over itself. Expose the opaque, cooler underside
            // and let light escape only through the near edge and torn holes.
            float curl=cloud3(p*.72+vec3(.09*t,.042*t,-.02*t));
            float crestHeight=.4+.66*cap;
            float u=x+.41+.38*y+.14*(curl-.5);
            float g=y/crestHeight;
            float edge=1.-length(vec2(u*1.62,(g-.19)*1.46));
            if(edge<-.53)continue;
            p.y+=u*1.87;
            p.xz+=normal*(1.6*curl+2.17*g);
            float n=boil(p);
            float profile=edge*.72+(n-.526)*1.21+(curl-.5)*.49;
            float coverage=smoothstep(-.094,.317,profile)*smoothstep(-.346,.041,y)*(1.-smoothstep(.94,1.34,y));
            if(coverage<.001)continue;
            float rim=bell((profile-.063)/.238);
            float face=sat(.22+.38*n+.46*g+.19*rim);
            vec3 shade=mix(vec3(.066,.055,.084),vec3(.197,.089,.072),hot);
            vec3 ash=mix(vec3(.391,.303,.28),vec3(1.,.685,.335),hot);
            vec3 lit=mix(shade,ash,face*face);
            lit+=milk*rim*(.16+.46*hot)*(.32+.61*face);
            lit+=sun*(hot*(.17+1.21*rim)+.053)*(.34+.81*n);
            lit+=vec3(1.,.756,.348)*pow(hot,1.8)*(.17+1.89*bell((g-.12)/.32));
            float density=life*coverage*(1.-exp(-3.77*stepLength/extent));
            density*=smoothstep(.26,1.86,k);
            mass+=(1.-opacity)*density*lit;
            opacity+=(1.-opacity)*density;
            if(opacity>.977)break;
        }
        if(opacity>.977)break;
    }
    return color*(1.-opacity*(1.-.297*hot*smoothstep(.41,.92,lum(color))))+mass;
}

// A broken column of dust folds over on the rising head. Sample actual volume,
// not a scaled cylinder or a sequence of camera-facing pictures.
vec3 cloudfire(vec3 color,vec3 ray,float depth,float t,float radius,float deck) {
    float life=roll(t,.21,4.42,23.,61.);
    if(life<.001) return color;
    float grow=1.-exp(-.152*t);
    float loft=1.-exp(-.043*t);
    float w=radius*(.056+.247*grow+.442*loft);
    float h=min(deck*.92,radius*(.097+.679*grow+1.42*loft));
    vec3 eye=-Origin;
    vec3 extent=vec3(w*1.24,h*.78,w*1.24);
    vec3 center=vec3(0.,h*.446,-h*.075);
    vec3 o=(eye-center)/extent,d=ray/extent;
    float a=dot(d,d),b=dot(o,d),c=dot(o,o)-1.;
    float disc=b*b-a*c;
    if(disc<=0.)return color;
    float k0=max(.15,(-b-sqrt(disc))/a),k1=min(depth,(-b+sqrt(disc))/a);
    if(k1<=k0)return color;
    float heat=1.-smoothstep(8.,54.,t);
    float glow=1.-smoothstep(2.,29.,t);
    float raw=0.;
    vec3 scattered=vec3(0.);
    // Thin rays take short, proportionately thin samples, with no bright rim at the bounds.
    float dk=(k1-k0)/14.;
    for(int i=0;i<14;i++) {
        vec3 v=eye+ray*(k0+(float(i)+.5)*dk);
        float y=v.y/h;
        if(y<-.22 || y>1.09)continue;
        vec2 r=rot((v.xz+vec2(0.,v.y*.148))/w,.023*t-1.236*y);
        float edge=length(r);
        float spread=.188+.343*bell((y-.051)/.193)+.557*bell((y-.673)/.228);
        if(edge>spread+.39)continue;
        vec3 advect=vec3(r.x,2.31*y,r.y)*3.13+vec3(-.014*t,-.099*t,.027*t);
        float curl=cloud3(advect*.75+vec3(-.021*t,.053*t,.021*t));
        // Fold the plume into itself, with a dark trailing core and lit boiling pockets.
        advect.y+=1.52*edge-1.71*curl;
        advect.xz+=r*vec2(1.5,1.93)*(curl-.39);
        float foam=boil(advect);
        float rise=1.-smoothstep(.73,.992,y);
        float density=spread-edge+.64*(foam-.538)+.41*(curl-.518)-1.04*(1.-rise);
        float layer=smoothstep(-.158,.243,density)*smoothstep(-.221,.013,y);
        // The cap continues up while the base is pulled off the exposed bore.
        float lift=smoothstep(8.,33.,t)*(.83+.17*smoothstep(.04,.31,edge));
        layer*=1.-.975*lift*(1.-smoothstep(.072,.483,y));
        if(layer<.001)continue;
        float outer=bell((density-.036)/.173);
        float fireball=bell((y-.193-.23*grow)/.375);
        float shade=sat((foam-.226)*1.22+.31*outer+.14*y);
        vec3 cc=mix(vec3(.054,.041,.079),vec3(.613,.478,.406),shade*shade);
        cc+=milk*outer*(.139+.35*heat)*(.47+.53*foam);
        cc+=sun*heat*(1.46*outer+.37*foam+fireball*.51+.71*shade*shade);
        cc+=vec3(1.,.838,.484)*glow*glow*(.15+1.46*fireball)*(.51+foam);
        float opacity=layer*life*(1.-exp(-6.12*dk/w));
        scattered+=(1.-raw)*opacity*cc;
        raw+=(1.-raw)*opacity;
        if(raw>.977)break;
    }
    return color*(1.-raw*(1.-.35*heat*smoothstep(.5,.91,lum(color))))+scattered;
}

// Dense material thrown up from the ground. This shallow, expanding layer
// travels behind the pressure front and spends much longer settling back into
// the basin. Both the base plane and the depth test are in level coordinates.
vec3 settling(vec3 scene,vec3 ray,float depth,float t,float radius,float deck) {
    float life=roll(t,.0,3.6,32.,101.);
    if(life<.001 || radius<8.)return scene;
    vec3 eye=-Origin;
    float age=max(0.,t);
    float w=radius*(.121+1.149*(1.-exp(-.104*age)));
    float h=min(deck*.53,radius*(.061+.391*(1.-exp(-.13*age))))*(1.-.72*smoothstep(28.,95.,t));
    float wind=t;
    vec3 extent=vec3(w*1.14,h*1.39,w*1.14);
    vec3 pp=eye/extent,rd=ray/extent;
    float a=dot(rd,rd),b=dot(pp,rd),c=dot(pp,pp)-1.;
    float disc=b*b-a*c;
    if(disc<=.0)return scene;
    float enter=max(.1,(-b-sqrt(disc))/a),leave=min(depth,(-b+sqrt(disc))/a);
    if(leave<=enter)return scene;
    float glow=1.-smoothstep(10.,75.,t);
    float orange=1.-smoothstep(10.,27.,t);
    // The faster pressure wave and the slower falling stone have separate
    // fronts. Drive the latter from *received* terrain, never from the clock
    // alone. Let the player inside it keep sight of the advancing fracture.
    float measured=Dimensions.y/max(1.,radius);
    float horizon=smoothstep(.044,.34,eye.y/radius)*mix(.32,1.,smoothstep(.10,.58,eye.y/max(1.,length(eye))));
    float peel=smoothstep(.018,.16,measured)*horizon*roll(t,4.,16.,58.,86.);
    float lip=mix(min(measured,1.04),1.34,smoothstep(48.,81.,t));
    float dk=(leave-enter)/10.;
    float alpha=0.;
    vec3 mass=vec3(0.);
    for(int i=0;i<10;i++) {
        float k=enter+(float(i)+.5)*dk;
        vec3 v=eye+ray*k;
        vec2 xz=v.xz/w;
        float r=length(xz);
        float y=v.y/h;
        if (r>1.13 || y>1.32) continue;
        float fineDust=exp(-abs(y)*2.31);
        float edge=1.-smoothstep(.73,1.131,r);
        vec2 map=rot(xz,.00291*wind-.28*r);
        vec3 p=vec3(map*7.36,.039*wind+2.06*y);
        float span=cloud3(p*.62+vec3(.017*wind,2.71,-.014*wind));
        p.xy*=1.26-.042*min(4.,y)+.24*span;
        p.z+=1.93*r;
        float n=boil(p+vec3(.024*wind,.019*wind,.026*wind));
        float cap=.142+.311*(1.-r)+.431*span+.89*(n-.47);
        float material=1.-smoothstep(cap-.37,cap+.31,y);
        float density=(material*(.27+.77*n)+.59*fineDust)*edge*smoothstep(-1.38,-.46,y);
        // A horizontal cutoff becomes a razor-straight lid when the eye
        // crosses the top of the dust. Let wind tear the last banks apart
        // before the integration bound, including the layer under a low roof.
        float plume=.74+.38*span+.143*(n-.48);
        density*=(.41+.59*smoothstep(.0,.39,r+.14))*(1.-smoothstep(plume-.36,plume+.10,y));
        density*=1.-smoothstep(.74,1.,dot(v/extent,v/extent));
        // Heavier ejecta run ahead of the view. The wind opens the
        // centre first, uncovering the incandescent rock behind the front.
        // The charge eats the centre first. Break the inner sheet into strands
        // while the lateral wall of debris is still travelling to the perimeter.
        float window=smoothstep(5.,22.,t-48.*r*r+5.*(span-.5));
        float groundRadius=length(v.xz)/radius;
        float bankLine=groundRadius-lip+.22*(span-.5)+.114*(n-.52);
        float crest=bell((bankLine+.014)/.133)*peel;
        // Spill the low bank over the torn lip. A lighter, sun-facing crest
        // becomes visible as individual clouds peel off and the red floor opens.
        window*=1.-.86*peel*smoothstep(-.156,.006,bankLine);
        density*=1.-.981*window;
        float fleck=bell((y-.073-.263*(n-.46)-.154*crest)/.221);
        density+=crest*(1.18*fleck+.58*fineDust)*(.19+1.31*span)*smoothstep(-.64,-.23,y);
        float stone=bell((y-cap+.13)/.261);
        float embers=bell((n-.376)/.045)*bell((y-.019)/.246);
        float fall=1.-smoothstep(.087,.94,r);
        float facing=clamp(.69*n+.27*stone+.059+.13*y+.22*span,0.,1.);
        vec3 col=mix(vec3(.055,.042,.066),vec3(.636,.487,.326),facing*facing);
        col+=milk*(.134+.227*glow)*stone*span;
        col+=sun*(.14+.85*fall)*glow*(.317+1.16*n+.977*embers);
        col+=vec3(1.,.718,.269)*(.19+1.81*orange)*orange*(fall+.42*n);
        float grit=smoothstep(.272,.747,n*.53+span*.47);
        col*=1.-.38*crest*(1.-grit);
        col+=crest*(sun*(.29+.32*glow)*(.13+.78*stone+.30*fall)+milk*.48*fleck*grit);
        float close=smoothstep(1.,33.,k);
        float opacity=life*life*(1.-exp(-4.94*density*dk/h))*(.29+.71*close)*smoothstep(.48,4.6,k);
        mass+=col*(1.-alpha)*opacity;
        alpha+=(1.-alpha)*opacity;
        if(alpha>.981)break;
    }
    return scene*(1.-alpha)+mass;
}

// Particles cross several fixed, non-parallel planes in the world. An approaching
// front throws soot ahead of it. Hot chips then spiral out of the returning wind.
// Each ray stops at the first opaque surface so a wall can still screen the effect.
vec3 cinders(vec3 c,vec3 ray,float depth,float age,float radius,float fade) {
    vec3 eye=-Origin;
    float r=length(eye.xz)/radius;
    float front=age-15.5*min(1.3,r);
    float near=1.-smoothstep(1.14,1.59,r);
    float air=(1.-smoothstep(.17,.61,abs(eye.y)/radius))*near;
    if (front< -1.6||air<.005||depth<.5) return c;
    float kick=roll(front,-1.61,.83,6.,23.);
    float warm=roll(front,.71,13.,59.,159.);
    float release=(.54+.42*warm)*roll(front,-1.56,6.,142.,223.);
    float clock=max(0.,front);
    vec2 outward=normalize(eye.xz+vec2(.13,-.23));
    for(int i=0;i<6;i++) {
        float j=float(i),angle=j*2.423+.64;
        vec2 n=vec2(cos(angle),sin(angle)),x=vec2(n.y,-n.x);
        float cosine=dot(ray.xz,n);
        if(abs(cosine)<.134)continue;
        float spacing=2.61+j*1.324;
        float phase=dot(eye.xz,n)/spacing+.167*j;
        float section=floor(phase);
        float dk=(section-phase+step(.0,cosine))/cosine*spacing;
        float gate=smoothstep(.62,2.23,dk)*(1.-smoothstep(.67,1.0,dk/spacing))
                    *smoothstep(.13,.53,abs(cosine))*smoothstep(.04,.47,depth-dk);
        if (gate<.003) continue;
        float dir=dot(x,outward);
        float lift=1.-exp(-clock*.119);
        vec3 p=eye+ray*dk;
        float d=1.17+.23*j;
        vec2 v=vec2(dot(x,p.xz)-dir*(j*.82+7.9)*lift+clock*(.032+.023*j),
                    p.y-(.85+.67*j)*lift+clock*(.024+.013*j))/d;
        vec2 cell=floor(v);
        vec3 seed=textureLod(Sampler2,(cell+vec2(51.*j,37.*j)+.5)/128.,0.).rgb;
        float mass=fract(seed.x*63.77+seed.y*27.13+seed.z*15.9);
        float flare=sin(clock*(.13+.09*mass)+91.*seed.x);
        vec2 dest=.12+.76*fract(vec2(seed.xy*5.91+seed.yx*2.76));
        dest.x+=.086*flare;
        dest.y+=.052*cos(.084*clock+13.*seed.y);
        vec2 q=fract(v)-dest;
        q=rot(q,atan(dir*(.82*kick-.056*j),.17+.31*warm)+.71*flare);
        float size=(.45+mass*mass*1.81)*(.0071+.016*kick+.0054*warm);
        float pixel=dk/float(textureSize(Sampler0,0).y)/d;
        float extent=max(pixel*.84,size);
        float hot=smoothstep(.4,.85,fract(seed.x*18.31+seed.y*.73))*(.81+.19*flare);
        float a=length(q/vec2(extent,extent*(1.26+1.21*mass+kick*4.61)));
        float visibility=air*gate*fade*(.39*kick+release)*min(1.,size/extent);
        float fleck=1.-smoothstep(.41,1.05,a);
        vec3 core=mix(vec3(.029,.017,.019),vec3(1.76,.42,.017),hot);
        c=mix(c,core,visibility*fleck*.98);
        c+=visibility*hot*(sun*.87*exp(-.87*a)+milk*.91*bell(a*1.93));
    }
    return c;
}

// The direct strike exposes incandescent seams on the newly visible rock.
// Derive colour and heat from position below the former street, never from the HUD.
vec3 cooling(vec3 c,vec3 loc,float t,float radius,float range) {
    float r=length(loc.xz)/radius;
    float activeFloor=roll(r,-.08,.06,.72,1.061)*smoothstep(.02,3.5,-loc.y)*smoothstep(.2,2.,range);
    if(activeFloor<.001 || t<.35)return c;
    // Match LanceCrater.depth in block space. The light bank is broken by the
    // same tilted shelves as the solid terrain, right out to the cooling rim.
    vec2 q=loc.xz;
    float phi=Dimensions.z;
    float angle=atan(q.y,q.x+.00001);
    float fold=sin(q.x*.091+q.y*.037+phi)*cos(q.y*.069-q.x*.057);
    float grit=sin(q.x*.49+q.y*.33)*cos(q.y*.71-q.x*.12+phi);
    float shift=sin(.058*q.x-.022*q.y+1.93*phi)*cos(.037*q.y+.018*q.x-phi);
    float curl=.064*shift+.043*sin(5.7*r+phi+angle*3.)+.04*fold;
    float g=13.*(angle-.46*r+.061*sin(4.*angle+r*5.8+phi)+curl+.009*grit);
    float pulse=sin(.13*t-11.*r+loc.y*.13);
    float vein=bell((1.-cos(g))/.19);
    float s=fb(loc.xz*.25+.12*loc.y);
    float heat=(.16+.79*vein)*smoothstep(.21,.816,s+.19*pulse)+.13*bell((s-.51)/.027);
    float front=smoothstep(.03,.16,t/15.5-r+.07);
    float a=activeFloor*front*roll(t,.38,8.,88.,156.);
    float edge=bell((s-.68+.085*pulse)/.062);
    float lower=smoothstep(.036,.44,-loc.y/radius);
    float fault=vein*(.18+.82*smoothstep(.29,.7,s+.18*fold+.14*shift));
    float fissure=fault*(.75+.25*pulse)+.067*edge;
    c*=1.-a*lower*.41;
    c+=a*vec3(1.,.371,.052)*(1.-smoothstep(26.,101.,t))*(2.51*fissure+.48*heat);
    c+=a*sun*.48*lower*lower*(1.-smoothstep(21.,83.,t));
    c*=1.-.19*a;
    c+=a*(vec3(1.,.231,.017)*(.074+.57*heat)+milk*.19*heat*heat);
    return c;
}

vec3 storm(vec3 scene,vec3 p,vec3 ray,float depth,float dt,vec2 aspect) {
    float deck=max(3.,Motion.y);
    float height=End.y-Origin.y;
    vec3 axis=vec3(0.,1.,-.193);
    vec3 throat=Origin+axis*deck;
    vec3 head=Origin+axis*height;
    float progress=sat(1.-height/deck);
    float open=smoothstep(.035,.54,progress);
    // The CPU supplies signed ticks relative to impact. Pressure and afterglow stay in real time.
    float strike=roll(dt,-.09,.23,1.4,7.);
    float late=roll(dt,-.09,.6,5.,21.);
    float pressure=roll(dt,-28.,-4.,0.,12.);
    vec2 center=screen(Origin+vec3(0.,.62,0.));
    float range=length(Origin);
    // The source is a column. A lamp, a mob or a stair hiding its bottom
    // sample must not switch off a whole courtyard of illuminated dust.
    // Keep the point sample for the small lens kick, and gate the reflected
    // light by the visible shaft above it. Never probe above a low ceiling.
    float limit=visible(Origin+vec3(0.,1.,0.),1.);
    float glare=visible(head,1.4);
    float sky=visible(throat,3.);
    float heightBand=min(18.,deck*.72);
    float shaft=visible(Origin+axis*(heightBand*.188),.59)
               +visible(Origin+axis*(heightBand*.446),.67)
               +visible(Origin+axis*heightBand,.86);
    float column=smoothstep(0.,2.24,shaft+.48*limit);
    vec3 local=p-Origin;
    float d=length(local.xz);
    float r=max(.01,depth);
    vec3 forward=throat/max(.001,length(throat));
    float gap=length(forward-ray);
    float axisDistance=length(cross(p-throat,normalize(axis)));
    float corridor=1.-smoothstep(deck*.39,deck*1.5,axisDistance);
    float veil=smoothstep(.14,1.,depth/deck);
    float far=bell(gap/.57)*veil;
    float fov=sat(max(max(sky,glare*smoothstep(.0,.06*deck,height)),max(veil,column)));
    // The wall of grit occupies the space in front of the sky. Intersect
    // the ray with that wall even when its depth sample is on the horizon.
    float envelope=max(3.,Dimensions.x);
    float toAxis=length(cross(ray,Origin));
    float ash=max(0.,dt);
    float drift=step(0.,dot(ray,Origin))*(1.-smoothstep(envelope*1.08,envelope*1.46,toAxis));
    float influence=max(corridor,far);
    if(dt>.09 && ash<166.) {
        float crown=length(cross(ray,Origin+vec3(0.,.64*envelope,-.07*envelope)));
        float lifted=1.-smoothstep(envelope*1.24,envelope*1.67,crown);
        influence=max(influence,max(drift,lifted));
        fov=max(fov,influence*smoothstep(.4,4.,depth));
    }
    if(influence*fov<.002)return scene;
    vec3 c=scene;
    // In a storm the bright vanilla far fog otherwise cuts a white band between
    // the storm deck and terrain. Only grade its distant low-saturation fringe.
    float bank=bell((ray.y+.064)/.123)*smoothstep(.23,.61,depth/deck);
    float white=smoothstep(.416,.841,lum(c))*(1.-smoothstep(.079,.286,max(c.r,c.b)-min(c.g,c.b)));
    c=mix(c,vec3(.221,.151,.182)+c*vec3(.186,.095,.119),
            bank*white*.923*(1.-smoothstep(34.,88.,dt)));
    vec2 delta=(uv-center)*aspect;
    float lens=length(delta);
    float outward=bell((lens-.025-.122*max(.0,dt))/.083)*strike*limit;
    float reached=envelope*(dt<15.5?max(.0,dt)/15.5:1.+.323*(1.-exp(-.152*(dt-15.5))));
    float radial=length(Origin.xz);
    float overrun=bell((radial-reached)/max(1.,envelope*.135))*roll(dt,.0,1.2,21.,32.);
    vec2 shear=uv-vec2(.5);
    float snap=roll(dt,-.08,.24,1.13,4.81)*max(limit,column);
    if(snap+overrun>.002) {
        vec2 slip=.034*shear*(snap+overrun);
        c=.55*c+.26*readColor(uv+slip)+.19*readColor(uv+slip*2.28);
    }
    if(outward>.004)c=readColor(uv-.012*delta/aspect/max(.04,lens)*outward);
    float l=lum(c);
    c*=1.-.29*roll(dt,-6.4,-1.85,-.43,.28)*(1.-smoothstep(.48,.821,l));
    float base=1.-smoothstep(.4*deck,1.2*deck,d);
    float nearFloor=1.-smoothstep(.2*deck,.88*deck,abs(local.y));
    float bed=base*nearFloor;
    float sunlit=smoothstep(.45,.87,l);
    // Moving, broken caustics. Avoid changing the hue of gold already
    // painted on the windows or the actual white spearhead.
    float light=dot(normalize(throat-p+vec3(.0001)),vec3(0.,1.,0.));
    float lane=field(vec2(local.x*.086,local.z*.074)+.008*dt+local.y*.02);
    float pattern=fb(rot((local.xz+vec2(0.,.193*local.y))*(7.5/deck),.00872665*dt)+3.41);
    float sheet=smoothstep(.273,.794,pattern*.86+.14*lane);
    float overhang=max(.15,.62+.38*light);
    float visibility=smoothstep(.24,1.1,r);
    float before=1.-smoothstep(-2.,3.,dt);
    float haze=overhang*visibility*(1.-.73*sunlit)*bed;
    float shade=(.3+.21*open)*before*sat(corridor+veil*.45)*(1.-sunlit);
    c*=vec3(1.-shade*.91,1.-shade,1.-shade*.61);
    c+=vec3(.042,.024,.097)*shade;
    c+=sun*haze*(.32*open+.075+.24*pressure)*sheet*(.33+1.36*l);
    c+=sun*far*open*.092*(1.-l);
    // A single broad front expanding with the projectile's world footprint.
    float radius=envelope;
    float wave=bell((d-reached)/max(.6,radius*.073));
    float ground=exp(-abs(local.y)/14.)*visibility;
    // A hot, short core, then the larger travelling lip. Lighting the whole
    // plane uniformly would draw a hard rectangle at the last visible chunk.
    float relative=d/radius;
    float reflected=bell(relative/.573)*(1.-smoothstep(.73,1.14,relative));
    float entry=roll(dt,-.08,.43,1.1,8.5);
    float tongue=bell((relative-.14*entry-.117*sheet)/.25);
    float contact=(.39*strike+.178*late)*(.57+sheet*.71)*ground*reflected;
    float front=wave*late*ground*(1.-smoothstep(.69,1.21,relative));
    c+=milk*(contact+.47*front+.191*entry*tongue*ground);
    c+=fire*ground*(late*.155*reflected+entry*.189*tongue);
    // Dust already suspended above the perimeter catches light before
    // the pressure front lifts it. Stop at opaque depth, including steep
    // slopes. This is a world-space layer, so it continues past view fog.
    float highView=smoothstep(.057,.31,-Origin.y/radius)*smoothstep(51.,135.,radius);
    float scattering=highView*roll(dt,-52.,-4.,19.,68.);
    if(scattering>.004 && ray.y<-.021) {
        float lightPath=0.;
        vec3 mist=vec3(0.);
        for(int bandId=0;bandId<3;bandId++) {
            float i=float(bandId);
            float y=(.132-.052*i)*radius;
            float k=(Origin.y+y)/ray.y;
            if(k<.2 || k>depth)continue;
            vec2 q=ray.xz*k-Origin.xz;
            float rangeXZ=length(q)/radius;
            float span=roll(rangeXZ,.391,.944,1.31,1.886);
            if(span<.002)continue;
            vec2 eddy=rot(q/radius,.003*dt+.174*i+.24*rangeXZ);
            float ink=fb(eddy*7.+i*3.17+vec2(.021*dt,0.));
            float density=span*scattering*(.086+.097*i)*(.66+1.26*ink);
            float block=smoothstep(0.,.067*radius,depth-k);
            float layer=density*block*smoothstep(.021,.21,-ray.y);
            vec3 shade=mix(vec3(.077,.061,.096),vec3(.236,.152,.089),ink);
            shade+=sun*(.31*late+.16*pressure)*ink;
            mist+=shade*layer*(1.-lightPath);
            lightPath+=(1.-lightPath)*layer;
        }
        c=c*(1.-lightPath)+mist;
    }
    if(dt>.10 && ash<166.) {
        float river=bell((.24+.51*sheet-.84*lane)/.067);
        float pit=(1.-smoothstep(.66*radius,1.14*radius,d))*roll(dt,3.,21.,49.,97.);
        float edge=bell((d-.687*radius-.22*radius*sheet)/(.093*radius));
        float walls=1.-smoothstep(.089*radius,.323*radius,local.y);
        c+=pit*walls*(fire*.44*river+sun*(.24*lane+.39*edge));
        if(dt<98.)c=cloudfire(c,ray,depth,dt,radius,deck);
        c=cooling(c,local,dt,radius,depth);
        c=settling(c,ray,depth,ash,radius,deck);
        if(dt<98.)c=scour(c,ray,depth,dt,radius,deck);
        if(radius>12.)c=cinders(c,ray,depth,dt,radius,1.-smoothstep(106.,164.,ash));
    }
    c+=sun*strike*limit*(.25*bell(lens/.21)+.33*outward);
    // A short negative exposure and one bright leading lip make contact readable.
    c+=milk*(.17*snap+.104*overrun)*(1.-.47*l);
    float hotzone=sat(far+corridor*pressure*.3+late);
    if(hotzone>.003 && (open+late)>.01) {
        vec3 gleam=halation(uv,max(.85,float(textureSize(Sampler0,0).y)/661.));
        c+=gleam*(sun+.64*milk)*(.21+.19*strike)*hotzone*(1.-.9*sunlit);
    }
    return mix(scene,shoulder(c),influence*fov*(1.-smoothstep(123.,165.94,ash)));
}

// Low release. A pressure wave races over nearby surfaces along the actual
// line between the weapon and the first obstruction, rather than the cursor.
// Two concentric banks of fire rise from the ground. Intersect each
// cylinder with the view ray so a strafing or orbiting observer sees the same
// plumes crossing, and reject all samples that are behind terrain or a player.
vec3 bankFire(vec3 color,vec3 ray,float depth,float t) {
    float u=roll(t,.1,6.5,17.,29.);
    if(u<.002)return color;
    float unit=max(Motion.y,.05);
    vec3 eye=(vec3(0.,1.36,0.)-Origin)/unit;
    vec2 forward=End.xz-Origin.xz;
    forward/=max(length(forward),.001);
    float aa=dot(ray.xz,ray.xz);
    if(aa<.00025 || length(eye)>42.)return color;
    float b=dot(eye.xz,ray.xz);
    float cap=smoothstep(1.,8.,t);
    vec3 fireTint=vec3(0.);
    float light=0.;
    for(int i=0;i<2;i++){
        float bank=float(i);
        float rad=1.78+bank*.632+.128*sin(.38*t);
        float disc=b*b-aa*(dot(eye.xz,eye.xz)-rad*rad);
        if(disc<=0.)continue;
        float grad=smoothstep(0.,.9,disc);
        for(int j=0;j<2;j++){
            float k=(-b+(j==0?-1.:1.)*sqrt(disc))/aa;
            if(k<=.013 || k*unit>depth)continue;
            vec3 v=eye+ray*k;
            if(v.y<-.08 || v.y>6.)continue;
            vec2 dir=v.xz/rad;
            float x=dot(dir,forward);
            float side=1.-smoothstep(.14,.84,abs(x+.115));
            if(side<.01)continue;
            float wind=.32*t+.73*bank;
            // The two facing fronts use continuous world coordinates.
            vec2 q=vec2(x*7.41+dir.y*1.89+7.72*bank,2.1*v.y-wind);
            float base=fb(.774*q+vec2(.09*t+.75*bank,-1.33*wind));
            q+=vec2((base-.51)*5.82,.252*sin(wind+q.x));
            float n=fb(q*2.04-vec2(.27,.11)*wind);
            float h=v.y/(.39+cap*(3.28+1.22*bank));
            float body=.72*base+.72*n+.19*side-.51*h;
            float tips=smoothstep(.29,.65,body);
            float strength=grad*side*(1.-smoothstep(.59,1.4,h))*tips;
            float flame=strength*(.45+1.38*smoothstep(.47,.89,body));
            float opacity=u*smoothstep(.01,.38,depth/unit-k)*(.687-.234*bank)*smoothstep(-.08,.05,v.y);
            vec3 core=mix(vec3(1.,.31,.013),vec3(1.,.963,.644),smoothstep(.29,1.31,flame));
            fireTint+=core*opacity*flame;
            light+=opacity*strength;
        }
    }
    float ground=exp(-.67*abs(length((eye+ray*depth/unit).xz)-2.24))*
                 exp(-1.65*abs(eye.y+ray.y*depth/unit));
    color+=sun*.289*u*ground;
    return color*exp(-1.46*light)+fireTint;
}

// Trace the same tapered double helix from either side of the surface.
// An oblique sightline has two roots and a player inside the coil sees only one.
vec3 vortex(vec3 color,vec3 ray,float depth,float t){
    float gain=roll(t,9.1,21.,42.65,49.05);
    if(gain<.001)return color;
    vec3 eye=-Origin+vec3(0.,1.36,0.);
    float rise=smoothstep(14.,36.,t);
    float u=.78+.22*clamp((Dimensions.y-2.23)/2.892,0.,1.);
    float size=u*(3.7+5.9*rise)*gain;
    float height=u*(3.1+37.7*rise);
    float tick=Dimensions.z;
    vec2 aim=End.xz-Origin.xz;
    float lane=dot(aim,ray.xz)/max(.001,length(aim));
    float inside=1.-smoothstep(.31*size,1.06*size,length(eye.xz));
    float behind=1.-.891*inside*smoothstep(.41,.951,lane);
    float strength=0.;
    vec3 light=vec3(0.);
    for(int i=0;i<3;i++){
        float n=float(i);
        float r=size*(.82+.176*n);
        float taper=.739*r/height;
        float atEye=r-eye.y*taper;
        float aa=dot(ray.xz,ray.xz)-ray.y*ray.y*taper*taper;
        if(abs(aa)<.00001)continue;
        float b=dot(eye.xz,ray.xz)+atEye*ray.y*taper;
        float q=dot(eye.xz,eye.xz)-atEye*atEye;
        float disc=b*b-aa*q;
        if(disc<=0.)continue;
        for(int j=0;j<2;j++){
            float k=(-b+(j==0?-1.:1.)*sqrt(disc))/aa;
            if(k<=.07 || k>depth)continue;
            vec3 v=eye+ray*k;
            float y=v.y/height;
            if(y<-.014||y>.998)continue;
            vec2 at=v.xz/max(.01,r-v.y*taper);
            vec2 spin=rot(at,-.20943951*tick+11.75*y-.157*n);
            vec2 advect=spin*(5.1+n)+vec2(.01*tick,1.91*y-.043*tick);
            float tex=turbulent(advect,.024*tick);
            float cells=fb(advect*2.62+vec2(1.38*tex,8.21*y-.07*tick));
            float whorl=.83*tex+.17*cells;
            float band=bell((spin.y-.064*sin(3.3*y+.11*tick))/(.043+.063*cells));
            float plume=bell((spin.y+.061-.17*(tex-.5))/(.23+.276*cells));
            float laces=sin(73.77*y+3.27*spin.x-.689*tick+5.63*tex);
            float sparks=pow(max(0.,laces),13.);
            float rim=smoothstep(-.016,.043,y)*(1.-smoothstep(.56-.159*n,1.-.101*n,y));
            float crest=gain*rim*smoothstep(0.,1.,depth-k)*smoothstep(.0,.43*r*r,disc);
            float rolloff=smoothstep(.356,.822,whorl+.26*plume-.162*y);
            float gas=crest*(.027+.356*rolloff)*(.53+.44*rise)*behind;
            float arc=sparks*(.056+.57*tex)+.481*band;
            light+=gas*(mix(vec3(.981,.211,.012),vec3(1.,.756,.205),rolloff)+milk*arc*2.31);
            strength+=gas;
        }
    }
    return color*exp(-1.26*strength)+light;
}

// Same distance-dependent easing as Rhongomyniad.beamReach. The volume,
// bank lighting and pressure ridge all use the leading edge of the actual cut.
float armyFront(float u,float len) {
    return len*(.81*(1.-pow(1.-u,clamp(420./max(.01,len),1.,8.)))+.19*u);
}

// The cross section of a shot contains light. Looking right down it should reveal
// a dense incandescent core within the advancing coils, never an empty circular gate.
// Integrate the actual 9-block throat so that eye relief doesn't alter the outer radius.
vec3 furnace(vec3 color,vec3 ray,float depth,float t,vec3 axis,float len,float radius) {
    float progress=sat(t/14.);
    float leading=armyFront(progress,len);
    float tail=min(.81,len*.29)+len*smoothstep(14.,23.,t);
    float weight=roll(t,.03,.72,14.,22.94);
    if(leading<=tail || weight<.001)return color;
    float x=dot(ray,axis);
    // Intersect the finite, world-space barrel before integrating it. Side
    // views have nearly zero axial speed but still cross the full diameter.
    float origin=dot(Origin,axis);
    float a=.08,b=depth;
    if(abs(x)>.0001) {
        float p0=(tail+origin)/x, p1=(leading+origin)/x;
        a=max(a,min(p0,p1)); b=min(b,max(p0,p1));
    } else if(-origin<tail || -origin>leading) return color;
    vec3 transverse=ray-axis*x;
    vec3 foot=Origin-axis*origin;
    float aa=dot(transverse,transverse);
    if(aa>.000001) {
        float h=dot(foot,transverse);
        float test=h*h-aa*(dot(foot,foot)-2.56*radius*radius);
        if(test<=0.)return color;
        float halfSpan=sqrt(test)/aa;
        a=max(a,h/aa-halfSpan);
        b=min(b,h/aa+halfSpan);
    }
    if (b<=a) return color;
    vec3 side=cross(axis,vec3(0.,1.,0.));
    side=dot(side,side)<.0002?vec3(1.,0.,0.):normalize(side);
    vec3 up=cross(axis,side);
    float depth0=0.,shine=0.;
    for(int i=0;i<9;i++) {
        float u=(float(i)+.5)/9.;
        vec3 p=ray*mix(a,b,mix(u,u*u,smoothstep(.61,.98,abs(x))))-Origin;
        float s=dot(p,axis);
        float width=max(.05,radius*(.026+.974*smoothstep(0.,26.,s)));
        vec2 q=vec2(dot(p,side),dot(p,up))/width;
        float d=length(q);
        if(d>1.4)continue;
        float n=field(rot(q,.093*t+.18*s)*4.9+vec2(.49,-.74)*t);
        float lip=smoothstep(-.08,1.71+1.08*n,s-tail)*smoothstep(-.08,1.26+.81*n,leading-s);
        float v=(bell(d/(.396+.162*n))+.26*bell((d-.81-.143*n)/.118))*lip;
        depth0+=v*(.19+.81*u);
        float tongue=sin(5.*atan(q.y,q.x)-s*.721+.61*t+n*2.48);
        float twist=bell((d-1.06-.097*tongue)/.123)*smoothstep(.06,.81,tongue);
        shine+=lip*(.186*bell((d-1.)/.31)*n+.41*twist);
    }
    float mass=weight*(1.-exp(-.51*depth0));
    // As the last turns reach the target, the amber bore takes on the
    // colour of the focused burst. The final coils still return to its core.
    float close=smoothstep(9.,13.7,t);
    vec3 rim=mix(sun,vec3(1.,.838,.223),close);
    vec3 core=mix(vec3(1.38,.813,.095),vec3(1.23,1.03,.239),close);
    color=mix(color,core+milk*.22*mass,.89*mass);
    color+=weight*(rim*.309*shine+vec3(1.,.88,.558)*(.52*mass+.35*mass*mass));
    return color;
}

// The horizontal shot closes around its axis. Integrate a flattened luminous
// focus in world space, stopping at the depth buffer even when the centre is
// behind cover. Leave the outer banks readable through the remnant light.
vec3 sealImpact(vec3 c,vec3 p,vec3 ray,float depth,vec3 axis,float age,vec2 aspect) {
    float radius=max(.1,Dimensions.x);
    float open=1.-exp(-.58*age);
    float close=smoothstep(6.7,19.5,age);
    float pinch=1.-.94*close;
    float beat=exp(-.27*age);
    float width=max(.23,radius*(.073+.222*open)*pinch);
    float height=width*(.56+.22*open);
    float nearFade=smoothstep(0.,width*1.48,length(End));
    vec3 gold=vec3(1.,.701,.083);
    vec3 white=vec3(1.,.93,.587);
    vec3 side=vec3(-axis.z,0.,axis.x);
    side=length(side)>.001?normalize(side):vec3(1.,0.,0.);
    vec3 along=vec3(side.z,0.,-side.x);
    vec3 center=End+vec3(0.,height*.235,0.);
    vec3 axes=vec3(width,height,width*.76);
    vec3 d=vec3(dot(ray,side),ray.y,dot(ray,along))/axes;
    vec3 eye=vec3(dot(center,side),center.y,dot(center,along))/axes;
    float dd=max(dot(d,d),.000001);
    float mid=dot(eye,d)/dd;
    float at=clamp(mid,.01,max(.01,depth));
    vec3 nearest=at*d-eye;
    float dist=dot(nearest,nearest);
    if (dist<7.4 && mid>0.) {
        float shell=sqrt(max(.0,(1.-dist)/dd));
        // Only the visible part of the chord emits. Its thin rim and the
        // wound filaments stay gold as the hot centre briefly approaches white.
        float chord=max(0.,min(depth,mid+shell)-max(.01,mid-shell))*sqrt(dd);
        float gate=smoothstep(-.11,.48,(depth-mid)*sqrt(dd)+.51);
        vec3 hit=(mid-shell)*d-eye;
        float turn=atan(hit.z,hit.x+.00001);
        float orbit=turn*3.+hit.y*9.5-.46*age;
        float veil=.5+.5*cos(orbit+.27*sin(2.*turn+.43*age));
        float grain=field(hit.xz*5.1+vec2(.18*age,hit.y*6.));
        float rim=pow(veil,11.)*(.64+.36*grain)*chord;
        float core=exp(-dist*4.91)*chord;
        float aura=max(0.,exp(-dist*.82)-.0024)*gate;
        float lit=(.67+beat*.46)*(1.-.79*smoothstep(13.,19.5,age));
        // The yellow edge is a moving caustic on the return path. It
        // carries the silhouette past the short central ignition.
        float band=dist+.047*sin(orbit+.4*age)+.026*(grain-.5);
        float cut=bell((band-.678)/.058)*gate;
        float facing=mix(.24,1.,nearFade);
        float mantle=smoothstep(.8,4.4,age)*lit*facing;
        float inner=bell((band-.445)/.077);
        c=mix(c,vec3(.96,.678,.09)+gold*(.86*rim+.19*grain),
              sat((.18+.35*inner)*chord*mantle));
        c+=gold*(.43*cut+rim*.32)*mantle;
        c+=facing*lit*(gold*(.282*aura+.18*rim)+white*.21*core);
        c=mix(c,mix(gold,white,smoothstep(.09,1.27,core)),
                sat(chord*.145+core*.31)*facing*lit);
    }
    // The only light that travels all the way to the warning boundary is
    // the pressure edge. Depth-sampled stone stays visible behind it.
    vec3 delta=p-End;
    // The safe launch bank is the compressed rear half of the ellipse.
    // Same reach law as Rhongomyniad.rearReach, with End at y + .16.
    float run=length(Origin.xz-End.xz);
    float rear=abs(Origin.y-End.y)>.27*run ? run*.42 : max(run*.20,run-2.6);
    float squeeze=run<.01 ? 1. : min(1.,rear/radius);
    float bank=max(0.,-dot(delta.xz,along.xz));
    float ground=sqrt(dot(delta.xz,delta.xz)+bank*bank*(1./(squeeze*squeeze)-1.));
    float edge=radius*(1.-pow(1.-sat(age/11.),1.74));
    float lip=bell((ground-edge)/(.35+.024*radius));
    float under=bell(delta.y/(.8+.187*radius));
    float grit=.65+.49*field(p.xz*.58+.022*age);
    float ripple=lip+.37*bell((ground-edge*.928)/(.24+.011*radius));
    c+=gold*ripple*grit*under*.575*(1.-smoothstep(7.,14.,age));
    c+=mix(gold,white,.32)*under*bell(ground/(.48+1.48*width))*(.28+.33*beat);
    // A single short glint follows the socket, never the screen centre.
    vec2 g=(uv-screen(center))*aspect;
    float focus=max(.3,width/max(.12,length(center))/.23);
    float shine=visible(center,.64)*nearFade*(.84*beat+.22*bell((age-14.)/2.4));
    float streak=bell(g.y/(.0017+.0037*beat))*bell(g.x/(.31*min(1.32,focus)));
    c+=shine*(gold*streak+white*.48*bell(length(g)/.043));
    return c;
}

vec3 horizontal(vec3 scene,vec3 p,vec3 ray,float depth,float t,vec2 aspect,float vis) {
    float dt=t-62.;
    float load=roll(t,2.,32.,52.,62.);
    float spark=roll(t,41.,42.5,44.,50.);
    float ready=roll(t,49.,59.9,60.8,62.);
    float fire0=roll(dt,-.12,.24,5.,13.3);
    float front=roll(dt,-.06,.42,1.86,6.2);
    vec3 course=End-Origin;
    float len=max(.001,length(course));
    vec3 axis=course/len;
    vec3 delta=p-Origin;
    float distance0=length(delta);
    float u=clamp(dot(delta,axis),0.,len);
    float offset=length(delta-u*axis);
    float l=lum(scene);
    vec2 focus=Motion.w>.5 ? vec2(.5) : screen(Origin);
    vec2 x=(uv-focus)*aspect;
    float r=length(x);
    float wash=bell((r-.163*max(0.,dt))/.121)*front;
    vec3 c=readColor(uv-.008*x/max(.04,r)/aspect*wash*vis);
    float pool=exp(-.6*distance0);
    float radius=max(.35,Dimensions.y);
    float section=radius*(.026+.974*smoothstep(0.,26.,u));
    float lit=exp(-1.09*offset/section);
    float wake=bell((offset-.65-.75*max(0.,dt))/.72)*fire0;
    float trail=field(vec2(u*.34-.43*dt,offset*1.25));
    float wall=roll(t,1.,8.,24.,34.);
    float ring=roll(t,22.,33.,43.,55.);
    float dark=min(.769,.51*load+.33*ready+.36*wall+.32*ring)*vis;
    c*=1.-dark*(1.-smoothstep(.38,.95,l))*(1.-.62*smoothstep(.84,1.26,l));
    float cover=roll(t,5.,27.,79.,100.)*vis;
    if(cover>.002) {
        // Daylight collapses as the mantle rises. Distant light is attenuated
        // before emission so the hot shaft stays legible against bright clouds.
        float horizon=smoothstep(44.,172.,depth)*smoothstep(-.18,.093,ray.y);
        float gust=fb(ray.xz*13.8+vec2(.093*t+ray.y*2.7,-.018*t+ray.y*12.));
        vec3 violet=mix(vec3(.022,.027,.094),vec3(.146,.181,.296),smoothstep(.27,.83,gust));
        vec3 evening=c*vec3(.57,.498,.56)+dusk*.079;
        c=mix(c,mix(evening,violet+.103*evening,horizon),.89*cover*(1.-smoothstep(.816,1.13,l)));
    }
    // Spill follows the coiling foot and the advancing bore in level coordinates.
    // A surface beyond the leading edge stays dark until the wave reaches it.
    // Keep the stone courses visible under the moving penumbra.
    if(cover>.001 && depth<163. && l<.93) {
        float speed=sat(dt/14.);
        float head=armyFront(speed,len);
        float fire=roll(dt,-.02,1.26,14.,23.4);
        float ember=roll(dt,14.,14.84,17.4,28.6);
        float start=roll(t,9.,27.5,46.,55.);
        float k=field(p.xz*.31+vec2(-.42,.071)*dt);
        vec2 foot=delta.xz;
        float near0=length(foot);
        float theta=atan(foot.y,foot.x);
        float flicker=.54+.38*cos(2.*theta-.418879*Dimensions.z-1.79*delta.y)+.16*k;
        float circle=bell((near0-7.2-.53*k)/2.9)*(.51+.25*k);
        float gather=start*bell((delta.y+.72)/6.1)*(circle+1.53*bell(near0/11.9)*flicker);
        float slope=bell(offset/(1.03+2.18*section));
        float spark0=bell((u-head)/(2.+1.02*radius));
        float contact=fire*slope*(1.-smoothstep(head-.43,head+1.9,u))
               *(.27+1.32*section/radius+.81*spark0+.15*k);
        float heat=ember*bell(length(p-End)/(Dimensions.x*.76))*(.53+.21*k);
        float glint=.17+.53*max(scene.r,l)+.21*k;
        float power=(gather+contact+heat)*glint*(1.-smoothstep(.36,.95,l))*vis;
        vec3 reflection=mix(vec3(1.15,.357,.028),vec3(1.39,.98,.295),sat(.26*gather+.59*contact));
        reflection=mix(reflection,vec3(1.,.811,.225),smoothstep(10.,13.8,dt));
        c+=power*(reflection+.51*scene*vec3(1.,.73,.32));
    }
    if(wall>.002 && vis>.001) c=mix(c,bankFire(c,ray,depth,t),vis);
    if(t>10. && t<48.4 && vis>.01)c=mix(c,vortex(c,ray,depth,t),vis);
    c+=milk*(.194*load+.252*spark+.475*ready)*pool*(.37+l);
    c+=frost*.028*load*bell(r/.19)*vis;
    c+=sun*(.16*spark+.14*ready)*vis*bell(r/.133);
    c+=milk*(.41*lit+.26*wake)*fire0*(.49+l+.27*trail);
    c+=sun*(.101*front+.037*fire0)*vis;
    if(dt>0. && dt<23.)c=furnace(c,ray,depth,dt,axis,len,radius);
    float burst=roll(dt,14.,14.55,27.2,35.6);
    if (burst>.001) c=mix(c,sealImpact(c,p,ray,depth,axis,dt-14.,aspect),burst);
    if(vis>.05 && fire0+spark+ready+ring+burst>.01){
        vec3 scatter=halation(uv,max(.9,float(textureSize(Sampler0,0).y)/690.));
        vec3 edge=mix(sun,vec3(1.,.836,.26),smoothstep(10.,14.,dt));
        c+=(milk+edge)*scatter*(.38*fire0+.17*ready+.16*spark+.371*ring+.133*burst)*(1.-.78*l);
        c+=sun*ring*(.18*bell(r/.386)+.24*pool)*(.2+.8*l);
    }
    if(front>0. && vis>.01){
        // A pressure front races down the shot line. Highlight only the visible
        // surfaces the front has actually reached rather than flashing the sky.
        float lead=clamp(dt/14.,0.,1.);
        float pos=armyFront(lead,len);
        float advect=smoothstep(-.13,.26,pos-u);
        float ridge=bell((offset-section-.61*max(0.,dt-u*1.6/len))/max(.41,section*.36));
        float foam=turbulent(vec2(u*.93+offset,offset*2.73),-dt*.93);
        float body=front*advect*ridge*(.416+.713*foam);
        c+=sun*body*(1.-.24*l);
    }
    return mix(scene,shoulder(c),max(vis,lit*fire0));
}
// Light scatters away from the moving point and catches the contacted surface.
// When the block hides the hit, do not let a screen-space flash betray it.
vec3 contactLight(vec3 scene,vec3 p,float t,vec2 aspect){
    float visibility=visible(Origin,.51);
    if(visibility<.01)return scene;
    bool guard=Kind==7, pierce=Kind==6;
    float life=1.-smoothstep(.14,3.98,t);
    float impact=exp(-1.07*t);
    vec3 axis=normalize(End-Origin);
    vec3 delta=(p-Origin)/Motion.y;
    float r=length(delta);
    float axial=dot(axis,delta);
    float along=length(delta-axial*axis);
    float size=guard?.63:pierce?1.24:.91;
    float sweep=(.19+.76*t-.071*t*t)*size;
    float pool=exp(-2.24*r/size);
    float kick=bell(along/(.39*size))*exp(-1.34*abs(axial));
    float cut=bell((r-sweep)/(.145+.052*t))*exp(-1.29*abs(axial));
    vec2 q=(uv-screen(Origin))*aspect;
    float len=length(q);
    float span=clamp(.34*size*Motion.y/max(.35,length(Origin)),.018,.19);
    float g=len/span;
    float shock=bell((g-.11-.63*t)/.26)*life;
    if(g>4.5 && r>3.8)return scene;
    vec3 hue=guard?vec3(1.,.282,.062):pierce?vec3(1.,.698,.238):vec3(.129,.876,1.);
    float glint=bell(g*.85)*(.125*life+.57*impact);
    vec3 c=readColor(uv-.0024*shock*visibility*q/max(.005,len)/aspect);
    float shadow=.094*bell((g-1.3)/.92)*impact;
    c*=1.-shadow;
    c+=hue*(glint+(kick*.27+pool*.67+cut*.24)*life)*(.63+lum(scene));
    c+=vec3(1.,.95,.78)*bell(g*3.78)*impact;
    if(g<2.6)c+=halation(uv,.83)*(.25*life*bell(g*.83));
    return mix(scene,min(c,vec3(1.)),visibility*life);
}

void main() {
    vec3 color=readColor(uv),v=color;
    vec2 sz=vec2(textureSize(Sampler0,0)),aspect=vec2(sz.x/sz.y,1.);
    float t=Motion.x;
    if(Motion.w>1.5)v=handLight(color,t,aspect);
    else {
        vec3 p=terrain(uv);
        float depth=max(.001,length(p));
        vec3 ray=p/depth;
        if(Kind>=5) v=contactLight(color,p,t,aspect);
        else if(Kind==3) v=storm(color,p,ray,depth,t,aspect);
        else {
            float vis=Motion.w>.5?1.:max(visible(End,.53),visible(Origin+vec3(0.,1.38*Motion.y,0.),.58));
            if(Kind==4)v=horizontal(color,p,ray,depth,t,aspect,vis);
            else if(Kind==0) {
                float glow=roll(t,.6,5.,11.8,17.96);
                vec3 local=(p-Origin)/max(.05,Motion.y);
                float pool=exp(-1.08*length(local-vec3(0.,1.,0.)));
                vec2 focus=Motion.w>.5?vec2(.65,.48):screen(End);
                float diffusion=bell(length((uv-focus)*aspect)/.178);
                float edge=field(local.xz*2.-vec2(0.,t*.08));
                v+=frost*glow*vis*(pool*(.47+edge*.25)+.074*diffusion);
                if(diffusion>.05 && glow>.01)v+=halation(uv,.68)*.21*glow*diffusion*vis;
            } else if(vis>.001)v=birth(color,p,ray,depth,t,aspect,vis);
        }
    }
    fragColor=vec4(mix(color,v,sat(Motion.z)),1.);
}
