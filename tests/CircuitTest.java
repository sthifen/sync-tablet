package dev.synctablet;
import java.util.*;
/** El simulador de circuitos contra resultados hechos a mano. */
public class CircuitTest {
    static int fails = 0;
    static List<Circuit.Part> ps = new ArrayList<>();
    static int id = 0;
    static void part(int kind, float x0, float y0, float x1, float y1, String name, String value) {
        ps.add(new Circuit.Part("p" + (id++), new ShapeTools.Spec(kind, x0, y0, x1, y1, 0), name, value));
    }
    static void wire(float x0, float y0, float x1, float y1) { part(ShapeTools.LINE, x0, y0, x1, y1, "", ""); }
    static void near(String what, double got, double want) {
        boolean ok = Math.abs(got - want) <= 1e-6 + 1e-4 * Math.abs(want);
        if (!ok) fails++;
        System.out.printf("%s %-34s %.6g (esperado %.6g)%n", ok ? "✓" : "✗", what, got, want);
    }
    static void yes(String what, boolean ok) { if (!ok) fails++; System.out.printf("%s %s%n", ok ? "✓" : "✗", what); }
    static Circuit.Result run(boolean ac) { Circuit.Result r = Circuit.solve(ps, ac); ps = new ArrayList<>(); return r; }

