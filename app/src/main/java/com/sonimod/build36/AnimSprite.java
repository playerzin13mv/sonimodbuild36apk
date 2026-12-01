package com.sonimod.build36;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Sprite animado por atlas Sparrow (equivalente enxuto do FlxSprite + animation). */
public final class AnimSprite {
    public static final class Anim {
        public String name;
        public List<Atlas.Frame> frames = new ArrayList<>();
        public float fps = 24;
        public boolean loop;
        public float ox, oy;
    }

    public final Atlas atlas;
    private final Map<String, Anim> anims = new HashMap<>();
    public Anim cur;
    public boolean finished = true;
    private float time;
    private final Rect src = new Rect();
    private final RectF dst = new RectF();

    public AnimSprite(Atlas atlas) { this.atlas = atlas; }

    public boolean has(String name) { return anims.containsKey(name); }
    public Anim get(String name) { return anims.get(name); }

    /** indices: numeros de sufixo (prefix + %04d), como o addByIndices do Flixel. */
    public void add(String name, String prefix, int[] indices, float fps, boolean loop, float ox, float oy) {
        Anim a = new Anim();
        a.name = name; a.fps = fps <= 0 ? 24 : fps; a.loop = loop; a.ox = ox; a.oy = oy;
        if (indices != null && indices.length > 0) {
            List<Atlas.Frame> all = null;
            for (int idx : indices) {
                Atlas.Frame f = atlas.get(prefix + String.format("%04d", idx));
                if (f == null) {
                    if (all == null) all = atlas.withPrefix(prefix);
                    if (idx >= 0 && idx < all.size()) f = all.get(idx);
                }
                if (f != null) a.frames.add(f);
            }
        } else {
            a.frames = atlas.withPrefix(prefix);
        }
        if (!a.frames.isEmpty()) anims.put(name, a);
    }

    public void play(String name, boolean force) {
        Anim a = anims.get(name);
        if (a == null) return;
        if (!force && a == cur && (!finished || a.loop)) return;
        cur = a; time = 0; finished = false;
    }

    public void update(float dt) {
        if (cur == null || finished) return;
        time += dt;
        float total = cur.frames.size() / cur.fps;
        if (time >= total) {
            if (cur.loop) time %= total; else { time = total - 0.0001f; finished = true; }
        }
    }

    public Atlas.Frame frame() {
        if (cur == null) return atlas.frames.isEmpty() ? null : atlas.frames.get(0);
        int i = Math.min(cur.frames.size() - 1, (int) (time * cur.fps));
        return cur.frames.get(Math.max(0, i));
    }

    public float boxW() { Atlas.Frame f = frame(); return f == null ? 0 : f.boxW(); }
    public float boxH() { Atlas.Frame f = frame(); return f == null ? 0 : f.boxH(); }

    /** Desenha com (x,y) = canto superior esquerdo da caixa do frame, em unidades do mod. */
    public void draw(Canvas c, float x, float y, float scale, boolean flipX, Paint p) {
        Atlas.Frame f = frame();
        if (f == null) return;
        float k = atlas.img.k;
        float ox = cur == null ? 0 : cur.ox, oy = cur == null ? 0 : cur.oy;
        float bx = x - ox, by = y - oy;
        float cx = bx + f.boxW() / 2f, cy = by + f.boxH() / 2f;
        src.set(Math.round(f.x * k), Math.round(f.y * k), Math.round((f.x + f.w) * k), Math.round((f.y + f.h) * k));
        float dx = f.offX();
        dst.set(bx + dx, by + f.offY(), bx + dx + f.w, by + f.offY() + f.h);
        c.save();
        if (scale != 1f || flipX) c.scale(flipX ? -scale : scale, scale, cx, cy);
        c.drawBitmap(atlas.img.bmp, src, dst, p);
        c.restore();
    }
}
