package com.sonimod.build36;

import android.content.Context;
import android.graphics.Canvas;
import android.os.Build;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

/** Superficie de desenho + thread do loop principal. */
public final class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    private final Game game;
    private Thread thread;
    private volatile boolean running;

    public GameView(Context ctx, Game game) {
        super(ctx);
        this.game = game;
        getHolder().addCallback(this);
        setFocusable(true);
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
                if (c != null) game.draw(c, getWidth(), getHeight());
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
        game.touch(e);
        return true;
    }
}
