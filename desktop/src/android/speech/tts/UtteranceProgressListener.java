package android.speech.tts;

/** Avisos del motor de voz: empieza, termina, falla y (en Android) cada palabra. */
public abstract class UtteranceProgressListener {
    public abstract void onStart(String utteranceId);

    public abstract void onDone(String utteranceId);

    @Deprecated
    public abstract void onError(String utteranceId);

    public void onError(String utteranceId, int errorCode) {
        onError(utteranceId);
    }

    public void onRangeStart(String utteranceId, int start, int end, int frame) {
    }

    public void onStop(String utteranceId, boolean interrupted) {
    }
}
