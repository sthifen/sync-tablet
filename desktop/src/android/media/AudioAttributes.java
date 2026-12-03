package android.media;

/** Lo mínimo para construir un SoundPool. */
public class AudioAttributes {
    public static final int USAGE_ASSISTANCE_SONIFICATION = 13, CONTENT_TYPE_SONIFICATION = 4;

    public static class Builder {
        public Builder setUsage(int u) { return this; }
        public Builder setContentType(int c) { return this; }
        public AudioAttributes build() { return new AudioAttributes(); }
    }
}
