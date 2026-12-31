#version 150
uniform vec2 ScreenSize;
uniform float Time;
uniform float Open;
in vec2 p;
out vec4 fragColor;
float h2(vec2 q) { q = fract(q * vec2(123.34, 456.21)); q += dot(q, q + 45.32); return fract(q.x * q.y); }
float ns(vec2 q, float wrap) {
    vec2 i = floor(q), f = fract(q);
    f = f * f * (3.0 - 2.0 * f);
    float a = mod(i.x, wrap), b = mod(i.x + 1.0, wrap);
    return mix(mix(h2(vec2(a, i.y)), h2(vec2(b, i.y)), f.x), mix(h2(vec2(a, i.y + 1.0)), h2(vec2(b, i.y + 1.0)), f.x), f.y);
}
void main() {
    vec2 u = p * vec2(ScreenSize.x / ScreenSize.y, 1.0);
    u += 0.10 * vec2(sin(Time * 1.3), cos(Time * 1.1));
    float r = length(u) + 1e-4;
    float a = atan(u.y, u.x) / 6.2831853 + 0.5;
    float z = 0.45 / r + mod(Time, 600.0) * 2.6;
    float turn = a + 0.05 * z;
    vec3 c = mix(vec3(0.05, 0.09, 0.22), vec3(0.20, 0.42, 0.72), ns(vec2(turn * 12.0, z * 1.4), 12.0));
    c += vec3(0.30, 0.55, 0.85) * pow(ns(vec2(turn * 40.0, z * 0.7), 40.0), 4.0) * 1.8;
    c += vec3(0.85, 0.95, 1.0) * smoothstep(0.93, 1.0, h2(vec2(mod(floor(turn * 90.0), 90.0), floor(z * 1.5)))) * smoothstep(0.05, 0.6, r) * 0.7;
    float band = (fract(z * 0.5) - 0.5) * 14.0;
    c += vec3(0.6, 0.85, 1.0) * exp(-band * band) * 0.35;
    c = mix(vec3(0.88, 0.96, 1.0), c, smoothstep(0.02, 0.42, r));
    float cover = clamp(smoothstep(1.0 - Open * 1.25, 1.25 - Open * 1.25, r / 2.1), 0.0, 1.0);
    fragColor = vec4(c, max(cover, smoothstep(0.7, 1.0, Open)));
}
