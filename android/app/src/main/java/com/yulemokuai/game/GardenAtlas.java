package com.yulemokuai.game;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;

import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 《植灵庭院》原生硬件加速图集管理器：
 * 精确按 pivot 锚点绘制部件，并用 PorterDuff.Mode.SRC_ATOP 零 GC 实现逐部件冰霜蓝膜与精准白闪高亮。
 */
public final class GardenAtlas {
    public static final class Frame {
        public final int x, y, w, h;
        public final float px, py;
        public final Rect src;
        public Frame(int x, int y, int w, int h, float px, float py) {
            this.x = x; this.y = y; this.w = w; this.h = h;
            this.px = px; this.py = py;
            this.src = new Rect(x, y, x + w, y + h);
        }
    }

    private final Map<String, Frame> frames = new HashMap<>();
    private Bitmap sheet;
    private Bitmap lawn;
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint fxPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF dstTmp = new RectF();

    // 预分配 8 档冰霜与白闪 ColorFilter，彻底避免 60FPS 帧内对象分配！
    private final PorterDuffColorFilter[] frostFilters = new PorterDuffColorFilter[8];
    private final PorterDuffColorFilter[] flashFilters = new PorterDuffColorFilter[8];

    public GardenAtlas(Context ctx) {
        for (int i = 0; i < 8; i++) {
            float t = (i + 1) / 8f;
            frostFilters[i] = new PorterDuffColorFilter(Color.argb((int) (t * 115), 98, 206, 255), PorterDuff.Mode.SRC_ATOP);
            flashFilters[i] = new PorterDuffColorFilter(Color.argb((int) (t * 205), 255, 252, 238), PorterDuff.Mode.SRC_ATOP);
        }
        load(ctx);
    }

    private void load(Context ctx) {
        AssetManager am = ctx.getAssets();
        try (InputStream is = am.open("garden/garden_atlas.json")) {
            byte[] buf = new byte[is.available()];
            int off = 0, n;
            while (off < buf.length && (n = is.read(buf, off, buf.length - off)) > 0) off += n;
            JSONObject root = new JSONObject(new String(buf, 0, off, StandardCharsets.UTF_8));
            JSONObject fObj = root.getJSONObject("frames");
            Iterator<String> it = fObj.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONObject o = fObj.getJSONObject(k);
                frames.put(k, new Frame(
                    o.getInt("x"), o.getInt("y"), o.getInt("w"), o.getInt("h"),
                    (float) o.getDouble("px"), (float) o.getDouble("py")
                ));
            }
        } catch (Exception ignored) {
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        try (InputStream is = am.open("garden/garden_atlas.png")) {
            sheet = BitmapFactory.decodeStream(is, null, opts);
        } catch (Exception ignored) {
        }
        try (InputStream is = am.open("garden/garden_lawn.png")) {
            lawn = BitmapFactory.decodeStream(is, null, opts);
        } catch (Exception ignored) {
        }
    }

    public Bitmap getLawn() { return lawn; }
    public boolean isReady() { return sheet != null && !frames.isEmpty(); }

    public void drawPart(Canvas c, String name, float x, float y, float scale) {
        drawPart(c, name, x, y, scale, scale, 0f, 1f, 0f, 0f);
    }

    public void drawPart(Canvas c, String name, float x, float y, float scaleX, float scaleY,
                         float rotRad, float alpha, float frost, float flash) {
        if (sheet == null || name == null) return;
        Frame f = frames.get(name);
        if (f == null) return;

        float ox = -f.w * f.px;
        float oy = -f.h * f.py;
        dstTmp.set(ox, oy, ox + f.w, oy + f.h);

        c.save();
        c.translate(x, y);
        if (rotRad != 0f) c.rotate((float) Math.toDegrees(rotRad));
        if (scaleX != 1f || scaleY != 1f) c.scale(scaleX, scaleY);

        int a = Math.max(0, Math.min(255, (int) (alpha * 255f)));
        if (flash > 0.05f) {
            int idx = Math.max(0, Math.min(7, (int) (flash * 7.99f)));
            fxPaint.setAlpha(a);
            fxPaint.setColorFilter(flashFilters[idx]);
            c.drawBitmap(sheet, f.src, dstTmp, fxPaint);
        } else if (frost > 0.05f) {
            int idx = Math.max(0, Math.min(7, (int) (frost * 7.99f)));
            fxPaint.setAlpha(a);
            fxPaint.setColorFilter(frostFilters[idx]);
            c.drawBitmap(sheet, f.src, dstTmp, fxPaint);
        } else {
            bmpPaint.setAlpha(a);
            c.drawBitmap(sheet, f.src, dstTmp, bmpPaint);
        }
        c.restore();
    }

    public void recycle() {
        if (sheet != null && !sheet.isRecycled()) sheet.recycle();
        if (lawn != null && !lawn.isRecycled()) lawn.recycle();
        sheet = null;
        lawn = null;
    }
}
