package it.paolo.spietrappola;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.Shader;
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
        float stun, act, cool, flash, swing, msgT, walk, boom;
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
    final Paint bgPaint = new Paint();
    final Path path = new Path();
    float anim;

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
        s = Math.min((W - 32f) / RW, (H * 0.66f - hdr - 48f) / (2f * PH));
        ox = (W - RW * s) / 2f;
        p1y = hdr + 14f;
        float ph = PH * s;
        p2y = p1y + ph + 18f;
        ctrlTop = p2y + ph + 16f;
        bgPaint.setShader(new LinearGradient(0, 0, 0, H, 0xFF5246E0, 0xFF1D1480, Shader.TileMode.CLAMP));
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
        sp.y = clamp(sp.y + dy, 34f, 88f);
        float lim = 16f * (90f - sp.y) / 60f + 2.5f;
        sp.x = clamp(sp.x + dx, lim, 160f - lim);
        int c = sp.room % 3, row = sp.room / 3;
        if (sp.x <= lim + 0.05f && sp.y >= 48f && sp.y <= 78f && c > 0) {
            enter(sp, sp.room - 1, 143f, sp.y);
        } else if (sp.x >= 159.95f - lim && sp.y >= 48f && sp.y <= 78f && c < 2) {
            enter(sp, sp.room + 1, 17f, sp.y);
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
            sp.boom = 0.6f;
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
        o.x = clamp(o.x + (o.x >= sp.x ? 8f : -8f), 20f, 140f);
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
        sp.boom -= dt;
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

    static final int[] BOOK_COL = {0xFFC0392B, 0xFF2E6FBF, 0xFF2E9B5A, 0xFFE0B030, 0xFF8E44AD, 0xFFE67E22};

    void txt(Canvas c, String t, float x, float y, float size, int col, Paint.Align al, boolean bold) {
        p.setStyle(Paint.Style.FILL);
        p.setTextSize(size);
        p.setColor(col);
        p.setTextAlign(al);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        c.drawText(t, x, y, p);
    }

    void txtS(Canvas c, String t, float x, float y, float size, int col, Paint.Align al, float sh) {
        txt(c, t, x + sh, y + sh, size, 0xAA000000, al, true);
        txt(c, t, x, y, size, col, al, true);
    }

    void rect(Canvas c, float l, float t, float r, float b, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        c.drawRect(Math.min(l, r), Math.min(t, b), Math.max(l, r), Math.max(t, b), p);
    }

    void rrect(Canvas c, float l, float t, float r, float b, float rad, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        c.drawRoundRect(l, t, r, b, rad, rad, p);
    }

    void circ(Canvas c, float x, float y, float r, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        c.drawCircle(x, y, r, p);
    }

    void ring(Canvas c, float x, float y, float r, float w, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setColor(col);
        c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.FILL);
    }

    void oval(Canvas c, float l, float t, float r, float b, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        c.drawOval(l, t, r, b, p);
    }

    void poly(Canvas c, int fill, int line, float lw, float... pts) {
        path.reset();
        path.moveTo(pts[0], pts[1]);
        for (int i = 2; i < pts.length; i += 2) path.lineTo(pts[i], pts[i + 1]);
        path.close();
        if (fill != 0) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(fill);
            c.drawPath(path, p);
        }
        if (line != 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(lw);
            p.setColor(line);
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    void line(Canvas c, float x1, float y1, float x2, float y2, float w, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(col);
        c.drawLine(x1, y1, x2, y2, p);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStyle(Paint.Style.FILL);
    }

    void star(Canvas c, float cx, float cy, float ro, float ri, int n, int col) {
        path.reset();
        for (int i = 0; i < n * 2; i++) {
            float r = (i % 2 == 0) ? ro : ri;
            double a = Math.PI * i / n - Math.PI / 2;
            float px = (float) (cx + Math.cos(a) * r), py = (float) (cy + Math.sin(a) * r);
            if (i == 0) path.moveTo(px, py);
            else path.lineTo(px, py);
        }
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        c.drawPath(path, p);
    }

    void heart(Canvas c, float cx, float cy, float r, int col) {
        circ(c, cx - r * 0.5f, cy - r * 0.3f, r * 0.58f, col);
        circ(c, cx + r * 0.5f, cy - r * 0.3f, r * 0.58f, col);
        poly(c, col, 0, 0, cx - r * 1.05f, cy - r * 0.05f, cx + r * 1.05f, cy - r * 0.05f, cx, cy + r * 1.1f);
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        anim += dt;
        update(dt);

        c.drawRect(0, 0, W, H, bgPaint);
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
        txtS(c, "SPIE IN", cx, H * 0.085f, W * 0.12f, 0xFFFFFFFF, Paint.Align.CENTER, W * 0.008f);
        txtS(c, "TRAPPOLA", cx, H * 0.085f + W * 0.15f, W * 0.15f, 0xFFFFE000, Paint.Align.CENTER, W * 0.01f);
        Spy a = new Spy(), b = new Spy();
        a.human = true;
        a.x = -22f;
        a.y = 88f;
        a.walk = anim * 5f;
        b.x = 22f;
        b.y = 88f;
        b.faceRight = false;
        b.walk = anim * 5f + 2f;
        c.save();
        float k = W / 110f;
        c.translate(cx, H * 0.385f - 88f * k);
        c.scale(k, k);
        drawSpy(c, a);
        drawSpy(c, b);
        star(c, 0f, 62f + (float) Math.sin(anim * 4) * 1.5f, 5f, 2.2f, 5, 0xFFFFE000);
        c.restore();
        float cardTop = H * 0.415f;
        float cardBot = H * 0.855f;
        rrect(c, W * 0.06f, cardTop, W * 0.94f, cardBot, 36f, 0x66000020);
        float sz = W * 0.04f;
        float y = cardTop + sz * 2f;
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
                "(le vedi solo tu, la CPU ci cade!)",
                "COLPISCI: combatti la spia nera",
                "",
                "Hai 3 minuti."
        };
        for (String l : lines) {
            txt(c, l, cx, y, sz, 0xFFFFFFFF, Paint.Align.CENTER, false);
            y += sz * 1.4f;
        }
        float pulse = 1f + 0.05f * (float) Math.sin(anim * 5);
        txtS(c, "TOCCA PER GIOCARE", cx, H * 0.925f, W * 0.062f * pulse, 0xFF7CFF8A, Paint.Align.CENTER, W * 0.004f);
    }

    void drawTop(Canvas c) {
        txtS(c, "SPIE IN TRAPPOLA", W * 0.04f, hdr * 0.78f, hdr * 0.62f, 0xFFFFFFFF, Paint.Align.LEFT, 2f);
        int t = (int) Math.ceil(timeLeft);
        String ts = (t / 60) + ":" + (t % 60 < 10 ? "0" : "") + (t % 60);
        rrect(c, W * 0.97f - hdr * 2.6f, hdr * 0.1f, W * 0.97f, hdr * 0.98f, hdr * 0.3f, 0xAA0A0A40);
        txt(c, ts, W * 0.97f - hdr * 0.3f, hdr * 0.78f, hdr * 0.62f, timeLeft < 30 ? 0xFFFF6060 : 0xFFFFE000,
                Paint.Align.RIGHT, true);
    }

    void drawItemIcon(Canvas c, int i, float cx, float cy, boolean on) {
        rrect(c, cx - 6.2f, cy - 5.2f, cx + 6.2f, cy + 5.2f, 1.5f, on ? 0xFF2E7D4F : 0xFF332D86);
        switch (i) {
            case 0:
                rect(c, cx - 3.5f, cy - 4.2f, cx + 3.5f, cy + 4.2f, 0xFFFAFAFA);
                poly(c, 0xFFC8C8D0, 0, 0, cx + 1.2f, cy - 4.2f, cx + 3.5f, cy - 4.2f, cx + 3.5f, cy - 1.9f);
                rect(c, cx - 2.4f, cy - 2.2f, cx + 0.6f, cy - 1.5f, 0xFF3060C0);
                rect(c, cx - 2.4f, cy - 0.2f, cx + 2.4f, cy + 0.5f, 0xFF3060C0);
                rect(c, cx - 2.4f, cy + 1.8f, cx + 2.4f, cy + 2.5f, 0xFF3060C0);
                break;
            case 1:
                circ(c, cx - 2.6f, cy, 2.5f, 0xFFF0C030);
                circ(c, cx - 2.6f, cy, 1f, on ? 0xFF2E7D4F : 0xFF332D86);
                rect(c, cx - 0.5f, cy - 0.6f, cx + 4.6f, cy + 0.6f, 0xFFF0C030);
                rect(c, cx + 3f, cy + 0.6f, cx + 4.2f, cy + 2.6f, 0xFFF0C030);
                rect(c, cx + 1.2f, cy + 0.6f, cx + 2.2f, cy + 2f, 0xFFF0C030);
                break;
            case 2:
                rect(c, cx - 5f, cy - 3.2f, cx + 5f, cy + 3.2f, 0xFF3FA35A);
                rect(c, cx - 4.2f, cy - 2.4f, cx + 4.2f, cy + 2.4f, 0xFF63C97C);
                circ(c, cx, cy, 1.9f, 0xFF2E8048);
                txt(c, "$", cx, cy + 1.3f, 3.6f, 0xFFFFFFFF, Paint.Align.CENTER, true);
                break;
            default:
                rect(c, cx - 3.5f, cy - 4.4f, cx + 3.5f, cy + 4.4f, 0xFF8B1E2D);
                rect(c, cx - 3.5f, cy - 4.4f, cx - 2.7f, cy + 4.4f, 0xFF5E1220);
                circ(c, cx + 0.3f, cy - 0.6f, 1.7f, 0xFFF0C030);
                rect(c, cx - 1.6f, cy + 2.2f, cx + 2.2f, cy + 2.9f, 0xFFF0C030);
                break;
        }
        if (!on) rrect(c, cx - 6.2f, cy - 5.2f, cx + 6.2f, cy + 5.2f, 1.5f, 0xB0262070);
    }

    void drawPanel(Canvas c, Spy me, float py, String label) {
        float pw = RW * s, ph = PH * s;
        rrect(c, ox - 10f, py - 10f, ox + pw + 10f, py + ph + 10f, 18f, 0xFF5D6076);
        rrect(c, ox - 8f, py - 8f, ox + pw + 8f, py + ph + 8f, 16f, 0xFFB9BCCD);
        rrect(c, ox - 4f, py - 4f, ox + pw + 4f, py + ph + 4f, 8f, 0xFF0C0C1E);

        c.save();
        c.translate(ox, py);
        c.scale(s, s);
        c.clipRect(0, 0, RW, PH);
        rect(c, 0, 0, RW, HUD, 0xFF1E1670);
        rect(c, 0, HUD - 1f, RW, HUD, 0xFF4A3FC0);
        txt(c, label, 3f, 10f, 7f, 0xFFFFFFFF, Paint.Align.LEFT, true);
        for (int i = 0; i < 3; i++) heart(c, 36f + i * 7f, 6.3f, 2.5f, i < me.hp ? 0xFFFF4A5A : 0xFF4A3F8A);
        // bomba
        circ(c, 61f, 7.5f, 2.4f, 0xFF111111);
        circ(c, 60.3f, 6.8f, 0.7f, 0xFF777777);
        line(c, 62.4f, 5.6f, 63.6f, 3.8f, 0.5f, 0xFFD0B070);
        circ(c, 63.8f, 3.5f, 0.8f, 0xFFFFD040);
        txt(c, "x" + me.bombs, 65.5f, 10f, 6.5f, 0xFFFFD27F, Paint.Align.LEFT, true);
        // molla
        for (int i = 0; i < 5; i++) {
            float yy = 3.2f + i * 1.9f;
            line(c, i % 2 == 0 ? 79f : 85f, yy, i % 2 == 0 ? 85f : 79f, yy + 1.9f, 0.9f, 0xFF7FC0FF);
        }
        txt(c, "x" + me.springs, 87f, 10f, 6.5f, 0xFFFFD27F, Paint.Align.LEFT, true);
        for (int i = 0; i < 4; i++) drawItemIcon(c, i, 105f + i * 14.5f, 7f, me.has[i]);

        c.save();
        c.translate(0, HUD);
        c.clipRect(0, 0, RW, RH);
        drawRoom(c, me);
        c.restore();
        c.restore();
    }

    void drawRoom(Canvas c, Spy me) {
        int col = me.room % 3, row = me.room / 3;
        int wc = WALL_COL[me.room];
        rect(c, 0, 0, RW, RH, 0xFF2A1F3A);
        // soffitto, pareti
        poly(c, 0xFF6F6082, 0, 0, 0f, 0f, 160f, 0f, 144f, 8f, 16f, 8f);
        poly(c, wc, 0, 0, 0f, 0f, 16f, 8f, 16f, 30f, 0f, 90f);
        poly(c, 0x40000000, 0, 0, 0f, 0f, 16f, 8f, 16f, 30f, 0f, 90f);
        poly(c, wc, 0, 0, 160f, 0f, 144f, 8f, 144f, 30f, 160f, 90f);
        poly(c, 0x55000000, 0, 0, 160f, 0f, 144f, 8f, 144f, 30f, 160f, 90f);
        rect(c, 16, 8, 144, 30, wc);
        for (float xx = 16f; xx < 144f; xx += 8f) rect(c, xx, 8, xx + 3.5f, 30, 0x14000000);
        rect(c, 16, 8, 144, 9.4f, 0x44FFFFFF);
        rect(c, 16, 27, 144, 30, 0x55000000);
        rect(c, 16, 27, 144, 27.6f, 0x33FFFFFF);
        // pavimento a scacchi in prospettiva
        float[] ys = {30f, 37f, 46f, 58f, 73f, 90f};
        for (int r = 0; r < 5; r++) {
            float l0 = 16f * (90f - ys[r]) / 60f, l1 = 16f * (90f - ys[r + 1]) / 60f;
            float w0 = 160f - 2f * l0, w1 = 160f - 2f * l1;
            for (int i = 0; i < 8; i++) {
                poly(c, ((i + r) % 2 == 0) ? 0xFFDBAA6B : 0xFFC9945A, 0, 0,
                        l0 + w0 * i / 8f, ys[r], l0 + w0 * (i + 1) / 8f, ys[r],
                        l1 + w1 * (i + 1) / 8f, ys[r + 1], l1 + w1 * i / 8f, ys[r + 1]);
            }
        }
        rect(c, 16, 30, 144, 33, 0x30000000);
        // spigoli
        line(c, 16f, 8f, 16f, 30f, 0.5f, 0x66000000);
        line(c, 144f, 8f, 144f, 30f, 0.5f, 0x66000000);
        line(c, 16f, 30f, 0f, 90f, 0.5f, 0x55000000);
        line(c, 144f, 30f, 160f, 90f, 0.5f, 0x55000000);

        // porte laterali
        for (int side = 0; side < 2; side++) {
            boolean has = side == 0 ? col > 0 : col < 2;
            if (!has) continue;
            float xa = 16f * (90f - 80f) / 60f, ya = 80f;
            float xb = 16f * (90f - 54f) / 60f, yb = 54f;
            float ta = ya - 0.62f * (ya - xa / 2f), tb = yb - 0.62f * (yb - xb / 2f);
            if (side == 1) {
                xa = 160f - xa;
                xb = 160f - xb;
            }
            poly(c, 0xFF4A2A12, 0, 0, xa, ya + 0.8f, xb, yb + 0.8f, xb, tb - 1.2f, xa, ta - 1.2f);
            poly(c, 0xFF8A5528, 0, 0, xa, ya, xb, yb, xb, tb, xa, ta);
            float kx = xa + (xb - xa) * 0.78f, ky = (ya + yb) / 2f - 14f;
            circ(c, kx, ky, 0.9f, 0xFFF0C030);
        }
        // porta di fondo
        if (row == 1) {
            rect(c, 68, 10, 92, 30, 0xFF4A2A12);
            rect(c, 70, 12, 90, 30, 0xFF7A4A24);
            rect(c, 72, 14, 79, 22, 0xFF6A3C1A);
            rect(c, 81, 14, 88, 22, 0xFF6A3C1A);
            rect(c, 72, 24, 79, 29, 0xFF6A3C1A);
            rect(c, 81, 24, 88, 29, 0xFF6A3C1A);
            circ(c, 87.5f, 22.5f, 1.1f, 0xFFF0C030);
        } else if (me.room == 1) {
            rect(c, 68, 10, 92, 30, 0xFF146A2A);
            rect(c, 70, 12, 90, 30, 0xFF2EB04A);
            rect(c, 72, 14, 88, 20, 0xFF1F8A38);
            txt(c, "USCITA", 80f, 19.2f, 4.8f, 0xFFFFFFFF, Paint.Align.CENTER, true);
            poly(c, 0xFFFFFFFF, 0, 0, 76f, 24f, 84f, 24f, 80f, 28.5f);
        } else {
            // finestra
            rect(c, 60, 11, 100, 26, 0xFFF4F0E0);
            rect(c, 62, 13, 98, 24, 0xFF7EC8F0);
            rect(c, 62, 19.5f, 98, 24, 0xFF9AD8F6);
            circ(c, 90f, 17f, 2.2f, 0xFFFFE680);
            rect(c, 79.2f, 13, 80.8f, 24, 0xFFF4F0E0);
            rect(c, 62, 18.2f, 98, 19.4f, 0xFFF4F0E0);
            rect(c, 58, 26, 102, 28, 0xFFD8D0B8);
            poly(c, 0xFFB03040, 0, 0, 56f, 9f, 63f, 9f, 63f, 26f, 56f, 28f);
            poly(c, 0xFFB03040, 0, 0, 104f, 9f, 97f, 9f, 97f, 26f, 104f, 28f);
        }
        if (row == 0) {
            rect(c, 70, 85, 90, 90, 0xFF3B1F10);
            poly(c, 0xCCFFD84A, 0, 0, 76f, 86f, 84f, 86f, 80f, 89.5f);
        }
        txt(c, "Stanza " + (me.room + 1), 8f, 85f, 5f, 0x99502A10, Paint.Align.LEFT, true);

        // mobili a parete
        Furn near = nearFurn(me);
        for (Furn f : rooms[me.room]) if (f.wall) drawWallFurn(c, f, me, f == near);

        // oggetti con ordinamento per profondita
        Object[] objs = new Object[5];
        float[] oy = new float[5];
        int n = 0;
        for (Furn f : rooms[me.room]) {
            if (!f.wall) {
                objs[n] = f;
                oy[n] = f.y;
                n++;
            }
        }
        if (human.room == me.room) {
            objs[n] = human;
            oy[n] = human.y;
            n++;
        }
        if (ai.room == me.room) {
            objs[n] = ai;
            oy[n] = ai.y;
            n++;
        }
        for (int i = 1; i < n; i++) {
            Object o = objs[i];
            float yv = oy[i];
            int j = i - 1;
            while (j >= 0 && oy[j] > yv) {
                objs[j + 1] = objs[j];
                oy[j + 1] = oy[j];
                j--;
            }
            objs[j + 1] = o;
            oy[j + 1] = yv;
        }
        for (int i = 0; i < n; i++) {
            if (objs[i] instanceof Furn) drawFloorFurn(c, (Furn) objs[i], me, objs[i] == near);
            else drawSpy(c, (Spy) objs[i]);
        }

        // esplosione
        for (Spy sp : new Spy[]{human, ai}) {
            if (sp.boom > 0 && sp.room == me.room) {
                float pr = 1f - sp.boom / 0.6f;
                float r = 6f + pr * 14f;
                star(c, sp.x, sp.y - 10f, r, r * 0.5f, 9, 0xFFFF8A00);
                star(c, sp.x, sp.y - 10f, r * 0.7f, r * 0.35f, 9, 0xFFFFE040);
                star(c, sp.x, sp.y - 10f, r * 0.35f, r * 0.18f, 7, 0xFFFFFFFF);
            }
        }
        if (me.msgT > 0) {
            p.setTextSize(7.5f);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            float w = p.measureText(me.msg) + 10f;
            rrect(c, 80f - w / 2f, 40f, 80f + w / 2f, 52f, 3f, 0xCC000020);
            txt(c, me.msg, 80f, 48.5f, 7.5f, 0xFFFFFFFF, Paint.Align.CENTER, true);
        }
        if (me.flash > 0) rect(c, 0, 0, RW, RH, 0x55FF0000);
    }

    void trapMarker(Canvas c, Furn f, Spy me, float x, float y) {
        if (f.trap != 0 && f.trapOwner == owner(me)) {
            float pulse = 1f + 0.2f * (float) Math.sin(anim * 8);
            circ(c, x, y, 3.3f * pulse, 0xFF111122);
            circ(c, x, y, 2.5f * pulse, f.trap == 1 ? 0xFFFF3030 : 0xFF3A9BFF);
        }
    }

    void drawWallFurn(Canvas c, Furn f, Spy me, boolean near) {
        float x = f.x, y = f.y;
        if (f.type == 3) {
            rect(c, x - 10.5f, 11.5f, x + 10.5f, 24.5f, 0xFF3E2008);
            rect(c, x - 10, 12, x + 10, 24, 0xFF7A4520);
            rect(c, x - 8, 14, x + 8, 22, 0xFF6EBBE8);
            poly(c, 0xFF3F9A4C, 0, 0, x - 8f, 22f, x - 8f, 19f, x - 3f, 17f, x + 2f, 20f, x + 8f, 18f, x + 8f, 22f);
            circ(c, x + 4.5f, 16.5f, 1.5f, 0xFFFFE680);
            rect(c, x - 10, 12, x + 10, 12.8f, 0x44FFFFFF);
        } else {
            rect(c, x - 11.5f, 9, x + 11.5f, 30, 0xFF3E2008);
            rect(c, x - 10.5f, 10, x + 10.5f, 29.5f, 0xFF5A3216);
            for (int r = 0; r < 3; r++) {
                float sb = 16.5f + r * 6.5f;
                int idx = 0;
                for (float xx = x - 9.8f; xx < x + 9f; xx += 2.3f) {
                    int bc = BOOK_COL[(idx * 5 + r * 3 + (int) f.x) % 6];
                    float h = 4f + ((idx + r) % 3) * 0.7f;
                    rect(c, xx, sb - h, xx + 2f, sb, bc);
                    idx++;
                }
                rect(c, x - 10.5f, sb, x + 10.5f, sb + 0.9f, 0xFF3E2008);
            }
        }
        if (near) {
            float bob = (float) Math.sin(anim * 6) * 1.2f;
            poly(c, 0xFFFFE000, 0xFF8A6A00, 0.4f, x, y - 2f + bob, x - 3f, y + 3.5f + bob, x + 3f, y + 3.5f + bob);
        }
        trapMarker(c, f, me, x + 8f, y - 6f);
    }

    void drawFloorFurn(Canvas c, Furn f, Spy me, boolean near) {
        float sc = 0.85f + 0.25f * ((f.y - 34f) / 54f);
        oval(c, f.x - 12f * sc, f.y - 2.2f * sc, f.x + 12f * sc, f.y + 2.2f * sc, 0x44000000);
        c.save();
        c.translate(f.x, f.y);
        c.scale(sc, sc);
        if (f.type == 0) {
            rect(c, -12f, -4f, -10.4f, 0f, 0xFF5A3410);
            rect(c, 10.4f, -4f, 12f, 0f, 0xFF5A3410);
            rect(c, -12.5f, -12.5f, 12.5f, -4f, 0xFFA0612A);
            poly(c, 0xFFD9A25E, 0xFF8A5220, 0.4f, -11f, -17f, 11f, -17f, 13.5f, -12.5f, -13.5f, -12.5f);
            rect(c, -10.5f, -10.8f, -1f, -5.2f, 0xFF7A4418);
            rect(c, 1f, -10.8f, 10.5f, -5.2f, 0xFF7A4418);
            circ(c, -5.7f, -8f, 0.75f, 0xFFF0C030);
            circ(c, 5.7f, -8f, 0.75f, 0xFFF0C030);
            rect(c, -9f, -17.8f, -3f, -16.8f, 0xFFFFFFFF);
            rect(c, 6.8f, -20f, 7.4f, -17f, 0xFF444444);
            poly(c, 0xFFFFD84A, 0, 0, 5f, -23f, 9.5f, -23f, 10.5f, -20f, 4f, -20f);
        } else if (f.type == 1) {
            rect(c, -9.5f, -30f, 9.5f, -28.5f, 0xFF6D7692);
            rect(c, -9f, -28.5f, 9f, -1f, 0xFF8A93B0);
            rect(c, -8f, -27f, -0.8f, -3f, 0xFF9AA3C0);
            rect(c, 0.8f, -27f, 8f, -3f, 0xFF7F88A6);
            rect(c, -0.5f, -28.5f, 0.5f, -1f, 0xFF3E465E);
            circ(c, -2f, -14f, 0.9f, 0xFFF0C030);
            circ(c, 2f, -14f, 0.9f, 0xFFF0C030);
            rect(c, -9f, -1f, -7f, 0f, 0xFF3E465E);
            rect(c, 7f, -1f, 9f, 0f, 0xFF3E465E);
        } else {
            poly(c, 0xFF7A7F8C, 0xFF3C404C, 0.5f, -5.5f, -11f, 5.5f, -11f, 4.2f, -1f, -4.2f, -1f);
            rect(c, -2.4f, -10f, -1.9f, -2f, 0x33000000);
            rect(c, -0.25f, -10f, 0.25f, -2f, 0x33000000);
            rect(c, 1.9f, -10f, 2.4f, -2f, 0x33000000);
            oval(c, -6f, -12.8f, 6f, -9.4f, 0xFF9AA0AE);
            oval(c, -4.8f, -12.3f, 4.8f, -10f, 0xFF2B2E38);
            circ(c, -1.5f, -12f, 1.6f, 0xFFF2F2F2);
            circ(c, 1.8f, -12.6f, 1.3f, 0xFFE0E0E0);
        }
        c.restore();
        if (near) {
            float bob = (float) Math.sin(anim * 6) * 1.2f;
            float ty = f.y - (f.type == 1 ? 33f : 25f) * sc - bob;
            poly(c, 0xFFFFE000, 0xFF8A6A00, 0.4f, f.x - 3f, ty - 5f, f.x + 3f, ty - 5f, f.x, ty);
        }
        trapMarker(c, f, me, f.x + 10f * sc, f.y - 5f * sc);
    }

    void drawSpy(Canvas c, Spy sp) {
        float x = sp.x, y = sp.y;
        float sc = 0.62f + 0.3f * ((y - 34f) / 54f);
        boolean white = sp.human;
        int body = white ? 0xFFF6F6F6 : 0xFF17171F;
        int shade = white ? 0xFFC4C4D2 : 0xFF050509;
        int ln = white ? 0xFF15151F : 0xFFEDEDF5;
        int pants = white ? 0xFF6A6A80 : 0xFF2C2C3A;
        int dir = sp.faceRight ? 1 : -1;
        int skin = 0xFFFFD2A4, skinD = 0xFFD9A06E;
        boolean ko = sp.stun > 0;
        oval(c, x - 8f * sc, y - 2f * sc, x + 8f * sc, y + 2f * sc, 0x55000000);
        c.save();
        c.translate(x, y);
        c.scale(sc, sc);
        if (ko) {
            c.translate(0f, -3f);
            c.rotate(90f * dir);
        }
        float sw = ko ? 0f : (float) Math.sin(sp.walk * 0.45f) * 3f;
        float lx = -2.3f + sw * 0.5f, rx = 2.3f - sw * 0.5f;
        rect(c, lx - 1.5f, -9f, lx + 1.5f, -1.5f, pants);
        rect(c, rx - 1.5f, -9f, rx + 1.5f, -1.5f, pants);
        float so = dir > 0 ? 0f : -2.2f, se = dir > 0 ? 2.2f : 0f;
        rect(c, lx - 1.7f + so, -1.9f, lx + 1.7f + se, 0f, 0xFF0A0A0A);
        rect(c, rx - 1.7f + so, -1.9f, rx + 1.7f + se, 0f, 0xFF0A0A0A);
        // braccio dietro
        float bax = -dir * 6.4f;
        rect(c, bax - 1.3f, -19f, bax + 1.3f, -10f, shade);
        circ(c, bax, -9.3f, 1.5f, skinD);
        // cappotto
        poly(c, body, ln, 0.7f, -5f, -19.5f, 5f, -19.5f, 6.8f, -8f, -6.8f, -8f);
        rect(c, -6.8f, -9.4f, 6.8f, -8f, shade);
        rect(c, -5.9f, -14f, 5.9f, -12.6f, shade);
        rect(c, -1f, -14.2f, 1f, -12.4f, 0xFFE8C040);
        poly(c, shade, 0, 0, -2.8f, -19.5f, 2.8f, -19.5f, 0f, -14.6f);
        // braccio davanti
        if (sp.swing > 0 && !ko) {
            rect(c, dir * 3f, -18.3f, dir * 13f, -15.8f, body);
            circ(c, dir * 13.6f, -17f, 2.2f, skin);
        } else {
            float fax = dir * 6.4f;
            rect(c, fax - 1.3f, -19f, fax + 1.3f, -10f, body);
            circ(c, fax, -9.3f, 1.5f, skin);
        }
        // testa
        rect(c, -1.5f, -20.5f, 1.5f, -18.8f, skinD);
        oval(c, -3.6f, -26.6f, 3.6f, -19.4f, skin);
        poly(c, skin, skinD, 0.5f, dir * 2.8f, -24.6f, dir * 10f, -21.2f, dir * 3f, -20.8f);
        if (ko) {
            line(c, dir * 0.4f - 1f, -25f, dir * 0.4f + 1f, -23f, 0.5f, 0xFF000000);
            line(c, dir * 0.4f + 1f, -25f, dir * 0.4f - 1f, -23f, 0.5f, 0xFF000000);
        } else {
            circ(c, dir * 1.2f, -24.3f, 1.35f, 0xFFFFFFFF);
            circ(c, dir * 1.8f, -24.3f, 0.7f, 0xFF000000);
        }
        // cappello
        oval(c, -8.5f, -29.5f, 8.5f, -24.8f, ln);
        oval(c, -8f, -29f, 8f, -25.2f, body);
        rrect(c, -5f, -35.2f, 5f, -27f, 1.8f, ln);
        rrect(c, -4.5f, -34.7f, 4.5f, -27f, 1.5f, body);
        rect(c, -4.5f, -30.4f, 4.5f, -28.4f, ln);
        c.restore();

        if (ko) {
            float hx = x + dir * 23f * sc, hy = y - 3f * sc - 7f * sc;
            for (int i = 0; i < 3; i++) {
                float a = anim * 6f + i * 2.09f;
                star(c, hx + (float) Math.cos(a) * 6f * sc, hy + (float) Math.sin(a) * 2.5f * sc, 2.4f, 1f, 5, 0xFFFFE000);
            }
        }
        if (sp.actKind != 0) {
            float total = sp.actKind == 1 ? 1.0f : 0.6f;
            float pr = clamp(1f - sp.act / total, 0f, 1f);
            float by0 = y - 39f * sc;
            rrect(c, x - 8.5f, by0 - 0.5f, x + 8.5f, by0 + 3f, 1.5f, 0xAA000000);
            rect(c, x - 8f, by0, x - 8f + 16f * pr, by0 + 2.2f, 0xFFFFE030);
        }
    }

    void drawBtnIcon(Canvas c, int i, float cx, float cy, float r) {
        switch (i) {
            case 0:
                ring(c, cx - r * 0.12f, cy - r * 0.12f, r * 0.55f, r * 0.2f, 0xFFFFFFFF);
                line(c, cx + r * 0.3f, cy + r * 0.3f, cx + r * 0.8f, cy + r * 0.8f, r * 0.28f, 0xFFFFFFFF);
                break;
            case 1:
                star(c, cx, cy, r * 0.85f, r * 0.4f, 8, 0xFFFFE680);
                star(c, cx, cy, r * 0.5f, r * 0.25f, 8, 0xFFFFFFFF);
                break;
            case 2:
                circ(c, cx, cy + r * 0.12f, r * 0.62f, 0xFF15151B);
                circ(c, cx - r * 0.2f, cy - r * 0.08f, r * 0.17f, 0xFF8A8A98);
                line(c, cx + r * 0.3f, cy - r * 0.4f, cx + r * 0.55f, cy - r * 0.75f, r * 0.14f, 0xFFD8C080);
                star(c, cx + r * 0.62f, cy - r * 0.82f, r * 0.3f, r * 0.12f, 5, 0xFFFFE040);
                break;
            default:
                for (int k = 0; k < 5; k++) {
                    float yy = cy - r * 0.7f + k * r * 0.34f;
                    float x1 = (k % 2 == 0) ? cx - r * 0.55f : cx + r * 0.55f;
                    float x2 = (k % 2 == 0) ? cx + r * 0.55f : cx - r * 0.55f;
                    line(c, x1, yy, x2, yy + r * 0.34f, r * 0.17f, 0xFFFFFFFF);
                }
                break;
        }
    }

    void drawControls(Canvas c) {
        // joystick
        circ(c, jx, jy + 6f, jr, 0x33000000);
        circ(c, jx, jy, jr, 0x40000030);
        ring(c, jx, jy, jr, 6f, 0x99FFFFFF);
        ring(c, jx, jy, jr * 0.62f, 2f, 0x33FFFFFF);
        float ar = jr * 0.14f;
        poly(c, 0x77FFFFFF, 0, 0, jx, jy - jr * 0.86f, jx - ar, jy - jr * 0.7f, jx + ar, jy - jr * 0.7f);
        poly(c, 0x77FFFFFF, 0, 0, jx, jy + jr * 0.86f, jx - ar, jy + jr * 0.7f, jx + ar, jy + jr * 0.7f);
        poly(c, 0x77FFFFFF, 0, 0, jx - jr * 0.86f, jy, jx - jr * 0.7f, jy - ar, jx - jr * 0.7f, jy + ar);
        poly(c, 0x77FFFFFF, 0, 0, jx + jr * 0.86f, jy, jx + jr * 0.7f, jy - ar, jx + jr * 0.7f, jy + ar);
        float kx = jx + joyX * jr * 0.6f, ky = jy + joyY * jr * 0.6f;
        circ(c, kx, ky + 5f, jr * 0.38f, 0x55000000);
        circ(c, kx, ky, jr * 0.38f, 0xFF8C86E8);
        circ(c, kx, ky - jr * 0.03f, jr * 0.32f, 0xFFB9B4F8);
        circ(c, kx - jr * 0.1f, ky - jr * 0.14f, jr * 0.1f, 0x88FFFFFF);
        // pulsanti
        String[] names = {"CERCA", "COLPISCI", "BOMBA", "MOLLA"};
        int[] cols = {0xFF2EB04A, 0xFFD03030, 0xFFE08A20, 0xFF2F80E0};
        for (int i = 0; i < 4; i++) {
            boolean off = (i == 2 && human.bombs <= 0) || (i == 3 && human.springs <= 0);
            int base = off ? 0xFF55557A : cols[i];
            int dark = ((base & 0x00FEFEFE) >> 1) | 0xFF000000;
            float x = bx[i], y = by[i];
            circ(c, x, y + br * 0.1f, br, 0x55000000);
            circ(c, x, y, br, dark);
            circ(c, x, y - br * 0.05f, br * 0.92f, base);
            oval(c, x - br * 0.6f, y - br * 0.85f, x + br * 0.6f, y - br * 0.25f, 0x33FFFFFF);
            ring(c, x, y, br, 4f, 0xBBFFFFFF);
            drawBtnIcon(c, i, x, y - br * 0.2f, br * 0.42f);
            txt(c, names[i], x, y + br * 0.66f, br * 0.29f, 0xFFFFFFFF, Paint.Align.CENTER, true);
            if (i >= 2) {
                int n = i == 2 ? human.bombs : human.springs;
                circ(c, x + br * 0.74f, y - br * 0.74f, br * 0.27f, 0xFF111122);
                ring(c, x + br * 0.74f, y - br * 0.74f, br * 0.27f, 2f, 0xFFFFFFFF);
                txt(c, "" + n, x + br * 0.74f, y - br * 0.63f, br * 0.32f, 0xFFFFFFFF, Paint.Align.CENTER, true);
            }
        }
    }

    void drawOver(Canvas c) {
        rect(c, 0, 0, W, H, 0xAA000010);
        float cx = W / 2f;
        rrect(c, W * 0.08f, H * 0.32f, W * 0.92f, H * 0.66f, 40f, 0xEE1E1670);
        txtS(c, overTitle, cx, H * 0.43f, W * 0.12f, 0xFFFFE000, Paint.Align.CENTER, W * 0.007f);
        txt(c, overSub, cx, H * 0.43f + W * 0.09f, W * 0.04f, 0xFFFFFFFF, Paint.Align.CENTER, false);
        if (overT > 1f) {
            txtS(c, "Tocca per rigiocare", cx, H * 0.6f, W * 0.06f, 0xFF7CFF8A, Paint.Align.CENTER, 3f);
        }
    }
}
