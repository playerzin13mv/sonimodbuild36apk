package com.sonimod.build36;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.AssetFileDescriptor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.util.SparseIntArray;
import android.view.MotionEvent;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Port nativo do mod: menu + gameplay estilo Friday Night Funkin' (Psych Engine),
 * sem Haxe/HaxeFlixel. Tela virtual de 1280x720 escalada com barras pretas.
 */
public final class Game {
    static final int W = 1280, H = 720;
    static final String SONG_ID = "song342";
    static final float CELL = 112f, NOTE = 105f;
    static final int[] LANE_COLOR = {0xFFC24B99, 0xFF00FFFF, 0xFF12FA05, 0xFFF9393F};
    static final String[] DIR = {"LEFT", "DOWN", "UP", "RIGHT"};
    static final String[] COLOR_NAME = {"purple", "blue", "green", "red"};
    static final float SAFE_MS = 166f;
    /** setas/notas desenhadas por cima do jumpscare (false = jumpscare cobre as setas) */
    static final boolean ARROWS_OVER_SPOOK = true;
    /** velocidade do jumpscare em frames por segundo (24 = normal; 36 = 1.5x mais rapido) */
    static final float SPOOK_FPS = 36f;
    /** idioma e variante deste APK (definidos pelos flavors do Gradle) */
    static final boolean EN = "en".equals(BuildConfig.LANG);
    static final boolean OPT = BuildConfig.OPTIMIZED;
    private static String L(String pt, String en) { return EN ? en : pt; }

    enum State { MENU, LOADING, PLAY, PAUSED, OVER, RESULT }

    /** interpolacao linear simples (equivale ao doTween* 'linear' do Lua) */
    static final class Tw {
        float from, to, dur, start;
        Tw(float v) { from = to = v; }
        float get(float now) {
            if (dur <= 0 || now >= start + dur) return to;
            return from + (to - from) * ((now - start) / dur);
        }
        void go(float target, float d, float now) { from = get(now); to = target; dur = d; start = now; }
    }

    static final class Popup { String img; int combo; float t; }

    private final Context ctx;
    private final Assets assets;
    private final SharedPreferences prefs;
    private final Object lock = new Object();
    private final Random rnd = new Random();

    // ---- estado geral
    private State state = State.MENU;
    private float gt;                         // relogio do jogo (s)
    private int vw = 1, vh = 1;
    private boolean downscroll, botplay, middle, showFps;
    private int controls;   // 0 = hitbox (colunas), 1 = setas na parte de baixo
    private boolean loadedOnce;
    public volatile boolean wantExit;

    // ---- tintas
    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBmp = new Paint(OPT ? Paint.FILTER_BITMAP_FLAG : (Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
    private final Paint pMul = new Paint();
    private final Rect rs = new Rect();
    private final RectF rd = new RectF();
    private Path arrow;   // aponta pro Path em cache da lane/raio pedido (ver arrowPath)

    // ---- sessao de jogo
    private Chart chart;
    private Stage stage;
    private Actor bf, dad, gf;
    private Atlas noteAtlas;
    private MediaPlayer inst, voices;
    private volatile boolean songEnded;
    private boolean started, voicesOn = true;
    private float songPos, crochet, speed;
    private int lastBeat;
    private int nextEvent;
    private int gfSpeed = 1;
    private float health, accSum;
    private int score, combo, maxCombo, misses, judged, sicks, goods, bads, shits;
    private final List<Popup> popups = new ArrayList<>();
    private final float[][] glow = new float[2][4];
    private final boolean[] held = new boolean[4];
    private final SparseIntArray pointerLane = new SparseIntArray();
    private float camX, camY, tgtX, tgtY, zoom, defZoom, hudZoom = 1, iconBump;
    private boolean focusBf;
    private int lastSection = -1;
    private float shakeG, shakeGInt, shakeH, shakeHInt;
    private final Tw hudAlpha = new Tw(1), fade = new Tw(0), black = new Tw(1);
    // intro "SonicZone.lua"
    private final Tw circX = new Tw(1500), txtX = new Tw(-1000), weekX = new Tw(2300), cntX = new Tw(2500);
    private float introStart;
    private Typeface fZone, fHud;
    private String songTitle = "";
    // eventos do events.lua
    private boolean glitch;
    private float freezeAt = -1;
    // jumpscare (javiergrito: frames de 1280x720 = a propria tela, entao e so desenhar em 0,0)
    private AnimSprite spook;
    private Atlas spookAtlas;
    private MediaPlayer scream;          // pre-carregado: preparar o MediaPlayer na hora travava o jogo
    private float spookT = -1, spookDur;
    private float hudShX, hudShY;
    // contador de FPS
    private long fpsT0 = System.nanoTime();
    private int fpsFrames;
    private String fpsText = "FPS: --";
    // caches (nada de alocar objeto/String a cada frame)
    private final java.util.HashMap<String, Assets.Img> imgCache = new java.util.HashMap<>();
    private final android.util.SparseArray<Path> arrowCache = new android.util.SparseArray<>();
    private Atlas.Frame[] fStrum, fPress, fConf, fNote;
    private int cScore = -1, cMiss = -1, cJudged = -1;
    private String hudLine = "";
    private float posPoll;
    // "esquenta" de texturas (envia pra GPU um pouco antes de usar, sem travar no meio da musica)
    private static final class Warm { float time; Runnable r; }
    private final List<Warm> warms = new ArrayList<>();
    private int nextWarm;
    private float endTimer;

    public Game(Context ctx) {
        this.ctx = ctx;
        this.assets = new Assets(ctx);
        this.prefs = ctx.getSharedPreferences("sonimod", Context.MODE_PRIVATE);
        this.downscroll = prefs.getBoolean("downscroll", false);
        this.botplay = prefs.getBoolean("botplay", false);
        this.middle = prefs.getBoolean("middle", true);
        this.showFps = prefs.getBoolean("showfps", false);
        this.controls = prefs.getInt("controls", 0);
        pMul.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.MULTIPLY));
        fZone = assets.font("ZONE.ttf");
        fHud = assets.font("HUD.ttf");
    }

    // =====================================================================
    //  Ciclo de vida
    // =====================================================================
    public void pause() {
        synchronized (lock) {
            if (state == State.PLAY) setPaused(true);
        }
    }

    public void release() {
        synchronized (lock) { stopAudio(); }
    }

    private void setPaused(boolean p) {
        if (p) {
            state = State.PAUSED;
            try { if (inst != null && inst.isPlaying()) inst.pause(); } catch (Exception ignored) { }
            try { if (voices != null && voices.isPlaying()) voices.pause(); } catch (Exception ignored) { }
            java.util.Arrays.fill(held, false);
            pointerLane.clear();
        } else {
            state = State.PLAY;
            if (started && !songEnded) {
                try { inst.start(); } catch (Exception ignored) { }
                try { if (voices != null) voices.start(); } catch (Exception ignored) { }
            }
        }
    }

    private void stopAudio() {
        for (MediaPlayer m : new MediaPlayer[]{inst, voices, scream}) {
            if (m == null) continue;
            try { m.stop(); } catch (Exception ignored) { }
            try { m.release(); } catch (Exception ignored) { }
        }
        inst = voices = scream = null;
    }

