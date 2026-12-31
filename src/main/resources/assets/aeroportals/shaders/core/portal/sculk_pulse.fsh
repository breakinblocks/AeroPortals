#version 150
#moj_import <aeroportals:portal_common.glsl>
P portal(vec2 p,float t){ float r=length(p)+1e-4; vec2 n=p/r; P o; o.g=vec3(.04,.72,.74); vec2 q=p*2.7; float w=fbm(q+3.); vec2 z=q+vec2(w,fbm(q+8.))*1.5; float v=1.-abs(2.*fbm(z)-1.); float ve=smoothstep(.86,.985,v); float v2=smoothstep(.90,.99,1.-abs(2.*fbm(z*2.1+4.)-1.));
  float ed=.98+.42*(fbm(n*4.+.5)-.45)+.03*sin(t*1.6); float in1=smoothstep(ed+.02,ed-.02,r); float b=fract(t*.32); float pu=ring(r,b*1.4,.10)*(1.-b*.6)+.55*ring(r,fract(t*.32+.12)*1.4,.06);
  vec3 c=vec3(.010,.040,.052)*(.6+1.2*ns(floor(p*22.))); c+=vec3(.02,.62,.66)*(ve*.75+v2*.30)*(.30+2.1*pu); c+=vec3(.25,1.,.95)*ve*pu*1.1; c+=vec3(.03,.42,.46)*ring(r,ed-.03,.03); c=mix(c,vec3(0.,.012,.018),exp(-r*r*16.)*.95); c+=vec3(.20,.95,.95)*ring(r,.265+.012*sin(t*1.6),.014)*(.6+pu);
  float so=0.; for(int i=0;i<14;i++){ float f=float(i); float l=fract(t*.13+h1(f)); vec2 m=vec2((h1(f+4.)-.5)*2.+.08*sin(l*9.+f),-1.05+l*2.4); float d=max(abs(p.x-m.x),abs(p.y-m.y)*.7); so+=step(d,.020*(1.-l)+.004)*sin(l*PI); }
  c+=vec3(.45,1.,.98)*so; o.c=c; o.a=clamp(in1+so,0.,1.); o.d=n*.075*ring(r,1.05+b*.7,.09)*(1.-b); return o; }
#moj_import <aeroportals:portal_main.glsl>
