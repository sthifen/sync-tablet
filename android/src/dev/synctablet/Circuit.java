package dev.synctablet;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * El simulador de los esquemas de la hoja (Java puro, se prueba en el PC):
 * del dibujo saca los nodos (puntas que se tocan, cables y empalmes en T), lee
 * los valores de las etiquetas («R1 / 4.7 kΩ») y resuelve por análisis nodal
 * modificado, en continua o en alterna con fasores (a una frecuencia).
 *
 * Convención: la corriente de un componente va de su primera punta a la
 * segunda, y su voltaje es V(primera) − V(segunda); la potencia es V·I
 * (positiva: absorbe; negativa: entrega). Las fuentes tienen el + en la
 * segunda punta, como se dibujan.
 */
final class Circuit {
    /** Dos puntas a menos de esto se tocan (unidades de la hoja). */
    static final float TOUCH = 16;

    private Circuit() {
    }

    // ------------------------------------------------------------ números complejos

    static final class Cx {
        static final Cx ZERO = new Cx(0, 0), ONE = new Cx(1, 0);
        final double re, im;

        Cx(double re, double im) {
            this.re = re;
            this.im = im;
        }

        static Cx polar(double mag, double deg) {
            double a = Math.toRadians(deg);
            return new Cx(mag * Math.cos(a), mag * Math.sin(a));
        }

        Cx add(Cx o) { return new Cx(re + o.re, im + o.im); }
        Cx sub(Cx o) { return new Cx(re - o.re, im - o.im); }
        Cx mul(Cx o) { return new Cx(re * o.re - im * o.im, re * o.im + im * o.re); }
        Cx mul(double k) { return new Cx(re * k, im * k); }
        Cx neg() { return new Cx(-re, -im); }
        Cx conj() { return new Cx(re, -im); }

        Cx div(Cx o) {
            double d = o.re * o.re + o.im * o.im;
            return new Cx((re * o.re + im * o.im) / d, (im * o.re - re * o.im) / d);
        }

        double abs() { return Math.hypot(re, im); }
        double deg() { return Math.toDegrees(Math.atan2(im, re)); }
    }

    // ------------------------------------------------------------ unidades

    /** Lo que dice una etiqueta: valor, ángulo (grados), frecuencia (Hz) o ganancia de una fuente dependiente. */
    static final class Value {
        double value = Double.NaN, angle, freq = Double.NaN;
        /** Fuente dependiente: «2·V(R1)» o «0.5·I(R2)». */
        String control;
        char controlKind;

        boolean has() {
            return !Double.isNaN(value);
        }
    }

    private static final Pattern FREQ = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*([kKMG]?)\\s*hz", Pattern.CASE_INSENSITIVE);
    private static final Pattern RECT = Pattern.compile("(-?\\d+(?:\\.\\d+)?)?\\s*([+-]|^|\\s)\\s*[jJ]\\s*(\\d+(?:\\.\\d+)?)\\s*(meg|[pnuµμmkKMG])?");
    private static final Pattern ANGLE = Pattern.compile("[∠@]\\s*(-?\\d+(?:\\.\\d+)?)");
    private static final Pattern DEP = Pattern.compile("(-?\\d+(?:\\.\\d+)?)?\\s*[·*x×]?\\s*([VvIi])\\s*\\(\\s*([A-Za-z]{1,3}\\d+[A-Za-z]?)\\s*\\)");
    private static final Pattern NUM = Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s*(meg|[pnuµμmkKMGR])?(\\d+)?");

    static double prefix(String p) {
        if (p == null || p.isEmpty()) return 1;
        switch (p) {
            case "p": return 1e-12;
            case "n": return 1e-9;
            case "u": case "µ": case "μ": return 1e-6;
            case "m": return 1e-3;
            case "k": case "K": return 1e3;
            case "M": case "meg": return 1e6;
            case "G": return 1e9;
            default: return 1; // «4R7» = 4.7 Ω
        }
    }

    /** «4.7 kΩ», «4k7», «4,7k», «10 µF», «2 mH», «12 V», «5∠30° V», «10 V 60 Hz», «2·V(R1)». */
    static Value parse(String text) {
        Value v = new Value();
        if (text == null) return v;
        String s = text.replace(',', '.').replace('\n', ' ').trim();
        Matcher f = FREQ.matcher(s);
        if (f.find()) {
            v.freq = Double.parseDouble(f.group(1)) * prefix(f.group(2));
            s = (s.substring(0, f.start()) + " " + s.substring(f.end())).trim();
        }
        Matcher d = DEP.matcher(s);
        if (d.find()) {
            v.value = d.group(1) == null ? 1 : Double.parseDouble(d.group(1));
            v.controlKind = Character.toUpperCase(d.group(2).charAt(0));
            v.control = d.group(3).toUpperCase(Locale.ROOT);
            return v;
        }
        Matcher rect = RECT.matcher(s);
        if (rect.find()) {
            // Rectangular: «3 + j4», «3 - j4 kΩ», «j10», «-j2.5» → módulo y ángulo.
            double re = rect.group(1) == null ? 0 : Double.parseDouble(rect.group(1).replace(" ", ""));
            double im = Double.parseDouble(rect.group(3)) * ("-".equals(rect.group(2) == null ? null : rect.group(2).trim()) ? -1 : 1);
            double k = prefix(rect.group(4));
            v.value = Math.hypot(re, im) * k;
            v.angle = Math.toDegrees(Math.atan2(im, re));
            return v;
        }
        Matcher a = ANGLE.matcher(s);
        if (a.find()) {
            v.angle = Double.parseDouble(a.group(1));
            s = s.substring(0, a.start());
        }
        Matcher n = NUM.matcher(s);
        if (n.find()) {
            String whole = n.group(1), pre = n.group(2), frac = n.group(3);
            double base = Double.parseDouble(frac != null && pre != null && !whole.contains(".") ? whole + "." + frac : whole);
            v.value = base * prefix(pre);
        }
        return v;
    }

