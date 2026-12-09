package ar.calex.desk;

import android.content.Context;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;

/** Apartados que se pasan con el dedo. Siguen al dedo, se frenan en los bordes y se pueden agarrar en pleno movimiento. */
final class Paginas extends ViewGroup {
    interface Oyente {
        void pagina(int i);
    }

    private final Resorte r = new Resorte(0.38f, 0.92f, 0.0006f, this::colocar);
    private final int holgura;
    private final Oyente oyente;
    private float bajadaX, bajadaY, inicio;
    private boolean arrastra;
    private final List<View> orden = new ArrayList<>();
    private int lugar;
    private VelocityTracker rastro;

    Paginas(Context c, Oyente o) {
        super(c);
        oyente = o;
        holgura = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    /** Número fijo del apartado que se ve, sin importar en qué orden están. */
    int pagina() { return indexOfChild(orden.get(lugar)); }

    int cuantos() { return orden.size(); }

    int lugarActual() { return lugar; }

    /** El apartado que está en ese lugar al deslizar, empezando por 1; -1 si no hay. */
    int enLugar(int n) { return n < 1 || n > orden.size() ? -1 : indexOfChild(orden.get(n - 1)); }

    /** Al apartado de al lado. */
    void correr(int d) { if (lugar + d >= 0 && lugar + d < orden.size()) ir(indexOfChild(orden.get(lugar + d)), true); }

    void agregar(View v, boolean visible) {
        addView(v);
        if (visible) orden.add(v);
    }

    boolean esta(int id) { return orden.contains(getChildAt(id)); }

    /** Aparece o desaparece un apartado sin mover el que se está mirando. */
    void aparecer(int id, int donde) {
        if (esta(id)) return;
        orden.add(donde, getChildAt(id));
        if (lugar >= donde) r.poner(++lugar); else colocar(r.x);
    }

    void desaparecer(int id) {
        int i = orden.indexOf(getChildAt(id));
        if (i < 0) return;
        boolean era = i == lugar;
        orden.remove(i);
        if (era) lugar = 0; else if (lugar > i) lugar--;
        r.poner(lugar);
        if (era) oyente.pagina(pagina());
    }

    void ir(int id, boolean suave) {
        int i = orden.indexOf(getChildAt(id));
        if (i < 0) return;
        boolean cambia = i != lugar;
        lugar = i;
        if (suave && getWidth() > 0) r.ir(i); else r.poner(i);
        if (cambia) oyente.pagina(id);
    }

    private void colocar(float p) {
        int w = getWidth();
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int en = orden.indexOf(v);
            float d = en < 0 ? 9 : en - p;
            v.setVisibility(Math.abs(d) < 1 ? VISIBLE : INVISIBLE);
            v.setTranslationX(d * w);
        }
    }

    @Override protected void onMeasure(int w, int h) {
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(h), MeasureSpec.EXACTLY));
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
    }

    @Override protected void onLayout(boolean c, int l, int t, int rr, int b) {
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).layout(0, 0, rr - l, b - t);
        if (c) colocar(r.x);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            bajadaX = e.getX();
            bajadaY = e.getY();
            arrastra = false;
            if (r.anda() && Math.abs(r.x - r.meta) > 0.04f) { agarrar(e); return true; }
        } else if (a == MotionEvent.ACTION_MOVE) {
            float dx = Math.abs(e.getX() - bajadaX), dy = Math.abs(e.getY() - bajadaY);
            if (dx > holgura * 1.3f && dx > dy * 1.2f) { agarrar(e); return true; }
        }
        return false;
    }

    private void agarrar(MotionEvent e) {
        arrastra = true;
        r.parar();
        inicio = r.x * getWidth() + e.getX();
        if (rastro == null) rastro = VelocityTracker.obtain(); else rastro.clear();
        rastro.addMovement(e);
        getParent().requestDisallowInterceptTouchEvent(true);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_MOVE) {
            if (!arrastra) {
                if (Math.abs(e.getX() - bajadaX) < holgura * 1.3f) return true;
                agarrar(e);
            }
            rastro.addMovement(e);
            float p = (inicio - e.getX()) / getWidth(), max = orden.size() - 1;
            if (p < 0) p = -goma(-p); else if (p > max) p = max + goma(p - max);
            r.x = p;
            colocar(p);
        } else if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && arrastra) {
            arrastra = false;
            rastro.addMovement(e);
            rastro.computeCurrentVelocity(1000);
            float v = a == MotionEvent.ACTION_UP ? -rastro.getXVelocity() / getWidth() : 0;
            int destino = Math.round(r.x + v * 0.22f);
            destino = Math.max(lugar - 1, Math.min(lugar + 1, Math.max(0, Math.min(orden.size() - 1, destino))));
            boolean cambia = destino != lugar;
            lugar = destino;
            r.ir(destino, v);
            if (cambia) { Estilo.toque(this); oyente.pagina(pagina()); }
        }
        return true;
    }

    private static float goma(float x) { return (1 - 1 / (x * 0.55f + 1)); }
}
