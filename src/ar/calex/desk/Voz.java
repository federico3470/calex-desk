package ar.calex.desk;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Escucha y habla con los motores de voz del celular. */
final class Voz {
    interface Oyente {
        void parcial(String s);
        /** Volumen de la voz, para animar. */
        default void nivel(float v) { }
        /** texto vacío: no se entendió nada. */
        void listo(String texto, String error);
    }

    private final Context c;
    private final Handler hilo = new Handler(Looper.getMainLooper());
    private SpeechRecognizer oido;
    private TextToSpeech boca;
    private Runnable alCallar;
    private Oyente oyente;

    private final Oreja oreja;
    private final Runnable libre;

    /** libre: se llama cada vez que termina de escuchar o de hablar. */
    Voz(Context c, Runnable libre) {
        this.c = c;
        this.libre = libre;
        oreja = new Oreja(c);
    }

    /** Nunca el reconocedor de Calex: si Calex es el asistente, Android lo pondría por defecto y no escucharía nadie. */
    private SpeechRecognizer crear() {
        ComponentName elegido = null;
        for (ResolveInfo r : c.getPackageManager().queryIntentServices(new Intent("android.speech.RecognitionService"), 0)) {
            if (r.serviceInfo.packageName.startsWith("com.calex")) continue;
            if (elegido == null || r.serviceInfo.packageName.startsWith("com.google.android")) elegido = new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name);
        }
        return elegido == null ? null : SpeechRecognizer.createSpeechRecognizer(c, elegido);
    }

    void escuchar(Oyente o) {
        callar();
        parar();
        noVigilar();
        oido = crear();
        if (oido == null) { o.listo("", "Este celular no tiene un servicio de dictado. Instalá la app de Google."); return; }
        oyente = o;
        oido.setRecognitionListener(new RecognitionListener() {
            @Override public void onPartialResults(Bundle b) { String s = texto(b); if (!s.isEmpty() && oyente != null) oyente.parcial(s); }
            @Override public void onResults(Bundle b) { terminar(texto(b), null); }
            @Override public void onError(int e) {
                boolean nada = e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
                terminar("", nada ? null : e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "Falta el permiso del micrófono." : "El dictado no respondió. Probá de nuevo.");
            }
            @Override public void onReadyForSpeech(Bundle b) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float v) { if (oyente != null) oyente.nivel(v); }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int t, Bundle b) { }
        });
        oido.startListening(pedido());
    }

    private static String texto(Bundle b) {
        ArrayList<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return l == null || l.isEmpty() || l.get(0) == null ? "" : l.get(0).trim();
    }

    private void terminar(String s, String error) {
        Oyente o = oyente;
        parar();
        if (o != null) o.listo(s, error);
        hilo.post(libre);
    }

    // ---------- «Hey Calex» ----------

    /** Queda atento al llamado y a las órdenes del robot. */
    void vigilar(IntConsumer l) { oreja.empezar(l); }

    void noVigilar() { oreja.parar(); }

    private static Intent pedido() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-AR")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
    }

    void parar() {
        oyente = null;
        if (oido != null) oido.destroy();
        oido = null;
    }

    /** Habla o escucha en este momento. */
    boolean ocupada() { return oido != null || (boca != null && boca.isSpeaking()) || alCallar != null; }

    void decir(String s, Runnable fin) {
        noVigilar(); // si no, se escucharía a sí mismo
        alCallar = fin;
        String dicho = s.replaceAll("```[\\s\\S]*?(```|$)", " ").replaceAll("https?://\\S+", "").replaceAll("[*_#`>|]", "").trim();
        if (dicho.isEmpty()) { callado(); return; }
        if (dicho.length() > 3500) dicho = dicho.substring(0, 3500);
        String t = dicho;
        if (Pip.mudo) { hilo.postDelayed(leido, Math.min(15000, 2000 + t.length() * 55L)); return; } // da tiempo a leerlo
        if (boca != null) { boca.speak(t, TextToSpeech.QUEUE_FLUSH, null, "calex"); return; }
        boca = new TextToSpeech(c, ok -> hilo.post(() -> {
            if (ok != TextToSpeech.SUCCESS || boca == null) { boca = null; callado(); return; }
            boca.setLanguage(new Locale("es", "AR"));
            boca.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { hilo.post(Voz.this::callado); }
                @Override public void onError(String id) { hilo.post(Voz.this::callado); }
                @Override public void onStop(String id, boolean cortado) { hilo.post(libre); }
            });
            boca.speak(t, TextToSpeech.QUEUE_FLUSH, null, "calex");
        }));
    }

    private final Runnable leido = this::callado;

    private void callado() {
        Runnable r = alCallar;
        alCallar = null;
        if (r != null) r.run();
        hilo.post(libre);
    }

    void callar() {
        hilo.removeCallbacks(leido);
        alCallar = null;
        if (boca != null) boca.stop();
    }

    void cerrar() {
        noVigilar();
        parar();
        callar();
        if (boca != null) boca.shutdown();
        boca = null;
    }
}
