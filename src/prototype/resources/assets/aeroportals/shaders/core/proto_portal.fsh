#version 150
uniform sampler2D World;
uniform sampler2D View;
uniform vec2 ScreenSize;
uniform float Time;
uniform float Open;
uniform float HasView;
uniform vec3 FogTint;
uniform vec3 SkyTint;
uniform vec4 Slope;
in vec2 p;
out vec4 fragColor;
float h2(vec2 q) { q = fract(q * vec2(123.34, 456.21)); q += dot(q, q + 45.32); return fract(q.x * q.y); }
vec2 h22(vec2 q) { return vec2(h2(q), h2(q + 17.7)); }
float ns(vec2 q) {
    vec2 i = floor(q), f = fract(q);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(h2(i), h2(i + vec2(1, 0)), f.x), mix(h2(i + vec2(0, 1)), h2(i + vec2(1, 1)), f.x), f.y);
}
float ring(float r, float x, float w) { float q = (r - x) / w; return exp(-q * q); }
void main() {
    vec2 q = p / max(vec2(smoothstep(0.0, 0.55, Open), smoothstep(0.15, 1.0, Open) * 0.98 + 0.02), 0.001);
    float t = Time;
    float r = length(q) + 1e-4;
    vec2 n = q / r;
    float w = 0.0;
    vec2 dd = vec2(0.0);
    for (int i = 0; i < 4; i++) {
        float f = float(i);
        vec2 c = (h22(vec2(f, floor(t * 0.25 + f * 0.25))) - 0.5) * 1.1;
        float l = fract(t * 0.25 + f * 0.25);
        float d = length(q - c);
        float z = (d - l * 1.6) * 7.0;
        float wave = sin((d - l * 1.6) * 34.0) * exp(-z * z) * (1.0 - l);
        w += wave;
        dd += normalize(q - c + 1e-4) * wave;
    }
    dd += vec2(ns(q * 4.0 + t * 0.5) - 0.5, ns(q * 4.0 - t * 0.4 + 5.0) - 0.5) * 0.35;
    vec2 screen = gl_FragCoord.xy / ScreenSize;
    vec2 bend = dd * 0.012 - n * 0.02 * smoothstep(0.75, 1.0, r);
    vec2 at = clamp(screen + bend, 0.001, 0.999);
    float up = Slope.x * (at.x * 2.0 - 1.0) + Slope.y * (at.y * 2.0 - 1.0) + Slope.z;
    vec3 inside = mix(FogTint, SkyTint, smoothstep(0.0, 0.6, up));
    vec4 view = texture(View, at);
    inside = mix(inside, view.rgb, view.a * HasView);
    inside = mix(inside, vec3(0.75, 0.9, 1.0), 0.05 + 0.16 * smoothstep(0.65, 1.0, r));
    inside += vec3(max(w, 0.0) * 0.16);
    float rim = ring(r, 0.965, 0.022) + 0.5 * ring(r, 1.015, 0.012);
    inside += vec3(0.85, 0.95, 1.0) * rim * (0.7 + 0.5 * ns(n * 3.0 + t * 0.6));
    float cover = clamp(smoothstep(0.985, 0.97, r) + rim * 0.8, 0.0, 1.0);
    vec2 pull = n * 0.03 * ring(r, 1.04, 0.10) * sin(r * 40.0 - t * 4.0) * Open;
    vec3 outside = texture(World, clamp(screen + pull, 0.001, 0.999)).rgb;
    float edge = smoothstep(1.32, 1.1, length(p));
    outside += vec3(0.72, 0.88, 1.0) * exp(-max(r - 1.0, 0.0) * 9.0) * 0.28 * Open * edge;
    vec3 c = mix(outside, inside, cover);
    float soft = clamp(max(cover, smoothstep(1.32, 1.12, length(p))), 0.0, 1.0);
    fragColor = vec4(c, soft);
}
