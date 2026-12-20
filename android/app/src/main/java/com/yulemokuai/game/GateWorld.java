package com.yulemokuai.game;

final class GateWorld {
    static final int BOSS = 86000;
    static final float PORT = 5.6f;
    static final int[] LIMIT = {10,8,6,5};
    static final int[] DAMAGE = {10,28,75,240};
    static final int[] HP = {75,110,255,335,810,1060,2520};
    static final int[] COLOR = {0xff991a,0x15baff,0xff502a,0xad51ff};
    int tier, damage;
    int shots, pushes, contacts;
    float aim, portX, portWidth, armor, recoil, notice;
    final float[] sight = new float[3], muzzle = new float[3];
    float upgrade;
    static final class Entity {
        float x, z, flash, spread, start, speed, spawn, last;
        int mask, rank, hit;
        boolean heavy;
        final int[] hits = new int[10];
        int hp, max;
    }
    final Entity[] enemies = new Entity[141], bullets = new Entity[12], sparks = new Entity[30];
    final float[][] streaks = new float[120][7];
    int streakCount;
    final float[] origin = new float[3];
    final float[][] labels = new float[48][3];
    final int[] kind = new int[48], amount = new int[48];
    int count, power, life, state, gate, score, kills;
    float time, timer, hurt, kick, elapsed;
    private int bulletIndex, sparkIndex;
    private float target;

    GateWorld() {
        for (int i = 0; i < enemies.length; i++) enemies[i] = new Entity();
        for (int i = 0; i < bullets.length; i++) bullets[i] = new Entity();
        for (int i = 0; i < sparks.length; i++) sparks[i] = new Entity();
        reset();
    }

    private void reset() {
        tier = state = gate = score = kills = contacts = shots = pushes = 0;
        power = 1; life = 3; damage = DAMAGE[0];
        timer = time = elapsed = hurt = kick = upgrade = armor = recoil = notice = 0;
        aim = target = portX = -1.65f;
        portWidth = 1.48f;
        for (Entity b : bullets) b.hp = 0;
        for (Entity b : sparks) b.hp = 0;
        for (int i=0;i<enemies.length;i++) {
            Entity e = enemies[i];
            int wave = i/20, row = (i/5)%4;
            boolean boss = i == 140;
            e.start = boss ? 0 : (i%5-2)*1.41f;
            e.spawn = boss ? 42 : wave*6 + row*1.38f;
            e.z = boss ? 25 : 19 + row*1.1f;
            e.speed = boss ? 1.64f : 2.24f + wave*.23f + (i%7==0 ? .84f : 0);
            e.hp = e.max = boss ? BOSS : HP[wave]*(i%9==0 ? 2 : 1);
            e.flash = e.last = 0;
            e.x = e.start;
        }
    }

    synchronized void touch(float relative, boolean down) {
        if (down && state >= 2) reset();
        if (down && state == 0) state = 1;
        if (state == 1) target = Math.max(-3.5f,Math.min(3.5f,relative*8.2f));
    }

    private void burst(float px, float pz) {
        for (int i = 0; i < 9; i++) {
            Entity b = sparks[sparkIndex++ % sparks.length];
            b.x = px; b.z = pz; b.flash = 0; b.hp = i + 1;
        }
    }

    private float lane(Entity b, int i) {
        if (b.z < PORT) return b.x*b.z/PORT;
        float fan = b.hp == 1 ? 0 : (2f*i/(b.hp-1)-1)*2.96f;
        return b.x + (b.spread+fan-b.x)*Math.min(1,(b.z-PORT)/5);
    }

    private void fire() {
        Entity b = bullets[bulletIndex++ % bullets.length];
        b.x = aim; b.z = .45f; b.hp = b.mask = 1;
        b.rank = tier; b.hit = damage; b.flash = b.spread = 0;
        b.heavy = ++shots % 8 == 0 && tier >= 2;
        b.hits[0] = 1;
        kick = .08f;
    }

