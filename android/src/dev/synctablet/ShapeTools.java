package dev.synctablet;

import java.util.ArrayList;

/**
 * Figuras perfectas a partir de dos puntos (arrastrar con el lápiz): línea,
 * flechas, rectángulo, elipse, triángulo y ejes. Cada figura sale como una sola
 * línea de puntos, así que para el PC es un trazo normal.
 *
 * Java puro (sin Android) para poder probarlo en el PC.
 */
final class ShapeTools {
    static final int LINE = 0, ARROW = 1, DOUBLE_ARROW = 2, RECT = 3, ELLIPSE = 4, TRIANGLE = 5, AXES = 6, CROSS_AXES = 7;
    /** Componentes de circuito: de terminal a terminal, como una línea. */
    static final int RESISTOR = 8, CAPACITOR = 9, INDUCTOR = 10, VOLTAGE = 11, CURRENT = 12, AC = 13, DIODE = 14, GROUND = 15, SWITCH = 16;
    /** De tres terminales: se colocan igual, de la entrada hacia la derecha del símbolo. */
    static final int NPN = 17, PNP = 18, NMOS = 19, PMOS = 20, OPAMP = 21;
    /** Compuertas lógicas: dos entradas y salida; NOT y BUFFER, una entrada. */
    static final int AND = 22, NAND = 23, OR = 24, NOR = 25, XOR = 26, XNOR = 27, NOT = 28, BUFFER = 29;
    /** Llave «{» y corchete «[»: se arrastra de la punta hacia donde abren (al revés, «}» y «]»). */
    static final int BRACE = 30, BRACKET = 31;
    /** Más componentes de dos terminales (van después de las llaves para no mover los números guardados). */
    static final int VAR_RESISTOR = 32, POLAR_CAP = 33, LED = 34, ZENER = 35, BATTERY = 36, LAMP = 37, FUSE = 38,
            VOLTMETER = 39, AMMETER = 40, MOTOR = 41, DEP_VOLTAGE = 42, DEP_CURRENT = 43, PUSH = 44, CRYSTAL = 45;
    private static final int FIRST_EXTRA = VAR_RESISTOR, LAST_EXTRA = CRYSTAL;
    /** Cable en escuadra: de una punta a la otra en «L» (primero por el lado más largo). */
    static final int ELBOW = 46;
    /** Impedancia genérica (Z1, Z2…): una caja, el valor puede ser complejo (3 + j4 Ω, 5∠53° Ω). */
    static final int IMPEDANCE = 47;

    /** La esquina de un cable en escuadra. */
    static float[] elbowCorner(float x0, float y0, float x1, float y1) {
        return Math.abs(x1 - x0) >= Math.abs(y1 - y0) ? new float[] {x1, y0} : new float[] {x0, y1};
    }

    /** Un componente de circuito (no una figura de dibujo). */
    static boolean isComponentKind(int kind) {
        return (kind >= RESISTOR && kind <= BUFFER) || (kind >= FIRST_EXTRA && kind <= LAST_EXTRA) || kind == IMPEDANCE;
    }

    static boolean isGate(int kind) {
        return kind >= AND && kind <= BUFFER;
    }

    static boolean isTransistor(int kind) {
        return kind >= NPN && kind <= PMOS;
    }

    /** Símbolo redondo (o rombo) con algo dentro: va siempre derecho, en horizontal o vertical. */
    static boolean isRound(int kind) {
        return kind == VOLTAGE || kind == CURRENT || kind == AC || kind == LAMP || kind == VOLTMETER || kind == AMMETER
                || kind == MOTOR || kind == DEP_VOLTAGE || kind == DEP_CURRENT;
    }

    /**
     * Letra con que se numera el componente en un esquema (R1, C2, Q1…); vacía si no
     * se numera (la tierra).
     */
    static String prefix(int kind) {
        switch (kind) {
            case RESISTOR: case VAR_RESISTOR: return "R";
            case CAPACITOR: case POLAR_CAP: return "C";
            case INDUCTOR: return "L";
            case VOLTAGE: case AC: case DEP_VOLTAGE: return "V";
            case CURRENT: case DEP_CURRENT: return "I";
            case BATTERY: return "B";
            case DIODE: case LED: case ZENER: return "D";
            case SWITCH: case PUSH: return "S";
            case NPN: case PNP: case NMOS: case PMOS: return "Q";
            case OPAMP: case AND: case NAND: case OR: case NOR: case XOR: case XNOR: case NOT: case BUFFER: return "U";
            case LAMP: return "X";
            case FUSE: return "F";
            case VOLTMETER: return "VM";
            case AMMETER: return "AM";
            case MOTOR: return "M";
            case CRYSTAL: return "Y";
            case IMPEDANCE: return "Z";
            default: return "";
        }
    }

    /** Largo estándar de un componente en la hoja: cuatro cuadros de la cuadrícula. */
    static final float STANDARD = 160;
    /** Con la herramienta de figuras: dibujar a mano y que se entienda el componente. */
    static final int CIRCUIT_FREE = 100;
    /** En una lista de puntos, marca que ahí se levanta el lápiz. */
    static final float JUMP = Float.NaN;

    /** Separación de la cuadrícula y los puntos de la hoja. */
    static final float GRID = 40;

