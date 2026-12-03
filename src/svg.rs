//! Página → SVG, para abrir los apuntes en cualquier programa (visor de
//! imágenes, Obsidian, el navegador) sin Sync Tablet.
//!
//! Los lápices varían con la presión: cada tramo entre dos puntos es una
//! línea con su propio grosor (y opacidad, el lápiz) y extremos redondeados,
//! así los tramos se funden sin costuras. Los tramos iguales van en el mismo
//! path. Las fórmulas son las mismas que en la tablet (Ink.java) y en el
//! visor web.

use std::fmt::Write;

use crate::ink::{Background, Item, Page, Stroke, Tool};

/// Grosor de un tramo según la herramienta, la presión `p` y la dirección
/// `(dx, dy)` del tramo (sólo la caligrafía la usa).
pub fn segment_width(tool: Tool, width: f32, p: f32, dx: f32, dy: f32) -> f32 {
    let p = p.clamp(0.0, 1.0);
    match tool {
        Tool::Pen => width * (0.35 + 0.65 * p),
        Tool::Pencil => width * 0.7 * (0.5 + 0.5 * p),
        Tool::Brush => width * (0.1 + 1.7 * p),
        Tool::Calligraphy => {
            // Punta plana a 45°: fina en una diagonal, gruesa en la otra.
            let a = dy.atan2(dx) - std::f32::consts::FRAC_PI_4;
            width * (0.25 + 0.95 * a.sin().abs()) * (0.6 + 0.4 * p)
        }
        Tool::Highlighter | Tool::Tape | Tool::Marker | Tool::Dotted | Tool::Dashed | Tool::Dashdot => width,
        Tool::Fountain => width * (0.55 + 0.75 * p * p),
    }
}

/// Opacidad de un tramo (el lápiz es más claro si se aprieta poco).
pub fn segment_opacity(tool: Tool, p: f32) -> f32 {
    match tool {
        Tool::Pencil => 0.75 * (0.4 + 0.6 * p.clamp(0.0, 1.0)),
        _ => 1.0,
    }
}

/// `assets`: ruta delante de `<id>.jpg` para las imágenes (relativa al SVG
/// en disco, o la URL del servidor para el visor).
pub fn page_svg(page: &Page, assets: &str) -> String {
    let mut s = String::new();
    let (w, h) = page.size();
    let _ = write!(
        s,
        r##"<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" width="{w}" height="{h}"><rect width="{w}" height="{h}" fill="#FFFFFF"/>"##
    );
    match &page.bg_asset {
        Some(a) if valid_asset(a) => {
            let _ = write!(
                s,
                r#"<image href="{assets}{a}.jpg" x="0" y="0" width="{w}" height="{h}" preserveAspectRatio="xMidYMid meet"/>"#
            );
        }
        _ => background(&mut s, page.background, w, h),
    }
    for item in &page.items {
        item_svg(&mut s, item, assets);
    }
    for stroke in &page.strokes {
        stroke_svg(&mut s, stroke);
    }
    junctions_svg(&mut s, page);
    s.push_str("</svg>");
    s
}

/// Componentes de dos terminales (las figuras de circuito de la tablet).
const TWO_TERMINAL: &[&str] = &[
    "resistor", "capacitor", "inductor", "voltage", "current", "ac", "diode", "switch", "var-resistor", "polar-capacitor", "led",
    "zener", "battery", "lamp", "fuse", "voltmeter", "ammeter", "motor", "dep-voltage", "dep-current", "push-button", "crystal",
    "impedance",
];

