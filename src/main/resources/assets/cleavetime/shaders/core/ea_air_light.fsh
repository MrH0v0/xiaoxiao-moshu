#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform mat4 ClipToWorld;
uniform vec3 Origin;
uniform vec3 Axis;
// Age, reached distance and intensity of the active light.
uniform vec3 Energy;
uniform vec2 Travel;
// Observer intensity and distance to the original surface (-1 for an air shot).
uniform vec2 Pressure;
uniform float Vault, Contact;

in vec2 uv;
out vec4 result;

float apertureGlow(vec3 ray, float stop) {
    // Only the bright air at the foot of the inscription. The upper paths emit their own light.
    float height = clamp((dot(ray, Origin) * ray.y - Origin.y)
            / max(.002, 1.0 - ray.y * ray.y), 0.0, 5.0 * Vault);
    vec3 center = Origin + vec3(0.0, height, 0.0);
    float along = dot(ray, center);
    float shaft = length(ray * along - center) / (.095 + .25 * Vault + .11 * height);
    return exp(-shaft * shaft * 1.8) * (1.0 - smoothstep(.65, 5.0, height))
            * smoothstep(.12, .6, along) * smoothstep(along - .17, along + .57, stop);
}

void main() {
    float depth = texelFetch(Sampler1, ivec2(gl_FragCoord.xy), 0).r;
    vec4 unprojected = ClipToWorld * vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    if (abs(unprojected.w) < 1e-7) discard;
    vec3 position = unprojected.xyz / unprojected.w;
    bool surface = depth < .9999995;
    vec3 scene = texture(Sampler0, uv).rgb;
    float eyeDepth = length(position);
    vec3 direction = position / max(.001,eyeDepth);
    vec3 face = cross(dFdx(position),dFdy(position));
    face /= max(.000001,length(face));
    if (dot(face,direction)>0.) face=-face;
    float luminance = dot(scene, vec3(.2126, .7152, .0722));
    vec3 ember = vec3(.64, .066, .12) * (.58 + .42 * luminance);
    vec3 honey = vec3(1.0, .58, .28) * (.76 + .24 * luminance);

    float warm = 0.0;
    vec3 pigment = ember;
    if (Energy.y == 0.0) {
        float depthLimit = length(position);
        vec3 ray = position / max(depthLimit, .001);
        float breath = .965 + .035 * sin(Energy.x * .14);
        float haze = apertureGlow(ray, surface ? depthLimit : 1e5);
        vec3 delta=position-Origin;
        float charge=clamp(Energy.z,0.,1.);
        // The levitating caster pulls the ground below into the field as the seal opens.
        float distance=length(vec3(delta.x,delta.y*(delta.y<0.?.53:1.),delta.z));
        float reach=mix(7.,31.,charge);
        float bounce=surface ? exp(-distance/(.46*reach))*(1.-smoothstep(.65*reach,reach,distance)) : 0.;
        // A character near the eye of the storm receives a narrow rim, not a red overlay.
        float rim=1.-abs(dot(face,ray));
        float fall=mix(.19+.32*rim,.45,smoothstep(1.8,11.,distance));
        warm = Energy.z * breath * (.44 * haze + mix(fall,.28,Vault)*bounce);
        pigment = mix(ember, honey, .18 + .62 * haze);
        if (Pressure.x>0. && surface && Vault<.003) {
            float az=atan(delta.z,delta.x+.0001);
            float r=length(delta.xz);
            float swirl=sin(.42*r+3.*az+.34*Energy.x+.49*sin(5.*az+.1*Energy.x));
            float rimWind=smoothstep(.56,1.,swirl)*exp(-.041*r);
            float cold=Pressure.x*charge*exp(-.0011*distance*distance)
                      *smoothstep(1.5,8.,distance)*(.13+.30*rimWind);
            pigment=(pigment*warm+cold*vec3(.34,.46,1.))/max(.0001,warm+cold);
            warm+=cold;
        }
        if (Vault>.003) {
            // Sky and floor share a column directly over the caster. The reflected
            // circuits close from the outside in as the last tooth withdraws.
            float rise=smoothstep(0.,60.,Energy.x);
            float spread=(.54+.46*rise)*Vault;
            float r=length(delta.xz);
            float az=atan(delta.z,delta.x+.0001);
            float track=r/max(.08,spread)-.54*floor(2.5+2.5*cos(az*9.));
            float width=max(.045,min(.21,fwidth(track)*.62));
            float lit=1.-smoothstep(width,2.*width,abs(mod(track,3.8)-1.9));
            float pulse=exp(-.95*abs(track-mod(.30*Energy.x,16.)));
            float printLight=surface ? smoothstep(.8,2.,r)*(1.-smoothstep(6.,17.,r/max(.06,spread))):0.;
            float sky=pow(max(ray.y,0.),1.4)*smoothstep(22.,90.,depthLimit);
            float nearGold=surface ? (1.-smoothstep(.35,1.8,distance)) : 0.;
            float returnSweep=exp(-.053*(Energy.x-89.)*(Energy.x-89.));
            float shine=printLight*(.29*lit+.43*pulse)+sky*(.2+.39*rise)
                         +nearGold*(.09+.32*returnSweep+.12*rim);
            warm+=shine*Vault;
            pigment=mix(vec3(1.,.029,.095),vec3(1.,.76,.23),
                    clamp(.18+.69*haze+.32*nearGold+.40*returnSweep+.37*pulse,0.,1.));
        }
    } else if (surface) {
        vec3 relative = position - Origin;
        float along = dot(relative, Axis);
        if (along >= 0.0 && along <= Energy.y + 6.) {
            float behind = Energy.y - along;
            float localAge = max(0.0, Energy.x - along * Travel.y);
            float radius = .145+1.9*(1.-exp(-along/2.4))+3.35*smoothstep(0.,13.2,along)
                    +1.55*(1.-exp(-along/30.))+.022*along;
            float radial = length(relative - Axis * along) / (radius + 4.2);
            float bank = exp(-.61*radial*radial) * (1.0 - smoothstep(1.5, 2.9, radial));
            float arrival = smoothstep(0.0, 1.15, behind) * smoothstep(0.0, 1.8, along);
            float wake = .61 + .39*(1.0 - smoothstep(13.0, 31.0, localAge));
            float crest = (1.0 - smoothstep(3., 24., behind)) * (1.0 - smoothstep(2.5, 9., localAge));
            warm = Energy.z * bank * arrival * (.27 * wake + .45 * crest);
            float foot=exp(-.014*behind*behind-.80*radial*radial);
            warm += Energy.z*.48*foot;
            pigment = mix(vec3(1.0, .13, .065), vec3(1.0, .70, .34), max(foot,crest*exp(-1.6*radial*radial)));
        }
    }

    if (Contact>=0. && Energy.y>0.) {
        vec3 tip=Origin+Axis*Contact;
        float range=length(position);
        vec3 ray=position/max(.001,range);
        float sight=dot(tip,ray);
        float radius=4.3+3.2*(1.-exp(-Contact/12.))+.025*Contact;
        vec3 offset=sight*ray-tip;
        vec3 across=cross(vec3(0.,1.,0.),Axis);
        across=length(across)>.002 ? normalize(across) : vec3(1.,0.,0.);
        float lateral=dot(offset,across)/radius;
        float height=length(offset-across*dot(offset,across))/radius;
        float impactAge=max(0.,Energy.x-Contact*Travel.y);
        float arrival=1.-smoothstep(2.,11.,impactAge);
        // The first flash blooms. During the feed, reflected light lies along the
        // two banks and a little hot air lifts from them, leaving a readable axis.
        float rise=.12+.31*min(1.8,abs(lateral));
        float bankMist=exp(-.64*lateral*lateral-7.*(height-rise)*(height-rise));
        float clear=smoothstep(.05,1.,sight)*(surface?smoothstep(-.38*radius,.73*radius,range-sight):1.);
        float scatter=mix(.53*bankMist,exp(-.49*dot(offset,offset)/(radius*radius)),arrival)*clear;
        vec3 toLight=tip-position;
        float dist=length(toLight);
        float facing=max(0.,dot(face,toLight/max(.001,dist)));
        float bounce=surface ? exp(-dist/(1.94*radius))*(.28+.72*facing)
                              *(1.-smoothstep(2.7,4.8,dist/radius)) : 0.;
        float hot=Energy.z*(.23*scatter+(.76+.64*arrival)*bounce);
        vec3 reflected=mix(vec3(1.,.19,.045),vec3(1.,.86,.53),exp(-.70*dist/radius));
        pigment=(warm*pigment+hot*reflected)/max(.0001,warm+hot);
        warm+=hot;
    }
    if (Energy.y>0. && Pressure.x>0.) {
        // Integrate the visible part of the hot air. A wall between the viewer
        // and the column stops the glow, but can still receive reflected light.
        float ca=dot(direction,Axis);
        float station=clamp((dot(Origin,direction)*ca-dot(Origin,Axis))
                          /max(.0001,1.-ca*ca),0.,Energy.y);
        vec3 center=Origin+Axis*station;
        float sight=dot(center,direction);
        float width=(2.6+3.2*Pressure.x)*(1.-.66*exp(-station*.32))+.025*station;
        float edge=length(sight*direction-center)/width;
        float trans=smoothstep(.8,4.,sight)*(surface?smoothstep(-.75*width,.36*width,eyeDepth-sight):1.);
        float burn=1.-smoothstep(2.,12.,Energy.x);
        float halo=trans*(.39+.31*burn)*exp(-.54*edge*edge);
        float reach=dot(position-Origin,Axis);
        vec3 toward=Origin+Axis*clamp(reach,0.,Energy.y)-position;
        float dist=length(toward);
        float facing=max(0.,dot(face,toward/max(.001,dist)));
        float elapsed=Energy.x-max(0.,reach)*Travel.y;
        float pulse=.93+.07*cos(.53*elapsed-.21*reach);
        float bankWidth=8.+10.*Pressure.x;
        float bank=surface ? exp(-dist/bankWidth)*(.10+.85*facing)*pulse
                     *smoothstep(.25,3.5,dist)*(1.-smoothstep(2.4,4.1,dist/bankWidth)) : 0.;
        // The front sweeps over real world positions, including vertical walls
        // and trees. Its radius is independent of the receding contact face.
        float sweep=0.;
        if (surface && Pressure.y>0. && Energy.y+1.5>=Pressure.y) {
            vec3 p=position-Origin-Axis*Pressure.y;
            float radius=length(p);
            float time=Energy.x-Pressure.y*Travel.y;
            float jolt=(radius+.88*sin(.44*p.x+.28*p.z)+1.1*sin(.23*p.y-.32*p.z))
                       /(2.9+1.8*Pressure.x)-time;
            sweep=exp(-.72*abs(jolt))*smoothstep(.0,1.25,time)
                  *(1.-smoothstep(32.,88.,radius))*(.28+.72*facing);
        }
        float amount=Pressure.x*Energy.z;
        float gold=bank*(.15+.23*burn)+.44*sweep;
        // Preserve albedo variation in the darkened terrain. The reflected
        // component must still distinguish grass from rock in the same plane.
        vec3 albedo=.23+.77*sqrt(clamp(scene*3.7,0.,1.));
        vec3 reflected=vec3(1.,.104,.028)*halo+albedo*(vec3(1.,.18,.048)*bank*.34
                      +vec3(1.,.65,.27)*gold);
        pigment=pigment*warm+amount*reflected;
        warm+=amount*(halo+bank*.34+gold);
        pigment/=max(.0001,warm);
    }
    warm = clamp(warm, 0.0, .88);
    if (warm < .001) discard;
    vec3 lit = scene + (1.0 - scene) * pigment;
    result = vec4(lit, warm);
}
