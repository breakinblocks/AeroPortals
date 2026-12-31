#version 150
#moj_import <aeroportals:portal_common.glsl>
P portal(vec2 p,float t){ float r=length(p)+1e-4; vec2 n=p/r;
  P o; o.d=-n*.20/(r*r+.22)*smoothstep(2.3,.8,r); o.g=vec3(.62,.60,1.);
  float arc=ring(r,.72,.085)*(.45+.75*fbm(rt(t*.22+.6/(r+.2))*p*5.))+.20*exp(-max(r-.64,0.)*5.5); float ph=ring(r,.625,.017)*1.7;
  float dop=1.-.22*p.x; vec3 hot=mix(vec3(.38,.30,1.),vec3(1.,.97,.93),clamp(arc*dop*.95+ph*.5,0.,1.));
  float e=(arc*dop+ph)*smoothstep(1.55,1.05,r)*smoothstep(.585,.625,r); float hole=smoothstep(.615,.60,r);
  o.c=hot*e*1.25; o.a=clamp(max(hole,e),0.,1.); return o; }
#moj_import <aeroportals:portal_main.glsl>
