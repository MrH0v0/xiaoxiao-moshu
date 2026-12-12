#version 150
in vec3 Position;
uniform mat4 WorldToClip;
uniform vec4 Contact;
uniform vec4 Flight;
uniform vec3 Star;
out vec2 local;

void main() {
    vec3 normal = Flight.xyz;
    if (dot(normal,Contact.xyz)>0.0) normal = -normal;
    vec3 vertical = abs(normal.y)<.96 ? vec3(0,1,0) : vec3(1,0,0);
    vec3 across = normalize(cross(vertical,normal));
    vec3 up = cross(normal,across);
    local = Position.xy;
    float radius = Star.z>.5 ? .48 : Star.y>=0.0 ? 1.02 : .68;
    radius *= smoothstep(.35,1.3,length(Contact.xyz));
    vec3 point = Contact.xyz + radius * (local.x*across + local.y*up);
    gl_Position = WorldToClip * vec4(point,1);
}
