package com.sonimod.build36;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.os.Build;
import android.os.Process;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

/** Superficie de desenho + thread do loop principal. */
public final class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    /** no build "otimizado" a superficie e limitada a ~720p e o sistema estica pra tela (bem menos pixels pra pintar) */
    private static final float OPT_MAX_HEIGHT = 720f;

    private final Game game;
    private Thread thread;
    private volatile boolean running;
    private int fixedW, fixedH;
    private final Matrix touchMatrix = new Matrix();
    private boolean scaledTouch;

    public GameView(Context ctx, Game game) {
        super(ctx);
        this.game = game;
        getHolder().addCallback(this);
        setFocusable(true);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (!Game.OPT || w <= 0 || h <= 0) return;
        float s = Math.min(1f, OPT_MAX_HEIGHT / Math.min(w, h));
        int fw = Math.round(w * s), fh = Math.round(h * s);
        if (fw != fixedW || fh != fixedH) {
            fixedW = fw; fixedH = fh;
            if (s < 1f) getHolder().setFixedSize(fw, fh); else getHolder().setSizeFromLayout();
        }
        scaledTouch = s < 1f;
        touchMatrix.setScale(fw / (float) w, fh / (float) h);
    }

    @Override public void surfaceCreated(SurfaceHolder h) {
        running = true;
        thread = new Thread(this, "game-loop");
        thread.start();
    }

    @Override public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }

    @Override public void surfaceDestroyed(SurfaceHolder h) {
        running = false;
        game.pause();
        try { if (thread != null) thread.join(1000); } catch (InterruptedException ignored) { }
        thread = null;
    }

    @Override public void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
        long last = System.nanoTime();
        SurfaceHolder holder = getHolder();
        while (running) {
            long now = System.nanoTime();
            float dt = (now - last) / 1e9f;
            last = now;
            game.update(dt);
            Canvas c = null;
            try {
                c = Build.VERSION.SDK_INT >= 26 ? holder.lockHardwareCanvas() : holder.lockCanvas();
                // usa o tamanho real da superficie (no otimizado ele e menor que a view)
                if (c != null) game.draw(c, c.getWidth(), c.getHeight());
            } catch (Exception ignored) {
            } finally {
                if (c != null) {
                    try { holder.unlockCanvasAndPost(c); } catch (Exception ignored) { }
                }
            }
            if (c == null) {
                try { Thread.sleep(8); } catch (InterruptedException ignored) { }
            }
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (scaledTouch) e.transform(touchMatrix);   // toque em px da view -> px da superficie menor
        game.touch(e);
        return true;
    }
}
