#version 150
#moj_import <aeroportals:portal_common.glsl>
P portal(vec2 p,float t){ float r=length(p)+1e-4; P o; o.g=vec3(.55,.72,1.);
  vec2 q=rt(-2.6*log(r+.12)-t*.45)*p; float n=fbm(q*2.7+3.),n2=fbm(q*6.+n*2.); float den=smoothstep(.16,.50,r)*smoothstep(1.52,.88,r+.42*(n-.5)); float cl=clamp(den*(.62+1.1*(n-.32))*1.35,0.,1.);
  vec3 c=mix(vec3(.10,.13,.21),vec3(.72,.78,.90),smoothstep(.30,.72,n*.65+n2*.35)); c=mix(c,vec3(.93,.97,1.),exp(-r*r*8.));
  float k=floor(t*5.),fl=0.,bo=0.; for(int i=0;i<4;i++){ float f=float(i); float on=step(.52,h1(k+f*7.)); float a0=h1(k*1.3+f*3.)*6.28; vec2 z=rt(a0)*p; float j=(ns(vec2(z.x*7.,k+f))-.5)*.34+(ns(vec2(z.x*26.,k+f*2.))-.5)*.09; float s=smoothstep(.18,.28,z.x)*smoothstep(1.30,.95,z.x); bo+=on*s*(.0065/(abs(z.y-j)+.004)); fl+=on*.10; }
  bo=min(bo,2.); c=c*(1.+fl)+vec3(.72,.85,1.)*bo; o.c=c; o.a=clamp(max(cl,exp(-r*r*9.))+min(bo,1.)*.95,0.,1.); vec2 nn=p/r; o.d=vec2(-nn.y,nn.x)*.14*exp(-r*r*1.1); return o; }
#moj_import <aeroportals:portal_main.glsl>
