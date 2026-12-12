#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec2 Pixel;
uniform float Bend;

in vec2 seam;
in float strength;
in float openSky;
in vec4 otherBank;

out vec4 result;

void main() {
    vec2 uv = gl_FragCoord.xy * Pixel;
    vec2 gradient = vec2(dFdx(seam.y), dFdy(seam.y));
    vec2 across = gradient / max(length(gradient), 1e-5);
    vec2 along = vec2(-across.y, across.x);
    float edge = 1.0 - smoothstep(0.15, 1.0, abs(seam.y));
    // Opposing lips split the same landscape along the seam and reunite at the rim.
    float lip = 2.0 * smoothstep(-0.075, 0.075, seam.y) - 1.0;
    float uneven = 0.75 + 0.18 * sin(seam.x * 0.72) + 0.11 * sin(seam.x * 2.01);
    vec2 push = across * lip * (12.0 + 17.0 * strength) + along * (5.0 * sin(seam.x * 0.56));
    vec2 displaced = uv + push * Pixel * (edge * uneven * strength * Bend);

    // Foreground that overlaps the source pixel stays on its own side of the seam.
    float tolerance = max(0.000001, fwidth(gl_FragCoord.z) * 0.65);
    float depth = texture(Sampler1, displaced).r;
    float behind = smoothstep(-tolerance, tolerance, depth - gl_FragCoord.z);
    float valid = float(all(greaterThan(displaced, Pixel)) && all(lessThan(displaced, vec2(1.0) - Pixel)));
    result = vec4(texture(Sampler0, displaced).rgb, clamp(edge * strength * behind * valid * Bend, 0.0, 0.92));
    if (openSky > .5 && otherBank.w > .01) {
        vec2 below = .5 + .5 * otherBank.xy / otherBank.w;
        if (all(greaterThan(below, Pixel)) && all(lessThan(below, vec2(1.) - Pixel))) {
            // Keep nearby foreground in front of the break. The reflected section samples the player's actual world.
            float reflectedDepth = texture(Sampler1, below).r;
            float projected = .5 + .5 * otherBank.z / otherBank.w;
            float covered = smoothstep(projected - .004, projected - .0008, reflectedDepth);
            float interior = (1. - smoothstep(.35, .85, abs(seam.y))) * covered * strength * Bend;
            vec3 land = texture(Sampler0, below).rgb;
            float light = dot(land, vec3(.2126,.7152,.0722));
            vec3 reflected = mix(vec3(.016,.035,.070), vec3(.40,.84,.93), smoothstep(.14,.68,light));
            result.rgb = mix(result.rgb, reflected, .93 * interior);
            result.a = max(result.a, interior * .94);
        }
    }
}
