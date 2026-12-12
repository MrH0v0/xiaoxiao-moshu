#version 150
uniform sampler2D Sampler0,Sampler1,Sampler2;
uniform vec2 Viewport,Direction;
uniform vec4 Contact,Exposure,Torso;
in vec2 uv;
out vec4 fragColor;

float sat(float x){return clamp(x,0.,1.);}
float fall(float a,float b,float x){return 1.-smoothstep(a,b,x);}
float lightOf(vec3 c){return dot(c,vec3(.24,.62,.14));}
vec3 sceneAt(vec2 p){return texture(Sampler0,clamp(p,vec2(0.),vec2(1.))).rgb;}
// In a rear camera the caster covers the tip. Exempt just the nearby torso
// depth and its projected bounds; closer terrain still occludes the flash.
float casterMask(vec2 point,float depth){
    if(Torso.w<=0. || Torso.w>9.)return 0.;
    vec2 offset=(point-Torso.xy)*Torso.w*vec2(Viewport.x/Viewport.y,1.);
    float bounds=fall(.47,.68,abs(offset.x))*fall(.93,1.08,abs(offset.y));
    float dz=Torso.w*((1.-Torso.z)/max(.000001,1.-depth)-1.);
    return bounds*fall(.42,.66,abs(dz));
}
float visibility(vec2 texel,float bias){
    vec2 point=Contact.xy+texel/Viewport;
    float depth=texture(Sampler1,point).r;
    return max(casterMask(point,depth),smoothstep(Contact.z-bias,Contact.z-bias*.28,depth));
}

// The contact comes from the world-space blade. Y points back up its cutting plane.
// This folded edge has a broad shoulder towards the sky and a tight foot on the locked ray.
float cuttingEdge(vec2 p,float t,float dark){
    float shoulder=smoothstep(-.32,.82,p.y);
    float edge=p.x+mix(.29,-.36,dark)*p.y+(.09+.13*dark)*p.y*p.y;
    edge+=.037*sin(8.*p.y+1.6*t)+.012*sin(27.*p.y-1.5*t);
    float width=.036+.31*shoulder+.048*sin(4.*p.y);
    float foot=smoothstep(-.66,-.18,p.y);
    return (width-abs(edge))/(.11+.89*foot);
}

// Long, cut-paper strokes separate along one side of the advancing front. They cross the lens
// in perspective; their thickness and brightness change along their length.
float splinter(vec2 p,vec2 root,vec2 tip,float width){
    vec2 axis=tip-root;
    float u=dot(p-root,axis)/dot(axis,axis);
    float d=abs(dot(p-root,normalize(vec2(-axis.y,axis.x))));
    float radius=width*max(0.,min(u*3.5,(1.-u)*1.35));
    return smoothstep(-.002,.003,radius-d)*smoothstep(0.,.045,u)*fall(.95,1.,u);
}

