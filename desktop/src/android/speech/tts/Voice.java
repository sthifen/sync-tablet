package android.speech.tts;

import java.util.Locale;

/** Una voz del motor: nombre, idioma y si necesita internet. */
public class Voice {
    private final String name;
    private final Locale locale;
    private final boolean network;

    public Voice(String name, Locale locale, int quality, int latency, boolean requiresNetwork, java.util.Set<String> features) {
        this.name = name;
        this.locale = locale;
        this.network = requiresNetwork;
    }

    public String getName() { return name; }
    public Locale getLocale() { return locale; }
    public boolean isNetworkConnectionRequired() { return network; }
    public java.util.Set<String> getFeatures() { return new java.util.HashSet<>(); }
}
