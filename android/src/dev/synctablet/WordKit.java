package dev.synctablet;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.AlignmentSpan;
import android.text.style.BackgroundColorSpan;
import android.text.style.BulletSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.LeadingMarginSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.SubscriptSpan;
import android.text.style.SuperscriptSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;

/**
 * Lo de escribir con formato que comparten Documentos y el modo Word de la hoja:
 * la pestaña Inicio como la de Word de escritorio (Portapapeles, Fuente con el
 * nombre y el tamaño a la izquierda y N K S debajo, Párrafo y Estilos), las
 * órdenes sobre el texto y cómo se guardan los estilos.
 *
 * Los tamaños se guardan relativos al texto del cuadro (RelativeSizeSpan): así
 * un cuadro que se estira en la hoja crece entero, como en Documentos.
 */
final class WordKit {
    /** Unidades de la hoja por punto: la hoja (1000 de ancho) es un A4 (595 pt). */
    static final float PT = Ink.W / 595f;
    /** Márgenes de Word (2,5 cm) en unidades de la hoja. */
    static final float MARGIN = 119;
    /** Interlineado de Word (1,08 sobre la altura de la letra). */
    static final float LINE_SPACING = 1.08f;
    /** Letra de Word por defecto: 11 pt. */
    static final float BASE_PT = 11;
    static final String[] FONTS = {"Calibri", "Arial", "Times New Roman", "Cambria", "Georgia", "Verdana", "Segoe UI", "Courier New", "Comic Sans MS"};
    static final int[] SIZES = {8, 9, 10, 10, 11, 12, 14, 16, 18, 20, 22, 24, 26, 28, 36, 48, 72};
    /** Azul de los títulos de Word. */
    static final int HEADING_BLUE = 0xFF2F5496;
    private static final int[] FONT_COLORS = {0xFF000000, 0xFF7F7F7F, 0xFFC00000, 0xFFFF0000, 0xFFFFC000, 0xFFFFFF00, 0xFF92D050, 0xFF00B050,
            0xFF00B0F0, 0xFF0070C0, 0xFF002060, 0xFF7030A0};
    private static final int[] HIGHLIGHTS = {0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFFFF00FF, 0xFF0000FF, 0xFFFF0000, 0xFF808080, 0xFFD3D3D3};

    private WordKit() {
    }

    /** La letra de Android que más se parece a la de Word. */
    static Typeface typeface(String name) {
        if (name == null) return Typeface.SANS_SERIF;
        switch (name) {
            case "Times New Roman": case "Cambria": case "Georgia": return Typeface.SERIF;
            case "Courier New": return Typeface.MONOSPACE;
            case "Comic Sans MS": return Typeface.create("casual", Typeface.NORMAL);
            default: return Typeface.SANS_SERIF;
        }
    }

    /** Fuente con su nombre de Word (así sale al exportar); se pinta con la parecida de Android. */
    static final class FontSpan extends TypefaceSpan {
        FontSpan(String name) {
            super(name);
        }

        @Override
        public void updateDrawState(TextPaint p) {
            apply(p);
        }

        @Override
        public void updateMeasureState(TextPaint p) {
            apply(p);
        }

        private void apply(TextPaint p) {
            Typeface old = p.getTypeface();
            int style = old == null ? Typeface.NORMAL : old.getStyle();
            Typeface tf = Typeface.create(typeface(getFamily()), style);
            int fake = style & ~tf.getStyle();
            if ((fake & Typeface.BOLD) != 0) p.setFakeBoldText(true);
            if ((fake & Typeface.ITALIC) != 0) p.setTextSkewX(-0.25f);
            p.setTypeface(tf);
        }
    }

    // ------------------------------------------------------------ estilos a JSON y vuelta

    /** Los estilos del texto, como los guarda Documentos (más fuente, índices y sangría). */
    static JSONArray spans(Spanned s) {
        JSONArray a = new JSONArray();
        try {
            for (Object span : s.getSpans(0, s.length(), Object.class)) {
                int st = s.getSpanStart(span), en = s.getSpanEnd(span);
                if (st < 0 || en <= st) continue;
                JSONObject o = new JSONObject().put("s", st).put("e", en);
                if (span instanceof StyleSpan) o.put("k", "style").put("v", ((StyleSpan) span).getStyle());
                else if (span instanceof UnderlineSpan) o.put("k", "u");
                else if (span instanceof StrikethroughSpan) o.put("k", "strike");
                else if (span instanceof RelativeSizeSpan) o.put("k", "size").put("v", ((RelativeSizeSpan) span).getSizeChange());
                else if (span instanceof ForegroundColorSpan) o.put("k", "color").put("v", ((ForegroundColorSpan) span).getForegroundColor());
                else if (span instanceof BackgroundColorSpan) o.put("k", "bg").put("v", ((BackgroundColorSpan) span).getBackgroundColor());
                else if (span instanceof AlignmentSpan) o.put("k", "align").put("v", ((AlignmentSpan) span).getAlignment().name());
                else if (span instanceof BulletSpan) o.put("k", "bullet");
                else if (span instanceof FontSpan) o.put("k", "font").put("v", ((FontSpan) span).getFamily());
                else if (span instanceof SuperscriptSpan) o.put("k", "sup");
                else if (span instanceof SubscriptSpan) o.put("k", "sub");
                else if (span instanceof Indent) o.put("k", "indent").put("v", ((Indent) span).level);
                else if (span instanceof Justify) o.put("k", "justify");
                else continue;
                a.put(o);
            }
        } catch (JSONException ignored) {
        }
        return a;
    }

