#version 150
#moj_import <aeroportals:portal_common.glsl>
P portal(vec2 p,float t){ float r=length(p)+1e-4,a=atan(p.y,p.x); P o; o.g=vec3(1.,.90,.62); vec2 n=p/r;
  float ry=pow(ns(n*5.+vec2(t*.12,0))*.6+ns(n*11.-vec2(0,t*.1))*.4,2.6)*2.4; float rays=ry*exp(-max(r-.9,0.)*2.6)*smoothstep(.80,1.05,r);
  vec3 c=mix(vec3(1.,.95,.80),vec3(.58,.80,.98),smoothstep(.0,.80,r+.22*(fbm(p*2.5+t*.08)-.5)));
  float cl=smoothstep(.50,.60,fbm(p*3.1+vec2(t*.05,0))+.42*ring(r,.92,.20)-.06); vec3 cc=mix(vec3(.70,.78,.92),vec3(1.),smoothstep(.40,.70,fbm(p*3.1+vec2(t*.05,-.10)))); c=mix(c,cc,cl);
  float in1=smoothstep(1.0+.12*(fbm(n*3.+t*.05)-.4),.93,r); float g=ring(r,.80,.012)+ring(r,1.12,.010)*.9+ring(r,1.17,.005);
  float tick=smoothstep(.93,.98,cos(a*24.+t*.25))*ring(r,1.145,.022); g+=tick; c=mix(c,vec3(.95,.66,.20),clamp(ring(r,.80,.016),0.,1.));
  o.c=mix(vec3(1.,.80,.38),c,in1); o.a=clamp(in1+g+rays*.42,0.,1.); o.d=vec2(0); return o; }
#moj_import <aeroportals:portal_main.glsl>