    private static final String[] NAMES = {"line", "arrow", "double-arrow", "rect", "ellipse", "triangle", "axes", "cross-axes",
            "resistor", "capacitor", "inductor", "voltage", "current", "ac", "diode", "ground", "switch",
            "npn", "pnp", "nmos", "pmos", "opamp", "and", "nand", "or", "nor", "xor", "xnor", "not", "buffer", "brace", "bracket",
            "var-resistor", "polar-capacitor", "led", "zener", "battery", "lamp", "fuse", "voltmeter", "ammeter", "motor",
            "dep-voltage", "dep-current", "push-button", "crystal", "elbow", "impedance"};

    /**
     * Lo que hace editable a una figura: de qué tipo es, sus dos puntos y su giro
     * (radianes, alrededor de su centro). Los puntos del trazo salen de aquí.
     * No cambia: cada edición da otra.
     */
    static final class Spec {
        final int kind;
        final float x0, y0, x1, y1, angle;
        /** Id del texto con el valor del componente; viaja con él. */
        final String label;
        /** Volteado de lado: colector abajo, o la entrada + arriba. */
        final boolean mirror;

        Spec(int kind, float x0, float y0, float x1, float y1, float angle) {
            this(kind, x0, y0, x1, y1, angle, null, false);
        }

        Spec(int kind, float x0, float y0, float x1, float y1, float angle, String label) {
            this(kind, x0, y0, x1, y1, angle, label, false);
        }

        Spec(int kind, float x0, float y0, float x1, float y1, float angle, String label, boolean mirror) {
            this.label = label;
            this.mirror = mirror;
            this.kind = kind;
            this.x0 = x0;
            this.y0 = y0;
            this.x1 = x1;
            this.y1 = y1;
            this.angle = angle;
        }

        /** Se edita por sus puntas, no por una caja. */
        boolean isLine() {
            return kind == LINE || kind == ARROW || kind == DOUBLE_ARROW || kind == ELBOW || isComponent();
        }

        boolean isComponent() {
            return isComponentKind(kind);
        }

        /** Tiene tres terminales. */
        boolean isThreeTerminal() {
            return kind >= NPN && kind <= XNOR;
        }

        Spec withLabel(String id) {
            return new Spec(kind, x0, y0, x1, y1, angle, id, mirror);
        }

        Spec flipped() {
            return new Spec(kind, x0, y0, x1, y1, angle, label, !mirror);
        }

        /** Sus terminales: base, colector y emisor; o entrada −, entrada + y salida. */
        float[] terminals() {
            float len = (float) Math.hypot(x1 - x0, y1 - y0);
            Pen p = new Pen(x0, y0, len < 1 ? 1 : (x1 - x0) / len, len < 1 ? 0 : (y1 - y0) / len, mirror);
            if (isGate(kind)) p.to(0, -GATE_IN * len).up().to(0, GATE_IN * len).up().to(len, 0);
            else if (kind == OPAMP) p.to(0, -OPAMP_IN * len).up().to(0, OPAMP_IN * len).up().to(len, 0);
            else p.to(0, 0).up().to(TRANSISTOR_LEG * len, -TRANSISTOR_REACH * len).up().to(TRANSISTOR_LEG * len, TRANSISTOR_REACH * len);
            float[] raw = p.points();
            return new float[] {raw[0], raw[1], raw[4], raw[5], raw[8], raw[9]};
        }

        /** Dónde va su valor: al lado del componente. */
        float[] labelPosition() {
            float mx = (x0 + x1) / 2, my = (y0 + y1) / 2, dx = x1 - x0, dy = y1 - y0;
            float len = Math.max(1, (float) Math.hypot(dx, dy)), off = isGate(kind) ? 0.3f * len + 26 : isThreeTerminal() ? 0.62f * len + 18 : isRound(kind) ? 62 : 46;
            // Del lado de arriba, o del derecho si va vertical.
            float nx = -dy / len, ny = dx / len;
            if (ny > 0 || (ny == 0 && nx < 0)) { nx = -nx; ny = -ny; }
            return new float[] {mx + nx * off, my + ny * off};
        }

        String name() {
            return NAMES[kind];
        }

        static int kindOf(String name) {
            for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return i;
            return -1;
        }

        /** Los ejes cruzados nacen de su origen; lo demás, de la caja. */
        private float centerX() {
            return kind == CROSS_AXES ? x0 : (x0 + x1) / 2;
        }

        private float centerY() {
            return kind == CROSS_AXES ? y0 : (y0 + y1) / 2;
        }

        float[] points() {
            float[] xy = isComponentKind(kind) ? component(kind, x0, y0, x1, y1, mirror) : shape(kind, x0, y0, x1, y1);
            if (angle == 0) return xy;
            float cx = centerX(), cy = centerY();
            double cos = Math.cos(angle), sin = Math.sin(angle);
            for (int i = 0; i + 1 < xy.length; i += 2) {
                double dx = xy[i] - cx, dy = xy[i + 1] - cy;
                xy[i] = cx + (float) (dx * cos - dy * sin);
                xy[i + 1] = cy + (float) (dx * sin + dy * cos);
            }
            return xy;
        }

