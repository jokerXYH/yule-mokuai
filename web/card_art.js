window.CardArt = (() => {
  const gold = "#d49a38", ink = "#48596e", paper = "#f5efe2", tau = Math.PI * 2;
  const paths = new Map();
  function drawCardEmblem(c, id, cx, cy, size, color, time = 0) {
    const dye = ["#f5efe2","#d49a38","#e7c67d","#56b0cc","#367696","#cf4e3d","#c24436","#4aad82","#3a8a68","#e0873b",ink].includes(color) ? color :
      /wine|indulge|scan|draw2/.test(id) ? gold : /fire|duel|arrows|dismantle/.test(id) ? "#c24436" : "#367696";
    c.save();
    c.translate(cx, cy); c.scale(size / 100, size / 100);
    c.lineJoin = c.lineCap = "round";
    const base = c.globalAlpha;
    function pen(p, w, col, fill) {
      if (fill) { c.globalAlpha = base * (fill === paper ? .86 : .18); c.fillStyle = fill; c.fill(p); }
      c.globalAlpha = base * (w < 1.2 ? .52 : .83);
      c.strokeStyle = col; c.lineWidth = w; c.stroke(p);
    }
    function line(s, w = 2, col = dye, fill) {
      if (!paths.has(s)) paths.set(s, new Path2D(s));
      pen(paths.get(s), w, col, fill);
    }
    function ring(r, w = 1, col = gold, x = 0, y = 0, fill) {
      const p = new Path2D(); p.arc(x,y,r,0,tau); pen(p,w,col,fill);
    }
    function repeat(n, fn, start = 0) {
      c.save(); c.rotate(start);
      for (let i = 0; i < n; i++) { fn(i); c.rotate(tau/n); }
      c.restore();
    }
    function mirror(fn) { fn(); c.save(); c.scale(-1,1); fn(); c.restore(); }
    function star(x,y,k=1) {
      c.save(); c.translate(x,y); c.scale(k,k);
      line("M0 -10L2 -2 8 0 2 2 0 10 -2 2 -8 0 -2 -2Z",1.6,gold,gold); c.restore();
    }
    ring(44,.7); ring(41,.65,dye);
    repeat(32,i=>line(i%4 ? "M0 -41V-43" : "M0 -39V-47",i%4?.9:1.6,gold),.035*Math.sin(time));
    switch (id) {
      case "sha":
        ring(25,1.5); repeat(4,()=>line("M0 -37V-18",1.4,ink));
        c.rotate(.68);
        mirror(()=>{ line("M3 20V-31H11V7L17 14V26H3Z",2,dye,paper);
          line("M3 -26H11M7 -21V5M4 10H12M4 15H16M4 20H16",1.4,ink); });
        ring(6,2,gold,0,0,paper); ring(2,2,dye); break;
      case "dodge":
        repeat(3,()=>{line("M0 -5L-16 -14V-30L0 -39 16 -30V-14Z",2,dye,dye);
          line("M0 -10L-12 -17V-28L0 -34 12 -28V-17ZM0 -10V-23L12 -28M0 -23L-12 -28",1.1,ink);});
        ring(26,1.4); star(0,0,.75); break;
      case "peach":
        repeat(12,()=>line("M-8 -29H-5L-4 -36H4L5 -29H8",2,ink));
        ring(26,2); ring(23,1,dye);
        repeat(4,()=>{line("M-6 -6V-18H6V-6",3);star(0,-31,.48);});
        line("M0 -16V16M-16 0H16",6,dye); break;
      case "wine":
        [18,26,35].forEach((r,i)=>ring(r,2,i===1?ink:dye));
        repeat(9,()=>line("M0 -18Q-3 -28 10 -34L14 -32Q4 -29 4 -18Z",1.3,gold,gold));
        line("M5 -16L-12 3H-2L-6 16 12 -5H2Z",2,ink,gold); break;
      case "dismantle":
        repeat(2,()=>{line("M-6 -32H-21L-31 -21V18L-19 29H-9L-1 13 -14 6 -5 -6 -12 -13Z",2,dye,dye);
          line("M-16 -25L-25 -17V14L-16 22M-26 0L-15 -4 -21 -11",1.2,ink);
          ring(2,1.5,gold,-19,12);line("M-2 -18L4 -38 6 -26",2,gold);});
        star(0,0,1.2); break;
      case "snatch":
        repeat(3,()=>{line("M-5 -7L-11 -24 1 -36 15 -28 5 -29 -3 -21 4 -8Z",2,dye,dye);
          line("M11 -17Q24 -9 20 5M15 -21Q30 -10 24 6",1.3,gold);});
        ring(10,2,ink,0,0,paper);ring(5,2);break;
      case "draw2":
        mirror(()=>{line("M14 -7L38 -13 28 5 14 10ZM16 -2L34 -7M16 4L30 0",1.7,ink,gold);});
        line("M-17 -7L0 -15 17 -7V14L0 24 -17 14ZM-17 -7L0 2 17 -7M0 2V24",2,dye,paper);
        line("M-9 -11L8 -3V18M9 -11L-8 -3V18",1.2,gold);star(0,-26);break;
      case "duel":
        repeat(4,i=>{line("M-4 -15L-5 -32 0 -38 5 -32 4 -15 0 -8Z",2,i%2?dye:"#367696",dye);
          line("M0 -30V-10M-8 -24H8",1.2,ink);},Math.PI/4);star(0,0,1.65);break;
      case "barbarian":
        [12,23,34].forEach(r=>ring(r,1,ink));
        line("M0 0L-32 -11A34 34 0 0 1 17 -29ZM0 -36V36M-36 0H36",1.2,dye,dye);
        for(const x of [-19,0,19]){c.save();c.translate(x,x?12:-12);
          line("M0 -14L11 9 0 4 -11 9ZM0 -7V4",2,dye,paper);c.restore();}break;
      case "arrows":
        c.rotate(.65);
        for(const x of [-18,0,18]){c.save();c.translate(x,x===0?24:x<0?9:4);
          line(x===0?"M-7 0L-3 -33 0 -54 7 0M0 -29V-9":"M-7 0L-3 -26 0 -38 7 0M0 -23V-9",1.8,dye,gold);
          line("M-7 0L-3 -7 5 -5 7 2 1 8 -5 6Z",2,ink,dye);c.restore();}break;
      case "nullify":
        repeat(2,()=>{line("M-33 -4A33 33 0 0 1 25 -22L12 -23 16 -27A28 28 0 0 0 -28 -10Z",1.8,ink,gold);
          line("M-37 12L-12 0 -30 22",2.5);});
        line("M0 -24L15 0 0 24 -15 0ZM0 -24V24M-15 0H15",1.8,dye,dye);break;
      case "indulge":
        ring(7,3,ink,0,-28);line("M0 -21V31M-16 -14H16",5,gold);
        mirror(()=>{line("M0 33Q22 26 28 8L33 12 30 -4 16 6 23 7Q17 22 0 24",2,ink,gold);});
        for(let i=-2;i<=2;i++)ring(4,1.6,dye,i*6,2-i*4,paper);break;
      case "garden":
        ring(29,2);ring(18,1.5,dye);
        repeat(4,()=>{line("M-13 -23L-6 -34H6L13 -23 -1 -19ZM-6 -34L0 -38 6 -34",1.8,dye,dye);
          ring(3,1.5,gold,0,-27);line("M10 -10L26 -26",1.4);});
        star(0,0,1.6);break;
      case "fire":
        line("M-37 3Q-37 44 9 32Q-28 29 -11 13M-31 9Q-29 23 -19 25",1.6,gold);
        c.rotate(.72);mirror(()=>{line("M0 -38Q9 -30 7 -3L18 13V23L6 16V21H0",2,dye,dye);
          line("M0 -22H6M0 -15H7M3 24L1 34M3 -9V8M10 8L15 15M10 13L15 20",1.6,ink);});break;
      case "swap_hand":
        repeat(2,()=>{line("M-33 -3A33 33 0 0 1 27 -19L34 -24 31 -5 14 -13 21 -16Q-7 -42 -33 -3Z",2,dye,dye);
          ring(10,1,ink,-12,0);star(-12,0,.9);});break;
      case "scan":
        mirror(()=>{line("M5 25V-10L12 -22 19 -10V25ZM5 -9H19M5 18H19M9 13V-4",2,ink,gold);
          line("M21 6L28 -7 35 6M23 15L28 6 33 15",2.4);});star(0,-28);break;
      case "crossbow":
        ring(35,3,ink);ring(31,1.5);
        repeat(6,()=>{ring(9,2,dye,0,-20,dye);ring(5,2,ink,0,-20);ring(1.6,1,gold,15,-26);});
        ring(8,2); ring(3,2,ink);break;
      case "qingfeng":
        c.rotate(.77);line("M0 -40L7 -19 3 -21V9L9 16V29H-9V16L-3 9V-21L-7 -19ZM0 -40V29",2,ink,dye);
        line("M-14 11H14M-10 19H10M-10 24H10M-15 -10H15",2,gold);ring(13,1.4,dye,0,-10);break;
      case "iceblade":
        c.rotate(.42);mirror(()=>line("M6 -34L13 -27V25L6 32ZM10 -20V18",2,ink,dye));
        for(let y=-15;y<=15;y+=6)line("M-16 "+y+"q16 8 32 0",2,gold);
        line("M0 -34L-3 -20H3L0 -6",2);break;
      case "bagua":
        repeat(8,()=>line("M-14 -33H14L6 -15H-6ZM-14 -33L6 -15",1.6,dye,dye));
        line("M-38 9L0 0 28 -27M0 0L34 -14M0 0L38 1",1.8,gold);star(0,0);break;
      case "renwang":
        mirror(()=>{line("M0 -34L30 -23 26 10 17 26 0 37V-34M0 -24L20 -16 17 9 0 26",3,ink,ink);
          for(const [x,y] of [[9,-26],[24,-18],[21,8],[12,23]])ring(2.3,1.6,gold,x,y,paper);
          line("M4 -14L14 -9 4 15Z",1.6,gold,dye);});break;
      case "horse_plus":
        mirror(()=>{line("M0 -9L36 -23 30 7 10 25 0 14ZM36 -23L16 7 0 14M30 7L16 7 10 25",2,ink,dye);
          line("M7 -5L24 -13 14 1 6 5ZM4 19L7 29",1.6,gold);});break;
      case "horse_minus":
        mirror(()=>{line("M0 -36L10 -11 35 16 13 9 9 18H0ZM6 -14L13 9M17 0L30 21",2,dye,dye);
          line("M3 22L5 36 9 22ZM15 15L19 28",2,gold,gold);});break;
    }
    c.restore();
  }
  function drawCardFrameAccent(c,r,card,hl,time=0) {
    const kind = (card?.def || card)?.kind;
    if (kind !== "TRICK" && kind !== "EQUIP") return;
    c.save(); c.globalAlpha *= hl ? .9+.1*Math.sin(time*4) : .72;
    for(const a of [-1,1]) for(const b of [-1,1]){
      c.save(); c.translate(r.x+(a<0?r.w:0),r.y+(b<0?r.h:0));
      const k=Math.min(1.25,r.w/84,r.h/118); c.scale(a*k,b*k);
      c.strokeStyle=gold; c.lineWidth=1;
      if(kind==="TRICK"){
        c.stroke(new Path2D("M4 18V9L9 4H21M9 5L10 8 13 9 10 10 9 13 8 10 5 9 8 8Z"));
      }else{
        c.stroke(new Path2D("M4 17V8L8 4H24M6 16V10"));
        for(const x of [10,17]){
          c.fillStyle=ink;c.beginPath();c.arc(x,7,2,0,Math.PI*2);c.fill();c.stroke();
          c.fillStyle=paper;c.fillRect(x-1,6,1,1);
        }
      }
      c.restore();
    }
    c.restore();
  }
  return {drawCardEmblem,drawCardFrameAccent};
})();
