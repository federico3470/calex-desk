package ar.calex.desk;

import android.content.Context;
import android.util.SparseArray;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayDeque;

/** Lista larga que solo crea las filas visibles. Va dentro de un Rollo. */
final class Filas extends ViewGroup {
    interface Fuente {
        int cantidad();
        View crear();
        void llenar(View v, int i);
    }

    private final Fuente fuente;
    private final int alto, pie;
    private final SparseArray<View> vivas = new SparseArray<>();
    private final ArrayDeque<View> libres = new ArrayDeque<>();
    private Rollo rollo;

    Filas(Context c, int altoFila, int pie, Fuente f) {
        super(c);
        alto = altoFila;
        this.pie = pie;
        fuente = f;
    }

    void en(Rollo r) {
        rollo = r;
        r.addView(this, new Rollo.LayoutParams(-1, -2));
        r.alMover = this::ventana;
    }

    void refrescar() {
        for (int i = vivas.size() - 1; i >= 0; i--) guardar(i);
        requestLayout();
        ventana();
    }

    private void guardar(int k) {
        View v = vivas.valueAt(k);
        vivas.removeAt(k);
        v.setVisibility(GONE);
        libres.push(v);
    }

    private void ventana() {
        if (rollo == null || getWidth() == 0) return;
        int n = fuente.cantidad();
        int desde = Math.max(0, (int) (rollo.posicion() / alto) - 1);
        int hasta = Math.min(n - 1, (int) ((rollo.posicion() + rollo.getHeight()) / alto) + 1);
        for (int k = vivas.size() - 1; k >= 0; k--) if (vivas.keyAt(k) < desde || vivas.keyAt(k) > hasta) guardar(k);
        for (int i = desde; i <= hasta; i++) {
            if (vivas.get(i) != null) continue;
            View v = libres.isEmpty() ? null : libres.pop();
            if (v == null) {
                v = fuente.crear();
                addViewInLayout(v, -1, new LayoutParams(-1, alto), true);
            }
            v.setVisibility(VISIBLE);
            fuente.llenar(v, i);
            vivas.put(i, v);
            poner(v, i);
        }
        invalidate();
    }

    private void poner(View v, int i) {
        v.measure(MeasureSpec.makeMeasureSpec(getWidth(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(alto, MeasureSpec.EXACTLY));
        v.layout(0, i * alto, getWidth(), (i + 1) * alto);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), fuente.cantidad() * alto + pie);
    }

    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
        for (int k = 0; k < vivas.size(); k++) poner(vivas.valueAt(k), vivas.keyAt(k));
    }
}
