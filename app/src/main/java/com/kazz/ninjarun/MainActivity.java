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
            c.drawCircle(cx - 0.25f * s, cy - 0.15f * s, 0.3f * s, p);
    
