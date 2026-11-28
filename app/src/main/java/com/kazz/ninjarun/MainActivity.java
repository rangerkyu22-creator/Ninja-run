package com.kazz.ninjarun;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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
    protected void onPause() {
        super.onPause();
        if (gv != null) gv.onPauseGame();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (gv != null) gv.release();
    }

    @Override
    public void onBackPressed() {
        if (gv == null || !gv.back()) super.onBackPressed();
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

    static class Ob {
        int type;
        float x, y, w, h, vx;
        boolean counted;
    }

    static class Btn {
        float x, y, w, h;
        int id;
    }

    static class GameView extends View {
        static final int PH_INTRO = 0, PH_MENU = 1, PH_PLAY = 2, PH_MISS = 3, PH_SHOP = 4, PH_SET = 5;
        static final int B_PLAY = 1, B_MISS = 2, B_SHOP = 3, B_SET = 4, B_EXIT = 5, B_BACK = 6,
                B_AGAIN = 7, B_MENU = 8, B_PAUSE = 9, B_SND = 10, B_RESET = 11;

        static final int[] SHIRT = {0xFFE53935, 0xFF37474F, 0xFF1E88E5, 0xFF2E7D32};
        static final int[] PANTS = {0xFF2B2B2B, 0xFF111111, 0xFF1A237E, 0xFF1B3A1B};
        static final int[] BAND = {0xFFFFFFFF, 0xFFE53935, 0xFFFFEB3B, 0xFFFFFFFF};
        static final String[] SKIN_NAME = {"Kazz", "Shadow", "Samurai", "Naga"};
        static final int[] SKIN_PRICE = {0, 150, 300, 500};
        static final int SKINTONE = 0xFFE0AC69;

        static final String[] M_NAME = {
                "Pelari: lari total 3000 m",
                "Kolektor: 100 koin",
                "Pelompat: lewati 15 jurang",
                "Lincah: lolos 60 rintangan",
                "Jarak jauh: 600 m sekali main",
                "Rajin: main 10 kali"};
        static final int[] M_TARGET = {3000, 100, 15, 60, 600, 10};
        static final int[] M_REWARD = {100, 100, 120, 120, 200, 80};

        Activity act;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Path path = new Path();
        RectF rf = new RectF();
        Random rnd = new Random();
        ArrayList<Ob> obs = new ArrayList<>();
        Btn[] pool = new Btn[64];
        int nb;
        Snd sJump, sLand, sHit, sCoin, sSlide, sClick, sWin;
        SharedPreferences sp;

        int coins, best, totDist, totCoins, totPits, totPassed, games, owned, skin, claimed;
        boolean snd;

        float W, H, u, groundY, px, py, vy, speed, dist, spawnD, intro, inv, t, runPh, toastT, resetT;
        float[] stX = new float[32], stY = new float[32];
        int jumps, phase, lives, runCoins, runPits, runPassed;
        boolean over, sliding, wantSlide, paused, air, newBest;
        String toast = "";
        long last, overAt;

        GameView(Context c) {
            super(c);
            act = (Activity) c;
            sp = c.getSharedPreferences("kazz", Context.MODE_PRIVATE);
            load();
            sJump = new Snd(300, 850, 0.16f, 0.5f, 0.05f);
            sLand = new Snd(140, 60, 0.09f, 0.45f, 0.2f);
            sHit = new Snd(420, 70, 0.55f, 0.6f, 0.3f);
            sCoin = new Snd(900, 1500, 0.12f, 0.35f, 0f);
            sSlide = new Snd(600, 200, 0.25f, 0.3f, 0.7f);
            sClick = new Snd(500, 520, 0.05f, 0.3f, 0f);
            sWin = new Snd(500, 1200, 0.35f, 0.4f, 0f);
            phase = PH_INTRO;
        }

        void load() {
            coins = sp.getInt("coins", 0);
            best = sp.getInt("best", 0);
            totDist = sp.getInt("dist", 0);
            totCoins = sp.getInt("coinTotal", 0);
            totPits = sp.getInt("pits", 0);
            totPassed = sp.getInt("passed", 0);
            games = sp.getInt("games", 0);
            owned = sp.getInt("owned", 1);
            skin = sp.getInt("skin", 0);
            claimed = sp.getInt("claimed", 0);
            snd = sp.getBoolean("snd", true);
        }

        void save() {
            sp.edit().putInt("coins", coins).putInt("best", best).putInt("dist", totDist)
                    .putInt("coinTotal", totCoins).putInt("pits", totPits).putInt("passed", totPassed)
                    .putInt("games", games).putInt("owned", owned).putInt("skin", skin)
                    .putInt("claimed", claimed).putBoolean("snd", snd).apply();
        }

        void release() {
            sJump.release(); sLand.release(); sHit.release(); sCoin.release();
            sSlide.release(); sClick.release(); sWin.release();
        }

        void play(Snd s) { if (snd) s.play(); }

        void toast(String s) { toast = s; toastT = 1.8f; }

        int prog(int i) {
            switch (i) {
                case 0: return totDist;
                case 1: return totCoins;
                case 2: return totPits;
                case 3: return totPassed;
                case 4: return best;
                default: return games;
            }
        }

        void onPauseGame() {
            if (phase == PH_PLAY && !over) { paused = true; wantSlide = false; }
            save();
        }

        boolean back() {
            if (phase == PH_MENU) return false;
            if (phase == PH_PLAY && !over) endRun();
            phase = PH_MENU;
            return true;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            W = w; H = h; u = H / 10f; groundY = H * 0.82f; px = W * 0.2f; py = groundY;
            Random r = new Random(7);
            for (int i = 0; i < stX.length; i++) {
                stX[i] = r.nextFloat() * W;
                stY[i] = r.nextFloat() * H * 0.45f;
            }
        }

        void startRun() {
            obs.clear();
            py = groundY; vy = 0; jumps = 0; dist = 0; spawnD = u * 8f; lives = 3; inv = 0;
            over = false; paused = false; runCoins = 0; runPits = 0; runPassed = 0;
            sliding = false; wantSlide = false; air = false; newBest = false;
            last = 0; phase = PH_PLAY;
        }

        void endRun() {
            if (over) return;
            over = true;
            overAt = System.currentTimeMillis();
            int sc = (int) (dist / u);
            newBest = sc > best;
            if (newBest) best = sc;
            coins += runCoins; totCoins += runCoins; totDist += sc;
            totPits += runPits; totPassed += runPassed; games++;
            sliding = false; wantSlide = false;
            save();
        }

        void loseLife(boolean fall) {
            lives--;
            play(sHit);
            if (lives <= 0) { endRun(); return; }
            inv = 1.6f;
            if (fall) {
                py = groundY; vy = 0; air = false; jumps = 0;
                for (int i = obs.size() - 1; i >= 0; i--) {
                    if (obs.get(i).x < px + 9f * u) obs.remove(i);
                }
                spawnD = Math.max(spawnD, u * 4f);
            }
        }

        void jump() {
            if (jumps < 2) {
                vy = -u * 18f;
                jumps++;
                play(sJump);
            }
        }

        boolean overPit() {
            for (int i = 0; i < obs.size(); i++) {
                Ob o = obs.get(i);
                if (o.type == 4 && px > o.x + 0.35f * u && px < o.x + o.w - 0.35f * u) return true;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
                int i = e.getActionIndex();
                float x = e.getX(i), y = e.getY(i);
                if (hitBtn(x, y)) return true;
                if (phase == PH_INTRO) {
                    if (intro > 1f) phase = PH_MENU;
                } else if (phase == PH_PLAY) {
                    if (paused) {
                        paused = false; last = 0;
                    } else if (!over) {
                        if (x < W / 2f) jump();
                        else if (air) vy = Math.max(vy, u * 24f);
                    }
                }
            }
            if (phase == PH_PLAY && !over && !paused) {
                boolean s = false;
                if (a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL) {
                    for (int i = 0; i < e.getPointerCount(); i++) {
                        if (a == MotionEvent.ACTION_POINTER_UP && i == e.getActionIndex()) continue;
                        if (e.getX(i) >= W / 2f) s = true;
                    }
                }
                wantSlide = s;
            }
            return true;
        }

        boolean hitBtn(float x, float y) {
            for (int i = nb - 1; i >= 0; i--) {
                Btn b = pool[i];
                if (x >= b.x && x <= b.x + b.w && y >= b.y && y <= b.y + b.h) {
                    if (phase == PH_PLAY && over && System.currentTimeMillis() - overAt < 400) return true;
                    play(sClick);
                    onButton(b.id);
                    return true;
                }
            }
            return false;
        }

        void onButton(int id) {
            if (id >= 20 && id < 26) { claim(id - 20); return; }
            if (id >= 30 && id < 34) { buyOrSelect(id - 30); return; }
            switch (id) {
                case B_PLAY: startRun(); break;
                case B_MISS: phase = PH_MISS; break;
                case B_SHOP: phase = PH_SHOP; break;
                case B_SET: phase = PH_SET; break;
                case B_EXIT: act.finish(); break;
                case B_BACK: phase = PH_MENU; break;
                case B_AGAIN: startRun(); break;
                case B_MENU:
                    if (phase == PH_PLAY && !over) endRun();
                    phase = PH_MENU;
                    break;
                case B_PAUSE: paused = true; wantSlide = false; break;
                case B_SND: snd = !snd; save(); break;
                case B_RESET:
                    if (resetT > 0) {
                        coins = 0; best = 0; totDist = 0; totCoins = 0; totPits = 0;
                        totPassed = 0; games = 0; owned = 1; skin = 0; claimed = 0;
                        save(); resetT = 0; toast("Data direset");
                    } else {
                        resetT = 3f; toast("Ketuk sekali lagi untuk reset");
                    }
                    break;
            }
        }

        void claim(int i) {
            boolean done = prog(i) >= M_TARGET[i];
            boolean cl = (claimed & (1 << i)) != 0;
            if (cl) toast("Sudah diklaim");
            else if (!done) toast("Misi belum selesai");
            else {
                claimed |= 1 << i;
                coins += M_REWARD[i];
                save();
                play(sWin);
                toast("+" + M_REWARD[i] + " koin!");
            }
        }

        void buyOrSelect(int i) {
            boolean own = (owned & (1 << i)) != 0;
            if (own) { skin = i; save(); toast("Karakter dipakai"); }
            else if (coins >= SKIN_PRICE[i]) {
                coins -= SKIN_PRICE[i];
                owned |= 1 << i;
                skin = i;
                save();
                play(sWin);
                toast("Berhasil dibeli!");
            } else toast("Koin belum cukup");
        }

        void addCoin(float x, float y) {
            Ob o = new Ob();
            o.type = 9; o.x = x; o.y = y; o.w = 0.55f * u; o.h = 0.55f * u;
            obs.add(o);
        }

        void spawnWave(int sc) {
            int cnt = sc < 40 ? 2 : sc < 100 ? 3 : sc < 160 ? 4 : sc < 250 ? 5 : 7;
            int ty = rnd.nextInt(cnt);
            Ob o = new Ob();
            o.type = ty;
            o.x = W + u;
            switch (ty) {
                case 0:
                    int k = 1 + rnd.nextInt(sc >= 100 ? 3 : 2);
                    o.w = k * 0.8f * u; o.h = 0.85f * u; o.y = groundY - o.h;
                    break;
                case 1:
                    o.w = 0.8f * u; o.h = (1.4f + rnd.nextFloat() * 0.8f) * u; o.y = groundY - o.h;
                    break;
                case 2:
                    o.w = 2.2f * u; o.h = 0.6f * u; o.y = groundY - 1.55f * u;
                    break;
                case 3:
                    o.w = 0.8f * u; o.h = 0.8f * u; o.y = groundY - 1.7f * u; o.vx = 0.3f * speed;
                    break;
                case 4:
                    o.w = (2.4f + rnd.nextFloat()) * u + speed * 0.16f; o.y = groundY; o.h = H - groundY;
                    break;
                case 5:
                    o.w = u; o.h = u; o.y = groundY - u; o.vx = 0.4f * speed;
                    break;
                default:
                    o.w = 0.9f * u; o.h = 0.9f * u; o.y = groundY - 3.4f * u; o.vx = 0.25f * speed;
                    break;
            }
            obs.add(o);
            float diff = Math.min(1f, sc / 500f);
            float gapTime = 1.05f + rnd.nextFloat() * 0.7f - 0.3f * diff;
            if (ty == 6 || ty == 4) gapTime += 0.3f;
            float gap = speed * gapTime;
            spawnD = gap + o.w;
            if (ty == 4) {
                for (int i = 0; i < 3; i++) {
                    addCoin(o.x + o.w / 2f + (i - 1) * 0.9f * u, groundY - 2.6f * u);
                }
            } else if (rnd.nextInt(100) < 70) {
                float cx = o.x + o.w + gap * 0.15f;
                boolean high = rnd.nextBoolean();
                float cy = high ? groundY - 2.3f * u : groundY - 0.7f * u;
                for (int i = 0; i < 4; i++) {
                    float arc = high ? (float) Math.sin(i * Math.PI / 3.0) * 0.6f * u : 0f;
                    addCoin(cx + i * 0.9f * u, cy - arc);
                }
            }
        }

        void update(float dt) {
            int sc = (int) (dist / u);
            speed = u * Math.min(17f, 8.5f + sc / 70f);
            dist += speed * dt;
            if (inv > 0) inv -= dt;

            vy += u * 55f * dt;
            py += vy * dt;
            boolean land = vy >= 0 && py >= groundY && py < groundY + 0.6f * u && !overPit();
            if (land) {
                py = groundY; vy = 0;
                if (air) play(sLand);
                air = false; jumps = 0;
            } else air = true;
            boolean ns = wantSlide && !air;
            if (ns && !sliding) play(sSlide);
            sliding = ns;

            if (py > H + u) {
                loseLife(true);
                if (over) return;
            }

            float l = px - 0.22f * u, r = px + 0.22f * u;
            float bt = py - 0.05f * u;
            float tp = py - (sliding ? 0.75f * u : 1.65f * u);
            Iterator<Ob> it = obs.iterator();
            while (it.hasNext()) {
                Ob o = it.next();
                o.x -= (speed + o.vx) * dt;
                if (o.x + o.w < -u) { it.remove(); continue; }
                if (o.type == 9) {
                    if (r > o.x && l < o.x + o.w && bt > o.y && tp < o.y + o.h) {
                        it.remove();
                        runCoins++;
                        play(sCoin);
                    }
                    continue;
                }
                if (o.type == 4) {
                    if (!o.counted && o.x + o.w < px - 0.3f * u) { o.counted = true; runPits++; }
                    continue;
                }
                if (!o.counted && o.x + o.w < px - 0.4f * u) { o.counted = true; runPassed++; }
                if (inv <= 0 && !over) {
                    float m = 0.1f * u;
                    if (r > o.x + m && l < o.x + o.w - m && bt > o.y + m && tp < o.y + o.h - m) {
                        o.counted = true;
                        loseLife(false);
                        if (over) return;
                    }
                }
            }

            spawnD -= speed * dt;
            if (spawnD <= 0) spawnWave(sc);
        }

        void txt(Canvas c, String s, float x, float y, float size, int col, Paint.Align al, boolean bold) {
            p.setStyle(Paint.Style.FILL);
            p.setTextSize(size);
            p.setColor(col);
            p.setTextAlign(al);
            p.setFakeBoldText(bold);
            c.drawText(s, x, y, p);
            p.setFakeBoldText(false);
        }

        void reg(int id, float x, float y, float w, float h) {
            Btn b = pool[nb];
            if (b == null) { b = new Btn(); pool[nb] = b; }
            nb++;
            b.x = x; b.y = y; b.w = w; b.h = h; b.id = id;
        }

        void btn(Canvas c, String label, int id, float x, float y, float w, float h, int fill) {
            reg(id, x, y, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(fill);
            c.drawRoundRect(x, y, x + w, y + h, h * 0.28f, h * 0.28f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(u * 0.05f);
            p.setColor(0x66FFFFFF);
            c.drawRoundRect(x, y, x + w, y + h, h * 0.28f, h * 0.28f, p);
            p.setStyle(Paint.Style.FILL);
            txt(c, label, x + w / 2f, y + h / 2f + h * 0.17f, h * 0.46f, 0xFFFFFFFF, Paint.Align.CENTER, true);
        }

        void coinIcon(Canvas c, float cx, float cy, float r) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFC107);
            c.drawCircle(cx, cy, r, p);
            p.setColor(0xFFFFE082);
            c.drawCircle(cx, cy, r * 0.6f, p);
        }

        void coinsTop(Canvas c) {
            String s = "" + coins;
            p.setTextSize(u * 0.65f);
            float tw = p.measureText(s);
            txt(c, s, W - u * 0.5f, u * 1.0f, u * 0.65f, 0xFFFFFFFF, Paint.Align.RIGHT, true);
            coinIcon(c, W - u * 0.5f - tw - u * 0.45f, u * 0.78f, u * 0.28f);
        }

        void heart(Canvas c, float cx, float cy, float s, int col) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
            c.drawCircle(cx - 0.25f * s, cy - 0.15f * s, 0.3f * s, p);c.drawCircle(cx + 0.25f * s, cy - 0.15f * s, 0.3f * s, p);
            path.reset();
            path.moveTo(cx - 0.52f * s, cy - 0.02f * s);
            path.lineTo(cx + 0.52f * s, cy - 0.02f * s);
            path.lineTo(cx, cy + 0.62f * s);
            path.close();
            c.drawPath(path, p);
        }

        void ridge(Canvas c, float off, float amp, float freq, int col) {
            path.reset();
            path.moveTo(0, groundY);
            for (float x = 0; x <= W + u; x += u * 0.8f) {
                float wx = x + off;
                float yy = groundY - u * (amp + 0.9f * (float) Math.sin(wx / (u * freq))
                        + 0.5f * (float) Math.sin(wx / (u * freq * 0.43f)));
                path.lineTo(x, yy);
            }
            path.lineTo(W + u, groundY);
            path.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
            c.drawPath(path, p);
        }

        void drawBg(Canvas c, float sc) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF0F1630);
            c.drawRect(0, 0, W, H, p);
            p.setColor(0xFF18234A);
            c.drawRect(0, H * 0.32f, W, groundY, p);
            p.setColor(0xFF22305E);
            c.drawRect(0, H * 0.5f, W, groundY, p);
            p.setColor(0xFFFFFFFF);
            for (int i = 0; i < stX.length; i++) {
                float tw = 0.5f + 0.5f * (float) Math.sin(t * 2f + i);
                p.setAlpha((int) (120 + 100 * tw));
                float s = u * 0.05f;
                c.drawRect(stX[i], stY[i], stX[i] + s, stY[i] + s, p);
            }
            p.setAlpha(255);
            p.setColor(0xFFF2E9C9);
            c.drawCircle(W * 0.82f, H * 0.17f, u * 0.95f, p);
            p.setColor(0xFF0F1630);
            c.drawCircle(W * 0.82f + u * 0.4f, H * 0.17f - u * 0.15f, u * 0.85f, p);

            ridge(c, sc * 0.05f, 2.4f, 3.3f, 0xFF1B2A58);
            ridge(c, sc * 0.12f, 1.4f, 2.1f, 0xFF15204A);

            float sp3 = u * 3.4f;
            float shift = sc * 0.35f;
            float o = shift % sp3;
            int base = (int) Math.floor(shift / sp3);
            p.setColor(0xFF0D1830);
            for (int i = -1; i * sp3 - o < W + sp3; i++) {
                float x = i * sp3 - o;
                int n = base + i;
                int v = ((n * 7) % 3 + 3) % 3;
                float h = u * (2.2f + 0.5f * v);
                c.drawRect(x - 0.08f * u, groundY - 0.6f * u, x + 0.08f * u, groundY, p);
                for (int j = 0; j < 3; j++) {
                    float yb = groundY - 0.5f * u - j * h * 0.28f;
                    float half = u * (0.75f - 0.18f * j);
                    path.reset();
                    path.moveTo(x - half, yb);
                    path.lineTo(x, yb - h * 0.4f);
                    path.lineTo(x + half, yb);
                    path.close();
                    c.drawPath(path, p);
                }
            }

            p.setColor(0xFF4A3326);
            c.drawRect(0, groundY, W, H, p);
            p.setColor(0xFF3A281D);
            float off = sc % (u * 2.5f);
            for (float x = -off; x < W; x += u * 2.5f) {
                c.drawRect(x, groundY + u * 0.7f, x + u * 1.2f, groundY + u * 0.85f, p);
                c.drawRect(x + u * 0.6f, groundY + u * 1.3f, x + u * 1.6f, groundY + u * 1.45f, p);
            }
            p.setColor(0xFF2F6B3A);
            c.drawRect(0, groundY, W, groundY + u * 0.2f, p);

            if (phase == PH_PLAY) {
                for (int i = 0; i < obs.size(); i++) {
                    Ob q = obs.get(i);
                    if (q.type != 4) continue;
                    p.setColor(0xFF05070F);
                    c.drawRect(q.x, groundY, q.x + q.w, H, p);
                    p.setColor(0xFFE65100);
                    c.drawRect(q.x, H - u * 0.5f, q.x + q.w, H, p);
                    p.setColor(0xFFFFB300);
                    c.drawRect(q.x, H - u * 0.5f, q.x + q.w, H - u * 0.38f, p);
                }
            }
        }

        void star(Canvas c, float cx, float cy, float r, int col, float ang) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(col);
            path.reset();
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0 + ang;
                float rr = (i % 2 == 0) ? r : r * 0.32f;
                float x = cx + (float) Math.cos(a) * rr;
                float y = cy + (float) Math.sin(a) * rr;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            c.drawPath(path, p);
            p.setColor(0xFF222222);
            c.drawCircle(cx, cy, r * 0.14f, p);
        }

        void drawOb(Canvas c, Ob o) {
            p.setStyle(Paint.Style.FILL);
            switch (o.type) {
                case 0: {
                    int k = Math.max(1, Math.round(o.w / (0.8f * u)));
                    float sw = o.w / k;
                    for (int i = 0; i < k; i++) {
                        float x0 = o.x + i * sw;
                        p.setColor(0xFFC9CED6);
                        path.reset();
                        path.moveTo(x0, groundY);
                        path.lineTo(x0 + sw / 2f, o.y);
                        path.lineTo(x0 + sw, groundY);
                        path.close();
                        c.drawPath(path, p);
                        p.setColor(0xFFF1F4F8);
                        path.reset();
                        path.moveTo(x0, groundY);
                        path.lineTo(x0 + sw / 2f, o.y);
                        path.lineTo(x0 + sw / 2f, groundY);
                        path.close();
                        c.drawPath(path, p);
                    }
                    break;
                }
                case 1: {
                    p.setColor(0xFF8A5A3A);
                    c.drawRect(o.x, o.y, o.x + o.w, o.y + o.h, p);
                    p.setColor(0xFF6B4429);
                    for (float yy = o.y + 0.45f * u; yy < o.y + o.h - 0.1f * u; yy += 0.45f * u) {
                        c.drawRect(o.x, yy, o.x + o.w, yy + 0.06f * u, p);
                    }
                    p.setColor(0xFF5A3720);
                    c.drawRect(o.x, o.y, o.x + 0.1f * u, o.y + o.h, p);
                    c.drawRect(o.x + o.w - 0.1f * u, o.y, o.x + o.w, o.y + o.h, p);
                    p.setColor(0xFFC9B79C);
                    c.drawCircle(o.x + 0.25f * u, o.y + 0.2f * u, 0.05f * u, p);
                    c.drawCircle(o.x + o.w - 0.25f * u, o.y + 0.2f * u, 0.05f * u, p);
                    break;
                }
                case 2: {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(0.08f * u);
                    p.setColor(0xFF9AA0A6);
                    c.drawLine(o.x + 0.4f * u, 0, o.x + 0.4f * u, o.y + 0.1f * u, p);
                    c.drawLine(o.x + o.w - 0.4f * u, 0, o.x + o.w - 0.4f * u, o.y + 0.1f * u, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(0xFF7B4A2A);
                    rf.set(o.x, o.y, o.x + o.w, o.y + o.h);
                    c.drawRoundRect(rf, 0.25f * u, 0.25f * u, p);
                    p.setColor(0xFF5E3820);
                    c.drawRect(o.x + 0.4f * u, o.y + 0.18f * u, o.x + o.w - 0.4f * u, o.y + 0.24f * u, p);
                    p.setColor(0xFFB98A5A);
                    c.drawCircle(o.x + 0.3f * u, o.y + o.h / 2f, 0.2f * u, p);
                    c.drawCircle(o.x + o.w - 0.3f * u, o.y + o.h / 2f, 0.2f * u, p);
                    break;
                }
                case 3:
                case 6: {
                    float cx = o.x + o.w / 2f, cy = o.y + o.h / 2f, r = o.w / 2f;
                    p.setColor(0x44FFFFFF);
                    c.drawRect(cx + r, cy - 0.04f * u, cx + r + 1.4f * u, cy + 0.04f * u, p);
                    star(c, cx, cy, r, o.type == 3 ? 0xFFD7DCE3 : 0xFFFF7043, -t * 14f);
                    break;
                }
                case 5: {
                    float cx = o.x + o.w / 2f, cy = o.y + o.h / 2f, rr = o.w / 2f;
                    p.setColor(0xFFB0B6BF);
                    path.reset();
                    int n = 12;
                    for (int i = 0; i < n * 2; i++) {
                        double a = i * Math.PI / n - t * 9.0;
                        float r2 = (i % 2 == 0) ? rr : rr * 0.82f;
                        float x = cx + (float) Math.cos(a) * r2;
                        float y = cy + (float) Math.sin(a) * r2;
                        if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                    }
                    path.close();
                    c.drawPath(path, p);
                    p.setColor(0xFF7C838D);
                    c.drawCircle(cx, cy, rr * 0.5f, p);
                    p.setColor(0xFF3A3F47);
                    c.drawCircle(cx, cy, rr * 0.15f, p);
                    break;
                }
                case 9: {
                    float cx = o.x + o.w / 2f, cy = o.y + o.h / 2f, r = o.w / 2f;
                    float rw = r * (0.2f + 0.8f * Math.abs((float) Math.cos(t * 6f + o.x * 0.01f)));
                    p.setColor(0xFFFFC107);
                    rf.set(cx - rw, cy - r, cx + rw, cy + r);
                    c.drawOval(rf, p);
                    p.setColor(0xFFFFE082);
                    rf.set(cx - rw * 0.55f, cy - r * 0.6f, cx + rw * 0.55f, cy + r * 0.6f);
                    c.drawOval(rf, p);
                    break;
                }
                default:
                    break;
            }
        }

        void limb(Canvas c, float x0, float y0, float a1, float l1, float a2, float l2,
                  float wd, int col, int endCol, float endR) {
            float jx = x0 + (float) Math.sin(a1) * l1;
            float jy = y0 + (float) Math.cos(a1) * l1;
            float ex = jx + (float) Math.sin(a2) * l2;
            float ey = jy + (float) Math.cos(a2) * l2;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(wd);
            p.setColor(col);
            c.drawLine(x0, y0, jx, jy, p);
            c.drawLine(jx, jy, ex, ey, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(endCol);
            c.drawCircle(ex, ey, endR, p);
        }

        void drawHuman(Canvas c, float cx, float footY, float k, float ph, int state, int si, float shY) {
            float hx = cx, hy;
            if (state == 2) hy = footY - 0.28f * k;
            else if (state == 1) hy = footY - 0.95f * k;
            else hy = footY - 0.92f * k + (float) Math.abs(Math.sin(ph)) * 0.05f * k;
            int shirt = SHIRT[si], pants = PANTS[si], band = BAND[si];

            if (state != 2) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x55000000);
                rf.set(cx - 0.55f * k, shY - 0.06f * k, cx + 0.55f * k, shY + 0.08f * k);
                c.drawOval(rf, p);
            }

            float la1, la2, lb1, lb2, aa1, aa2, ab1, ab2;
            if (state == 0) {
                float s1 = (float) Math.sin(ph), s2 = (float) Math.sin(ph + Math.PI);
                float c1 = (float) Math.cos(ph), c2 = (float) Math.cos(ph + Math.PI);
                la1 = s1 * 0.95f; la2 = la1 - (0.3f + 0.9f * Math.max(0f, c1));
                lb1 = s2 * 0.95f; lb2 = lb1 - (0.3f + 0.9f * Math.max(0f, c2));
                aa1 = -s1 * 0.85f; aa2 = aa1 + 1.1f;
                ab1 = -s2 * 0.85f; ab2 = ab1 + 1.1f;
            } else if (state == 1) {
                la1 = 1.0f; la2 = -0.5f; lb1 = -0.4f; lb2 = -0.9f;
                aa1 = 2.4f; aa2 = 2.7f; ab1 = 1.9f; ab2 = 2.3f;
            } else {
                la1 = 0.1f; la2 = 0f; lb1 = 0.2f; lb2 = 0.1f;
                aa1 = 0.5f; aa2 = 1.0f; ab1 = 0.3f; ab2 = 0.8f;
            }

            c.save();
            if (state == 2) c.rotate(-78f, hx, hy);
            float sx = hx + 0.06f * k, sy = hy - 0.7f * k;

            limb(c, sx, sy, ab1, 0.4f * k, ab2, 0.4f * k, 0.16f * k, SKINTONE, SKINTONE, 0.1f * k);
            limb(c, hx, hy, lb1, 0.5f * k, lb2, 0.5f * k, 0.22f * k, pants, 0xFFEEEEEE, 0.13f * k);
              p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(0.44f * k);
            p.setColor(shirt);
            c.drawLine(hx, hy - 0.05f * k, sx, sy + 0.05f * k, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(band);
            c.drawRect(hx - 0.22f * k, hy - 0.1f * k, hx + 0.22f * k, hy, p);

            limb(c, hx, hy, la1, 0.5f * k, la2, 0.5f * k, 0.22f * k, pants, 0xFFEEEEEE, 0.13f * k);

            float hdx = sx + 0.07f * k, hdy = sy - 0.36f * k;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF1A1208);
            c.drawCircle(hdx - 0.04f * k, hdy - 0.03f * k, 0.27f * k, p);
            p.setColor(SKINTONE);
            c.drawCircle(hdx + 0.05f * k, hdy + 0.04f * k, 0.22f * k, p);
            p.setColor(0xFF111111);
            c.drawCircle(hdx + 0.14f * k, hdy + 0.01f * k, 0.035f * k, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(band);
            p.setStrokeWidth(0.09f * k);
            c.drawLine(hdx - 0.25f * k, hdy - 0.1f * k, hdx + 0.24f * k, hdy - 0.12f * k, p);
            p.setStrokeWidth(0.06f * k);
            float w1 = (float) Math.sin(t * 14f) * 0.1f * k;
            c.drawLine(hdx - 0.25f * k, hdy - 0.1f * k, hdx - 0.8f * k, hdy - 0.04f * k + w1, p);
            c.drawLine(hdx - 0.25f * k, hdy - 0.08f * k, hdx - 0.75f * k, hdy + 0.1f * k - w1, p);

            limb(c, sx, sy, aa1, 0.4f * k, aa2, 0.4f * k, 0.16f * k, SKINTONE, SKINTONE, 0.1f * k);
            c.restore();
            p.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onDraw(Canvas c) {
            long now = System.nanoTime();
            float dt = last == 0 ? 0.016f : Math.min(0.033f, (now - last) / 1e9f);
            last = now;
            t += dt;
            if (toastT > 0) toastT -= dt;
            if (resetT > 0) resetT -= dt;
            nb = 0;
            switch (phase) {
                case PH_INTRO: drawIntro(c, dt); break;
                case PH_MENU: drawMenu(c, dt); break;
                case PH_PLAY: drawPlay(c, dt); break;
                case PH_MISS: drawMissions(c); break;
                case PH_SHOP: drawShop(c, dt); break;
                default: drawSettings(c); break;
            }
            if (toastT > 0 && phase != PH_INTRO) {
                p.setTextSize(u * 0.5f);
                float tw = p.measureText(toast) + u * 1.2f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xDD000000);
                c.drawRoundRect(W / 2f - tw / 2f, H - u * 1.5f, W / 2f + tw / 2f, H - u * 0.5f,
                        u * 0.3f, u * 0.3f, p);
                txt(c, toast, W / 2f, H - u * 0.85f, u * 0.5f, 0xFFFFFFFF, Paint.Align.CENTER, false);
            }
            postInvalidateOnAnimation();
        }

        void drawIntro(Canvas c, float dt) {
            intro += dt;
            float total = 3.2f;
            if (intro >= total) { phase = PH_MENU; return; }
            float a = 1f;
            if (intro < 0.8f) a = intro / 0.8f;
            else if (intro > total - 0.5f) a = (total - intro) / 0.5f;
            int al = (int) (255 * Math.max(0f, Math.min(1f, a)));

            c.drawColor(0xFF0B0F1E);
            float cx = W / 2f, cy = H * 0.32f, rr = u * 0.9f;
            star(c, cx, cy, rr, 0xFFD0D0D0, intro * 6.28f);
            p.setAlpha(al);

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
            p.setStyle(Paint.Style.FILL);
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

        void drawMenu(Canvas c, float dt) {
            runPh += dt * 10f;
            drawBg(c, t * u * 5f);
            float lx = W * 0.27f;
            txt(c, "NINJA", lx, u * 2.7f, u * 1.8f, 0xFFFFFFFF, Paint.Align.CENTER, true);
            txt(c, "RUN", lx, u * 4.4f, u * 1.8f, 0xFFE53935, Paint.Align.CENTER, true);
            txt(c, "by KAZZ PROJECT", lx, u * 5.15f, u * 0.45f, 0xFFB0B6C8, Paint.Align.CENTER, false);
            drawHuman(c, lx, groundY, u * 0.8f, runPh, 0, skin, groundY);

            float bx = W * 0.56f, bw = W * 0.36f, bh = u * 1.15f, g = u * 0.22f, y = u * 1.4f;
            btn(c, "MAIN", B_PLAY, bx, y, bw, bh, 0xFFE53935); y += bh + g;
            btn(c, "MISI", B_MISS, bx, y, bw, bh, 0xFF1E88E5); y += bh + g;
            btn(c, "TOKO KARAKTER", B_SHOP, bx, y, bw, bh, 0xFF7B1FA2); y += bh + g;
            btn(c, "PENGATURAN", B_SET, bx, y, bw, bh, 0xFF546E7A); y += bh + g;
            btn(c, "KELUAR", B_EXIT, bx, y, bw, bh, 0xFF37474F);
            coinsTop(c);
            txt(c, "Rekor: " + best, W - u * 0.5f, u * 1.6f - u * 0.0f, u * 0.0f + u * 0.01f, 0x00000000, Paint.Align.RIGHT, false);
        }

        void drawPlay(Canvas c, float dt) {
            if (!paused && !over) {
                update(dt);
                runPh += dt * (speed / u) * 1.1f;
            }
            drawBg(c, dist);
            for (int i = 0; i < obs.size(); i++) drawOb(c, obs.get(i));

            int st = sliding ? 2 : (air ? 1 : 0);
            boolean show = !(inv > 0 && ((int) (t * 14f)) % 2 == 0);
            if (show) drawHuman(c, px, py, u * 0.75f, runPh, st, skin, groundY);

            for (int i = 0; i < 3; i++) {
                heart(c, u * 0.7f + i * u * 0.95f, u * 0.75f, u * 0.4f, i < lives ? 0xFFE53935 : 0x55FFFFFF);
            }
            txt(c, "Skor: " + (int) (dist / u), u * 0.4f, u * 1.95f, u * 0.6f, 0xFFFFFFFF, Paint.Align.LEFT, true);
            txt(c, "Rekor: " + best, u * 0.4f, u * 2.6f, u * 0.4f, 0xFFB0B6C8, Paint.Align.LEFT, false);
            String cs = "" + runCoins;
            p.setTextSize(u * 0.6f);
            float tw = p.measureText(cs);
            txt(c, cs, W - u * 0.5f, u * 0.95f, u * 0.6f, 0xFFFFFFFF, Paint.Align.RIGHT, true);
            coinIcon(c, W - u * 0.5f - tw - u * 0.4f, u * 0.75f, u * 0.25f);

            if (!over && !paused) {
                float bx = W / 2f - u * 0.5f, by = u * 0.25f;
                reg(B_PAUSE, bx, by, u, u);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x66000000);
                c.drawRoundRect(bx, by, bx + u, by + u, u * 0.2f, u * 0.2f, p);
                p.setColor(0xFFFFFFFF);
                c.drawRect(bx + u * 0.3f, by + u * 0.25f, bx + u * 0.43f, by + u * 0.75f, p);
                c.drawRect(bx + u * 0.57f, by + u * 0.25f, bx + u * 0.7f, by + u * 0.75f, p);
            }

            if (!over && !paused && dist < u * 20f) {
                txt(c, "KIRI = LOMPAT (2x)   |   KANAN = MELUNCUR / JATUH CEPAT",
                        W / 2f, u * 3.2f, u * 0.45f, 0xCCFFFFFF, Paint.Align.CENTER, true);
            }

            if (paused) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0x99000000);
                c.drawRect(0, 0, W, H, p);
                txt(c, "PAUSE", W / 2f, H * 0.38f, u * 1.2f, 0xFFFFFFFF, Paint.Align.CENTER, true);
                txt(c, "Ketuk layar untuk lanjut", W / 2f, H * 0.38f + u * 0.9f, u * 0.55f, 0xFFDDDDDD, Paint.Align.CENTER, false);
                btn(c, "KE MENU", B_MENU, W / 2f - W * 0.15f, u * 6.2f, W * 0.3f, u * 1.1f, 0xFF546E7A);
            }

            if (over) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xAA000000);
                c.drawRect(0, 0, W, H, p);
                p.setColor(0xEE141C3A);
                c.drawRoundRect(W * 0.25f, u * 1.0f, W * 0.75f, u * 9.0f, u * 0.5f, u * 0.5f, p);
                txt(c, "GAME OVER", W / 2f, u * 2.5f, u * 1.1f, 0xFFFFFFFF, Paint.Align.CENTER, true);
                txt(c, "Skor: " + (int) (dist / u), W / 2f, u * 3.8f, u * 0.7f, 0xFFFFFFFF, Paint.Align.CENTER, true);
                txt(c, "Koin: +" + runCoins + "   (total " + coins + ")", W / 2f, u * 4.7f, u * 0.5f, 0xFFFFC107, Paint.Align.CENTER, false);
                if (newBest) txt(c, "REKOR BARU!", W / 2f, u * 5.5f, u * 0.55f, 0xFF66BB6A, Paint.Align.CENTER, true);
                else txt(c, "Rekor: " + best, W / 2f, u * 5.5f, u * 0.5f, 0xFFB0B6C8, Paint.Align.CENTER, false);
                btn(c, "MAIN LAGI", B_AGAIN, W / 2f - W * 0.17f, u * 6.1f, W * 0.34f, u * 1.1f, 0xFFE53935);
                btn(c, "MENU", B_MENU, W / 2f - W * 0.17f, u * 7.45f, W * 0.34f, u * 1.1f, 0xFF546E7A);
            }
        }

        void drawMissions(Canvas c) {
            drawBg(c, t * u * 3f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xCC0A0F22);
            c.drawRect(0, 0, W, H, p);
            txt(c, "MISI", W / 2f, u * 1.15f, u * 0.95f, 0xFFFFFFFF, Paint.Align.CENTER, true);
            btn(c, "< KEMBALI", B_BACK, W * 0.03f, u * 0.3f, u * 3.6f, u * 0.95f, 0xFF37474F);
            coinsTop(c);
            float gap = W * 0.03f, cw = (W - 3 * gap) / 2f, ch = u * 2.2f;
            for (int i = 0; i < 6; i++) {
                int col = i % 2, row = i / 2;
                float x = gap + col * (cw + gap), y = u * 1.7f + row * (ch + u * 0.25f);
                int pg = prog(i);
                boolean done = pg >= M_TARGET[i];
                boolean cl = (claimed & (1 << i)) != 0;
                reg(20 + i, x, y, cw, ch);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF1E2A4F);
                c.drawRoundRect(x, y, x + cw, y + ch, u * 0.25f, u * 0.25f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(u * 0.06f);
                p.setColor((done && !cl) ? 0xFF43A047 : 0x44FFFFFF);
                c.drawRoundRect(x, y, x + cw, y + ch, u * 0.25f, u * 0.25f, p);
                p.setStyle(Paint.Style.FILL);
                txt(c, M_NAME[i], x + u * 0.3f, y + u * 0.7f, u * 0.5f, 0xFFFFFFFF, Paint.Align.LEFT, true);
                float bw = cw - u * 0.6f;
                p.setColor(0xFF0F1630);
                c.drawRoundRect(x + u * 0.3f, y + u * 1.0f, x + u * 0.3f + bw, y + u * 1.3f, u * 0.15f, u * 0.15f, p);
                float f = Math.min(1f, pg / (float) M_TARGET[i]);
                if (f > 0.02f) {
                    p.setColor(done ? 0xFF43A047 : 0xFFFFC107);
                    c.drawRoundRect(x + u * 0.3f, y + u * 1.0f, x + u * 0.3f + bw * f, y + u * 1.3f, u * 0.15f, u * 0.15f, p);
                }
                txt(c, Math.min(pg, M_TARGET[i]) + " / " + M_TARGET[i], x + cw - u * 0.3f, y + u * 0.7f, u * 0.42f, 0xFFB0B6C8, Paint.Align.RIGHT, false);
                txt(c, "Hadiah: +" + M_REWARD[i] + " koin", x + u * 0.3f, y + u * 1.95f, u * 0.42f, 0xFFFFC107, Paint.Align.LEFT, false);
                String st = cl ? "Selesai" : (done ? "KLAIM!" : "Belum");
                int sc = cl ? 0xFF9E9E9E : (done ? 0xFF66BB6A : 0xFF78909C);
                txt(c, st, x + cw - u * 0.3f, y + u * 1.95f, u * 0.5f, sc, Paint.Align.RIGHT, true);
            }
        }

        void drawShop(Canvas c, float dt) {
            runPh += dt * 9f;
            drawBg(c, t * u * 3f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xCC0A0F22);
            c.drawRect(0, 0, W, H, p);
            txt(c, "TOKO KARAKTER", W / 2f, u * 1.15f, u * 0.95f, 0xFFFFFFFF, Paint.Align.CENTER, true);
            btn(c, "< KEMBALI", B_BACK, W * 0.03f, u * 0.3f, u * 3.6f, u * 0.95f, 0xFF37474F);
            coinsTop(c);
            float cw = W * 0.2f, gap = W * 0.03f;
            float x0 = (W - (4 * cw + 3 * gap)) / 2f;
            for (int i = 0; i < 4; i++) {
                float x = x0 + i * (cw + gap), y = u * 1.7f, h = u * 6.6f;
                boolean own = (owned & (1 << i)) != 0;
                boolean sel = skin == i;
                reg(30 + i, x, y, cw, h);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF1E2A4F);
                c.drawRoundRect(x, y, x + cw, y + h, u * 0.3f, u * 0.3f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(sel ? u * 0.1f : u * 0.04f);
                p.setColor(sel ? 0xFFFFC107 : 0x44FFFFFF);
                c.drawRoundRect(x, y, x + cw, y + h, u * 0.3f, u * 0.3f, p);
                p.setStyle(Paint.Style.FILL);
                txt(c, SKIN_NAME[i], x + cw / 2f, y + u * 0.9f, u * 0.6f, 0xFFFFFFFF, Paint.Align.CENTER, true);
                drawHuman(c, x + cw / 2f, y + u * 5.0f, u * 0.8f, runPh, 0, i, y + u * 5.0f);
                String st = sel ? "DIPAKAI" : (own ? "PAKAI" : SKIN_PRICE[i] + " koin");
                int col = sel ? 0xFFFFC107 : (own ? 0xFF66BB6A : (coins >= SKIN_PRICE[i] ? 0xFFFFFFFF : 0xFFEF5350));
                txt(c, st, x + cw / 2f, y + u * 6.1f, u * 0.5f, col, Paint.Align.CENTER, true);
            }
        }

        void drawSettings(Canvas c) {
            drawBg(c, t * u * 3f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xCC0A0F22);
            c.drawRect(0, 0, W, H, p);
            txt(c, "PENGATURAN", W / 2f, u * 1.15f, u * 0.95f, 0xFFFFFFFF, Paint.Align.CENTER, true);
            float bw = W * 0.5f, bx = W / 2f - bw / 2f, bh = u * 1.2f;
            btn(c, "SUARA: " + (snd ? "HIDUP" : "MATI"), B_SND, bx, u * 2.2f, bw, bh, snd ? 0xFF2E7D32 : 0xFF616161);
            btn(c, resetT > 0 ? "YAKIN? KETUK LAGI" : "RESET DATA", B_RESET, bx, u * 3.8f, bw, bh, 0xFFB71C1C);
            btn(c, "KEMBALI", B_BACK, bx, u * 5.4f, bw, bh, 0xFF37474F);
            txt(c, "Rekor: " + best + "    Total main: " + games + "    Koin: " + coins,
                    W / 2f, u * 7.4f, u * 0.5f, 0xFFB0B6C8, Paint.Align.CENTER, false);
            txt(c, "Ninja Run v2.0  -  KAZZ PROJECT", W / 2f, u * 8.2f, u * 0.5f, 0xFFE53935, Paint.Align.CENTER, true);
        }
    }
            }   
    
