#version 150
in vec3 Position;
uniform mat4 WorldToClip;
uniform vec3 Center, Across, Up, Facing;
uniform vec4 Surface, Motion;
uniform vec3 Contact, Bloom;
out vec2 p;
out float edgeRadius;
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
        if(petal) axial+=Surface.x*tip*(.65*curl+.045*breath*opening);
        if(petal && Motion.y>=0.0) {
            float loss=smoothstep(1.0,12.0,Motion.y);
            placed+=normalize(p+vec2(.0001))*tip*loss*.12;
            axial-=loss*.55*(1.0-.6*tip);
        }
    }
    if(Motion.z>=0.0 && Contact.z>0.0){
        float t=Motion.z, dist=length(p-Contact.xy);
        float wave=dist-t*.088;
        axial-=Contact.z*(.60*exp(-dist*dist*13.0-t*.21)+.20*exp(-wave*wave*74.0-t*.18));
    }
    vec3 pos=Center+Surface.x*(Across*placed.x+Up*placed.y)+Facing*axial;
    gl_Position=WorldToClip*vec4(pos,1.0);
}
