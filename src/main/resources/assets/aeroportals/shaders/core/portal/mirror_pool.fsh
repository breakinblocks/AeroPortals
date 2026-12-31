#version 150
#moj_import <aeroportals:portal_common.glsl>
P portal(vec2 p,float t){ float r=length(p)+1e-4; vec2 n=p/r; P o; o.g=vec3(.72,.88,1.);
  float w=0.; vec2 dd=vec2(0); for(int i=0;i<4;i++){ float f=float(i); vec2 c=(h22(vec2(f,floor(t*.25+f*.25)))-.5)*1.1; float l=fract(t*.25+f*.25); float q=length(p-c); float z=(q-l*1.6)*7.; float wv=sin((q-l*1.6)*34.)*exp(-z*z)*(1.-l); w+=wv; dd+=normalize(p-c+1e-4)*wv; }
  dd+=vec2(ns(p*4.+t*.5)-.5,ns(p*4.-t*.4+5.)-.5)*.35; vec3 c=destination(dd*.024-n*.05*smoothstep(.6,1.,r));
  c=mix(c,vec3(.75,.9,1.),.10+.16*smoothstep(.55,1.,r)); c+=vec3(1.)*max(w,0.)*.22; float rim=ring(r,.965,.022)+.5*ring(r,1.015,.012);
  c+=vec3(.85,.95,1.)*rim*(.7+.5*ns(n*3.+t*.6)); o.c=c; o.a=clamp(smoothstep(.985,.97,r)+rim*.8,0.,1.); o.d=n*.06*ring(r,1.04,.10)*sin(r*40.-t*4.); return o; }
#moj_import <aeroportals:portal_main.glsl>
