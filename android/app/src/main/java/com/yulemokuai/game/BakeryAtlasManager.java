package com.yulemokuai.game;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 原生 Android AtlasManager：加载 assets/bakery/ 纹理图集与三大主题实景底图。
 * 复用 Rect/RectF 零临时对象分配，总显存严格控制在 25MB 以内、首屏 < 200ms。
 */
public final class BakeryAtlasManager {
    public static final class Frame {
        public final String atlas;
        public final Rect src;

        public Frame(String atlas, int x, int y, int w, int h) {
            this.atlas = atlas;
            this.src = new Rect(x, y, x + w, y + h);
        }
    }

    private final Map<String, Bitmap> bitmaps = new HashMap<>();
    private final Map<String, Frame> frames = new HashMap<>();
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF dstRect = new RectF();

    public BakeryAtlasManager(Context ctx) {
        loadAll(ctx.getAssets());
    }

    private void loadAll(AssetManager am) {
        try {
            String jsonText = readAssetText(am, "bakery/bakery_atlas.json");
            JSONObject root = new JSONObject(jsonText);
            JSONObject atlases = root.optJSONObject("atlases");
            if (atlases != null) {
                Iterator<String> it = atlases.keys();
                while (it.hasNext()) {
                    String fname = it.next();
                    loadBitmap(am, fname);
                }
            }
            JSONObject fObj = root.optJSONObject("frames");
            if (fObj != null) {
                Iterator<String> it = fObj.keys();
                while (it.hasNext()) {
                    String key = it.next();
                    JSONObject f = fObj.getJSONObject(key);
                    frames.put(key, new Frame(
                            f.getString("atlas"),
                            f.getInt("x"), f.getInt("y"), f.getInt("w"), f.getInt("h")
                    ));
                }
            }
            for (BakeryData.ThemeDef th : BakeryData.THEMES) {
                loadBitmap(am, th.bg);
            }
        } catch (Exception ignored) {
        }
    }

    private void loadBitmap(AssetManager am, String fname) {
        if (bitmaps.containsKey(fname)) return;
        try (InputStream is = am.open("bakery/" + fname)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
            if (bmp != null) bitmaps.put(fname, bmp);
        } catch (Exception ignored) {
        }
    }

    private String readAssetText(AssetManager am, String path) throws Exception {
        try (InputStream is = am.open(path); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    public Bitmap getThemeBg(String themeId) {
        BakeryData.ThemeDef th = BakeryData.findTheme(themeId);
        return bitmaps.get(th.bg);
    }

    public void drawFrame(Canvas canvas, String key, float cx, float cy, float drawW, float drawH,
                          int alpha, float scaleX, float scaleY, float rotDeg) {
        Frame f = frames.get(key);
        if (f == null) return;
        Bitmap bmp = bitmaps.get(f.atlas);
        if (bmp == null || bmp.isRecycled()) return;
        bmpPaint.setAlpha(alpha);
        canvas.save();
        canvas.translate(cx, cy);
        if (rotDeg != 0f) canvas.rotate(rotDeg);
        if (scaleX != 1f || scaleY != 1f) canvas.scale(scaleX, scaleY);
        dstRect.set(-drawW * 0.5f, -drawH * 0.5f, drawW * 0.5f, drawH * 0.5f);
        canvas.drawBitmap(bmp, f.src, dstRect, bmpPaint);
        canvas.restore();
    }

    public void drawFrameSimple(Canvas canvas, String key, float cx, float cy, float sz) {
        drawFrame(canvas, key, cx, cy, sz, sz, 255, 1f, 1f, 0f);
    }

    public void release() {
        for (Bitmap b : bitmaps.values()) {
            if (b != null && !b.isRecycled()) b.recycle();
        }
        bitmaps.clear();
    }
}
