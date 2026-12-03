#version 150
uniform sampler2D Sampler0,Sampler1,Sampler2;
uniform vec2 Pixel,Impact,Focus;
uniform float Breach;
in vec2 uv;
out vec4 fragColor;
vec3 radiance(vec2 v){return texture(Sampler1,clamp(v,vec2(0.),vec2(1.))).rgb;}
void main(){
    vec3 scene=texture(Sampler0,uv).rgb;
    vec4 fire=texture(Sampler1,uv);
    vec3 bloom=vec3(0.);
    for(int i=0;i<8;i++){
        float a=float(i)*.78539816;vec2 d=vec2(cos(a),sin(a))*Pixel;
        bloom+=.057*radiance(uv+d*3.)+.035*radiance(uv+d*10.)+.020*radiance(uv+d*24.);
    }
    float l=dot(scene,vec3(.24,.60,.16));
    vec2 fromHit=(uv-Focus)*vec2(Pixel.y/Pixel.x,1.);
    float radius=length(fromHit);
    float field=exp(-2.85*radius*radius);
    vec3 contrast=mix(scene,vec3(.018,.018,.036)+.11*scene,field*Impact.x*.91);
    vec3 lit=contrast*(1.-fire.a)+fire.rgb;
    vec3 halo=pow(max(vec3(0.),bloom),vec3(1.35));
    float highlight=max(fire.r,max(fire.g,fire.b));
    lit+=halo*(.40+.18*(1.-l))*(1.-.81*smoothstep(.50,.97,highlight));
    // Preserve the colour of the gold mantle and violet glass next to the brightest strands.
    vec3 excess=max(lit-vec3(.84),vec3(0.));
    vec3 mapped=min(lit,vec3(.84))+.21*(1.-exp(-excess/.21));
    lit=mix(lit,mapped,smoothstep(.008,.30,highlight));
    // The contact exposure cuts graphic silhouettes into the existing scene, followed by warm recovery.
    if(Impact.y>.006){
        vec2 dir=fromHit/max(radius,.001);
        vec3 caster=radiance(uv-dir*Pixel*3.);
        float edge=length(fire.rgb-caster);
        vec3 background=texture(Sampler0,uv-dir*Pixel*2.5).rgb;
        float silhouette=length(background-scene);
        float luminance=dot(fire.rgb,vec3(.24,.63,.13));
        float rim=smoothstep(.032,.27,edge+.60*silhouette);
        float heat=smoothstep(.35,.86,luminance+.28*rim);
        vec3 pigment=mix(lit*.52,lit*(1.07+.13*rim),smoothstep(.10,.53,luminance));
        vec3 paper=mix(vec3(1.,.89,.61),vec3(1.,.96,.99),clamp(fire.b*1.7,0.,1.));
        vec3 cut=mix(pigment,paper,clamp(.90*heat+.58*rim*heat,0.,1.));
        float local=field*(.33+.67*smoothstep(.035,.49,max(highlight,edge+silhouette)));
        lit=mix(lit,cut,Impact.y*local);
        lit+=Impact.y*field*edge*vec3(.40,.25,.12);
    }
    if(Breach>0.){
        // The brief value reversal at the outlet uses the actual skyline
        // and foreground silhouettes. Only a visible jet illuminates the sky.
        vec2 stepUp=vec2(0.,min(.22,4.8/Breach));
        float seen=max(texture(Sampler1,Focus).a,texture(Sampler1,Focus+stepUp).a);
        float flash=max(Impact.x,Impact.y)*smoothstep(.15,.52,seen);
        float sky=step(.99999,texture(Sampler2,uv).r);
        float plasma=smoothstep(.19,.62,fire.a);
        float burst=max(plasma,sky*Impact.y);
        vec3 graphite=mix(vec3(.007,.002,.014),vec3(1.,.98,.99),burst);
        float scale=clamp(31./Breach,.25,.95);
        lit=mix(lit,graphite,flash*(1.-smoothstep(.42*scale,scale,radius)));
    }
    fragColor=vec4(min(lit,vec3(1.)),1.);
}
