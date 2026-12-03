package android.speech.tts;

import android.content.Context;
import android.os.Bundle;
import java.util.Locale;

/**
 * En el escritorio la voz la pone Linux: speech-dispatcher (`spd-say`), que
 * traen casi todas las distribuciones. Sin él, el motor dice que no hay voz.
 * Habla una frase a la vez y avisa al terminarla, como en Android (sin el
 * aviso de cada palabra).
 */
public class TextToSpeech {
    public static final int SUCCESS = 0, ERROR = -1, QUEUE_FLUSH = 0, QUEUE_ADD = 1;
    public static final int LANG_AVAILABLE = 0, LANG_MISSING_DATA = -1, LANG_NOT_SUPPORTED = -2;

    public interface OnInitListener {
        void onInit(int status);
    }

    private UtteranceProgressListener listener;
    private Process current;
    private String lang = "es";
    private float rate = 1f;
    private final boolean ok;

    public TextToSpeech(Context c, OnInitListener init) {
        ok = available();
        int status = ok ? SUCCESS : ERROR;
        javax.swing.SwingUtilities.invokeLater(() -> init.onInit(status));
    }

    private static boolean available() {
        for (String dir : System.getenv().getOrDefault("PATH", "/usr/bin").split(":")) {
            if (new java.io.File(dir, "spd-say").canExecute()) return true;
        }
        return false;
    }

    public int setLanguage(Locale l) {
        lang = l == null ? "es" : l.getLanguage();
        return ok ? LANG_AVAILABLE : LANG_NOT_SUPPORTED;
    }

    public int setSpeechRate(float r) {
        rate = r;
        return SUCCESS;
    }

    public void setOnUtteranceProgressListener(UtteranceProgressListener l) {
        listener = l;
    }

    public synchronized int speak(CharSequence text, int queueMode, Bundle params, String id) {
        if (!ok) return ERROR;
        stop();
        int spdRate = Math.max(-100, Math.min(100, Math.round((rate - 1f) * 100)));
        ProcessBuilder pb = new ProcessBuilder("spd-say", "-w", "-l", lang, "-r", String.valueOf(spdRate), text.toString());
        pb.redirectErrorStream(true);
        try {
            Process p = pb.start();
            current = p;
            UtteranceProgressListener l = listener;
            if (l != null) l.onStart(id);
            new Thread(() -> {
                try {
                    p.waitFor();
                } catch (InterruptedException ignored) {
                    return;
                }
                boolean done;
                synchronized (this) {
                    done = current == p;
                    if (done) current = null;
                }
                if (done && l != null) l.onDone(id);
            }).start();
            return SUCCESS;
        } catch (java.io.IOException e) {
            return ERROR;
        }
    }

    public synchronized int stop() {
        Process p = current;
        current = null;
        if (p != null) p.destroy();
        try {
            new ProcessBuilder("spd-say", "-C").start();
        } catch (java.io.IOException ignored) {
        }
        return SUCCESS;
    }

    public int isLanguageAvailable(Locale l) {
        return ok ? LANG_AVAILABLE : LANG_NOT_SUPPORTED;
    }

    /** En el escritorio no se listan voces: habla la de speech-dispatcher para el idioma. */
    public java.util.Set<Voice> getVoices() {
        return new java.util.HashSet<>();
    }

    public int setVoice(Voice v) {
        if (v != null && v.getLocale() != null) lang = v.getLocale().getLanguage();
        return SUCCESS;
    }

    public void shutdown() {
        stop();
    }
}