    /** 0.0047 → «4.70 m»; con su unidad. */
    static String si(double x, String unit) {
        if (Double.isNaN(x) || Double.isInfinite(x)) return "—";
        double a = Math.abs(x);
        if (a < 1e-15) return "0 " + unit;
        String[] p = {"p", "n", "µ", "m", "", "k", "M", "G"};
        int e = (int) Math.floor(Math.log10(a) / 3);
        e = Math.max(-4, Math.min(3, e));
        double m = x / Math.pow(1000, e);
        String num = Math.abs(m) >= 100 ? String.format(Locale.ROOT, "%.0f", m) : Math.abs(m) >= 10 ? String.format(Locale.ROOT, "%.1f", m) : String.format(Locale.ROOT, "%.2f", m);
        return num + " " + p[e + 4] + unit;
    }

    static String phasor(Cx c, String unit, boolean ac) {
        if (!ac) return si(c.re, unit);
        return si(c.abs(), unit) + " ∠" + String.format(Locale.ROOT, "%.1f", c.abs() < 1e-15 ? 0 : c.deg()) + "°";
    }

    // ------------------------------------------------------------ del dibujo al circuito

    /** Un componente o cable de la hoja. */
    static final class Part {
        final String id;
        final ShapeTools.Spec spec;
        /** Nombre (R1) y valor («4.7 kΩ») de su etiqueta; pueden faltar. */
        final String name, value;

        Part(String id, ShapeTools.Spec spec, String name, String value) {
            this.id = id;
            this.spec = spec;
            this.name = name == null ? "" : name;
            this.value = value == null ? "" : value;
        }
    }

    /** Un tramo de cable (un cable en escuadra son dos). */
    private static final class Seg {
        final float x0, y0, x1, y1;
        final int part;

        Seg(float x0, float y0, float x1, float y1, int part) {
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
            this.part = part;
        }
    }

    static boolean isWire(ShapeTools.Spec s) {
        return s != null && (s.kind == ShapeTools.LINE || s.kind == ShapeTools.ELBOW);
    }

    /** Las puntas de un componente de dos terminales o de un cable. */
    static float[] ends(ShapeTools.Spec s) {
        return new float[] {s.x0, s.y0, s.x1, s.y1};
    }

    private static List<Seg> segments(ShapeTools.Spec s, int part) {
        ArrayList<Seg> out = new ArrayList<>();
        if (s.kind == ShapeTools.ELBOW) {
            float[] c = ShapeTools.elbowCorner(s.x0, s.y0, s.x1, s.y1);
            out.add(new Seg(s.x0, s.y0, c[0], c[1], part));
            out.add(new Seg(c[0], c[1], s.x1, s.y1, part));
        } else {
            out.add(new Seg(s.x0, s.y0, s.x1, s.y1, part));
        }
        return out;
    }

