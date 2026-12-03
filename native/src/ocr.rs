//! Leer el texto de una página escaneada (OCR) con Ocrs, sin internet.
//!
//! Los modelos van dentro de la app (android/assets/ocr); Java los pasa en bytes.
//! Sale el texto en orden de lectura, con párrafos, listo para leerlo en voz alta.
//! Ocrs solo conoce el alfabeto latino sin tildes: «canción» sale «cancion».

use ocrs::{ImageSource, OcrEngine, OcrEngineParams, TextItem};

pub struct Reader {
    engine: OcrEngine,
}

impl Reader {
    pub fn open(detection: Vec<u8>, recognition: Vec<u8>) -> Option<Self> {
        let detection_model = rten::Model::load(detection).ok()?;
        let recognition_model = rten::Model::load(recognition).ok()?;
        let engine = OcrEngine::new(OcrEngineParams {
            detection_model: Some(detection_model),
            recognition_model: Some(recognition_model),
            ..Default::default()
        })
        .ok()?;
        Some(Self { engine })
    }

    /// El texto de una imagen RGBA de `width`×`height`.
    pub fn read(&self, rgba: &[u8], width: u32, height: u32) -> Option<String> {
        let source = ImageSource::from_bytes(rgba, (width, height)).ok()?;
        let input = self.engine.prepare_input(source).ok()?;
        let words = self.engine.detect_words(&input).ok()?;
        let lines = self.engine.find_text_lines(&input, &words);
        let texts = self.engine.recognize_text(&input, &lines).ok()?;
        let mut found: Vec<Line> = texts
            .iter()
            .flatten()
            .filter_map(|l| {
                let text = l.to_string();
                let text = text.trim();
                // Una letra suelta casi siempre es una mancha o un borde.
                if text.chars().filter(|c| c.is_alphanumeric()).count() < 2 {
                    return None;
                }
                let r = l.bounding_rect();
                Some(Line { text: text.to_string(), left: r.left(), top: r.top(), height: r.height().max(1) })
            })
            .collect();
        Some(join(&mut found))
    }
}

struct Line {
    text: String,
    left: i32,
    top: i32,
    height: i32,
}

/// Junta las líneas: de arriba abajo; una palabra cortada con guion al final de
/// la línea se pega; un hueco grande o una sangría empiezan párrafo.
fn join(lines: &mut [Line]) -> String {
    lines.sort_by_key(|l| (l.top, l.left));
    if lines.is_empty() {
        return String::new();
    }
    let mut heights: Vec<i32> = lines.iter().map(|l| l.height).collect();
    heights.sort_unstable();
    let typical = heights[heights.len() / 2] as f32;
    let mut lefts: Vec<i32> = lines.iter().map(|l| l.left).collect();
    lefts.sort_unstable();
    let margin = lefts[lefts.len() / 4];
    let mut out = String::new();
    let mut prev: Option<&Line> = None;
    for l in lines.iter() {
        if let Some(p) = prev {
            let gap = (l.top - p.top) as f32;
            let indent = (l.left - margin) as f32 > typical * 1.2;
            if gap > typical * 2.2 || indent {
                out.push_str("\n\n");
            } else if out.ends_with('-') && l.text.chars().next().is_some_and(char::is_lowercase) {
                out.pop();
            } else {
                out.push(' ');
            }
        }
        out.push_str(&l.text);
        prev = Some(l);
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn line(text: &str, left: i32, top: i32) -> Line {
        Line { text: text.into(), left, top, height: 20 }
    }

    #[test]
    fn junta_lineas_parrafos_y_guiones() {
        let mut l = vec![
            line("y siguio la pala-", 50, 40),
            line("Era una vez un", 50, 10),
            line("bra entera.", 50, 70),
            line("Otro parrafo.", 90, 100),
        ];
        assert_eq!(join(&mut l), "Era una vez un y siguio la palabra entera.\n\nOtro parrafo.");
    }

    #[test]
    fn lee_una_imagen_si_estan_los_modelos() {
        let dir = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../android/assets/ocr");
        let (Ok(d), Ok(r)) = (std::fs::read(dir.join("text-detection.onnx")), std::fs::read(dir.join("text-recognition.onnx"))) else {
            return;
        };
        let reader = Reader::open(d, r).expect("modelos");
        let Ok(img) = std::fs::read(dir.join("../../../native/models/prueba.png")) else { return };
        let img = image::load_from_memory(&img).unwrap().into_rgba8();
        let text = reader.read(img.as_raw(), img.width(), img.height()).unwrap();
        println!("{text}");
        assert!(text.to_lowercase().contains("libro"), "{text}");
    }
}
