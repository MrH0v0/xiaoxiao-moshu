#version 150

in vec3 fromEye;
in vec2 flow;
in vec4 pigment;
out vec4 fragColor;

float bell(float x) { return exp(-x*x); }
const vec3 honey = vec3(1.0,.52,.075);
const vec3 sun = vec3(1.0,.89,.40);

const float TAU = 6.2831853;
const vec3 ivory = vec3(1.,.96,.73);

// The normal comes from the actual projected facet. The broad, stepped sky reflection
// and the thin warm reflection of the gates move across it as the viewpoint changes.
vec3 metal(float material) {
    vec3 v = normalize(-fromEye);
    vec3 n = cross(dFdx(fromEye),dFdy(fromEye));
    n *= inversesqrt(max(dot(n,n),1.e-22));
    vec3 ray = reflect(-v,n);
    float z = flow.y, x = abs(flow.x+4.);

    float nearPool = 1.-smoothstep(.0,.73,pigment.b);
    float launch = pigment.a;
    float theta = TAU*pigment.g;
    float h = dot(ray,vec3(.31,.88,-.35)) + .065*sin(theta+5.*z);
    float sky = .16+.24*smoothstep(-.76,.75,h)+.43*smoothstep(.02,.14,h);
    float shine = bell((h-.53)*8.)+.56*bell((h+.49)*13.);
    float glint = pow(max(0.,cos(theta+7.4*z+.23*x+1.7*ray.x)),24.);
    float rim = pow(1.-clamp(abs(dot(n,v)),0.,1.),3.);
    vec3 shade = vec3(.106,.167,.29), light = vec3(.755,.874,1.);
    if (flow.x < -7.5) {
        // A link has a dark bronze return face, a gold bevel and a cool edge on
        // the inward turn. The brightest strip travels back from the struck end.
        float bevel=smoothstep(-.27,.41,h);
        vec3 base=mix(vec3(.245,.092,.029),vec3(1.,.657,.157),.11+.73*bevel);
        base+=vec3(.19,.13,.075)*smoothstep(.41,.83,h);
        float strip=bell((h-.45)*6.7)+.47*bell((h+.55)*14.);
        float moving=bell(sin(theta-.76*z+.42*ray.x)/.24);
        float cut=(flow.x+8.)/.36;
        float edge=bell((cut-.50)*6.8)+.48*bell((cut+.49)*8.);
        float inner=smoothstep(.02,.86,-cut);
        vec3 gold=base*(1.-.47*inner)+vec3(1.,.93,.61)*(.67*strip+.33*moving+.65*launch)
                 +vec3(.51,.66,1.)*rim*.27;
        gold+=ivory*(.24+.41*bevel)*edge+.083*sun*(cut+.3);
        gold*=1.-.41*bell((cut+.17)*10.)*(1.-smoothstep(.25,.86,fwidth(cut)));
        return gold;
    }
    if (material==1.) {
        shade=vec3(.32,.145,.055); light=vec3(1.12,.83,.35);
    } else if (material==2.) {
        shade=vec3(.045,.041,.115); light=vec3(.31,.32,.54);
    } else if (material==3.) {
        shade=vec3(.012,.19,.24); light=vec3(.28,1.25,1.17);
    } else if (material==4.) {
        shade=vec3(.34,.014,.046); light=vec3(1.42,.21,.093);
    } else if (material==5.) {
        shade=vec3(.042,.023,.067); light=vec3(.21,.135,.20);
        shine*=.18;
        glint*=.14;
    } else if (material==6.) {
        shade=vec3(.195,.123,.21); light=vec3(1.,.903,.778);
    } else if (material==7.) {
        shade=vec3(.037,.061,.169); light=vec3(.29,.625,1.02);
    }
    vec3 col = mix(shade,light,sky) + ivory*(.43*shine+.28*glint);
    if (flow.x > -6.) {
        // Two cuts on each face frame a tapered inlay. Keep the finer engraving out
        // of subpixel silhouettes so the distant ranks do not flash when turning.
        float pixel = max(.002,fwidth(flow.x));
        float detail = 1.-smoothstep(.105,.46,pixel);
        float diamond = max(0.,1.-abs(z-.255)*16.);
        float fork = max(0.,1.-abs(z-.345)*29.);
        float crest = .068+.204*diamond+.13*fork;
        if (material==3. || material==7.) {
            crest=.095+.245*max(0.,1.-abs(z-.23)*8.)+.11*bell((z-.34)*62.);
        } else if (material==1. || material==6.) {
            crest=.044+.265*max(0.,1.-abs(z-.19)*15.)+.18*max(0.,1.-abs(z-.31)*19.);
        }
        float line = min(abs(x-.69),abs(x-crest));
        float ink = (1.-smoothstep(.008,.024+pixel*.52,line))*detail;
        float trim = 1.-smoothstep(crest-.01,crest+.012+pixel*.42,x);
        float high = smoothstep(.695,.73,x);
        vec3 enamel = material==2. ? vec3(.24,.84,.95) : vec3(1.13,.722,.18);
        if (material==1.) enamel=vec3(.47,.093,.023);
        if (material==6.) enamel=vec3(.44,.167,.293);
        vec3 edge = mix(vec3(.72,.36,.083),vec3(1.17,.963,.62),sky);
        float gold = .44+.46*sky+.16*shine;
        col = mix(col,enamel*gold,trim*smoothstep(.05,.14,z)*detail);
        col = mix(col,edge+ivory*(.36*shine+.56*glint),high);
        col += ivory*(.47*glint+.27*rim)*smoothstep(.72,.98,x);
        col += vec3(1.,.86,.41)*smoothstep(.935,.996,x)*.35;
        col *= 1.-.78*ink;
    }
    col = mix(col,vec3(1.12,.63,.16)+col*.52,.68*nearPool);
    // The two ripples per turn also travel up the newly exposed part of the blade.
    float fold = sin(13.*pigment.b-theta+.56*ray.y);
    float reflected = nearPool*bell(fold/.26)*(.047+.13*rim);
    return col+ivory*(.093*rim+.105*launch+.39*bell(pigment.b*17.)+reflected);
}

