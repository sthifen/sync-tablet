package dev.synctablet;

import android.graphics.Typeface;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;

import java.util.ArrayList;

import org.json.JSONArray;

/**
 * Formato dentro del texto de un bloque de nota, como en Word: negrita, cursiva,
 * subrayado, tachado, color de letra y resaltado. Se guarda junto al texto como
 * `marks`: una lista de [inicio, fin, estilo] (posiciones como las de Java y del
 * navegador). Los estilos: "b", "i", "u", "s", "c:rojo"… y "h:amarillo"…; los
 * colores van por nombre para que cada tema (claro u oscuro) ponga el suyo.
 *
 * Sólo cuentan los spans de esta clase: los que meten el teclado (lo que se está
 * escribiendo va subrayado) o lo pegado de otra app no se guardan.
 */
final class Rich {
    private Rich() {
    }

    /** Colores de letra: {nombre, etiqueta, claro, oscuro}. */
    static final String[][] COLORS = {
        {"gray", "Gris", "#6B7280", "#9CA3AF"}, {"red", "Rojo", "#DC2626", "#F87171"},
        {"orange", "Naranja", "#EA580C", "#FB923C"}, {"green", "Verde", "#16A34A", "#4ADE80"},
        {"blue", "Azul", "#2563EB", "#60A5FA"}, {"purple", "Morado", "#9333EA", "#C084FC"},
    };
    /** Resaltados: {nombre, etiqueta, claro, oscuro}. */
    static final String[][] HIGHLIGHTS = {
        {"yellow", "Amarillo", "#FEF08A", "#713F12"}, {"green", "Verde", "#BBF7D0", "#14532D"},
        {"blue", "Azul", "#BFDBFE", "#1E3A8A"}, {"pink", "Rosa", "#FBCFE8", "#831843"},
        {"orange", "Naranja", "#FED7AA", "#7C2D12"},
    };

    static int color(String[][] table, String name, boolean dark) {
        for (String[] c : table) if (c[0].equals(name)) return android.graphics.Color.parseColor(dark ? c[3] : c[2]);
        return 0;
    }

    static String hex(String[][] table, String name) {
        for (String[] c : table) if (c[0].equals(name)) return c[2];
        return null;
    }

    // ---------------------------------------------------------------- spans propios

    interface Mark {
        String key();
    }

    static final class Bold extends StyleSpan implements Mark {
        Bold() { super(Typeface.BOLD); }
        public String key() { return "b"; }
    }

    static final class Italic extends StyleSpan implements Mark {
        Italic() { super(Typeface.ITALIC); }
        public String key() { return "i"; }
    }

    static final class Under extends UnderlineSpan implements Mark {
        public String key() { return "u"; }
    }

    static final class Strike extends StrikethroughSpan implements Mark {
        public String key() { return "s"; }
    }

    static final class Tint extends ForegroundColorSpan implements Mark {
        final String name;
        Tint(String name, boolean dark) {
            super(color(COLORS, name, dark));
            this.name = name;
        }
        public String key() { return "c:" + name; }
    }

    static final class Glow extends BackgroundColorSpan implements Mark {
        final String name;
        Glow(String name, boolean dark) {
            super(color(HIGHLIGHTS, name, dark));
            this.name = name;
        }
        public String key() { return "h:" + name; }
    }

    static Object make(String key, boolean dark) {
        switch (key) {
            case "b": return new Bold();
            case "i": return new Italic();
            case "u": return new Under();
            case "s": return new Strike();
            default:
                if (key.startsWith("c:") && color(COLORS, key.substring(2), dark) != 0) return new Tint(key.substring(2), dark);
                if (key.startsWith("h:") && color(HIGHLIGHTS, key.substring(2), dark) != 0) return new Glow(key.substring(2), dark);
                return null;
        }
    }

    /** Del mismo grupo: un color de letra reemplaza a otro, un resaltado a otro. */
    private static String group(String key) {
        return key.startsWith("c:") ? "c:" : key.startsWith("h:") ? "h:" : key;
    }

    // ---------------------------------------------------------------- texto ↔ JSON

