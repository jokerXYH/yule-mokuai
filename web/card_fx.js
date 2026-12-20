window.CardSpecialFx = (() => {
  const I="#f5efe2", B="#d49a38", G="#e7c67d", C="#56b0cc", D="#367696", R="#cf4e3d",
    V="#c24436", E="#4aad82", J="#3a8a68", A="#e0873b", F="#48596e";
  const pi=Math.PI, tau=pi*2, {sin,cos,atan2,hypot}=Math;
  const sat=x=>Math.max(0,Math.min(1,x)), ramp=(t,a,b)=>sat((t-a)/(b-a));
  const out=x=>1-(1-x)**3, smooth=x=>x*x*(3-2*x);
  const mix=(a,b,t)=>a+(b-a)*t;
  const polar=(x,y,r,a)=>[x+r*cos(a),y+r*sin(a)];
  const specs={
    FLY:[.38,.14,"card"], LASER:[.59,.36,"orb",.35], OVERLOAD_BEAM:[.96,.66,"orb",.47],
    HEAVY_BEAM:[.8,.54,"orb",.4], MISSILE:[1.15,.86,"card",.66], DODGE:[.58,.34,"shield"],
    SHIELD:[.7,.4,"shield"], NULLIFY:[.92,.62,"shield"], METEOR:[1.68,1.16,"orb"],
    WAVE:[1.32,.88,"rocket"], DUEL:[1.02,.76,"laser"], LOCK:[.94,.6,"card"],
    SWAP:[.95,.71,"shield"], GARDEN:[1.38,.97,"heal"], SCAN:[.67,.44,"card"],
    FIRE:[1.03,.72,"orb",.56], TETHER:[.88,.64,"card"], OVERLOAD:[.8,.5,"orb"],
    HEAL:[.88,.42,"heal"], HURT:[.72,.34,"hurt"], STAMP:[.63,.32,"stamp"], DEATH:[1.85,1.4,"hurt"]
  };
  function create() {
    const scenes=[], bits=[], incoming=new Map();
    function clear(){ scenes.length=bits.length=0; incoming.clear(); }
    function burst(s,x,y,n,col,angle=0,spread=tau,kind="spark",power=1) {
      const rand=Math.random;
      for(let i=0;i<n && bits.length<480;i++){
        const a=angle+(rand()-.5)*spread, v=(85+rand()*370)*power;
        bits.push({x,y,vx:cos(a)*v,vy:sin(a)*v,t:0,rate:s.rate,kind,
          col:i%4?col:kind==="metal"?B:I,spin:rand()*15-7,rot:a,
          life:(.24+rand()*.34)*(kind==="wreck"?2.1:kind==="mist"?1.6:1),size:2+rand()*5});
      }
    }
    function trigger(ev,h) {
      const k=ev.type;
      if(!Object.prototype.hasOwnProperty.call(specs,k)) return 0;
      const [duration,beat,sound,hit]=specs[k], rate=h.fast?1.65:1;
      const w=h.W||1280, height=h.H||720, mid=[w/2,height*.43];
      const center=i=>i>=0?h.scenter(i):mid;
      let a=center(ev.from), b=ev.to>=0?center(ev.to):k==="TETHER"||k==="FLY"?mid:a;
      const ex=ev.extra||{}, label=String(ev.label||"");
      if(k==="DODGE"||k==="SHIELD") {
        if(ev.from===ev.to) a=incoming.get(ev.to)||mid;
        if(ex.attacker>=0) a=center(ex.attacker);
      }
      const [x,y]=a,[u,v]=b, angle=atan2(v-y,u-x), dx=cos(angle),dy=sin(angle);
      const audio=h.audio||window.GameAudio, play=name=>audio?.[name]?.();
      const impulse=(i,p)=>{if(i>=0)h.onShipImpulse?.(i,p);};
      const shake=(n,stop=0)=>{h.onShake?.(n);if(stop)h.onHitstop?.(stop/rate);};
      const s={k,x,y,u,v,angle,l:hypot(u-x,v-y),mid,w,height,t:0,rate,duration,hit,label,
        card:ev.card,col:[I,B,G,C,D,R,V,E,J,A,F].includes(ev.col)?ev.col:B,queue:[]};
      const at=(t,fn)=>s.queue.push({t,fn});
      const impact=(n,col,stop)=>{
        impulse(ev.to,{knockback:[dx*n,dy*n],hitFlash:1,tilt:dx*.12,smokeBurst:n});
        burst(s,u,v,n*2,col,angle,1.65); burst(s,u,v,n,G);
        shake(n,stop);
      };
      if(scenes.length>=28){
        const old=scenes.findIndex(z=>z.k==="FLY"||z.t>.75);
        scenes.splice(Math.max(old,0),1);
      }
      scenes.push(s);
      play(sound);
      if(hit){
        incoming.set(ev.to,a);
        impulse(ev.from,{aimTo:b});
        const n=k==="OVERLOAD_BEAM"?17:k==="HEAVY_BEAM"?15:k==="LASER"?7:10;
        if(k==="MISSILE"){
          s.side=(dy*(x-mid[0])-dx*(y-mid[1]))>=0?1:-1;
          at(.2,()=>{play("rocket");burst(s,x-dy*s.side*42,y+dx*s.side*42,14,I,angle+pi,1.6,"mist",.36);});
        }
        at(k==="MISSILE"?.1:hit-.09,()=>{
          if(k!=="MISSILE")play(k==="FIRE"?"rocket":"laser");
          impulse(ev.from,{aimTo:b,recoil:[-dx*n,-dy*n],tilt:-dx*.06});
        });
        at(hit,()=>{if(n>7)play("bomb");impact(n,k==="LASER"?C:A,n>=15?.085:.036);
          if(k==="MISSILE"){burst(s,u,v,26,F,-pi/2,2,"mist",.38);burst(s,u,v,35,A,-pi/2,2.7,"rain");}
          if(k==="HEAVY_BEAM")burst(s,u,v,18,F,angle,2.6,"metal");});
      }
      switch(k){
        case "DODGE":
          impulse(ev.to,{dodgeDir:dx>=0?1:-1,tilt:dx>=0?.42:-.42});
          at(.29,()=>burst(s,u-52*dx,v-52*dy,28,C,angle+pi*.55,.6));break;
        case "SHIELD":
          s.iron=ev.card?.def?.id==="renwang"||label.includes("玄钢");
          at(.36,()=>{play("slash");shake(4);burst(s,u-dx*60,v-dy*60,22,s.iron?G:C,angle+pi,1.9);});break;
        case "NULLIFY":
          s.card=ex.targetCard||ex.trick||ev.card;
          at(.34,()=>{play("slash");shake(8,.052);burst(s,...mid,34,C,-1.4,1);});
          at(.69,()=>{for(const d of [-1,1])burst(s,mid[0]+d*69,mid[1]+15,24,G,d*1.5+pi/2,2.8,"paper");});break;
        case "METEOR":
          s.rocks=Array.from({length:28},(_,i)=>{
            const depth=i%3, start=.35/duration+(i*13%28)*.017, end=start+.31-depth*.045;
            const X=w*(.04+.92*((i*17)%29)/29),Y=height*(.27+.63*((i*7)%23)/23);
            const strike=i%4===2;
            if(strike)at(end,()=>{burst(s,X,Y,23,A,-.96,2.8,"rain");if(i%8===2){play("bomb");shake(7);}});
            return {depth,start,end,X,Y,strike};
          }).sort((a,b)=>a.depth-b.depth);break;
        case "WAVE":at(.51,()=>{play("laser");shake(8);});break;
        case "DUEL":
          incoming.set(ev.to,a);incoming.set(ev.from,b);
          impulse(ev.from,{aimTo:b});impulse(ev.to,{aimTo:a});
          at(.2,()=>{impulse(ev.from,{recoil:[-dx*7,-dy*7]});impulse(ev.to,{recoil:[dx*7,dy*7]});});
          at(.67,()=>{burst(s,(x+u)/2,(y+v)/2,52,G);play("bomb");shake(12,.06);});break;
        case "LOCK":
          at(.38,()=>{play("stamp");shake(10,.04);impulse(ev.to,{knockback:[0,10]});burst(s,u,v,32,G);});
          at(.63,()=>play("card"));break;
        case "SWAP":s.other=ex.otherCard;at(.48,()=>play("card"));break;
        case "GARDEN":
          s.ships=(h.players||[]).flatMap((p,i)=>p&&p.alive!==false?[center(p.seat??i)]:[]);
          s.ships.forEach(([X,Y],i)=>at(.34+i*.11,()=>burst(s,X,Y,15,E,-pi/2,1.4,"feather",.55)));break;
        case "SCAN":for(const t of [.36,.59])at(t,()=>{play("laser");impulse(ev.to,{recoil:[0,3]});});break;
        case "TETHER":
          s.electric=/电磁/.test(label)||ex.mode==="iceblade";
          s.breaks=s.electric||ev.to<0||/拆毁/.test(label)||ex.mode==="dismantle";
          at(.29,()=>{play("shield");impulse(ev.from,{knockback:[dx*5,dy*5]});});
          at(.61,()=>{play(s.breaks?"slash":"card");if(s.breaks){
            burst(s,(x+u)/2,(y+v)/2,28,s.electric?C:G,angle,4,"paper");
            burst(s,(x+u)/2,(y+v)/2,18,F,angle,4,"metal");shake(6);}});break;
        case "OVERLOAD":at(.67,()=>{play("shield");impulse(ev.to,{hitFlash:.45});});break;
        case "HEAL":burst(s,u,v+25,24,E,-pi/2,1.35,"feather",.52);break;
        case "HURT":impact(8,A,.035);burst(s,u,v,12,F,angle,2.7,"metal");break;
        case "DEATH":
          s.flares=[[-42,-12,.06],[35,17,.17],[-7,23,.28]];
          s.flares.forEach(([X,Y,t],i)=>at(t,()=>{
            impulse(ev.to,{destroyStage:i+1,tilt:(i%2?1:-1)*.19,smokeBurst:10,hitFlash:.7});
            play("hurt");shake(5);burst(s,u+X,v+Y,20,A);
          }));
          at(.41,()=>{play("bomb");shake(19,.1);impulse(ev.to,{destroyStage:4,smokeBurst:32,hitFlash:1});
            burst(s,u,v,38,F,0,tau,"wreck",.66);burst(s,u,v,75,A,-pi/2,4,"rain");});
          at(.73,()=>play("stamp"));break;
      }
      s.queue.sort((a,b)=>a.t-b.t);
      return beat/rate;
    }
    function update(dt,time){
      if(!(dt>0))return;
      for(let i=bits.length-1;i>=0;i--){
        const p=bits[i];p.t+=dt*p.rate;
        if(p.t>=p.life){bits[i]=bits[bits.length-1];bits.pop();}
      }
      for(let i=scenes.length-1;i>=0;i--){
        const s=scenes[i];s.t+=dt*s.rate/s.duration;
        while(s.queue.length&&s.queue[0].t<=s.t)s.queue.shift().fn();
        if(s.t>=1)scenes.splice(i,1);
      }
    }
    function render(c,drawCard,back) {
      c.save(); c.lineCap=c.lineJoin="round";
      function place(x,y,a,fn,k=1) {
        c.save();c.translate(x,y);if(a)c.rotate(a);if(k!==1)c.scale(k,k);fn();c.restore();
      }
      function stroke(col,w,al=1,fill=false){
        const old=c.globalAlpha;c.globalAlpha*=sat(al);
        if(fill){c.fillStyle=col;c.fill();}else{c.strokeStyle=col;c.lineWidth=w;c.stroke();}
        c.globalAlpha=old;
      }
      function path(points,col,w=1,al=1,fill=false) {
        c.beginPath();c.moveTo(points[0],points[1]);
        for(let i=2;i<points.length;i+=2)c.lineTo(points[i],points[i+1]);
        stroke(col,w,al,fill);
      }
      function line(x,y,u,v,col,w=1,al=1){
        c.beginPath();c.moveTo(x,y);c.lineTo(u,v);stroke(col,w,al);
      }
      function ring(x,y,r,col,w=1,al=1,a=0,b=tau){
        c.beginPath();c.arc(x,y,Math.max(.01,r),a,b);stroke(col,w,al);
      }
      function poly(x,y,r,n,a,col,w=1,al=1,fill=false){
        c.beginPath();
        for(let i=0;i<n;i++){const z=a+i*tau/n;c.lineTo(x+cos(z)*r,y+sin(z)*r);}
        c.closePath();stroke(col,w,al,fill);
      }
      function dial(x,y,r,a,col,n=40,gear=false){
        ring(x,y,r,col,1.4,.84);ring(x,y,r-5,col,1,.55);
        c.beginPath();
        for(let i=0;i<n;i++){
          const z=a+i*tau/n,d=r+(i%5?3:8);
          c.moveTo(x+cos(z)*(r-3),y+sin(z)*(r-3));c.lineTo(x+cos(z)*d,y+sin(z)*d);
        }
        stroke(col,gear?4:1.3,.92);
        for(let i=0;i<4;i++)ring(x,y,r-9,col,2,.8,a+i*pi/2,a+i*pi/2+.86);
      }
      function beam(x,y,u,v,col,w,al=1){
        line(x,y,u,v,col,w*2.2,al*.15);line(x,y,u,v,col,w,al*.88);line(x,y,u,v,I,w*.32,al);
      }
      function bolt(x,y,u,v,col,t,amp=10){
        const d=atan2(v-y,u-x),n=Math.max(5,Math.ceil(hypot(u-x,v-y)/17));
        c.beginPath();c.moveTo(x,y);
        for(let i=1;i<n;i++){
          const j=amp*sin(i*43.21+Math.floor(t*36)*9.71)*sin(pi*i/n);
          c.lineTo(mix(x,u,i/n)-sin(d)*j,mix(y,v,i/n)+cos(d)*j);
        }
        c.lineTo(u,v);stroke(col,5,.38);stroke(I,1.25,.94);
      }
      function flare(x,y,r,col,a=0){
        if(r<=0)return;
        for(let i=0;i<4;i++){
          const b=a+i*pi/4,l=r*(i===0?1:i===2?.65:.3);
          beam(...polar(x,y,-l,b),...polar(x,y,l,b),col,Math.max(1,l*.06));
        }
        poly(x,y,r*.11,4,a,I,1,1,true);
      }
      function shock(x,y,t,col,r=100){
        if(t<0||t>=1)return;
        ring(x,y,8+out(t)*r,col,5-4*t,1-t);
        ring(x,y,5+out(t)*r*.74,I,2,1-t);
        flare(x,y,r*(1-t)**3,col);
      }
      function card(card,x,y,a,k=1,half=0){
        place(x,y,a,()=>{
          if(half){c.beginPath();c.rect(half<0?-52:0,-72,52,144);c.clip();}
          if(card&&drawCard)drawCard({x:-45,y:-64,w:90,h:128},card,false,false);
          else{
            c.fillStyle=F;c.fillRect(-45,-64,90,128);
            c.strokeStyle=G;c.lineWidth=2;c.strokeRect(-41,-60,82,120);
            dial(0,0,28,.2,G,24);flare(0,0,18,B);
          }
          if(half)beam(0,-64,0,64,C,3);
        },k);
      }
      function plaque(x,y,text,col,k){
        place(x,y,0,()=>{
          c.font='bold 22px "Microsoft YaHei",sans-serif';c.textAlign="center";c.textBaseline="middle";
          const w=Math.min(176,c.measureText(text).width/2+26);
          const p=[-w,-12,-w+9,-21,w-9,-21,w,-12,w,12,w-9,21,-w+9,21,-w,12,-w,-12];
          path(p,F,1,.96,true);path(p,col,2);
          for(const d of [-1,1])poly(d*(w-12),0,4,4,0,G,1,1,true);
          c.fillStyle=I;c.fillText(text,0,0,w*2-40);
        },k);
      }
      for(const s of scenes){
        const {x,y,u,v,l,angle,t,k,w,height,mid:[X,Y],label}=s;
        c.save();c.globalAlpha*=sat((1-t)*6);
        if(back){
          if(k==="METEOR"||k==="DEATH"||k==="WAVE"){
            c.save();c.globalCompositeOperation="multiply";c.fillStyle=F;
            c.globalAlpha*=k==="METEOR"?.8*sat(t*1.68/.35)*(1-ramp(t,.46,.91)):.43*sin(pi*t);
            c.fillRect(0,0,w,height);c.restore();
          }
          if(k==="WAVE")place(X,Y,0,()=>{
            const r=out(sat(t*3))*370,a=t*tau*1.6;
            c.scale(1,.65);
            for(let i=1;i<=6;i++)ring(0,0,r*i/6,V,1.6,.76);
            for(let i=0;i<24;i++)line(0,0,...polar(0,0,r,i*pi/12),R,1,.48);
            for(let i=0;i<8;i++){
              c.beginPath();c.moveTo(0,0);c.arc(0,0,r,a-.8+i*.1,a-.7+i*.1);stroke(R,1,.05+i*.045,true);
            }
            beam(0,0,...polar(0,0,r,a),R,3);dial(0,0,r,a,R,72);
          });
          if(k==="GARDEN")place(X,Y,t*.48,()=>{
            const r=out(sat(t*4))*205;
            dial(0,0,r,t,E,64);dial(0,0,r*.58,-t,G);
            for(let i=0;i<8;i++){
              const a=i*pi/4;
              poly(0,0,r*.87,4,a/2,J,2,.67);
              const [m,n]=polar(0,0,r*.73,a);
              ring(m,n,r*.24,E,1.6);flare(m,n,16,G,a);
            }
            poly(0,0,r*.45,8,-2*t,E,2);flare(0,0,r*.38,E,-t*.48);
          });
          c.restore();continue;
        }
        switch(k){
          case "FLY":{
            const q=smooth(sat(t*1.14)),pos=p=>[mix(x,u,p),mix(y,v,p)-52*sin(pi*p)];
            for(let i=1;i<=9;i++)beam(...pos(sat(q-i*.034)),...pos(sat(q-(i-1)*.034)),G,10-i,.7-i*.07);
            card(s.card,...pos(q),.22*sin(q*tau),.51+.19*sin(q*pi));break;
          }
          case "LASER":case "HEAVY_BEAM":case "OVERLOAD_BEAM":{
            const heavy=k==="HEAVY_BEAM",big=k==="OVERLOAD_BEAM",h=s.hit,p=sat(t/(h-.09)),q=ramp(t,h-.09,h);
            place(x,y,angle,()=>{
              if(t<h+.1){
                const r=big?62:40;
                dial(0,0,r*(1-.6*p),t*7,big?G:C,24);
                for(let i=0;i<12;i++){
                  const a=i*pi/6+t*2;
                  line(...polar(0,0,r*(1-p)+12,a),...polar(0,0,r*(1-p)+24,a),G,2,p);
                }
                flare(0,0,p*r,big?A:C);
              }
              if(!q)return;
              const f=1-ramp(t,h+.1,.91),len=l*q;
              if(f>0){
                for(const offset of heavy?[-12,12]:[0]){
                  if(big)beam(0,0,len,0,V,36*f);
                  beam(0,offset,len,offset,big?G:heavy?A:C,(big?17:heavy?10:8)*f);
                }
                for(let j=1;j<6;j++){
                  const d=(j-.6)*l/5;if(d>len)break;
                  c.beginPath();c.ellipse(d,0,5,14+(len-d)*.055,0,0,tau);stroke(I,1.8,f*.67);
                }
                if(big)for(const sign of [-1,1]){
                  c.beginPath();
                  for(let i=0;i<=48;i++)c.lineTo(len*i/48,sign*(sin(i*.49-t*36)*25+sin(i*41+t*153)*6));
                  stroke(A,5,.45*f);stroke(I,1.6,f);
                }
              }
              if(heavy&&t>=h){
                const r=out(ramp(t,h,.83))*77;
                for(let i=0;i<12;i++){
                  const a=i*tau/12;
                  path([l,0,...polar(l,0,r*.55,a),...polar(l,0,r*.68,a+.14),...polar(l,0,r,a)],G,2);
                }
                poly(l,0,r,8,.2,B,1,.82);
              }
            });
            shock(u,v,(t-h)*2,big?R:heavy?G:C,big?155:86);
            if(big)shock(u,v,(t-h-.08)*2.5,G,112);break;
          }
          case "MISSILE":place(x,y,angle,()=>{
            const q=ramp(t,.2,.66),side=s.side;
            const curve=p=>[l*p*p,side*(42*(1-p)+Math.min(156,l*.38)*sin(pi*p))];
            if(t<.66){
              const [m,n]=curve(q),a=atan2(side*(-42+Math.min(156,l*.38)*pi*cos(pi*q)),2*l*q);
              place(m,n*out(sat(t*9)),a,()=>{
                path([17,0,5,-5,-8,-5,-15,-10,-12,0,-15,10,-8,5,5,5,17,0],I,1,1,true);
                line(5,-4,5,4,R,4);if(q)beam(-12,0,-38,0,A,6);
              });
            }
            shock(0,42*side,(t-.2)*5,I,34);
            for(let i=1;i<=24;i++){
              const p=q-i*.02;if(p<0)break;
              beam(...curve(p),...curve(p+.02),A,7-i*.23,(1-i/25)*(1-ramp(t,.66,.8)));
            }
            shock(l,0,(t-.66)*3,R,111);shock(l,0,(t-.71)*3.5,G,77);
          });break;
          case "DODGE":case "SHIELD":place(u,v,angle,()=>{
            const r=out(sat(t*4))*68,col=s.iron?G:C;
            if(k==="DODGE"){
              const d=cos(angle)>=0?1:-1;
              for(let i=1;i<=4;i++)place(0,-i*d*19*sin(pi*t),d*t,()=>{
                path([35,0,-24,-19,-14,0,-24,19,35,0],D,1,.32/i,true);
                line(-25,-12,-53,-12,C,2,.6/i);line(-25,12,-53,12,C,2,.6/i);
              });
              ring(0,0,r,C,4,.93,pi-1.13,pi+1.13);
              for(let i=-3;i<=3;i++)for(let j=0;j<2;j++){
                const a=pi+i*.27+j*.135;
                poly(...polar(0,0,r-j*16,a),10,6,0,C,1.5,.9);
                poly(...polar(0,0,r-j*16,a),10,6,0,D,1,.24,true);
              }
              if(t>.27)beam(-r,0,-r-34,-113*ramp(t,.27,.55),C,4,1-t);
            }else{
              const n=s.iron?6:8;
              for(const d of [-1,1]){
                const a=t*d*2.4,b=r+(d===1?0:12);
                poly(0,0,b,n,a,col,2.5);poly(0,0,b,n,a,s.iron?F:D,1,.19,true);
                for(let i=0;i<n;i++){
                  const z=i*tau/n+a;
                  poly(...polar(0,0,b,z),7,n,-a,col,1.4);
                  line(...polar(0,0,b,z),...polar(0,0,b*.68,z+pi/n),col,1.2);
                }
              }
              if(t>.35)for(const d of [-1,1])beam(-r,0,-r-out(ramp(t,.35,.67))*140,d*72,col,5,1-ramp(t,.55,.86));
            }
          });break;
          case "NULLIFY":{
            const q=ramp(t,.34,.91);
            for(let i=0;i<6;i++)poly(...polar(x,y,58*out(sat(t*5)),i*pi/3+t*3),15,3,-t*4,C,2);
            if(t<.34)card(s.card,X,Y,0,.72+.28*out(sat(t*5)));
            else for(const d of [-1,1])place(X,Y,0,()=>{
              c.globalAlpha*=1-ramp(t,.66,.89);
              card(s.card,d*(q*102+q*q*65),q*q*150-42*q,d*q*1.45,1,d);
            });
            if(t>.21&&t<.54){
              beam(x,y,X,Y-87,C,4,1-ramp(t,.31,.5));
              const b=mix(-98,115,ramp(t,.23,.35));
              beam(X,-98+Y,X,Y+b,C,9,1-ramp(t,.35,.54));flare(X,Y+b,43,C);
            }break;
          }
          case "METEOR":
            for(const {start,end,X:m,Y:n,depth,strike} of s.rocks){
              if(t<start)continue;
              const q=(t-start)/(end-start);
              if(q>=1&&strike){
                const f=(t-end)*4;
                shock(m,n,f,A,66);
                c.beginPath();c.ellipse(m,n,32,9,-.12,0,tau);stroke(F,5,.78);stroke(B,1,.8);
                continue;
              }
              if(q>1.6)continue;
              const z=.52+depth*.36,px=m+(1-q)*height*.8,py=n-(1-q)*height;
              const g=c.createLinearGradient(px,py,px+152*z,py-190*z);
              g.addColorStop(0,I);g.addColorStop(.18,A);g.addColorStop(1,"#c2443600");
              line(px,py,px+152*z,py-190*z,g,8*z,.48+depth*.23);
              line(px,py,px+152*z,py-190*z,g,2*z);
              poly(px,py,6*z,5,q*11,F,1,1,true);ring(px,py,7*z,A,2,.96,1,3.6);
            }break;
          case "WAVE":{
            const q=ramp(t,.23,.82);
            for(const d of [-1,1])line(0,height*q+d*13,w,height*q+d*13,R,3,sin(pi*q));
            for(const d of [-1,0,1])place(mix(-220,w+290,q)-Math.abs(d)*132,Y+d*98+110*(q-.5),.14,()=>{
              for(const a of [-1,1])beam(-25,a*11,-171,a*11,V,4,.6);
              const hull=[69,0,-42,-46,-22,-11,-54,0,-22,11,-42,46,69,0];
              path(hull,F,1,.96,true);path(hull,V,2);
              path([36,0,-15,-8,-2,0,-15,8,36,0],G,1,.7);line(-6,0,22,0,R,3);
            },d?.8:1.15);break;
          }
          case "DUEL":place(x,y,angle,()=>{
            const f=ramp(t,.14,.28),m=l*.5+sin(t*68)*11*sin(pi*t);
            if(t<.68){
              beam(0,0,m*f,0,R,5+9*f);beam(l,0,l-(l-m)*f,0,C,5+9*f);
              if(f===1){
                for(let i=0;i<7;i++)bolt(m,0,...polar(m,0,68+i*6,i*.9+t*8),i%2?C:R,t+i,16);
                flare(m,4*sin(132*t),49+18*sin(t*94),G,t*6);
              }
            }
            shock(l/2,0,(t-.67)*3,G,144);
          });break;
          case "LOCK":{
            const q=sat(t/.38),r=116-49*out(ramp(t,.33,.63));
            for(const d of [-1,1])dial(u,v,r+d*10,d*3*smooth(sat(t/.63)),d===1?G:B,32,true);
            place(u,mix(-100,v,q*q),0,()=>{
              ring(0,-55,12,G,6);line(0,-42,0,56,B,11);line(0,-42,0,56,G,3);
              beam(-35,-28,35,-28,B,7);
              for(const d of [-1,1]){
                c.beginPath();c.moveTo(0,57);c.quadraticCurveTo(d*47,40,d*53,0);stroke(B,10);stroke(G,2);
                path([39*d,9,54*d,-12,64*d,12],G,3,1,true);
              }
            });shock(u,v,(t-.38)*3,G,87);break;
          }
          case "SWAP":
            for(const d of [-1,1]){
              const m=d<0?x:u,n=d<0?y:v,r=62*out(sat(t*5))*(1-ramp(t,.8,1));
              dial(m,n,r,d*t*5,G);dial(m,n,r*.7,-d*t*6,B,24);
            }
            place(x,y,angle,()=>{
              for(const d of [-1,1]){
                const q=smooth(ramp(t,.13,.87)),p=d<0?q:1-q;
                const pos=z=>[z*l,d*sin(z*pi)*Math.min(110,l*.32)];
                for(let i=1;i<15;i++)beam(...pos(sat(p+d*i*.024)),...pos(sat(p+d*(i-1)*.024)),G,5,1-i/15);
                card(d<0?s.card:s.other,...pos(p),-angle+d*sin(pi*q)*.33,.23+.48*sin(q*pi));
              }
            });break;
          case "GARDEN":
            s.ships.forEach(([m,n],i)=>{
              const f=t-i*.11,q=ramp(f,.18,.34);
              if(q){
                beam(X,Y,mix(X,m,q),mix(Y,n,q),J,5,.8);
                flare(mix(X,m,q),mix(Y,n,q),22,E);shock(m,n,(f-.34)*2.6,E,76);
              }
            });break;
          case "SCAN":
            dial(u,v,66,t*10,G,60);dial(u,v,53,-t*4,B,16,true);
            for(const a of [.36,.59]){
              const q=ramp(t,a-.2,a+.21);
              if(q>0&&q<1){
                const r=56-42*sat(2*q);
                ring(u,v,r,C,2);for(let i=0;i<4;i++)beam(...polar(u,v,r-9,i*pi/2),...polar(u,v,r+15,i*pi/2),G,3);
                flare(u,v,52*sin(pi*q),G);
              }
            }break;
          case "FIRE":place(x,y,angle,()=>{
            const f=out(sat(t*3)),q=ramp(t,.29,.56);
            if(t<.68){
              dial(0,0,51*f,t*6,A,32);
              for(let i=0;i<16;i++){
                const a=i*pi/8+t*4;line(...polar(0,0,33*f,a),...polar(0,0,63*f,a+.24),G,3);
              }
              flare(0,0,44*f,R,t);
              if(q)beam(0,0,l*q,0,A,13);
              for(let j=0;j<3;j++){
                c.beginPath();
                for(let i=0;i<=44;i++){
                  const m=l*q*i/44;c.lineTo(m,sin(m*.047-t*29+j*tau/3)*(12+10*sin(i*pi/44)));
                }
                stroke(R,9,.62);stroke(G,2.5);
              }
            }
            if(t>.56)for(const d of [0,1]){
              const p=ramp(t,.56+d*.07,1),r=out(p)*(124-d*39);
              shock(l,0,p,d?G:R,r);
              for(let i=0;i<17;i++){
                const a=i*tau/17+t;
                path([...polar(l,0,r,a),...polar(l,0,r*1.18,a+.13),...polar(l,0,r,a+.32)],A,3,1-p);
              }
            }
          });break;
          case "TETHER":place(x,y,angle,()=>{
            const p=s.breaks?.5*ramp(t,.29,.61):smooth(ramp(t,.29,.9));
            const m=t<.29?l*(1-out(t/.29)):l*p;
            if(!s.breaks||t<.61){
              beam(l,0,m,0,D,4);
              for(let i=0;i<10;i++)poly(mix(m,l,(i/10+t*2)%1),0,4,4,t*6,C,1,.93,true);
              for(let i=0;i<3;i++){
                const a=i*tau/3+t*4;
                ring(m,0,38,C,3,.96,a,a+1.5);
                line(...polar(m,0,38,a),...polar(m,0,25,a+.25),G,3);
              }
              if(t>.29)card(s.card,m,0,-angle+.13*sin(t*9),.52);
            }
            if(s.electric&&t>.33){
              bolt(m,0,l,0,C,t,24);
              if(t>.59)for(let i=0;i<9;i++)bolt(m,0,...polar(m,0,106,i*.7+t),C,t,21);
            }
          });break;
          case "OVERLOAD":
            for(let i=0;i<48;i++){
              const q=(t*1.48+i*.39)%1,a=i*2.4+t*2,r=145*(1-q)+9;
              line(...polar(u,v,r,a),...polar(u,v,r+19,a-.06),G,2,sin(pi*q));
            }
            for(let j=0;j<3;j++){
              const a=t*(j+3)+j*tau/3;
              bolt(...polar(u,v,59,a),...polar(u,v,64,a+1.92),B,t+j,18);
            }
            shock(u,v,(t-.66)*3,G,72);break;
          case "HEAL":{
            const r=out(sat(t*4))*41;
            for(let j=0;j<3;j++)ring(u,v,108*((t+j/3)%1),E,2,1-(t+j/3)%1);
            dial(u,v,r,t,J,24);
            beam(u-r*.55,v,u+r*.55,v,E,11);beam(u,v-r*.55,u,v+r*.55,E,11);
            for(let j=0;j<4;j++)flare(...polar(u,v,r,t+j*pi/2),11,G);break;
          }
          case "HURT":
            shock(u,v,t*2,A,63);
            place(u+cos(angle)*54*t,v-19-181*t+137*t*t,.1*cos(angle),()=>{
              c.font="900 39px Georgia,serif";c.textAlign="center";c.lineWidth=5;
              c.strokeStyle=V;c.strokeText(label||"-1",0,0);c.fillStyle=I;c.fillText(label||"-1",0,0);
            },1+.28*sin(pi*sat(t*4)));break;
          case "STAMP":
            dial(u,v,62*out(sat(t*4)),t*.6,B,32);
            plaque(u,v,label||s.card?.def?.name||"装配",s.col,1+.4*(1-out(sat(t*5))));break;
          case "DEATH":
            for(const [m,n,a] of s.flares)shock(u+m,v+n,(t-a)*4,A,57);
            shock(u,v,(t-.41)*2.7,G,182);
            if(t>.41){
              flare(u,v,203*(1-ramp(t,.41,.55)),I,.15);
              for(let i=0;i<42;i++){
                const q=((t-.41)*3+i*.31)%1,m=u+sin(i*41)*92,n=v+28-q*71;
                path([m-6,n+14,m+sin(i+t*21)*8,n-27*(1-q),m+7,n+14],i%3?V:A,1,(1-q)*.78,true);
              }
            }
            if(t>.71)place(u,v,-.1,()=>{
              const r=out(ramp(t,.71,.8));
              c.globalAlpha*=r;dial(0,0,61,.2,V,36,true);ring(0,0,53,R,3);
              plaque(0,0,label||"坠毁",R,1+.55*(1-r));
            });break;
        }
        c.restore();
      }
      if(!back)for(const p of bits){
        const {t,vx,vy,kind,col,size}=p,q=t/p.life;
        const g=kind==="rain"?780:kind==="spark"?180:kind==="feather"||kind==="mist"?0:480;
        const x=p.x+vx*t,y=p.y+vy*t+g*t*t*.5;
        if(kind==="spark"||kind==="rain"){
          line(x,y,x-vx*.042,y-(vy+g*t)*.042,col,size*.34,1-q);continue;
        }
        place(x,y,p.rot+t*p.spin,()=>{
          c.globalAlpha*=1-q;
          if(kind==="mist"){
            poly(0,0,size+q*24,10,0,col,1,.22,true);
          }else if(kind==="feather"){
            path([-2,0,0,-10,3,0,0,7],E,1,.85,true);line(0,-7,0,4,I);
          }else{
            const r=size*(kind==="wreck"?2.9:1);
            const polyline=[-r,-r*.44,r*.35,-r*.67,r,r*.51,-r*.52,r*.61,-r,-r*.44];
            path(polyline,col,1,1,true);path(polyline,kind==="wreck"?A:G,1,.71);
          }
        });
      }
      c.restore();
    }
    return {clear,trigger,update,hasActive:()=>scenes.length>0||bits.length>0,
      drawBackdropEffects(ctx,time){render(ctx,null,true);},
      drawForegroundEffects(ctx,drawCardFn,time){render(ctx,drawCardFn,false);}
    };
  }
  return {create};
})();
