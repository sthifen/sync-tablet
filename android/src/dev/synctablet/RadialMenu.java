package dev.synctablet;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * La rueda de componentes: sale donde se toca la hoja. Primero las categorías
 * alrededor del dedo; al elegir una, sus componentes; al elegir uno, se pone
 * justo ahí. El centro ✕ vuelve atrás o cierra; tocar fuera cierra.
 */
final class RadialMenu extends View {
    interface Listener {
        void onPick(int kind);

        void onClose();
    }

    static final class Group {
        final String name;
        final int icon;
        final int[] kinds;
        final String[] names;

        Group(String name, int icon, int[] kinds, String[] names) {
            this.name = name;
            this.icon = icon;
            this.kinds = kinds;
            this.names = names;
        }
    }

    private final Group[] groups;
    private final Listener listener;
    private final float density;
    private final boolean dark;
    private float cx, cy;
    /** −1: las categorías; si no, el grupo abierto. */
    private int open = -1;
    private float progress;
    private ValueAnimator anim;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float[][] centers = new float[0][];

    RadialMenu(Context c, Group[] groups, float x, float y, boolean dark, Listener listener) {
        super(c);
        this.groups = groups;
        this.listener = listener;
        this.dark = dark;
        density = c.getResources().getDisplayMetrics().density;
        cx = x;
        cy = y;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        setContentDescription("Rueda de componentes");
        animateIn();
    }

    private float dp(float v) {
        return v * density;
    }

    private void animateIn() {
        if (anim != null) anim.cancel();
        progress = 0;
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(420);
        anim.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    private int count() {
        return open < 0 ? groups.length : groups[open].kinds.length;
    }

    private float radius() {
        int n = count();
        return open < 0 ? dp(100) : dp(n <= 5 ? 118 : n <= 7 ? 130 : 142);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        clamp();
    }

    /** La rueda entera dentro de la pantalla (el componente se pone igual donde se tocó). */
    private void clamp() {
        float reach = dp(142 + 46);
        if (getWidth() > 2 * reach) cx = Math.max(reach, Math.min(getWidth() - reach, cx));
        if (getHeight() > 2 * reach) cy = Math.max(reach, Math.min(getHeight() - reach, cy));
    }

    @Override
    protected void onDraw(Canvas c) {
        int n = count();
        float R = radius(), item = dp(44);
        // El disco de fondo.
        float grow = new OvershootInterpolator(1.2f).getInterpolation(Math.min(1, progress * 1.6f));
        fill.setColor(dark ? 0x33000000 : 0x140F172A);
        c.drawCircle(cx, cy, (R + item + dp(10)) * grow, fill);
        centers = new float[n][];
        for (int i = 0; i < n; i++) {
            float local = Math.max(0, Math.min(1, (progress - i * 0.05f) / 0.6f));
            float s = new OvershootInterpolator(1.6f).getInterpolation(local);
            double a = -Math.PI / 2 + 2 * Math.PI * i / n;
            float x = cx + (float) (R * s * Math.cos(a)), y = cy + (float) (R * s * Math.sin(a));
            centers[i] = new float[] {x, y};
            int kind = open < 0 ? groups[i].icon : groups[open].kinds[i];
            String name = open < 0 ? groups[i].name : groups[open].names[i];
            float r = item * Math.max(0.01f, s);
            // Sombra suave y el botón.
            fill.setColor(0x220F172A);
            c.drawCircle(x, y + dp(3), r + dp(2), fill);
            fill.setColor(open < 0 ? (dark ? 0xFF134E4A : 0xFFECFDF5) : (dark ? 0xFF1F2937 : 0xFFFFFFFF));
            c.drawCircle(x, y, r, fill);
            if (local < 0.4f) continue;
            drawSymbol(c, kind, x, y - dp(6), dp(52) * Math.min(1, s), dark ? 0xFF5EEAD4 : 0xFF0F766E);
            text.setTextSize(dp(10.5f));
            text.setColor(dark ? 0xFFE5E7EB : 0xFF1F2937);
            text.setAlpha(Math.round(255 * Math.min(1, local)));
            c.drawText(fit(name, r * 1.8f), x, y + dp(24), text);
            text.setAlpha(255);
        }
        // El centro: ✕ (o ← cuando está abierto un grupo).
        float cr = dp(26) * grow;
        fill.setColor(dark ? 0xFFE5E7EB : 0xFF0F172A);
        c.drawCircle(cx, cy, cr, fill);
        line.setColor(dark ? 0xFF0F172A : 0xFFFFFFFF);
        line.setStrokeWidth(dp(2.4f));
        float k = dp(7) * grow;
        if (open < 0) {
            c.drawLine(cx - k, cy - k, cx + k, cy + k, line);
            c.drawLine(cx + k, cy - k, cx - k, cy + k, line);
        } else {
            c.drawLine(cx + k, cy, cx - k, cy, line);
            c.drawLine(cx - k, cy, cx - k * 0.2f, cy - k * 0.8f, line);
            c.drawLine(cx - k, cy, cx - k * 0.2f, cy + k * 0.8f, line);
        }
    }

    private String fit(String s, float w) {
        if (text.measureText(s) <= w) return s;
        while (s.length() > 3 && text.measureText(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    /** El símbolo del componente (de ShapeTools) en una caja de `w` de ancho centrada en (x, y). */
    private void drawSymbol(Canvas c, int kind, float x, float y, float w, int color) {
        boolean three = kind >= ShapeTools.NPN && kind <= ShapeTools.BUFFER;
        float[] xy = kind == ShapeTools.GROUND ? new ShapeTools.Spec(kind, 30, 0, 30, 14, 0).points()
                : new ShapeTools.Spec(kind, three ? 8 : 0, 15, three ? 44 : 60, 15, 0).points();
        float k = w / 60f;
        line.setColor(color);
        line.setStrokeWidth(dp(1.9f));
        path.reset();
        boolean up = true;
        for (int i = 0; i + 1 < xy.length; i += 2) {
            if (Float.isNaN(xy[i])) {
                up = true;
                continue;
            }
            float px = x + (xy[i] - 30) * k, py = y + (xy[i + 1] - 15) * k;
            if (up) path.moveTo(px, py);
            else path.lineTo(px, py);
            up = false;
        }
        c.drawPath(path, line);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
        float x = e.getX(), y = e.getY();
        if (Math.hypot(x - cx, y - cy) < dp(30)) {
            if (open >= 0) {
                open = -1;
                animateIn();
            } else {
                listener.onClose();
            }
            return true;
        }
        for (int i = 0; i < centers.length; i++) {
            if (centers[i] == null || Math.hypot(x - centers[i][0], y - centers[i][1]) > dp(46)) continue;
            performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            if (open < 0) {
                open = i;
                animateIn();
            } else {
                listener.onPick(groups[open].kinds[i]);
            }
            return true;
        }
        listener.onClose();
        return true;
    }
}