        /**
         * La figura tras la transformación afín {a, b, c, d, e, f}, que incluye el
         * giro `turn`. Null si deja de ser esta figura (estirar una caja girada la
         * sesgaría): el trazo sigue como dibujo libre.
         */
        Spec mapped(float[] m, float turn) {
            if (isLine() || (angle == 0 && turn == 0)) {
                return new Spec(kind, m[0] * x0 + m[2] * y0 + m[4], m[1] * x0 + m[3] * y0 + m[5],
                        m[0] * x1 + m[2] * y1 + m[4], m[1] * x1 + m[3] * y1 + m[5], angle, label, mirror);
            }
            float sx = (float) Math.hypot(m[0], m[1]), sy = (float) Math.hypot(m[2], m[3]);
            if (Math.abs(sx - sy) > 0.001f) return null;
            float cx = centerX(), cy = centerY();
            float nx = m[0] * cx + m[2] * cy + m[4], ny = m[1] * cx + m[3] * cy + m[5];
            return new Spec(kind, nx + (x0 - cx) * sx, ny + (y0 - cy) * sx, nx + (x1 - cx) * sx, ny + (y1 - cy) * sx, angle + turn, label, mirror);
        }

        Spec withEnd(boolean first, float x, float y) {
            return first ? new Spec(kind, x, y, x1, y1, angle, label, mirror) : new Spec(kind, x0, y0, x, y, angle, label, mirror);
        }

        Spec withKind(int other) {
            return new Spec(other, x0, y0, x1, y1, angle, label, mirror);
        }

        /** Los puntos donde otra línea se puede enganchar: puntas, o esquinas y lados. */
        float[] anchors() {
            if (isThreeTerminal()) return terminals();
            if (isLine()) return new float[] {x0, y0, x1, y1};
            float cx = centerX(), cy = centerY(), hw = Math.abs(x1 - x0) / 2, hh = Math.abs(y1 - y0) / 2;
            float[] u = {-hw, 0, hw, -hw, hw, hw, 0, -hw}, v = {-hh, -hh, -hh, 0, 0, hh, hh, hh};
            float[] out = new float[16];
            double cos = Math.cos(angle), sin = Math.sin(angle);
            for (int i = 0; i < 8; i++) {
                out[2 * i] = cx + (float) (u[i] * cos - v[i] * sin);
                out[2 * i + 1] = cy + (float) (u[i] * sin + v[i] * cos);
            }
            return out;
        }
    }

    /** Siguiente aspecto de una línea: línea, flecha, flecha doble. */
    static int nextLineKind(int kind) {
        return kind == LINE ? ARROW : kind == ARROW ? DOUBLE_ARROW : LINE;
    }

    /** Siguiente transistor: NPN, PNP, MOSFET N, MOSFET P. */
    static int nextTransistor(int kind) {
        return kind == NPN ? PNP : kind == PNP ? NMOS : kind == NMOS ? PMOS : NPN;
    }

    /** Siguiente compuerta: AND, NAND, OR, NOR, XOR, XNOR; NOT y BUFFER entre ellas. */
    static int nextGate(int kind) {
        if (kind == NOT) return BUFFER;
        if (kind == BUFFER) return NOT;
        return kind == XNOR ? AND : kind + 1;
    }

    private static final float GATE_IN = 0.16f, OPAMP_IN = 0.2f, TRANSISTOR_LEG = 0.8f, TRANSISTOR_REACH = 0.55f;

    /**
     * La figura de (x0, y0) a (x1, y1). Con `grid` > 0 los puntos caen en la
     * cuadrícula; si no, se enderezan los ángulos y las proporciones casi exactos.
     */
    static float[] build(int kind, float x0, float y0, float x1, float y1, float grid) {
        return spec(kind, x0, y0, x1, y1, grid).points();
    }

    static Spec spec(int kind, float x0, float y0, float x1, float y1, float grid) {
        if (grid > 0) {
            x0 = snap(x0, grid); y0 = snap(y0, grid);
            x1 = snap(x1, grid); y1 = snap(y1, grid);
        }
        if ((kind >= NPN && kind <= BUFFER) || isRound(kind)) {
            // Un arrastre en diagonal es «de esta esquina a esta otra»: el símbolo queda derecho.
            if (1.25f * Math.abs(x1 - x0) >= Math.abs(y1 - y0)) y1 = y0;
            else x1 = x0;
        } else if (grid > 0) {
            return new Spec(kind, x0, y0, x1, y1, 0);
        } else if (isComponentKind(kind)) {
            // En un esquema solo se usan estas ocho direcciones.
            double len = Math.hypot(x1 - x0, y1 - y0);
            double r = Math.round(Math.atan2(y1 - y0, x1 - x0) / (Math.PI / 4)) * (Math.PI / 4);
            x1 = x0 + (float) (len * Math.cos(r));
            y1 = y0 + (float) (len * Math.sin(r));
        } else if (kind == LINE || kind == ARROW || kind == DOUBLE_ARROW) {
            float[] end = snapAngle(x0, y0, x1, y1, 4);
            x1 = end[0]; y1 = end[1];
        } else if (kind == RECT || kind == ELLIPSE) {
            float w = Math.abs(x1 - x0), h = Math.abs(y1 - y0);
            if (Math.abs(w - h) < 0.06f * Math.max(w, h)) {
                float side = (w + h) / 2;
                x1 = x0 + Math.signum(x1 - x0) * side;
                y1 = y0 + Math.signum(y1 - y0) * side;
            }
        }
        return new Spec(kind, x0, y0, x1, y1, 0);
    }