void main(){
    vec3 scene=sceneAt(uv);
    float t=Exposure.x,owner=Exposure.z,dark=Exposure.w;
    float strength=Exposure.y;
    if(owner<.5){
        float bias=max(.000018,.17/max(1.,Contact.w*Contact.w));
        strength*=.40*visibility(vec2(0.),bias)+.15*(visibility(vec2(2.,0.),bias)+visibility(vec2(-2.,0.),bias)
                    +visibility(vec2(0.,2.),bias)+visibility(vec2(0.,-2.),bias));
    }
    if(strength<.001){fragColor=vec4(scene,1.);return;}
    vec2 scale=vec2(Viewport.x/Viewport.y,1.);
    vec2 up=length(Direction)>.015?normalize(Direction):vec2(0.,1.);
    vec2 right=vec2(up.y,-up.x);
    float size=mix(clamp(5.8/max(Contact.w,1.),.14,.68),1.,owner);
    // Nearby observers feel the downswing through a fast push and a damped return.
    // Sample every layer through the same lens; the blade and its hot edge stay aligned.
    float close=(1.-owner)*fall(7.,24.,Contact.w)*fall(.55,.78,max(abs(Contact.x-.5),abs(Contact.y-.5)));
    float shove=smoothstep(-.7,.42,t)*exp(-.47*max(t-.42,0.))*fall(6.,8.8,t);
    float kick=close*strength*shove;
    vec2 sight=mix(uv,vec2(.50,.50),.14*kick)+up*(.049*kick*cos(max(t-.42,0.)*1.8))/scale;
    scene=sceneAt(sight);
    vec2 offset=(sight-Contact.xy)*scale;
    vec2 p=vec2(dot(offset,right),dot(offset,up))/size;
    float dist=length(p);
    vec2 outward=p/max(dist,.05);
    // Alter twists apart in hooked streams. The gold cut opens straight along the impact.
    float twist=dark*(.86+.38*min(dist,1.2)+.12*max(0.,t-.8));
    vec2 slip=mat2(cos(twist),sin(twist),-sin(twist),cos(twist))*outward;
    vec3 folds=texture(Sampler2,.54*slip+vec2(.16,.36)*(dist-.15*t)).rgb;
    vec3 bristles=texture(Sampler2,1.57*slip+.09*folds.gb+vec2(.73,.19)*(dist-.24*t)).gbr;
    vec2 brush=p+(.16*(folds.rg-.5)+.055*(bristles.gr-.5))*min(.86,dist);
    float grain=.64*folds.r+.36*bristles.b;
    float field=mix(exp(-mix(2.8,.63,close)*dist*dist),1.,owner);
    vec3 paper=mix(vec3(1.,.995,.86),vec3(1.,.96,1.),dark);
    vec3 pigment=mix(vec3(1.,.61,.055),vec3(.99,.026,.175),dark);
    vec3 ink=mix(vec3(.102,.054,.023),vec3(.038,.007,.065),dark);
    vec2 pixel=1./Viewport;
    float l=lightOf(scene);
    float edge=max(abs(l-lightOf(sceneAt(sight+vec2(2.6,1.)*pixel))),abs(l-lightOf(sceneAt(sight-vec2(1.,3.2)*pixel))));
    float contour=smoothstep(.018,.13,edge);
    float steel=smoothstep(.31,.82,max(scene.r,max(scene.g,scene.b)));
    // Hold the negative until the contact exposure covers it. Fading both at
    // once lets one ordinary world frame slip between them at high frame rates.
    float back=smoothstep(-2.35,-.82,t)*fall(.04,.38,t);
    float hit=smoothstep(-.17,.04,t)*fall(.83,1.38,t);
    float recoil=smoothstep(.63,1.35,t)*fall(3.,8.9,t);
    float cut=cuttingEdge(brush,t,dark);
    vec3 result=scene;
    // A short negative exposure holds the silhouette of the real grip and bank. The light
    // breaks through the moving bevel, then the next exposure reverses the value grouping.
    vec3 glint=mix(paper,vec3(1.,.014,.09),dark);
    vec3 negative=mix(ink*.25,glint,sat(contour*.85+smoothstep(.24,.56,l)));
    float slit=exp(-abs(cut)*77.)*smoothstep(-.46,.16,p.y+.27);
    float stain=smoothstep(.59,.65,grain+.33*cut)*smoothstep(-.45,.10,p.y);
    negative=mix(negative,glint,sat(slit+.93*stain));
    float depth=texture(Sampler1,sight).r;
    float caster=close*casterMask(sight,depth);
    negative=mix(negative,mix(ink,glint,contour),caster);
    result=mix(result,negative,back*field*(.78+.22*owner));
    float face=smoothstep(-.035,.083,cut+.045*t);
    float gleam=exp(-abs(cut-.035)*22.);
    float nearGround=1.-smoothstep(-.31,.16,p.y);
    float shadow=smoothstep(.07,.58,l);
    float corner=smoothstep(.26,.80,abs(p.x)+nearGround*.26);
    float heat=smoothstep(.36,.60,grain+.16*shadow+.12*face);
    vec3 plate=mix(pigment,paper,sat(.23+.62*heat+.30*face+.20*contour-.23*dark*(1.-heat)));
    plate=mix(plate,ink,corner*nearGround*(1.-shadow)*(.59+.33*dark));
    // Morgan's ink cuts through the red-white face in unequal lengths along the blade.
    float fissure=dark*smoothstep(.017,.027,cut)*fall(.14,.153,cut)*smoothstep(-.38,.12,p.y+.09*sin(p.x*8.));
    plate=mix(plate,ink,fissure*.96);
    float eject=splinter(brush,vec2(-.09,.00),vec2(-.95,.65),.063)
               +splinter(brush,vec2(.10,-.03),vec2(.86,-.29),.022)
               +splinter(brush,vec2(-.24,.10),vec2(-.87,.27),.020);
    float slices=smoothstep(.57,.68,bristles.r)*smoothstep(.06,.37,dist);
    plate=mix(plate,mix(pigment,ink,.42+.55*dark),sat(eject+.62*slices)*.94);
    float ratio=(1.-Contact.z)/max(.000001,1.-depth);
    float silhouette=close*fall(1.15,1.40,ratio)*fall(.25,.62,l)*smoothstep(.08,.19,dist);
    silhouette=max(silhouette,caster);
    plate=mix(plate,mix(ink,glint,.96*contour),.97*silhouette);
    result=mix(result,plate,hit*field);
    // The hot sheet passes the viewer. Light bleeds from its bent leading edge into the sky
    // and catches real water/arm contours. The recovered frame reveals the original terrain.
    float advance=1.-exp(-max(0.,t-.42)*.52);
    vec2 after=brush;
    after.x+=advance*(.62+.49*p.y);
    float wake=cuttingEdge(after,t*.32,dark);
    float torn=.019*sin(23.*p.y+advance*5.)+.030*sin(8.*p.y-.7);
    float rag=wake+torn+.31*(grain-.5);
    float fragments=smoothstep(.29+.26*advance,.49+.30*advance,grain+.17*bristles.g);
    float hotEdge=(exp(-abs(rag)*24.)+gleam*.28)*fragments;
    float path=exp(-max(-rag,0.)*3.2-max(rag,0.)*1.45)*(.30+1.32*fragments);
    // A rippled pressure lip sweeps past both eyes. The last thin strokes break off the lip.
    float lip=abs(length(brush*vec2(.86,1.13))-max(.01,t-.73)*.28+.26*(grain-.50));
    float shock=exp(-lip*31.)*fragments;
    float streak=smoothstep(.65,.78,bristles.r+.26*(folds.b-.46))*exp(-lip*4.6)*fragments;
    float scattering=path*(.26+.32*steel)+.22*hotEdge+.21*streak;
    vec3 radiance=pigment*(scattering*2.68+shock*.85)+paper*(1.29*hotEdge+1.55*streak+.65*contour*path);
    vec2 refraction=(right*(.011*path)+up*(.017*max(rag,0.))+.034*shock*offset)/scale;
    vec3 bent=sceneAt(sight-refraction*(owner+close*.58)*fall(2.,5.4,t));
    vec3 recovered=1.-(1.-bent)*exp(-radiance);
    if(dark>.5)recovered=mix(recovered,ink, .93*smoothstep(.10,.13,rag)*fall(.22,.25,rag)*fragments*fall(2.3,5.9,t));
    result=mix(result,recovered,recoil*field*(.57+.43*owner+.18*close)*(1.-.78*silhouette));
    fragColor=vec4(mix(scene,clamp(result,0.,1.),strength),1.);
}