    static Object make(JSONObject o) {
        switch (o.optString("k")) {
            case "style": return new StyleSpan(o.optInt("v"));
            case "u": return new UnderlineSpan();
            case "strike": return new StrikethroughSpan();
            case "size": return new RelativeSizeSpan((float) o.optDouble("v", 1));
            case "color": return new ForegroundColorSpan(o.optInt("v"));
            case "bg": return new BackgroundColorSpan(o.optInt("v"));
            case "align":
                try {
                    return new AlignmentSpan.Standard(Layout.Alignment.valueOf(o.optString("v")));
                } catch (IllegalArgumentException e) {
                    return null;
                }
            case "bullet": return new BulletSpan(18, 0xFF374151);
            case "font": return new FontSpan(o.optString("v", "Calibri"));
            case "sup": return new SuperscriptSpan();
            case "sub": return new SubscriptSpan();
            case "indent": return new Indent(o.optInt("v", 1));
            case "justify": return new Justify();
            default: return null;
        }
    }

    /** Texto con sus estilos guardados. */
    static SpannableStringBuilder build(String text, String spansJson) {
        SpannableStringBuilder b = new SpannableStringBuilder(text == null ? "" : text);
        if (spansJson == null || spansJson.isEmpty()) return b;
        try {
            JSONArray a = new JSONArray(spansJson);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                int st = Math.max(0, Math.min(b.length(), o.optInt("s"))), en = Math.max(st, Math.min(b.length(), o.optInt("e")));
                Object span = make(o);
                if (span instanceof Justify) {
                    b.setSpan(span, 0, b.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
                    continue;
                }
                if (span == null || en <= st) continue;
                boolean para = span instanceof AlignmentSpan || span instanceof BulletSpan || span instanceof Indent;
                if (para) {
                    // Un estilo de párrafo tiene que empezar y acabar en un salto de línea.
                    while (st > 0 && b.charAt(st - 1) != '\n') st--;
                    while (en < b.length() && b.charAt(en - 1) != '\n') en++;
                }
                b.setSpan(span, st, en, para ? Spanned.SPAN_PARAGRAPH : Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
            }
        } catch (JSONException ignored) {
        }
        return b;
    }

    /** Todo el cuadro justificado (Android justifica por cuadro, no por párrafo). */
    static final class Justify implements android.text.NoCopySpan {
    }

    static boolean justified(Spanned s) {
        return s.getSpans(0, s.length(), Justify.class).length > 0;
    }

    /** Sangría por niveles (Aumentar / Disminuir sangría). */
    static final class Indent extends LeadingMarginSpan.Standard {
        final int level;

        Indent(int level) {
            super(level * 40);
            this.level = level;
        }
    }

    // ------------------------------------------------------------ el editor

    /** Lo que se edita: un campo de texto, el tamaño en pt del texto sin tamaño propio y el aviso de cambio. */
    interface Target {
        EditText edit();

        float basePt();

        void changed();
    }

    /** Un campo que avisa al mover el cursor (para encender N, K, S y poner la fuente y el tamaño). */
    static final class Edit extends EditText {
        Runnable onSelection;

        Edit(Context c) {
            super(c);
            setVerticalScrollBarEnabled(false);
        }

        /**
         * Tan alto como su texto, aunque pase de la pantalla: el cuadro va pegado a la
         * hoja y es la hoja la que se mueve. Si se quedara del alto de la ventana,
         * el texto se desplazaría por dentro (con la rueda o al elegir con el mouse)
         * y dejaría de coincidir con la hoja.
         */
        @Override
        protected void onMeasure(int ws, int hs) {
            super.onMeasure(ws, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        }

        @Override
        public void scrollTo(int x, int y) {
            super.scrollTo(0, 0);
        }

        @Override
        protected void onSelectionChanged(int selStart, int selEnd) {
            super.onSelectionChanged(selStart, selEnd);
            if (onSelection != null) onSelection.run();
        }
    }

    private static int[] sel(Target t) {
        EditText e = t.edit();
        int a = Math.max(0, e.getSelectionStart()), b = Math.max(0, e.getSelectionEnd());
        return new int[] {Math.min(a, b), Math.max(a, b)};
    }

    private static int[] paragraphs(Target t) {
        Editable e = t.edit().getText();
        int[] s = sel(t);
        int start = s[0], end = s[1];
        while (start > 0 && e.charAt(start - 1) != '\n') start--;
        while (end < e.length() && e.charAt(end) != '\n') end++;
        return new int[] {start, end};
    }

    /**
     * Pone o quita un estilo como Word: con texto elegido, a ese texto; sin nada
     * elegido, a lo que se escriba desde el cursor.
     */
    private static <T> void toggle(Target t, Class<T> kind, java.util.function.Predicate<T> same, java.util.function.Supplier<Object> make) {
        Editable e = t.edit().getText();
        int[] s = sel(t);
        boolean had = false;
        for (T sp : e.getSpans(s[0], s[1], kind)) {
            if (!same.test(sp)) continue;
            int st = e.getSpanStart(sp), en = e.getSpanEnd(sp);
            if (s[0] == s[1] && (s[0] < st || s[0] > en)) continue;
            had = true;
            e.removeSpan(sp);
            if (st < s[0]) e.setSpan(make.get(), st, s[0], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (en > s[1]) e.setSpan(make.get(), s[1], en, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        }
        if (!had) e.setSpan(make.get(), s[0], s[1], s[0] == s[1] ? Spanned.SPAN_INCLUSIVE_INCLUSIVE : Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        t.changed();
    }

    static void style(Target t, int style) {
        toggle(t, StyleSpan.class, sp -> sp.getStyle() == style, () -> new StyleSpan(style));
    }

    static void underline(Target t) {
        toggle(t, UnderlineSpan.class, sp -> true, UnderlineSpan::new);
    }

    static void strike(Target t) {
        toggle(t, StrikethroughSpan.class, sp -> true, StrikethroughSpan::new);
    }

    static void sub(Target t) {
        toggle(t, SubscriptSpan.class, sp -> true, SubscriptSpan::new);
    }

    static void sup(Target t) {
        toggle(t, SuperscriptSpan.class, sp -> true, SuperscriptSpan::new);
    }

    /** Cambia un estilo de valor (fuente, tamaño, color) en lo elegido o desde el cursor. */
    private static <T> void replace(Target t, Class<T> kind, Object span) {
        Editable e = t.edit().getText();
        int[] s = sel(t);
        for (T sp : e.getSpans(s[0], s[1], kind)) {
            int st = e.getSpanStart(sp), en = e.getSpanEnd(sp);
            if (s[0] == s[1] && (s[0] < st || s[0] > en)) continue;
            Object copy = copyOf(sp);
            e.removeSpan(sp);
            if (copy != null && st < s[0]) e.setSpan(copy, st, s[0], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            Object copy2 = copyOf(sp);
            if (copy2 != null && en > s[1]) e.setSpan(copy2, s[1], en, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        }
        if (span != null) e.setSpan(span, s[0], s[1], s[0] == s[1] ? Spanned.SPAN_INCLUSIVE_INCLUSIVE : Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        t.changed();
    }

    private static Object copyOf(Object sp) {
        if (sp instanceof FontSpan) return new FontSpan(((FontSpan) sp).getFamily());
        if (sp instanceof RelativeSizeSpan) return new RelativeSizeSpan(((RelativeSizeSpan) sp).getSizeChange());
        if (sp instanceof ForegroundColorSpan) return new ForegroundColorSpan(((ForegroundColorSpan) sp).getForegroundColor());
        if (sp instanceof BackgroundColorSpan) return new BackgroundColorSpan(((BackgroundColorSpan) sp).getBackgroundColor());
        return null;
    }

    static void font(Target t, String name) {
        replace(t, FontSpan.class, "Calibri".equals(name) ? null : new FontSpan(name));
    }

    /** Tamaño en puntos, como la caja de Word. */
    static void size(Target t, float pt) {
        float rel = pt / t.basePt();
        replace(t, RelativeSizeSpan.class, Math.abs(rel - 1) < 0.01f ? null : new RelativeSizeSpan(rel));
    }

    static void grow(Target t, boolean up) {
        float now = sizeAt(t);
        float next = now;
        if (up) {
            for (int s : SIZES) if (s > now + 0.1f) { next = s; break; }
            if (next == now) next = now + 12;
        } else {
            for (int i = SIZES.length - 1; i >= 0; i--) if (SIZES[i] < now - 0.1f) { next = SIZES[i]; break; }
            if (next == now) next = Math.max(1, now - 1);
        }
        size(t, next);
    }

    static void color(Target t, int c) {
        replace(t, ForegroundColorSpan.class, c == 0 ? null : new ForegroundColorSpan(c));
    }

    static void highlight(Target t, int c) {
        replace(t, BackgroundColorSpan.class, c == 0 ? null : new BackgroundColorSpan(c));
    }

    static void clear(Target t) {
        Editable e = t.edit().getText();
        int[] s = sel(t);
        if (s[0] == s[1]) s = paragraphs(t);
        for (Object sp : e.getSpans(s[0], s[1], Object.class)) {
            if (sp instanceof StyleSpan || sp instanceof UnderlineSpan || sp instanceof StrikethroughSpan || sp instanceof RelativeSizeSpan
                    || sp instanceof ForegroundColorSpan || sp instanceof BackgroundColorSpan || sp instanceof FontSpan
                    || sp instanceof SubscriptSpan || sp instanceof SuperscriptSpan) e.removeSpan(sp);
        }
        t.changed();
    }

    static void justify(Target t, boolean on) {
        Editable e = t.edit().getText();
        for (Justify j : e.getSpans(0, e.length(), Justify.class)) e.removeSpan(j);
        if (on) e.setSpan(new Justify(), 0, e.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        if (android.os.Build.VERSION.SDK_INT >= 26) t.edit().setJustificationMode(on ? Layout.JUSTIFICATION_MODE_INTER_WORD : Layout.JUSTIFICATION_MODE_NONE);
        t.changed();
    }

    static void align(Target t, Layout.Alignment a) {
        Editable e = t.edit().getText();
        int[] p = paragraphs(t);
        for (AlignmentSpan sp : e.getSpans(p[0], p[1], AlignmentSpan.class)) e.removeSpan(sp);
        if (a != Layout.Alignment.ALIGN_NORMAL) setParagraph(e, new AlignmentSpan.Standard(a), p);
        t.changed();
    }

    private static void setParagraph(Editable e, Object span, int[] p) {
        int end = p[1] < e.length() ? p[1] + 1 : p[1];
        if (end <= p[0]) {
            // Párrafo vacío al final: un espacio de ancho cero para que el estilo tenga dónde estar.
            e.insert(p[0], "​");
            end = p[0] + 1;
        }
        e.setSpan(span, p[0], end, Spanned.SPAN_PARAGRAPH);
    }

    static void bullets(Target t) {
        Editable e = t.edit().getText();
        int[] p = paragraphs(t);
        BulletSpan[] have = e.getSpans(p[0], p[1], BulletSpan.class);
        if (have.length > 0) {
            for (BulletSpan b : have) e.removeSpan(b);
        } else {
            int start = p[0];
            while (start <= p[1] && start <= e.length()) {
                int end = start;
                while (end < e.length() && e.charAt(end) != '\n') end++;
                setParagraph(e, new BulletSpan(18, 0xFF374151), new int[] {start, end});
                start = end + 1;
            }
        }
        t.changed();
    }

    static void numbers(Target t) {
        Editable e = t.edit().getText();
        int[] p = paragraphs(t);
        int start = p[0], n = 1;
        while (start <= p[1] && start <= e.length()) {
            int end = start;
            while (end < e.length() && e.charAt(end) != '\n') end++;
            String prefix = n + ". ";
            e.insert(start, prefix);
            p[1] += prefix.length();
            start = end + prefix.length() + 1;
            n++;
        }
        t.changed();
    }

    static void indent(Target t, int delta) {
        Editable e = t.edit().getText();
        int[] p = paragraphs(t);
        int level = 0;
        for (Indent in : e.getSpans(p[0], p[1], Indent.class)) {
            level = Math.max(level, in.level);
            e.removeSpan(in);
        }
        level = Math.max(0, Math.min(8, level + delta));
        if (level > 0) setParagraph(e, new Indent(level), p);
        t.changed();
    }

    /** Estilos de Word: Normal, Título 1, Título 2, Título (tamaño y azul de los títulos). */
    static void heading(Target t, float k, int color) {
        Editable e = t.edit().getText();
        int[] p = paragraphs(t);
        if (p[0] == p[1]) {
            setParagraph(e, new AlignmentSpan.Standard(Layout.Alignment.ALIGN_NORMAL), p);
            p = paragraphs(t);
        }
        for (RelativeSizeSpan sp : e.getSpans(p[0], p[1], RelativeSizeSpan.class)) e.removeSpan(sp);
        for (ForegroundColorSpan sp : e.getSpans(p[0], p[1], ForegroundColorSpan.class)) e.removeSpan(sp);
        for (StyleSpan sp : e.getSpans(p[0], p[1], StyleSpan.class)) if (sp.getStyle() == Typeface.BOLD) e.removeSpan(sp);
        if (k != 1f) e.setSpan(new RelativeSizeSpan(k * BASE_PT / t.basePt()), p[0], p[1], Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        if (color != 0) e.setSpan(new ForegroundColorSpan(color), p[0], p[1], Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        t.changed();
    }

    // ------------------------------------------------------------ lo que hay bajo el cursor

    static float sizeAt(Target t) {
        Editable e = t.edit().getText();
        int at = Math.max(0, t.edit().getSelectionStart());
        float k = 1;
        for (RelativeSizeSpan sp : e.getSpans(at, at, RelativeSizeSpan.class)) k *= sp.getSizeChange();
        return Math.round(t.basePt() * k * 2) / 2f;
    }

    static String fontAt(Target t) {
        Editable e = t.edit().getText();
        int at = Math.max(0, t.edit().getSelectionStart());
        FontSpan[] f = e.getSpans(at, at, FontSpan.class);
        return f.length > 0 ? f[f.length - 1].getFamily() : "Calibri";
    }

    private static boolean has(Target t, Class<?> kind, int style) {
        Editable e = t.edit().getText();
        int at = Math.max(0, t.edit().getSelectionStart());
        for (Object sp : e.getSpans(at, Math.max(at, t.edit().getSelectionEnd()), kind)) {
            if (style < 0 || ((StyleSpan) sp).getStyle() == style) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ la pestaña Inicio

    /** Lo que se enciende y cambia al mover el cursor. */
    static final class Home {
        TextView font, size;
        Key bold, italic, under, strike, subK, supK, left, center, right, justify;
        Target target;

        void refresh() {
            if (target == null || font == null) return;
            String f = fontAt(target);
            font.setText(f + ("Calibri".equals(f) ? " (Cuerpo)" : ""));
            font.setTypeface(typeface(f));
            float s = sizeAt(target);
            size.setText(s == Math.round(s) ? String.valueOf(Math.round(s)) : String.valueOf(s));
            bold.setOn(has(target, StyleSpan.class, Typeface.BOLD));
            italic.setOn(has(target, StyleSpan.class, Typeface.ITALIC));
            under.setOn(has(target, UnderlineSpan.class, -1));
            strike.setOn(has(target, StrikethroughSpan.class, -1));
            subK.setOn(has(target, SubscriptSpan.class, -1));
            supK.setOn(has(target, SuperscriptSpan.class, -1));
            Editable e = target.edit().getText();
            int at = Math.max(0, target.edit().getSelectionStart());
            Layout.Alignment a = Layout.Alignment.ALIGN_NORMAL;
            for (AlignmentSpan sp : e.getSpans(at, at, AlignmentSpan.class)) a = sp.getAlignment();
            boolean j = justified(e);
            left.setOn(a == Layout.Alignment.ALIGN_NORMAL && !j);
            center.setOn(a == Layout.Alignment.ALIGN_CENTER);
            right.setOn(a == Layout.Alignment.ALIGN_OPPOSITE);
            justify.setOn(j && a == Layout.Alignment.ALIGN_NORMAL);
        }
    }

    /**
     * Añade a la cinta la pestaña Inicio de Word. `dock` se usa para las listas
     * de fuentes, tamaños y colores.
     */
    static Home home(Ribbon rb, Activity a, NoteTheme th, OptionDock dock, Target t) {
        Home h = new Home();
        h.target = t;
        Runnable after = () -> {
            t.edit().requestFocus();
            h.refresh();
        };
        Look lk = new Look(a, th);

        // Portapapeles: Pegar grande; Cortar, Copiar y Copiar formato.
        LinearLayout clip = new LinearLayout(a);
        clip.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout paste = new LinearLayout(a);
        paste.setOrientation(LinearLayout.VERTICAL);
        paste.setGravity(Gravity.CENTER);
        paste.setPadding(th.dp(6), 0, th.dp(6), 0);
        paste.setBackground(lk.press());
        paste.addView(new Glyph(a, Glyph.PASTE, th.text), new LinearLayout.LayoutParams(th.dp(34), th.dp(34)));
        paste.addView(lk.small("Pegar"));
        paste.setOnClickListener(v -> {
            t.edit().onTextContextMenuItem(android.R.id.paste);
            after.run();
        });
        clip.addView(paste, new LinearLayout.LayoutParams(-2, -1));
        LinearLayout clipSmall = new LinearLayout(a);
        clipSmall.setOrientation(LinearLayout.VERTICAL);
        clipSmall.addView(lk.rowButton(Glyph.CUT, "Cortar", () -> { t.edit().onTextContextMenuItem(android.R.id.cut); after.run(); }));
        clipSmall.addView(lk.rowButton(Glyph.COPY, "Copiar", () -> { t.edit().onTextContextMenuItem(android.R.id.copy); after.run(); }));
        clip.addView(clipSmall);
        rb.group("Portapapeles").custom(clip);

        // Fuente: [Calibri (Cuerpo) ▾] [11 ▾] [A↑] [A↓] [borrar formato] / [N] [K] [S] [abc] [x₂] [x²] [A] [resaltar].
        LinearLayout fontCol = new LinearLayout(a);
        fontCol.setOrientation(LinearLayout.VERTICAL);
        fontCol.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout r1 = new LinearLayout(a);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        h.font = lk.dropdown("Calibri (Cuerpo)", th.dp(150), () -> fontMenu(a, th, dock, t, after));
        h.size = lk.dropdown("11", th.dp(52), () -> sizeMenu(a, th, dock, t, after));
        r1.addView(h.font);
        r1.addView(h.size);
        r1.addView(lk.key(new Glyph(a, Glyph.GROW, th.text), "Aumentar tamaño de fuente", () -> { grow(t, true); after.run(); }));
        r1.addView(lk.key(new Glyph(a, Glyph.SHRINK, th.text), "Disminuir tamaño de fuente", () -> { grow(t, false); after.run(); }));
        r1.addView(lk.key(new Glyph(a, Glyph.CLEAR, th.text), "Borrar todo el formato", () -> { clear(t); after.run(); }));
        LinearLayout r2 = new LinearLayout(a);
        r2.setGravity(Gravity.CENTER_VERTICAL);
        h.bold = lk.letter("N", "Negrita", Typeface.BOLD, 0, () -> { style(t, Typeface.BOLD); after.run(); });
        h.italic = lk.letter("K", "Cursiva", Typeface.ITALIC, 0, () -> { style(t, Typeface.ITALIC); after.run(); });
        h.under = lk.letter("S", "Subrayado", Typeface.NORMAL, Paint.UNDERLINE_TEXT_FLAG, () -> { underline(t); after.run(); });
        h.strike = lk.letter("abc", "Tachado", Typeface.NORMAL, Paint.STRIKE_THRU_TEXT_FLAG, () -> { strike(t); after.run(); });
        h.subK = lk.key(new Glyph(a, Glyph.SUB, th.text), "Subíndice", () -> { sub(t); after.run(); });
        h.supK = lk.key(new Glyph(a, Glyph.SUP, th.text), "Superíndice", () -> { sup(t); after.run(); });
        for (View v : new View[] {h.bold, h.italic, h.under, h.strike, h.subK, h.supK}) r2.addView(v);
        r2.addView(lk.divider());
        Glyph fontColor = new Glyph(a, Glyph.FONT_COLOR, th.text);
        fontColor.accent = 0xFFFF0000;
        r2.addView(lk.key(fontColor, "Color de fuente", () -> colorMenu(a, th, dock, t, false, after, fontColor)));
        Glyph marker = new Glyph(a, Glyph.MARKER, th.text);
        marker.accent = 0xFFFFFF00;
        r2.addView(lk.key(marker, "Color de resaltado del texto", () -> colorMenu(a, th, dock, t, true, after, marker)));
        fontCol.addView(r1, new LinearLayout.LayoutParams(-2, th.dp(32)));
        fontCol.addView(r2, new LinearLayout.LayoutParams(-2, th.dp(32)));
        rb.group("Fuente").custom(fontCol);

        // Párrafo: viñetas, numeración, sangrías / alinear a la izquierda, centrar, a la derecha, justificar.
        LinearLayout parCol = new LinearLayout(a);
        parCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout p1 = new LinearLayout(a);
        p1.setGravity(Gravity.CENTER_VERTICAL);
        p1.addView(lk.key(new Glyph(a, Glyph.BULLETS, th.text), "Viñetas", () -> { bullets(t); after.run(); }));
        p1.addView(lk.key(new Glyph(a, Glyph.NUMBERS, th.text), "Numeración", () -> { numbers(t); after.run(); }));
        p1.addView(lk.divider());
        p1.addView(lk.key(new Glyph(a, Glyph.OUTDENT, th.text), "Disminuir sangría", () -> { indent(t, -1); after.run(); }));
        p1.addView(lk.key(new Glyph(a, Glyph.INDENT, th.text), "Aumentar sangría", () -> { indent(t, 1); after.run(); }));
        LinearLayout p2 = new LinearLayout(a);
        p2.setGravity(Gravity.CENTER_VERTICAL);
        h.left = lk.key(new Glyph(a, Glyph.LEFT, th.text), "Alinear a la izquierda", () -> { justify(t, false); align(t, Layout.Alignment.ALIGN_NORMAL); after.run(); });
        h.center = lk.key(new Glyph(a, Glyph.CENTER, th.text), "Centrar", () -> { justify(t, false); align(t, Layout.Alignment.ALIGN_CENTER); after.run(); });
        h.right = lk.key(new Glyph(a, Glyph.RIGHT, th.text), "Alinear a la derecha", () -> { justify(t, false); align(t, Layout.Alignment.ALIGN_OPPOSITE); after.run(); });
        h.justify = lk.key(new Glyph(a, Glyph.JUSTIFY, th.text), "Justificar", () -> {
            align(t, Layout.Alignment.ALIGN_NORMAL);
            justify(t, true);
            after.run();
        });
        for (View v : new View[] {h.left, h.center, h.right, h.justify}) p2.addView(v);
        parCol.addView(p1, new LinearLayout.LayoutParams(-2, th.dp(32)));
        parCol.addView(p2, new LinearLayout.LayoutParams(-2, th.dp(32)));
        rb.group("Párrafo").custom(parCol);

        // Estilos: la galería con las muestras «AaBbCcDd».
        LinearLayout gallery = new LinearLayout(a);
        gallery.setGravity(Gravity.CENTER_VERTICAL);
        gallery.addView(lk.styleCard("AaBbCcDd", "Normal", 13, Typeface.NORMAL, th.text, () -> { heading(t, 1f, 0); after.run(); }));
        gallery.addView(lk.styleCard("AaBbCcDd", "Sin espaciado", 13, Typeface.NORMAL, th.text, () -> { heading(t, 1f, 0); after.run(); }));
        gallery.addView(lk.styleCard("AaBbCc", "Título 1", 16, Typeface.NORMAL, HEADING_BLUE, () -> { heading(t, 16f / BASE_PT, HEADING_BLUE); after.run(); }));
        gallery.addView(lk.styleCard("AaBbCcD", "Título 2", 14, Typeface.NORMAL, HEADING_BLUE, () -> { heading(t, 13f / BASE_PT, HEADING_BLUE); after.run(); }));
        gallery.addView(lk.styleCard("AaB", "Título", 22, Typeface.NORMAL, th.text, () -> { heading(t, 28f / BASE_PT, 0); after.run(); }));
        rb.group("Estilos").custom(gallery);
        return h;
    }

    private static void fontMenu(Activity a, NoteTheme th, OptionDock dock, Target t, Runnable after) {
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(th.dp(12), 0, th.dp(12), th.dp(8));
        String now = fontAt(t);
        for (String f : FONTS) {
            TextView row = dock.row(f.equals(now) ? "✓  " + f : f, v -> {
                font(t, f);
                dock.close();
                after.run();
            });
            row.setTypeface(typeface(f));
            row.setTextSize(17);
            list.addView(row);
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(list);
        dock.show("Fuente", sv, new OptionDock.Action("Cerrar", false, null));
    }

    private static void sizeMenu(Activity a, NoteTheme th, OptionDock dock, Target t, Runnable after) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(th.dp(16), 0, th.dp(16), th.dp(8));
        EditText field = dock.field("", "Otro tamaño (pt)");
        field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(field);
        android.widget.GridLayout grid = new android.widget.GridLayout(a);
        grid.setColumnCount(6);
        float now = sizeAt(t);
        java.util.LinkedHashSet<Integer> sizes = new java.util.LinkedHashSet<>();
        for (int s : SIZES) sizes.add(s);
        for (int s : sizes) {
            TextView c = dock.chip(String.valueOf(s), Math.abs(s - now) < 0.1f);
            c.setOnClickListener(v -> {
                size(t, s);
                dock.close();
                after.run();
            });
            android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
            lp.setMargins(th.dp(3), th.dp(6), th.dp(3), 0);
            grid.addView(c, lp);
        }
        box.addView(grid);
        dock.show("Tamaño de fuente", box, new OptionDock.Action("Cerrar", false, null), new OptionDock.Action("Aplicar", true, () -> {
            try {
                float v = Float.parseFloat(field.getText().toString().replace(',', '.'));
                if (v >= 1 && v <= 400) size(t, v);
            } catch (NumberFormatException ignored) {
            }
            after.run();
        }));
    }

    private static void colorMenu(Activity a, NoteTheme th, OptionDock dock, Target t, boolean highlight, Runnable after, Glyph shown) {
        ArrayList<OptionDock.Tile> tiles = new ArrayList<>();
        tiles.add(new OptionDock.Tile(dock.glyph(IconView.ERASER), highlight ? "Sin color" : "Automático", false, () -> {
            if (highlight) highlight(t, 0); else color(t, 0);
            after.run();
        }));
        for (int c : highlight ? HIGHLIGHTS : FONT_COLORS) {
            tiles.add(new OptionDock.Tile(dock.swatch(c), "", false, () -> {
                if (highlight) highlight(t, c); else color(t, c);
                shown.accent = c;
                shown.invalidate();
                after.run();
            }));
        }
        dock.tiles(highlight ? "Color de resaltado" : "Color de fuente", tiles);
    }

    // ------------------------------------------------------------ cómo se ve

    /** Un botón pequeño de la cinta que se puede encender (N, K, S, alinear…). */
    static final class Key extends LinearLayout {
        private final GradientDrawable on;
        private boolean active;

        Key(Context c, NoteTheme th) {
            super(c);
            on = Ui.round(th.dark ? 0xFF3A3A3A : 0xFFC5D4EC, th.dp(4));
            on.setStroke(Math.max(1, th.dp(1)), th.dark ? 0xFF5A5A5A : 0xFF8FAADC);
        }

        void setOn(boolean a) {
            if (a == active) return;
            active = a;
            setBackground(a ? on : press);
        }

        android.graphics.drawable.Drawable press;
    }

    private static final class Look {
        final Activity a;
        final NoteTheme th;

        Look(Activity a, NoteTheme th) {
            this.a = a;
            this.th = th;
        }

        android.graphics.drawable.Drawable press() {
            return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x332B579A), null,
                    Ui.round(0xFFFFFFFF, th.dp(4)));
        }

        TextView small(String s) {
            TextView tv = Ui.text(a, s, 11, th.text, false);
            tv.setGravity(Gravity.CENTER);
            return tv;
        }

        Key key(View glyph, String name, Runnable run) {
            Key k = new Key(a, th);
            k.press = press();
            k.setBackground(k.press);
            k.setGravity(Gravity.CENTER);
            glyph.setClickable(false);
            k.addView(glyph, new LinearLayout.LayoutParams(th.dp(24), th.dp(24)));
            k.setContentDescription(name);
            k.setOnClickListener(v -> run.run());
            k.setOnLongClickListener(v -> {
                Ui.toast(a, name);
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(th.dp(30), th.dp(30));
            lp.setMargins(th.dp(1), 0, th.dp(1), 0);
            k.setLayoutParams(lp);
            return k;
        }

        Key letter(String s, String name, int style, int flags, Runnable run) {
            TextView tv = Ui.text(a, s, s.length() > 1 ? 12 : 16, th.text, false);
            tv.setTypeface(Typeface.create(Typeface.SERIF, style));
            if (style == Typeface.BOLD) tv.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            tv.setPaintFlags(tv.getPaintFlags() | flags);
            tv.setGravity(Gravity.CENTER);
            Key k = key(tv, name, run);
            ((LinearLayout.LayoutParams) tv.getLayoutParams()).width = -2;
            return k;
        }

        View divider() {
            View v = new View(a);
            v.setBackgroundColor(th.line);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, th.dp(1)), th.dp(20));
            lp.setMargins(th.dp(4), 0, th.dp(4), 0);
            v.setLayoutParams(lp);
            return v;
        }

        /** Caja con su flecha, como la de la fuente y el tamaño. */
        TextView dropdown(String text, int width, Runnable run) {
            TextView tv = Ui.text(a, text, 13, th.text, false);
            tv.setSingleLine(true);
            tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tv.setGravity(Gravity.CENTER_VERTICAL);
            tv.setPadding(th.dp(6), 0, th.dp(4), 0);
            GradientDrawable d = Ui.round(th.dark ? 0xFF1E1E1E : 0xFFFFFFFF, th.dp(2));
            d.setStroke(Math.max(1, th.dp(1)), th.dark ? 0xFF5A5A5A : 0xFFC8C6C4);
            tv.setBackground(d);
            tv.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, new ArrowDrawable(th), null);
            tv.setOnClickListener(v -> run.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, th.dp(26));
            lp.setMargins(th.dp(2), 0, th.dp(2), 0);
            tv.setLayoutParams(lp);
            return tv;
        }

        View rowButton(int glyph, String name, Runnable run) {
            LinearLayout r = new LinearLayout(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(th.dp(4), 0, th.dp(8), 0);
            r.setBackground(press());
            r.addView(new Glyph(a, glyph, th.text), new LinearLayout.LayoutParams(th.dp(20), th.dp(20)));
            TextView tv = Ui.text(a, name, 12, th.text, false);
            tv.setPadding(th.dp(4), 0, 0, 0);
            r.addView(tv);
            r.setOnClickListener(v -> run.run());
            r.setLayoutParams(new LinearLayout.LayoutParams(-2, th.dp(30)));
            return r;
        }

        View styleCard(String sample, String name, float size, int style, int color, Runnable run) {
            LinearLayout c = new LinearLayout(a);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setGravity(Gravity.CENTER);
            c.setPadding(th.dp(8), th.dp(2), th.dp(8), th.dp(2));
            GradientDrawable d = Ui.round(th.dark ? 0xFF1E1E1E : 0xFFFFFFFF, th.dp(2));
            d.setStroke(Math.max(1, th.dp(1)), th.dark ? 0xFF4A4A4A : 0xFFE1DFDD);
            c.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x332B579A), d, null));
            TextView s = Ui.text(a, sample, size, color, false);
            s.setTypeface(Typeface.create(Typeface.SANS_SERIF, style));
            s.setSingleLine(true);
            c.addView(s);
            TextView n = Ui.text(a, name, 11, th.muted, false);
            c.addView(n);
            c.setOnClickListener(v -> run.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(th.dp(86), th.dp(58));
            lp.setMargins(th.dp(2), 0, th.dp(2), 0);
            c.setLayoutParams(lp);
            return c;
        }
    }

    /** La flechita de las cajas desplegables. */
    private static final class ArrowDrawable extends android.graphics.drawable.Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int size;

        ArrowDrawable(NoteTheme th) {
            p.setColor(th.muted);
            size = th.dp(10);
        }

        @Override
        public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            Path path = new Path();
            float cx = b.exactCenterX(), cy = b.exactCenterY(), s = size * 0.35f;
            path.moveTo(cx - s, cy - s * 0.5f);
            path.lineTo(cx + s, cy - s * 0.5f);
            path.lineTo(cx, cy + s * 0.6f);
            path.close();
            c.drawPath(path, p);
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { p.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** Los dibujitos de la cinta de Word (alinear, viñetas, color de fuente…). */
    static final class Glyph extends View {
        static final int LEFT = 0, CENTER = 1, RIGHT = 2, JUSTIFY = 3, BULLETS = 4, NUMBERS = 5, INDENT = 6, OUTDENT = 7,
                FONT_COLOR = 8, MARKER = 9, GROW = 10, SHRINK = 11, CLEAR = 12, SUB = 13, SUP = 14, PASTE = 15, CUT = 16, COPY = 17;
        private final int kind;
        private final int color;
        int accent;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Glyph(Context c, int kind, int color) {
            super(c);
            this.kind = kind;
            this.color = color;
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            float u = Math.min(getWidth(), getHeight()) / 24f;
            c.save();
            c.translate((getWidth() - 24 * u) / 2, (getHeight() - 24 * u) / 2);
            c.scale(u, u);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.6f);
            switch (kind) {
                case LEFT: lines(c, new float[] {4, 4, 4, 9, 4, 4, 4, 11}); break;
                case CENTER: lines(c, new float[] {4, 4, 7, 7, 4, 4, 6, 6}); break;
                case RIGHT: lines(c, new float[] {4, 4, 9, 4, 4, 4, 11, 4}); break;
                case JUSTIFY: lines(c, new float[] {4, 4, 4, 4, 4, 4, 4, 4}); break;
                case BULLETS: case NUMBERS: {
                    for (int i = 0; i < 3; i++) {
                        float y = 6 + i * 6;
                        c.drawLine(10, y, 21, y, p);
                        if (kind == BULLETS) {
                            p.setStyle(Paint.Style.FILL);
                            c.drawCircle(5, y, 1.6f, p);
                            p.setStyle(Paint.Style.STROKE);
                        } else {
                            p.setStyle(Paint.Style.FILL);
                            p.setTextSize(6.5f);
                            c.drawText(String.valueOf(i + 1), 3, y + 2.3f, p);
                            p.setStyle(Paint.Style.STROKE);
                        }
                    }
                    break;
                }
                case INDENT: case OUTDENT: {
                    c.drawLine(4, 5, 20, 5, p);
                    c.drawLine(11, 10, 20, 10, p);
                    c.drawLine(11, 14, 20, 14, p);
                    c.drawLine(4, 19, 20, 19, p);
                    if (kind == INDENT) { c.drawLine(4, 9.5f, 7.5f, 12, p); c.drawLine(7.5f, 12, 4, 14.5f, p); }
                    else { c.drawLine(7.5f, 9.5f, 4, 12, p); c.drawLine(4, 12, 7.5f, 14.5f, p); }
                    break;
                }
                case FONT_COLOR: {
                    c.drawLine(6, 17, 12, 3, p);
                    c.drawLine(12, 3, 18, 17, p);
                    c.drawLine(8.2f, 12, 15.8f, 12, p);
                    bar(c);
                    break;
                }
                case MARKER: {
                    Path m = new Path();
                    m.moveTo(7, 15); m.lineTo(15, 4); m.lineTo(19, 7); m.lineTo(11, 17); m.close();
                    c.drawPath(m, p);
                    c.drawLine(7, 15, 5, 18, p);
                    bar(c);
                    break;
                }
                case GROW: case SHRINK: {
                    c.drawLine(3, 19, 9, 5, p);
                    c.drawLine(9, 5, 15, 19, p);
                    c.drawLine(5.2f, 14, 12.8f, 14, p);
                    if (kind == GROW) { c.drawLine(17, 8, 19.5f, 5, p); c.drawLine(19.5f, 5, 22, 8, p); }
                    else { c.drawLine(17, 5, 19.5f, 8, p); c.drawLine(19.5f, 8, 22, 5, p); }
                    break;
                }
                case CLEAR: {
                    c.drawLine(5, 19, 10, 5, p);
                    c.drawLine(10, 5, 15, 19, p);
                    c.drawLine(7, 14, 13, 14, p);
                    p.setColor(0xFFD13438);
                    c.drawLine(15, 13, 21, 19, p);
                    c.drawLine(21, 13, 15, 19, p);
                    break;
                }
                case SUB: case SUP: {
                    c.drawLine(3, 7, 11, 17, p);
                    c.drawLine(11, 7, 3, 17, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setTextSize(8);
                    c.drawText("2", 14, kind == SUB ? 21 : 9, p);
                    break;
                }
                case PASTE: {
                    c.drawRoundRect(5, 4, 19, 21, 1.5f, 1.5f, p);
                    c.drawRect(9, 2.5f, 15, 6, p);
                    p.setColor(0xFF2B579A);
                    c.drawRect(10, 10, 21, 22, p);
                    break;
                }
                case CUT: {
                    c.drawCircle(7, 17, 3, p);
                    c.drawCircle(17, 17, 3, p);
                    c.drawLine(9, 15, 17, 3, p);
                    c.drawLine(15, 15, 7, 3, p);
                    break;
                }
                case COPY: {
                    c.drawRoundRect(4, 4, 15, 17, 1.5f, 1.5f, p);
                    c.drawRoundRect(9, 8, 20, 21, 1.5f, 1.5f, p);
                    break;
                }
                default:
            }
            c.restore();
        }

        /** Cuatro renglones: margen izquierdo y derecho de cada uno. */
        private void lines(Canvas c, float[] lr) {
            for (int i = 0; i < 4; i++) {
                float y = 5 + i * 4.7f;
                c.drawLine(lr[2 * i], y, 24 - lr[2 * i + 1], y, p);
            }
        }

        private void bar(Canvas c) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(accent == 0 ? color : accent);
            c.drawRect(3, 19.5f, 21, 23, p);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(color);
        }
    }
}
