#version 150
#moj_import <aeroportals:portal_common.glsl>
float gly(vec2 q,float id){ if(q.x<0.||q.x>=1.||q.y<0.||q.y>=1.) return 0.; vec2 g=floor(q*vec2(3.,5.)); float x=abs(g.x-1.); return step(.42,h2(vec2(x+id*3.1,g.y+id*7.7))); }
P portal(vec2 p,float t){ float r=length(p),a=atan(p.y,p.x); P o; o.g=vec3(1.,.28,.62);
  vec2 q=rt(1.4/(r+.4)+t*.2)*p; float n=fbm(q*2.6+fbm(q*3.-t*.1)); vec3 c=mix(vec3(.10,.012,.07),vec3(.72,.10,.40),smoothstep(.32,.78,n)); c+=vec3(1.,.62,.78)*exp(-r*r*9.)*.95; float l=0.;
  for(int i=0;i<3;i++){ float f=float(i); float r0=.50+f*.19,w=.10; float dir=mod(f,2.)*2.-1.; float N=18.+f*8.; float aa=(a+t*.16*dir*(1.4-f*.3))/(2.*PI)*N; vec2 z=vec2(fract(aa)*1.6-.3,(r-r0)/w); l+=gly(z,mod(floor(aa),N)+f*31.)*(.65+.35*sin(t*2.+floor(aa)));
    l+=(ring(r,r0-.028,.0055)+ring(r,r0+w+.026,.0055))*.9; }
  float tri=0.; for(int i=0;i<2;i++){ vec2 z=rt(t*.1*(float(i)*2.-1.)+float(i))*p; float d=-9.; for(int j=0;j<3;j++){ float th=float(j)*2.0944; d=max(d,dot(z,vec2(cos(th),sin(th)))); } tri+=ring(d,.215,.006); }
  l+=tri*.8*step(r,.47); float in1=smoothstep(1.03,1.015,r); c=c*.75+vec3(1.,.74,.86)*l*1.15; o.c=c; o.a=in1*clamp(.86+l,0.,1.); o.d=vec2(0); return o; }
#moj_import <aeroportals:portal_main.glsl>
