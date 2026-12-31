#define PI 3.14159265
uniform sampler2D World;
uniform sampler2D View;
uniform sampler2D Detail;
uniform vec2 ScreenSize;
uniform float Time;
uniform float Open;
uniform float HasView;
uniform float Margin;
uniform float Glow;
uniform vec3 Tint;
uniform vec3 GlowTint;
uniform vec3 FogTint;
uniform vec3 SkyTint;
uniform vec4 Slope;
in vec2 place;
out vec4 fragColor;
vec2 gp;
mat2 toScreen;
struct P { vec3 c; float a; vec2 d; vec3 g; };
float h1(float n){ return fract(sin(n*127.1)*43758.5453); }
float h2(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }
vec2 h22(vec2 p){ return vec2(h2(p),h2(p+17.7)); }
float ns(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f);
  return mix(mix(h2(i),h2(i+vec2(1,0)),f.x),mix(h2(i+vec2(0,1)),h2(i+vec2(1,1)),f.x),f.y); }
mat2 rt(float a){ float c=cos(a),s=sin(a); return mat2(c,-s,s,c); }
float fbm(vec2 p){ float v=0.,a=.5; for(int i=0;i<5;i++){ v+=a*ns(p); p=rt(.6)*p*2.03+9.1; a*=.5; } return v; }
float ring(float r,float x,float w){ float q=(r-x)/w; return exp(-q*q); }
vec2 screenAt(vec2 shift) {
    vec2 move = toScreen * shift;
    float size = length(move);
    if (size > 0.25) move *= 0.25 / size;
    return clamp(gl_FragCoord.xy / ScreenSize + move, 0.001, 0.999);
}
vec3 destination(vec2 shift) {
    vec2 at = screenAt(shift);
    float up = Slope.x * (at.x * 2.0 - 1.0) + Slope.y * (at.y * 2.0 - 1.0) + Slope.z;
    vec3 haze = mix(FogTint, SkyTint, smoothstep(0.0, 0.6, up));
    vec4 view = texture(View, at);
    return mix(haze, view.rgb, view.a * HasView);
}
