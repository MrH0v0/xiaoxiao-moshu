#version 150
in vec3 Position;
uniform mat4 WorldToClip;
uniform vec3 Center, Across, Up, Facing;
uniform vec4 Surface, Motion;
uniform vec3 Contact, Bloom;
out vec2 p;
out float edgeRadius;
out vec3 viewPosition;
void main() {
    p=Position.xy;
    edgeRadius=Position.z;
    float r=length(p), layer=Surface.z, opening=Bloom.y;
    vec2 placed=p;
    float axial=Surface.y*(1.0-r*r);
    bool petal=layer<6.5, sheet=layer>8.5 && layer<15.5;
    if(petal || sheet) {
        // The root stays pinned. The tips pass through a pinwheel and uncurl into a shallow corolla.
        float tip=smoothstep(.035,1.02,r);
        float curl=1.0-opening, spiral=-(1.60*tip+.24*r*r)*curl;
        float breath=sin(Motion.x*.115-5.4*r+.62*layer);
        if(petal) spiral+=.019*breath*tip*opening;
        float c=cos(spiral),s=sin(spiral);
        placed=mat2(c,s,-s,c)*p;
        if(petal) axial+=Surface.x*tip*(.46*curl+.022*breath*opening);
        if(petal && Motion.y>=0.0) {
            float loss=smoothstep(1.0,12.0,Motion.y);
            placed+=normalize(p+vec2(.0001))*tip*loss*.12;
            axial-=loss*.55*(1.0-.6*tip);
        }
    }
    if(Motion.z>=0.0 && Contact.z>0.0){
        float t=Motion.z, dist=length(p-Contact.xy);
        float wave=dist-t*.088;
        // Fast compression, a small elastic rebound, then a travelling ripple.
        float dent=.40*cos(t*.53)*exp(-dist*dist*15.0-t*.32);
        float ripple=.10*exp(-wave*wave*86.0-t*.17);
        axial-=Contact.z*(dent+ripple);
    }
    vec3 pos=Center+Surface.x*(Across*placed.x+Up*placed.y)+Facing*axial;
    viewPosition=pos;
    gl_Position=WorldToClip*vec4(pos,1.0);
}