    private MediaPlayer player(String rel) {
        AssetFileDescriptor fd = assets.afd(rel);
        if (fd == null) return null;
        try {
            MediaPlayer m = new MediaPlayer();
            m.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            fd.close();
            m.prepare();
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    // =====================================================================
    //  Carregar musica
    // =====================================================================
    private String lastError;
    private final java.util.Map<String, Stage> stageCache = new java.util.HashMap<>();

    private void startSong() {
        try {
            startSongInner();
            lastError = null;
        } catch (Throwable t) {
            lastError = L("Erro ao carregar: ", "Load error: ") + t;
            stopAudio();
            state = State.MENU;
        }
    }

    private void startSongInner() throws Exception {
        stopAudio();
        chart = Chart.parse(assets.json("data/" + SONG_ID + "/" + SONG_ID + ".json"));
        if (stage != null) stage.release();
        for (Stage st : stageCache.values()) st.release();
        stageCache.clear();
        stage = new Stage(assets, chart.stage);
        // pre-carrega (decodifica) o que os eventos vao usar; o envio pra GPU fica pra pouco antes (warms)
        warms.clear(); nextWarm = 0;
        spookAtlas = assets.atlas("javiergrito");
        for (Chart.Event ev : chart.events) {
            String en = ev.name.trim().toLowerCase(Locale.ROOT);
            if (en.equals("change stage json") && !ev.v1.trim().equalsIgnoreCase(chart.stage)) {
                if (!stageCache.containsKey(ev.v1.trim())) stageCache.put(ev.v1.trim(), new Stage(assets, ev.v1.trim()));
                final Stage st = stageCache.get(ev.v1.trim());
                if (st != null) addWarm(ev.time - 2500f, st::warm);
            } else if (en.equals("change character")) {
                final Actor pre = new Actor(assets, ev.v2.trim(), false);
                addWarm(ev.time - 2500f, pre::warm);
            } else if (en.equals("sonicspook") && spookAtlas != null) {
                addWarm(ev.time - 2500f, spookAtlas.img::warm);
            }
        }
        java.util.Collections.sort(warms, (wa, wb) -> Float.compare(wa.time, wb.time));
        bf = new Actor(assets, chart.player1, true);
        dad = new Actor(assets, chart.player2, false);
        gf = new Actor(assets, chart.gf, false);
        place(bf, 0); place(dad, 1); place(gf, 2);
        noteAtlas = assets.atlas("NOTE_assets");
        if (noteAtlas == null) noteAtlas = assets.atlas("noteSkins/NOTE_assets");
        resolveNoteFrames();
        stage.warm(); bf.warm(); dad.warm(); gf.warm();
        if (noteAtlas != null) noteAtlas.img.warm();

        inst = player("songs/" + SONG_ID + "/Inst.ogg");
        voices = chart.needsVoices ? player("songs/" + SONG_ID + "/Voices.ogg") : null;
        scream = player("sounds/scrimer.ogg");
        songEnded = false;
        if (inst != null) inst.setOnCompletionListener(m -> songEnded = true);

        for (Chart.Note n : chart.notes) { n.hit = n.missed = n.susDone = false; }
        nextEvent = 0;
        crochet = chart.crochetAt(0);
        speed = chart.speed;
        songPos = -crochet * 5;
        started = false; voicesOn = true;
        lastBeat = (int) Math.floor(chart.beatAt(songPos)) - 1;
        health = 1f; score = combo = maxCombo = misses = judged = sicks = goods = bads = shits = 0; accSum = 0;
        cScore = -1; posPoll = 0;
        gfSpeed = 1; popups.clear();
        java.util.Arrays.fill(held, false);
        for (float[] g : glow) java.util.Arrays.fill(g, 0);
        pointerLane.clear();
        defZoom = zoom = stage.zoom; hudZoom = 1; shakeG = shakeH = 0;
        hudAlpha.from = hudAlpha.to = 1; hudAlpha.dur = 0;
        fade.from = fade.to = 0; fade.dur = 0;
        glitch = false; freezeAt = -1; spookT = -1; spook = null; endTimer = 0;
        songTitle = chart.song.replace('-', ' ');
        focusBf = false; lastSection = -1;
        moveCamera(true);
        bf.dance(); dad.dance(); gf.dance();

        // intro da "SonicZone.lua"
        introStart = gt;
        black.from = black.to = 1; black.dur = 0;
        circX.from = circX.to = 1500; circX.dur = 0;
        txtX.from = txtX.to = -1000; txtX.dur = 0;
        weekX.from = weekX.to = 2300; weekX.dur = 0;
        cntX.from = cntX.to = 2500; cntX.dur = 0;
        pText.setTypeface(fZone); pText.setTextSize(70);
        float tw = pText.measureText(songTitle);
        circX.go(500, 0.5f, gt);
        txtX.go(820 - tw, 0.5f, gt);
        weekX.go(580, 0.75f, gt);
        cntX.go(825, 0.75f, gt);
        state = State.PLAY;
        loadedOnce = true;
    }

    private void addWarm(float t, Runnable r) { Warm w = new Warm(); w.time = t; w.r = r; warms.add(w); }

    private void resolveNoteFrames() {
        fStrum = new Atlas.Frame[4]; fPress = new Atlas.Frame[4]; fConf = new Atlas.Frame[4]; fNote = new Atlas.Frame[4];
        if (noteAtlas == null) return;
        for (int l = 0; l < 4; l++) {
            String lower = DIR[l].toLowerCase(Locale.ROOT);
            fStrum[l] = noteAtlas.get("arrow" + DIR[l] + "0000");
            fPress[l] = noteAtlas.get(lower + " press0000");
            fConf[l] = noteAtlas.get(lower + " confirm0000");
            fNote[l] = noteAtlas.get(COLOR_NAME[l] + "0000");
        }
    }

    private Assets.Img img(String name) {
        if (imgCache.containsKey(name)) return imgCache.get(name);
        Assets.Img im = assets.image(name);
        imgCache.put(name, im);
        return im;
    }

    private Assets.Img icon(String name) {
        if (imgCache.containsKey("i:" + name)) return imgCache.get("i:" + name);
        Assets.Img im = assets.image("icons/" + name);
        if (im == null) im = assets.image("icons/icon-" + name);
        imgCache.put("i:" + name, im);
        return im;
    }

    /** posiciona um personagem no slot do stage: 0=bf, 1=dad, 2=gf */
    private void place(Actor a, int slot) {
        float[] p = slot == 0 ? stage.bf : slot == 1 ? stage.dad : stage.gf;
        a.x = p[0] + a.posX;
        a.y = p[1] + a.posY;
    }

    // =====================================================================
    //  Atualizacao
    // =====================================================================
    public void update(float dt) {
        synchronized (lock) {
            dt = Math.min(dt, 0.1f);
            gt += dt;
            if (state == State.LOADING) {
                if (loadFrames-- <= 0) startSong();
                return;
            }
            if (state != State.PLAY) return;
            updatePlay(dt);
        }
    }

    private int loadFrames = 2;

    private void updatePlay(float dt) {
        // ---- relogio da musica
        songPos += dt * 1000f;
        if (!started && songPos >= 0) {
            started = true;
            songPos = 0;
            try { if (inst != null) inst.start(); } catch (Exception ignored) { }
            try { if (voices != null) voices.start(); } catch (Exception ignored) { }
        } else if (started && inst != null && !songEnded) {
            posPoll -= dt;
            if (posPoll <= 0f) {          // getCurrentPosition e uma chamada pesada: so 5x por segundo
                posPoll = 0.2f;
                try {
                    float mp = inst.getCurrentPosition();
                    if (Math.abs(mp - songPos) > 70) songPos = mp;
                } catch (Exception ignored) { }
            }
        }
        while (nextWarm < warms.size() && warms.get(nextWarm).time <= songPos) warms.get(nextWarm++).r.run();

        // ---- congelamento do events.lua (busy-loop de 1 beat no beat 127)
        if (freezeAt >= 0 && gt >= freezeAt) {
            freezeAt = -1;
            try { Thread.sleep((long) crochet); } catch (InterruptedException ignored) { }
        }

        // ---- batidas
        int beat = (int) Math.floor(chart.beatAt(songPos));
        while (lastBeat < beat) { lastBeat++; onBeat(lastBeat); }
        crochet = chart.crochetAt(Math.max(0, songPos));

        // ---- eventos do chart
        while (nextEvent < chart.events.size() && chart.events.get(nextEvent).time <= songPos) {
            runEvent(chart.events.get(nextEvent++));
        }

        // ---- camera segue a secao
        int sec = chart.sectionAt(Math.max(0, songPos));
        if (sec != lastSection && songPos >= -crochet) {
            lastSection = sec;
            boolean must = sec < chart.secMustHit.size() && chart.secMustHit.get(sec);
            if (must != focusBf || sec == 0) { focusBf = must; moveCamera(false); }
        }
        float lerp = 1f - (float) Math.pow(1f - Math.min(1f, 0.04f * stage.camSpeed), dt * 60f);
        camX += (tgtX - camX) * lerp;
        camY += (tgtY - camY) * lerp;
        float decay = (float) Math.exp(-dt * 3.125f);
        zoom = defZoom + (zoom - defZoom) * decay;
        hudZoom = 1f + (hudZoom - 1f) * decay;
        iconBump = 1f + (iconBump - 1f) * (float) Math.exp(-dt * 9f);
        if (shakeG > 0) shakeG -= dt;
        if (shakeH > 0) shakeH -= dt;

        updateNotes(dt);

        // ---- personagens
        boolean holding = held[0] || held[1] || held[2] || held[3];
        float step = crochet / 4f;
        bf.update(dt, step, holding);
        dad.update(dt, step, false);
        gf.update(dt, step, false);
        for (int s = 0; s < 2; s++) for (int l = 0; l < 4; l++) if (glow[s][l] > 0) glow[s][l] -= dt;

        for (int i = popups.size() - 1; i >= 0; i--) {
            Popup p = popups.get(i);
            p.t += dt;
            if (p.t > 1f) popups.remove(i);
        }

        if (spook != null) {
            spook.update(dt);
            spookT += dt;
            if (spookT > spookDur + 0.2f) { spook = null; spookT = -1; }
        }

        // ---- morte / fim
        if (health <= 0f) {
            state = State.OVER;
            stopAudio();
            return;
        }
        if (songEnded) {
            endTimer += dt;
            if (endTimer > 1.2f) {   // o original chama os.exit() no onEndsong; aqui mostramos o resultado
                state = State.RESULT;
                stopAudio();
            }
        }
    }

    private void onBeat(int beat) {
        if (beat % 4 == 0 && zoom < 1.35f) { zoom += 0.015f; hudZoom += 0.03f; }
        iconBump = 1.2f;
        if (beat % bf.danceEvery() == 0 && !bf.singing()) bf.dance();
        if (beat % dad.danceEvery() == 0 && !dad.singing()) dad.dance();
        if (!stage.hideGf && beat % Math.max(1, gfSpeed * gf.danceEvery()) == 0 && !gf.singing()) gf.dance();

        // SonicZone.lua
        if (beat == 1) black.go(0, 0.5f, gt);
        if (beat == 3) {
            circX.go(2500, 0.5f, gt); txtX.go(-2000, 0.5f, gt);
            weekX.go(2500, 0.5f, gt); cntX.go(2800, 0.5f, gt);
        }
        // events.lua
        if (beat == 127) { glitch = true; freezeAt = gt + 0.01f; }
        if (beat == 128) glitch = false;
    }

    private void moveCamera(boolean snap) {
        if (focusBf) {
            tgtX = bf.midX() - 100 - bf.camX - stage.camBF[0];
            tgtY = bf.midY() - 100 + bf.camY + stage.camBF[1];
        } else {
            tgtX = dad.midX() + 150 + dad.camX + stage.camDad[0];
            tgtY = dad.midY() - 100 + dad.camY + stage.camDad[1];
        }
        tgtX -= W / 2f; tgtY -= H / 2f;
        if (snap) { camX = tgtX; camY = tgtY; }
    }

    // =====================================================================
    //  Notas
    // =====================================================================
    private float noteMult(Chart.Note n) { return n.mustPress ? 1f : 2f; }   // [P.E] scroll do oponente = 2x

    private void updateNotes(float dt) {
        boolean oppSinging = false;
        for (Chart.Note n : chart.notes) {
            if (n.time - songPos > SAFE_MS + 50) break;
            if (!n.mustPress) {
                if (!n.hit && n.time <= songPos) {
                    n.hit = true;
                    dad.sing(n.lane, false, true);
                    glow[0][n.lane] = Math.max(0.15f, (n.time + n.sus - songPos) / 1000f);
                    if (voices != null) setVoices(true);
                }
                if (n.hit && n.sus > 0 && !n.susDone) {
                    if (songPos < n.time + n.sus) {
                        dad.sing(n.lane, false, false);
                        glow[0][n.lane] = 0.1f;
                    } else n.susDone = true;
                }
            } else {
                if (botplay && !n.hit && !n.missed && n.time <= songPos) hitNote(n, 0f);
                if (!n.hit && !n.missed && n.time < songPos - SAFE_MS) {
                    n.missed = true; n.susDone = true;
                    missNote(n.lane);
                }
                if (n.hit && n.sus > 0 && !n.susDone) {
                    float end = n.time + n.sus;
                    if (botplay || held[n.lane]) {
                        bf.sing(n.lane, false, false);
                        glow[1][n.lane] = 0.1f;
                        health = Math.min(2f, health + 0.02f * dt);
                        if (songPos >= end) n.susDone = true;
                    } else {
                        n.susDone = true;
                        if (songPos < end - 120) setVoices(false);
                    }
                }
            }
        }
    }

    private void setVoices(boolean on) {
        voicesOn = on;
        try { if (voices != null) voices.setVolume(on ? 1f : 0f, on ? 1f : 0f); } catch (Exception ignored) { }
    }

    private void missNote(int lane) {
        combo = 0; misses++; judged++;
        health = Math.max(0f, health - 0.0475f);
        score -= 10;
        bf.sing(lane, true, true);
        setVoices(false);
    }

    private void press(int lane) {
        held[lane] = true;
        Chart.Note best = null;
        for (Chart.Note n : chart.notes) {
            float d = n.time - songPos;
            if (d > SAFE_MS) break;
            if (n.mustPress && !n.hit && !n.missed && n.lane == lane && d >= -SAFE_MS) { best = n; break; }
        }
        if (best == null) return;      // ghost tap: sem penalidade
        hitNote(best, Math.abs(best.time - songPos));
    }

    private void hitNote(Chart.Note best, float ad) {
        int lane = best.lane;
        best.hit = true;
        String r; float w; int pts;
        if (ad <= 45) { r = "sick"; w = 1f; pts = 350; sicks++; }
        else if (ad <= 90) { r = "good"; w = 0.75f; pts = 200; goods++; }
        else if (ad <= 135) { r = "bad"; w = 0.5f; pts = 100; bads++; }
        else { r = "shit"; w = 0.25f; pts = 50; shits++; }
        score += pts; accSum += w; judged++;
        combo++; maxCombo = Math.max(maxCombo, combo);
        health = Math.min(2f, health + (r.equals("shit") ? 0.0f : r.equals("bad") ? 0.011f : 0.023f));
        bf.sing(best.lane, false, true);
        glow[1][lane] = 0.15f;
        setVoices(true);
        Popup p = new Popup(); p.img = r; p.combo = combo; popups.add(p);
        if (popups.size() > 4) popups.remove(0);
    }

    private void release(int lane) { held[lane] = false; }

    // =====================================================================
    //  Eventos do chart
    // =====================================================================
    private static float f(String s, float def) {
        try { return Float.parseFloat(s.trim()); } catch (Exception e) { return def; }
    }

    private Actor target(String v, Actor def) {
        String t = v.trim().toLowerCase(Locale.ROOT);
        if (t.equals("gf") || t.equals("girlfriend") || t.equals("2")) return gf;
        if (t.equals("bf") || t.equals("boyfriend") || t.equals("0")) return bf;
        if (t.equals("dad") || t.equals("opponent") || t.equals("1")) return dad;
        return def;
    }

    private void runEvent(Chart.Event e) {
        String n = e.name.trim().toLowerCase(Locale.ROOT);
        switch (n) {
            case "set gf speed":
                gfSpeed = Math.max(1, Math.round(f(e.v1, 1)));
                break;
            case "add camera zoom":
                zoom += f(e.v1, 0.015f);
                hudZoom += f(e.v2, 0.03f);
                break;
            case "change character": {
                Actor t = target(e.v1, bf);
                Actor old = t;
                Actor nw = new Actor(assets, e.v2.trim(), old == bf);
                int slot = old == bf ? 0 : old == dad ? 1 : 2;
                place(nw, slot);
                if (slot == 0) bf = nw; else if (slot == 1) dad = nw; else gf = nw;
                nw.dance();
                moveCamera(false);
                break;
            }
            case "change stage json": {
                String name = e.v1.trim();
                if (name.isEmpty() || name.equalsIgnoreCase(stage.name)) break;
                Stage ns = stageCache.remove(name);
                if (ns == null) ns = new Stage(assets, name);
                stage.release();
                stage = ns;
                place(bf, 0); place(dad, 1); place(gf, 2);
                defZoom = ns.zoom;
                break;
            }
            case "play animation": {
                Actor t = target(e.v2, dad);
                if (t.hasAnim(e.v1.trim())) { t.play(e.v1.trim(), true); t.specialAnim = true; }
                break;
            }
            case "screen shake": {
                float[] a = shake(e.v1), b = shake(e.v2);
                if (a != null) { shakeG = a[0]; shakeGInt = a[1]; }
                if (b != null) { shakeH = b[0]; shakeHInt = b[1]; }
                break;
            }
            case "ui b gon":    // evento customizado do mod (script nao incluido): some com a HUD
                hudAlpha.go(f(e.v1, 0), Math.max(0.01f, f(e.v2, 0.5f)), gt);
                break;
            case "fadefx":      // evento customizado do mod: fade para preto ligado/desligado
                fade.go(e.v1.trim().equalsIgnoreCase("true") ? 1f : 0f, 0.5f, gt);
                break;
            case "sonicspook":  // jumpscare
                triggerSpook();
                break;
            default:
                break;
        }
    }

    private float[] shake(String v) {
        if (v == null || v.trim().isEmpty()) return null;
        String[] p = v.split(",");
        if (p.length < 2) return null;
        return new float[]{f(p[0], 0), f(p[1], 0)};
    }

    private void triggerSpook() {
        spook = null;
        if (spookAtlas != null) {
            AnimSprite sp = new AnimSprite(spookAtlas);
            sp.add("spook", "Screamer", null, SPOOK_FPS, false, 0, 0);
            if (sp.has("spook")) {
                sp.play("spook", true);
                spook = sp;
                spookDur = sp.get("spook").frames.size() / SPOOK_FPS;
            }
        }
        spookT = 0;
        if (scream != null) {
            try { scream.seekTo(0); scream.start(); } catch (Exception ignored) { }
        }
    }

    /** os frames do javiergrito ja tem 1280x720 (a tela inteira): desenha em 0,0 sem escala */
    private void drawSpook(Canvas c) {
        if (spook != null) spook.draw(c, 0, 0, 1f, false, pBmp);
    }

    // =====================================================================
    //  Entrada (toque)
    // =====================================================================
    public void touch(MotionEvent ev) {
        synchronized (lock) {
            int act = ev.getActionMasked();
            int idx = ev.getActionIndex();
            switch (act) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN:
                    down(ev.getPointerId(idx), ev.getX(idx), ev.getY(idx));
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                    up(ev.getPointerId(idx));
                    break;
                case MotionEvent.ACTION_CANCEL:
                    for (int i = 0; i < 4; i++) held[i] = false;
                    pointerLane.clear();
                    break;
                default:
                    break;
            }
        }
    }

    private float vx(float px) { float s = Math.min(vw / (float) W, vh / (float) H); return (px - (vw - W * s) / 2f) / s; }
    private float vy(float py) { float s = Math.min(vw / (float) W, vh / (float) H); return (py - (vh - H * s) / 2f) / s; }

    private static final RectF BTN_PLAY = new RectF(440, 370, 840, 450);
    private static final RectF BTN_DOWN = new RectF(300, 468, 630, 530);
    private static final RectF BTN_MID = new RectF(650, 468, 980, 530);
    private static final RectF BTN_CTRL = new RectF(300, 545, 630, 607);
    private static final RectF BTN_BOT = new RectF(650, 545, 980, 607);
    private static final RectF BTN_FPS = new RectF(475, 622, 805, 684);
    private static final RectF BTN_PAUSE = new RectF(1190, 8, 1270, 68);
    private static final RectF BTN_A = new RectF(440, 270, 840, 350);
    private static final RectF BTN_B = new RectF(440, 370, 840, 450);
    private static final RectF BTN_C = new RectF(440, 470, 840, 550);

    private void down(int id, float px, float py) {
        float x = vx(px), y = vy(py);
        switch (state) {
            case MENU:
                if (BTN_PLAY.contains(x, y)) { state = State.LOADING; loadFrames = 2; }
                else if (BTN_DOWN.contains(x, y)) {
                    downscroll = !downscroll;
                    prefs.edit().putBoolean("downscroll", downscroll).apply();
                } else if (BTN_MID.contains(x, y)) {
                    middle = !middle;
                    prefs.edit().putBoolean("middle", middle).apply();
                } else if (BTN_CTRL.contains(x, y)) {
                    controls = 1 - controls;
                    prefs.edit().putInt("controls", controls).apply();
                } else if (BTN_BOT.contains(x, y)) {
                    botplay = !botplay;
                    prefs.edit().putBoolean("botplay", botplay).apply();
                } else if (BTN_FPS.contains(x, y)) {
                    showFps = !showFps;
                    prefs.edit().putBoolean("showfps", showFps).apply();
                }
                break;
            case PLAY:
                if (BTN_PAUSE.contains(x, y)) { setPaused(true); return; }
                if (controls == 1 && y < 300) return;   // modo setas: so a parte de baixo reage
                int lane = Math.max(0, Math.min(3, (int) (x / (W / 4f))));
                pointerLane.put(id, lane);
                if (botplay) { held[lane] = true; } else press(lane);
                break;
            case PAUSED:
                if (BTN_A.contains(x, y)) setPaused(false);
                else if (BTN_B.contains(x, y)) { state = State.LOADING; loadFrames = 2; }
                else if (BTN_C.contains(x, y)) { stopAudio(); state = State.MENU; }
                break;
            case OVER:
                if (BTN_A.contains(x, y)) { state = State.LOADING; loadFrames = 2; }
                else if (BTN_B.contains(x, y)) state = State.MENU;
                break;
            case RESULT:
                state = State.MENU;
                break;
            default:
                break;
        }
    }

    private void up(int id) {
        int i = pointerLane.indexOfKey(id);
        if (i >= 0) {
            release(pointerLane.valueAt(i));
            pointerLane.removeAt(i);
        }
    }

    /** botao voltar do Android */
    public boolean back() {
        synchronized (lock) {
            switch (state) {
                case PLAY: setPaused(true); return true;
                case PAUSED: setPaused(false); return true;
                case OVER: case RESULT: state = State.MENU; return true;
                case LOADING: return true;
                default: return false;   // MENU: deixa sair do app
            }
        }
    }

    // =====================================================================
    //  Desenho
    // =====================================================================
    private void drawFps(Canvas c) {
        text(c, fpsText, 16, 34, 26, 0xFF7CFF7C, Paint.Align.LEFT, fHud, true);
    }

    public void draw(Canvas c, int viewW, int viewH) {
        long now = System.nanoTime();
        fpsFrames++;
        if (now - fpsT0 >= 500_000_000L) {
            fpsText = "FPS: " + Math.round(fpsFrames * 1e9f / (now - fpsT0));
            fpsFrames = 0; fpsT0 = now;
        }
        synchronized (lock) {
            vw = viewW; vh = viewH;
            c.drawColor(Color.BLACK);
            float s = Math.min(vw / (float) W, vh / (float) H);
            c.save();
            c.translate((vw - W * s) / 2f, (vh - H * s) / 2f);
            c.scale(s, s);
            c.clipRect(0, 0, W, H);
            switch (state) {
                case MENU: drawMenu(c); break;
                case LOADING: drawCenterText(c, L("Carregando...", "Loading..."), 0xFFFFFFFF); break;
                case PLAY: drawPlay(c); break;
                case PAUSED: drawPlay(c); drawPause(c); break;
                case OVER: drawPlay(c); drawOver(c); break;
                case RESULT: drawResult(c); break;
            }
            if (showFps) drawFps(c);
            c.restore();
        }
    }

    private void text(Canvas c, String t, float x, float y, float size, int color, Paint.Align al, Typeface tf, boolean outline) {
        pText.setTypeface(tf == null ? Typeface.DEFAULT_BOLD : tf);
        pText.setTextSize(size);
        pText.setTextAlign(al);
        if (outline) {
            pText.setStyle(Paint.Style.STROKE); pText.setStrokeWidth(Math.max(2f, size / 8f));
            pText.setColor(Color.BLACK);
            c.drawText(t, x, y, pText);
        }
        pText.setStyle(Paint.Style.FILL);
        pText.setColor(color);
        c.drawText(t, x, y, pText);
    }

    private void button(Canvas c, RectF r, String label) { button(c, r, label, 40); }

    private void button(Canvas c, RectF r, String label, float size) {
        pFill.setColor(0xFF2A2A40);
        c.drawRoundRect(r, 18, 18, pFill);
        pFill.setStyle(Paint.Style.STROKE); pFill.setStrokeWidth(4); pFill.setColor(0xFFFFFFFF);
        c.drawRoundRect(r, 18, 18, pFill);
        pFill.setStyle(Paint.Style.FILL);
        text(c, label, r.centerX(), r.centerY() + size / 3f, size, Color.WHITE, Paint.Align.CENTER, fHud, false);
    }

    private void drawCenterText(Canvas c, String t, int color) {
        text(c, t, W / 2f, H / 2f, 48, color, Paint.Align.CENTER, fHud, false);
    }

    private void drawMenu(Canvas c) {
        pFill.setColor(0xFF101018);
        c.drawRect(0, 0, W, H, pFill);
        drawPackIcon(c);
        text(c, "SONIC.EXE MOD", W / 2f, 300, 64, 0xFFE42496, Paint.Align.CENTER, fHud, true);
        text(c, L("Build 36 - versao APK nativa", "Build 36 - native APK version") + (OPT ? L(" (otimizado)", " (optimized)") : ""),
                W / 2f, 345, 28, 0xFFCCCCCC, Paint.Align.CENTER, null, false);
        String on = L("SIM", "ON"), off = L("NAO", "OFF");
        button(c, BTN_PLAY, loadedOnce ? L("JOGAR DE NOVO", "PLAY AGAIN") : L("JOGAR", "PLAY"));
        button(c, BTN_DOWN, "Downscroll: " + (downscroll ? on : off), 28);
        button(c, BTN_MID, "Middlescroll: " + (middle ? on : off), 28);
        button(c, BTN_CTRL, L("Controles: ", "Controls: ") + (controls == 0 ? L("COLUNAS", "COLUMNS") : L("SETAS", "ARROWS")), 28);
        button(c, BTN_BOT, "Botplay: " + (botplay ? on : off), 28);
        button(c, BTN_FPS, L("Mostrar FPS: ", "Show FPS: ") + (showFps ? on : off), 28);
        text(c, L("Toque nas colunas/setas coloridas para acertar as notas (so o lado do jogador conta)",
                "Tap the colored columns/arrows to hit the notes (only the player side counts)"),
                W / 2f, 708, 20, 0xFFAAAAAA, Paint.Align.CENTER, null, false);
        if (lastError != null) text(c, lastError, W / 2f, 30, 18, 0xFFFF6060, Paint.Align.CENTER, null, false);
        if (!assets.exists("images/NOTE_assets.png") && !assets.exists("images/noteSkins/NOTE_assets.png")) {
            text(c, L("Assets base do FNF (GF/setas) nao incluidos: usando placeholders",
                    "FNF base assets (GF/arrows) not included: using placeholders"),
                    W / 2f, 54, 18, 0xFFFFB84D, Paint.Align.CENTER, null, false);
        }
    }

    private android.graphics.Bitmap packBmp;
    private boolean packTried;

    private void drawPackIcon(Canvas c) {
        if (!packTried) {
            packTried = true;
            try (java.io.InputStream in = ctx.getAssets().open("mod/pack.png")) {
                packBmp = android.graphics.BitmapFactory.decodeStream(in);
            } catch (Exception ignored) { }
        }
        if (packBmp != null) {
            rd.set(W / 2f - 100, 60, W / 2f + 100, 260);
            c.drawBitmap(packBmp, null, rd, pBmp);
        }
    }

    private void drawPause(Canvas c) {
        pFill.setColor(0xAA000000);
        c.drawRect(0, 0, W, H, pFill);
        text(c, L("PAUSADO", "PAUSED"), W / 2f, 220, 64, Color.WHITE, Paint.Align.CENTER, fHud, true);
        button(c, BTN_A, L("Continuar", "Resume"));
        button(c, BTN_B, L("Reiniciar", "Restart"));
        button(c, BTN_C, "Menu");
    }

    private void drawOver(Canvas c) {
        pFill.setColor(0xCC000000);
        c.drawRect(0, 0, W, H, pFill);
        text(c, "GAME OVER", W / 2f, 220, 72, 0xFFFF4040, Paint.Align.CENTER, fHud, true);
        button(c, BTN_A, L("Tentar de novo", "Try again"));
        button(c, BTN_B, "Menu");
    }

    private void drawResult(Canvas c) {
        pFill.setColor(0xFF101018);
        c.drawRect(0, 0, W, H, pFill);
        text(c, L("MUSICA COMPLETA", "SONG COMPLETE"), W / 2f, 150, 64, Color.WHITE, Paint.Align.CENTER, fHud, true);
        text(c, "Score: " + score, W / 2f, 250, 44, Color.WHITE, Paint.Align.CENTER, fHud, false);
        text(c, String.format(Locale.US, L("Precisao: %.2f%%   Erros: %d   Combo max: %d", "Accuracy: %.2f%%   Misses: %d   Max combo: %d"), accuracy(), misses, maxCombo),
                W / 2f, 310, 32, Color.WHITE, Paint.Align.CENTER, null, false);
        text(c, "Sick " + sicks + "  Good " + goods + "  Bad " + bads + "  Shit " + shits,
                W / 2f, 360, 32, 0xFFCCCCCC, Paint.Align.CENTER, null, false);
        text(c, L("Toque para voltar ao menu", "Tap to go back to the menu"), W / 2f, 520, 30, 0xFFAAAAAA, Paint.Align.CENTER, null, false);
    }

    private float accuracy() { return judged == 0 ? 0f : accSum / judged * 100f; }

    // ---------------------------------------------------------------------
    private void drawPlay(Canvas c) {
        // ===== mundo (camGame)
        c.save();
        float sx = shakeG > 0 ? (rnd.nextFloat() * 2 - 1) * shakeGInt * W : 0;
        float sy = shakeG > 0 ? (rnd.nextFloat() * 2 - 1) * shakeGInt * H : 0;
        c.translate(W / 2f + sx, H / 2f + sy);
        c.scale(zoom, zoom);
        c.translate(-W / 2f, -H / 2f);
        stage.draw(c, camX, camY, (slot, cx, cy) -> {
            Actor a = slot.equals("gf") ? gf : slot.equals("dad") ? dad : bf;
            if (slot.equals("gf") && stage.hideGf) return;
            float sf = slot.equals("gf") ? 0.95f : 1f;
            c.save();
            c.translate(-cx * sf, -cy * sf);
            a.draw(c);
            c.restore();
        });
        c.restore();

        // ===== camera "other": glitch e fade
        if (glitch) {
            pMul.setColor(0xFF3000F2);
            c.drawRect(0, 0, W, H, pMul);
        }
        float fa = fade.get(gt);
        if (fa > 0) { pFill.setColor(Color.argb((int) (255 * fa), 0, 0, 0)); c.drawRect(0, 0, W, H, pFill); }

        // ===== botoes de toque (ficam abaixo da vida/score e do jumpscare)
        drawPads(c);

        // ===== HUD (camHUD) - informacao: vida, icones, score (some com o "UI b gon")
        hudShX = shakeH > 0 ? (rnd.nextFloat() * 2 - 1) * shakeHInt * W : 0;
        hudShY = shakeH > 0 ? (rnd.nextFloat() * 2 - 1) * shakeHInt * H : 0;
        float ha = hudAlpha.get(gt);
        if (ha > 0.001f) {
            int layer = -1;
            if (ha < 0.999f) layer = c.saveLayerAlpha(0, 0, W, H, (int) (255 * ha));
            hudBegin(c);
            drawHudInfo(c);
            c.restore();
            if (layer >= 0) c.restoreToCount(layer);
        }

        // ===== jumpscare e setas + notas (sempre visiveis, acima de tudo menos da intro)
        if (!ARROWS_OVER_SPOOK) { drawArrows(c); drawSpook(c); }
        else { drawSpook(c); drawArrows(c); }
        drawIntro(c);

        // botao de pausa
        if (state == State.PLAY) {
            pFill.setColor(0x66000000);
            c.drawRoundRect(BTN_PAUSE, 14, 14, pFill);
            pFill.setColor(Color.WHITE);
            c.drawRect(1214, 24, 1224, 52, pFill);
            c.drawRect(1236, 24, 1246, 52, pFill);
        }
    }

    /** zonas de toque visiveis: colunas coloridas (hitbox) ou setas embaixo (estilo V-Slice) */
    private void drawPads(Canvas c) {
        for (int l = 0; l < 4; l++) {
            boolean on = held[l] || (botplay && glow[1][l] > 0);
            float x0 = l * (W / 4f), x1 = x0 + W / 4f;
            if (controls == 0) {
                pFill.setColor(withA(LANE_COLOR[l], on ? 0.40f : 0.13f));
                c.drawRect(x0, 0, x1, H, pFill);
                pFill.setColor(0x33FFFFFF);
                c.drawRect(x0 - 1.5f, 0, x0 + 1.5f, H, pFill);
                arrowPath(l, 30);
                c.save();
                c.translate((x0 + x1) / 2f, H - 36);
                pFill.setColor(withA(0xFFFFFFFF, on ? 0.75f : 0.30f));
                c.drawPath(arrow, pFill);
                c.restore();
            } else {
                float cx = (x0 + x1) / 2f, cy = 650;
                pFill.setColor(withA(LANE_COLOR[l], on ? 0.55f : 0.22f));
                c.drawRoundRect(cx - 78, cy - 66, cx + 78, cy + 66, 26, 26, pFill);
                arrowPath(l, 52);
                c.save();
                c.translate(cx, cy);
                pFill.setColor(withA(LANE_COLOR[l], on ? 1f : 0.70f));
                c.drawPath(arrow, pFill);
                pFill.setStyle(Paint.Style.STROKE); pFill.setStrokeWidth(4);
                pFill.setColor(withA(0xFFFFFFFF, 0.8f));
                c.drawPath(arrow, pFill);
                pFill.setStyle(Paint.Style.FILL);
                c.restore();
            }
        }
    }

    private void drawIntro(Canvas c) {
        float ba = black.get(gt);
        if (ba > 0) { pFill.setColor(Color.argb((int) (255 * ba), 0, 0, 0)); c.drawRect(0, 0, W, H, pFill); }
        float cxv = circX.get(gt);
        if (cxv < W) {
            Assets.Img z = img("ZoneCircle");
            if (z != null) {
                rd.set(cxv, 220, cxv + 280, 500);
                c.drawBitmap(z.bmp, null, rd, pBmp);
            }
        }
        float tx = txtX.get(gt);
        if (tx > -900) {
            pText.setTypeface(fZone); pText.setTextSize(70);
            float tw = pText.measureText(songTitle);
            float base = 300 - pText.getFontMetrics().ascent;
            text(c, songTitle, tx + 5, base + 5, 70, Color.BLACK, Paint.Align.LEFT, fZone, false);
            text(c, songTitle, tx, base, 70, Color.WHITE, Paint.Align.LEFT, fZone, false);
        }
        float wx = weekX.get(gt);
        if (wx < W) {
            Assets.Img wk = img("Week");
            if (wk != null) { rd.set(wx, 380, wx + 150, 420); c.drawBitmap(wk.bmp, null, rd, pBmp); }
            float cx = cntX.get(gt);
            pText.setTypeface(fHud); pText.setTextSize(100);
            float base = 330 - pText.getFontMetrics().ascent;
            text(c, "1", cx + 5, base + 5, 100, Color.BLACK, Paint.Align.LEFT, fHud, false);
            text(c, "1", cx, base, 100, 0xFFFFFF00, Paint.Align.LEFT, fHud, false);
        }
    }

    // ---------------------------------------------------------------------
    /** downscroll + botoes de seta: strums sobem pra ficar logo acima dos botoes (nao dentro deles) */
    private float strumY() { return downscroll ? (controls == 1 ? 450f : H - 150f - 50f) : 50f; }
    private float strumX(int side, int lane) {
        if (middle) {
            if (side == 1) return (W - 4 * CELL) / 2f + CELL * lane;   // jogador: centro
            // oponente: lanes 0-1 na borda esquerda, 2-3 na borda direita (igual ao Psych) -
            // antes ficava em cima das setas do jogador
            float x = 42f + CELL * lane;
            if (lane > 1) x += W / 2f + 25f;
            return x;
        }
        return 42f + 50f + CELL * lane + (W / 2f) * side;
    }

    /** aplica a transformacao da camHUD (zoom + shake); fechar com c.restore() */
    private void hudBegin(Canvas c) {
        c.save();
        c.translate(W / 2f + hudShX, H / 2f + hudShY);
        c.scale(hudZoom, hudZoom);
        c.translate(-W / 2f, -H / 2f);
    }

    /** Y da barra de vida: posicao original do FNF (por cima dos botoes de toque) */
    private float barY() { return downscroll ? H * 0.11f : H * 0.89f; }

    private String hudLine() {
        if (score != cScore || misses != cMiss || judged != cJudged) {
            cScore = score; cMiss = misses; cJudged = judged;
            String acc = judged == 0 ? "?" : String.format(Locale.US, "%.2f%%", accuracy());
            hudLine = "Score: " + score + "  |  " + L("Erros: ", "Misses: ") + misses + "  |  " + L("Precisao: ", "Accuracy: ") + acc;
        }
        return hudLine;
    }

    private void drawHudInfo(Canvas c) {
        // ---- barra de vida
        float barY = barY();
        float barX = W / 2f - 300, barW = 600, barH = 18;
        pFill.setColor(Color.BLACK);
        c.drawRect(barX - 5, barY - 5, barX + barW + 5, barY + barH + 5, pFill);
        pFill.setColor(dad.barColor);
        c.drawRect(barX, barY, barX + barW, barY + barH, pFill);
        float edge = barX + barW * (1f - health / 2f);
        pFill.setColor(bf.barColor);
        c.drawRect(edge, barY, barX + barW, barY + barH, pFill);
        drawIcon(c, dad.icon, edge - 150 * iconBump + 26 + (150 * iconBump - 150) / 2 - 0, barY + barH / 2, false, dad.barColor);
        drawIcon(c, bf.icon, edge - 26 + (150 * iconBump - 150) / 2 + 0, barY + barH / 2, true, bf.barColor);

        // ---- texto de score (posicao original, pode ficar sobre o icone)
        text(c, hudLine(),
                W / 2f, barY + (downscroll ? -20 : 58), 22, Color.WHITE, Paint.Align.CENTER, fHud, true);

        // ---- contagem regressiva
        if (!started) {
            float b = chart.beatAt(songPos);
            String t = b < -4 ? "" : b < -3 ? "3" : b < -2 ? "2" : b < -1 ? "1" : L("VAI!", "GO!");
            if (!t.isEmpty() && black.get(gt) < 0.99f) text(c, t, W / 2f, H / 2f, 90, Color.WHITE, Paint.Align.CENTER, fHud, true);
        }
    }

    /** strums + notas + sustains + julgamentos + BOTPLAY: nao dependem do hudAlpha nem do fade */
    private void drawArrows(Canvas c) {
        hudBegin(c);
        if (botplay) {
            float a = 0.6f + 0.4f * (float) Math.sin(gt * 4);
            float by = downscroll ? strumY() - 16 : strumY() + CELL + 52;   // fora das setas
            text(c, "BOTPLAY", W / 2f, by, 40, withA(0xFFFFFFFF, a), Paint.Align.CENTER, fHud, true);
        }

        // ---- strums
        for (int side = 0; side < 2; side++) {
            for (int l = 0; l < 4; l++) {
                boolean g = glow[side][l] > 0;
                boolean pr = side == 1 && held[l];
                drawStrum(c, strumX(side, l) + CELL / 2f, strumY() + CELL / 2f, l, g, pr, side == 0 ? 0.45f : 1f);
            }
        }

        // ---- notas
        float sy = strumY();
        float dir = downscroll ? -1f : 1f;
        for (Chart.Note n : chart.notes) {
            float dt = n.time - songPos;
            float mult = noteMult(n) * 0.45f * speed;
            if (dt * 0.45f * speed > H + 200) break;
            if (dt * mult > H + 200) continue;
            float cx = strumX(n.mustPress ? 1 : 0, n.lane) + CELL / 2f;
            boolean beingHeld = n.hit && n.sus > 0 && !n.susDone;
            float headY = beingHeld ? sy + CELL / 2f : sy + CELL / 2f + dir * dt * mult;
            // rastro (sustain)
            if (n.sus > 0 && !(n.hit && n.susDone) && !n.missed) {
                float len = beingHeld ? (n.time + n.sus - songPos) * mult : n.sus * mult;
                float y0 = headY, y1 = headY + dir * len;
                float top = Math.min(y0, y1), bot = Math.max(y0, y1);
                if (bot > -50 && top < H + 50) {
                    int col = LANE_COLOR[n.lane];
                    pFill.setColor((col & 0x00FFFFFF) | (n.mustPress ? 0xAA000000 : 0x55000000));
                    c.drawRoundRect(cx - 16, top, cx + 16, bot, 12, 12, pFill);
                }
            }
            if (n.hit) continue;
            if (headY < -150 || headY > H + 150) continue;
            drawNote(c, cx, headY, n.lane, n.missed ? 0.35f : n.mustPress ? 1f : 0.5f);
        }

        // ---- popups de julgamento
        for (Popup p : popups) {
            Assets.Img im = img(p.img);
            float a = p.t < 0.6f ? 1f : Math.max(0f, 1f - (p.t - 0.6f) / 0.4f);
            float yy = 300 - Math.min(p.t, 0.3f) * 60;
            if (im != null) {
                pBmp.setAlpha((int) (255 * a));
                float w = im.w() * 0.6f, h = im.h() * 0.6f;
                rd.set(408, yy, 408 + w, yy + h);
                c.drawBitmap(im.bmp, null, rd, pBmp);
                pBmp.setAlpha(255);
            } else {
                text(c, p.img.toUpperCase(Locale.ROOT), 480, yy + 40, 36, Color.WHITE, Paint.Align.CENTER, fHud, true);
            }
            if (p.combo >= 10) text(c, String.valueOf(p.combo), 480, yy + 120, 44, Color.argb((int) (255 * a), 255, 255, 255), Paint.Align.CENTER, fHud, true);
        }
        c.restore();
    }

    private void drawIcon(Canvas c, String name, float left, float cy, boolean player, int color) {
        float size = 150 * iconBump;
        Assets.Img im = icon(name);
        float top = cy - size / 2f;
        if (im == null) {
            pFill.setColor(color);
            c.drawCircle(left + size / 2f, cy, size * 0.35f, pFill);
            text(c, player ? "BF" : "OP", left + size / 2f, cy + 12, 34, Color.WHITE, Paint.Align.CENTER, fHud, true);
            return;
        }
        int fw = im.bmp.getWidth(), fh = im.bmp.getHeight();
        boolean two = fw > fh * 1.5f;
        boolean losing = player ? health < 0.4f : health > 1.6f;
        int sx = two && losing ? fw / 2 : 0;
        rs.set(sx, 0, sx + (two ? fw / 2 : fw), fh);
        rd.set(left, top, left + size, top + size);
        c.save();
        if (player) c.scale(-1, 1, left + size / 2f, cy); // icones sao desenhados virados pra direita
        c.drawBitmap(im.bmp, rs, rd, pBmp);
        c.restore();
    }

    private void drawFrame(Canvas c, Atlas a, Atlas.Frame f, float cx, float cy, float s, float alpha) {
        float k = a.img.k;
        rs.set(Math.round(f.x * k), Math.round(f.y * k), Math.round((f.x + f.w) * k), Math.round((f.y + f.h) * k));
        float l = cx + (f.offX() - f.boxW() / 2f) * s, t = cy + (f.offY() - f.boxH() / 2f) * s;
        rd.set(l, t, l + f.w * s, t + f.h * s);
        pBmp.setAlpha((int) (255 * alpha));
        c.drawBitmap(a.img.bmp, rs, rd, pBmp);
        pBmp.setAlpha(255);
    }

    private static int withA(int color, float a) {
        return (Math.round(((color >>> 24) & 0xFF) * a) << 24) | (color & 0x00FFFFFF);
    }

    private void drawStrum(Canvas c, float cx, float cy, int lane, boolean glowing, boolean pressed, float alpha) {
        if (noteAtlas != null) {
            Atlas.Frame f = glowing ? fConf[lane] : pressed ? fPress[lane] : null;
            if (f == null) f = fStrum[lane];
            if (f != null) { drawFrame(c, noteAtlas, f, cx, cy, 0.7f, alpha); return; }
        }
        arrowPath(lane, NOTE / 2f);
        c.save();
        c.translate(cx, cy);
        if (glowing) {
            pFill.setColor(withA(LANE_COLOR[lane], alpha));
            c.drawPath(arrow, pFill);
        } else {
            pFill.setColor(withA(pressed ? 0x88FFFFFF : 0x33FFFFFF, alpha));
            c.drawPath(arrow, pFill);
        }
        pFill.setStyle(Paint.Style.STROKE); pFill.setStrokeWidth(4);
        pFill.setColor(withA(glowing ? Color.WHITE : 0xAAFFFFFF, alpha));
        c.drawPath(arrow, pFill);
        pFill.setStyle(Paint.Style.FILL);
        c.restore();
    }

    private void drawNote(Canvas c, float cx, float cy, int lane, float alpha) {
        if (noteAtlas != null) {
            Atlas.Frame f = fNote[lane];
            if (f != null) { drawFrame(c, noteAtlas, f, cx, cy, 0.7f, alpha); return; }
        }
        arrowPath(lane, NOTE / 2f);
        c.save();
        c.translate(cx, cy);
        int a = (int) (255 * alpha);
        pFill.setColor((LANE_COLOR[lane] & 0x00FFFFFF) | (a << 24));
        c.drawPath(arrow, pFill);
        pFill.setStyle(Paint.Style.STROKE); pFill.setStrokeWidth(5);
        pFill.setColor(Color.argb(a, 0, 0, 0));
        c.drawPath(arrow, pFill);
        pFill.setStyle(Paint.Style.FILL);
        c.restore();
    }

    private static final float[][] ARROW_PTS = {{0, -1}, {1, 0}, {0.45f, 0}, {0.45f, 1}, {-0.45f, 1}, {-0.45f, 0}, {-1, 0}};

    /** seta apontando pra cima, girada conforme a lane (0=esq,1=baixo,2=cima,3=dir); fica em cache em `arrow` */
    private void arrowPath(int lane, float r) {
        int key = lane * 10000 + Math.round(r * 4f);
        Path p = arrowCache.get(key);
        if (p == null) {
            p = new Path();
            double ang = lane == 0 ? -Math.PI / 2 : lane == 1 ? Math.PI : lane == 2 ? 0 : Math.PI / 2;
            float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            for (int i = 0; i < ARROW_PTS.length; i++) {
                float x = ARROW_PTS[i][0] * r, y = ARROW_PTS[i][1] * r;
                float rx = x * cs - y * sn, ry = x * sn + y * cs;
                if (i == 0) p.moveTo(rx, ry); else p.lineTo(rx, ry);
            }
            p.close();
            arrowCache.put(key, p);
        }
        arrow = p;
    }
}
