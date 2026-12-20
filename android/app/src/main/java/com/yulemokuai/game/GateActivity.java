package com.yulemokuai.game;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;

/**
 * 跃门突击（兵团跃门）—— 原生 2.5D 竖屏人群倍增射门爽游。
 */
public final class GateActivity extends AppCompatActivity {
    private GamePrefs prefs;
    private GameAudio audio;
    private GameHaptics haptics;
    private GateView gateView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new GamePrefs(this);
        audio = new GameAudio(this, prefs);
        haptics = new GameHaptics(this, prefs);
        gateView = new GateView(this, prefs, audio, haptics, this::finish);
        setContentView(gateView);
        UiUtil.enableImmersive(this, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiUtil.enableImmersive(this, false);
        if (gateView != null) gateView.resume();
    }

    @Override
    protected void onPause() {
        if (gateView != null) gateView.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (gateView != null) gateView.pause();
        if (audio != null) audio.release();
        super.onDestroy();
    }
}
