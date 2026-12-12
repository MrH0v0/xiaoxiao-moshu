#version 150
in vec3 Position;
in vec2 UV0;
in vec4 Color;
uniform mat4 ModelViewMat,ProjMat;
uniform float Radius;
out vec2 st;
out vec4 ink;
void main(){
    st=UV0;
    ink=Color;
    vec4 center=ModelViewMat*vec4(Position,1.);
    gl_Position=ProjMat*(center+vec4(UV0*Radius,0.,0.));
}
