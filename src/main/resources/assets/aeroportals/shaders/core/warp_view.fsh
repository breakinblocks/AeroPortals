#version 150
uniform sampler2D Atlas;
uniform vec3 FogTint;
uniform vec2 FogRange;
uniform float Cutoff;
in vec4 tint;
in vec2 uv;
in float clip;
in float dist;
out vec4 fragColor;
void main() {
    if (clip < 0.0) discard;
    vec4 c = texture(Atlas, uv) * tint;
    if (c.a < Cutoff) discard;
    c.rgb = mix(c.rgb, FogTint, smoothstep(FogRange.x, FogRange.y, dist));
    fragColor = c;
}
