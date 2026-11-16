package dev.synctablet;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Lo que el simulador pone encima de la hoja: el voltaje de cada nodo, la
 * corriente de cada componente con su flecha, los puntitos que corren por
 * donde va la corriente y los avisos. Solo en pantalla: nunca se guarda ni se
 * exporta (como las notas).
 */
final class CircuitView {
    private static final int DOT = 0xFFF59E0B, VOLT = 0xFF2563EB, AMP = 0xFF059669, BAD = 0xFFDC2626, WARN = 0xFFB45309;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final long start = System.nanoTime();

    CircuitView() {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        text.setFakeBoldText(true);
    }

    /**
     * Dibuja sobre una página ya transformada a sus coordenadas. `k`: unidades de
     * la hoja por dp (para que lo dibujado mida igual con cualquier zoom).
     * Devuelve si hay algo que se mueve (hay que volver a pintar).
     */
    boolean draw(Canvas c, Circuit.Result r, float k, boolean dark, int meterNode) {
        float t = (System.nanoTime() - start) / 1e9f;
        float y = 30;
        if (r.error != null) {
            y = banner(c, "⚠  " + r.error, BAD, 30, y, k);
        }
        for (String w : r.warnings) y = banner(c, "•  " + w, WARN, 30, y, k);
        // Componentes con problemas: un anillo rojo.
        for (Circuit.Elem e : r.elems) {
            if (e.problem == null) continue;
            ShapeTools.Spec s = e.part.spec;
            float mx = (s.x0 + s.x1) / 2, my = (s.y0 + s.y1) / 2;
            line.setColor(e.simulated ? BAD : 0x99888888);
            line.setStrokeWidth(2.2f * k);
            line.setPathEffect(e.simulated ? null : new android.graphics.DashPathEffect(new float[] {5 * k, 4 * k}, 0));
            float rad = Math.max(30, (float) Math.hypot(s.x1 - s.x0, s.y1 - s.y0) * 0.35f);
            c.drawCircle(mx, my, rad, line);
            line.setPathEffect(null);
            pill(c, e.name + ": " + e.problem, mx - rad, my + rad + 4 * k, e.simulated ? BAD : 0xFF6B7280, k, false);
        }
        if (r.error != null || r.nodeV.length == 0) return false;
        boolean moving = false;
        // Puntitos: corren en el sentido de la corriente; más rápido cuanto más corriente.
        fill.setColor(DOT);
        float spacing = 22, rad = 2.8f * k;
        for (Circuit.Flow f : r.flows) {
            double mag = f.i.abs();
            if (mag < 1e-12) continue;
            float len = (float) Math.hypot(f.x1 - f.x0, f.y1 - f.y0);
            if (len < 1) continue;
            float ux = (f.x1 - f.x0) / len, uy = (f.y1 - f.y0) / len;
            float speed = (float) (14 * Math.log10(1 + mag / 1e-6));
            float off;
            if (r.ac) {
                // En alterna van y vuelven, con la fase de su corriente.
                float amp = spacing * 0.45f * Math.min(1, speed / 60f + 0.25f);
                off = amp * (float) Math.sin(2 * Math.PI * 0.7 * t + Math.toRadians(f.i.deg())) + spacing / 2;
            } else {
                float dir = f.i.re >= 0 ? 1 : -1;
                off = ((dir * speed * t) % spacing + spacing) % spacing;
            }
            for (float d = off; d < len; d += spacing) c.drawCircle(f.x0 + ux * d, f.y0 + uy * d, rad, fill);
            moving = true;
        }
        // Corriente de cada componente: valor y flecha, del lado contrario a su etiqueta.
        for (Circuit.Elem e : r.elems) {
            if (!e.simulated || e.problem != null) continue;
            ShapeTools.Spec s = e.part.spec;
            float dx = s.x1 - s.x0, dy = s.y1 - s.y0, len = Math.max(1, (float) Math.hypot(dx, dy));
            float ux = dx / len, uy = dy / len, nx = -uy, ny = ux;
            // La etiqueta va arriba (o a la derecha): esto, al otro lado.
            if (!(ny > 0 || (ny == 0 && nx < 0))) { nx = -nx; ny = -ny; }
            float off = Circuit.isSwitch(s.kind) ? 34 : s.kind == ShapeTools.VOLTAGE || s.kind == ShapeTools.AC || s.kind == ShapeTools.CURRENT
                    || s.kind == ShapeTools.LAMP || s.kind == ShapeTools.MOTOR || s.kind == ShapeTools.VOLTMETER || s.kind == ShapeTools.AMMETER
                    || s.kind == ShapeTools.DEP_VOLTAGE || s.kind == ShapeTools.DEP_CURRENT ? 52 : 34;
            float mx = (s.x0 + s.x1) / 2 + nx * off, my = (s.y0 + s.y1) / 2 + ny * off;
            String label;
            if (s.kind == ShapeTools.VOLTMETER) label = Circuit.phasor(e.v.neg(), "V", r.ac);
            else label = Circuit.phasor(r.ac ? e.i : new Circuit.Cx(Math.abs(e.i.re), 0), "A", r.ac);
            // Flechita en el sentido real (en alterna, el de referencia).
            float sgn = r.ac || e.i.re >= 0 ? 1 : -1;
            if (s.kind != ShapeTools.VOLTMETER && e.i.abs() > 1e-15) {
                float ax = mx - ux * sgn * 14, ay = my - uy * sgn * 14, bx = mx + ux * sgn * 14, by = my + uy * sgn * 14;
                line.setColor(AMP);
                line.setStrokeWidth(2f * k);
                c.drawLine(ax, ay, bx, by, line);
                path.reset();
                path.moveTo(bx - ux * sgn * 7 + nx * 5, by - uy * sgn * 7 + ny * 5);
                path.lineTo(bx, by);
                path.lineTo(bx - ux * sgn * 7 - nx * 5, by - uy * sgn * 7 - ny * 5);
                c.drawPath(path, line);
                my += ny * 10 * k;
                mx += nx * 10 * k;
            }
            pill(c, label, mx, my, s.kind == ShapeTools.VOLTMETER ? VOLT : AMP, k, true);
        }
        // Voltaje de cada nodo (respecto a tierra).
        for (int n = 1; n < r.nodeV.length; n++) {
            float[] at = r.nodeAt[n];
            if (at == null || r.floating[n]) continue;
            String v = "V" + n + " = " + Circuit.phasor(r.nodeV[n], "V", r.ac);
            pill(c, v, at[0] - 6 * k, at[1] - 22 * k, n == meterNode ? 0xFF7C3AED : VOLT, k, false);
            fill.setColor(n == meterNode ? 0xFF7C3AED : VOLT);
            c.drawCircle(at[0], at[1], 3.4f * k, fill);
        }
        return moving;
    }

