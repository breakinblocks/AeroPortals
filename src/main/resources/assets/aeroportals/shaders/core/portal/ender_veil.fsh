#version 150
#moj_import <aeroportals:portal_common.glsl>
P portal(vec2 p,float t){ float r=length(p); P o; o.g=vec3(.20,.85,.68); vec3 c=vec3(.012,.035,.045)+vec3(.02,.09,.09)*fbm(p*2.+t*.05);
  for(int i=0;i<12;i++){ float f=float(i); vec2 q=rt(f*1.3+.2)*p*(.16+f*.075)+vec2(f*.37,t*(.004+.0016*f)); vec3 k=mix(vec3(.10,.55,.48),mix(vec3(.45,.85,.62),vec3(.42,.38,.80),h1(f)),h1(f+3.));
    c+=texture(Detail,q).rgb*k*(1.5-f*.07); }
  float deep=smoothstep(.10,.92,r); c*=mix(.015,1.,deep*deep);
  for(int i=0;i<4;i++){ float f=float(i); vec2 q=rt(f*.9+.5)*p*(20.+f*7.)+vec2(t*.10,t*(.08+.04*f)); vec2 id=floor(q); float h=h2(id+f*31.+60.); c+=mix(vec3(.04,.20,.19),vec3(.13,.11,.25),h1(h*50.))*step(.955,h)*(1.-.8*deep)*smoothstep(.02,.42,r); }
  float px=h2(floor(p*22.)); float diss=1.+.17*(px-.5)*2.*(.6+.4*sin(t*.30+px*20.)); float in1=step(r,diss*.95);
  vec2 id=floor(p*22.); float hh=h2(id); float bt=t*.11+hh*7.; float bits=step(.88,h2(id+floor(bt)))*sin(fract(bt)*PI)*smoothstep(1.4,1.,r)*step(1.,r);
  c+=vec3(.35,1.,.8)*(ring(r,.95,.03)*.9+ring(r,.90,.10)*.28);
  o.c=mix(vec3(.25,.95,.75),c,in1); o.a=clamp(in1+bits,0.,1.); o.d=vec2(0); return o; }
#moj_import <aeroportals:portal_main.glsl>