    public static void main(String[] a) {
        // Unidades.
        near("4.7 kΩ", Circuit.parse("4.7 kΩ").value, 4700);
        // Impedancias: rectangular y polar.
        near("3 + j4 Ω módulo", Circuit.parse("3 + j4 Ω").value, 5);
        near("3 + j4 Ω ángulo", Circuit.parse("3 + j4 Ω").angle, 53.130102);
        near("3 - j4 kΩ", Circuit.parse("3 - j4 kΩ").angle, -53.130102);
        near("3 - j4 kΩ módulo", Circuit.parse("3 - j4 kΩ").value, 5000);
        near("-j10 Ω", Circuit.parse("-j10 Ω").angle, -90);
        near("j2.5 Ω", Circuit.parse("j2.5 Ω").value, 2.5);
        near("5 kΩ ∠30°", Circuit.parse("5 kΩ ∠30°").value, 5000);
        near("5 kΩ ∠30° ángulo", Circuit.parse("5 kΩ ∠30°").angle, 30);
        near("sin j sigue igual", Circuit.parse("10 V 60 Hz").value, 10);
        near("4k7", Circuit.parse("4k7").value, 4700);
        near("4,7k", Circuit.parse("4,7k").value, 4700);
        near("10 µF", Circuit.parse("10 µF").value, 10e-6);
        near("2 mH", Circuit.parse("2 mH").value, 2e-3);
        near("1 MΩ", Circuit.parse("1 MΩ").value, 1e6);
        Circuit.Value ac = Circuit.parse("10∠30° V 60 Hz");
        near("10∠30 valor", ac.value, 10); near("10∠30 ángulo", ac.angle, 30); near("60 Hz", ac.freq, 60);
        Circuit.Value dep = Circuit.parse("2·V(R1)");
        yes("2·V(R1) controla R1", "R1".equals(dep.control) && dep.controlKind == 'V' && dep.value == 2);

        // Divisor: fuente 10 V de abajo (−, 0,200) a arriba (+, 0,0); R1 arriba, R2 abajo, tierra abajo.
        part(ShapeTools.VOLTAGE, 0, 200, 0, 0, "V1", "10 V");
        wire(0, 0, 200, 0);
        part(ShapeTools.RESISTOR, 200, 0, 200, 100, "R1", "1 kΩ");
        part(ShapeTools.RESISTOR, 200, 100, 200, 200, "R2", "1 kΩ");
        wire(200, 200, 0, 200);
        part(ShapeTools.GROUND, 0, 200, 0, 230, "", "");
        Circuit.Result r = run(false);
        yes("divisor sin error (" + r.error + ")", r.error == null);
        near("divisor I(R1)", r.byName("R1").i.re, 5e-3);
        near("divisor V(R2)", r.byName("R2").v.re, 5);
        near("divisor P(V1)", r.byName("V1").p, -0.05);
        near("balance", r.delivered, r.absorbed);

        // Paralelo con empalme en T: I1 = 2 mA hacia arriba alimenta R1 ‖ R2 (2 kΩ y 2 kΩ) → 2 V.
        part(ShapeTools.CURRENT, 0, 200, 0, 0, "I1", "2 mA");
        wire(0, 0, 300, 0);                  // R1 cuelga de la mitad del cable (T)
        part(ShapeTools.RESISTOR, 150, 0, 150, 200, "R1", "2k");
        part(ShapeTools.RESISTOR, 300, 0, 300, 200, "R2", "2k");
        wire(0, 200, 300, 200);
        part(ShapeTools.GROUND, 0, 200, 0, 230, "", "");
        r = run(false);
        yes("paralelo sin error (" + r.error + ")", r.error == null);
        near("paralelo V(R2)", r.byName("R2").v.re, 2);
        near("paralelo I(R1)", r.byName("R1").i.re, 1e-3);
        yes("empalmes detectados", Circuit.junctions(Arrays.asList(
                new Circuit.Part("a", new ShapeTools.Spec(ShapeTools.LINE, 0, 0, 300, 0, 0), "", ""),
                new Circuit.Part("b", new ShapeTools.Spec(ShapeTools.RESISTOR, 150, 0, 150, 200, 0), "", ""))).length == 2);

        // Puente de Wheatstone desequilibrado: 12 V; R1=1k R2=2k (rama A), R3=2k R4=1k (rama B), R5=1k entre medios.
        part(ShapeTools.VOLTAGE, 0, 400, 0, 0, "V1", "12 V");
        wire(0, 0, 200, 0); wire(200, 0, 400, 0);
        part(ShapeTools.RESISTOR, 200, 0, 200, 200, "R1", "1k");
        part(ShapeTools.RESISTOR, 200, 200, 200, 400, "R2", "2k");
        part(ShapeTools.RESISTOR, 400, 0, 400, 200, "R3", "2k");
        part(ShapeTools.RESISTOR, 400, 200, 400, 400, "R4", "1k");
        part(ShapeTools.RESISTOR, 200, 200, 400, 200, "R5", "1k");
        wire(0, 400, 200, 400); wire(200, 400, 400, 400);
        part(ShapeTools.GROUND, 0, 400, 0, 430, "", "");
        r = run(false);
        // A mano (nodos): 5Va − 2Vb = 24, −2Va + 5Vb = 12 → Va = 48/7, Vb = 36/7 → I5 = 12/7 mA.
        near("puente I(R5)", r.byName("R5").i.re, 12.0 / 7 * 1e-3);

        // RC serie en alterna: 10 V 1 kHz, R=1k, C=159.155 nF (Xc ≈ 1k) → |I| = 10/√2 mA, ángulo +45°.
        part(ShapeTools.AC, 0, 200, 0, 0, "V1", "10 V 1 kHz");
        wire(0, 0, 200, 0);
        part(ShapeTools.RESISTOR, 200, 0, 200, 100, "R1", "1k");
        part(ShapeTools.CAPACITOR, 200, 100, 200, 200, "C1", "159.155 nF");
        wire(200, 200, 0, 200);
        part(ShapeTools.GROUND, 0, 200, 0, 230, "", "");
        r = run(true);
        near("RC |I|", r.byName("R1").i.abs(), 10 / Math.sqrt(2) * 1e-3);
        near("RC ángulo I", r.byName("R1").i.deg(), 45);
        near("RC frecuencia", r.freq, 1000);

        // RL en continua: la bobina es un corto → I = 5 V / 100 Ω.
        part(ShapeTools.VOLTAGE, 0, 200, 0, 0, "V1", "5 V");
        wire(0, 0, 200, 0);
        part(ShapeTools.RESISTOR, 200, 0, 200, 100, "R1", "100");
        part(ShapeTools.INDUCTOR, 200, 100, 200, 200, "L1", "10 mH");
        wire(200, 200, 0, 200);
        part(ShapeTools.GROUND, 0, 200, 0, 230, "", "");
        r = run(false);
        near("RL CD I(L1)", r.byName("L1").i.re, 0.05);

        // Fuente dependiente: V2 = 2·V(R1) en una malla aparte.
        part(ShapeTools.VOLTAGE, 0, 200, 0, 0, "V1", "3 V");
        wire(0, 0, 200, 0);
        part(ShapeTools.RESISTOR, 200, 0, 200, 200, "R1", "1k");
        wire(200, 200, 0, 200);
        part(ShapeTools.GROUND, 0, 200, 0, 230, "", "");
        part(ShapeTools.DEP_VOLTAGE, 400, 200, 400, 0, "V2", "2·V(R1)");
        part(ShapeTools.RESISTOR, 400, 0, 600, 0, "R2", "1k");
        wire(600, 0, 600, 200); wire(600, 200, 400, 200); wire(400, 200, 200, 200);
        r = run(false);
        near("VCVS I(R2)", r.byName("R2").i.re, 6e-3);

        // Errores claros.
        part(ShapeTools.VOLTAGE, 0, 200, 0, 0, "V1", "5 V");
        part(ShapeTools.VOLTAGE, 0, 200, 0, 0, "V2", "3 V");
        part(ShapeTools.GROUND, 0, 200, 0, 230, "", "");
        r = run(false);
        yes("lazo de fuentes da error: " + r.error, r.error != null);
        part(ShapeTools.VOLTAGE, 0, 200, 0, 0, "V1", "5 V");
        wire(0, 0, 200, 0);
        part(ShapeTools.RESISTOR, 200, 0, 200, 200, "R1", "");
        wire(200, 200, 0, 200);
        r = run(false);
        yes("valor faltante: " + r.error, r.error != null && r.error.contains("R1"));
        // Interruptor abierto: sin corriente; cerrado: 5 mA.
        for (String st : new String[] {"", "cerrado"}) {
            part(ShapeTools.VOLTAGE, 0, 200, 0, 0, "V1", "5 V");
            part(ShapeTools.SWITCH, 0, 0, 200, 0, "S1", st);
            part(ShapeTools.RESISTOR, 200, 0, 200, 200, "R1", "1k");
            wire(200, 200, 0, 200);
            part(ShapeTools.GROUND, 0, 200, 0, 230, "", "");
            r = run(false);
            near("interruptor " + (st.isEmpty() ? "abierto" : st), r.byName("R1").i.re, st.isEmpty() ? 0 : 5e-3);
        }
        System.out.println(fails == 0 ? "TODO BIEN" : fails + " FALLOS");
        if (fails > 0) System.exit(1);
    }
}
