package it.paolo.spietrappola;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class GameView extends View {

    static final int MENU = 0, PLAY = 1, OVER = 2;
    static final float RW = 160f, RH = 90f, HUD = 14f, PH = RH + HUD;
    static final float GAME_TIME = 180f, HSPD = 60f, AISPD = 44f;
    static final String[] ITEM_NAMES = {"Piani segreti", "Chiave", "Denaro", "Passaporto"};
    static final String[] ITEM_LET = {"P", "C", "$", "D"};
    static final int[] WALL_COL = {0xFFF2EF8A, 0xFFBFE9F0, 0xFFF4C2C2, 0xFFD7F0B4, 0xFFE8D0F4, 0xFFF8DFA0};
    static final float[][] DOOR_PT = {{3f, 62f}, {157f, 62f}, {80f, 33f}, {80f, 89f}};

    static class Furn {
        float x, y;
        int type, room;
        boolean wall, aiSeen;
        int item = -1, trap = 0, trapOwner = -1;
    }

    static class Spy {
        int room;
        float x = 80f, y = 60f;
        boolean[] has = new boolean[4];
        int hp = 3, bombs = 3, springs = 3, actKind = 0;
        float stun, act, cool, flash, swing, msgT, walk;
        Furn actFurn;
        boolean human, faceRight = true;
        String msg = "";
    }

    int state = MENU;
    final Random rnd = new Random();
    final Furn[][] rooms = new Furn[6][3];
    final List<Furn> all = new ArrayList<>();
    Spy human, ai;
    float timeLeft, overT;
    String overTitle = "", overSub = "";
    long lastNs = 0;
    float joyX, joyY;
    int joyId = -1;
    Furn aiTarget;
    boolean aiAggro, prevSame;
    final int[] bdist = new int[6], bfirst = new int[6];

    float W, H, s, ox, hdr, p1y, p2y, ctrlTop, jx, jy, jr, br;
    final float[] bx = new float[4], by = new float[4];
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public GameView(Context ctx) {
        super(ctx);
        newGame();
        state = MENU;
    }

    // ---------------------------------------------------------------- setup

    void newGame() {
        all.clear();
        float[] slots = {28f, 80f, 132f};
        for (int r = 0; r < 6; r++) {
            for (int k = 0; k < 3; k++) {
                Furn f = new Furn();
                f.room = r;
                f.x = slots[k];
                f.type = (k == 1) ? rnd.nextInt(3) : rnd.nextInt(5);
                f.wall = f.type >= 3;
                f.y = f.wall ? 36f : (k == 1 ? 62f : 54f + rnd.nextInt(18));
                rooms[r][k] = f;
                all.add(f);
            }
        }
        List<Furn> sh = new ArrayList<>(all);
        Collections.shuffle(sh, rnd);
        for (int i = 0; i < 4; i++) sh.get(i).item = i;
        human = new Spy();
        human.human = true;
        human.room = 0;
        ai = new Spy();
        ai.room = 5;
        ai.faceRight = false;
        timeLeft = GAME_TIME;
        aiTarget = null;
        aiAggro = false;
        prevSame = false;
        joyX = joyY = 0;
        joyId = -1;
        lastNs = 0;
        overT = 0;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        W = w;
        H = h;
        hdr = H * 0.04f;
        s = Math.min(W / RW, (H * 0.66f - hdr - 24f) / (2f * PH));
        ox = (W - RW * s) / 2f;
        p1y = hdr + 8f;
        float ph = PH * s;
        p2y = p1y + ph + 8f;
        ctrlTop = p2y + ph + 8f;
        float ch = H - ctrlTop;
        jr = Math.min(W * 0.2f, ch * 0.4f);
        jx = W * 0.24f;
        jy = ctrlTop + ch * 0.5f;
        br = Math.min(W * 0.105f, ch * 0.21f);
        bx[0] = W * 0.62f;
        by[0] = ctrlTop + ch * 0.28f;
        bx[1] = W * 0.86f;
        by[1] = by[0];
        bx[2] = bx[0];
        by[2] = ctrlTop + ch * 0.74f;
        bx[3] = bx[1];
        by[3] = by[2];
    }

    // ---------------------------------------------------------------- helpers

    static float clamp(float v, float a, float b) {
        return v < a ? a : (v > b ? b : v);
    }

    float dist(Spy a, Spy b) {
        return (float) Math.hypot(a.x - b.x, a.y - b.y);
    }

    boolean hasAll(Spy sp) {
        for (boolean b : sp.has) if (!b) return false;
        return true;
    }

    int count(Spy sp) {
        int n = 0;
        for (boolean b : sp.has) if (b) n++;
        return n;
    }

    int owner(Spy sp) {
        return sp.human ? 0 : 1;
    }

    void say(Spy sp, String m) {
        sp.msg = m;
        sp.msgT = 1.8f;
    }

    Furn nearFurn(Spy sp) {
        Furn best = null;
        float bd = 1e9f;
        for (Furn f : rooms[sp.room]) {
            float dx = Math.abs(f.x - sp.x), dy = Math.abs(f.y - sp.y);
            if (dx <= 14f && dy <= 12f) {
                float d = dx + dy;
                if (d < bd) {
                    bd = d;
                    best = f;
                }
            }
        }
        return best;
    }

    void hide(int item) {
        List<Furn> c = new ArrayList<>();
        for (Furn f : all) if (f.item < 0) c.add(f);
        Furn f = c.get(rnd.nextInt(c.size()));
        f.item = item;
        f.aiSeen = false;
    }

    void dropAll(Spy sp) {
        for (int i = 0; i < 4; i++) {
            if (sp.has[i]) {
                sp.has[i] = false;
                hide(i);
            }
        }
    }

    int nb(int r, int d) {
        int c = r % 3, row = r / 3;
        switch (d) {
            case 0: return c > 0 ? r - 1 : -1;
            case 1: return c < 2 ? r + 1 : -1;
            case 2: return row == 1 ? r - 3 : -1;
            default: return row == 0 ? r + 3 : -1;
        }
    }

    void bfs(int from) {
        Arrays.fill(bdist, -1);
        bdist[from] = 0;
        bfirst[from] = -1;
        ArrayDeque<Integer> q = new ArrayDeque<>();
        q.add(from);
        while (!q.isEmpty()) {
            int r = q.poll();
            for (int d = 0; d < 4; d++) {
                int n = nb(r, d);
                if (n < 0 || bdist[n] >= 0) continue;
                bdist[n] = bdist[r] + 1;
                bfirst[n] = (r == from) ? d : bfirst[r];
                q.add(n);
            }
        }
    }

    // ---------------------------------------------------------------- game logic

    void endGame(int w, String title, String sub) {
        state = OVER;
        overT = 0;
        overTitle = title;
        overSub = sub;
        joyX = joyY = 0;
        joyId = -1;
    }

    void enter(Spy sp, int room, float x, float y) {
        sp.room = room;
        sp.x = x;
        sp.y = y;
    }

    void moveSpy(Spy sp, float dx, float dy) {
        if (dx > 0.001f) sp.faceRight = true;
        else if (dx < -0.001f) sp.faceRight = false;
        sp.walk += Math.abs(dx) + Math.abs(dy);
        sp.x = clamp(sp.x + dx, 6f, 154f);
        sp.y = clamp(sp.y + dy, 34f, 88f);
        int c = sp.room % 3, row = sp.room / 3;
        if (sp.x <= 6.01f && sp.y >= 48f && sp.y <= 78f && c > 0) {
            enter(sp, sp.room - 1, 148f, sp.y);
        } else if (sp.x >= 153.99f && sp.y >= 48f && sp.y <= 78f && c < 2) {
            enter(sp, sp.room + 1, 12f, sp.y);
        } else if (sp.y <= 34.01f && sp.x >= 70f && sp.x <= 90f) {
            if (row == 1) {
                enter(sp, sp.room - 3, sp.x, 86f);
            } else if (sp.room == 1) {
                if (hasAll(sp)) {
                    if (sp.human) endGame(0, "HAI VINTO!", "Sei fuggito con tutti i documenti.");
                    else endGame(1, "HAI PERSO!", "La spia nera è fuggita prima di te.");
                } else if (sp.msgT <= 0f) {
                    say(sp, "Servono tutti e 4 gli oggetti!");
                }
            }
        } else if (sp.y >= 87.99f && sp.x >= 70f && sp.x <= 90f && row == 0) {
            enter(sp, sp.room + 3, sp.x, 36f);
        }
    }

    boolean moveToward(Spy sp, float tx, float ty, float dt, float speed) {
        float dx = tx - sp.x, dy = ty - sp.y;
        float d = (float) Math.hypot(dx, dy);
        if (d < 1f) return true;
        float step = Math.min(d, speed * dt);
        moveSpy(sp, dx / d * step, dy / d * step);
        return d <= step + 0.5f;
    }

    void doSearch(Spy sp) {
        if (sp.stun > 0 || sp.actKind != 0) return;
        Furn f = nearFurn(sp);
        if (f == null) {
            say(sp, "Nessun mobile vicino");
            return;
        }
        if (!sp.human) f.aiSeen = true;
        if (f.trap != 0 && f.trapOwner != owner(sp)) {
            trigger(sp, f);
            return;
        }
        sp.actKind = 1;
        sp.actFurn = f;
        sp.act = 1.0f;
    }

    void startTrap(Spy sp, int kind) { // 1 bomba, 2 molla
        if (sp.stun > 0 || sp.actKind != 0) return;
        if ((kind == 1 && sp.bombs <= 0) || (kind == 2 && sp.springs <= 0)) {
            say(sp, "Trappole finite");
            return;
        }
        Furn f = nearFurn(sp);
        if (f == null) {
            say(sp, "Nessun mobile vicino");
            return;
        }
        if (f.trap != 0) {
            say(sp, "Già trappolato");
            return;
        }
        sp.actKind = kind + 1;
        sp.actFurn = f;
        sp.act = 0.6f;
    }

    void finishAction(Spy sp) {
        int k = sp.actKind;
        Furn f = sp.actFurn;
        sp.actKind = 0;
        sp.actFurn = null;
        if (f == null) return;
        if (k == 1) {
            if (f.item >= 0) {
                sp.has[f.item] = true;
                say(sp, "Trovato: " + ITEM_NAMES[f.item] + "!");
                f.item = -1;
                if (hasAll(sp)) say(sp, sp.human ? "Hai tutto! Corri all'uscita!" : "Ha tutto!");
            } else {
                say(sp, "Vuoto");
            }
            if (!sp.human && f.trap == 0 && rnd.nextFloat() < 0.5f && (sp.bombs > 0 || sp.springs > 0)) {
                int kk = (sp.bombs > 0 && (sp.springs == 0 || rnd.nextBoolean())) ? 1 : 2;
                sp.actKind = 0;
                startTrap(sp, kk);
            }
        } else if (k == 2 || k == 3) {
            if (f.trap == 0) {
                f.trap = k - 1;
                f.trapOwner = owner(sp);
                if (k == 2) sp.bombs--;
                else sp.springs--;
                say(sp, k == 2 ? "Bomba armata" : "Molla armata");
            }
        }
    }

    void trigger(Spy sp, Furn f) {
        int kind = f.trap;
        f.trap = 0;
        f.trapOwner = -1;
        sp.flash = 0.6f;
        sp.actKind = 0;
        sp.actFurn = null;
        if (kind == 1) {
            sp.stun = 4f;
            List<Integer> have = new ArrayList<>();
            for (int i = 0; i < 4; i++) if (sp.has[i]) have.add(i);
            if (!have.isEmpty()) {
                int it = have.get(rnd.nextInt(have.size()));
                sp.has[it] = false;
                hide(it);
            }
            say(sp, "BOOM!");
        } else {
            sp.stun = 1.5f;
            int nr;
            do {
                nr = rnd.nextInt(6);
            } while (nr == sp.room);
            enter(sp, nr, 80f, 60f);
            say(sp, "BOING!");
        }
        if (!sp.human) aiTarget = null;
    }

    void fight(Spy sp) {
        if (sp.cool > 0 || sp.stun > 0 || sp.actKind != 0) return;
        sp.cool = sp.human ? 0.5f : 1.1f;
        sp.swing = 0.2f;
        Spy o = sp.human ? ai : human;
        if (o.room != sp.room || o.stun > 0) return;
        if (dist(sp, o) > 22f) return;
        sp.faceRight = o.x >= sp.x;
        o.hp--;
        o.flash = 0.35f;
        o.actKind = 0;
        o.actFurn = null;
        o.x = clamp(o.x + (o.x >= sp.x ? 8f : -8f), 8f, 152f);
        say(sp, "Colpito!");
        if (o.hp <= 0) {
            o.hp = 3;
            o.stun = 4f;
            dropAll(o);
            say(o, "K.O.! Perdi tutto");
            if (o == ai) aiTarget = null;
        }
    }

    void tickSpy(Spy sp, float dt) {
        sp.cool -= dt;
        sp.flash -= dt;
        sp.swing -= dt;
        sp.msgT -= dt;
        if (sp.stun > 0) {
            sp.stun -= dt;
            if (sp.stun < 0) sp.stun = 0;
            return;
        }
        if (sp.actKind != 0) {
            sp.act -= dt;
            if (sp.act <= 0) finishAction(sp);
        }
    }

    void update(float dt) {
        if (state == OVER) {
            overT += dt;
            return;
        }
        if (state != PLAY) return;
        timeLeft -= dt;
        tickSpy(human, dt);
        tickSpy(ai, dt);
        if (human.stun <= 0 && human.actKind == 0 && (joyX != 0 || joyY != 0)) {
            moveSpy(human, joyX * HSPD * dt, joyY * HSPD * dt);
        }
        if (state == PLAY) aiThink(dt);
        if (state == PLAY && timeLeft <= 0) {
            timeLeft = 0;
            int hc = count(human), ac = count(ai);
            String sub = "Tempo scaduto! Oggetti: tu " + hc + " - CPU " + ac;
            if (hc > ac) endGame(0, "HAI VINTO!", sub);
            else if (ac > hc) endGame(1, "HAI PERSO!", sub);
            else endGame(2, "PAREGGIO", sub);
        }
    }

    // ---------------------------------------------------------------- AI

    void pickTarget() {
        bfs(ai.room);
        Furn best = null;
        float bs = 1e9f;
        for (Furn f : all) {
            if (f.aiSeen) continue;
            float sc = bdist[f.room] * 10f + rnd.nextFloat() * 8f;
            if (sc < bs) {
                bs = sc;
                best = f;
            }
        }
        if (best == null) {
            for (Furn f : all) f.aiSeen = false;
        }
        aiTarget = best;
    }

    void goDoor(Spy sp, int d, float dt) {
        if (d < 0) return;
        moveToward(sp, DOOR_PT[d][0], DOOR_PT[d][1], dt, AISPD);
    }

    void aiThink(float dt) {
        Spy a = ai;
        if (a.stun > 0 || a.actKind != 0) return;
        boolean same = human.room == a.room;
        if (same && !prevSame) aiAggro = rnd.nextFloat() < 0.5f;
        prevSame = same;
        if (same && aiAggro && human.stun <= 0) {
            if (dist(a, human) > 16f) moveToward(a, human.x, human.y, dt, AISPD);
            else if (a.cool <= 0) fight(a);
            return;
        }
        if (hasAll(a)) {
            if (a.room == 1) {
                moveToward(a, 80f, 33f, dt, AISPD);
            } else {
                bfs(a.room);
                goDoor(a, bfirst[1], dt);
            }
            return;
        }
        if (aiTarget == null || aiTarget.aiSeen) pickTarget();
        if (aiTarget == null) return;
        if (aiTarget.room == a.room) {
            float ty = aiTarget.wall ? 37f : aiTarget.y + 4f;
            moveToward(a, aiTarget.x, ty, dt, AISPD);
            if (a.room == aiTarget.room && nearFurn(a) == aiTarget
                    && Math.hypot(aiTarget.x - a.x, ty - a.y) < 5.0) {
                doSearch(a);
            }
        } else {
            bfs(a.room);
            goDoor(a, bfirst[aiTarget.room], dt);
        }
    }

    // ---------------------------------------------------------------- input

    int hitButton(float x, float y) {
        for (int i = 0; i < 4; i++) {
            if (Math.hypot(x - bx[i], y - by[i]) <= br * 1.15f) return i;
        }
        return -1;
    }

    void press(int b) {
        switch (b) {
            case 0: doSearch(human); break;
            case 1: fight(human); break;
            case 2: startTrap(human, 1); break;
            default: startTrap(human, 2); break;
        }
    }

    void updateJoy(float x, float y) {
        float dx = (x - jx) / jr, dy = (y - jy) / jr;
        float len = (float) Math.hypot(dx, dy);
        if (len > 1f) {
            dx /= len;
            dy /= len;
            len = 1f;
        }
        if (len < 0.15f) {
            dx = 0;
            dy = 0;
        }
        joyX = dx;
        joyY = dy;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int act = e.getActionMasked();
        int idx = e.getActionIndex();
        if (state == MENU) {
            if (act == MotionEvent.ACTION_DOWN) {
                newGame();
                state = PLAY;
            }
            return true;
        }
        if (state == OVER) {
            if (act == MotionEvent.ACTION_DOWN && overT > 1f) {
                newGame();
                state = PLAY;
            }
            return true;
        }
        switch (act) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = e.getX(idx), y = e.getY(idx);
                int id = e.getPointerId(idx);
                int b = hitButton(x, y);
                if (b >= 0) {
                    press(b);
                } else if (joyId == -1 && x < W * 0.5f && y > ctrlTop) {
                    joyId = id;
                    updateJoy(x, y);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < e.getPointerCount(); i++) {
                    if (e.getPointerId(i) == joyId) updateJoy(e.getX(i), e.getY(i));
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (e.getPointerId(idx) == joyId) {
                    joyId = -1;
                    joyX = 0;
                    joyY = 0;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                joyId = -1;
                joyX = 0;
                joyY = 0;
                break;
            default:
                break;
        }
        return true;
    }

    // ---------------------------------------------------------------- drawing

    void txt(Canvas c, String t, float x, float y, float size, int col, Paint.Align al, boolean bold) {
        p.setStyle(Paint.Style.FILL);
        p.setTextSize(size);
        p.setColor(col);
        p.setTextAlign(al);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        c.drawText(t, x, y, p);
    }

    void rect(Canvas c, float l, float t, float r, float b, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        c.drawRect(l, t, r, b, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        update(dt);

        c.drawColor(0xFF3B2FC9);
        if (state == MENU) {
            drawMenu(c);
        } else {
            drawTop(c);
            drawPanel(c, human, p1y, "BIANCO");
            drawPanel(c, ai, p2y, "NERO");
            drawControls(c);
            if (state == OVER) drawOver(c);
        }
        postInvalidateOnAnimation();
    }

    void drawMenu(Canvas c) {
        float cx = W / 2f;
        txt(c, "SPIE IN", cx, H * 0.14f, W * 0.13f, 0xFFFFFFFF, Paint.Align.CENTER, true);
        txt(c, "TRAPPOLA", cx, H * 0.14f + W * 0.15f, W * 0.15f, 0xFFFFE000, Paint.Align.CENTER, true);
        float sz = W * 0.04f;
        float y = H * 0.36f;
        String[] lines = {
                "Due spie, una sola via d'uscita.",
                "",
                "Cerca nei mobili 4 oggetti:",
                "Piani, Chiave, Denaro, Passaporto.",
                "Poi corri alla porta verde USCITA",
                "(stanza 2) prima della spia nera!",
                "",
                "CERCA: apri un mobile",
                "BOMBA / MOLLA: piazza trappole",
                "(le vedi solo tu, la CPU cade!)",
                "COLPISCI: combatti la spia nera",
                "",
                "Hai 3 minuti."
        };
        for (String l : lines) {
            txt(c, l, cx, y, sz, 0xFFFFFFFF, Paint.Align.CENTER, false);
            y += sz * 1.45f;
        }
        txt(c, "TOCCA PER GIOCARE", cx, H * 0.88f, W * 0.06f, 0xFF7CFF8A, Paint.Align.CENTER, true);
    }

    void drawTop(Canvas c) {
        txt(c, "SPIE IN TRAPPOLA", W * 0.03f, hdr * 0.75f, hdr * 0.6f, 0xFFFFFFFF, Paint.Align.LEFT, true);
        int t = (int) Math.ceil(timeLeft);
        String ts = (t / 60) + ":" + (t % 60 < 10 ? "0" : "") + (t % 60);
        txt(c, ts, W * 0.97f, hdr * 0.75f, hdr * 0.65f, timeLeft < 30 ? 0xFFFF6060 : 0xFFFFE000,
                Paint.Align.RIGHT, true);
    }

    void drawPanel(Canvas c, Spy me, float py, String label) {
        c.save();
        c.translate(ox, py);
        c.scale(s, s);
        c.clipRect(0, 0, RW, PH);
        rect(c, 0, 0, RW, HUD, 0xFF2A2090);
        txt(c, label, 3f, 10f, 7f, 0xFFFFFFFF, Paint.Align.LEFT, true);
        txt(c, "Vite " + me.hp, 36f, 10f, 7f, 0xFFFF9090, Paint.Align.LEFT, true);
        txt(c, "B" + me.bombs + " M" + me.springs, 64f, 10f, 7f, 0xFFFFD27F, Paint.Align.LEFT, true);
        for (int i = 0; i < 4; i++) {
            float x0 = 100f + i * 15f;
            rect(c, x0, 2f, x0 + 13f, 12f, me.has[i] ? 0xFF3CCB5A : 0xFF4A44A8);
            txt(c, ITEM_LET[i], x0 + 6.5f, 10f, 7f, 0xFFFFFFFF, Paint.Align.CENTER, true);
        }
        c.save();
        c.translate(0, HUD);
        c.clipRect(0, 0, RW, RH);
        drawRoom(c, me);
        c.restore();
        c.restore();
    }

    void drawRoom(Canvas c, Spy me) {
        int col = me.room % 3, row = me.room / 3;
        rect(c, 0, 0, RW, RH, 0xFF8E3B46);
        rect(c, 3, 3, 157, 30, WALL_COL[me.room]);
        rect(c, 3, 30, 157, 87, 0xFFD9A066);
        for (float yy : new float[]{38f, 48f, 60f, 74f}) rect(c, 3, yy, 157, yy + 0.6f, 0xFFC08850);
        // porte
        if (col > 0) rect(c, 0, 48, 5, 78, 0xFFE07080);
        if (col < 2) rect(c, 155, 48, 160, 78, 0xFFE07080);
        if (row == 1) {
            rect(c, 70, 6, 90, 30, 0xFF7A4A24);
            rect(c, 86, 18, 88, 20, 0xFFFFE000);
        }
        if (row == 0) {
            rect(c, 70, 86, 90, 90, 0xFF3B1F10);
            if (me.room == 1) {
                rect(c, 70, 4, 90, 30, 0xFF2EB04A);
                txt(c, "USCITA", 80f, 19f, 5.5f, 0xFFFFFFFF, Paint.Align.CENTER, true);
            }
        }
        txt(c, "Stanza " + (me.room + 1), 6f, 85f, 5f, 0xFF6A3A1A, Paint.Align.LEFT, true);

        Furn near = nearFurn(me);
        for (Furn f : rooms[me.room]) drawFurn(c, f, me, f == near);

        Spy first = human, second = ai;
        if (ai.y < human.y) {
            first = ai;
            second = human;
        }
        if (first.room == me.room) drawSpy(c, first);
        if (second.room == me.room) drawSpy(c, second);

        if (me.msgT > 0) {
            txt(c, me.msg, 81f, 51f, 7.5f, 0xFF000000, Paint.Align.CENTER, true);
            txt(c, me.msg, 80f, 50f, 7.5f, 0xFFFFFFFF, Paint.Align.CENTER, true);
        }
        if (me.flash > 0) rect(c, 0, 0, RW, RH, 0x55FF0000);
    }

    void drawFurn(Canvas c, Furn f, Spy me, boolean near) {
        float x = f.x, y = f.y;
        switch (f.type) {
            case 0:
                rect(c, x - 11, y - 15, x + 11, y - 12, 0xFFD9A25E);
                rect(c, x - 11, y - 12, x + 11, y - 2, 0xFF9A5A22);
                rect(c, x - 9, y - 10, x - 1, y - 4, 0xFF7A430F);
                rect(c, x + 1, y - 10, x + 9, y - 4, 0xFF7A430F);
                break;
            case 1:
                rect(c, x - 8, y - 26, x + 8, y - 2, 0xFF7F8AA8);
                rect(c, x - 0.5f, y - 26, x + 0.5f, y - 2, 0xFF4A5470);
                rect(c, x - 4, y - 14, x - 2, y - 12, 0xFFFFFFFF);
                rect(c, x + 2, y - 14, x + 4, y - 12, 0xFFFFFFFF);
                break;
            case 2:
                rect(c, x - 6, y - 11.5f, x + 6, y - 10, 0xFF8A8A8A);
                rect(c, x - 5, y - 10, x + 5, y - 1, 0xFF5A5A5A);
                break;
            case 3:
                rect(c, x - 10, y - 27, x + 10, y - 12, 0xFF6A3A1A);
                rect(c, x - 8, y - 25, x + 8, y - 14, 0xFF3AA0D0);
                rect(c, x - 8, y - 20, x + 8, y - 14, 0xFF3A9A4A);
                break;
            default:
                rect(c, x - 12, 4, x + 12, y - 4, 0xFF6A3A1A);
                for (float yy = 8f; yy < 28f; yy += 7f) {
                    rect(c, x - 11, yy, x + 11, yy + 5, 0xFF3A220F);
                    rect(c, x - 10, yy + 1, x - 6, yy + 5, 0xFFD04040);
                    rect(c, x - 5, yy + 2, x - 2, yy + 5, 0xFF4060D0);
                    rect(c, x + 1, yy + 1, x + 5, yy + 5, 0xFF40B060);
                }
                break;
        }
        if (near) {
            if (f.wall) rect(c, x - 2, y - 2, x + 2, y + 1, 0xFFFFE000);
            else rect(c, x - 2, y - 32, x + 2, y - 29, 0xFFFFE000);
        }
        if (f.trap != 0 && f.trapOwner == owner(me)) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(f.trap == 1 ? 0xFFFF2020 : 0xFF2080FF);
            c.drawCircle(x + 9, y - 5, 2.4f, p);
        }
    }

    void drawSpy(Canvas c, Spy sp) {
        float x = sp.x, y = sp.y;
        boolean white = sp.human;
        int body = white ? 0xFFFFFFFF : 0xFF151515;
        int line = white ? 0xFF222222 : 0xFFEEEEEE;
        int skin = 0xFFFFD0A0;
        int dir = sp.faceRight ? 1 : -1;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x55000000);
        c.drawOval(x - 6f, y - 1.5f, x + 6f, y + 1.5f, p);
        if (sp.stun > 0) {
            rect(c, x - 10, y - 7, x + 4, y - 1, line);
            rect(c, x - 9, y - 6, x + 3, y - 2, body);
            rect(c, x + 4, y - 7, x + 10, y - 1, skin);
            txt(c, "* * *", x, y - 11, 6f, 0xFFFFE000, Paint.Align.CENTER, true);
            return;
        }
        float leg = (float) Math.sin(sp.walk * 0.5f) * 1.5f;
        rect(c, x - 3.5f, y - 6, x - 0.5f, y - Math.max(0f, leg), 0xFF333333);
        rect(c, x + 0.5f, y - 6, x + 3.5f, y - Math.max(0f, -leg), 0xFF333333);
        rect(c, x - 4.7f, y - 14.7f, x + 4.7f, y - 5.8f, line);
        rect(c, x - 4f, y - 14f, x + 4f, y - 6f, body);
        if (sp.swing > 0) {
            rect(c, x + dir * 3f, y - 12.5f, x + dir * 12f, y - 10.5f, line);
            rect(c, x + dir * 3.5f, y - 12f, x + dir * 11.5f, y - 11f, body);
        }
        rect(c, x - 3, y - 19, x + 3, y - 14, skin);
        rect(c, x + dir * 3f - 1f, y - 17.5f, x + dir * 5f, y - 16f, skin);
        rect(c, x - 6f, y - 20.5f, x + 6f, y - 18.3f, line);
        rect(c, x - 5.5f, y - 20f, x + 5.5f, y - 18.8f, body);
        rect(c, x - 3.8f, y - 24.5f, x + 3.8f, y - 19.8f, line);
        rect(c, x - 3.3f, y - 24f, x + 3.3f, y - 20f, body);
        if (sp.actKind != 0) {
            float total = sp.actKind == 1 ? 1.0f : 0.6f;
            float pr = clamp(1f - sp.act / total, 0f, 1f);
            rect(c, x - 8, y - 30, x + 8, y - 27.5f, 0x88000000);
            rect(c, x - 8, y - 30, x - 8 + 16 * pr, y - 27.5f, 0xFFFFFF00);
        }
    }

    void drawControls(Canvas c) {
        // joystick
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x33FFFFFF);
        c.drawCircle(jx, jy, jr, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4f);
        p.setColor(0x88FFFFFF);
        c.drawCircle(jx, jy, jr, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xCCFFFFFF);
        c.drawCircle(jx + joyX * jr * 0.6f, jy + joyY * jr * 0.6f, jr * 0.38f, p);
        // pulsanti
        String[] names = {"CERCA", "COLPISCI", "BOMBA", "MOLLA"};
        int[] cols = {0xFF2EB04A, 0xFFD03030, 0xFFE08A20, 0xFF2080E0};
        for (int i = 0; i < 4; i++) {
            boolean off = (i == 2 && human.bombs <= 0) || (i == 3 && human.springs <= 0);
            p.setStyle(Paint.Style.FILL);
            p.setColor(off ? 0xFF555577 : cols[i]);
            c.drawCircle(bx[i], by[i], br, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            p.setColor(0xCCFFFFFF);
            c.drawCircle(bx[i], by[i], br, p);
            txt(c, names[i], bx[i], by[i] + br * 0.12f, br * 0.33f, 0xFFFFFFFF, Paint.Align.CENTER, true);
            if (i >= 2) {
                int n = i == 2 ? human.bombs : human.springs;
                txt(c, "x" + n, bx[i], by[i] + br * 0.55f, br * 0.3f, 0xFFFFFFFF, Paint.Align.CENTER, false);
            }
        }
    }

    void drawOver(Canvas c) {
        rect(c, 0, 0, W, H, 0xAA000000);
        float cx = W / 2f;
        txt(c, overTitle, cx, H * 0.42f, W * 0.12f, 0xFFFFE000, Paint.Align.CENTER, true);
        txt(c, overSub, cx, H * 0.42f + W * 0.09f, W * 0.04f, 0xFFFFFFFF, Paint.Align.CENTER, false);
        if (overT > 1f) {
            txt(c, "Tocca per rigiocare", cx, H * 0.6f, W * 0.06f, 0xFF7CFF8A, Paint.Align.CENTER, true);
        }
    }
}