float grain(vec2 p) {
    vec3 v=fract(vec3(p.xyx)*vec3(.1031,.1030,.0973));
    v+=dot(v,v.yzx+33.33);
    return fract((v.x+v.y)*v.z);
}
float haze(vec2 p) {
    vec2 u=fract(p), c=floor(p);
    u=u*u*(3.-2.*u);
    return mix(mix(grain(c),grain(c+vec2(1,0)),u.x),
               mix(grain(c+vec2(0,1)),grain(c+vec2(1)),u.x),u.y);
}

// One wave has a warm, translucent underside, a dark fold and two asymmetric
// caustics. The illumination migrates across each crest as it leaves the centre.
vec4 pool(vec2 p) {
    float r=length(p);
    if (r>1.) discard;
    float t=TAU*pigment.r;
    float flash=pigment.g;
    float release=step(.5,pigment.b);
    float born=clamp((pigment.b-release*.51)/.49,0.,1.);
    float px=max(.001,fwidth(r));
    float a=atan(p.y,p.x+.00001);
    float y=sin(a*2.+.45*sin(t+r*12.)+.72+.5*r);
    float drift=sin(a*3.-t-6.*r)+.64*sin(5.*a-2.*t+9.*r)+.25*sin(9.*a+t+24.*r);
    float wavefront=.048+.716*born;
    float wake=r-wavefront;
    float wakeMask=bell(wake/.103)*(1.-smoothstep(.46,1.,born));
    float u=r+smoothstep(.035,.35,r)*(.016*drift+.01*y)
           +(.016+.024*release)*wakeMask*sin(53.*wake-.38*drift);
    float fine=1.-smoothstep(.02,.087,px);
    float phase=TAU*u*(3.48+1.06*u)-2.*t+.31*drift;
    float curl=sin(phase*.5);
    float window=smoothstep(.035,.145,u)*(1.-smoothstep(.49,.82,u));
    float arc=smoothstep(-.31,.84,y+.23*sin(a*5.+t+u*14.));
    float arc2=smoothstep(.1,1.,-y+.21*cos(a*3.-t+u*9.));
    float soft=bell(curl/(.38+.22*arc+px*4.));
    float crest=bell(curl/(.12+.24*arc+px*4.));
    float caustic=bell(sin(.5*phase+.48)/(.071+3.4*px));
    float trough=bell(sin(.5*phase-.82)/.59);
    float halo=bell(u*1.89);
    float disc=1.-smoothstep(.16,.80,u);
    float well=bell(u*4.2);
    vec3 c=vec3(1.07,.399,.058)*halo+vec3(.24,.13,.02)*disc;
    c+=vec3(.19,.61,.115)*well+vec3(.12,.25,.36)*bell(u*8.);
    c+=vec3(.25,.19,.054)*bell(u*2.95);
    float wet=window*fine;
    // Split specular arcs by the slope of the liquid. The lee of a crest
    // stays copper-dark even when the lip reflects the pale sky.
    // The phase is a wrapped turn. Oscillate the tilt so the highlight
    // and its derivative agree at both ends of the cycle.
    float tilt=sin(t);
    float slope=sin(phase+.32*sin(3.*a-t))+.24*cos(2.*phase+a+.55*tilt);
    float spec=bell((slope-.41+.24*cos(a-.32*tilt))/.26);
    float facing=.5+.5*cos(a*2.+1.17-.27*sin(t));
    c*=1.-wet*(.49*trough+.21*(1.-arc)*soft);
    c+=wet*spec*(.21+.79*facing)*vec3(1.,.81,.39);
    c+=wet*bell((slope+.81)/.21)*vec3(.31,.09,.006);
    c+=wet*(vec3(.41,.26,.065)*soft*(.33+arc)+ivory*(crest*arc*1.03+.55*caustic*arc2));
    float broken=sin(phase+.45*sin(7.*a+2.*t+phase)+.26*cos(4.*a-13.*u));
    float line=bell(broken/(.082+5.*px))*smoothstep(.06,.94,sin(5.*a-t+17.*u));
    c+=vec3(1.,.84,.45)*line*wet*.41;
    float glint=bell((wake+.008*drift)/(.014+px))*(1.-born);
    c+=ivory*(1.05*bell(u*18.)+(.96+.54*release)*glint+.13*(1.-fine)*disc);
    c+=window*wakeMask*(.34+.56*release)*arc2*sun;
    // A capillary meniscus at the submerged root of the relic.
    float neck=.114+.011*sin(4.*a-t)+.014*sin(2.*t+2.*a);
    c+=fine*bell((r-neck)/(.011+px))*ivory*(.3+.64*arc);
    c*=1.-.34*fine*bell((r-neck-.027)/.027)*(.28+.72*arc2);
    // As the projected ridges approach a pixel, merge the fine rings into
    // split arcs with a diffuse copper edge. Keep the dark gap between crests.
    float distant=smoothstep(.019,.055,px);
    float glow=bell(u*2.37);
    float lip=sin(u*10.5-t+.11*drift);
    float band=bell(lip/(.30+min(.23,px*3.)));
    float crescent=band*smoothstep(.018,.18,u)*(1.-smoothstep(.46,.81,u));
    float gleam=smoothstep(-.44,.91,cos(2.*a-.47+.69*sin(t-u*8.)));
    vec3 amber=vec3(1.12,.377,.037)*halo+vec3(.32,.35,.055)*glow;
    amber+=vec3(.55,.85,.21)*bell(u*4.9)+ivory*bell(u*12.);
    amber+=crescent*gleam*vec3(.84,.79,.6)*(1.-smoothstep(.06,.16,px));
    amber*=1.-.18*band*(1.-gleam);
    c=mix(c,amber,distant);
    c+=flash*(sun*.46*halo+ivory*.34*disc+ivory*.56*bell((u-.32)/.053));
    c*=1.+.054*drift*window;
    // Compress the shoulder per channel, leaving detail in the luminous heart.
    c=min(c,vec3(.75))+.30*(1.-exp(-max(vec3(0.),c-.75)*3.15));
    float opacity=clamp(disc*.86+halo*.25+.14*crest*wet,0.,.99);
    return vec4(c,opacity)*pigment.a*(1.-smoothstep(.72,1.,r));
}