    private void split(Entity b) {
        float offset = b.x-portX;
        boolean good = Math.abs(offset) <= portWidth;
        b.hp = good ? LIMIT[b.rank] : 1;
        b.mask = (1<<b.hp)-1;
        b.spread = good ? offset*.64f : b.x;
        b.flash = good ? 1 : -1;
        b.heavy = b.heavy && good;
        if (b.heavy) b.hit *= 2;
        for (int j=0;j<b.hp;j++) b.hits[j] = b.rank >= 2 && good ? 2 : 1;
        power = b.hp;
    }

    private void update(float dt) {
        if (state != 1) return;
        time += dt;
        hurt -= dt; notice -= dt; upgrade -= dt; kick -= dt;
        armor -= dt; recoil -= dt;
        gate = Math.min(7,(int)(time/6));
        int next = Math.min(3,gate/2);
        if (tier != next) { tier = next; damage = DAMAGE[tier]; upgrade = 1.35f; }
        portX = 2.16f*(float)Math.sin(time*(.82f+.007f*time)-.87f);
        portWidth = 1.42f - .16f*tier;
        aim += Math.max(-dt*14, Math.min(dt*14,target-aim));
        timer -= dt;
        if (timer <= 0) { timer += .13f; fire(); }
        for (Entity b : bullets) {
            if (b.hp == 0) continue;
            float prev = b.z;
            b.z += dt*29;
            if (b.z > 29) { b.hp = 0; continue; }
            if (prev < PORT && b.z >= PORT) split(b);
            for (Entity e : enemies) {
                if (e.hp <= 0 || e.spawn > time || e.z < prev-dt*e.speed || e.z > b.z) continue;
                boolean boss = e.max == BOSS;
                for (int j=0;j<b.hp;j++) {
                    if ((b.mask & (1<<j)) == 0) continue;
                    float dx = Math.abs(e.x-lane(b,j));
                    if (dx > (boss ? 2.27f : .62f)) continue;
                    if (boss || --b.hits[j] == 0) b.mask &= ~(1<<j);
                    e.hp -= b.hit; e.flash = .063f;
                    if (boss && b.heavy && dx < 1.15f && armor <= 0 && recoil <= 0) {
                        e.last = pushes == 0 ? 2.4f : pushes == 1 ? 1.44f : .72f;
                        recoil = .3f; notice = .6f; b.heavy = false;
                        if (++pushes == 3) { armor = 2.8f; pushes = 0; }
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
        for (Entity e : enemies) {
            if (e.hp <= 0 || time < e.spawn) continue;
            e.flash -= dt;
            boolean boss = e.max == BOSS;
            if (boss && recoil > 0) e.z += dt*e.last/.3f;
            else e.z -= dt*e.speed*(boss && armor > 1.65f ? 2.1f : 1);
            float sway = boss ? 1.05f : .23f;
            e.x = (e.start+sway*(float)Math.sin(time*2.4f+e.start))*Math.min(1,Math.max(0,(e.z-.65f)/7));
            if (e.z > (boss ? 1.9f : .62f)) continue;
            contacts++;
            if (boss) { e.z = 10; armor = 1.2f; }
            else e.hp = 0;
            if (hurt <= 0 || boss) {
                life--; hurt = .65f; burst(0,.4f);
                if (life <= 0) { state = 3; return; }
            }
        }
        for (Entity b : sparks) if (b.hp > 0 && (b.flash += dt) > .44f) b.hp = 0;
    }

    private void label(GateRenderer r, int k, int value, float px, float y, float z) {
        kind[count] = k; amount[count] = value;
        project(r,px,y,z,labels[count++]);
    }

    private void project(GateRenderer r, float px, float y, float z, float[] point) {
        r.project(px,y,z,point);
        point[0] /= r.width; point[1] /= r.height; point[2] /= r.height;
    }

    synchronized void frame(GateRenderer r, float dt) {
        elapsed += dt;
        while (elapsed >= 1f/120) { update(1f/120); elapsed -= 1f/120; }
        count = streakCount = 0;
        for (int j=-1;j<=6;j++) r.draw(8,0,0,-j*10,1,1,1,0,0,-1);
        for (int j=0;j<=3;j++) r.draw(12+j%3,0,0,-j*20,1,1,1,0,0,-1);
        for (Entity e : enemies) {
            if (e.hp <= 0 || time < e.spawn) continue;
            boolean boss = e.max == BOSS;
            float z = -e.z;
            float scale = boss ? 1 : e.max > HP[(int)(e.spawn/6)] ? .8f : .68f;
            float step = (float)Math.sin((time-e.spawn)*(boss ? 6 : 12)+e.start);
            float w = boss ? 4 : 1.12f;
            r.draw(7,e.x,.03f,z,w,.015f,w*.55f,0,0,0x7791ab);
            int tint = e.flash > .04f ? 0xffdc83 : boss && armor > 0 ? 0xe53243 : -1;
            r.draw(boss ? 5 : z < -15 ? 15 : 4,e.x,.17f+.09f*Math.abs(step),z,scale,scale,scale,
                    boss && recoil > 0 ? -.18f : 0,step*.085f,tint);
            if (boss) label(r,2,e.hp,e.x,2.6f,z);
            else {
                for (int s=-1;s<=1;s+=2)
                    r.draw(6,e.x+s*.22f,.14f+Math.max(0,step*s)*.17f,z+.2f*step*s,.28f,.32f,.43f,step*.33f,0,0x313855);
                label(r,1,100*e.hp/e.max,e.x,scale*1.7f+.42f,z);
            }
        }
        r.draw(9,portX,0,-PORT,portWidth/1.74f,.64f,1,0,0,-1);
        label(r,0,LIMIT[tier],portX,1.78f,-PORT);
        project(r,aim,.72f,-PORT,sight);
        project(r,0,.73f,-.48f,muzzle);
        for (Entity b : bullets) {
            for (int i=0;i<b.hp;i++) {
                if ((b.mask & (1<<i)) == 0) continue;
                float[] pt = streaks[streakCount++];
                project(r,lane(b,i),.73f,-b.z,pt);
                pt[5] = b.rank; pt[6] = b.heavy ? 1 : 0;
                if (b.flash > 0 && b.z < PORT+5) {
                    project(r,b.x,.73f,-PORT,origin);
                    pt[3] = origin[0]; pt[4] = origin[1];
                } else pt[4] = 0;
            }
        }
        for (Entity b : sparks) if (b.hp > 0) {
            float a = b.hp*2.4f, t = b.flash;
            r.draw(6,b.x+(float)Math.sin(a)*t*4,.65f+t*(7-16*t),-b.z+(float)Math.cos(a)*t*4,.16f,.18f,.16f,a+t*7,t*12,b.hp%2==0 ? 0xffae20 : 0x23e9df);
        }
        float x = 0;
        float bob = .018f*(float)Math.sin(time*4);
        float yaw = -(float)Math.atan(aim/PORT);
        int tint = hurt > .46f ? 0xff8877 : -1;
        r.draw(7,x,.035f,0,.95f,.02f,.58f,0,0,0x6987a6);
        r.draw(0,x,bob,0,.63f,.63f,.63f,0,yaw,tint);
        r.draw(1,x,.5355f+bob,0,.63f,.63f,.63f,0,yaw,tint);
        r.draw(2,x,.5355f+bob,0,.63f,.63f,.63f,0,yaw,tint);
        r.draw(3,x,bob,0,.63f,.63f,.63f,Math.max(0,kick),yaw,tier == 0 ? -1 : COLOR[tier]);
        if (tier >= 1) r.draw(3,x-.46f,bob,0,.63f,.63f,.63f,Math.max(0,kick),yaw,COLOR[tier]);
        if (tier >= 2) {
            for (int side=-1;side<=1;side+=2) {
                r.draw(6,x+side*.44f,bob+.85f,-.16f,.27f,.28f,.85f,0,yaw,0x20334a);
                r.draw(6,x+side*.44f,bob+.99f,-.16f,.19f,.044f,.62f,0,yaw,COLOR[tier]);
            }
        }
        if (tier == 3) r.draw(7,x,bob+1.08f,-.53f,.42f,.83f,.42f,1.57f,yaw,COLOR[tier]);
    }
}
