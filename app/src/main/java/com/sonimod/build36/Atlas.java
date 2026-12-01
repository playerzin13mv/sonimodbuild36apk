package com.sonimod.build36;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** TextureAtlas no formato Sparrow (o mesmo que o Flixel usa). */
public final class Atlas {
    public static final class Frame {
        public String name;
        public int x, y, w, h;          // retangulo no PNG (coordenadas originais)
        public float fx, fy, fw, fh;    // frameX/frameY/frameWidth/frameHeight (trim)
        /** deslocamento do pedaco recortado dentro da "caixa" do frame */
        public float offX() { return -fx; }
        public float offY() { return -fy; }
        public float boxW() { return fw > 0 ? fw : w; }
        public float boxH() { return fh > 0 ? fh : h; }
    }

    public final Assets.Img img;
    public final List<Frame> frames = new ArrayList<>();
    private final Map<String, Frame> byName = new HashMap<>();

    private Atlas(Assets.Img img) { this.img = img; }

    public Frame get(String name) { return byName.get(name); }

    /** Frames cujo nome comeca com prefix, em ordem numerica do sufixo. */
    public List<Frame> withPrefix(String prefix) {
        List<Frame> out = new ArrayList<>();
        for (Frame f : frames) if (f.name.startsWith(prefix)) out.add(f);
        Collections.sort(out, (a, b) -> {
            int c = Integer.compare(suffix(a.name), suffix(b.name));
            return c != 0 ? c : a.name.compareTo(b.name);
        });
        return out;
    }

    private static int suffix(String n) {
        int e = n.length(), s = e;
        while (s > 0 && Character.isDigit(n.charAt(s - 1))) s--;
        if (s == e) return -1;
        try { return Integer.parseInt(n.substring(s, e)); } catch (Exception ex) { return -1; }
    }

    static Atlas parse(String xml, Assets.Img img) {
        Atlas a = new Atlas(img);
        try {
            XmlPullParser p = XmlPullParserFactory.newInstance().newPullParser();
            p.setInput(new StringReader(xml));
            for (int ev = p.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = p.next()) {
                if (ev == XmlPullParser.START_TAG && "SubTexture".equals(p.getName())) {
                    Frame f = new Frame();
                    f.name = p.getAttributeValue(null, "name");
                    f.x = i(p, "x"); f.y = i(p, "y"); f.w = i(p, "width"); f.h = i(p, "height");
                    f.fx = i(p, "frameX"); f.fy = i(p, "frameY");
                    f.fw = i(p, "frameWidth"); f.fh = i(p, "frameHeight");
                    a.frames.add(f);
                    a.byName.put(f.name, f);
                }
            }
        } catch (Exception e) {
            return null;
        }
        return a;
    }

    private static int i(XmlPullParser p, String n) {
        String v = p.getAttributeValue(null, n);
        if (v == null) return 0;
        try { return Math.round(Float.parseFloat(v)); } catch (Exception e) { return 0; }
    }
}