    private static float[] shape(int kind, float x0, float y0, float x1, float y1) {
        switch (kind) {
            case ARROW: return arrow(x0, y0, x1, y1, false);
            case DOUBLE_ARROW: return arrow(x0, y0, x1, y1, true);
            case RECT: return densify(new float[] {x0, y0, x1, y0, x1, y1, x0, y1, x0, y0});
            case ELLIPSE: return ellipse((x0 + x1) / 2, (y0 + y1) / 2, Math.abs(x1 - x0) / 2, Math.abs(y1 - y0) / 2, 0, 0, 1);
            case TRIANGLE: return densify(new float[] {x0, y1, (x0 + x1) / 2, y0, x1, y1, x0, y1});
            case AXES: {
                // Se arrastra de la punta del eje vertical a la del horizontal.
                float[] a = head(x0, y1, x0, y0), b = head(x0, y1, x1, y1);
                return densify(new float[] {a[0], a[1], x0, y0, a[2], a[3], x0, y0, x0, y1, x1, y1, b[0], b[1], x1, y1, b[2], b[3]});
            }
            case CROSS_AXES: {
                // Se arrastra del origen a la punta de un cuadrante.
                float dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
                float[] a = head(x0, y0, x0, y0 - dy), b = head(x0, y0, x0 + dx, y0);
                return densify(new float[] {x0, y0 + dy, x0, y0 - dy, a[0], a[1], x0, y0 - dy, a[2], a[3], x0, y0 - dy,
                        x0, y0, x0 - dx, y0, x0 + dx, y0, b[0], b[1], x0 + dx, y0, b[2], b[3]});
            }
            case BRACE: return brace(x0, y0, x1, y1, false);
            case BRACKET: return brace(x0, y0, x1, y1, true);
            case ELBOW: {
                float[] c = elbowCorner(x0, y0, x1, y1);
                return densify(new float[] {x0, y0, c[0], c[1], x1, y1});
            }
            default: return densify(new float[] {x0, y0, x1, y1});
        }
    }

    /**
     * Llave o corchete en la caja del arrastre. Si es más alta que ancha va de pie
     * («{»: la punta en la x de inicio, abre hacia la x final); si no, acostada.
     */
    private static float[] brace(float x0, float y0, float x1, float y1, boolean square) {
        boolean tall = Math.abs(y1 - y0) >= Math.abs(x1 - x0);
        // En coordenadas (a lo ancho, a lo largo): la punta en «tip», abre en «open».
        float tip = tall ? x0 : y0, open = tall ? x1 : y1, s0 = tall ? Math.min(y0, y1) : Math.min(x0, x1), s1 = tall ? Math.max(y0, y1) : Math.max(x0, x1);
        ArrayList<Float> v = new ArrayList<>();
        if (square) {
            add(v, open, s0);
            add(v, tip, s0);
            add(v, tip, s1);
            add(v, open, s1);
        } else {
            float mid = (s0 + s1) / 2, spine = (tip + open) / 2;
            float r = Math.min(Math.abs(open - tip) / 2, (s1 - s0) / 6);
            float dir = Math.signum(s1 - s0);
            quad(v, open, s0, spine, s0, spine, s0 + dir * r);
            add(v, spine, mid - dir * r);
            quad(v, spine, mid - dir * r, spine, mid, tip, mid);
            quad(v, tip, mid, spine, mid, spine, mid + dir * r);
            add(v, spine, s1 - dir * r);
            quad(v, spine, s1 - dir * r, spine, s1, open, s1);
        }
        float[] xy = new float[v.size()];
        for (int i = 0; i + 1 < xy.length; i += 2) {
            float a = v.get(i), b = v.get(i + 1);
            xy[i] = tall ? a : b;
            xy[i + 1] = tall ? b : a;
        }
        return densify(xy);
    }

    private static void add(ArrayList<Float> v, float a, float b) {
        v.add(a);
        v.add(b);
    }

    /** Curva cuadrática de (a0, b0) a (a2, b2) con control en (a1, b1), en 8 tramos. */
    private static void quad(ArrayList<Float> v, float a0, float b0, float a1, float b1, float a2, float b2) {
        for (int i = v.isEmpty() ? 0 : 1; i <= 8; i++) {
            float t = i / 8f, u = 1 - t;
            add(v, u * u * a0 + 2 * u * t * a1 + t * t * a2, u * u * b0 + 2 * u * t * b1 + t * t * b2);
        }
    }

