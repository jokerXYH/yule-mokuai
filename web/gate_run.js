window.GateRun = (() => {
  const canvas=document.getElementById("gate-gl"), overlay=document.getElementById("gate-hud");
  const ctx=overlay.getContext("2d"), panel=document.getElementById("view-runner");
  let renderer, raf, last, active=false, dragging=false;
  function createRenderer(gl, bin, vs, fs) {
    const program=gl.createProgram();
    for(const [type,src] of [[gl.VERTEX_SHADER,vs],[gl.FRAGMENT_SHADER,fs]]){
      const shader=gl.createShader(type);
      gl.shaderSource(shader,src); gl.compileShader(shader);
      if(!gl.getShaderParameter(shader,gl.COMPILE_STATUS))throw Error(gl.getShaderInfoLog(shader));
      gl.attachShader(program,shader); gl.deleteShader(shader);
    }
    gl.linkProgram(program);
    if(!gl.getProgramParameter(program,gl.LINK_STATUS))throw Error(gl.getProgramInfoLog(program));
    gl.useProgram(program);
    const dv=new DataView(bin), ranges=[], mesh=new Uint8Array(bin.byteLength);
    let p=4, offset=0;
    for(let i=0;i<dv.getUint32(0,true);i++){
      const n=dv.getUint32(p,true); p+=4;
      ranges.push([offset/36,n]); mesh.set(new Uint8Array(bin,p,n*36),offset); p+=n*36; offset+=n*36;
    }
    gl.bindBuffer(gl.ARRAY_BUFFER,gl.createBuffer());
    gl.bufferData(gl.ARRAY_BUFFER,mesh,gl.STATIC_DRAW);
    ["aPos","aNormal","aColor"].forEach((name,i)=>{
      const a=gl.getAttribLocation(program,name);
      gl.enableVertexAttribArray(a); gl.vertexAttribPointer(a,3,gl.FLOAT,false,36,i*12);
    });
    gl.enable(gl.DEPTH_TEST); gl.clearColor(.62,.875,1,1);
    const [um,un,up,ut]=["uModel","uNormalMat","uMVP","uTint"].map(n=>gl.getUniformLocation(program,n));
    const m=new Float32Array(16), norm=new Float32Array(9), mp=new Float32Array(16);
    const c=Math.sqrt(.75), s=.5, depth=9*s+7.7*c, vertical=7.7*s-9*c;
    const a=-(95+.2)/(95-.2), b=-38/(95-.2);
    let w,h,px,py;
    return {
      begin(){
        w=canvas.width; h=canvas.height;
        py=Math.sqrt(3)*Math.min(1,w/h/.56); px=py*h/w;
        gl.viewport(0,0,w,h); gl.clear(gl.COLOR_BUFFER_BIT|gl.DEPTH_BUFFER_BIT);
      },
      project(x,y,z,out){
        const k=.5*h*py/(depth-s*y-c*z);
        out[0]=w*.5+x*k; out[1]=h*.5-(c*y-s*z+vertical)*k;out[2]=k;
      },
      draw(id,x,y,z,sx,sy,sz,rx,ry,tint){
        const cy=Math.cos(ry),uy=Math.sin(ry),cx=Math.cos(rx),ux=Math.sin(rx);
        norm[0]=cy/sx;norm[1]=0;norm[2]=-uy/sx;
        norm[3]=uy*ux/sy;norm[4]=cx/sy;norm[5]=cy*ux/sy;
        norm[6]=uy*cx/sz;norm[7]=-ux/sz;norm[8]=cy*cx/sz;
        m[0]=cy*sx;m[1]=0;m[2]=-uy*sx;
        m[4]=uy*ux*sy;m[5]=cx*sy;m[6]=cy*ux*sy;
        m[8]=uy*cx*sz;m[9]=-ux*sz;m[10]=cy*cx*sz;
        m[12]=x;m[13]=y;m[14]=z;m[15]=1;
        for(let i=0;i<16;i+=4){
          const v=s*m[i+1]+c*m[i+2]-depth*m[i+3];
          mp[i]=px*m[i];mp[i+1]=py*(c*m[i+1]-s*m[i+2]+vertical*m[i+3]);
          mp[i+2]=a*v+b*m[i+3];mp[i+3]=-v;
        }
        gl.uniformMatrix4fv(um,false,m);gl.uniformMatrix3fv(un,false,norm);gl.uniformMatrix4fv(up,false,mp);
        gl.uniform4f(ut,(tint>>16&255)/255,(tint>>8&255)/255,(tint&255)/255,tint===-1?0:1);
        gl.drawArrays(gl.TRIANGLES,ranges[id][0],ranges[id][1]);
      }
    };
  }
  const LIMIT=[10,8,6,5], DAMAGE=[10,28,75,240], HP=[75,110,255,335,810,1060,2520];
  const COLOR=[0xff991a,0x15baff,0xff502a,0xad51ff], BOSS=86000, PORT=5.6;
  const pool=n=>Array.from({length:n},()=>({x:0,z:0,hp:0,max:0,flash:0,spread:0,mask:0,hits:new Uint8Array(10)}));
  const enemies=pool(141), bullets=pool(12), sparks=pool(30);
  const labels=Array.from({length:48},()=>new Float32Array(3)), kind=[], amount=[];
  const origin=new Float32Array(3), sight=new Float32Array(3), muzzle=new Float32Array(3);
  const streaks=Array.from({length:120},()=>new Float32Array(7));
  let shots,pushes,contacts,aim,portX,portWidth,armor,recoil,notice;
  let tier,damage,upgrade,elapsed,count,streakCount,kills,power,life,state,gate,score,time,timer,hurt,kick,target,bulletIndex=0,sparkIndex=0;
  function reset() {
      tier = state = gate = score = kills = contacts = shots = pushes = 0;
      power = 1; life = 3; damage = DAMAGE[0];
      timer = time = elapsed = hurt = kick = upgrade = armor = recoil = notice = 0;
      aim = target = portX = -1.65;
      portWidth = 1.48;
      for (const b of bullets) b.hp = 0;
      for (const b of sparks) b.hp = 0;
      for (let i=0;i<enemies.length;i++) {
          let e = enemies[i];
          let wave = Math.floor(i/20), row = (Math.floor(i/5))%4;
          let boss = i == 140;
          e.start = boss ? 0 : (i%5-2)*1.41;
          e.spawn = boss ? 42 : wave*6 + row*1.38;
          e.z = boss ? 25 : 19 + row*1.1;
          e.speed = boss ? 1.64 : 2.24 + wave*.23 + (i%7==0 ? .84 : 0);
          e.hp = e.max = boss ? BOSS : HP[wave]*(i%9==0 ? 2 : 1);
          e.flash = e.last = 0;
          e.x = e.start;
      }
  }

  function touch(relative, down) {
      if (down && state >= 2) reset();
      if (down && state == 0) state = 1;
      if (state == 1) target = Math.max(-3.5,Math.min(3.5,relative*8.2));
  }

  function burst(px, pz) {
      for (let i = 0; i < 9; i++) {
          let b = sparks[sparkIndex++ % sparks.length];
          b.x = px; b.z = pz; b.flash = 0; b.hp = i + 1;
      }
  }

  function lane(b, i) {
      if (b.z < PORT) return b.x*b.z/PORT;
      let fan = b.hp == 1 ? 0 : (2*i/(b.hp-1)-1)*2.96;
      return b.x + (b.spread+fan-b.x)*Math.min(1,(b.z-PORT)/5);
  }

  function fire() {
      let b = bullets[bulletIndex++ % bullets.length];
      b.x = aim; b.z = .45; b.hp = b.mask = 1;
      b.rank = tier; b.hit = damage; b.flash = b.spread = 0;
      b.heavy = ++shots % 8 == 0 && tier >= 2;
      b.hits[0] = 1;
      kick = .08;
  }

  function split(b) {
      let offset = b.x-portX;
      let good = Math.abs(offset) <= portWidth;
      b.hp = good ? LIMIT[b.rank] : 1;
      b.mask = (1<<b.hp)-1;
      b.spread = good ? offset*.64 : b.x;
      b.flash = good ? 1 : -1;
      b.heavy = b.heavy && good;
      if (b.heavy) b.hit *= 2;
      for (let j=0;j<b.hp;j++) b.hits[j] = b.rank >= 2 && good ? 2 : 1;
      power = b.hp;
  }

  function update(dt) {
      if (state != 1) return;
      time += dt;
      hurt -= dt; notice -= dt; upgrade -= dt; kick -= dt;
      armor -= dt; recoil -= dt;
      gate = Math.min(7,Math.floor(time/6));
      let next = Math.min(3,Math.floor(gate/2));
      if (tier != next) { tier = next; damage = DAMAGE[tier]; upgrade = 1.35; }
      portX = 2.16*Math.sin(time*(.82+.007*time)-.87);
      portWidth = 1.42 - .16*tier;
      aim += Math.max(-dt*14, Math.min(dt*14,target-aim));
      timer -= dt;
      if (timer <= 0) { timer += .13; fire(); }
      for (const b of bullets) {
          if (b.hp == 0) continue;
          let prev = b.z;
          b.z += dt*29;
          if (b.z > 29) { b.hp = 0; continue; }
          if (prev < PORT && b.z >= PORT) split(b);
          for (const e of enemies) {
              if (e.hp <= 0 || e.spawn > time || e.z < prev-dt*e.speed || e.z > b.z) continue;
              let boss = e.max == BOSS;
              for (let j=0;j<b.hp;j++) {
                  if ((b.mask & (1<<j)) == 0) continue;
                  let dx = Math.abs(e.x-lane(b,j));
                  if (dx > (boss ? 2.27 : .62)) continue;
                  if (boss || --b.hits[j] == 0) b.mask &= ~(1<<j);
                  e.hp -= b.hit; e.flash = .063;
                  if (boss && b.heavy && dx < 1.15 && armor <= 0 && recoil <= 0) {
                      e.last = pushes == 0 ? 2.4 : pushes == 1 ? 1.44 : .72;
                      recoil = .3; notice = .6; b.heavy = false;
                      if (++pushes == 3) { armor = 2.8; pushes = 0; }
                  }
                  if (e.hp <= 0) {
                      score += e.max; kills++; burst(e.x,e.z);
                      if (boss) { state = 2; return; }
                      break;
                  }
              }
              if (b.mask == 0) { b.hp = 0; break; }
          }
      }
      for (const e of enemies) {
          if (e.hp <= 0 || time < e.spawn) continue;
          e.flash -= dt;
          let boss = e.max == BOSS;
          if (boss && recoil > 0) e.z += dt*e.last/.3;
          else e.z -= dt*e.speed*(boss && armor > 1.65 ? 2.1 : 1);
          let sway = boss ? 1.05 : .23;
          e.x = (e.start+sway*Math.sin(time*2.4+e.start))*Math.min(1,Math.max(0,(e.z-.65)/7));
          if (e.z > (boss ? 1.9 : .62)) continue;
          contacts++;
          if (boss) { e.z = 10; armor = 1.2; }
          else e.hp = 0;
          if (hurt <= 0 || boss) {
              life--; hurt = .65; burst(0,.4);
              if (life <= 0) { state = 3; return; }
          }
      }
      for (const b of sparks) if (b.hp > 0 && (b.flash += dt) > .44) b.hp = 0;
  }

  function label(r, k, value, px, y, z) {
      kind[count] = k; amount[count] = value;
      project(r,px,y,z,labels[count++]);
  }

  function project(r, px, y, z, point) {
      r.project(px,y,z,point);

  }

  function frame(r, dt) {
      elapsed += dt;
      while (elapsed >= 1/120) { update(1/120); elapsed -= 1/120; }
      count = streakCount = 0;
      for (let j=-1;j<=6;j++) r.draw(8,0,0,-j*10,1,1,1,0,0,-1);
      for (let j=0;j<=3;j++) r.draw(12+j%3,0,0,-j*20,1,1,1,0,0,-1);
      for (const e of enemies) {
          if (e.hp <= 0 || time < e.spawn) continue;
          let boss = e.max == BOSS;
          let z = -e.z;
          let scale = boss ? 1 : e.max > HP[Math.floor(e.spawn/6)] ? .8 : .68;
          let step = Math.sin((time-e.spawn)*(boss ? 6 : 12)+e.start);
          let w = boss ? 4 : 1.12;
          r.draw(7,e.x,.03,z,w,.015,w*.55,0,0,0x7791ab);
          let tint = e.flash > .04 ? 0xffdc83 : boss && armor > 0 ? 0xe53243 : -1;
          r.draw(boss ? 5 : z < -15 ? 15 : 4,e.x,.17+.09*Math.abs(step),z,scale,scale,scale,
                  boss && recoil > 0 ? -.18 : 0,step*.085,tint);
          if (boss) label(r,2,e.hp,e.x,2.6,z);
          else {
              for (let s=-1;s<=1;s+=2)
                  r.draw(6,e.x+s*.22,.14+Math.max(0,step*s)*.17,z+.2*step*s,.28,.32,.43,step*.33,0,0x313855);
              label(r,1,Math.max(1,Math.floor(100*e.hp/e.max)),e.x,scale*1.7+.42,z);
          }
      }
      r.draw(9,portX,0,-PORT,portWidth/1.74,.64,1,0,0,-1);
      label(r,0,LIMIT[tier],portX,1.78,-PORT);
      project(r,aim,.72,-PORT,sight);
      project(r,0,.73,-.48,muzzle);
      for (const b of bullets) {
          for (let i=0;i<b.hp;i++) {
              if ((b.mask & (1<<i)) == 0) continue;
              const pt = streaks[streakCount++];
              project(r,lane(b,i),.73,-b.z,pt);
              pt[5] = b.rank; pt[6] = b.heavy ? 1 : 0;
              if (b.flash > 0 && b.z < PORT+5) {
                  project(r,b.x,.73,-PORT,origin);
                  pt[3] = origin[0]; pt[4] = origin[1];
              } else pt[4] = 0;
          }
      }
      for (const b of sparks) if (b.hp > 0) {
          let a = b.hp*2.4, t = b.flash;
          r.draw(6,b.x+Math.sin(a)*t*4,.65+t*(7-16*t),-b.z+Math.cos(a)*t*4,.16,.18,.16,a+t*7,t*12,b.hp%2==0 ? 0xffae20 : 0x23e9df);
      }
      let x = 0;
      let bob = .018*Math.sin(time*4);
      let yaw = -Math.atan(aim/PORT);
      let tint = hurt > .46 ? 0xff8877 : -1;
      r.draw(7,x,.035,0,.95,.02,.58,0,0,0x6987a6);
      r.draw(0,x,bob,0,.63,.63,.63,0,yaw,tint);
      r.draw(1,x,.5355+bob,0,.63,.63,.63,0,yaw,tint);
      r.draw(2,x,.5355+bob,0,.63,.63,.63,0,yaw,tint);
      r.draw(3,x,bob,0,.63,.63,.63,Math.max(0,kick),yaw,tier == 0 ? -1 : COLOR[tier]);
      if (tier >= 1) r.draw(3,x-.46,bob,0,.63,.63,.63,Math.max(0,kick),yaw,COLOR[tier]);
      if (tier >= 2) {
          for (let side=-1;side<=1;side+=2) {
              r.draw(6,x+side*.44,bob+.85,-.16,.27,.28,.85,0,yaw,0x20334a);
              r.draw(6,x+side*.44,bob+.99,-.16,.19,.044,.62,0,yaw,COLOR[tier]);
          }
      }
      if (tier == 3) r.draw(7,x,bob+1.08,-.53,.42,.83,.42,1.57,yaw,COLOR[tier]);
  }
  const weapons = ["脉冲冲锋枪","双联卡宾枪","重型穿甲炮","等离子炮"];
  const rounds = ["#fa5612","#0071ea","#d62919","#7925de"];
  const cores = ["#fff783","#7cffff","#ffca42","#f7ccff"];
  function hud(){
    const w=overlay.width,h=overlay.height, wide=w>h*1.17;
    const u=wide?Math.min(w/750,h/402):Math.min(w/390,h/580);
    const cx=w/2, top=wide?8*u:Math.max(12*u,h*.028);
    ctx.clearRect(0,0,w,h);ctx.textAlign="center";ctx.textBaseline="middle";
    function box(x,y,width,height,color,r=12*u){
      ctx.fillStyle=color;ctx.beginPath();ctx.roundRect(x,y,width,height,r);ctx.fill();
    }
    function text(t,x,y,size,color="#fff"){
      ctx.font="900 "+size+"px 'Microsoft YaHei',sans-serif";
      ctx.fillStyle=color;ctx.fillText(t,x,y);
    }
    const locked=Math.abs(aim-portX)<portWidth;
    ctx.save();ctx.strokeStyle=locked?"#00fff2":"#ff5555";ctx.lineWidth=2.5*u;
    ctx.setLineDash([7*u,4*u]);ctx.beginPath();ctx.moveTo(muzzle[0],muzzle[1]);ctx.lineTo(sight[0],sight[1]);ctx.stroke();
    ctx.setLineDash([]);ctx.beginPath();ctx.arc(sight[0],sight[1],10*u,0,Math.PI*2);ctx.stroke();ctx.restore();
    ctx.lineWidth=2*u;
    for(let i=0;i<streakCount;i++){
      const pt=streaks[i];if(!pt[4])continue;
      ctx.strokeStyle=pt[4]>0?"#fff594c4":"#ef244bce";
      ctx.beginPath();ctx.moveTo(pt[3],Math.abs(pt[4]));ctx.lineTo(pt[0],pt[1]);ctx.stroke();
    }
    for(let layer=0;layer<2;layer++){
      let rank=-1;
      ctx.beginPath();
      for(let i=0;i<streakCount;i++){
        const pt=streaks[i],x=pt[0],y=pt[1];
        const type=pt[6]?4:pt[5];
        if(rank!==type){
          ctx.fill();ctx.beginPath();rank=type;
          ctx.fillStyle=rank===4?(layer?"#fffde0":"#ffad00"):layer?cores[rank]:rounds[rank];
        }
        const b=Math.max(1.6*u,Math.min(pt[2]*.09,3.4*u))*(1+rank*.21);
        const radius=layer?b*.56:b;
        ctx.roundRect(x-radius,y-b*(layer?1.7:2),radius*2,b*(layer?3.1:4.5),radius);
      }
      ctx.fill();
    }
    for(let i=0;i<count;i++){
      const [px,py,k]=labels[i], v=amount[i];
      if(!kind[i]){
        const size=Math.max(12*u,Math.min(18*u,portWidth*k*.46));
        box(px-portWidth*k,py-size*.64,2*portWidth*k,size*1.28,locked?"#006e69":"#123353",.36*size);
        text("×"+v,px,py,size);
      }else if(kind[i]===1){
        const bar=Math.max(12*u,1.05*k),bh=Math.max(3*u,.12*k);
        box(px-bar/2,py,bar,bh,"#4b172a",bh/3);
        box(px-bar/2+u,py+u,(bar-2*u)*v/100,bh-2*u,v<35?"#ffb849":"#ff5269",bh/3);
      }else{
        const bw=wide?188*u:288*u, bx=wide?w-bw-24*u:cx-bw/2, by=wide?top+87*u:top+69*u;
        box(bx,by,bw,29*u,"#361634",9*u);
        box(bx+3*u,by+3*u,(bw-6*u)*v/BOSS,23*u,armor>0?"#f0463d":"#a92061",7*u);
        text((armor>0?"霸体 ":"首领 ")+v+" / "+BOSS,bx+bw/2,by+14*u,13*u);
        if(recoil>0)text("击退",px,py-22*u,18*u,"#fff096");
      }
    }
    const left=wide?22*u:cx-184*u, right=wide?w-22*u:cx+184*u;
    box(left,top,(wide?211:368)*u,61*u,"#102946f5",15*u);
    if(wide)box(right-178*u,top,178*u,61*u,"#102946f5",15*u);
    text("‹ 大厅",left+34*u,top+20*u,14*u);
    text("Lv."+ (tier+1)+"  "+weapons[tier],left+128*u,top+20*u,15*u,cores[tier]);
    text("弹道 "+power+" / "+LIMIT[tier],left+52*u,top+43*u,13*u,"#b6ecff");
    text("单发 "+damage,left+151*u,top+43*u,13*u,"#ffe08c");
    text("♥".repeat(life),right-114*u,top+20*u,16*u,"#ff7985");
    text("击破 "+kills,right-40*u,top+20*u,13*u);
    text(gate===7?"首领战":"第 "+(gate+1)+" / 7 波",right-80*u,top+43*u,13*u,"#d5eafa");
    box(left+12*u,top+55*u,185*u,3*u,"#40536c");
    box(left+12*u,top+55*u,185*u*Math.min(1,time/42),3*u,"#52ecdb");
    if(state===1){
      const msg=hurt>0?"防线被突破  −1":upgrade>0?"升级 · "+weapons[tier]:armor>0?"首领霸体 · 暂时免疫击退":
        notice>0?"重弹击退！":!locked?"脱靶 · 对准移动门":tier>=2?"金色重弹  "+(8-shots%8)+" 发后就绪":"已锁定 · 穿门分裂";
      const cy=wide?h*.85:h*.899, mx=wide?right-100*u:cx;
      box(mx-101*u,cy-18*u,202*u,36*u,"#102946ea");
      text(msg,mx,cy,14*u,hurt>0||armor>0||!locked?"#ff968d":"#ffed94");
      if(hurt>.4){ctx.strokeStyle="#ff3d58";ctx.lineWidth=12*u;ctx.strokeRect(0,0,w,h)}
    }
    if(state!==1){
      const cy=wide?h*.76:h*.897, mx=wide?w-135*u:cx;
      box(mx-(wide?115:166)*u,cy-42*u,(wide?230:332)*u,84*u,"#0f2947f5",22*u);
      text(state===0?"跃门突击":state===2?"首领已击破":"突击失败",mx,cy-15*u,21*u,"#ffdf63");
      text(state===0?"拖动瞄准移动门 · 守住三条命":"击破 "+kills+" · 点按再来",mx,cy+16*u,14*u);
    }
  }
  function resize(){
    const r=panel.getBoundingClientRect(), d=Math.min(devicePixelRatio,900/Math.min(r.width,r.height),1600/Math.max(r.width,r.height));
    canvas.width=overlay.width=Math.round(r.width*d); canvas.height=overlay.height=Math.round(r.height*d);
  }
  function loop(now){
    if(!active||!renderer)return;
    const dt=Math.min(.05,Math.max(0,(now-last)/1000));last=now;
    renderer.begin();frame(renderer,dt);hud();
    if(state===1)raf=requestAnimationFrame(loop);
  }
  function wake(){cancelAnimationFrame(raf);last=performance.now();raf=requestAnimationFrame(loop)}
  async function start(){
    active=true;reset();resize();
    overlay.style.background = "#9edfff";
    ctx.textAlign="center";ctx.font="bold 21px sans-serif";ctx.fillStyle="#17385a";ctx.fillText("正在装载防线…",overlay.width/2,overlay.height/2);
    try{
      if(!renderer){
        const gl=canvas.getContext("webgl",{alpha:false,antialias:true});
        if(!gl)throw Error("WebGL unavailable");
        const data=await Promise.all(["fleet.bin","vertex.glsl","fragment.glsl"].map(async (f,i)=>{
          const res=await fetch("runner/"+f);
          if(!res.ok)throw Error(f);
          return i?res.text():res.arrayBuffer();
        }));
        renderer=createRenderer(gl,...data);
      }
      if(active){overlay.style.background="transparent";wake();}
    }catch(e){console.error(e);stop();window.AppNav.home();alert("3D 场景加载失败，请通过本地 HTTP 服务打开并启用 WebGL。")}
  }
  function stop(){active=dragging=false;cancelAnimationFrame(raf)}
  window.addEventListener("resize",()=>{if(active){resize();wake()}});
  canvas.addEventListener("webglcontextlost",e=>{e.preventDefault();renderer=null;cancelAnimationFrame(raf)});
  canvas.addEventListener("webglcontextrestored",()=>{if(active)start()});
  overlay.addEventListener("pointerdown",e=>{
    const r=overlay.getBoundingClientRect();
    const wide=r.width>r.height*1.17,u=wide?Math.min(r.width/750,r.height/402):Math.min(r.width/390,r.height/580);
    const left=wide?22*u:r.width/2-184*u;
    if(Math.abs(e.clientX-r.left-left-34*u)<36*u && e.clientY-r.top<80*u){window.AppNav.home();return}
    overlay.setPointerCapture(e.pointerId);dragging=true;
    touch(((e.clientX-r.left)/r.width-.5)*overlay.width/(8.2*(sight[2]||overlay.width/8.2)),true);if(renderer)wake();
  });
  overlay.addEventListener("pointermove",e=>{
    if(!dragging)return;
    const r=overlay.getBoundingClientRect();touch(((e.clientX-r.left)/r.width-.5)*overlay.width/(8.2*(sight[2]||overlay.width/8.2)),false);
  });
  overlay.addEventListener("lostpointercapture",()=>{dragging=false});
  return {start,stop};
})();
