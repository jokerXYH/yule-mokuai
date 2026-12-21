package com.yulemokuai.game;

import android.os.Bundle;
import android.view.WindowManager;
import androidx.appcompat.app.AppCompatActivity;

/**
 * 《植灵庭院 · 奇植合演》横屏全屏沉浸式宿主 Activity（零 WebView 纯原生硬件加速 Canvas）。
 */
public class GardenActivity extends AppCompatActivity {
    private GamePrefs prefs;
    private GameAudio audio;
    private GameHaptics haptics;
    private GardenView gameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = new GamePrefs(this);
        audio = new GameAudio(this, prefs);
        haptics = new GameHaptics(this, prefs);
        gameView = new GardenView(this, prefs, audio, haptics, this::finish);
        setContentView(gameView);
        UiUtil.enableImmersive(this, true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiUtil.enableImmersive(this, true);
        if (gameView != null) gameView.resume();
    }

    @Override
    protected void onPause() {
        if (gameView != null) gameView.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (gameView != null) gameView.release();
        if (audio != null) audio.release();
        super.onDestroy();
    }
}
