#version 150
uniform float Open;
uniform vec3 GlowTint;
in vec2 place;
out vec4 fragColor;
void main() {
    float r = length(place);
    float front = (r - Open) / 0.05;
    float back = (r - Open * 0.82) / 0.13;
    float a = (exp(-front * front) + 0.35 * exp(-back * back)) * (1.0 - Open) * smoothstep(1.0, 0.85, r);
    if (a < 0.004) discard;
    fragColor = vec4(mix(GlowTint, vec3(1.0), 0.45), clamp(a, 0.0, 1.0));
}
