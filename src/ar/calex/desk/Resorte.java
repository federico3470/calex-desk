package ar.calex.desk;

import android.view.Choreographer;

/** Resorte con los mismos parámetros que usa iOS (respuesta y amortiguación). Se puede interrumpir en cualquier momento. */
final class Resorte implements Choreographer.FrameCallback {
    interface Cambio { void a(float x); }

    float x, v, meta;
    private final float w, z, umbral;
    private final Cambio cambio;
    Runnable alLlegar;
    private boolean anda;
    private long antes;

    Resorte(float respuesta, float amortiguacion, float umbral, Cambio cambio) {
        w = (float) (2 * Math.PI / respuesta);
        z = amortiguacion;
        this.umbral = umbral;
        this.cambio = cambio;
    }

    boolean anda() { return anda; }

    void ir(float destino) { ir(destino, v); }

    void ir(float destino, float velocidad) {
        meta = destino;
        v = velocidad;
        if (!anda) {
            anda = true;
            antes = 0;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    void poner(float valor) {
        parar();
        x = meta = valor;
        v = 0;
        cambio.a(x);
    }

    void parar() {
        if (anda) Choreographer.getInstance().removeFrameCallback(this);
        anda = false;
    }

    @Override public void doFrame(long ahora) {
        if (!anda) return;
        float dt = antes == 0 ? 1 / 90f : Math.min(0.05f, (ahora - antes) / 1e9f);
        antes = ahora;
        int pasos = Math.max(1, (int) Math.ceil(dt * 500));
        float h = dt / pasos;
        for (int i = 0; i < pasos; i++) {
            v += (-w * w * (x - meta) - 2 * z * w * v) * h;
            x += v * h;
        }
        boolean llego = Math.abs(x - meta) < umbral && Math.abs(v) < umbral * 12;
        if (llego) {
            x = meta;
            v = 0;
            anda = false;
        } else {
            Choreographer.getInstance().postFrameCallback(this);
        }
        cambio.a(x);
        if (llego && alLlegar != null) alLlegar.run();
    }
}
