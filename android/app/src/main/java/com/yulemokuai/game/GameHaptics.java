package com.yulemokuai.game;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/**
 * 原生触觉震动引擎，配合不同强度事件给出细腻手感。
 */
public final class GameHaptics {
    private final GamePrefs prefs;
    private final Vibrator vibrator;

    @SuppressWarnings("deprecation")
    public GameHaptics(Context ctx, GamePrefs prefs) {
        this.prefs = prefs;
        Vibrator v;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            v = vm != null ? vm.getDefaultVibrator() : null;
        } else {
            v = (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
        }
        this.vibrator = (v != null && v.hasVibrator()) ? v : null;
    }

    @SuppressWarnings("deprecation")
    private void buzz(long ms, int amp) {
        if (!prefs.isHapticOn() || vibrator == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, Math.max(1, Math.min(255, amp))));
            } else {
                vibrator.vibrate(ms);
            }
        } catch (Throwable ignored) {}
    }

    public void tap() { buzz(10, 85); }
    public void pop() { buzz(16, 120); }
    public void heavy() { buzz(34, 210); }
    public void stamp() { buzz(42, 240); }
    public void hurt() { buzz(55, 255); }
    public void invalid() { buzz(24, 150); }
}