vec4 remotePool(vec2 p) {
    float r=length(p);
    if (r>1.) discard;
    float a=atan(p.y,p.x+.00001), t=pigment.r*TAU;
    float px=max(.001,fwidth(r));
    float body=bell(2.4*r);
    float glint=smoothstep(-.14,.87,cos(2.*a+.73+.58*cos(t+5.*r)));
    float q=sin(r*13.9-t+.12*sin(4.*a+t));
    float ring=bell(q/(.33+px*3.))*glint*(1.-smoothstep(.026,.12,px));
    float rim=ring*smoothstep(.04,.18,r)*(1.-smoothstep(.46,.85,r));
    float warm=.76+.23*sin(t+3.61*pigment.b);
    vec3 col=vec3(1.04,.55+.23*pigment.b,.057)*body+vec3(.56,.61,.14)*bell(r*4.53)*warm;
    col+=ivory*(.62*bell(r*9.)+.89*rim+.66*body*pigment.g);
    return vec4(col,.84*body+.18*rim)*pigment.a;
}

vec4 bloom(vec2 p) {
    float r=dot(p,p);
    if (r>1.) discard;
    float pulse=.87+.13*cos(TAU*pigment.r);
    float sharp=pow(max(0.,cos(TAU*(pigment.r+pigment.b))),38.);
    float spark=bell(p.y*73.)*exp(-4.*abs(p.x))+.82*bell(p.x*94.)*exp(-6.2*abs(p.y));
    float star=(.08+sharp*1.62+pigment.g*.77)*spark;
    float soft=exp(-6.1*r);
    vec3 col=vec3(1.,.57,.09)*(.42*soft+.095*exp(-3.1*r))*(pulse+.67*pigment.g)
           +sun*exp(-28.*r)*.31+ivory*star;
    return vec4(col,.19*soft)*pigment.a*(1.-smoothstep(.58,1.,r));
}