    /** El texto con su formato, listo para un EditText. */
    static SpannableStringBuilder apply(String text, JSONArray marks, boolean dark) {
        SpannableStringBuilder sb = new SpannableStringBuilder(text);
        if (marks == null) return sb;
        for (int i = 0; i < marks.length(); i++) {
            JSONArray m = marks.optJSONArray(i);
            if (m == null || m.length() < 3) continue;
            int s = Math.max(0, m.optInt(0)), e = Math.min(text.length(), m.optInt(1));
            Object span = e > s ? make(m.optString(2), dark) : null;
            if (span != null) sb.setSpan(span, s, e, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        }
        return sb;
    }

    /** El formato de `from`–`to`, con las posiciones contadas desde `from`. */
    static JSONArray extract(Spanned s, int from, int to) {
        ArrayList<int[]> runs = new ArrayList<>();
        ArrayList<String> keys = new ArrayList<>();
        for (Mark m : s.getSpans(from, to, Mark.class)) {
            int a = Math.max(from, s.getSpanStart(m)), b = Math.min(to, s.getSpanEnd(m));
            if (b <= a) continue;
            // Junta los trozos seguidos del mismo estilo.
            boolean merged = false;
            for (int k = 0; k < runs.size(); k++) {
                int[] r = runs.get(k);
                if (keys.get(k).equals(m.key()) && a <= r[1] && b >= r[0]) {
                    r[0] = Math.min(r[0], a);
                    r[1] = Math.max(r[1], b);
                    merged = true;
                    break;
                }
            }
            if (!merged) {
                runs.add(new int[] {a, b});
                keys.add(m.key());
            }
        }
        JSONArray out = new JSONArray();
        for (int k = 0; k < runs.size(); k++) {
            out.put(new JSONArray().put(runs.get(k)[0] - from).put(runs.get(k)[1] - from).put(keys.get(k)));
        }
        return out;
    }

    /** Las marcas que caen en `from`–`to` de una lista, contadas desde `from`. */
    static JSONArray slice(JSONArray marks, int from, int to) {
        JSONArray out = new JSONArray();
        if (marks == null) return out;
        for (int i = 0; i < marks.length(); i++) {
            JSONArray m = marks.optJSONArray(i);
            if (m == null || m.length() < 3) continue;
            int a = Math.max(from, m.optInt(0)), b = Math.min(to, m.optInt(1));
            if (b > a) out.put(new JSONArray().put(a - from).put(b - from).put(m.optString(2)));
        }
        return out;
    }

    /** `a` seguido de `b` desplazado `shift` posiciones (al unir dos bloques). */
    static JSONArray concat(JSONArray a, JSONArray b, int shift) {
        JSONArray out = new JSONArray();
        if (a != null) for (int i = 0; i < a.length(); i++) out.put(a.opt(i));
        if (b != null) for (int i = 0; i < b.length(); i++) {
            JSONArray m = b.optJSONArray(i);
            if (m != null && m.length() >= 3) out.put(new JSONArray().put(m.optInt(0) + shift).put(m.optInt(1) + shift).put(m.optString(2)));
        }
        return out;
    }

    // ---------------------------------------------------------------- aplicar desde la barra

    /** ¿Todo `a`–`b` (o lo que se escriba en `a`, si no hay selección) tiene este estilo? */
    static boolean isOn(Spanned s, int a, int b, String key) {
        if (a == b) {
            for (Mark m : s.getSpans(a, a, Mark.class)) {
                int st = s.getSpanStart(m), en = s.getSpanEnd(m);
                // Lo que se escribe en `a` hereda el estilo que termina o sigue ahí.
                if (m.key().equals(key) && st <= a && en >= a && (st < a || en == a)) return true;
            }
            return false;
        }
        for (int i = a; i < b; i++) {
            boolean covered = false;
            for (Mark m : s.getSpans(i, i + 1, Mark.class)) {
                if (m.key().equals(key) && s.getSpanStart(m) <= i && s.getSpanEnd(m) > i) covered = true;
            }
            if (!covered) return false;
        }
        return true;
    }

    /** Quita los spans de `key` (o de su grupo) en `a`–`b`, dejando lo de fuera. */
    private static void clear(Editable e, int a, int b, String key, boolean wholeGroup, boolean dark) {
        for (Mark m : e.getSpans(a, b, Mark.class)) {
            boolean same = wholeGroup ? group(m.key()).equals(group(key)) : m.key().equals(key);
            if (!same) continue;
            int st = e.getSpanStart(m), en = e.getSpanEnd(m);
            if (en <= a && a < b) continue;
            if (st >= b && a < b) continue;
            e.removeSpan(m);
            if (st < a) e.setSpan(make(m.key(), dark), st, a, a == b ? Spanned.SPAN_EXCLUSIVE_EXCLUSIVE : Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
            if (en > b) e.setSpan(make(m.key(), dark), b, en, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        }
    }

    /**
     * Pone o quita un estilo en la selección. Sin selección, vale para lo que se
     * escriba a continuación. Un color sobre otro lo cambia; el mismo color, lo quita.
     */
    static void toggle(Editable e, int a, int b, String key, boolean dark) {
        if (a > b) { int x = a; a = b; b = x; }
        boolean on = isOn(e, a, b, key);
        clear(e, a, b, key, true, dark);
        if (on) return;
        Object span = make(key, dark);
        if (span == null) return;
        if (a == b) e.setSpan(span, a, a, Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        else e.setSpan(span, a, b, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
    }

    /** Quita un grupo de estilos ("c:" colores, "h:" resaltados…) de la selección. */
    static void clearGroup(Editable e, int a, int b, String group, boolean dark) {
        if (a > b) { int x = a; a = b; b = x; }
        clear(e, a, b, group, true, dark);
    }

    /** Quita todo el formato de la selección. */
    static void plain(Editable e, int a, int b, boolean dark) {
        if (a > b) { int x = a; a = b; b = x; }
        for (String k : new String[] {"b", "i", "u", "s", "c:", "h:"}) clear(e, a, b, k, true, dark);
    }

    // ---------------------------------------------------------------- HTML (para Word)

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** El texto con su formato como HTML (los saltos de línea, `<br>`). */
    static String html(String text, JSONArray marks) {
        int n = text.length();
        ArrayList<String>[] at = cover(n, marks);
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < n) {
            int j = i + 1;
            while (j < n && at[j].equals(at[i])) j++;
            String part = esc(text.substring(i, j)).replace("\n", "<br>");
            StringBuilder open = new StringBuilder(), close = new StringBuilder();
            String style = "";
            for (String k : at[i]) {
                switch (k) {
                    case "b": open.append("<b>"); close.insert(0, "</b>"); break;
                    case "i": open.append("<i>"); close.insert(0, "</i>"); break;
                    case "u": open.append("<u>"); close.insert(0, "</u>"); break;
                    case "s": open.append("<s>"); close.insert(0, "</s>"); break;
                    default:
                        String h = k.startsWith("c:") ? hex(COLORS, k.substring(2)) : hex(HIGHLIGHTS, k.substring(2));
                        if (h != null) style += (k.startsWith("c:") ? "color:" : "background-color:") + h + ";";
                }
            }
            if (!style.isEmpty()) {
                open.insert(0, "<span style=\"" + style + "\">");
                close.append("</span>");
            }
            out.append(open).append(part).append(close);
            i = j;
        }
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    private static ArrayList<String>[] cover(int n, JSONArray marks) {
        ArrayList<String>[] at = new ArrayList[n];
        for (int i = 0; i < n; i++) at[i] = new ArrayList<>();
        if (marks == null) return at;
        String[] order = {"b", "i", "u", "s"};
        for (int i = 0; i < marks.length(); i++) {
            JSONArray m = marks.optJSONArray(i);
            if (m == null || m.length() < 3) continue;
            String k = m.optString(2);
            for (int p = Math.max(0, m.optInt(0)); p < Math.min(n, m.optInt(1)); p++) if (!at[p].contains(k)) at[p].add(k);
        }
        // Siempre en el mismo orden, para que trozos iguales se junten.
        for (ArrayList<String> l : at) l.sort((x, y) -> rank(x, order) - rank(y, order));
        return at;
    }

    private static int rank(String k, String[] order) {
        for (int i = 0; i < order.length; i++) if (order[i].equals(k)) return i;
        return k.startsWith("c:") ? 10 : 11;
    }

    /** La nota entera como HTML, para pasarla a Word con su formato. */
    static String noteHtml(org.json.JSONObject note) {
        StringBuilder out = new StringBuilder();
        String title = note.optString("title").trim();
        if (!title.isEmpty()) out.append("<h1>").append(esc(title)).append("</h1>\n");
        JSONArray blocks = note.optJSONArray("blocks");
        String list = null;
        for (int i = 0; blocks != null && i < blocks.length(); i++) {
            org.json.JSONObject b = blocks.optJSONObject(i);
            if (b == null) continue;
            String type = b.optString("type", "text");
            String body = html(b.optString("text"), b.optJSONArray("marks"));
            String want = "bullet".equals(type) || "todo".equals(type) ? "ul" : "number".equals(type) ? "ol" : null;
            if (list != null && !list.equals(want)) {
                out.append("</").append(list).append(">\n");
                list = null;
            }
            if (want != null && list == null) {
                out.append("<").append(want).append(">\n");
                list = want;
            }
            switch (type) {
                case "h1": out.append("<h2>").append(body).append("</h2>\n"); break;
                case "h2": out.append("<h3>").append(body).append("</h3>\n"); break;
                case "h3": out.append("<h4>").append(body).append("</h4>\n"); break;
                case "bullet": case "number": out.append("<li>").append(body).append("</li>\n"); break;
                case "todo": out.append("<li>").append(b.optBoolean("checked") ? "☑ " : "☐ ").append(body).append("</li>\n"); break;
                case "quote": out.append("<blockquote><p>").append(body).append("</p></blockquote>\n"); break;
                case "callout": out.append("<blockquote><p>💡 ").append(body).append("</p></blockquote>\n"); break;
                case "divider": out.append("<hr>\n"); break;
                case "tablet": out.append("<p><i>✏️ ").append(esc(b.optString("label", "Página de la tablet"))).append("</i></p>\n"); break;
                default: if (!body.isEmpty()) out.append("<p>").append(body).append("</p>\n"); else out.append("<p><br></p>\n");
            }
        }
        if (list != null) out.append("</").append(list).append(">\n");
        return out.toString();
    }
}
