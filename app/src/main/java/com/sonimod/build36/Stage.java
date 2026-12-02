package com.sonimod.build36;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Stage em JSON do Psych (stages/*.json). */
public final class Stage {
    public static final class Obj {
        String type, image;
        float x, y, sx = 1, sy = 1, scrollX = 1, scrollY = 1, alpha = 1, angle;
        boolean flipX, flipY;
        int color = Color.WHITE;
        Assets.Img img;
        PorterDuffColorFilter cf;   // em cache (antes criava um novo todo frame)
    }

    public final String name;
    public float[] bf = {770, 100}, gf = {400, 130}, dad = {100, 100};
    public float[] camBF = {0, 0}, camGF = {0, 0}, camDad = {0, 0};
    public float zoom = 0.9f, camSpeed = 1;
    public boolean hideGf;
    public final List<Obj> objs = new ArrayList<>();
    private final Assets assets;
    private final Paint paint = new Paint(Game.OPT ? Paint.FILTER_BITMAP_FLAG : (Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
    private final Rect src = new Rect();
    private final RectF dst = new RectF();

    public Stage(Assets assets, String name) {
        this.assets = assets;
        this.name = name;
        JSONObject j = assets.json("stages/" + name + ".json");
        if (j == null) return;
        bf = arr(j, "boyfriend", bf); gf = arr(j, "girlfriend", gf); dad = arr(j, "opponent", dad);
        camBF = arr(j, "camera_boyfriend", camBF); camGF = arr(j, "camera_girlfriend", camGF);
        camDad = arr(j, "camera_opponent", camDad);
        zoom = (float) j.optDouble("defaultZoom", zoom);
        camSpeed = (float) j.optDouble("camera_speed", 1);
        hideGf = j.optBoolean("hide_girlfriend", false);
        JSONArray os = j.optJSONArray("objects");
        if (os == null) return;
        for (int i = 0; i < os.length(); i++) {
            JSONObject o = os.optJSONObject(i);
            if (o == null) continue;
            Obj ob = new Obj();
            ob.type = o.optString("type", "sprite");
            ob.image = o.optString("image", "");
            ob.x = (float) o.optDouble("x", 0); ob.y = (float) o.optDouble("y", 0);
            JSONArray sc = o.optJSONArray("scale");
            if (sc != null) { ob.sx = (float) sc.optDouble(0, 1); ob.sy = (float) sc.optDouble(1, 1); }
            JSONArray sf = o.optJSONArray("scroll");
            if (sf != null) { ob.scrollX = (float) sf.optDouble(0, 1); ob.scrollY = (float) sf.optDouble(1, 1); }
            ob.alpha = (float) o.optDouble("alpha", 1);
            ob.angle = (float) o.optDouble("angle", 0);
            ob.flipX = o.optBoolean("flipX"); ob.flipY = o.optBoolean("flipY");
            try { ob.color = 0xFF000000 | Integer.parseInt(o.optString("color", "FFFFFF"), 16); } catch (Exception ignored) { }
            if (ob.type.equals("sprite") && !ob.image.isEmpty()) ob.img = assets.image(ob.image);
            objs.add(ob);
        }
    }

    private static float[] arr(JSONObject j, String k, float[] def) {
        JSONArray a = j.optJSONArray(k);
        return a == null || a.length() < 2 ? def : new float[]{(float) a.optDouble(0), (float) a.optDouble(1)};
    }

    public void warm() {
        for (Obj o : objs) if (o.img != null) o.img.warm();
    }

    public void release() {
        for (Obj o : objs) if (o.img != null && !o.image.isEmpty()) { assets.release(o.image); o.img = null; }
    }

    /** Camada de caractere pedida pelo stage (gf/dad/boyfriend). */
    public interface CharDrawer { void draw(String slot, float scrollX, float scrollY); }

    public void draw(Canvas c, float camX, float camY, CharDrawer chars) {
        for (Obj o : objs) {
            if (!o.type.equals("sprite")) {
                chars.draw(o.type, camX, camY);
                continue;
            }
            if (o.img == null || o.alpha <= 0) continue;
            float w = o.img.w(), h = o.img.h();
            c.save();
            c.translate(-camX * o.scrollX, -camY * o.scrollY);
            c.translate(o.x + w / 2, o.y + h / 2);
            if (o.angle != 0) c.rotate(o.angle);
            c.scale(o.sx * (o.flipX ? -1 : 1), o.sy * (o.flipY ? -1 : 1));
            src.set(0, 0, o.img.bmp.getWidth(), o.img.bmp.getHeight());
            dst.set(-w / 2, -h / 2, w / 2, h / 2);
            paint.setAlpha((int) (255 * Math.min(1f, o.alpha)));
            if (o.color == Color.WHITE) paint.setColorFilter(null);
            else {
                if (o.cf == null) o.cf = new PorterDuffColorFilter(o.color, PorterDuff.Mode.MULTIPLY);
                paint.setColorFilter(o.cf);
            }
            c.drawBitmap(o.img.bmp, src, dst, paint);
            c.restore();
        }
        paint.setColorFilter(null);
    }
}
