#version 150
#moj_import <aeroportals:portal_common.glsl>
float cx(float y){ return .055*sin(y*2.3+.6)+.05*(ns(vec2(y*3.1,4.))-.5); }
float wd(float y,float t){ float k=max(1.-pow(abs(y)/1.28,1.7),0.); return k*(.43+.12*(ns(vec2(y*4.,t*.12))-.5)+.13*(abs(fract(y*2.7+.3)-.5)-.25)+.07*(abs(fract(y*6.1)-.5)-.25)); }
float ed(vec2 p,float t){ float d=abs(p.x-cx(p.y))-wd(p.y,t); return max(d*.86,abs(p.y)-1.28); }
#define HR(p) (1.+abs(ed(p,Time))*1.25)
void over(inout vec3 c,inout float a,vec3 k,float w){ w=clamp(w,0.,1.); float n=a+w-a*w; c=(c*a*(1.-w)+k*w)/max(n,1e-4); a=n; }
P portal(vec2 p,float t){ P o; o.g=vec3(.62,.24,1.); float d=ed(p,t), in1=smoothstep(.008,-.008,d);
  float n=fbm(vec2(p.x*5.+.5*sin(p.y*3.+t*.3),p.y*1.7-t*.16)); float deep=smoothstep(0.,-.16,d);
  vec3 v=destination(.012*vec2(sin(gp.y*11.+t*.9),cos(gp.x*9.+t*.7))+vec2(sign(gp.x-cx(gp.y))*-.05*(1.-deep),0.));
  vec3 c=mix(v,vec3(.50,.22,.86),.10*smoothstep(.48,.80,n)+.42*(1.-deep)); float a=in1;
  over(c,a,vec3(.44,.10,.86),.75*ring(d,0.,.055)); over(c,a,vec3(.80,.50,1.),ring(d,0.,.017));
  o.c=c; o.a=a; o.d=vec2(sign(p.x-cx(p.y))*.05*ring(d,-.03,.10),0.); return o; }
#moj_import <aeroportals:portal_main.glsl>
