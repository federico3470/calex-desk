package ar.calex.desk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

/**
 * El cursor de la PC cuando baja del monitor al celular. Maneja solo Calex Desk: Android no deja tocar otras apps.
 * Recorrido se encarga de que se vea parejo aunque el Bluetooth entregue los movimientos a los tirones.
 */
final class Puntero extends View implements Choreographer.FrameCallback {
    private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path flecha = new Path();
    private final Principal p;
    private final Recorrido camino = new Recorrido();
    private float x, y; // dónde está de verdad, que es donde hace clic
    private boolean apretado, anda;
    private long bajada, despierto;

    Puntero(Context c) {
        super(c);
        p = (Principal) c;
        float u = getResources().getDisplayMetrics().density;
        float[] f = { 0, 0, 0, 17, 4, 13.4f, 6.8f, 19.6f, 9.6f, 18.3f, 6.9f, 12.3f, 12.2f, 12 };
        flecha.moveTo(0, 0);
        for (int i = 2; i < f.length; i += 2) flecha.lineTo(f[i] * u * 1.3f, f[i + 1] * u * 1.3f);
        flecha.close();
        setLayerType(LAYER_TYPE_HARDWARE, null); // moverlo no obliga a redibujarlo
        setVisibility(GONE);
    }

    @Override protected void onDraw(Canvas c) {
        float u = getResources().getDisplayMetrics().density;
        q.setStrokeJoin(Paint.Join.ROUND);
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(2.6f * u);
        q.setColor(0xFF000000);
        c.translate(2 * u, 2 * u);
        c.drawPath(flecha, q);
        q.setStyle(Paint.Style.FILL);
        q.setColor(0xFFFFFFFF);
        c.drawPath(flecha, q);
    }

    private void seguir() {
        if (anda) return;
        anda = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override public void doFrame(long ns) {
        boolean sigue = camino.mostrar(ns / 1e6);
        setTranslationX(Math.round(camino.x)); // en píxeles enteros no titila
        setTranslationY(Math.round(camino.y));
        anda = sigue && getVisibility() == VISIBLE;
        if (anda) Choreographer.getInstance().postFrameCallback(this);
    }

    private void tocar(int accion) {
        long ya = SystemClock.uptimeMillis();
        if (accion == MotionEvent.ACTION_DOWN) bajada = ya;
        MotionEvent e = MotionEvent.obtain(bajada, ya, accion, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        p.dispatchTouchEvent(e);
        e.recycle();
    }

    void salir() {
        if (apretado) { apretado = false; tocar(MotionEvent.ACTION_CANCEL); }
        setVisibility(GONE);
    }

    private void mover(float dx, float dy, float hecho) {
        View raiz = (View) getParent();
        double ya = System.nanoTime() / 1e6;
        float k = raiz.getWidth() / 960f;
        dx *= k;
        dy *= k;
        y += dy;
        x = Math.max(0, Math.min(raiz.getWidth() - 1, x + dx));
        if (y < 0 && !apretado) {
            p.central.aPc("s " + x / raiz.getWidth());
            salir();
            return;
        }
        y = Math.max(0, Math.min(raiz.getHeight() - 1, y));
        camino.punto(hecho > 0 ? hecho : ya, ya, x, y);
        if (apretado) tocar(MotionEvent.ACTION_MOVE);
        seguir();
    }

    private void rueda(float pasos) {
        MotionEvent.PointerProperties pp = new MotionEvent.PointerProperties();
        MotionEvent.PointerCoords pc = new MotionEvent.PointerCoords();
        pc.x = x;
        pc.y = y;
        pc.setAxisValue(MotionEvent.AXIS_VSCROLL, pasos);
        long ya = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(ya, ya, MotionEvent.ACTION_SCROLL, 1, new MotionEvent.PointerProperties[] { pp }, new MotionEvent.PointerCoords[] { pc }, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        p.dispatchGenericMotionEvent(e);
        e.recycle();
    }

    /** «e fracción» entra · «m dx dy hora» mueve · «b 1/0» botón · «w pasos» rueda · «a» atrás · «x» sale. */
    void orden(String s) {
        String[] t = s.split(" ");
        float[] n = new float[3];
        try { for (int i = 1; i < Math.min(4, t.length); i++) n[i - 1] = Float.parseFloat(t[i]); } catch (NumberFormatException e) { return; }
        char o = t[0].isEmpty() ? ' ' : t[0].charAt(0);
        if (o == 'e') {
            x = ((View) getParent()).getWidth() * Math.max(0, Math.min(1, n[0]));
            y = 1;
            camino.empezar(x, y);
            setTranslationX(x);
            setTranslationY(y);
            bringToFront();
            setVisibility(VISIBLE);
            seguir();
        }
        if (getVisibility() != VISIBLE) return;
        long ya = SystemClock.uptimeMillis();
        if (ya - despierto > 800) { despierto = ya; p.despertarPantalla(); } // la pantalla, a su frecuencia máxima
        if (o == 'm') mover(n[0], n[1], n[2]);
        else if (o == 'b' && apretado != (n[0] > 0)) {
            apretado = n[0] > 0;
            tocar(apretado ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP);
        } else if (o == 'w') rueda(n[0]);
        else if (o == 'a') p.onBackPressed();
        else if (o == 'x') salir();
    }
}
