package ar.calex.desk;

import android.annotation.SuppressLint;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.List;

/** Las últimas notificaciones, de a una. Se pasan con la rueda del mouse o deslizando hacia arriba. */
@SuppressLint("ViewConstructor")
final class PanelAvisos extends FrameLayout {
    private final Principal p;
    private final List<Central.Aviso> l;
    private final LinearLayout carta;
    private final TextView app, quien, texto, cual;
    private final Resorte entra, pasa;
    private int i, sentido = 1;
    private float bajada;
    private long ultimo;

    PanelAvisos(Principal p) {
        super(p);
        this.p = p;
        l = p.central.avisos();
        View velo = new View(p);
        velo.setBackgroundColor(0xFF000000);
        addView(velo, new LayoutParams(-1, -1));
        carta = new LinearLayout(p);
        carta.setOrientation(LinearLayout.VERTICAL);
        carta.setPadding(p.dp(30), p.dp(26), p.dp(30), p.dp(24));
        carta.setBackground(Estilo.fondo(p, Estilo.TARJETA2, 26));
        app = Estilo.unaLinea(Estilo.texto(p, "", 16, Estilo.ACENTO, 600));
        quien = Estilo.texto(p, "", 34, Estilo.TEXTO, 700);
        quien.setMaxLines(2);
        quien.setEllipsize(android.text.TextUtils.TruncateAt.END);
        quien.setPadding(0, p.dp(8), 0, p.dp(6));
        texto = Estilo.texto(p, "", 20, Estilo.TEXTO2, 400);
        texto.setMaxLines(4);
        texto.setEllipsize(android.text.TextUtils.TruncateAt.END);
        carta.addView(app);
        carta.addView(quien);
        carta.addView(texto);
        addView(carta, new LayoutParams(p.dp(580), -2, Gravity.CENTER));
        cual = Estilo.texto(p, "", 15, Estilo.TEXTO2, 400);
        LayoutParams lc = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lc.bottomMargin = p.dp(18);
        addView(cual, lc);
        entra = new Resorte(0.38f, 0.85f, 0.002f, x -> {
            velo.setAlpha(Math.max(0, Math.min(1, x)) * 0.72f);
            carta.setAlpha(Math.max(0, Math.min(1, x)));
            carta.setScaleX(0.94f + 0.06f * x);
            carta.setScaleY(0.94f + 0.06f * x);
        });
        pasa = new Resorte(0.34f, 0.86f, 0.002f, x -> {
            carta.setTranslationY((1 - x) * p.dp(90) * sentido);
            carta.setAlpha(Math.max(0, Math.min(1, x)));
        });
        pasa.x = pasa.meta = 1;
        setOnClickListener(v -> p.cerrarAvisos());
        pintar();
        entra.poner(0);
        entra.ir(1);
    }

    private void pintar() {
        if (l.isEmpty()) {
            boolean si = Avisos.activos(p);
            app.setText("Notificaciones");
            quien.setText(si ? "No hay nada nuevo" : "Están apagadas");
            texto.setText(si ? "Acá van a aparecer los mensajes que te lleguen." : "Se activan en Ajustes, dentro de Robot.");
            return;
        }
        Central.Aviso a = l.get(i);
        app.setText((a.app.isEmpty() ? "Aviso" : a.app) + " · " + DateUtils.getRelativeTimeSpanString(a.hora, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS));
        quien.setText(a.quien);
        texto.setText(a.texto);
        texto.setVisibility(a.texto.isEmpty() ? GONE : VISIBLE);
        cual.setText(l.size() > 1 ? (i + 1) + " de " + l.size() : "");
    }

    /** 1 es la siguiente, -1 la anterior. */
    void mover(int d) {
        long ya = System.currentTimeMillis();
        p.usandoAvisos();
        if (ya - ultimo < 140) return; // un golpe de rueda, una notificación
        ultimo = ya;
        int n = Math.max(0, Math.min(l.size() - 1, i + d));
        sentido = d;
        if (n == i || l.isEmpty()) { // tope: un empujoncito elástico
            pasa.ir(1, -1.6f);
            return;
        }
        i = n;
        pintar();
        Estilo.toque(this);
        pasa.poner(0);
        pasa.ir(1);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) bajada = e.getY();
        if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(e.getY() - bajada) > p.dp(36)) {
            mover(e.getY() < bajada ? 1 : -1);
            return true;
        }
        return super.onTouchEvent(e);
    }
}
