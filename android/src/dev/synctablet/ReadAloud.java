package dev.synctablet;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Leer en voz alta un cuaderno: junta lo que está escrito con letras (cuadros de
 * texto, texto con formato, el texto de un PDF importado) en orden de lectura,
 * lo parte en frases y las va diciendo con las voces de la tablet (sin internet).
 * Avisa qué frase y qué palabra suenan, para resaltarlas.
 */
final class ReadAloud {
    /** Una frase y de dónde sale: la página y el cuadro de texto (null: el texto del PDF). */
    static final class Sentence {
        final int page;
        final String itemId;
        final String text;

        Sentence(int page, String itemId, String text) {
            this.page = page;
            this.itemId = itemId;
            this.text = text;
        }
    }

    interface Host {
        /** Empieza a sonar la frase `index`. */
        void onSentence(int index, Sentence s);

        /** Suena la palabra que va de `start` a `end` en la frase actual. */
        void onWord(int start, int end);

        /** Se pausó, siguió o terminó. */
        void onState(boolean playing);

        /** No hay voz en español instalada (o ninguna). */
        void onNoVoice();

        /** El motor está listo (ya se pueden listar idiomas y voces). */
        default void onReady() {
        }
    }

    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?…:;])\\s+|\\n+");
    static final float[] SPEEDS = {0.8f, 1f, 1.2f, 1.5f, 2f};

    private final TextToSpeech tts;
    private final Host host;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean ready, wantPlay;
    private final ArrayList<Sentence> list = new ArrayList<>();
    private int at;
    private boolean playing;
    private float speed = 1f;
    /** Faltan frases por llegar (se está leyendo una página escaneada); `waiting`: ya se dijo todo lo que había. */
    private boolean more, waiting;

    ReadAloud(Context c, Host host) {
        this.host = host;
        tts = new TextToSpeech(c.getApplicationContext(), this::onInit);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) {
            }

            @Override
            public void onDone(String id) {
                main.post(() -> {
                    if (!playing || !id.equals("s" + at)) return;
                    at++;
                    if (at >= list.size() && more) {
                        waiting = true;
                    } else if (at >= list.size()) {
                        playing = false;
                        at = Math.max(0, list.size() - 1);
                        host.onState(false);
                    } else {
                        speakCurrent();
                    }
                });
            }

            @Override
            @Deprecated
            public void onError(String id) {
                main.post(() -> onDone(id));
            }

            @Override
            public void onRangeStart(String id, int start, int end, int frame) {
                main.post(() -> {
                    if (id.equals("s" + at)) host.onWord(start, end);
                });
            }
        });
    }

    /** Idiomas que se ofrecen (los que la tablet tenga instalados): {etiqueta, idioma, país}. */
    static final String[][] LANGUAGES = {
        {"Español (México)", "es", "MX"}, {"Español (España)", "es", "ES"}, {"Español (Estados Unidos)", "es", "US"},
        {"English (US)", "en", "US"}, {"English (UK)", "en", "GB"}, {"Português (Brasil)", "pt", "BR"},
        {"Français", "fr", "FR"}, {"Italiano", "it", "IT"}, {"Deutsch", "de", "DE"}};

    private Locale locale = new Locale("es", "MX");
    private String voiceName;

    /** Idioma y voz a usar (los guarda quien llama); se aplican ya si el motor está listo. */
    void setVoice(Locale l, String voice) {
        locale = l;
        voiceName = voice;
        if (ready) applyVoice();
    }

    private int applyVoice() {
        int r = tts.setLanguage(locale);
        if (voiceName != null) {
            for (android.speech.tts.Voice v : voices()) if (v.getName().equals(voiceName)) tts.setVoice(v);
        }
        return r;
    }

    /** Los idiomas de la lista que la tablet sabe decir. */
    ArrayList<String[]> languages() {
        ArrayList<String[]> out = new ArrayList<>();
        for (String[] l : LANGUAGES) {
            try {
                if (tts.isLanguageAvailable(new Locale(l[1], l[2])) >= TextToSpeech.LANG_AVAILABLE) out.add(l);
            } catch (RuntimeException ignored) {
                // Un motor que falla al preguntar: ese idioma no se ofrece.
            }
        }
        return out;
    }

    /** Las voces de un idioma (acentos y timbres distintos), las que no piden internet primero. */
    ArrayList<android.speech.tts.Voice> voicesFor(Locale l) {
        ArrayList<android.speech.tts.Voice> out = new ArrayList<>();
        for (android.speech.tts.Voice v : voices()) {
            Locale vl = v.getLocale();
            if (vl != null && vl.getLanguage().equals(l.getLanguage()) && (l.getCountry().isEmpty() || l.getCountry().equalsIgnoreCase(vl.getCountry()))) out.add(v);
        }
        out.sort((a, b) -> Boolean.compare(a.isNetworkConnectionRequired(), b.isNetworkConnectionRequired()));
        return out;
    }

    private java.util.Set<android.speech.tts.Voice> voices() {
        try {
            java.util.Set<android.speech.tts.Voice> v = tts.getVoices();
            return v == null ? new java.util.HashSet<>() : v;
        } catch (RuntimeException e) {
            return new java.util.HashSet<>();
        }
    }

    boolean isReady() {
        return ready;
    }

    private void onInit(int status) {
        if (status != TextToSpeech.SUCCESS) {
            host.onNoVoice();
            return;
        }
        int r = applyVoice();
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) r = tts.setLanguage(new Locale("es"));
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            host.onNoVoice();
            return;
        }
        ready = true;
        host.onReady();
        tts.setSpeechRate(speed);
        if (wantPlay) speakCurrent();
    }

    /** Las frases desde la página `fromPage`, empezando por lo que está a la altura `fromY` o más abajo. */
    static ArrayList<Sentence> collect(List<Ink.Page> pages, int fromPage, float fromY) {
        return collect(pages, fromPage, pages.size(), fromY);
    }

    /** Lo mismo, solo hasta antes de la página `toPage`. */
    static ArrayList<Sentence> collect(List<Ink.Page> pages, int fromPage, int toPage, float fromY) {
        ArrayList<Sentence> out = new ArrayList<>();
        for (int i = Math.max(0, fromPage); i < Math.min(toPage, pages.size()); i++) {
            Ink.Page p = pages.get(i);
            ArrayList<Ink.Item> texts = new ArrayList<>();
            for (Ink.Item it : p.items) {
                if (it.isImage() || it.isTable() || it.text == null || it.text.trim().isEmpty()) continue;
                if (i == fromPage && it.y + 30 < fromY) continue;
                texts.add(it);
            }
            // En orden de lectura: de arriba abajo y, en la misma altura, de izquierda a derecha.
            texts.sort((a, b) -> Math.abs(a.y - b.y) < 20 ? Float.compare(a.x, b.x) : Float.compare(a.y, b.y));
            for (Ink.Item it : texts) split(out, i, it.id, it.text);
            if (p.bgText != null && !(i == fromPage && fromY > 40)) split(out, i, null, p.bgText);
        }
        return out;
    }

    private static void split(ArrayList<Sentence> out, int page, String item, String text) {
        for (String part : SENTENCE_END.split(text)) {
            String t = part.trim();
            // Algo que se pueda decir: con al menos una letra o un número.
            if (t.isEmpty() || !t.matches("(?s).*[\\p{L}\\p{N}].*")) continue;
            out.add(new Sentence(page, item, t));
        }
    }

    boolean isPlaying() {
        return playing;
    }

    int size() {
        return list.size();
    }

    int index() {
        return at;
    }

    float speed() {
        return speed;
    }

    /** Empieza a leer estas frases desde la primera. `more`: llegarán más con `append`. */
    void start(List<Sentence> sentences, boolean more) {
        list.clear();
        list.addAll(sentences);
        at = 0;
        this.more = more;
        waiting = false;
        play();
    }

    void start(List<Sentence> sentences) {
        start(sentences, false);
    }

    /** Frases nuevas al final (de una página recién leída); si se estaba esperando, sigue. */
    void append(List<Sentence> sentences) {
        list.addAll(sentences);
        if (waiting && playing && at < list.size()) {
            waiting = false;
            speakCurrent();
        }
    }

    /** Ya no llegan más frases: si se estaba esperando, termina. */
    void finish() {
        more = false;
        if (waiting) {
            waiting = false;
            playing = false;
            at = Math.max(0, list.size() - 1);
            host.onState(false);
        }
    }

    /** ¿Ya dijo todo lo que hay y espera la página que se está leyendo? */
    boolean isWaiting() {
        return waiting;
    }

    void play() {
        if (list.isEmpty() && !more) return;
        playing = true;
        wantPlay = true;
        host.onState(true);
        if (at >= list.size()) {
            waiting = true;
            return;
        }
        if (ready) speakCurrent();
    }

    void pause() {
        playing = false;
        wantPlay = false;
        waiting = false;
        tts.stop();
        host.onState(false);
    }

    void next() {
        if (at + 1 < list.size()) jump(at + 1);
    }

    void previous() {
        jump(Math.max(0, at - 1));
    }

    private void jump(int i) {
        if (i >= list.size()) return;
        at = i;
        waiting = false;
        if (playing) speakCurrent();
        else host.onSentence(at, list.get(at));
    }

    /** Siguiente velocidad de la lista (vuelve a empezar al final); sigue en la misma frase. */
    float cycleSpeed() {
        int k = 0;
        for (int i = 0; i < SPEEDS.length; i++) if (Math.abs(SPEEDS[i] - speed) < 0.01f) k = i;
        speed = SPEEDS[(k + 1) % SPEEDS.length];
        tts.setSpeechRate(speed);
        if (playing) speakCurrent();
        return speed;
    }

    private void speakCurrent() {
        if (at < 0 || at >= list.size()) return;
        Sentence s = list.get(at);
        host.onSentence(at, s);
        tts.speak(s.text, TextToSpeech.QUEUE_FLUSH, null, "s" + at);
    }

    void shutdown() {
        playing = false;
        tts.stop();
        tts.shutdown();
    }
}