vec4 vaultLight(vec2 tex) {
    float h=tex.x;
    vec3 dir=normalize(fromEye);
    vec2 band=vec2(dir.x-.37*dir.z,dir.y+.22*dir.z);
    float t=pigment.r*TAU;
    float density=haze(band*4.+vec2(.13*cos(t),.08*sin(t)));
    density+=.52*haze(band*9.7+.24*vec2(cos(t),sin(t)))+.18*haze(band*28.);
    float fire=smoothstep(.38,1.62,density);
    vec3 sky=mix(vec3(.051,.026,.071),vec3(.351,.097,.057),fire);
    sky+=vec3(.141,.068,.032)*bell((h-.26)*3.);
    float m=pigment.a*smoothstep(-.035,.24,h);
    return vec4(sky*m,m);
}

// The gold flow has a narrow white core and a second, discontinuous stream of dust.
vec4 shower(vec2 p) {
    float x=(p.x+1.)*.5,y=abs(p.y);
    float f=smoothstep(0.,.045,x)*pow(max(.0,1.-x),.59);
    float phase=TAU*pigment.g;
    float fleck=grain(floor(vec2(x*161.,p.y*12.)) + floor(pigment.r*50.));
    float dust=smoothstep(.68,.995,fleck)*bell(p.y*2.53)*(.68+.32*cos(x*19.+phase));
    float core=bell(p.y*9.1);
    float glow=bell(y*2.88);
    // Give the tail appreciable coverage so crossing rays resolve to warm
    // gold. The brightest specular flecks only survive around the head.
    float spark=bell((x-.13)*14.)*(.48+.52*cos(phase+7.*pigment.r));
    float streak=.66+.34*pigment.r;
    vec3 c=vec3(1.,.584,.092)*(.44*glow+.64*dust)
          +vec3(1.,.931,.524)*core*(.96+.69*spark);
    return vec4(c*streak,.62*core+.31*glow+.23*dust)*pigment.a*f;
}

void main() {
    // Cut gold and inlay share the existing premultiplied vault pass. No screen-space texture.
    if (flow.x > 30.) {
        float glint = step(34., flow.x);
        fragColor = vec4(pigment.rgb * (1. + .22*glint), 1. - .72*glint) * pigment.a;
        return;
    }
    // Metal writes depth. All light passes use premultiplied colour and preserve the depth buffer.
    if (flow.x < -2.) {
        float code = floor(pigment.r*255.+.5);
        float reveal = floor(code/8.)/31.;
        vec3 col = metal(mod(code,8.));
        if (flow.x < -6.5) {
            if (pigment.b < .25) discard;
            col=mix(vec3(1.,.91,.51),col,smoothstep(.25,.93,pigment.b));
        }
        float coverage = reveal>0. ? reveal*smoothstep(.018,.39,pigment.b) : 1.;
        fragColor = vec4(col,1.)*coverage;
        return;
    }
    vec2 p = flow;
    if (p.x < 2.) {
        fragColor = pool(p);
        return;
    }
    if (p.x < 6.) {
        p.x -= 4.;
        float r = length(p);
        float head = bell(6.5*r), glow = bell(r*2.28);
        float streak = bell(p.y*83.)*exp(-4.2*abs(p.x)) + bell(p.x*123.)*exp(-6.*abs(p.y));
        float rays = pigment.b*streak*2.4;
        vec3 aura = mix(vec3(1.,.36,.04),vec3(1.,.69,.12),pigment.r);
        vec3 col = (aura*glow + sun*head)*pigment.g + vec3(1.,.91,.61)*(rays+bell(20.*r));
        fragColor = vec4(col, head*.16)*pigment.a*(1.-smoothstep(.80,1.,r));
        return;
    }
    if (p.x < 10.) {
        float x = .5*(p.x-7.);
        float y = abs(p.y);
        float v = smoothstep(0.,.075,x) * pow(max(.0,1.-x), .78);
        float core = bell(9.*p.y);
        vec3 beam = honey*bell(y*2.41)*.58 + vec3(1.,.97,.68)*core*1.37;
        fragColor = vec4(beam,core*.36)*pigment.a*v;
        return;
    }
    if (p.x>26.) { fragColor=shower(p-vec2(28.,0.)); return; }
    if (p.x>22.) { fragColor=bloom(p-vec2(24.,0.)); return; }
    if (p.x>18.) { fragColor=vaultLight(p-vec2(20.,0.)); return; }
    if (p.x>14.) { fragColor=remotePool(p-vec2(16.,0.)); return; }
    p.x -= 12.;
    float r = length(p);
    float lip = bell((r-.82)/.038);
    float dust = .52+.48*sin(atan(p.y,p.x)*11.+pigment.g*14.);
    fragColor = vec4(honey*(.51*bell(r*1.95)+lip*(.42+.66*dust)),lip*.21)*pigment.a;
}