/// En un esquema, un punto donde se juntan tres o más cables o puntas (como dibuja la tablet).
fn junctions_svg(s: &mut String, page: &Page) {
    const TOUCH: f32 = 16.0;
    let mut pts: Vec<(f32, f32)> = Vec::new();
    let mut segs: Vec<(usize, usize)> = Vec::new();
    let mut first: Option<&str> = None;
    for st in &page.strokes {
        let Some(shape) = &st.shape else { continue };
        let kind = shape["kind"].as_str().unwrap_or("");
        let c: Vec<f32> = shape["c"].as_array().map(|a| a.iter().filter_map(|v| v.as_f64()).map(|v| v as f32).collect()).unwrap_or_default();
        if c.len() != 4 {
            continue;
        }
        let (x0, y0, x1, y1) = (c[0], c[1], c[2], c[3]);
        match kind {
            "line" | "elbow" => {
                let corner = if (x1 - x0).abs() >= (y1 - y0).abs() { (x1, y0) } else { (x0, y1) };
                let path = if kind == "elbow" { vec![(x0, y0), corner, (x1, y1)] } else { vec![(x0, y0), (x1, y1)] };
                for w in path.windows(2) {
                    pts.push(w[0]);
                    pts.push(w[1]);
                    segs.push((pts.len() - 2, pts.len() - 1));
                }
            }
            "ground" => {
                pts.push((x0, y0));
                first.get_or_insert(&st.color);
            }
            k if TWO_TERMINAL.contains(&k) => {
                pts.push((x0, y0));
                pts.push((x1, y1));
                first.get_or_insert(&st.color);
            }
            _ => {}
        }
    }
    let Some(col) = first else { return };
    if segs.is_empty() {
        return;
    }
    let near = |a: (f32, f32), b: (f32, f32)| (a.0 - b.0).hypot(a.1 - b.1) < TOUCH;
    let mut degree = vec![0usize; pts.len()];
    for i in 0..pts.len() {
        for j in i + 1..pts.len() {
            if near(pts[i], pts[j]) {
                degree[i] += 1;
                degree[j] += 1;
            }
        }
        // Sobre el tramo de un cable: una T.
        for &(a, b) in &segs {
            if a == i || b == i || near(pts[i], pts[a]) || near(pts[i], pts[b]) {
                continue;
            }
            let (p, q, r) = (pts[i], pts[a], pts[b]);
            let (dx, dy) = (r.0 - q.0, r.1 - q.1);
            let l2 = dx * dx + dy * dy;
            let t = if l2 == 0.0 { 0.0 } else { (((p.0 - q.0) * dx + (p.1 - q.1) * dy) / l2).clamp(0.0, 1.0) };
            if (p.0 - (q.0 + t * dx)).hypot(p.1 - (q.1 + t * dy)) < TOUCH * 0.75 {
                degree[i] += 2;
            }
        }
    }
    let col = color(col);
    let mut done = vec![false; pts.len()];
    for i in 0..pts.len() {
        if done[i] || degree[i] + 1 < 3 {
            continue;
        }
        for j in 0..pts.len() {
            if near(pts[i], pts[j]) {
                done[j] = true;
            }
        }
        let _ = write!(s, r#"<circle cx="{:.1}" cy="{:.1}" r="5.5" fill="{col}"/>"#, pts[i].0, pts[i].1);
    }
}

fn valid_asset(id: &str) -> bool {
    !id.is_empty() && id.len() <= 64 && id.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_')
}

fn escape(t: &str) -> String {
    t.replace('&', "&amp;").replace('<', "&lt;").replace('>', "&gt;").replace('"', "&quot;")
}

fn line(s: &mut String, x1: f32, y1: f32, x2: f32, y2: f32) {
    let _ = write!(s, r#"<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}"/>"#);
}

/// Plantillas de hoja (mismas medidas que en la tablet).
fn background(s: &mut String, bg: Background, w: f32, h: f32) {
    if bg == Background::Plain {
        return;
    }
    s.push_str(r##"<g stroke="#C9D3E3" stroke-width="1" fill="none">"##);
    match bg {
        Background::Plain => {}
        Background::Lines | Background::Grid | Background::Cornell => {
            let mut y = 80.0;
            while y < h {
                line(s, 0.0, y, w, y);
                y += 40.0;
            }
            if bg == Background::Grid {
                let mut x = 40.0;
                while x < w {
                    line(s, x, 0.0, x, h);
                    x += 40.0;
                }
            }
        }
        Background::Dots => {}
        Background::Half | Background::HalfH | Background::Wide | Background::Week | Background::Story | Background::Handwriting => {
            let step = if bg == Background::Wide { 56.0 } else { 40.0 };
            let mut y = if bg == Background::Wide { 100.0 } else { 80.0 };
            while y < h {
                if bg == Background::Half {
                    line(s, 30.0, y, w / 2.0 - 20.0, y);
                    line(s, w / 2.0 + 20.0, y, w - 30.0, y);
                } else if bg != Background::HalfH || (y - h / 2.0).abs() > 30.0 {
                    line(s, 0.0, y, w, y);
                }
                y += step;
            }
        }
        Background::HalfGrid | Background::Mm | Background::Engineering | Background::Iso | Background::Hex => {
            let step = match bg {
                Background::Mm => 10.0,
                Background::Engineering => 25.0,
                _ => 40.0,
            };
            let mut y = step;
            while y < h {
                line(s, 0.0, y, w, y);
                y += step;
            }
            let mut x = step;
            while x < w {
                line(s, x, 0.0, x, h);
                x += step;
            }
        }
        Background::Music => {
            let mut top = 120.0;
            while top + 48.0 < h - 40.0 {
                for k in 0..5 {
                    let y = top + 12.0 * k as f32;
                    line(s, 60.0, y, w - 60.0, y);
                }
                top += 110.0;
            }
        }
        Background::Semilog | Background::Loglog => log_paper(s, bg == Background::Loglog, w, h),
        Background::Smith => smith(s, w, h),
        Background::Polar => polar(s, w, h),
        Background::Bodemag => bode(s, (80.0, 70.0, w - 40.0, h - 70.0), true, 5),
        Background::Bodephase => bode(s, (80.0, 70.0, w - 40.0, h - 70.0), false, 5),
        Background::Bode => {
            bode(s, (80.0, 70.0, w - 40.0, h / 2.0 - 50.0), true, 4);
            bode(s, (80.0, h / 2.0 + 50.0, w - 40.0, h - 70.0), false, 4);
        }
        Background::Todo => {
            let mut y = 100.0;
            while y < h - 40.0 {
                line(s, 90.0, y, w - 40.0, y);
                let _ = write!(s, r#"<rect x="40" y="{}" width="26" height="26" rx="5"/>"#, y - 32.0);
                y += 64.0;
            }
        }
    }
    s.push_str("</g>");
    if bg == Background::Dots {
        s.push_str(r##"<g fill="#B8C4D6">"##);
        let mut y = 40.0;
        while y < h {
            let mut x = 40.0;
            while x < w {
                let _ = write!(s, r#"<circle cx="{x}" cy="{y}" r="2"/>"#);
                x += 40.0;
            }
            y += 40.0;
        }
        s.push_str("</g>");
    }
    if matches!(bg, Background::Half | Background::HalfGrid) {
        s.push_str(r##"<g stroke="#E28B8B" stroke-width="2.5">"##);
        line(s, w / 2.0, 40.0, w / 2.0, h - 40.0);
        s.push_str("</g>");
    }
    if bg == Background::HalfH {
        s.push_str(r##"<g stroke="#E28B8B" stroke-width="2.5">"##);
        line(s, 30.0, h / 2.0, w - 30.0, h / 2.0);
        s.push_str("</g>");
    }
    if bg == Background::Cornell {
        let bottom = h - 280.0;
        s.push_str(r##"<g stroke="#E28B8B" stroke-width="2.5">"##);
        line(s, 250.0, 40.0, 250.0, bottom);
        line(s, 0.0, bottom, w, bottom);
        s.push_str("</g>");
    }
}

fn log_paper(s: &mut String, both: bool, w: f32, h: f32) {
    let (left, right, top, bottom) = (70.0, w - 40.0, 60.0, h - 60.0);
    let dh = (bottom - top) / 4.0;
    for d in 0..4 {
        let y0 = bottom - d as f32 * dh;
        for k in 1..10 {
            let y = y0 - dh * (k as f32).log10();
            line(s, left, y, right, y);
        }
    }
    line(s, left, top, right, top);
    if both {
        let dw = (right - left) / 3.0;
        for d in 0..3 {
            let x0 = left + d as f32 * dw;
            for k in 1..10 {
                let x = x0 + dw * (k as f32).log10();
                line(s, x, top, x, bottom);
            }
        }
        line(s, right, top, right, bottom);
    } else {
        for i in 0..=50 {
            let x = left + (right - left) * i as f32 / 50.0;
            line(s, x, top, x, bottom);
        }
    }
}

fn smith(s: &mut String, w: f32, h: f32) {
    let (cx, cy, r) = (w / 2.0, 500.0, 400.0);
    let _ = write!(s, r#"<clipPath id="smith"><circle cx="{cx}" cy="{cy}" r="{r}"/></clipPath><g clip-path="url(#smith)">"#);
    for v in [0.1f32, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 1.0, 1.2, 1.4, 1.6, 1.8, 2.0, 3.0, 4.0, 5.0, 10.0, 20.0] {
        let _ = write!(s, r#"<circle cx="{}" cy="{cy}" r="{}"/>"#, cx + r * v / (1.0 + v), r / (1.0 + v));
        let _ = write!(s, r#"<circle cx="{}" cy="{}" r="{}"/>"#, cx + r, cy - r / v, r / v);
        let _ = write!(s, r#"<circle cx="{}" cy="{}" r="{}"/>"#, cx + r, cy + r / v, r / v);
    }
    s.push_str("</g>");
    let _ = write!(s, r#"<circle cx="{cx}" cy="{cy}" r="{r}"/><circle cx="{cx}" cy="{cy}" r="{}"/><circle cx="{cx}" cy="{cy}" r="{}"/>"#, r + 30.0, r + 46.0);
    line(s, cx - r, cy, cx + r, cy);
    let mut y = 1010.0;
    while y < h - 30.0 {
        line(s, 40.0, y, w - 40.0, y);
        y += 40.0;
    }
}

fn polar(s: &mut String, w: f32, h: f32) {
    let (cx, cy, r) = (w / 2.0, 520.0, 440.0);
    for i in 1..=10 {
        let _ = write!(s, r#"<circle cx="{cx}" cy="{cy}" r="{}"/>"#, r * i as f32 / 10.0);
    }
    for k in 0..24 {
        let a = (k as f32 * 15.0).to_radians();
        line(s, cx + a.cos() * r * 0.1, cy - a.sin() * r * 0.1, cx + a.cos() * r, cy - a.sin() * r);
    }
    let mut y = 1040.0;
    while y < h - 30.0 {
        line(s, 40.0, y, w - 40.0, y);
        y += 40.0;
    }
}

/// Una gráfica de Bode en la caja (izquierda, arriba, derecha, abajo), como en la
/// tablet: `decades` décadas de frecuencia a lo ancho y, a lo alto, 8 divisiones
/// (magnitud: marcas cada 1/5; fase: de 180° a −180°, marcas cada 15°).
fn bode(s: &mut String, (left, top, right, bottom): (f32, f32, f32, f32), mag: bool, decades: u32) {
    let dw = (right - left) / decades as f32;
    for d in 0..decades {
        let x0 = left + d as f32 * dw;
        for k in 1..10 {
            let x = x0 + dw * (k as f32).log10();
            line(s, x, top, x, bottom);
        }
    }
    line(s, right, top, right, bottom);
    let minor = if mag { 5 } else { 3 };
    let n = 8 * minor;
    for i in 0..=n {
        let y = top + (bottom - top) * i as f32 / n as f32;
        line(s, left, y, right, y);
    }
    line(s, left, top, left, bottom);
    if !mag {
        s.push_str(r##"</g><g fill="#6B7A90" font-family="sans-serif" font-size="15" text-anchor="middle">"##);
        for step in 0..=8 {
            let y = top + (bottom - top) * step as f32 / 8.0;
            let _ = write!(s, r#"<text x="{}" y="{}">{}°</text>"#, left - 36.0, y + 5.0, 180 - 45 * step);
        }
        s.push_str(r##"</g><g stroke="#C9D3E3" stroke-width="1" fill="none">"##);
    }
}

/// Partir el texto en líneas que quepan en `w` (estimando el ancho de letra).
pub fn wrap(text: &str, w: f32, size: f32) -> Vec<String> {
    let per_line = ((w / (size * 0.47)).floor() as usize).max(1);
    let mut out = Vec::new();
    for para in text.split('\n') {
        let mut cur = String::new();
        for word in para.split(' ') {
            if !cur.is_empty() && cur.chars().count() + 1 + word.chars().count() > per_line {
                out.push(std::mem::take(&mut cur));
            }
            if !cur.is_empty() {
                cur.push(' ');
            }
            cur.push_str(word);
        }
        out.push(cur);
    }
    out
}

fn item_svg(s: &mut String, item: &Item, assets: &str) {
    match item {
        Item::Image { asset, x, y, w, h, .. } if valid_asset(asset) => {
            let _ = write!(
                s,
                r#"<image href="{assets}{asset}.jpg" x="{x:.1}" y="{y:.1}" width="{w:.1}" height="{h:.1}" preserveAspectRatio="none"/>"#
            );
        }
        Item::Image { .. } => {}
        Item::Table { x, y, w, h, rows, cols, values, .. } => {
            let (rows, cols) = ((*rows).clamp(1, 200), (*cols).clamp(1, 50));
            let (cw, ch) = (w / cols as f32, h / rows as f32);
            let _ = write!(s, r##"<g><rect x="{x:.1}" y="{y:.1}" width="{w:.1}" height="{:.1}" fill="#F1F5F9" stroke="none"/>"##, ch);
            s.push_str(r##"<g stroke="#94A3B8" stroke-width="1.2">"##);
            for r in 0..=rows {
                line(s, *x, y + r as f32 * ch, x + w, y + r as f32 * ch);
            }
            for c in 0..=cols {
                line(s, x + c as f32 * cw, *y, x + c as f32 * cw, y + h);
            }
            s.push_str("</g>");
            let size = (ch * 0.5).clamp(10.0, 32.0);
            for r in 0..rows {
                for c in 0..cols {
                    let Some(v) = values.get(r * cols + c).filter(|v| !v.is_empty()) else { continue };
                    let weight = if r == 0 { r#" font-weight="bold""# } else { "" };
                    let _ = write!(
                        s,
                        r##"<text x="{:.1}" y="{:.1}" font-size="{size:.1}" font-family="sans-serif" fill="#111827"{weight}>{}</text>"##,
                        x + c as f32 * cw + 6.0,
                        y + r as f32 * ch + ch * 0.68,
                        escape(&v.chars().take(((cw - 8.0) / (size * 0.55)).max(1.0) as usize).collect::<String>())
                    );
                }
            }
            s.push_str("</g>");
        }
        Item::Text { text, x, y, w, size, color: col, .. } => {
            let _ = write!(
                s,
                r#"<text x="{x:.1}" y="{:.1}" font-size="{size:.1}" font-family="sans-serif" fill="{}">"#,
                y + size,
                color(col)
            );
            for (i, l) in wrap(text, *w, *size).iter().enumerate() {
                let dy = if i == 0 { 0.0 } else { size * 1.3 };
                let _ = write!(s, r#"<tspan x="{x:.1}" dy="{dy:.1}">{}</tspan>"#, escape(l));
            }
            s.push_str("</text>");
        }
    }
}

fn color(c: &str) -> &str {
    // Sólo `#RRGGBB`: lo demás no entra en el SVG.
    if c.len() == 7 && c.starts_with('#') && c[1..].chars().all(|ch| ch.is_ascii_hexdigit()) { c } else { "#000000" }
}

fn stroke_svg(s: &mut String, stroke: &Stroke) {
    let n = stroke.point_count();
    if n == 0 {
        return;
    }
    let col = color(&stroke.color);
    if matches!(stroke.tool, Tool::Dotted | Tool::Dashed | Tool::Dashdot) {
        let w = stroke.width;
        let (sw, dash) = match stroke.tool {
            Tool::Dotted => (w * 1.3, format!("0.01 {:.1}", w * 2.6)),
            Tool::Dashdot => (w, format!("{:.1} {:.1} 0.01 {:.1}", w * 4.0, w * 2.4, w * 2.4)),
            _ => (w, format!("{:.1} {:.1}", w * 3.5, w * 2.8)),
        };
        let _ = write!(s, r#"<path fill="none" stroke="{col}" stroke-width="{sw:.1}" stroke-dasharray="{dash}" stroke-linecap="round" stroke-linejoin="round" d=""#);
        let mut up = true;
        for i in 0..n {
            let (x, y, p) = stroke.point(i);
            if p < 0.0 {
                up = true;
            }
            let _ = write!(s, "{}{x:.1} {y:.1}", if up { "M" } else { "L" });
            up = false;
        }
        s.push_str(r#""/>"#);
        return;
    }
    if matches!(stroke.tool, Tool::Highlighter | Tool::Tape) {
        let opacity = if stroke.tool == Tool::Tape { 0.85 } else { 0.35 };
        let _ = write!(
            s,
            r#"<path fill="none" stroke="{col}" stroke-opacity="{opacity}" stroke-width="{:.1}" stroke-linecap="round" stroke-linejoin="round" d=""#,
            stroke.width
        );
        for i in 0..n {
            let (x, y, _) = stroke.point(i);
            let _ = write!(s, "{}{x:.1} {y:.1}", if i == 0 { "M" } else { "L" });
        }
        if n == 1 {
            let (x, y, _) = stroke.point(0);
            let _ = write!(s, "L{x:.1} {y:.1}");
        }
        s.push_str(r#""/>"#);
        return;
    }
    // Lápices: tramos agrupados por grosor (a 0,1) y opacidad (a 0,05).
    let mut groups: Vec<((i32, i32), String)> = Vec::new();
    let mut seg = |w: f32, o: f32, x0: f32, y0: f32, x1: f32, y1: f32| {
        let key = ((w * 10.0).round() as i32, (o * 20.0).round() as i32);
        let d = match groups.iter_mut().find(|(k, _)| *k == key) {
            Some((_, d)) => d,
            None => {
                groups.push((key, String::new()));
                &mut groups.last_mut().unwrap().1
            }
        };
        let _ = write!(d, "M{x0:.1} {y0:.1}L{x1:.1} {y1:.1}");
    };
    if n == 1 {
        let (x, y, p) = stroke.point(0);
        seg(segment_width(stroke.tool, stroke.width, p, 1.0, 0.0), segment_opacity(stroke.tool, p), x, y, x, y);
    }
    for i in 1..n {
        let (x0, y0, p0) = stroke.point(i - 1);
        let (x1, y1, p1) = stroke.point(i);
        // Presión negativa: ahí se levanta el lápiz (componentes de circuito).
        if p1 < 0.0 {
            continue;
        }
        let p = (p0.max(p1) + p1) / 2.0;
        seg(segment_width(stroke.tool, stroke.width, p, x1 - x0, y1 - y0), segment_opacity(stroke.tool, p), x0, y0, x1, y1);
    }
    for ((wk, ok), d) in groups {
        let opacity = if ok == 20 { String::new() } else { format!(r#" stroke-opacity="{:.2}""#, ok as f32 / 20.0) };
        let _ = write!(
            s,
            r#"<path fill="none" stroke="{col}"{opacity} stroke-width="{:.1}" stroke-linecap="round" d="{d}"/>"#,
            wk as f32 / 10.0
        );
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn page(strokes: Vec<Stroke>, background: Background) -> Page {
        Page { id: "p".into(), notebook: "n".into(), version: 1, background, landscape: false, strokes, items: vec![], bg_asset: None, bg_text: None, notes: vec![], marks: vec![] }
    }

    #[test]
    fn hoja_acostada_y_bode() {
        let mut p = page(vec![], Background::Bodephase);
        p.landscape = true;
        let svg = page_svg(&p, "");
        assert!(svg.contains(r#"viewBox="0 0 1414 1000""#), "la hoja acostada mide 1414 × 1000");
        assert!(svg.contains("-180°"), "la fase lleva los ángulos");
        // Una página que llega con la plantilla nueva se lee bien.
        let json = r#"{"id":"p","notebook":"n","background":"bode","landscape":false,"strokes":[],"items":[]}"#;
        let q: Page = serde_json::from_str(json).unwrap();
        assert_eq!(q.background, Background::Bode);
        assert!(page_svg(&q, "").contains(r#"viewBox="0 0 1000 1414""#));
    }

    #[test]
    fn un_salto_del_lapiz_no_dibuja_linea() {
        let st = Stroke { id: "c".into(), tool: Tool::Pen, color: "#000000".into(), width: 3.0, points: vec![0.0, 0.0, 0.7, 10.0, 0.0, 0.7, 50.0, 0.0, -1.0, 60.0, 0.0, 0.7], shape: None };
        let svg = page_svg(&page(vec![st], Background::Plain), "");
        assert!(svg.contains("M0.0 0.0L10.0 0.0") && svg.contains("M50.0 0.0L60.0 0.0"), "{svg}");
        assert!(!svg.contains("M10.0 0.0L50.0"), "{svg}");
    }

    #[test]
    fn pen_width_follows_pressure() {
        let st = Stroke {
            id: "a".into(),
            tool: Tool::Pen,
            color: "#112233".into(),
            width: 4.0,
            points: vec![0.0, 0.0, 1.0, 10.0, 0.0, 1.0, 20.0, 0.0, 0.0],
            shape: None,
        };
        let svg = page_svg(&page(vec![st], Background::Plain), "");
        // Presión 1 → 4.0; tramo con presión media 0.5 → 4·(0.35+0.325)=2.7.
        assert!(svg.contains(r##"stroke="#112233" stroke-width="4.0" stroke-linecap="round" d="M0.0 0.0L10.0 0.0""##), "{svg}");
        assert!(svg.contains(r#"stroke-width="2.7" stroke-linecap="round" d="M10.0 0.0L20.0 0.0""#), "{svg}");
    }

    #[test]
    fn calligraphy_and_pencil() {
        // Caligrafía: tramo en la diagonal de la punta (45°) fino; perpendicular, grueso.
        let thin = segment_width(Tool::Calligraphy, 10.0, 1.0, 1.0, 1.0);
        let thick = segment_width(Tool::Calligraphy, 10.0, 1.0, 1.0, -1.0);
        assert!(thin < 3.0 && thick > 11.0, "{thin} {thick}");
        // El lápiz se aclara con poca presión.
        assert!(segment_opacity(Tool::Pencil, 0.0) < segment_opacity(Tool::Pencil, 1.0));
        let st = Stroke { id: "l".into(), tool: Tool::Pencil, color: "#000000".into(), width: 4.0, points: vec![0.0, 0.0, 0.2, 5.0, 0.0, 0.2], shape: None };
        assert!(page_svg(&page(vec![st], Background::Plain), "").contains("stroke-opacity="));
    }

    #[test]
    fn highlighter_tape_and_backgrounds() {
        let st = Stroke { id: "h".into(), tool: Tool::Highlighter, color: "#FFD60A".into(), width: 20.0, points: vec![5.0, 5.0, 0.3], shape: None };
        let svg = page_svg(&page(vec![st], Background::Grid), "");
        assert!(svg.contains(r#"stroke-opacity="0.35" stroke-width="20.0""#));
        assert!(svg.contains("M5.0 5.0L5.0 5.0"));
        assert!(svg.contains(r#"<line x1="40" y1="0""#));
        assert!(!page_svg(&page(vec![], Background::Plain), "").contains("<line"));
        assert!(page_svg(&page(vec![], Background::Dots), "").contains("<circle"));
        assert!(page_svg(&page(vec![], Background::Todo), "").contains("<rect x=\"40\""));
        assert!(page_svg(&page(vec![], Background::Cornell), "").contains("#E28B8B"));
    }

    #[test]
    fn images_text_and_pdf_background() {
        let mut p = page(vec![], Background::Lines);
        p.bg_asset = Some("pdf1".into());
        p.items.push(Item::Image { id: "i".into(), asset: "foto".into(), x: 10.0, y: 20.0, w: 300.0, h: 200.0 });
        p.items.push(Item::Text { id: "t".into(), text: "Hola <mundo> & cía".into(), x: 50.0, y: 60.0, w: 600.0, size: 28.0, color: "#2563EB".into(), rich: None });
        let svg = page_svg(&p, "../.data/assets/");
        assert!(svg.contains(r#"href="../.data/assets/pdf1.jpg""#));
        assert!(svg.contains(r#"href="../.data/assets/foto.jpg" x="10.0" y="20.0""#));
        assert!(svg.contains("Hola &lt;mundo&gt; &amp; cía"));
        // Con fondo de PDF no se dibuja la plantilla.
        assert!(!svg.contains("<line"));
        p.items.push(Item::Image { id: "x".into(), asset: "../../etc".into(), x: 0.0, y: 0.0, w: 1.0, h: 1.0 });
        assert!(!page_svg(&p, "").contains("etc"));
        p.items.push(Item::Table { id: "tb".into(), x: 100.0, y: 900.0, w: 400.0, h: 120.0, rows: 2, cols: 2,
            cells: vec!["Total".into(), "".into(), "=1+2".into(), "".into()], values: vec!["Total".into(), "".into(), "3".into(), "".into()] });
        let svg = page_svg(&p, "");
        assert!(svg.contains(r#"font-weight="bold">Total</text>"#));
        assert!(svg.contains(">3</text>") && !svg.contains("=1+2"));
    }

    #[test]
    fn wraps_text() {
        assert_eq!(wrap("uno dos tres cuatro", 100.0, 20.0), vec!["uno dos", "tres", "cuatro"]);
        assert_eq!(wrap("a\nb", 500.0, 20.0), vec!["a", "b"]);
    }

    #[test]
    fn rejects_odd_colors() {
        let st = Stroke { id: "x".into(), tool: Tool::Pen, color: "red\"/><script>".into(), width: 2.0, points: vec![1.0, 1.0, 1.0], shape: None };
        let svg = page_svg(&page(vec![st], Background::Plain), "");
        assert!(!svg.contains("script"));
        assert!(svg.contains(r##"stroke="#000000""##));
    }
}
