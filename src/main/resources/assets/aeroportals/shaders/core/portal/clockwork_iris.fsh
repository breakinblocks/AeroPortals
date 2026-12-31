#version 150
#moj_import <aeroportals:portal_common.glsl>
P portal(vec2 p,float t){ float r=length(p)+1e-4,a=atan(p.y,p.x); P o; o.g=vec3(.62,.86,1.);
  float ap=.60+.035*sin(t*.7),m=-9.,m2=-9.; vec2 bn=vec2(1,0); float bi=0.;
  for(int i=0;i<9;i++){ float f=float(i); float th=f*2.*PI/9.+t*.06; vec2 n=vec2(cos(th),sin(th)),k=vec2(-n.y,n.x); float d=dot(p,n)-ap+.34*dot(p,k); if(d>m){ m2=m; m=d; bn=n; bi=f; } else m2=max(m2,d); }
  float sw=fbm(rt(1.8/(r+.4)-t*.3)*p*3.); vec3 light=mix(vec3(.22,.55,.92),vec3(.95,.99,1.),smoothstep(.34,.98,sw+.42*exp(-r*r*7.)));
  float br=.5+.5*dot(bn,normalize(vec2(-.5,.85))); vec3 brass=mix(vec3(.30,.17,.07),vec3(.92,.67,.32),br*.8+.12*ns(rt(bi)*p*vec2(40.,4.)));
  float seam=smoothstep(.0,.028,m-m2); brass*=.45+.55*seam; brass+=vec3(.7,.9,1.)*.75*smoothstep(.09,.0,m);
  vec3 c=light; if(m>0.) c=brass; float gt=smoothstep(-.12,.12,cos(a*30.+t*1.8)); float rim=1.0+.075*gt;
  if(r>.86){ float bev=.5+.5*dot(p/r,normalize(vec2(-.5,.85))); c=mix(vec3(.20,.12,.07),vec3(.80,.52,.27),bev)*mix(.45,1.,step(.885,r))*mix(1.,.82,step(.985,r));
    float ra=mod(a+t*.06,2.*PI/18.)-PI/18.; if(length(vec2(ra*.935,r-.935))<.020) c=vec3(.98,.82,.52)*(.6+.5*bev); }
  o.c=c; o.a=step(r,rim); o.d=vec2(0); return o; }
#moj_import <aeroportals:portal_main.glsl>
