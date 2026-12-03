const common=`#version 300 es
precision highp float;
precision highp int;
uniform mat3 basis;
uniform vec3 grip, tint;
uniform float progress,sec,field,finish;
uniform int mode,form;
const float S=.024;
float rand3(vec3 key,int seed){
    uvec3 k=uvec3(ivec3(key)+ivec3(128));
    uint x=k.x*1470199u+k.y*237713u+k.z*428483u+uint(seed)*783913u;
    x=((x>>16u)^x)*2246822519u; x=((x>>13u)^x)*3266489917u;
    return float(((x>>16u)^x)&65535u)/65535.;
}
float snap(vec3 k){
    vec3 p=k*S;
    float u=abs(p.y-.095);
    if(form==2){
        u=p.y<0.? -p.y*.62:p.y;
        // The orb forms from its rim to its center, last.
        if(distance(p,vec3(.050,.752,0.))<.098)u=1.32-.32*distance(p,vec3(.050,.752,0.));
        else if(p.y>.56)u+=max(0.,p.x)*.34;
    } else if(p.y<.33){
        u=abs(p.y-.095)*.84+abs(p.x)*.54;
    }
    return .23+.66*clamp(u/1.40,0.,1.)+.077*rand3(k,0);
}
`;
const vertex=common+`
layout(location=0) in vec3 coord;
layout(location=1) in vec2 uv;
layout(location=2) in float mat;
out vec3 eye,local,corner;
out vec2 st;
flat out float layer,age,spark;
vec3 unitcube(){
    vec2 corners[6]=vec2[6](vec2(-1,-1),vec2(1,-1),vec2(1,1),vec2(-1,-1),vec2(1,1),vec2(-1,1));
    int face=gl_VertexID/6;
    vec3 c=vec3((face%2==0)?1.:-1.,corners[gl_VertexID%6]);
    return face<2?c:face<4?c.zxy:c.yzx;
}
mat2 spin(float a){return mat2(cos(a),sin(a),-sin(a),cos(a));}
void main(){
    st=uv;layer=mat;age=0.;spark=0.;corner=vec3(0.);
    local=coord;
    if(mode==2){corner=unitcube();local=corner*.5;}
    if(mode==1){
        age=progress-snap(coord);
        float life=.16+.065*rand3(coord,1);
        if(age<=-life || age>.032){gl_Position=vec4(2,2,2,1);return;}
        spark=rand3(coord,2);
        float a=6.283*rand3(coord,4);
        float extent=.038+.20*pow(rand3(coord,6),2.);
        float u=clamp(1.+age/life,0.,1.);
        float offset=1.-smoothstep(.22,1.,u);
        float size=smoothstep(0.,.19,u)*(.42+.55*smoothstep(.15,.92,u))*(1.-smoothstep(.0,.032,age));
        corner=unitcube();
        vec3 v=corner*S*.5*size;
        v.xy=spin((spark-.5)*1.7*offset)*v.xy;
        v.yz=spin((rand3(coord,7)-.5)*2.*offset)*v.yz;
        local=S*coord+v+extent*offset*vec3(sin(a+.45*offset),.66*(rand3(coord,5)-.35),cos(a+.45*offset));
    }
    eye=basis*local+grip;
    float z=-eye.z;
    gl_Position=vec4(eye.xy*vec2(.5625,1.)*field,1.002*z-.08008,z);
}
`;
const fragment=common+`
uniform sampler2D sword;
in vec3 eye,local,corner;
in vec2 st;
flat in float layer,age,spark;
out vec4 outputColor;
float median3(vec3 k){return max(min(k.x,k.y),min(max(k.x,k.y),k.z));}
void main(){
    vec3 k=floor(local/S+.5),V=-normalize(eye);
    vec3 N=normalize(cross(dFdx(eye),dFdy(eye)));
    vec3 key=normalize(vec3(-.75,1.,.6));
    float light=.66+.51*max(0.,dot(N,key))+.17*max(0.,dot(N,vec3(.9,0.,.36)));
    float reflectance=pow(max(dot(N,normalize(key+V)),0.),32.);
    float fres=pow(1.-abs(dot(N,V)),3.);
    float a=mode==0?progress-snap(k):age;
    if(mode==0&&a<0.)discard;
    vec3 c;
    if(mode==2){
        vec3 tile=floor(local*vec3(4.,24.,4.)+vec3(2.,12.,2.)+.0001);
        float shade=.86+.15*rand3(tile,6);
        c=tile.y>=19.?vec3(.863,.589,.445):tile.y==18.?vec3(.215,.247,.48):vec3(.165,.181,.34);
        c*=light*shade;
        c+=tint*.13*(1.-smoothstep(.18,.7,abs(.28-progress)))*max(local.y+.25,0.);
    } else {
        float steel=0.,darkMark=0.;
        if(form<2){
            vec4 albedo=texture(sword,st);
            c=albedo.rgb;
            if(albedo.a<.13){
                if(mode==0 && st.y>.84)discard;
                c=form==1?vec3(.15,.115,.19):(st.y<.72?vec3(.92,.89,.78):vec3(.95,.73,.35));
            }
            if(mode==0&&abs(local.x)>.06&&local.y>.19&&local.y<.31&&abs(local.z)<.0238)
                c=form==1?vec3(.145,.107,.18):vec3(.91,.67,.295);
            if(form==1){darkMark=smoothstep(.25,.85,c.r);c+=vec3(.018,.003,.024);}
            steel=1.;
        }else if(layer==1.){
            vec3 tile=floor(local*vec3(110,16,105));
            c=vec3(.515,.246,.126)*(.86+.20*rand3(tile,8));
        }else if(layer==2.){c=vec3(1.,.727,.23);steel=1.;}
        else if(layer==3.){c=vec3(.95,.87,.73)*(.71+.29*smoothstep(.0,.09,fract(local.y*24.+local.x*8.)));}
        else {c=vec3(.65,.018,.113);steel=1.;}
        vec3 base=c;
        c=c*light+(steel*.62+.08)*reflectance*vec3(1,.87,.77);
        c+=fres*(.1+.22*steel)*vec3(.81,.78,1.);
        vec3 glow=(form==2&&layer==4.)?vec3(1,.086,.22):tint;
        if(mode==1){
            float distEdge=1.-median3(abs(corner));
            float edge=1.-smoothstep(.02,.13,distEdge);
            vec3 ice=vec3(.21,.75,1.);
            vec3 energy=mix(spark<.21?ice:glow,glow,smoothstep(-.145,-.05,a));
            float flash=smoothstep(-.018,.005,a);
            c=mix(c,energy,.19+.24*spark)*((form==0?.275:.51)+.46*light);
            c+=energy*(.43*edge+.18*pow(spark,4.))+vec3(.54,.64,.72)*edge*(.2+.6*spark);
            c+=flash*(energy*.76+.29);
        }else{
            float settled=1.-smoothstep(.005,.11,a);
            float grid=max(max(abs(local.x/S-k.x),abs(local.y/S-k.y)),abs(local.z/S-k.z));
            c+=settled*(glow*.38+(glow*.52+.32)*smoothstep(.43,.5,grid));
            if(form==2 && layer==4.){
                vec3 nc=normalize(local-vec3(.050,.752,0.));
                c+=vec3(.36,.008,.02)*(.6+nc.y*.5)+vec3(1.,.45,.11)*pow(fres,.52);
                c+=pow(max(0.,dot(N,normalize(vec3(-.6,.3,1)))),4.)*vec3(.8,.15,.1);
            }
            if(form<2 && local.y>.205){
                float lightline=exp(-pow((local.y-(progress-.89)*5.)/.12,2.));
                c+=glow*lightline*(.51+.27*darkMark);
                c+=finish*(form==0?vec3(.232,.14,-.065)*base:darkMark*vec3(.72,.06,.123)+vec3(.09,.001,.05)*fres);
            }
        }
    }
    outputColor=vec4(c,1.);
}
`;