    /** Un componente de A a B: sus patas y su símbolo, en el centro. */
    private static float[] component(int kind, float x0, float y0, float x1, float y1, boolean mirror) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        if (len < 1) return new float[] {x0, y0, x1, y1};
        Pen p = new Pen(x0, y0, (x1 - x0) / len, (y1 - y0) / len, mirror);
        float mid = len / 2;
        switch (kind) {
            case RESISTOR: {
                float half = Math.min(len * 0.36f, 52), amp = Math.min(15, len * 0.14f);
                p.to(0, 0).to(mid - half, 0);
                for (int i = 0; i < 6; i++) p.to(mid - half + half * (2 * i + 1) / 6, i % 2 == 0 ? -amp : amp);
                p.to(mid + half, 0).to(len, 0);
                break;
            }
            case CAPACITOR: {
                float gap = Math.min(7, len * 0.08f), plate = Math.min(26, len * 0.3f);
                p.to(0, 0).to(mid - gap, 0).to(mid - gap, -plate).to(mid - gap, plate);
                p.up().to(len, 0).to(mid + gap, 0).to(mid + gap, -plate).to(mid + gap, plate);
                break;
            }
            case INDUCTOR: {
                float half = Math.min(len * 0.36f, 52), r = half / 4;
                p.to(0, 0).to(mid - half, 0);
                for (int loop = 0; loop < 4; loop++) {
                    float cx = mid - half + r * (2 * loop + 1);
                    for (int i = 1; i <= 12; i++) {
                        double a = Math.PI * i / 12;
                        p.to(cx - r * (float) Math.cos(a), -r * 1.15f * (float) Math.sin(a));
                    }
                }
                p.to(len, 0);
                break;
            }
            case VOLTAGE: case CURRENT: case AC: {
                float r = Math.min(34, len * 0.34f);
                p.to(0, 0).to(mid - r, 0);
                p.up();
                for (int i = 0; i <= 40; i++) {
                    double a = 2 * Math.PI * i / 40;
                    p.to(mid - r * (float) Math.cos(a), r * (float) Math.sin(a));
                }
                p.up().to(mid + r, 0).to(len, 0);
                float s = r * 0.32f;
                if (kind == VOLTAGE) {
                    // El + mira a la segunda punta.
                    p.up().to(mid + r * 0.5f - s, 0).to(mid + r * 0.5f + s, 0);
                    p.up().to(mid + r * 0.5f, -s).to(mid + r * 0.5f, s);
                    p.up().to(mid - r * 0.5f, -s).to(mid - r * 0.5f, s);
                } else if (kind == CURRENT) {
                    p.up().to(mid - r * 0.6f, 0).to(mid + r * 0.6f, 0).to(mid + r * 0.2f, -s).up().to(mid + r * 0.6f, 0).to(mid + r * 0.2f, s);
                } else {
                    p.up();
                    for (int i = 0; i <= 16; i++) {
                        double a = 2 * Math.PI * i / 16;
                        p.to(mid - r * 0.6f + r * 1.2f * i / 16, -r * 0.34f * (float) Math.sin(a));
                    }
                }
                break;
            }
            case DIODE: {
                float s = Math.min(22, len * 0.26f);
                p.to(0, 0).to(mid - s, 0).to(mid - s, -s).to(mid + s, 0).to(mid - s, s).to(mid - s, 0);
                p.up().to(mid + s, -s).to(mid + s, s);
                p.up().to(mid + s, 0).to(len, 0);
                break;
            }
            case GROUND: {
                float w = Math.min(26, len * 0.5f);
                p.to(0, 0).to(len, 0).to(len, -w).to(len, w);
                p.up().to(len + 9, -w * 0.62f).to(len + 9, w * 0.62f);
                p.up().to(len + 18, -w * 0.26f).to(len + 18, w * 0.26f);
                break;
            }
            case NPN: case PNP: {
                float bar = 0.44f * len, top = TRANSISTOR_REACH * len, leg = TRANSISTOR_LEG * len, side = 0.28f * len, in = 0.12f * len;
                p.to(0, 0).to(bar, 0);
                p.up().to(bar, -side).to(bar, side);
                p.up().to(bar, -in).to(leg, -side).to(leg, -top);
                p.up().to(bar, in).to(leg, side).to(leg, top);
                // La flecha va en el emisor: hacia fuera en NPN, hacia dentro en PNP.
                float ex = kind == NPN ? leg : bar, ey = kind == NPN ? side : in, fx = kind == NPN ? bar : leg, fy = kind == NPN ? in : side;
                arrowHead(p, fx, fy, ex + (fx - ex) * 0.12f, ey + (fy - ey) * 0.12f, 0.1f * len);
                ring(p, 0.58f * len, 0, 0.47f * len);
                break;
            }
            case NMOS: case PMOS: {
                float gate = 0.4f * len, channel = 0.5f * len, top = TRANSISTOR_REACH * len, leg = TRANSISTOR_LEG * len, side = 0.24f * len;
                p.to(0, 0).to(gate, 0);
                p.up().to(gate, -side).to(gate, side);
                p.up().to(channel, -side * 1.15f).to(channel, -side * 0.55f);
                p.up().to(channel, -side * 0.25f).to(channel, side * 0.25f);
                p.up().to(channel, side * 0.55f).to(channel, side * 1.15f);
                p.up().to(channel, -side * 0.85f).to(leg, -side * 0.85f).to(leg, -top);
                p.up().to(channel, side * 0.85f).to(leg, side * 0.85f).to(leg, top);
                p.up().to(channel, 0).to(leg, 0).to(leg, side * 0.85f);
                // La flecha del canal: hacia dentro en N, hacia fuera en P.
                if (kind == NMOS) arrowHead(p, leg, 0, channel + 0.02f * len, 0, 0.09f * len);
                else arrowHead(p, channel, 0, leg - 0.1f * len, 0, 0.09f * len);
                break;
            }
            case OPAMP: {
                float base = 0.16f * len, tip = 0.84f * len, half = 0.42f * len, in = OPAMP_IN * len, s = 0.055f * len;
                p.to(base, -half).to(tip, 0).to(base, half).to(base, -half);
                p.up().to(0, -in).to(base, -in);
                p.up().to(0, in).to(base, in);
                p.up().to(tip, 0).to(len, 0);
                float sx = base + 0.15f * len;
                p.up().to(sx - s, -in).to(sx + s, -in);
                p.up().to(sx - s, in).to(sx + s, in);
                p.up().to(sx, in - s).to(sx, in + s);
                break;
            }
            case AND: case NAND: case OR: case NOR: case XOR: case XNOR: case NOT: case BUFFER:
                gate(p, kind, len);
                break;
            case VAR_RESISTOR: {
                float half = Math.min(len * 0.36f, 52), amp = Math.min(15, len * 0.14f);
                p.to(0, 0).to(mid - half, 0);
                for (int i = 0; i < 6; i++) p.to(mid - half + half * (2 * i + 1) / 6, i % 2 == 0 ? -amp : amp);
                p.to(mid + half, 0).to(len, 0);
                // La flecha que la cruza en diagonal.
                float ax = mid - half * 0.75f, ay = amp * 2, bx = mid + half * 0.75f, by = -amp * 2;
                p.up().to(ax, ay).to(bx, by);
                arrowHead(p, ax, ay, bx, by, Math.min(12, len * 0.1f));
                break;
            }
            case POLAR_CAP: {
                float gap = Math.min(7, len * 0.08f), plate = Math.min(26, len * 0.3f), bow = Math.min(7, len * 0.07f);
                p.to(0, 0).to(mid - gap, 0).to(mid - gap, -plate).to(mid - gap, plate);
                // Placa curva: la negativa.
                p.up();
                curve(p, mid + gap + bow, -plate, mid + gap - bow, 0, mid + gap + bow, plate);
                p.up().to(mid + gap, 0).to(len, 0);
                float s = plate * 0.22f, px = mid - gap - plate * 0.45f, py = -plate * 0.75f;
                p.up().to(px - s, py).to(px + s, py).up().to(px, py - s).to(px, py + s);
                break;
            }
            case LED: case ZENER: {
                float s = Math.min(22, len * 0.26f);
                p.to(0, 0).to(mid - s, 0).to(mid - s, -s).to(mid + s, 0).to(mid - s, s).to(mid - s, 0);
                if (kind == ZENER) p.up().to(mid + s - s * 0.4f, -s - s * 0.25f).to(mid + s, -s).to(mid + s, s).to(mid + s + s * 0.4f, s + s * 0.25f);
                else p.up().to(mid + s, -s).to(mid + s, s);
                p.up().to(mid + s, 0).to(len, 0);
                if (kind == LED) {
                    // Dos flechas de luz hacia fuera.
                    for (int k = 0; k < 2; k++) {
                        float t0 = mid - s * 0.3f + k * s * 0.7f, u0 = -s * 1.05f, t1 = t0 + s * 0.6f, u1 = u0 - s * 0.75f;
                        p.up().to(t0, u0).to(t1, u1);
                        arrowHead(p, t0, u0, t1, u1, s * 0.35f);
                    }
                }
                break;
            }
            case BATTERY: {
                float g = Math.min(6, len * 0.06f), plate = Math.min(26, len * 0.28f);
                // Dos celdas; la placa larga (+) mira a la segunda punta, como la fuente.
                p.to(0, 0).to(mid - 1.5f * g, 0);
                for (int k = 0; k < 4; k++) {
                    float x = mid + (k - 1.5f) * g, h = k % 2 == 0 ? plate * 0.5f : plate;
                    p.up().to(x, -h).to(x, h);
                }
                p.up().to(mid + 1.5f * g, 0).to(len, 0);
                float s = plate * 0.2f, px = mid + 1.5f * g + plate * 0.4f, py = -plate * 0.8f;
                p.up().to(px - s, py).to(px + s, py).up().to(px, py - s).to(px, py + s);
                break;
            }
            case IMPEDANCE: {
                // Caja rectangular (símbolo IEC de impedancia), más alta que la del fusible.
                float half = Math.min(len * 0.3f, 40), h = Math.min(15, len * 0.13f);
                p.to(0, 0).to(mid - half, 0).to(mid - half, -h).to(mid + half, -h).to(mid + half, h).to(mid - half, h).to(mid - half, 0);
                p.up().to(mid + half, 0).to(len, 0);
                break;
            }
            case FUSE: {
                float half = Math.min(len * 0.3f, 30), h = Math.min(9, len * 0.1f);
                p.to(0, 0).to(len, 0);
                p.up().to(mid - half, -h).to(mid + half, -h).to(mid + half, h).to(mid - half, h).to(mid - half, -h);
                break;
            }
            case CRYSTAL: {
                float g2 = Math.min(12, len * 0.12f), g1 = g2 * 0.5f, plate = Math.min(22, len * 0.25f);
                p.to(0, 0).to(mid - g2, 0).up().to(mid - g2, -plate).to(mid - g2, plate);
                p.up().to(mid - g1, -plate * 0.75f).to(mid + g1, -plate * 0.75f).to(mid + g1, plate * 0.75f).to(mid - g1, plate * 0.75f).to(mid - g1, -plate * 0.75f);
                p.up().to(mid + g2, -plate).to(mid + g2, plate).up().to(mid + g2, 0).to(len, 0);
                break;
            }
            case PUSH: {
                float half = Math.min(len * 0.28f, 34);
                p.to(0, 0).to(mid - half, 0).to(mid - half, -half * 0.25f);
                p.up().to(mid + half, -half * 0.25f).to(mid + half, 0).to(len, 0);
                p.up().to(mid - half, -half * 0.55f).to(mid + half, -half * 0.55f);
                p.up().to(mid, -half * 0.55f).to(mid, -half * 1.2f);
                p.up().to(mid - half * 0.35f, -half * 1.2f).to(mid + half * 0.35f, -half * 1.2f);
                break;
            }
            case LAMP: case VOLTMETER: case AMMETER: case MOTOR: {
                float r = Math.min(30, len * 0.3f);
                p.to(0, 0).to(mid - r, 0);
                ring(p, mid, 0, r);
                p.up().to(mid + r, 0).to(len, 0);
                if (kind == LAMP) {
                    float k = r * 0.7f;
                    p.up().to(mid - k, -k).to(mid + k, k).up().to(mid - k, k).to(mid + k, -k);
                } else {
                    // La letra va derecha aunque el componente vaya en vertical.
                    letter(p, kind == VOLTMETER ? 'V' : kind == AMMETER ? 'A' : 'M', mid, r);
                }
                break;
            }
            case DEP_VOLTAGE: case DEP_CURRENT: {
                float r = Math.min(34, len * 0.34f);
                p.to(0, 0).to(mid - r, 0);
                p.up().to(mid - r, 0).to(mid, -r).to(mid + r, 0).to(mid, r).to(mid - r, 0);
                p.up().to(mid + r, 0).to(len, 0);
                float s = r * 0.3f;
                if (kind == DEP_VOLTAGE) {
                    p.up().to(mid + r * 0.45f - s, 0).to(mid + r * 0.45f + s, 0);
                    p.up().to(mid + r * 0.45f, -s).to(mid + r * 0.45f, s);
                    p.up().to(mid - r * 0.45f, -s).to(mid - r * 0.45f, s);
                } else {
                    p.up().to(mid - r * 0.55f, 0).to(mid + r * 0.55f, 0).to(mid + r * 0.15f, -s).up().to(mid + r * 0.55f, 0).to(mid + r * 0.15f, s);
                }
                break;
            }
            default: { // interruptor
                float half = Math.min(len * 0.28f, 34);
                p.to(0, 0).to(mid - half, 0).to(mid + half * 0.8f, -half * 0.9f);
                p.up().to(mid + half, 0).to(len, 0);
                break;
            }
        }
        return p.points();
    }

    /** Una compuerta, con el cuerpo centrado entre las patas. */
    private static void gate(Pen p, int kind, float len) {
        boolean inverted = kind == NAND || kind == NOR || kind == XNOR || kind == NOT;
        float a = 0.2f * len, h = 0.3f * len, in = GATE_IN * len, tip;
        if (kind == NOT || kind == BUFFER) {
            tip = 0.72f * len;
            float side = 0.26f * len;
            p.to(a, -side).to(tip, 0).to(a, side).to(a, -side);
            p.up().to(0, 0).to(a, 0);
        } else if (kind == AND || kind == NAND) {
            float m = 0.44f * len;
            tip = m + h;
            p.to(a, -h).to(m, -h);
            for (int i = 1; i <= 20; i++) {
                double r = -Math.PI / 2 + Math.PI * i / 20;
                p.to(m + h * (float) Math.cos(r), h * (float) Math.sin(r));
            }
            p.to(a, h).to(a, -h);
            p.up().to(0, -in).to(a, -in);
            p.up().to(0, in).to(a, in);
        } else {
            boolean exclusive = kind == XOR || kind == XNOR;
            float pull = 0.26f * len, shoulder = a + 0.34f * len, gap = exclusive ? 0.07f * len : 0;
            tip = 0.76f * len;
            curve(p, a, -h, shoulder, -h, tip, 0);
            curve(p, tip, 0, shoulder, h, a, h);
            curve(p, a, h, a + pull, 0, a, -h);
            if (exclusive) {
                p.up();
                curve(p, a - gap, h, a - gap + pull, 0, a - gap, -h);
            }
            // La pata llega hasta la curva de atrás, que a esa altura ya se metió.
            float s = (h - in) / (2 * h), back = a + 2 * s * (1 - s) * pull - gap;
            p.up().to(0, -in).to(back, -in);
            p.up().to(0, in).to(back, in);
        }
        float end = tip;
        if (inverted) {
            float r = 0.045f * len;
            p.up();
            for (int i = 0; i <= 24; i++) {
                double t = 2 * Math.PI * i / 24;
                p.to(tip + r - r * (float) Math.cos(t), r * (float) Math.sin(t));
            }
            end = tip + 2 * r;
        }
        p.up().to(end, 0).to(len, 0);
    }

    /** Curva suave de (t0, u0) a (t2, u2), tirada hacia (t1, u1). */
    private static void curve(Pen p, float t0, float u0, float t1, float u1, float t2, float u2) {
        for (int i = 0; i <= 16; i++) {
            float s = i / 16f, q = 1 - s;
            p.to(q * q * t0 + 2 * q * s * t1 + s * s * t2, q * q * u0 + 2 * q * s * u1 + s * s * u2);
        }
    }

    /** Punta de flecha que llega a (t, u) viniendo de (ft, fu). */
    private static void arrowHead(Pen p, float ft, float fu, float t, float u, float size) {
        double back = Math.atan2(fu - u, ft - t), open = Math.toRadians(28);
        p.up().to(t + size * (float) Math.cos(back + open), u + size * (float) Math.sin(back + open)).to(t, u)
                .to(t + size * (float) Math.cos(back - open), u + size * (float) Math.sin(back - open));
    }

    /** Una letra (V, A o M) derecha en la hoja, en el centro del símbolo. */
    private static void letter(Pen p, char c, float mid, float r) {
        float[] center = p.at(mid, 0);
        float cx = center[0], cy = center[1], w = 0.32f * r, h = 0.38f * r;
        p.up();
        if (c == 'V') {
            p.raw(cx - w, cy - h).raw(cx, cy + h).raw(cx + w, cy - h);
        } else if (c == 'A') {
            p.raw(cx - w, cy + h).raw(cx, cy - h).raw(cx + w, cy + h);
            p.up().raw(cx - w * 0.55f, cy + h * 0.2f).raw(cx + w * 0.55f, cy + h * 0.2f);
        } else {
            p.raw(cx - w, cy + h).raw(cx - w, cy - h).raw(cx, cy + h * 0.2f).raw(cx + w, cy - h).raw(cx + w, cy + h);
        }
    }

    private static void ring(Pen p, float t, float u, float r) {
        p.up();
        for (int i = 0; i <= 40; i++) {
            double a = 2 * Math.PI * i / 40;
            p.to(t + r * (float) Math.cos(a), u + r * (float) Math.sin(a));
        }
    }

    /** Traza en coordenadas del componente: t a lo largo, u de lado. */
    private static final class Pen {
        private final float ox, oy, dx, dy, side;
        private final ArrayList<Float> out = new ArrayList<>();

        Pen(float ox, float oy, float dx, float dy) {
            this(ox, oy, dx, dy, false);
        }

        Pen(float ox, float oy, float dx, float dy, boolean mirror) {
            side = mirror ? -1 : 1;
            this.ox = ox;
            this.oy = oy;
            this.dx = dx;
            this.dy = dy;
        }

        Pen to(float t, float u) {
            out.add(ox + dx * t - dy * u * side);
            out.add(oy + dy * t + dx * u * side);
            return this;
        }

        /** Dónde cae (t, u) en la hoja. */
        float[] at(float t, float u) {
            return new float[] {ox + dx * t - dy * u * side, oy + dy * t + dx * u * side};
        }

        /** Un punto ya en coordenadas de la hoja (sin girar con el componente). */
        Pen raw(float x, float y) {
            out.add(x);
            out.add(y);
            return this;
        }

        Pen up() {
            out.add(JUMP);
            out.add(JUMP);
            return this;
        }

        float[] points() {
            float[] r = new float[out.size()];
            for (int i = 0; i < r.length; i++) r[i] = out.get(i);
            return r;
        }
    }

    static float snap(float v, float grid) {
        return Math.round(v / grid) * grid;
    }

    /** El punto final, girado al múltiplo de 15° más cercano si está a menos de `tolerance` grados. */
    static float[] snapAngle(float x0, float y0, float x1, float y1, double tolerance) {
        double angle = Math.toDegrees(Math.atan2(y1 - y0, x1 - x0));
        double near = Math.round(angle / 15) * 15.0;
        if (Math.abs(angle - near) >= tolerance) return new float[] {x1, y1};
        double len = Math.hypot(x1 - x0, y1 - y0), r = Math.toRadians(near);
        return new float[] {x0 + (float) (len * Math.cos(r)), y0 + (float) (len * Math.sin(r))};
    }

    /** Flecha de ida y vuelta por la punta, para que sea una sola línea. */
    static float[] arrow(float x0, float y0, float x1, float y1, boolean both) {
        float[] end = head(x0, y0, x1, y1);
        if (!both) return densify(new float[] {x0, y0, x1, y1, end[0], end[1], x1, y1, end[2], end[3]});
        float[] start = head(x1, y1, x0, y0);
        return densify(new float[] {start[0], start[1], x0, y0, start[2], start[3], x0, y0,
                x1, y1, end[0], end[1], x1, y1, end[2], end[3]});
    }

    /** Las dos puntas de la cabeza de una flecha que llega a (x1, y1). */
    private static float[] head(float x0, float y0, float x1, float y1) {
        double len = Math.hypot(x1 - x0, y1 - y0);
        double size = Math.max(6, Math.min(26, len * 0.25));
        double back = Math.atan2(y0 - y1, x0 - x1), open = Math.toRadians(26);
        return new float[] {
            x1 + (float) (size * Math.cos(back + open)), y1 + (float) (size * Math.sin(back + open)),
            x1 + (float) (size * Math.cos(back - open)), y1 + (float) (size * Math.sin(back - open)),
        };
    }

    /** Elipse girada `tilt` radianes, desde el ángulo `start` y en sentido `dir` (1 o −1). */
    static float[] ellipse(float cx, float cy, float rx, float ry, double tilt, double start, double dir) {
        int m = 72;
        float[] out = new float[2 * (m + 1)];
        double cos = Math.cos(tilt), sin = Math.sin(tilt);
        for (int i = 0; i <= m; i++) {
            double t = start + dir * 2 * Math.PI * i / m;
            double u = rx * Math.cos(t), v = ry * Math.sin(t);
            out[2 * i] = cx + (float) (u * cos - v * sin);
            out[2 * i + 1] = cy + (float) (u * sin + v * cos);
        }
        return out;
    }

    /** Puntos cada ~8 unidades sobre los lados (el grosor sale uniforme). */
    static float[] densify(float[] v) {
        ArrayList<Float> out = new ArrayList<>();
        int verts = v.length / 2;
        for (int i = 0; i + 1 < verts; i++) {
            float x0 = v[2 * i], y0 = v[2 * i + 1], x1 = v[2 * i + 2], y1 = v[2 * i + 3];
            int steps = Math.max(1, (int) (Math.hypot(x1 - x0, y1 - y0) / 8));
            for (int s = 0; s < steps; s++) {
                out.add(x0 + (x1 - x0) * s / steps);
                out.add(y0 + (y1 - y0) * s / steps);
            }
        }
        out.add(v[v.length - 2]);
        out.add(v[v.length - 1]);
        float[] r = new float[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }

    private ShapeTools() {}
}
