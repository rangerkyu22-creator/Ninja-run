package com.kazz.ninjarun;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

public class MainActivity extends Activity {
    GameView gv;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        gv = new GameView(this);
        setContentView(gv);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (gv != null) gv.release();
    }

    static class Snd {
        static final int RATE = 22050;
        AudioTrack t;

        Snd(float f0, float f1, float dur, float vol, float noise) {
            try {
                int n = (int) (RATE * dur);
                short[] d = new short[n];
                Random r = new Random();
                double ph = 0;
                for (int i = 0; i < n; i++) {
                    float k = i / (float) n;
                    float f = f0 + (f1 - f0) * k;
                    ph += 2 * Math.PI * f / RATE;
                    double s = Math.sin(ph) * (1 - noise) + (r.nextFloat() * 2 - 1) * noise;
                    double env = (1 - k) * Math.min(1f, i / 200f);
                    d[i] = (short) (s * env * vol * 32000);
                }
                t = new AudioTrack(AudioManager.STREAM_MUSIC, RATE,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        n * 2, AudioTrack.MODE_STATIC);
                t.write(d, 0, n);
            } catch (Exception e) { t = null; }
        }

        void play() {
            try {
                if (t == null) return;
                t.stop();
                t.reloadStaticData();
                t.play();
            } catch (Exception e) { }
        }

        void release() {
            try { if (t != null) t.release(); } catch (Exception e) { }
        }
    }

    static class GameView extends View {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path path = new Path();
        Random rnd = new Random();
        ArrayList<float[]> obs = new ArrayList<>();
        Snd jumpSnd, landSnd, fallSnd;
        float W, H, u, groundY, px, py, vy, speed, dist, spawn, intro;
        int jumps, best, phase;
        boolean over;
        long last, overAt;

        GameView(Context c) {
            super(c);
            jumpSnd = new Snd(300, 850, 0.16f, 0.5f, 0.05f);
            landSnd = new Snd(140, 60, 0.09f, 0.45f, 0.2f);
            fallSnd = new Snd(420, 70, 0.55f, 0.6f, 0.3f);
        }

        void release() {
            jumpSnd.release(); landSnd.release(); fallSnd.release();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            W = w; H = h; u = H / 10f; groundY = H * 0.82f; px = W * 0.18f;
            reset();
            phase = 0; intro = 0;
        }

        void reset() {
            obs.clear();
            py = groundY; vy = 0; jumps = 0; dist = 0; spawn = 1.2f;
            over = false; last = 0;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
            if (phase == 0) {
                if (intro > 1f) { phase = 1; reset(); }
                return true;
            }
            if (over) {
                if (System.currentTimeMillis() - overAt > 500) reset();
            } else if (jumps < 2) {
                vy = -u * 18f;
                jumps++;
                jumpSnd.play();
            }
            return true;
        }

        void addObstacle() {
            int t = rnd.nextInt(3);
            float x = W + u;
            if (t == 0) obs.add(new float[]{0, x, groundY - u, 0.9f * u, u});
            else if (t == 1) obs.add(new float[]{1, x, groundY - 1.6f * u, 0.8f * u, 1.6f * u});
            else obs.add(new float[]{2, x, groundY - 3.1f * u, u, u});
        }

        void update(float dt) {
            speed = u * Math.min(16f, 9f + dist / u / 40f);
            dist += speed * dt;
            boolean wasAir = py < groundY;
            vy += u * 55f * dt;
            py += vy * dt;
            if (py >= groundY) {
                py = groundY; vy = 0; jumps = 0;
                if (wasAir) landSnd.play();
            }

            spawn -= dt;
            if (spawn <= 0) { addObstacle(); spawn = 0.9f + rnd.nextFloat(); }

            float l = px + 0.2f * u, r = px + 0.7f * u;
            float t = py - 1.4f * u, bt = py - 0.05f * u;
            float m = 0.1f * u;
            Iterator<float[]> it = obs.iterator();
            while (it.hasNext()) {
                float[] o = it.next();
                o[1] -= speed * dt;
                if (o[1] + o[3] < 0) { it.remove(); continue; }
                if (!over && r > o[1] + m && l < o[1] + o[3] - m && bt > o[2] + m && t < o[2] + o[4] - m) {
                    over = true;
                    overAt = System.currentTimeMillis();
                    best = Math.max(best, (int) (dist / u));
                    fallSnd.play();
                }
            }
        }

        void drawIntro(Canvas c, float dt) {
            intro += dt;
            float total = 3.2f;
            if (intro >= total) { phase = 1; reset(); return; }
            float a = 1f;
            if (intro < 0.8f) a = intro / 0.8f;
            else if (intro > total - 0.5f) a = (total - intro) / 0.5f;
            int al = (int) (255 * Math.max(0f, Math.min(1f, a)));

            c.drawColor(0xFF0B0F1E);

            float cx = W / 2f, cy = H * 0.32f, rr = u * 0.9f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFD0D0D0);
            p.setAlpha(al);
            c.save();
            c.rotate(intro * 360f, cx, cy);
            c.drawRect(cx - rr, cy - rr * 0.25f, cx + rr, cy + rr * 0.25f, p);
            c.drawRect(cx - rr * 0.25f, cy - rr, cx + rr * 0.25f, cy + rr, p);
            c.restore();
            p.setColor(0xFF0B0F1E);
            c.drawCircle(cx, cy, rr * 0.15f, p);

            p.setFakeBoldText(true);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTextSize(u * 1.3f);
            String s1 = "KAZZ ", s2 = "PROJECT";
            float w1 = p.measureText(s1), w2 = p.measureText(s2);
            float x0 = cx - (w1 + w2) / 2f, ty = H * 0.62f;
            p.setColor(0xFFE53935);
            p.setAlpha(al);
            c.drawText(s1, x0, ty, p);
            p.setColor(0xFFFFFFFF);
            p.setAlpha(al);
            c.drawText(s2, x0 + w1, ty, p);
            p.setFakeBoldText(false);

            float lineW = (w1 + w2) * Math.min(1f, intro / 1.5f);
            p.setColor(0xFFE53935);
            p.setAlpha(al);
            c.drawRect(cx - lineW / 2f, ty + u * 0.3f, cx + lineW / 2f, ty + u * 0.38f, p);

            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(u * 0.45f);
            p.setColor(0xFFAAAAAA);
            p.setAlpha(al);
            c.drawText("presents  -  Ninja Run", cx, ty + u * 1.1f, p);
            p.setAlpha(255);
        }

        @Override
        protected void onDraw(Canvas c) {
            long now = System.nanoTime();
            float dt = last == 0 ? 0.016f : Math.min(0.033f, (now - last) / 1e9f);
            last = now;

            if (phase == 0) {
                drawIntro(c, dt);
                postInvalidateOnAnimation();
                return;
            }

            if (!over) update(dt);

            c.drawColor(Color.parseColor("#1b2440"));
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.parseColor("#f2e9c9"));
            c.drawCircle(W * 0.8f, H * 0.2f, u * 1.1f, p);
            p.setColor(Color.parseColor("#4a3326"));
            c.drawRect(0, groundY, W, H, p);
            p.setColor(Color.parseColor("#6b4a35"));
            float off = dist % (u * 2);
            for (float x = -off; x < W; x += u * 2) {
                c.drawRect(x, groundY, x + u, groundY + u * 0.25f, p);
            }

            for (float[] o : obs) {
                if (o[0] == 0) {
                    p.setColor(Color.parseColor("#b0b0b0"));
                    path.reset();
                    path.moveTo(o[1], o[2] + o[4]);
                    path.lineTo(o[1] + o[3] / 2f, o[2]);
                    path.lineTo(o[1] + o[3], o[2] + o[4]);
                    path.close();
                    c.drawPath(path, p);
                } else if (o[0] == 1) {
                    p.setColor(Color.parseColor("#8a5a3a"));
                    c.drawRect(o[1], o[2], o[1] + o[3], o[2] + o[4], p);
                } else {
                    float cx = o[1] + o[3] / 2f, cy = o[2] + o[4] / 2f, rr = o[3] / 2f;
                    p.setColor(Color.parseColor("#d0d0d0"));
                    c.save();
                    c.rotate(dist * 0.5f, cx, cy);
                    c.drawRect(cx - rr, cy - rr * 0.25f, cx + rr, cy + rr * 0.25f, p);
                    c.drawRect(cx - rr * 0.25f, cy - rr, cx + rr * 0.25f, cy + rr, p);
                    c.restore();
                    p.setColor(Color.parseColor("#1b2440"));
                    c.drawCircle(cx, cy, rr * 0.15f, p);
                }
            }

            float ph = (float) Math.sin(dist / (u * 0.5f));
            boolean air = py < groundY;
            p.setColor(Color.parseColor("#111111"));
            float legA = air ? 0.1f : 0.2f * ph;
            c.drawRect(px + 0.2f * u + legA * u, py - 0.5f * u, px + 0.4f * u + legA * u, py, p);
            c.drawRect(px + 0.5f * u - legA * u, py - 0.5f * u, px + 0.7f * u - legA * u, py, p);
            c.drawRect(px + 0.1f * u, py - 1.1f * u, px + 0.8f * u, py - 0.45f * u, p);
            c.drawCircle(px + 0.5f * u, py - 1.25f * u, 0.35f * u, p);
            p.setColor(Color.parseColor("#e53935"));
            c.drawRect(px + 0.15f * u, py - 1.38f * u, px + 0.85f * u, py - 1.22f * u, p);
            p.setStrokeWidth(u * 0.12f);
            c.drawLine(px + 0.2f * u, py - 1.3f * u, px - 0.5f * u, py - 1.1f * u - ph * 0.15f * u, p);
            p.setColor(Color.WHITE);
            c.drawRect(px + 0.55f * u, py - 1.32f * u, px + 0.8f * u, py - 1.26f * u, p);

            p.setColor(Color.WHITE);
            p.setTextSize(u * 0.6f);
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText("Skor: " + (int) (dist / u), u * 0.4f, u * 0.9f, p);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText("Terbaik: " + best, W - u * 0.4f, u * 0.9f, p);
            p.setTextAlign(Paint.Align.CENTER);
            if (over) {
                p.setTextSize(u * 1.2f);
                c.drawText("GAME OVER", W / 2f, H * 0.4f, p);
                p.setTextSize(u * 0.55f);
                c.drawText("Ketuk untuk main lagi", W / 2f, H * 0.4f + u * 0.9f, p);
            } else if (dist < u * 15) {
                p.setTextSize(u * 0.5f);
                c.drawText("Ketuk = lompat (bisa 2x di udara)", W / 2f, H * 0.4f, p);
            }
            postInvalidateOnAnimation();
        }
    }
    }
