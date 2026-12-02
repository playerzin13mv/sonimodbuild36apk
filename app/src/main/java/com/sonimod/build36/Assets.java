package com.sonimod.build36;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Acesso aos arquivos do mod (assets/mod/...), sem diferenciar maiusculas/minusculas. */
public final class Assets {
    /** Imagem carregada + fator de reducao aplicado no prep_assets.py (1 = tamanho original). */
    public static final class Img {
        public final Bitmap bmp;
        public final float k;
        Img(Bitmap b, float k) { this.bmp = b; this.k = k; }
        /** largura/altura no tamanho ORIGINAL do mod */
        public float w() { return bmp.getWidth() / k; }
        public float h() { return bmp.getHeight() / k; }
        /** manda a textura pra GPU agora (em vez de no primeiro frame em que ela aparece) */
        public void warm() { try { if (!bmp.isRecycled()) bmp.prepareToDraw(); } catch (Exception ignored) { } }
    }

    private static final String ROOT = "mod/";
    private final AssetManager am;
    private final Map<String, String> index = new HashMap<>();
    private final Map<String, Float> scales = new HashMap<>();
    private final Map<String, Img> images = new HashMap<>();
    private final Map<String, Atlas> atlases = new HashMap<>();
    private final Map<String, Typeface> fonts = new HashMap<>();

    public Assets(Context ctx) {
        am = ctx.getAssets();
        String idx = text("index.txt");
        if (idx != null) for (String line : idx.split("\n")) {
            line = line.trim();
            if (!line.isEmpty()) index.put(line.toLowerCase(Locale.ROOT), line);
        }
        try {
            JSONObject s = new JSONObject(text("scales.json"));
            java.util.Iterator<String> it = s.keys();
            while (it.hasNext()) { String k = it.next(); scales.put(k, (float) s.getDouble(k)); }
        } catch (Exception ignored) { }
    }

    /** Caminho real (com as maiusculas certas) ou null se nao existe. */
    public String resolve(String rel) {
        if (rel == null) return null;
        return index.get(rel.toLowerCase(Locale.ROOT));
    }

    public boolean exists(String rel) { return resolve(rel) != null; }

    private byte[] bytes(String rel) {
        String real = rel.equals("index.txt") || rel.equals("scales.json") ? rel : resolve(rel);
        if (real == null) return null;
        try (InputStream in = am.open(ROOT + real)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, in.available()));
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    public String text(String rel) {
        byte[] b = bytes(rel);
        if (b == null) return null;
        String s = new String(b, java.nio.charset.StandardCharsets.UTF_8);
        return s.startsWith("﻿") ? s.substring(1) : s;
    }

    public JSONObject json(String rel) {
        try { String t = text(rel); return t == null ? null : new JSONObject(t); }
        catch (Exception e) { return null; }
    }

    /** name sem extensao e sem "images/", ex.: "characters/sonicAssets". */
    public Img image(String name) {
        String rel = "images/" + name + ".png";
        String real = resolve(rel);
        if (real == null) return null;
        String key = real.toLowerCase(Locale.ROOT);
        Img img = images.get(key);
        if (img != null) return img;
        byte[] b = bytes(real);
        if (b == null) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bmp = BitmapFactory.decodeByteArray(b, 0, b.length, o);
        if (bmp == null) return null;
        Float k = scales.get(key);
        img = new Img(bmp, k == null ? 1f : k);
        images.put(key, img);
        return img;
    }

    /** Atlas Sparrow (xml + png com o mesmo nome). */
    public Atlas atlas(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        if (atlases.containsKey(key)) return atlases.get(key);
        Atlas a = null;
        String xml = text("images/" + name + ".xml");
        Img img = image(name);
        if (xml != null && img != null) a = Atlas.parse(xml, img);
        atlases.put(key, a);
        return a;
    }

    /** Libera uma imagem (usado ao trocar de stage). */
    public void release(String name) {
        String real = resolve("images/" + name + ".png");
        if (real == null) return;
        Img img = images.remove(real.toLowerCase(Locale.ROOT));
        if (img != null) img.bmp.recycle();
    }

    public Typeface font(String file) {
        String real = resolve("fonts/" + file);
        if (real == null) return Typeface.DEFAULT_BOLD;
        Typeface t = fonts.get(real);
        if (t == null) {
            try { t = Typeface.createFromAsset(am, ROOT + real); }
            catch (Exception e) { t = Typeface.DEFAULT_BOLD; }
            fonts.put(real, t);
        }
        return t;
    }

    public AssetFileDescriptor afd(String rel) {
        String real = resolve(rel);
        if (real == null) return null;
        try { return am.openFd(ROOT + real); } catch (Exception e) { return null; }
    }
}
