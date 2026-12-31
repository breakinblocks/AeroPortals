#ifndef HR
#define HR(p) length(p)
#endif
void main() {
    mat2 slope = mat2(dFdx(place), dFdy(place));
    toScreen = abs(determinant(slope)) < 1e-9 ? mat2(0.0) : inverse(slope);
    toScreen = mat2(toScreen[0] / ScreenSize, toScreen[1] / ScreenSize);
    gp = place / max(vec2(smoothstep(0.0, 0.55, Open), smoothstep(0.15, 1.0, Open) * 0.98 + 0.02), 0.001);
    P q = portal(gp, Time);
    float edge = smoothstep(Margin, Margin * 0.8, length(place));
    if (edge <= 0.0) discard;
    q.a = clamp(q.a * edge, 0.0, 1.0);
    q.d *= edge * Open / 0.64;
    vec3 col = vec3(texture(World, screenAt(q.d * 0.9)).r, texture(World, screenAt(q.d)).g, texture(World, screenAt(q.d * 1.1)).b);
    col = mix(col, q.c * Tint, q.a);
    col += GlowTint * exp(-max(HR(gp) - 1.0, 0.0) * 4.5) * (1.0 - q.a) * 0.24 * Glow * Open * edge;
    fragColor = vec4(clamp(col, 0.0, 1.0), max(q.a, edge));
}
