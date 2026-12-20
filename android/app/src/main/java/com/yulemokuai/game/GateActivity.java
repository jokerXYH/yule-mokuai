package com.yulemokuai.game;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

public final class GateActivity extends Activity {
    private final GateWorld world = new GateWorld();
    private GLSurfaceView surface;
    private Hud hud;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        UiUtil.enableImmersive(this, true);
        FrameLayout root = new FrameLayout(this);
        surface = new GLSurfaceView(this);
        surface.setEGLContextClientVersion(2);
        surface.setPreserveEGLContextOnPause(true);
        surface.setRenderer(new GateRenderer(this, world));
        surface.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob) -> {
            int w = r-l, h = b-t;
            if (w <= 0 || h <= 0 || (or-ol == w && ob-ot == h)) return;
            float scale = Math.min(1f,Math.min(1600f/Math.max(w,h),900f/Math.min(w,h)));
            surface.getHolder().setFixedSize(Math.round(w*scale),Math.round(h*scale));
            surface.requestRender();
        });
        surface.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        hud = new Hud();
        root.addView(surface);
        root.addView(hud);
        setContentView(root);
    }

    @Override protected void onPause() {
        surface.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        surface.onResume();
        surface.requestRender();
        hud.invalidate();
    }

    private final class Hud extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String[] hearts = {"","♥","♥♥","♥♥♥"};
        private final String[] weapons = {"脉冲冲锋枪","双联卡宾枪","重型穿甲炮","等离子炮"};
        private final int[] rounds = {0xFFFA5612,0xFF0071EA,0xFFD62919,0xFF7925DE};
        private final int[] cores = {0xFFFFF783,0xFF7CFFFF,0xFFFFCA42,0xFFF7CCFF};
        private int lastScore = -1;
        private String scoreText;

        Hud() {
            super(GateActivity.this);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean down = e.getActionMasked() == MotionEvent.ACTION_DOWN;
            boolean wide = getWidth() > getHeight()*1.17f;
            float u = unit(wide), left = wide ? 22*u : getWidth()/2f-184*u;
            if (down && Math.abs(e.getX()-left-34*u)<36*u && e.getY()<80*u) {
                finish();
                return true;
            }
            if (down || e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                synchronized (world) {
                    float scale = world.sight[2]*getHeight();
                    if (scale > 0) world.touch((e.getX()-getWidth()/2f)/(8.2f*scale), down);
                }
                surface.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
                invalidate();
            }
            return true;
        }

        private float unit(boolean wide) {
            return wide ? Math.min(getWidth()/750f,getHeight()/402f) : Math.min(getWidth()/390f,getHeight()/580f);
        }

        private void text(Canvas c, String str, float x, float y, float size, int col) {
            p.setTextSize(size); p.setColor(col);
            c.drawText(str,x,y-(p.ascent()+p.descent())*.5f,p);
        }

        @Override protected void onDraw(Canvas c) {
            boolean wide = getWidth() > getHeight()*1.17f;
            float u = unit(wide), mid = getWidth()/2f;
            float left = wide ? 22*u : mid-184*u, right = wide ? getWidth()-22*u : mid+184*u;
            float top = wide ? 8*u : Math.max(12*u,getHeight()*.028f);
            boolean running, loading;
            synchronized (world) {
                running = world.state == 1;
                loading = world.count == 0 && world.state == 0;
                boolean locked = Math.abs(world.aim-world.portX)<world.portWidth;
                p.setStyle(Paint.Style.STROKE);
                p.setColor(locked ? 0xFF00FFF2 : 0xFFFF5555);
                p.setStrokeWidth(2.5f*u);
                float ax = world.sight[0]*getWidth(), ay = world.sight[1]*getHeight();
                float mx = world.muzzle[0]*getWidth(), my = world.muzzle[1]*getHeight();
                for (int i=0;i<14;i++) c.drawLine(mx+(ax-mx)*i/14,my+(ay-my)*i/14,mx+(ax-mx)*(i+.6f)/14,my+(ay-my)*(i+.6f)/14,p);
                c.drawCircle(ax,ay,10*u,p);
                if (world.hurt>.4f) {
                    p.setColor(0xFFFF3D58); p.setStrokeWidth(12*u);
                    c.drawRect(0,0,getWidth(),getHeight(),p);
                }
                p.setStyle(Paint.Style.FILL);
                p.setStrokeWidth(2*u);
                for (int i = 0; i < world.streakCount; i++) {
                    float[] v = world.streaks[i];
                    if (v[4] == 0) continue;
                    p.setColor(v[4]>0 ? 0xC4FFF594 : 0xCEEF244B);
                    c.drawLine(v[3]*getWidth(),Math.abs(v[4])*getHeight(),v[0]*getWidth(),v[1]*getHeight(),p);
                }
                for (int i = 0; i < world.streakCount; i++) {
                    float[] point = world.streaks[i];
                    float x = point[0]*getWidth(), y = point[1]*getHeight();
                    int rank = (int) point[5];
                    float b = Math.max(1.6f*u,Math.min(3.4f*u,point[2]*getHeight()*.09f))*(1+.21f*rank);
                    if (point[6]>0) b *= 1.35f;
                    p.setColor(point[6]>0 ? 0xFFFFAD00 : rounds[rank]);
                    c.drawRoundRect(x-b,y-2*b,x+b,y+2.6f*b,b,b,p);
                    p.setColor(point[6]>0 ? 0xFFFFFDE0 : cores[rank]);
                    c.drawRoundRect(x-.61f*b,y-1.7f*b,x+.61f*b,y+1.3f*b,b,b,p);
                }
                for (int i = 0; i < world.count; i++) {
                    float[] point = world.labels[i];
                    float x = point[0]*getWidth(), y = point[1]*getHeight(), k = point[2]*getHeight();
                    int v = world.amount[i];
                    if (world.kind[i] == 0) {
                        float size = Math.max(12*u,Math.min(18*u,world.portWidth*k*.46f));
                        p.setColor(locked ? 0xFF006E69 : 0xFF123353);
                        c.drawRoundRect(x-world.portWidth*k,y-size*.64f,x+world.portWidth*k,y+size*.64f,.36f*size,.36f*size,p);
                        text(c,"×"+v,x,y,size,-1);
                    } else {
                        if (world.kind[i] == 1) {
                            float bar = Math.max(12*u,k*1.05f), bh = Math.max(3*u,.12f*k);
                            p.setColor(0xFF4B172A);
                            c.drawRoundRect(x-bar/2,y,x+bar/2,y+bh,bh/3,bh/3,p);
                            p.setColor(v<35 ? 0xFFFFB849 : 0xFFFF5269);
                            c.drawRect(x-bar/2+u,y+u,x-bar/2+u+(bar-2*u)*v/100,y+bh-u,p);
                        } else {
                            float bw = (wide?188:288)*u, bx = wide?right-bw-2*u:mid-bw/2, by=top+(wide?87:69)*u;
                            p.setColor(0xFF321534);
                            c.drawRoundRect(bx,by,bx+bw,by+29*u,9*u,9*u,p);
                            p.setColor(world.armor>0?0xFFF0463D:0xFFBA285F);
                            c.drawRoundRect(bx+3*u,by+3*u,bx+3*u+(bw-6*u)*v/GateWorld.BOSS,by+26*u,7*u,7*u,p);
                            text(c,(world.armor>0?"霸体 ":"首领 ")+v+" / "+GateWorld.BOSS,bx+bw/2,by+14*u,13*u,-1);
                            if (world.recoil>0) text(c,"击退",x,y-22*u,18*u,0xFFFFF096);
                        }
                    }
                }
                if (world.score != lastScore) { lastScore = world.score; scoreText = "击破 " + world.kills; }
                int tier = world.tier;
                p.setColor(0xF5102946);
                c.drawRoundRect(left,top,left+(wide?211:368)*u,top+61*u,15*u,15*u,p);
                if (wide) c.drawRoundRect(right-178*u,top,right,top+61*u,15*u,15*u,p);
                text(c,"‹ 大厅",left+34*u,top+20*u,14*u,-1);
                text(c,"Lv."+(tier+1)+"  "+weapons[tier],left+128*u,top+20*u,15*u,cores[tier]);
                text(c,hearts[world.life],right-114*u,top+20*u,16*u,0xFFFF7985);
                text(c,scoreText,right-40*u,top+20*u,13*u,-1);
                text(c,"弹道 "+world.power+" / "+GateWorld.LIMIT[tier],left+52*u,top+43*u,13*u,0xFFB6ECFF);
                text(c,"单发 "+world.damage,left+151*u,top+43*u,13*u,0xFFFFE08C);
                text(c,world.gate==7?"首领战":"第 "+(world.gate+1)+" / 7 波",right-80*u,top+43*u,13*u,0xFFD5EAFA);
                p.setColor(0xFF40536C); c.drawRoundRect(left+12*u,top+55*u,left+197*u,top+58*u,3*u,3*u,p);
                p.setColor(0xFF52ECDB); c.drawRoundRect(left+12*u,top+55*u,left+(12+185*Math.min(1,world.time/42))*u,top+58*u,3*u,3*u,p);
                if (running) {
                    float cy = getHeight()*(wide?.85f:.899f), center=wide?right-100*u:mid;
                    String msg=world.hurt>0?"防线被突破  −1":world.upgrade>0?"升级 · "+weapons[tier]:world.armor>0?"首领霸体 · 暂时免疫击退":
                            world.notice>0?"重弹击退！":!locked?"脱靶 · 对准移动门":tier>=2?"金色重弹  "+(8-world.shots%8)+" 发后就绪":"已锁定 · 穿门分裂";
                    p.setColor(0xEA102946);
                    c.drawRoundRect(center-101*u,cy-18*u,center+101*u,cy+18*u,12*u,12*u,p);
                    text(c,msg,center,cy,14*u,world.hurt>0||world.armor>0||!locked?0xFFFF968D:0xFFFFED94);
                } else {
                    float cy=getHeight()*(wide?.76f:.897f), center=wide?getWidth()-135*u:mid, half=(wide?115:166)*u;
                    p.setColor(0xF50F2947);
                    c.drawRoundRect(center-half,cy-42*u,center+half,cy+42*u,22*u,22*u,p);
                    text(c,world.state==0?"跃门突击":world.state==2?"首领已击破":"突击失败",center,cy-15*u,21*u,0xFFFFDF63);
                    text(c,world.state==0?"拖动瞄准移动门 · 守住三条命":scoreText+" · 点按再来",center,cy+16*u,14*u,-1);
                }
            }
            if (running) postInvalidateOnAnimation();
            else if (loading) postInvalidateOnAnimation();
            else surface.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        }
    }
}
