package ar.calex.desk;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.AssetManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.IntConsumer;
import org.json.JSONException;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

/**
 * Oído siempre atento: reconoce solo «Hey Calex» y las órdenes del robot, dentro del celular y sin internet.
 * No corta la música ni guarda audio. En silencio no gasta casi nada, porque no le pasa el sonido al reconocedor.
 */
final class Oreja {
    private static final int HZ = 16000, TROZO = 1600; // una décima de segundo
    private static final String MARCA = "listo-es-0.42";
    private static Model modelo;

    private final Context c;
    private final Handler hilo = new Handler(Looper.getMainLooper());
    private volatile Tanda tanda;

    Oreja(Context c) { this.c = c.getApplicationContext(); }

    boolean atenta() { return tanda != null; }

    void empezar(IntConsumer alOir) {
        if (tanda != null) return;
        tanda = new Tanda(alOir);
        tanda.start();
    }

    /** Suelta el micrófono antes de volver, para que lo pueda usar el dictado. */
    void parar() {
        Tanda t = tanda;
        tanda = null;
        if (t == null) return;
        t.sigue = false;
        t.interrupt();
        try { t.join(350); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    /** El idioma viaja sin carpetas: «voz~am~final.mdl» es «am/final.mdl». */
    private static void copiar(AssetManager a, File d) throws IOException {
        String[] l = a.list("");
        if (l != null) for (String n : l) {
            if (!n.startsWith("voz~")) continue;
            File f = new File(d, n.substring(4).replace('~', '/'));
            if (!f.getParentFile().isDirectory() && !f.getParentFile().mkdirs()) throw new IOException("sin lugar");
            try (InputStream in = a.open(n); OutputStream o = new FileOutputStream(f)) {
                byte[] b = new byte[65536];
                for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k);
            }
        }
    }

    /** La primera vez descomprime el idioma, que ocupa unos 60 MB. */
    private static synchronized Model cargar(Context c) throws IOException {
        if (modelo != null) return modelo;
        File d = new File(c.getFilesDir(), "modelo"), marca = new File(d, MARCA);
        if (!marca.exists()) {
            copiar(c.getAssets(), d);
            new FileOutputStream(marca).close();
        }
        return modelo = new Model(d.getPath());
    }

    private final class Tanda extends Thread {
        private final IntConsumer alOir;
        volatile boolean sigue = true;

        Tanda(IntConsumer alOir) {
            super("oreja");
            this.alOir = alOir;
        }

        @Override public void run() {
            while (sigue) {
                try {
                    escuchar();
                } catch (IOException | RuntimeException | UnsatisfiedLinkError e) {
                    android.util.Log.w("CalexDesk", "oreja", e);
                    if (e instanceof UnsatisfiedLinkError) return; // este celular no puede usar el motor
                }
                // el micrófono estaba ocupado: se vuelve a intentar
                if (sigue) try { Thread.sleep(3000); } catch (InterruptedException e) { return; }
            }
        }

        @SuppressLint("MissingPermission") // lo comprueba quien la enciende
        private void escuchar() throws IOException {
            Model m = cargar(c);
            if (!sigue) return;
            AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(TROZO * 8, AudioRecord.getMinBufferSize(HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)));
            AcousticEchoCanceler eco = null;
            try (Recognizer r = new Recognizer(m, HZ, Ordenes.gramatica())) {
                if (mic.getState() != AudioRecord.STATE_INITIALIZED) return;
                if (AcousticEchoCanceler.isAvailable()) { // saca la música del propio celular
                    eco = AcousticEchoCanceler.create(mic.getAudioSessionId());
                    if (eco != null) eco.setEnabled(true);
                }
                mic.startRecording();
                oir(mic, r);
            } finally {
                if (eco != null) eco.release();
                mic.release();
            }
        }

        private void oir(AudioRecord mic, Recognizer r) throws IOException {
            short[][] previo = new short[4][TROZO];
            int vuelta = 0, quieto = 99, antes = Ordenes.NADA;
            double piso = 200;
            long desde = 0;
            while (sigue) {
                short[] b = previo[vuelta++ & 3];
                for (int n = 0; n < TROZO; ) {
                    int k = mic.read(b, n, TROZO - n);
                    if (k <= 0) throw new IOException("micrófono");
                    n += k;
                }
                double s = 0;
                for (short x : b) s += (double) x * x;
                double fuerza = Math.sqrt(s / TROZO);
                piso = fuerza < piso ? Math.max(20, fuerza) : piso * 1.004; // se acostumbra al ruido del lugar
                boolean dormia = quieto > 16;
                quieto = fuerza > Math.max(70, piso * 1.7) ? 0 : quieto + 1;
                if (quieto > 16) continue; // silencio
                if (dormia) {
                    r.reset();
                    for (int i = 0; i < 3; i++) r.acceptWaveForm(previo[vuelta + i & 3], TROZO); // lo justo anterior, para no perder el «hey»
                }
                boolean fin = r.acceptWaveForm(b, TROZO);
                String t;
                try { t = new JSONObject(fin ? r.getResult() : r.getPartialResult()).optString(fin ? "text" : "partial"); }
                catch (JSONException e) { t = ""; }
                int o = Ordenes.leer(t);
                long ya = System.currentTimeMillis();
                if (o != antes) { antes = o; desde = ya; }
                // después de «Hey Calex» espera un instante, por si sigue una orden para el robot
                if (o == Ordenes.NADA || !(fin || ya - desde > (o == Ordenes.LLAMADO ? 650 : 350))) continue;
                r.reset();
                antes = Ordenes.NADA;
                hilo.post(() -> { if (sigue) alOir.accept(o); });
            }
        }
    }
}
