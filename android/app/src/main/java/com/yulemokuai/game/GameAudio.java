package com.yulemokuai.game;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;

/**
 * 原生低延迟音效引擎（SoundPool），支持连击五声音阶升调。
 */
public final class GameAudio {
    private static final float[] PENTATONIC = {
        1.000f, 1.122f, 1.260f, 1.498f, 1.682f, 2.000f, 2.245f, 2.520f
    };

    private final GamePrefs prefs;
    private final SoundPool pool;
    private final int sSelect, sInvalid, sPop, sRocket, sBomb, sOrb, sLand, sTileOk;
    private final int sCard, sSlash, sDodge, sStamp, sHeal, sHurt, sWin, sLaser, sShield;
    private final int sGShoot, sGSplat, sGPlastic, sGMetal, sGIce, sGChomp, sGSun, sGHybrid, sGPaper, sGMower;

    public GameAudio(Context ctx, GamePrefs prefs) {
        this.prefs = prefs;
        AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();
        pool = new SoundPool.Builder()
            .setMaxStreams(12)
            .setAudioAttributes(attrs)
            .build();

        sSelect = pool.load(ctx, R.raw.sfx_select, 1);
        sInvalid = pool.load(ctx, R.raw.sfx_invalid, 1);
        sPop = pool.load(ctx, R.raw.sfx_pop, 1);
        sRocket = pool.load(ctx, R.raw.sfx_rocket, 1);
        sBomb = pool.load(ctx, R.raw.sfx_bomb, 1);
        sOrb = pool.load(ctx, R.raw.sfx_orb, 1);
        sLand = pool.load(ctx, R.raw.sfx_land, 1);
        sTileOk = pool.load(ctx, R.raw.sfx_tile_ok, 1);
        sCard = pool.load(ctx, R.raw.sfx_card, 1);
        sSlash = pool.load(ctx, R.raw.sfx_slash, 1);
        sDodge = pool.load(ctx, R.raw.sfx_dodge, 1);
        sStamp = pool.load(ctx, R.raw.sfx_stamp, 1);
        sHeal = pool.load(ctx, R.raw.sfx_heal, 1);
        sHurt = pool.load(ctx, R.raw.sfx_hurt, 1);
        sWin = pool.load(ctx, R.raw.sfx_win, 1);
        sLaser = pool.load(ctx, R.raw.sfx_laser, 1);
        sShield = pool.load(ctx, R.raw.sfx_shield, 1);
        sGShoot = pool.load(ctx, R.raw.sfx_g_shoot, 1);
        sGSplat = pool.load(ctx, R.raw.sfx_g_splat, 1);
        sGPlastic = pool.load(ctx, R.raw.sfx_g_plastic, 1);
        sGMetal = pool.load(ctx, R.raw.sfx_g_metal, 1);
        sGIce = pool.load(ctx, R.raw.sfx_g_ice, 1);
        sGChomp = pool.load(ctx, R.raw.sfx_g_chomp, 1);
        sGSun = pool.load(ctx, R.raw.sfx_g_sun, 1);
        sGHybrid = pool.load(ctx, R.raw.sfx_g_hybrid, 1);
        sGPaper = pool.load(ctx, R.raw.sfx_g_paper, 1);
        sGMower = pool.load(ctx, R.raw.sfx_g_mower, 1);
    }

    private void play(int id, float vol, float rate) {
        if (!prefs.isSoundOn() || id == 0) return;
        pool.play(id, vol, vol, 1, 0, Math.max(0.5f, Math.min(2.6f, rate)));
    }

    public void select() { play(sSelect, 0.72f, 1.0f); }
    public void invalid() { play(sInvalid, 0.75f, 1.0f); }
    public void popCombo(int combo) {
        int idx = Math.max(0, Math.min(PENTATONIC.length - 1, combo));
        play(sPop, 0.85f, PENTATONIC[idx]);
    }
    public void rocket() { play(sRocket, 0.90f, 1.0f); }
    public void bomb() { play(sBomb, 0.95f, 0.96f); }
    public void orb() { play(sOrb, 0.90f, 1.0f); }
    public void land() { play(sLand, 0.30f, 0.94f + (float) (Math.random() * 0.14)); }
    public void tileOk(int streak) {
        int idx = Math.max(0, Math.min(PENTATONIC.length - 1, streak % 8));
        play(sTileOk, 0.82f, PENTATONIC[idx] * 0.9f);
    }
    public void card() { play(sCard, 0.78f, 0.95f + (float) (Math.random() * 0.12)); }
    public void slash() { play(sSlash, 0.92f, 1.0f); }
    public void dodge() { play(sDodge, 0.86f, 1.0f); }
    public void stamp() { play(sStamp, 0.95f, 0.96f); }
    public void heal() { play(sHeal, 0.86f, 1.0f); }
    public void hurt() { play(sHurt, 0.92f, 1.0f); }
    public void win() { play(sWin, 0.90f, 1.0f); }
    public void laser() { play(sLaser, 0.88f, 0.96f + (float) (Math.random() * 0.1)); }
    public void shield() { play(sShield, 0.86f, 1.0f); }
    public void gShoot() { play(sGShoot, 0.65f, 0.94f + (float) (Math.random() * 0.12)); }
    public void gSplat() { play(sGSplat, 0.68f, 0.92f + (float) (Math.random() * 0.16)); }
    public void gPlastic() { play(sGPlastic, 0.75f, 0.93f + (float) (Math.random() * 0.14)); }
    public void gMetal() { play(sGMetal, 0.80f, 0.92f + (float) (Math.random() * 0.16)); }
    public void gIce() { play(sGIce, 0.74f, 0.94f + (float) (Math.random() * 0.12)); }
    public void gChomp() { play(sGChomp, 0.58f, 0.90f + (float) (Math.random() * 0.20)); }
    public void gSun() { play(sGSun, 0.78f, 0.96f + (float) (Math.random() * 0.08)); }
    public void gHybrid() { play(sGHybrid, 0.90f, 1.0f); }
    public void gPaper() { play(sGPaper, 0.86f, 0.96f + (float) (Math.random() * 0.08)); }
    public void gMower() { play(sGMower, 0.88f, 1.0f); }

    public void release() {
        pool.release();
    }
}
