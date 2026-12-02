package com.sonimod.build36;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import org.json.JSONArray;
import org.json.JSONObject;

/** Personagem (characters/*.json do Psych). Sem atlas -> placeholder desenhado por codigo. */
public final class Actor {
    private static final String[] SING = {"singLEFT", "singDOWN", "singUP", "singRIGHT"};

    public final String name;
    public final boolean isPlayer;
    public float x, y;
    public float posX, posY, camX, camY, scale = 1, singDuration = 4;
    public int barColor = Color.GRAY;
    public String icon = "face";
    public boolean flipX, specialAnim, danceIdle;
    public float holdTimer;
    private boolean danced;
    private AnimSprite spr;
    private final Paint paint = new Paint(Game.OPT ? Paint.FILTER_BITMAP_FLAG : (Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
    private final RectF phRect = new RectF();
    // placeholder
    private String curName = "idle";
    private float phTimer;

    public Actor(Assets assets, String charName, boolean isPlayer) {
        this.isPlayer = isPlayer;
        JSONObject j = assets.json("characters/" + charName + ".json");
        if (j == null) j = assets.json("characters/bf.json");
        this.name = charName;
        if (j == null) return;
        JSONArray pos = j.optJSONArray("position"), cam = j.optJSONArray("camera_position");
        if (pos != null) { posX = (float) pos.optDouble(0); posY = (float) pos.optDouble(1); }
        if (cam != null) { camX = (float) cam.optDouble(0); camY = (float) cam.optDouble(1); }
        scale = (float) j.optDouble("scale", 1);
        singDuration = (float) j.optDouble("sing_duration", 4);
        icon = j.optString("healthicon", "face");
        JSONArray col = j.optJSONArray("healthbar_colors");
        if (col != null && col.length() >= 3) barColor = Color.rgb(col.optInt(0), col.optInt(1), col.optInt(2));
        flipX = j.optBoolean("flip_x", false) != isPlayer;
        Atlas atlas = assets.atlas(j.optString("image", ""));
        if (atlas == null) return;
        spr = new AnimSprite(atlas);
        JSONArray anims = j.optJSONArray("animations");
        if (anims != null) for (int i = 0; i < anims.length(); i++) {
            JSONObject a = anims.optJSONObject(i);
            if (a == null) continue;
            JSONArray idx = a.optJSONArray("indices"), off = a.optJSONArray("offsets");
            int[] ind = new int[idx == null ? 0 : idx.length()];
            for (int k = 0; k < ind.length; k++) ind[k] = idx.optInt(k);
            spr.add(a.optString("anim"), a.optString("name"), ind, (float) a.optDouble("fps", 24),
                    a.optBoolean("loop", false),
                    off == null ? 0 : (float) off.optDouble(0), off == null ? 0 : (float) off.optDouble(1));
        }
        danceIdle = spr.has("danceLeft") && spr.has("danceRight");
    }

    public boolean hasAtlas() { return spr != null; }
    public void warm() { if (spr != null) spr.atlas.img.warm(); }
    public boolean hasAnim(String n) { return spr != null && spr.has(n); }
    public String curAnim() { return spr != null && spr.cur != null ? spr.cur.name : curName; }
    public boolean singing() { return curAnim().startsWith("sing"); }
    public int danceEvery() { return danceIdle ? 1 : 2; }

    public float boxW() { return spr != null ? spr.boxW() : 300; }
    public float boxH() { return spr != null ? spr.boxH() : 400; }
    public float midX() { return x + boxW() / 2; }
    public float midY() { return y + boxH() / 2; }

    public void play(String anim, boolean force) {
        curName = anim;
        phTimer = 0;
        if (spr != null) spr.play(anim, force);
    }

    public void sing(int lane, boolean miss, boolean force) {
        String a = SING[lane] + (miss ? "miss" : "");
        if (!hasAnim(a) && spr != null) a = SING[lane];
        specialAnim = false;
        holdTimer = 0;
        play(a, force);
    }

    public void dance() {
        if (specialAnim) return;
        if (danceIdle) {
            danced = !danced;
            play(danced ? "danceRight" : "danceLeft", false);
        } else {
            play("idle", false);
        }
    }

    public void update(float dt, float stepCrochetMs, boolean holding) {
        if (spr != null) {
            spr.update(dt);
            if (specialAnim && spr.finished) { specialAnim = false; dance(); }
        } else {
            phTimer += dt;
        }
        if (singing()) {
            if (holding) holdTimer = 0; else holdTimer += dt;
            // mesma regra do Psych: stepCrochet * 0.0011 * singDuration (segundos)
            if (holdTimer >= stepCrochetMs * 0.0011f * singDuration && !specialAnim) {
                holdTimer = 0;
                dance();
            }
        }
        // anim sem loop de sing terminou e nao e player: volta ao idle no proximo beat
    }

    public void draw(Canvas c) {
        if (spr != null) {
            spr.draw(c, x, y, scale, flipX, paint);
            return;
        }
        // placeholder: silhueta colorida com nome, balanca ao cantar
        float w = 260 * scale, h = 380 * scale;
        float shake = singing() ? (float) Math.sin(phTimer * 60) * 4 : 0;
        float bob = singing() ? 0 : (float) Math.sin(System.nanoTime() / 4e8) * 4;
        paint.setColor(barColor);
        paint.setAlpha(230);
        phRect.set(x + shake, y + bob + 20, x + w + shake, y + h + bob + 20);
        c.drawRoundRect(phRect, 40, 40, paint);
        paint.setAlpha(255);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(34);
        c.drawText(name.toUpperCase(), x + w / 2 + shake, y + 120 + bob, paint);
        paint.setTextSize(26);
        c.drawText(curName, x + w / 2 + shake, y + 170 + bob, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }
}
