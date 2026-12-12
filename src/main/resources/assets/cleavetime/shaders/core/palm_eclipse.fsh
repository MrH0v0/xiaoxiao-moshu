#version 150
uniform sampler2D Sampler0;
uniform float Marks[16];
uniform float Stroke[26];
uniform int Count;
uniform float Time;
in vec2 st;
in vec4 ink;
out vec4 fragColor;

const float TAU=6.2831853;
const vec3 amber=vec3(1.,.42,.054), ice=vec3(.09,.68,1.);
mat2 turn(float t){return mat2(cos(t),sin(t),-sin(t),cos(t));}
float sq(float x){return x*x;}
float line(float d,float w,float px){return 1.-smoothstep(max(0.,w-px*.5),w+px*.6,abs(d));}
float flare(vec2 q){
    float r=length(q);
    return exp(-r*11.)+.93*exp(-65.*abs(q.y)-4.*abs(q.x))+.74*exp(-70.*abs(q.x)-8.*abs(q.y));
}
vec2 point(int i){return vec2(Stroke[i*2],Stroke[i*2+1]);}

// Distance to the actual polyline, including returning strokes and sharp corners.
vec3 stroke(vec2 p){
    float best=16.;
    vec2 normal=vec2(0.,1.);
    for(int i=1;i<Count;i++){
        vec2 a=point(i-1),v=point(i)-a;
        float d=max(dot(v,v),1.e-8);
        vec2 delta=p-a-v*clamp(dot(p-a,v)/d,0.,1.);
        if(dot(delta,delta)<best){
            best=dot(delta,delta);
            normal=vec2(-v.y,v.x)*inversesqrt(d)*sign(v.x*delta.y-v.y*delta.x);
        }
    }
    return vec3(normal,sqrt(best));
}

// The four dies come from the same atlas used on the drawn guide.
float glyph(vec2 q,int n){
    int i=n*4;
    q.x/=n%2==1?1.86:1.17;
    vec2 uv=q*vec2(1.,-1.)+.5;
    if(any(greaterThan(abs(uv-.5),vec2(.5))))return 0.;
    vec2 corner=vec2(Marks[i],Marks[i+1]);
    vec4 tex=texture(Sampler0,mix(corner,vec2(Marks[i+2],Marks[i+3]),uv));
    return tex.r*tex.a;
}

void main(){
    vec2 p=st;
    float px=length(dFdx(p));
    float release=ink.r,collapse=ink.g;
    vec3 cut=stroke(p);
    float gap=Count<2?0.:.032+.102*release+.36*collapse;
    float opening=gap*(1.-smoothstep(1.03,1.40,length(p)));
    vec2 q=p-cut.xy*opening;
    float d=length(q);
    vec2 u=q/max(d,.0001);
    float theta=atan(u.y,u.x+.00001);
    float distanceToEdge=d-1.;
    float lit=max(0.,dot(u,vec2(-.75,.661)));
    float face=(1.-smoothstep(-px*.6,px*.6,distanceToEdge))*smoothstep(-px,px,cut.z-opening);
    // Dark curved limb and a sliver of reflected blue on the night side.
    float z=sqrt(max(0.,1.-dot(q,q)));
    vec3 core=vec3(.012,.014,.044)+vec3(.075,.099,.165)*sq(1.-z)
             +vec3(.085,.152,.29)*pow(max(0.,dot(u,vec2(.65,-.76))),4.)*exp(-abs(d-.94)*10.)
             +amber*(.08+.18*lit)*exp(-abs(d-1.)*9.);
    vec3 glow=vec3(0.);
    float alpha=face;
    vec3 base=core*face;

    // Irregular filaments in the corona breathe around a stable gold photosphere.
    float rays=.5+.5*sin(53.*theta+2.*Time+3.*sin(17.*theta-Time)-2.*d);
    float plume=.5+.5*sin(11.*theta+Time+sin(7.*theta-1.3*Time));
    float width=.045+.1*plume*plume+.065*rays+.067*lit;
    float edge=distanceToEdge-.018-.034*pow(lit,7.);
    float sun=smoothstep(-.036,.012,distanceToEdge)*exp(-max(0.,edge)/width);
    vec3 fire=mix(amber,vec3(1.,.87,.48),pow(lit,6.));
    float intact=smoothstep(-px,.022+px,cut.z-gap);
    glow+=intact*(fire*(sun*(.71+.6*lit)+1.32*line(edge,.023,px))
                 +vec3(1.,.88,.54)*line(distanceToEdge,.014,px));
    glow+=intact*vec3(1.,.74,.32)*flare(turn(.18)*(q-vec2(-.768,.684)))*2.55;
    glow+=intact*amber*(.28+.42*rays)*line(d-1.09-.026*plume,.006,px);
    float stream=pow(.5+.5*sin(theta*27.+sin(theta*8.+Time)*2.-d*.7),12.);
    glow+=intact*fire*stream*sun*(.5+plume);

    // Incandescent edges follow the two banks of the crack.
    float slit=abs(cut.z-opening);
    float heat=1.-smoothstep(1.,1.18,d);
    vec3 bank=mix(amber,ice,step(0.,cut.y+.22*cut.x));
    glow+=heat*(bank*(exp(-slit*14.)*.95+line(slit,.021,px))+
                vec3(.96,.95,1.)*line(slit,.009,px));
    if(Count>1)glow+=vec3(1.,.83,.58)*flare(p-point(Count-1))*1.9;

    // A tilted pair of fine icy orbits. The far arc passes behind the moon.
    vec2 plane=turn(-.48-.07*sin(Time*1.7))*p;
    vec2 ring=plane/vec2(1.,.48+.048*sin(Time*1.2));
    float orbit=length(ring)-1.79-.18*release;
    float a=atan(ring.y,ring.x+.00001);
    float front=plane.y<0.?1.:1.-face;
    float sector=fract(12.*(a/TAU-.038*Time));
    float ray=front*(.8*line(orbit,.012,px)+.5*line(orbit+.085,.009,px)*step(.16,sector));
    glow+=ice*(ray+.27*front*exp(-abs(orbit)*25.));
    glow+=vec3(.62,.94,1.)*.77*front*line(orbit,.006,px);
    // Engraved marks orbit outside the corona on two interrupted rails.
    float track=length(p)-(1.38+.12*release);
    float sectorId=(atan(p.y,p.x+.00001)/TAU+.032*Time)*12.;
    int index=int(floor(sectorId+12.))%4;
    float along=fract(sectorId)-.5;
    float rail=1.-smoothstep(.33,.46,abs(along));
    float glass=rail*line(track,.143,px)*.68;
    base=mix(base,vec3(.014,.058,.135),glass);
    alpha=mix(alpha,1.,glass);
    float rune=glyph(vec2(along*.73,track)/.226,index);
    glow+=ice*rail*(line(abs(track)-.147,.008,px)*.93+.26*exp(-abs(track)*6.));
    glow+=vec3(.49,.93,1.)*rune*1.44;
    glow+=ice*flare(vec2(orbit,fract(3.*(a/TAU-.12*Time))-.5)*vec2(1.,3.))*front*1.55;

    float energy=max(glow.r,max(glow.g,glow.b));
    alpha=max(alpha,min(1.,energy*1.3));
    if(alpha<.004)discard;
    fragColor=vec4((base+glow)/alpha,alpha*ink.a);
}
