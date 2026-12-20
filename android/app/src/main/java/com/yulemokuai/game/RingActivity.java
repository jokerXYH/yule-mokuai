package com.yulemokuai.game;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;

public class RingActivity extends AppCompatActivity {
    private GamePrefs prefs;
    private GameAudio audio;
    private GameHaptics haptics;
    private RingView gameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new GamePrefs(this);
        audio = new GameAudio(this, prefs);
        haptics = new GameHaptics(this, prefs);
        gameView = new RingView(this, prefs, audio, haptics, this::finish);
        setContentView(gameView);
        UiUtil.enableImmersive(this, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        UiUtil.enableImmersive(this, false);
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
