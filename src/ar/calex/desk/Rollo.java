package ar.calex.desk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/** Desplazamiento vertical con la física de iOS: inercia 0,998, borde elástico y rebote. Lleva un solo hijo. */
class Rollo extends FrameLayout implements Choreographer.FrameCallback {
    private static final double FRENO = -Math.log(0.998) * 1000;
    private static final int QUIETO = 0, DEDO = 1, INERCIA = 2, REBOTE = 3;

    Runnable alMover;
    private final Paint barra = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int holgura;
    private float y, v, bajadaX, bajadaY, inicio, meta;
    private int modo = QUIETO;
    private long antes, visto;
    private VelocityTracker rastro;

    Rollo(Context c) {
        super(c);
        holgura = ViewConfiguration.get(c).getScaledTouchSlop();
        barra.setColor(0x66EBEBF5);
        setClipChildren(true);
        setWillNotDraw(false);
    }

    float posicion() { return y; }

    private float maximo() {
        return getChildCount() == 0 ? 0 : Math.max(0, getChildAt(0).getMeasuredHeight() - getHeight());
    }

    boolean alFinal() { return y >= maximo() - Estilo.dp(getContext(), 60); }

    void irA(float destino, boolean suave) {
        meta = Math.max(0, Math.min(destino, maximo()));
        if (suave) { v = 0; empezar(REBOTE); } else { modo = QUIETO; mover(meta); }
    }

    void alPie(boolean suave) { irA(Float.MAX_VALUE, suave); }

    private void mover(float nuevo) {
        y = nuevo;
        visto = System.currentTimeMillis();
        if (getChildCount() > 0) getChildAt(0).setTranslationY(-Math.round(y));
        if (alMover != null) alMover.run();
        invalidate();
    }

    @Override protected void measureChildWithMargins(View hijo, int aw, int usadoW, int ah, int usadoH) {
        LayoutParams p = (LayoutParams) hijo.getLayoutParams();
        hijo.measure(getChildMeasureSpec(aw, getPaddingLeft() + getPaddingRight() + p.leftMargin + p.rightMargin, p.width),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }

    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
        super.onLayout(c, l, t, r, b);
        if (modo == QUIETO && y > maximo()) mover(maximo());
        else if (alMover != null) alMover.run();
    }

    private static float goma(float exceso, float alto) {
        float s = Math.signum(exceso), e = Math.abs(exceso);
        return s * (1 - 1 / (e * 0.55f / alto + 1)) * alto;
    }

    private static float desgoma(float visible, float alto) {
        float s = Math.signum(visible), e = Math.min(Math.abs(visible), alto * 0.95f);
        return s * (1 / (1 - e / alto) - 1) * alto / 0.55f;
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                bajadaX = e.getX();
                bajadaY = e.getY();
                boolean atrapa = modo == INERCIA;
                if (modo != QUIETO) { modo = QUIETO; agarrar(e); }
                return atrapa;
            case MotionEvent.ACTION_MOVE:
                float dx = Math.abs(e.getX() - bajadaX), dy = Math.abs(e.getY() - bajadaY);
                if (dy > holgura && dy > dx) { agarrar(e); return true; }
                return false;
            default:
                soltarSiFuera();
                return false;
        }
    }

    private void agarrar(MotionEvent e) {
        modo = DEDO;
        float max = maximo(), alto = Math.max(1, getHeight());
        float cruda = y < 0 ? desgoma(y, alto) : y > max ? max + desgoma(y - max, alto) : y;
        inicio = cruda + e.getY();
        if (rastro == null) rastro = VelocityTracker.obtain(); else rastro.clear();
        rastro.addMovement(e);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(e.getActionMasked() != MotionEvent.ACTION_DOWN);
    }

    private void soltarSiFuera() {
        if (modo != DEDO) return;
        if (y < 0 || y > maximo()) { v = 0; meta = y < 0 ? 0 : maximo(); empezar(REBOTE); } else modo = QUIETO;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_MOVE:
                if (modo != DEDO) {
                    float dx = Math.abs(e.getX() - bajadaX), dy = Math.abs(e.getY() - bajadaY);
                    if (dy <= holgura || dy <= dx) return true;
                    agarrar(e);
                }
                rastro.addMovement(e);
                float cruda = inicio - e.getY(), max = maximo(), alto = Math.max(1, getHeight());
                mover(cruda < 0 ? goma(cruda, alto) : cruda > max ? max + goma(cruda - max, alto) : cruda);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (modo != DEDO) return true;
                rastro.addMovement(e);
                rastro.computeCurrentVelocity(1000);
                v = e.getActionMasked() == MotionEvent.ACTION_UP ? -rastro.getYVelocity() : 0;
                if (y < 0 || y > maximo()) { meta = y < 0 ? 0 : maximo(); empezar(REBOTE); }
                else if (Math.abs(v) > 60) empezar(INERCIA);
                else modo = QUIETO;
                return true;
            default:
                return true;
        }
    }

    /** Rueda del mouse. */
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_SCROLL) return super.onGenericMotionEvent(e);
        float desde = modo == REBOTE ? meta : y;
        irA(desde - e.getAxisValue(MotionEvent.AXIS_VSCROLL) * Estilo.dp(getContext(), 90), true);
        return true;
    }

    private void empezar(int cual) {
        boolean andaba = modo == INERCIA || modo == REBOTE;
        modo = cual;
        if (!andaba) {
            antes = 0;
            Choreographer.getInstance().removeFrameCallback(this);
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    @Override public void doFrame(long ahora) {
        if (modo != INERCIA && modo != REBOTE) return;
        float dt = antes == 0 ? 1 / 90f : Math.min(0.05f, (ahora - antes) / 1e9f), max = maximo(), n = y;
        antes = ahora;
        if (modo == INERCIA) {
            float k = (float) Math.exp(-FRENO * dt);
            n += v * (1 - k) / (float) FRENO;
            v *= k;
            if (n < 0 || n > max) { meta = n < 0 ? 0 : max; modo = REBOTE; }
            else if (Math.abs(v) < 8) modo = QUIETO;
        } else {
            float w = 13.5f, h = dt / 8; // crítico: sin vaivén
            for (int i = 0; i < 8; i++) { v += (-w * w * (n - meta) - 2 * w * v) * h; n += v * h; }
            if (Math.abs(n - meta) < 0.5f && Math.abs(v) < 10) { n = meta; modo = QUIETO; }
        }
        mover(n);
        if (modo != QUIETO) Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        float max = maximo(), alto = getHeight(), d = getResources().getDisplayMetrics().density;
        long hace = System.currentTimeMillis() - visto;
        if (max <= 0 || hace > 1100) return;
        barra.setAlpha((int) (102 * Math.min(1, (1100 - hace) / 300f)));
        float largo = Math.max(36 * d, alto * alto / (alto + max)), fuera = y < 0 ? -y : y > max ? y - max : 0;
        largo = Math.max(8 * d, largo - fuera);
        float arriba = 3 * d + Math.max(0, Math.min(1, y / max)) * (alto - largo - 6 * d);
        c.drawRoundRect(getWidth() - 6 * d, arriba, getWidth() - 3 * d, arriba + largo, 2 * d, 2 * d, barra);
        if (modo == QUIETO) postInvalidateDelayed(hace < 800 ? 800 - hace : 16);
    }

    @Override protected void onDetachedFromWindow() {
        modo = QUIETO;
        super.onDetachedFromWindow();
    }
}
