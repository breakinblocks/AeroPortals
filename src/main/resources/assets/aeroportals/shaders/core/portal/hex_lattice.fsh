#version 150
#moj_import <aeroportals:portal_common.glsl>
vec4 hx(vec2 p){ vec2 s=vec2(1.,1.7320508); vec2 a=floor(p/s)+.5,b=floor((p-vec2(.5,.8660254))/s)+.5; vec2 ha=p-a*s,hb=p-vec2(.5,.8660254)-b*s; return dot(ha,ha)<dot(hb,hb)?vec4(ha,a):vec4(hb,b+vec2(.5,.25)); }
P portal(vec2 p,float t){ P o; o.g=vec3(.16,.60,1.); float sc=8.5; vec4 h=hx(p*sc); vec2 q=abs(h.xy); float e=.5-max(q.x,dot(q,vec2(.5,.8660254)));
  vec2 ce=(p*sc-h.xy)/sc; float r=length(ce); float id=h2(floor(h.zw*4.)+.5); float on=step(r,.96); float brk=step(.45,id)*step(r,1.17)*step(.96,r)*step(.4,fract(t*.3+id*7.));
  float wv=.5+.5*sin(r*9.-t*2.6+id*1.6); float edge=smoothstep(.055,.02,e); float fill=on*(.10+.38*wv*wv*wv); float core=exp(-dot(p,p)*4.5);
  vec3 c=mix(vec3(.03,.18,.55),vec3(.30,.85,1.),wv)*1.1; c=mix(c,vec3(.85,.98,1.),clamp(core+edge*.75,0.,1.));
  o.c=c; o.a=clamp((on+brk)*(edge*(.45+.55*wv)+fill+core*.85),0.,1.); o.d=on*h.xy*.22*(.4+wv); return o; }
#moj_import <aeroportals:portal_main.glsl>
