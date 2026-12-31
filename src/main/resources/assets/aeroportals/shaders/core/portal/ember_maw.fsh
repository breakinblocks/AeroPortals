#version 150
#moj_import <aeroportals:portal_common.glsl>
P portal(vec2 p,float t){ float r=length(p)+1e-4; vec2 nn=p/r; P o; o.g=vec3(1.,.36,.08);
  vec2 q=rt(2.4/(r+.35)-t*.35)*p; float w=fbm(q*2.4+t*.15); float n=fbm(q*3.4+w*2.2);
  float tong=fbm(nn*3.+vec2(0,-t*.8)); float ed=.93+.30*(tong-.42);
  float in1=smoothstep(ed+.03,ed-.05,r); float crack=smoothstep(.42,.60,n+.22*ring(r,.86,.16)+.35*exp(-r*r*7.));
  vec3 fire=mix(vec3(.55,.05,.01),mix(vec3(1.,.36,.04),vec3(1.,.88,.50),smoothstep(.62,.92,n+.4*exp(-r*r*6.))),crack);
  o.c=mix(vec3(.055,.022,.035)*(.7+n),fire*1.15,crack)+vec3(1.,.45,.08)*ring(r,ed-.04,.035)*.9;
  float sp=0.; for(int i=0;i<18;i++){ float f=float(i); float l=fract(t*.22+h1(f)); float aa=h1(f+3.)*6.28+l*1.2; vec2 c=vec2(cos(aa),sin(aa))*(.9+l*.65)+vec2(0,l*.35); sp+=step(max(abs(p.x-c.x),abs(p.y-c.y)),.014*(1.-l)+.004); }
  o.c+=vec3(1.,.6,.15)*sp*1.4; o.a=clamp(in1+sp,0.,1.); o.d=vec2(ns(p*5.+vec2(0,-t*2.))-.5,ns(p*5.+vec2(7,-t*2.))-.5)*.05*ring(r,1.1,.4); return o; }
#moj_import <aeroportals:portal_main.glsl>
