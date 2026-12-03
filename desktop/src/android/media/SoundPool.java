package android.media;

import java.io.File;
import java.util.HashMap;

/** En el escritorio: reproduce WAV cortos con javax.sound (sin mezcla ni prioridades). */
public class SoundPool {
    private final HashMap<Integer, File> sounds = new HashMap<>();
    private int next = 1;

    public static class Builder {
        public Builder setMaxStreams(int n) { return this; }
        public Builder setAudioAttributes(AudioAttributes a) { return this; }
        public SoundPool build() { return new SoundPool(); }
    }

    public int load(String path, int priority) {
        int id = next++;
        sounds.put(id, new File(path));
        return id;
    }

    public int play(int soundId, float left, float right, int priority, int loop, float rate) {
        File f = sounds.get(soundId);
        if (f == null) return 0;
        new Thread(() -> {
            try (javax.sound.sampled.AudioInputStream in = javax.sound.sampled.AudioSystem.getAudioInputStream(f)) {
                javax.sound.sampled.Clip clip = javax.sound.sampled.AudioSystem.getClip();
                clip.open(in);
                try {
                    javax.sound.sampled.FloatControl g = (javax.sound.sampled.FloatControl) clip.getControl(javax.sound.sampled.FloatControl.Type.MASTER_GAIN);
                    g.setValue(Math.max(g.getMinimum(), (float) (20 * Math.log10(Math.max(0.001, (left + right) / 2)))));
                } catch (IllegalArgumentException ignored) {
                }
                clip.start();
            } catch (Exception ignored) {
                // Sin salida de audio: en silencio.
            }
        }).start();
        return 1;
    }

    public void release() { sounds.clear(); }
}
