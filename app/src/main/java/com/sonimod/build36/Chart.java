package com.sonimod.build36;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Chart no formato Psych Engine (psych_v1 / legado). */
public final class Chart {
    /**
     * Quem recebe cada nota:
     *   OWNER_COLUMN  (2) = coluna da nota decide: 0-3 = Player, 4-7 = Oponente, em qualquer secao.
     *                       E a convencao que este chart realmente usa (ver abaixo).
     *   OWNER_SECTION (1) = mustHitSection decide: secao do Player -> tudo pro Player.
     *   OWNER_PSYCH   (0) = regra original do Psych (coluna + mustHitSection). Neste chart manda
     *                       ~97% das notas pro Player, inclusive nas partes do Sonic.
     * No chart da song342: colunas 0-3 sao sempre o Player (491 notas nas secoes mustHit + 14 soltas
     * nas secoes do Sonic) e 4-7 sempre o Sonic (855 nas secoes dele + 39 soltas, como o trecho
     * rapido de 72s-76s). Por secao, essas 53 notas soltas caiam no lado errado.
     */
    public static final int OWNER_COLUMN = 2, OWNER_SECTION = 1, OWNER_PSYCH = 0;
    public static final int NOTE_OWNER = OWNER_COLUMN;

    public static final class Note {
        public float time, sus;
        public int lane;
        public boolean mustPress;
        public boolean hit, missed, susDone;
    }

    public static final class Event {
        public float time;
        public String name, v1, v2;
    }

    public String song, player1, player2, gf, stage;
    public float bpm = 100, speed = 1;
    public boolean needsVoices = true;
    public final List<Note> notes = new ArrayList<>();
    public final List<Event> events = new ArrayList<>();
    /** inicio (ms) de cada secao + mustHitSection */
    public final List<Float> secStart = new ArrayList<>();
    public final List<Boolean> secMustHit = new ArrayList<>();
    /** mudancas de BPM: tempo (ms), bpm, beat acumulado */
    private final List<float[]> bpmMap = new ArrayList<>();

    public static Chart parse(JSONObject root) throws Exception {
        JSONObject s = root.optJSONObject("song") != null ? root.getJSONObject("song") : root;
        Chart c = new Chart();
        c.song = s.optString("song", "song");
        c.player1 = s.optString("player1", "bf");
        c.player2 = s.optString("player2", "dad");
        c.gf = s.optString("gfVersion", s.optString("player3", "gf"));
        c.stage = s.optString("stage", "stage");
        c.bpm = (float) s.optDouble("bpm", 100);
        c.speed = (float) s.optDouble("speed", 1);
        c.needsVoices = s.optBoolean("needsVoices", true);

        float bpm = c.bpm, t = 0, beat = 0;
        c.bpmMap.add(new float[]{0, bpm, 0});
        JSONArray secs = s.getJSONArray("notes");
        for (int i = 0; i < secs.length(); i++) {
            JSONObject sec = secs.getJSONObject(i);
            if (sec.optBoolean("changeBPM", false) && sec.optDouble("bpm", 0) > 0) {
                bpm = (float) sec.getDouble("bpm");
                c.bpmMap.add(new float[]{t, bpm, beat});
            }
            boolean must = sec.optBoolean("mustHitSection", true);
            c.secStart.add(t);
            c.secMustHit.add(must);
            JSONArray ns = sec.optJSONArray("sectionNotes");
            if (ns != null) for (int j = 0; j < ns.length(); j++) {
                JSONArray n = ns.getJSONArray(j);
                int data = n.getInt(1);
                if (data < 0) continue;
                Note note = new Note();
                note.time = (float) n.getDouble(0);
                note.lane = data % 4;
                note.sus = n.length() > 2 && !n.isNull(2) ? Math.max(0f, (float) n.optDouble(2, 0)) : 0f;
                note.mustPress = NOTE_OWNER == OWNER_COLUMN ? data <= 3
                        : NOTE_OWNER == OWNER_SECTION ? must : (data > 3 ? !must : must);
                c.notes.add(note);
            }
            float beats = (float) sec.optDouble("sectionBeats", 4);
            t += beats * 60000f / bpm;
            beat += beats;
        }
        Collections.sort(c.notes, (a, b) -> Float.compare(a.time, b.time));

        JSONArray ev = s.optJSONArray("events");
        if (ev != null) for (int i = 0; i < ev.length(); i++) {
            JSONArray e = ev.getJSONArray(i);
            float et = (float) e.getDouble(0);
            JSONArray list = e.getJSONArray(1);
            for (int j = 0; j < list.length(); j++) {
                JSONArray a = list.getJSONArray(j);
                Event x = new Event();
                x.time = et;
                x.name = a.optString(0, "");
                x.v1 = a.optString(1, "");
                x.v2 = a.optString(2, "");
                c.events.add(x);
            }
        }
        Collections.sort(c.events, (a, b) -> Float.compare(a.time, b.time));
        return c;
    }

    public float bpmAt(float ms) {
        float[] last = bpmMap.get(0);
        for (float[] m : bpmMap) if (m[0] <= ms) last = m;
        return last[1];
    }

    public float crochetAt(float ms) { return 60000f / bpmAt(ms); }

    /** beat (fracionario) para um tempo em ms; antes de 0 usa o primeiro BPM. */
    public float beatAt(float ms) {
        float[] last = bpmMap.get(0);
        for (float[] m : bpmMap) if (m[0] <= ms) last = m;
        return last[2] + (ms - last[0]) / (60000f / last[1]);
    }

    public int sectionAt(float ms) {
        int idx = 0;
        for (int i = 0; i < secStart.size(); i++) if (secStart.get(i) <= ms) idx = i; else break;
        return idx;
    }
}