    private static float distToSeg(float px, float py, Seg g) {
        float dx = g.x1 - g.x0, dy = g.y1 - g.y0, l2 = dx * dx + dy * dy;
        float t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - g.x0) * dx + (py - g.y0) * dy) / l2));
        return (float) Math.hypot(px - (g.x0 + t * dx), py - (g.y0 + t * dy));
    }

    /** Puntos donde algo se conecta: puntas de cables y componentes. */
    private static final class Graph {
        final ArrayList<float[]> pts = new ArrayList<>();
        int[] parent;
        final ArrayList<Seg> segs = new ArrayList<>();
        /** Por parte: índice de su primera y segunda punta en pts (−1 si no tiene). */
        int[] t1, t2;
        /** Por tramo de cable: índices de sus puntas en pts. */
        final ArrayList<int[]> segPts = new ArrayList<>();
        /** Cuántas cosas llegan a cada punto (para los empalmes). */
        int[] degree;

        int find(int i) {
            while (parent[i] != i) i = parent[i] = parent[parent[i]];
            return i;
        }

        void union(int a, int b) {
            a = find(a);
            b = find(b);
            if (a != b) parent[a] = b;
        }
    }

    private static Graph graph(List<Part> parts) {
        Graph g = new Graph();
        g.t1 = new int[parts.size()];
        g.t2 = new int[parts.size()];
        for (int i = 0; i < parts.size(); i++) {
            ShapeTools.Spec s = parts.get(i).spec;
            g.t1[i] = g.t2[i] = -1;
            if (isWire(s)) {
                for (Seg sg : segments(s, i)) {
                    g.segs.add(sg);
                    int a = g.pts.size();
                    g.pts.add(new float[] {sg.x0, sg.y0});
                    g.pts.add(new float[] {sg.x1, sg.y1});
                    g.segPts.add(new int[] {a, a + 1});
                }
                g.t1[i] = g.segPts.get(g.segPts.size() - (s.kind == ShapeTools.ELBOW ? 2 : 1))[0];
                g.t2[i] = g.segPts.get(g.segPts.size() - 1)[1];
            } else if (s.kind == ShapeTools.GROUND) {
                g.t1[i] = g.pts.size();
                g.pts.add(new float[] {s.x0, s.y0});
            } else if (s.isComponent() && !s.isThreeTerminal()) {
                g.t1[i] = g.pts.size();
                g.pts.add(new float[] {s.x0, s.y0});
                g.t2[i] = g.pts.size();
                g.pts.add(new float[] {s.x1, s.y1});
            } else if (s.isComponent()) {
                // De tres terminales: se ven conectados, aunque aún no se simulan.
                float[] t = s.terminals();
                for (int k = 0; k < 3; k++) g.pts.add(new float[] {t[2 * k], t[2 * k + 1]});
            }
        }
        int n = g.pts.size();
        g.parent = new int[n];
        g.degree = new int[n];
        for (int i = 0; i < n; i++) g.parent[i] = i;
        for (int[] sp : g.segPts) g.union(sp[0], sp[1]);
        // Puntas que se tocan.
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                float[] a = g.pts.get(i), b = g.pts.get(j);
                if (Math.hypot(a[0] - b[0], a[1] - b[1]) < TOUCH) {
                    g.union(i, j);
                    g.degree[i]++;
                    g.degree[j]++;
                }
            }
        }
        // Una punta sobre el tramo de un cable (un empalme en T).
        for (int i = 0; i < n; i++) {
            float[] p = g.pts.get(i);
            for (int k = 0; k < g.segs.size(); k++) {
                int[] sp = g.segPts.get(k);
                if (sp[0] == i || sp[1] == i) continue;
                float[] a = g.pts.get(sp[0]), b = g.pts.get(sp[1]);
                if (Math.hypot(p[0] - a[0], p[1] - a[1]) < TOUCH || Math.hypot(p[0] - b[0], p[1] - b[1]) < TOUCH) continue;
                if (distToSeg(p[0], p[1], g.segs.get(k)) < TOUCH * 0.75f) {
                    g.union(i, sp[0]);
                    g.degree[i] += 2;
                }
            }
        }
        return g;
    }

    /**
     * Dónde dibujar el punto de empalme: donde se juntan tres o más (cables,
     * componentes o una T). {x, y, x, y…}
     */
    static float[] junctions(List<Part> parts) {
        boolean anyWire = false;
        for (Part p : parts) anyWire |= isWire(p.spec);
        if (!anyWire) return new float[0];
        Graph g = graph(parts);
        ArrayList<Float> out = new ArrayList<>();
        boolean[] done = new boolean[g.pts.size()];
        for (int i = 0; i < g.pts.size(); i++) {
            if (done[i] || g.degree[i] + 1 < 3) continue;
            float[] p = g.pts.get(i);
            for (int j = 0; j < g.pts.size(); j++) {
                float[] q = g.pts.get(j);
                if (Math.hypot(p[0] - q[0], p[1] - q[1]) < TOUCH) done[j] = true;
            }
            out.add(p[0]);
            out.add(p[1]);
        }
        float[] r = new float[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    static boolean hasAc(List<Part> parts) {
        for (Part p : parts) if (p.spec.kind == ShapeTools.AC) return true;
        return false;
    }

    static boolean hasDc(List<Part> parts) {
        for (Part p : parts) {
            int k = p.spec.kind;
            if (k == ShapeTools.VOLTAGE || k == ShapeTools.BATTERY || k == ShapeTools.CURRENT) return true;
        }
        return false;
    }

    static boolean isSwitch(int kind) {
        return kind == ShapeTools.SWITCH || kind == ShapeTools.PUSH;
    }

    /** Un interruptor está cerrado si su etiqueta lo dice. */
    static boolean closed(Part p) {
        String v = p.value.toLowerCase(Locale.ROOT);
        return v.contains("cerr") || v.contains("on") || v.contains("closed");
    }

    // ------------------------------------------------------------ resultado

    /** Un componente ya resuelto. */
    static final class Elem {
        final Part part;
        final String name;
        int a, b;
        Cx v = Cx.ZERO, i = Cx.ZERO;
        double p;
        boolean simulated = true;
        /** Por qué no: falta el valor, no se simula todavía… */
        String problem;

        Elem(Part part, String name) {
            this.part = part;
            this.name = name;
        }
    }

    /** Un tramo por donde corren los puntitos: de (x0, y0) a (x1, y1) con esta corriente. */
    static final class Flow {
        final float x0, y0, x1, y1;
        final Cx i;

        Flow(float x0, float y0, float x1, float y1, Cx i) {
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
            this.i = i;
        }
    }

    static final class Result {
        boolean ac;
        double freq;
        /** Si no se pudo resolver, por qué (en palabras). */
        String error;
        final ArrayList<String> warnings = new ArrayList<>();
        final ArrayList<Elem> elems = new ArrayList<>();
        /** Voltaje de cada nodo (0 = tierra) y dónde poner su etiqueta. */
        Cx[] nodeV = new Cx[0];
        float[][] nodeAt = new float[0][];
        /** Nodo de cada punto de conexión (para los medidores). */
        float[][] points = new float[0][];
        int[] pointNode = new int[0];
        boolean[] floating = new boolean[0];
        final ArrayList<Flow> flows = new ArrayList<>();
        String steps = "";
        double delivered, absorbed;

        Elem byName(String n) {
            for (Elem e : elems) if (e.name.equalsIgnoreCase(n)) return e;
            return null;
        }

        /** El nodo más cercano a (x, y), o −1. */
        int nodeAt(float x, float y, float reach) {
            int best = -1;
            float bd = reach;
            for (int i = 0; i < points.length; i++) {
                float d = (float) Math.hypot(points[i][0] - x, points[i][1] - y);
                if (d < bd) {
                    bd = d;
                    best = pointNode[i];
                }
            }
            return best;
        }
    }

    private static String nameOf(Part p, Map<String, Integer> count) {
        if (!p.name.isEmpty()) return p.name;
        String pre = ShapeTools.prefix(p.spec.kind);
        if (pre.isEmpty()) pre = "X";
        int n = count.merge(pre, 1, Integer::sum);
        return pre + "?" + n;
    }

    // ------------------------------------------------------------ resolver

    /** Resuelve el circuito: `ac` en alterna (con la frecuencia de sus fuentes alternas), si no en continua. */
    static Result solve(List<Part> parts, boolean ac) {
        Result r = new Result();
        r.ac = ac;
        Graph g = graph(parts);
        int np = g.pts.size();
        // Nodos: tierra = 0.
        int groundRoot = -1;
        for (int i = 0; i < parts.size(); i++) if (parts.get(i).spec.kind == ShapeTools.GROUND) groundRoot = g.find(g.t1[i]);
        // Elementos.
        HashMap<String, Integer> autoNames = new HashMap<>();
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            ShapeTools.Spec s = p.spec;
            if (isWire(s) || s.kind == ShapeTools.GROUND || !s.isComponent()) continue;
            Elem e = new Elem(p, nameOf(p, autoNames));
            if (s.isThreeTerminal() || s.kind == ShapeTools.DIODE || s.kind == ShapeTools.LED || s.kind == ShapeTools.ZENER) {
                e.simulated = false;
                e.problem = "todavía no se simula";
                r.elems.add(e);
                continue;
            }
            r.elems.add(e);
        }
        // Sin tierra: el − de la primera fuente.
        if (groundRoot < 0) {
            for (int i = 0; i < parts.size(); i++) {
                int k = parts.get(i).spec.kind;
                if (k == ShapeTools.VOLTAGE || k == ShapeTools.BATTERY || k == ShapeTools.AC || k == ShapeTools.CURRENT) {
                    groundRoot = g.find(g.t1[i]);
                    r.warnings.add("No hay tierra: se tomó el − de " + nameOf(parts.get(i), new HashMap<>()) + " como 0 V");
                    break;
                }
            }
            if (groundRoot < 0) {
                for (Elem e : r.elems) if (e.simulated) { groundRoot = g.find(g.t1[parts.indexOf(e.part)]); break; }
            }
            if (groundRoot < 0) {
                r.error = "No hay componentes que simular";
                return r;
            }
        }
        // Numera los nodos de verdad.
        HashMap<Integer, Integer> num = new HashMap<>();
        num.put(groundRoot, 0);
        ArrayList<float[]> where = new ArrayList<>();
        where.add(null);
        for (int i = 0; i < np; i++) {
            int root = g.find(i);
            if (!num.containsKey(root)) {
                num.put(root, num.size());
                where.add(null);
            }
            int n = num.get(root);
            float[] pt = g.pts.get(i);
            // La etiqueta del nodo va en su punto más alto (y a la izquierda).
            float[] w = where.get(n);
            if (w == null || pt[1] < w[1] - 1 || (Math.abs(pt[1] - w[1]) <= 1 && pt[0] < w[0])) where.set(n, pt);
        }
        int nodes = num.size();
        r.nodeAt = where.toArray(new float[0][]);
        r.points = g.pts.toArray(new float[0][]);
        r.pointNode = new int[np];
        for (int i = 0; i < np; i++) r.pointNode[i] = num.get(g.find(i));
        for (Elem e : r.elems) {
            if (!e.simulated) continue;
            int idx = parts.indexOf(e.part);
            e.a = num.get(g.find(g.t1[idx]));
            e.b = num.get(g.find(g.t2[idx]));
        }
        // Frecuencia.
        double freq = Double.NaN;
        if (ac) {
            for (Elem e : r.elems) {
                if (e.part.spec.kind != ShapeTools.AC) continue;
                Value v = parse(e.part.value);
                if (!Double.isNaN(v.freq)) {
                    if (!Double.isNaN(freq) && Math.abs(freq - v.freq) > 1e-9) r.warnings.add("Hay fuentes con frecuencias distintas: se usó " + si(freq, "Hz"));
                    else freq = v.freq;
                }
            }
            if (Double.isNaN(freq)) {
                freq = 60;
                r.warnings.add("Ninguna fuente alterna dice su frecuencia: se usó 60 Hz (escribe «10 V 60 Hz»)");
            }
        }
        r.freq = ac ? freq : 0;
        double w = ac ? 2 * Math.PI * freq : 0;
        // Valores y qué necesita corriente propia (fuentes, cortos, amperímetros…).
        ArrayList<String> missing = new ArrayList<>();
        HashMap<Elem, Integer> extra = new HashMap<>();
        HashMap<Elem, Value> values = new HashMap<>();
        for (Elem e : r.elems) {
            if (!e.simulated) continue;
            int k = e.part.spec.kind;
            Value v = parse(e.part.value);
            values.put(e, v);
            boolean needs = k == ShapeTools.RESISTOR || k == ShapeTools.VAR_RESISTOR || k == ShapeTools.LAMP || k == ShapeTools.MOTOR
                    || k == ShapeTools.CAPACITOR || k == ShapeTools.POLAR_CAP || k == ShapeTools.INDUCTOR || k == ShapeTools.CRYSTAL || k == ShapeTools.IMPEDANCE
                    || k == ShapeTools.VOLTAGE || k == ShapeTools.BATTERY || k == ShapeTools.AC || k == ShapeTools.CURRENT
                    || k == ShapeTools.DEP_VOLTAGE || k == ShapeTools.DEP_CURRENT;
            if (needs && !v.has()) {
                e.problem = "falta su valor";
                missing.add(e.name);
            }
        }
        if (!missing.isEmpty()) {
            r.error = "Falta el valor de " + String.join(", ", missing) + ": tócalo y escríbelo (p. ej. 1 kΩ, 10 µF, 5 V)";
            return r;
        }
        int size = nodes - 1;
        for (Elem e : r.elems) {
            if (!e.simulated) continue;
            int k = e.part.spec.kind;
            boolean source = k == ShapeTools.VOLTAGE || k == ShapeTools.BATTERY || k == ShapeTools.AC || k == ShapeTools.DEP_VOLTAGE;
            boolean shortish = k == ShapeTools.AMMETER || k == ShapeTools.FUSE || (isSwitch(k) && closed(e.part)) || (k == ShapeTools.INDUCTOR && !ac);
            if (source || shortish) extra.put(e, size++);
        }
        // Una fuente dependiente controlada por la corriente de algo sin corriente propia: se usa su admitancia.
        Cx[][] A = new Cx[size][size];
        Cx[] b = new Cx[size];
        for (int i = 0; i < size; i++) {
            b[i] = Cx.ZERO;
            for (int j = 0; j < size; j++) A[i][j] = Cx.ZERO;
        }
        HashMap<Elem, Cx> admit = new HashMap<>();
        for (Elem e : r.elems) {
            if (!e.simulated || extra.containsKey(e)) continue;
            Cx y = admittance(e, values.get(e), w, ac);
            if (y != null) admit.put(e, y);
        }
        // Nodos sueltos (sin camino a tierra): se fijan a 0 V para que el resto se resuelva, y se avisa.
        r.floating = floating(nodes, r.elems, admit, extra);
        for (int n = 1; n < nodes; n++) {
            if (!r.floating[n]) continue;
            A[n - 1][n - 1] = A[n - 1][n - 1].add(Cx.ONE);
            r.warnings.add("El nodo " + n + " no tiene camino a tierra" + (ac ? "" : " en continua") + ": su voltaje no está definido");
        }
        for (Elem e : r.elems) {
            if (!e.simulated) continue;
            int k = e.part.spec.kind;
            Value v = values.get(e);
            int a = e.a - 1, bb = e.b - 1;
            if (admit.containsKey(e)) {
                Cx y = admit.get(e);
                stampY(A, a, bb, y);
            } else if (extra.containsKey(e)) {
                int x = extra.get(e);
                if (a >= 0) A[a][x] = A[a][x].add(Cx.ONE);
                if (bb >= 0) A[bb][x] = A[bb][x].sub(Cx.ONE);
                // Fila de la fuente: V(b) − V(a) = Vs.
                if (bb >= 0) A[x][bb] = A[x][bb].add(Cx.ONE);
                if (a >= 0) A[x][a] = A[x][a].sub(Cx.ONE);
                if (k == ShapeTools.VOLTAGE || k == ShapeTools.BATTERY) b[x] = ac ? Cx.ZERO : new Cx(v.value, 0);
                else if (k == ShapeTools.AC) b[x] = ac ? Cx.polar(v.value, v.angle) : Cx.ZERO;
                else if (k == ShapeTools.DEP_VOLTAGE) controlled(A, b, x, true, e, v, r, admit, extra);
            } else if (k == ShapeTools.CURRENT) {
                Cx is = ac ? Cx.ZERO : new Cx(v.value, 0);
                if (a >= 0) b[a] = b[a].sub(is);
                if (bb >= 0) b[bb] = b[bb].add(is);
            } else if (k == ShapeTools.DEP_CURRENT) {
                controlled(A, b, -1, false, e, v, r, admit, extra);
            }
        }
        Cx[] x = gauss(A, b);
        if (x == null) {
            r.error = loopHint(r.elems, extra);
            return r;
        }
        r.nodeV = new Cx[nodes];
        r.nodeV[0] = Cx.ZERO;
        for (int n = 1; n < nodes; n++) r.nodeV[n] = x[n - 1];
        for (Elem e : r.elems) {
            if (!e.simulated) continue;
            e.v = r.nodeV[e.a].sub(r.nodeV[e.b]);
            int k = e.part.spec.kind;
            if (extra.containsKey(e)) e.i = x[extra.get(e)];
            else if (admit.containsKey(e)) e.i = e.v.mul(admit.get(e));
            else if (k == ShapeTools.CURRENT) e.i = ac ? Cx.ZERO : new Cx(values.get(e).value, 0);
            else if (k == ShapeTools.DEP_CURRENT) e.i = dependentCurrent(e, values.get(e), r, admit, extra, x);
            else e.i = Cx.ZERO;
            e.p = e.v.mul(e.i.conj()).re;
            if (e.p < 0) r.delivered -= e.p;
            else r.absorbed += e.p;
        }
        r.steps = steps(r, A, b, x, nodes, values, admit, extra);
        flows(r, parts, g);
        return r;
    }

    private static Cx admittance(Elem e, Value v, double w, boolean ac) {
        int k = e.part.spec.kind;
        switch (k) {
            case ShapeTools.RESISTOR: case ShapeTools.VAR_RESISTOR: case ShapeTools.LAMP: case ShapeTools.MOTOR:
                return new Cx(1 / Math.max(1e-9, v.value), 0);
            case ShapeTools.CAPACITOR: case ShapeTools.POLAR_CAP: case ShapeTools.CRYSTAL:
                return ac ? new Cx(0, w * v.value) : null;
            case ShapeTools.INDUCTOR:
                return ac ? new Cx(0, -1 / (w * Math.max(1e-15, v.value))) : null;
            case ShapeTools.IMPEDANCE: {
                // Z dada en la hoja (módulo y ángulo): Y = 1/Z, igual en continua y en alterna.
                Cx z = Cx.polar(v.value, v.angle);
                return z.abs() < 1e-12 ? new Cx(1e9, 0) : Cx.ONE.div(z);
            }
            default:
                return null; // voltímetro, interruptor abierto: abiertos
        }
    }

    private static void stampY(Cx[][] A, int a, int b, Cx y) {
        if (a >= 0) A[a][a] = A[a][a].add(y);
        if (b >= 0) A[b][b] = A[b][b].add(y);
        if (a >= 0 && b >= 0) {
            A[a][b] = A[a][b].sub(y);
            A[b][a] = A[b][a].sub(y);
        }
    }

    /** Fuente dependiente: tensión (fila x) o corriente, controlada por V(X) o I(X). */
    private static void controlled(Cx[][] A, Cx[] b, int x, boolean voltage, Elem e, Value v, Result r, Map<Elem, Cx> admit, Map<Elem, Integer> extra) {
        Elem c = v.control == null ? null : r.byName(v.control);
        if (c == null || !c.simulated) {
            r.warnings.add(e.name + ": no encuentro «" + v.control + "»; escribe p. ej. 2·V(R1) o 0.5·I(R2)");
            return;
        }
        double gain = v.value;
        int ca = c.a - 1, cb = c.b - 1, a = e.a - 1, bb = e.b - 1;
        // La variable de control como combinación de incógnitas: coef·(V(ca) − V(cb)) o coef·I(fila).
        Cx coef;
        int row = -1;
        if (v.controlKind == 'V') {
            coef = new Cx(gain, 0);
        } else if (extra.containsKey(c)) {
            coef = new Cx(gain, 0);
            row = extra.get(c);
        } else if (admit.containsKey(c)) {
            coef = admit.get(c).mul(gain);
        } else {
            r.warnings.add(e.name + ": " + c.name + " no deja pasar corriente (abierto)");
            return;
        }
        if (voltage) {
            // V(b) − V(a) − coef·control = 0.
            if (row >= 0) A[x][row] = A[x][row].sub(coef);
            else {
                if (ca >= 0) A[x][ca] = A[x][ca].sub(coef);
                if (cb >= 0) A[x][cb] = A[x][cb].add(coef);
            }
        } else {
            // Corriente de a a b dentro de la fuente = coef·control: sale de a, entra en b.
            int[] tgt = {a, bb};
            Cx[] sign = {Cx.ONE, Cx.ONE.neg()};
            for (int t = 0; t < 2; t++) {
                int n = tgt[t];
                if (n < 0) continue;
                if (row >= 0) A[n][row] = A[n][row].add(coef.mul(sign[t]));
                else {
                    if (ca >= 0) A[n][ca] = A[n][ca].add(coef.mul(sign[t]));
                    if (cb >= 0) A[n][cb] = A[n][cb].sub(coef.mul(sign[t]));
                }
            }
        }
    }

    private static Cx dependentCurrent(Elem e, Value v, Result r, Map<Elem, Cx> admit, Map<Elem, Integer> extra, Cx[] x) {
        Elem c = v.control == null ? null : r.byName(v.control);
        if (c == null || !c.simulated) return Cx.ZERO;
        Cx ctrl;
        if (v.controlKind == 'V') ctrl = r.nodeV[c.a].sub(r.nodeV[c.b]);
        else if (extra.containsKey(c)) ctrl = x[extra.get(c)];
        else if (admit.containsKey(c)) ctrl = r.nodeV[c.a].sub(r.nodeV[c.b]).mul(admit.get(c));
        else return Cx.ZERO;
        return ctrl.mul(v.value);
    }

    private static boolean[] floating(int nodes, List<Elem> elems, Map<Elem, Cx> admit, Map<Elem, Integer> extra) {
        ArrayList<ArrayList<Integer>> adj = new ArrayList<>();
        for (int i = 0; i < nodes; i++) adj.add(new ArrayList<>());
        for (Elem e : elems) {
            if (!e.simulated) continue;
            int k = e.part.spec.kind;
            boolean conducts = admit.containsKey(e) || extra.containsKey(e) || k == ShapeTools.CURRENT || k == ShapeTools.DEP_CURRENT;
            if (!conducts) continue;
            adj.get(e.a).add(e.b);
            adj.get(e.b).add(e.a);
        }
        boolean[] seen = new boolean[nodes];
        ArrayList<Integer> stack = new ArrayList<>();
        stack.add(0);
        seen[0] = true;
        while (!stack.isEmpty()) {
            int n = stack.remove(stack.size() - 1);
            for (int m : adj.get(n)) if (!seen[m]) { seen[m] = true; stack.add(m); }
        }
        boolean[] out = new boolean[nodes];
        for (int i = 1; i < nodes; i++) out[i] = !seen[i];
        return out;
    }

    private static String loopHint(List<Elem> elems, Map<Elem, Integer> extra) {
        for (Elem e : elems) {
            if (extra.containsKey(e) && e.a == e.b) return e.name + " tiene sus dos puntas en el mismo nodo (está en corto)";
        }
        return "No tiene solución: hay un lazo de fuentes de tensión, una fuente en corto o una fuente de corriente sin camino. Revisa los cables";
    }

    /** Eliminación gaussiana con pivoteo; null si es singular. */
    static Cx[] gauss(Cx[][] A0, Cx[] b0) {
        int n = b0.length;
        Cx[][] A = new Cx[n][];
        Cx[] b = b0.clone();
        for (int i = 0; i < n; i++) A[i] = A0[i].clone();
        double scale = 0;
        for (Cx[] row : A) for (Cx c : row) scale = Math.max(scale, c.abs());
        for (int col = 0; col < n; col++) {
            int piv = col;
            for (int r = col + 1; r < n; r++) if (A[r][col].abs() > A[piv][col].abs()) piv = r;
            if (A[piv][col].abs() < 1e-13 * Math.max(1e-30, scale)) return null;
            Cx[] t = A[col]; A[col] = A[piv]; A[piv] = t;
            Cx tb = b[col]; b[col] = b[piv]; b[piv] = tb;
            for (int r = col + 1; r < n; r++) {
                Cx f = A[r][col].div(A[col][col]);
                if (f.abs() == 0) continue;
                for (int c = col; c < n; c++) A[r][c] = A[r][c].sub(f.mul(A[col][c]));
                b[r] = b[r].sub(f.mul(b[col]));
            }
        }
        Cx[] x = new Cx[n];
        for (int r = n - 1; r >= 0; r--) {
            Cx s = b[r];
            for (int c = r + 1; c < n; c++) s = s.sub(A[r][c].mul(x[c]));
            x[r] = s.div(A[r][r]);
        }
        return x;
    }

    // ------------------------------------------------------------ pasos

    private static String steps(Result r, Cx[][] A, Cx[] b, Cx[] x, int nodes, Map<Elem, Value> values, Map<Elem, Cx> admit, Map<Elem, Integer> extra) {
        StringBuilder s = new StringBuilder();
        s.append(r.ac ? "Análisis en alterna (fasores) a " + si(r.freq, "Hz") + ", ω = " + si(2 * Math.PI * r.freq, "rad/s") + "\n"
                : "Análisis en continua: los condensadores quedan abiertos y las bobinas en corto.\n");
        s.append("Nodo 0 = tierra (0 V). Incógnitas: ");
        for (int n = 1; n < nodes; n++) s.append("V").append(n).append(n < nodes - 1 ? ", " : "");
        for (Map.Entry<Elem, Integer> en : extra.entrySet()) s.append(", I_").append(en.getKey().name);
        s.append("\n\n1) Impedancias\n");
        for (Elem e : r.elems) {
            if (!e.simulated) continue;
            Cx y = admit.get(e);
            if (y == null) continue;
            Cx z = Cx.ONE.div(y);
            s.append("   ").append(e.name).append(": Z = ").append(r.ac ? phasor(z, "Ω", true) : si(z.re, "Ω")).append('\n');
        }
        s.append("\n2) Ley de corrientes de Kirchhoff en cada nodo (lo que sale = 0)\n");
        for (int n = 1; n < nodes; n++) {
            StringBuilder row = new StringBuilder();
            for (Elem e : r.elems) {
                if (!e.simulated || (e.a != n && e.b != n) || e.a == e.b) continue;
                int other = e.a == n ? e.b : e.a;
                String vo = other == 0 ? "" : " − V" + other;
                String term;
                if (admit.containsKey(e)) term = "(V" + n + vo + ")/Z_" + e.name;
                else if (extra.containsKey(e)) term = (e.a == n ? "+" : "−") + " I_" + e.name;
                else if (e.part.spec.kind == ShapeTools.CURRENT || e.part.spec.kind == ShapeTools.DEP_CURRENT) term = (e.a == n ? "+" : "−") + " I_" + e.name;
                else continue;
                if (row.length() > 0 && !term.startsWith("+") && !term.startsWith("−")) row.append(" + ");
                else if (row.length() > 0) row.append(' ');
                row.append(term);
            }
            s.append("   Nodo ").append(n).append(": ").append(row.length() == 0 ? "—" : row).append(" = 0\n");
        }
        if (!extra.isEmpty()) {
            s.append("\n3) Ecuaciones de las fuentes (y cortos)\n");
            for (Map.Entry<Elem, Integer> en : extra.entrySet()) {
                Elem e = en.getKey();
                String vb = e.b == 0 ? "0" : "V" + e.b, va = e.a == 0 ? "0" : "V" + e.a;
                String rhs = b[en.getValue()].abs() > 0 ? phasor(b[en.getValue()], "V", r.ac) : e.part.spec.kind == ShapeTools.DEP_VOLTAGE ? e.part.value : "0 V";
                s.append("   ").append(e.name).append(": ").append(vb).append(" − ").append(va).append(" = ").append(rhs).append('\n');
            }
        }
        s.append("\n").append(extra.isEmpty() ? "3" : "4").append(") Sistema A·x = b\n");
        int n = b.length;
        if (n <= 8) {
            for (int i = 0; i < n; i++) {
                s.append("   [");
                for (int j = 0; j < n; j++) s.append(String.format(Locale.ROOT, "%10s", short_(A[i][j], r.ac)));
                s.append(" ]   [").append(String.format(Locale.ROOT, "%9s", short_(b[i], r.ac))).append(" ]\n");
            }
        } else {
            s.append("   (").append(n).append(" ecuaciones: muy grande para mostrarla)\n");
        }
        s.append("\n").append(extra.isEmpty() ? "4" : "5").append(") Solución\n");
        for (int k = 1; k < nodes; k++) s.append("   V").append(k).append(" = ").append(phasor(r.nodeV[k], "V", r.ac)).append('\n');
        for (Elem e : r.elems) {
            if (!e.simulated) continue;
            s.append("   ").append(e.name).append(": V = ").append(phasor(e.v, "V", r.ac)).append(",  I = ").append(phasor(e.i, "A", r.ac))
                    .append(",  P = ").append(si(e.p, "W")).append('\n');
        }
        s.append("\nBalance: entregada ").append(si(r.delivered, "W")).append(", absorbida ").append(si(r.absorbed, "W"))
                .append(Math.abs(r.delivered - r.absorbed) <= 1e-6 * Math.max(1e-9, r.delivered) + 1e-12 ? "  ✓" : "").append('\n');
        if (r.ac) s.append("(En alterna, P es la potencia media si los valores son eficaces.)\n");
        return s.toString();
    }

    private static String short_(Cx c, boolean ac) {
        if (c.abs() < 1e-13) return "0";
        if (!ac || Math.abs(c.im) < 1e-13) return String.format(Locale.ROOT, "%.4g", c.re);
        return String.format(Locale.ROOT, "%.3g%+.3gj", c.re, c.im);
    }

    // ------------------------------------------------------------ por dónde corre la corriente

    private static void flows(Result r, List<Part> parts, Graph g) {
        for (Elem e : r.elems) {
            if (!e.simulated) continue;
            ShapeTools.Spec s = e.part.spec;
            r.flows.add(new Flow(s.x0, s.y0, s.x1, s.y1, e.i));
        }
        // En los cables: en cada nodo, la corriente de las puntas se reparte por un árbol de tramos.
        int np = g.pts.size();
        Cx[] arrive = new Cx[np];
        for (int i = 0; i < np; i++) arrive[i] = Cx.ZERO;
        for (Elem e : r.elems) {
            if (!e.simulated) continue;
            int idx = parts.indexOf(e.part);
            arrive[g.t1[idx]] = arrive[g.t1[idx]].sub(e.i);
            arrive[g.t2[idx]] = arrive[g.t2[idx]].add(e.i);
        }
        // Puntos coincidentes: un solo vértice (el primero del grupo).
        int[] spot = new int[np];
        for (int i = 0; i < np; i++) {
            spot[i] = i;
            float[] p = g.pts.get(i);
            for (int j = 0; j < i; j++) {
                float[] q = g.pts.get(j);
                if (Math.hypot(p[0] - q[0], p[1] - q[1]) < TOUCH) {
                    spot[i] = spot[j];
                    break;
                }
            }
        }
        // Aristas: tramos de cable, partidos donde una punta cae encima (la T).
        ArrayList<int[]> edges = new ArrayList<>();
        for (int k = 0; k < g.segs.size(); k++) {
            Seg sg = g.segs.get(k);
            int[] sp = g.segPts.get(k);
            ArrayList<float[]> on = new ArrayList<>();
            for (int i = 0; i < np; i++) {
                if (spot[i] != i || spot[i] == spot[sp[0]] || spot[i] == spot[sp[1]]) continue;
                float[] p = g.pts.get(i);
                if (distToSeg(p[0], p[1], sg) < TOUCH * 0.75f) {
                    float dx = sg.x1 - sg.x0, dy = sg.y1 - sg.y0;
                    float t = ((p[0] - sg.x0) * dx + (p[1] - sg.y0) * dy) / Math.max(1e-6f, dx * dx + dy * dy);
                    on.add(new float[] {t, i});
                }
            }
            on.sort((u, v) -> Float.compare(u[0], v[0]));
            int prev = spot[sp[0]];
            for (float[] o : on) {
                edges.add(new int[] {prev, (int) o[1]});
                prev = (int) o[1];
            }
            edges.add(new int[] {prev, spot[sp[1]]});
        }
        Cx[] net = new Cx[np];
        for (int i = 0; i < np; i++) net[i] = Cx.ZERO;
        for (int i = 0; i < np; i++) net[spot[i]] = net[spot[i]].add(arrive[i]);
        // Árbol por búsqueda en anchura; las hojas pasan su corriente al padre.
        ArrayList<ArrayList<int[]>> adj = new ArrayList<>();
        for (int i = 0; i < np; i++) adj.add(new ArrayList<>());
        for (int k = 0; k < edges.size(); k++) {
            int[] ed = edges.get(k);
            if (ed[0] == ed[1]) continue;
            adj.get(ed[0]).add(new int[] {ed[1], k});
            adj.get(ed[1]).add(new int[] {ed[0], k});
        }
        int[] parent = new int[np], via = new int[np];
        java.util.Arrays.fill(parent, -2);
        ArrayList<Integer> order = new ArrayList<>();
        for (int s0 = 0; s0 < np; s0++) {
            if (spot[s0] != s0 || parent[s0] != -2) continue;
            parent[s0] = -1;
            ArrayList<Integer> queue = new ArrayList<>();
            queue.add(s0);
            for (int qi = 0; qi < queue.size(); qi++) {
                int u = queue.get(qi);
                order.add(u);
                for (int[] nb : adj.get(u)) {
                    if (parent[nb[0]] != -2) continue;
                    parent[nb[0]] = u;
                    via[nb[0]] = nb[1];
                    queue.add(nb[0]);
                }
            }
        }
        Cx[] sub = net.clone();
        for (int k = order.size() - 1; k >= 0; k--) {
            int u = order.get(k);
            if (parent[u] < 0) continue;
            // Lo que llega al subárbol de u sale por el tramo hacia su padre.
            float[] a = g.pts.get(u), p = g.pts.get(parent[u]);
            Cx flow = sub[u];
            if (flow.abs() > 1e-15) r.flows.add(new Flow(a[0], a[1], p[0], p[1], flow));
            sub[parent[u]] = sub[parent[u]].add(sub[u]);
        }
    }
}
