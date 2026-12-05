package ar.calex.desk;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

/** La voz del robot: melodías cortas de onda cuadrada, como las consolas viejas. */
final class Pip {
    private static final int HZ = 22050;

    /** Pares de nota (en hercios) y duración (en milisegundos). */
    private static int[] melodia(int gesto) {
        switch (gesto) {
            case Cara.RISA: return new int[] { 660, 60, 880, 60, 660, 60, 880, 60, 1100, 90 };
            case Cara.GUINO: return new int[] { 880, 50, 1320, 90 };
            case Cara.AMOR: return new int[] { 523, 90, 659, 90, 784, 90, 1047, 180 };
            case Cara.SORPRESA: return new int[] { 440, 50, 1400, 140 };
            case Cara.ENOJO: return new int[] { 160, 120, 120, 200 };
            case Cara.MAREO: return new int[] { 900, 70, 750, 70, 620, 70, 500, 70, 400, 160 };
            case Cara.FIESTA: return new int[] { 523, 110, 523, 60, 659, 110, 784, 110, 1047, 260 };
            default: return new int[] { 784, 70, 988, 110 };
        }
    }

    /** En una llamada no hace ruido. */
    static boolean mudo;

    static void tocar(int gesto) {
        if (mudo) return;
        int[] m = melodia(gesto);
        int total = 0;
        for (int i = 1; i < m.length; i += 2) total += HZ * m[i] / 1000;
        short[] s = new short[total];
        int k = 0;
        for (int i = 0; i < m.length; i += 2) {
            int n = HZ * m[i + 1] / 1000;
            for (int j = 0; j < n; j++) s[k++] = (short) (((long) j * m[i] * 2 / HZ) % 2 == 0 ? 4200 * (n - j) / n : -4200 * (n - j) / n);
        }
        AudioTrack t = new AudioTrack.Builder()
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(HZ).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(total * 2).build();
        t.write(s, 0, total);
        t.play();
        new Handler(Looper.getMainLooper()).postDelayed(t::release, total * 1000L / HZ + 300);
    }
}