    /** Pastilla de cristal con texto; `center`: centrada en (x, y). */
    private void pill(Canvas c, String s, float x, float y, int color, float k, boolean center) {
        text.setTextSize(11.5f * k);
        float w = text.measureText(s), h = 18 * k, pad = 6 * k;
        float left = center ? x - w / 2 - pad : x;
        box.set(left, y - h / 2, left + w + 2 * pad, y + h / 2);
        fill.setColor(0xEEFFFFFF);
        c.drawRoundRect(box, h / 2, h / 2, fill);
        line.setColor(color & 0x00FFFFFF | 0x66000000);
        line.setStrokeWidth(1f * k);
        c.drawRoundRect(box, h / 2, h / 2, line);
        text.setColor(color);
        c.drawText(s, left + pad, y + 4 * k, text);
    }

    /** Aviso a lo ancho de arriba de la hoja; devuelve dónde va el siguiente. */
    private float banner(Canvas c, String s, int color, float x, float y, float k) {
        text.setTextSize(12.5f * k);
        float maxW = Ink.W - 2 * x - 16 * k;
        // Corta en renglones a mano (el texto puede ser largo).
        java.util.ArrayList<String> lines = new java.util.ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : s.split(" ")) {
            String tryLine = cur.length() == 0 ? word : cur + " " + word;
            if (text.measureText(tryLine) > maxW && cur.length() > 0) {
                lines.add(cur.toString());
                cur = new StringBuilder(word);
            } else {
                cur = new StringBuilder(tryLine);
            }
        }
        if (cur.length() > 0) lines.add(cur.toString());
        float lh = 17 * k, h = lines.size() * lh + 10 * k;
        box.set(x, y, Ink.W - x, y + h);
        fill.setColor(0xF2FFFFFF);
        c.drawRoundRect(box, 10 * k, 10 * k, fill);
        line.setColor(color);
        line.setStrokeWidth(1.4f * k);
        c.drawRoundRect(box, 10 * k, 10 * k, line);
        text.setColor(color);
        for (int i = 0; i < lines.size(); i++) c.drawText(lines.get(i), x + 8 * k, y + 5 * k + (i + 0.8f) * lh, text);
        return y + h + 6 * k;
    }
}
