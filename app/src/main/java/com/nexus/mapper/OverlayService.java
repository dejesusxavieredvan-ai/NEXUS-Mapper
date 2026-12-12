package com.nexus.mapper;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import rikka.shizuku.Shizuku;
import java.util.ArrayList;

public class OverlayService extends Service {
    static boolean running = false;
    private WindowManager wm;
    private final Injector inj = new Injector();
    private final ArrayList<Btn> btns = new ArrayList<>();
    private float mx = 1, my = 1;
    private LinearLayout bubble;
    private TextView bt, bSusp;
    private WindowManager.LayoutParams bp;
    private View capture, editor;
    private boolean suspended = false;

    static class Btn { String l = "", k = ""; float x, y, s = 44; }

    @Override public IBinder onBind(Intent i) { return null; }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private int[] scr() {
        DisplayMetrics d = new DisplayMetrics();
        ((DisplayManager) getSystemService(Context.DISPLAY_SERVICE)).getDisplay(0).getRealMetrics(d);
        return new int[]{d.widthPixels, d.heightPixels};
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }

    @Override
    public int onStartCommand(Intent in, int f, int id) {
        if (running) return START_NOT_STICKY;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("nx", "NEXUS", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "nx").setContentTitle("NEXUS Mapper ativo")
                .setSmallIcon(android.R.drawable.ic_menu_manage).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
        try {
            if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                toast("Ative o Shizuku e permita o NEXUS."); stopSelf(); return START_NOT_STICKY;
            }
        } catch (Throwable t) { toast("Shizuku indisponivel"); stopSelf(); return START_NOT_STICKY; }
        if (!inj.init()) { toast("Nao consegui ligar a injecao de toques (Android bloqueou)."); stopSelf(); return START_NOT_STICKY; }
        running = true;
        load();
        addBubble();
        addCapture();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        removeCapture();
        try { if (editor != null) wm.removeView(editor); } catch (Throwable t) { }
        try { if (bubble != null) wm.removeView(bubble); } catch (Throwable t) { }
        running = false;
        super.onDestroy();
    }

    // ---- mapa ----
    private void load() {
        btns.clear();
        try {
            JSONObject o = new JSONObject(getSharedPreferences("nx", 0).getString("map", "{}"));
            mx = (float) o.optDouble("mx", 1); my = (float) o.optDouble("my", 1);
            JSONArray a = o.optJSONArray("b");
            if (a != null) for (int i = 0; i < a.length(); i++) {
                JSONObject j = a.getJSONObject(i);
                Btn b = new Btn();
                b.l = j.optString("l"); b.k = j.optString("k");
                b.x = (float) j.optDouble("x"); b.y = (float) j.optDouble("y"); b.s = (float) j.optDouble("s", 44);
                btns.add(b);
            }
        } catch (Exception e) { }
    }

    private void persist() {
        try {
            JSONObject o = new JSONObject(getSharedPreferences("nx", 0).getString("map", "{}"));
            JSONArray a = new JSONArray();
            for (Btn b : btns) {
                JSONObject j = new JSONObject();
                j.put("l", b.l); j.put("k", b.k); j.put("x", b.x); j.put("y", b.y); j.put("s", b.s);
                a.put(j);
            }
            o.put("b", a);
            getSharedPreferences("nx", 0).edit().putString("map", o.toString()).apply();
        } catch (Exception e) { }
    }

    static String keyName(int k) {
        if (k >= KeyEvent.KEYCODE_A && k <= KeyEvent.KEYCODE_Z) return String.valueOf((char) ('A' + k - KeyEvent.KEYCODE_A));
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) return String.valueOf((char) ('0' + k - KeyEvent.KEYCODE_0));
        switch (k) {
            case KeyEvent.KEYCODE_SPACE: return "Espaço";
            case KeyEvent.KEYCODE_SHIFT_LEFT: case KeyEvent.KEYCODE_SHIFT_RIGHT: return "Shift";
            case KeyEvent.KEYCODE_CTRL_LEFT: case KeyEvent.KEYCODE_CTRL_RIGHT: return "Ctrl";
            case KeyEvent.KEYCODE_ALT_LEFT: case KeyEvent.KEYCODE_ALT_RIGHT: return "Alt";
            case KeyEvent.KEYCODE_TAB: return "Tab";
            case KeyEvent.KEYCODE_DPAD_UP: return "↑";
            case KeyEvent.KEYCODE_DPAD_DOWN: return "↓";
            case KeyEvent.KEYCODE_DPAD_LEFT: return "←";
            case KeyEvent.KEYCODE_DPAD_RIGHT: return "→";
        }
        return null;
    }

    // ---- bolinha flutuante ----
    private TextView tv(String t, int color, float radiusDp) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextColor(0xFFFFFFFF); v.setTextSize(14); v.setGravity(Gravity.CENTER);
        v.setPadding(dp(12), 0, dp(12), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(radiusDp)); g.setStroke(dp(1), 0xFFFFFFFF);
        v.setBackground(g);
        return v;
    }

    private void paintBubble(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(23)); g.setStroke(dp(2), 0xFFFFFFFF);
        bt.setBackground(g);
    }

    private void addBubble() {
        bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bt = tv("N", 0xCC8B5CF6, 23);
        bt.setTextSize(18);
        bubble.addView(bt, new LinearLayout.LayoutParams(dp(46), dp(46)));
        final LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setVisibility(View.GONE);
        TextView be = tv("✎ Editar teclas", 0xDD1E1033, 12);
        bSusp = tv("⏸ Suspender", 0xDD1E1033, 12);
        TextView bc = tv("✕ Fechar", 0xDD1E1033, 12);
        for (TextView v : new TextView[]{be, bSusp, bc}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40));
            lp.topMargin = dp(4);
            menu.addView(v, lp);
        }
        bubble.addView(menu);
        be.setOnClickListener(v -> { menu.setVisibility(View.GONE); startEdit(); });
        bSusp.setOnClickListener(v -> { menu.setVisibility(View.GONE); toggleSuspend(); });
        bc.setOnClickListener(v -> stopSelf());
        bp = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        bp.gravity = Gravity.TOP | Gravity.START; bp.x = dp(8); bp.y = dp(110);
        bt.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy; boolean mv;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); ox = bp.x; oy = bp.y; mv = false; return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) mv = true;
                        if (mv) { bp.x = ox + (int) dx; bp.y = oy + (int) dy; wm.updateViewLayout(bubble, bp); }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (!mv) menu.setVisibility(menu.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                        return true;
                }
                return false;
            }
        });
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        wm.addView(bubble, bp);
    }

    private void toggleSuspend() {
        suspended = !suspended;
        if (suspended) { removeCapture(); bt.setText("⏸"); paintBubble(0xCCEF4444); bSusp.setText("▶ Retomar"); }
        else { addCapture(); bt.setText("N"); paintBubble(0xCC8B5CF6); bSusp.setText("⏸ Suspender"); }
    }

    // ---- captura de teclado e mouse (modo jogo) ----
    private void addCapture() {
        if (capture != null) return;
        capture = new Cap(this);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        wm.addView(capture, p);
        capture.requestFocus();
    }

    private void removeCapture() {
        if (capture == null) return;
        try { wm.removeView(capture); } catch (Throwable t) { }
        capture = null;
    }

    private void drawBtns(Canvas c, Paint p, int alpha) {
        int[] s = scr();
        for (Btn b : btns) {
            float cx = b.x / 100f * s[0], cy = b.y / 100f * s[1], r = dp(b.s) * 0.55f;
            p.setStyle(Paint.Style.FILL); p.setColor(0x8B5CF6); p.setAlpha(alpha);
            p.setColor(((alpha & 0xFF) << 24) | 0x8B5CF6);
            c.drawCircle(cx, cy, r, p);
            p.setColor(((Math.min(255, alpha + 80)) << 24) | 0xFFFFFF);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(1.5f));
            c.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(dp(10));
            c.drawText(b.k, cx, cy + dp(4), p);
        }
    }

    class Cap extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int last = 0;
        private boolean aimOn = false;
        private float ax, ay;
        private final Runnable idle = () -> { if (aimOn) { inj.up(0); aimOn = false; } };

        Cap(Context c) { super(c); setFocusable(true); setFocusableInTouchMode(true); }

        @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) requestPointerCapture(); }
        @Override protected void onDraw(Canvas c) { drawBtns(c, p, 60); }
        @Override protected void onDetachedFromWindow() {
            releaseAll(); removeCallbacks(idle); super.onDetachedFromWindow();
        }

        private void releaseAll() { for (int i = 0; i <= btns.size(); i++) inj.up(i); aimOn = false; }

        private boolean has(String n) { for (Btn b : btns) if (b.k.equals(n)) return true; return false; }

        private void press(String n, boolean down) {
            int[] s = scr();
            for (int i = 0; i < btns.size(); i++) {
                Btn b = btns.get(i);
                if (!b.k.equals(n)) continue;
                if (down) inj.down(1 + i, b.x / 100f * s[0], b.y / 100f * s[1]); else inj.up(1 + i);
            }
        }

        @Override public boolean onKeyDown(int kc, KeyEvent e) {
            String n = keyName(kc);
            if (n == null || !has(n)) return false;
            if (e.getRepeatCount() == 0) press(n, true);
            return true;
        }

        @Override public boolean onKeyUp(int kc, KeyEvent e) {
            String n = keyName(kc);
            if (n == null || !has(n)) return false;
            press(n, false);
            return true;
        }

        private void aim(float dx, float dy) {
            int[] s = scr();
            float cx = 0.72f * s[0], cy = 0.46f * s[1];
            for (Btn b : btns) if (b.k.equals("Mouse Mover")) { cx = b.x / 100f * s[0]; cy = b.y / 100f * s[1]; }
            float r = Math.min(s[0], s[1]) * 0.2f;
            if (!aimOn) { ax = cx; ay = cy; inj.down(0, ax, ay); aimOn = true; }
            ax += dx * mx * 1.2f; ay += dy * my * 1.2f;
            if (Math.hypot(ax - cx, ay - cy) > r) { inj.up(0); aimOn = false; }
            else inj.move(0, ax, ay);
            removeCallbacks(idle); postDelayed(idle, 140);
        }

        @Override public boolean onCapturedPointerEvent(MotionEvent e) {
            String[] names = {"Mouse Esq", "Mouse Dir", "Mouse Meio", "Mouse Lat 1", "Mouse Lat 2"};
            int[] bits = {1, 2, 4, 8, 16};
            int bs = e.getButtonState(), ch = bs ^ last;
            for (int i = 0; i < 5; i++) if ((ch & bits[i]) != 0) press(names[i], (bs & bits[i]) != 0);
            last = bs;
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_HOVER_MOVE) aim(e.getX(), e.getY());
            if (a == MotionEvent.ACTION_SCROLL) {
                final String n = e.getAxisValue(MotionEvent.AXIS_VSCROLL) > 0 ? "Scroll ↑" : "Scroll ↓";
                press(n, true); postDelayed(() -> press(n, false), 70);
            }
            return true;
        }
    }

    // ---- editor das teclas por cima do jogo ----
    private void startEdit() {
        removeCapture();
        editor = new Edt(this);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        wm.addView(editor, p);
        editor.requestFocus();
    }

    private void closeEdit() {
        persist();
        try { wm.removeView(editor); } catch (Throwable t) { }
        editor = null;
        if (!suspended) addCapture();
    }

    class Edt extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int sel = -1;

        Edt(Context c) { super(c); setFocusable(true); setFocusableInTouchMode(true); }

        @Override protected void onDraw(Canvas c) {
            c.drawColor(0x99000000);
            drawBtns(c, p, 170);
            int[] s = scr();
            if (sel >= 0) {
                Btn b = btns.get(sel);
                p.setStyle(Paint.Style.STROKE); p.setColor(0xFFEC4899); p.setStrokeWidth(dp(3));
                c.drawCircle(b.x / 100f * s[0], b.y / 100f * s[1], dp(b.s) * 0.62f, p);
            }
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF8B5CF6);
            c.drawRoundRect(s[0] - dp(130), dp(8), s[0] - dp(8), dp(52), dp(12), dp(12), p);
            p.setColor(0xFFFFFFFF); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(dp(15));
            c.drawText("✓ Salvar", s[0] - dp(69), dp(36), p);
            p.setTextAlign(Paint.Align.LEFT); p.setTextSize(dp(13));
            c.drawText("Arraste os botões. Toque num e aperte uma tecla pra trocar.", dp(16), dp(36), p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int[] s = scr();
            float x = e.getX(), y = e.getY();
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                if (x > s[0] - dp(130) && y < dp(56)) { closeEdit(); return true; }
                sel = -1;
                for (int i = 0; i < btns.size(); i++) {
                    Btn b = btns.get(i);
                    if (Math.hypot(x - b.x / 100f * s[0], y - b.y / 100f * s[1]) < dp(b.s) * 0.7f) sel = i;
                }
            } else if (e.getAction() == MotionEvent.ACTION_MOVE && sel >= 0) {
                Btn b = btns.get(sel);
                b.x = Math.max(2, Math.min(98, x / s[0] * 100f));
                b.y = Math.max(4, Math.min(96, y / s[1] * 100f));
            }
            invalidate();
            return true;
        }

        @Override public boolean onKeyDown(int kc, KeyEvent e) {
            String n = keyName(kc);
            if (sel >= 0 && n != null) { btns.get(sel).k = n; invalidate(); return true; }
            return false;
        }
    }
}
