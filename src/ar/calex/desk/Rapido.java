package ar.calex.desk;

import android.annotation.SuppressLint;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Menú rápido, como el centro de control de iOS: se baja deslizando desde arriba y tiene fichas grandes
 * para lo que más se usa. Se cierra tocando afuera, deslizando hacia arriba o con Atrás.
 */
@SuppressLint({ "ViewConstructor", "ClickableViewAccessibility" })
final class Rapido extends FrameLayout {
    private final Principal p;
    private final View velo;
    private final LinearLayout carta;
    private final Resorte r;
    private boolean cerrando;
    private Runnable luego;
    private float desde;

    Rapido(Principal p) {
        super(p);
        this.p = p;
        velo = new View(p);
        velo.setBackgroundColor(0xFF000000);
        velo.setAlpha(0);
        velo.setOnClickListener(v -> cerrar(null));
        addView(velo, new LayoutParams(-1, -1));
        carta = new LinearLayout(p);
        carta.setOrientation(LinearLayout.VERTICAL);
        carta.setPadding(p.dp(18), p.dp(16), p.dp(18), p.dp(10));
        carta.setBackground(Estilo.fondo(p, Estilo.TARJETA, 30));
        carta.setClipToOutline(true);
        carta.setClickable(true);
        TextView t = Estilo.texto(p, "Menú rápido", 20, Estilo.TEXTO, 700);
        t.setPadding(p.dp(6), 0, 0, p.dp(12));
        carta.addView(t);
        Musica.Tema tema = p.central.tema();
        boolean suena = tema != null && tema.suena;
        Object[][] fichas = {
            { Icono.CALEX, "Hablar con Calex", (Runnable) () -> { p.ir(Principal.CALEX); p.charla.llamado(); } },
            { suena ? Icono.PAUSA : Icono.PLAY, suena ? "Pausar" : "Música", (Runnable) () -> { if (tema == null) p.ir(Principal.MUSICA); else p.central.orden(suena ? "pausa" : "play", 0); } },
            { Icono.LETRA, "Letra", (Runnable) () -> { p.ir(Principal.MUSICA); p.musica.menuLetra(); } },
            { Icono.CAMARA, "Cámara para la PC", (Runnable) p::abrirCamara },
            { p.central.conPc() ? Icono.PC : Icono.PODER, p.central.conPc() ? "Control de la PC" : "Prender la PC", (Runnable) p::controlPc },
            { Icono.CALEX, "Lámpara", (Runnable) p::prenderLampara },
            { Icono.TILDE, "Concentración", (Runnable) () -> p.funciones.usar(PagFunciones.FOCO) },
            { Icono.AJUSTES, "Ajustes", (Runnable) () -> p.ir(Principal.AJUSTES) },
        };
        LinearLayout fila = null;
        for (int i = 0; i < fichas.length; i++) {
            if (i % 4 == 0) {
                fila = new LinearLayout(p);
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, p.dp(112));
                l.bottomMargin = p.dp(10);
                carta.addView(fila, l);
            }
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1);
            if (i % 4 != 0) l.leftMargin = p.dp(10);
            Object[] f = fichas[i];
            fila.addView(ficha((String) f[0], (String) f[1], (Runnable) f[2]), l);
        }
        r = new Resorte(0.38f, 0.82f, 0.002f, x -> {
            carta.setTranslationY(-(1 - x) * (carta.getHeight() + p.dp(40)));
            velo.setAlpha(Math.max(0, Math.min(1, x)) * 0.45f);
        });
        r.alLlegar = () -> {
            if (!cerrando) return;
            p.quitarRapido(this);
            if (luego != null) luego.run();
        };
    }

    private LinearLayout ficha(String icono, String texto, Runnable accion) {
        LinearLayout f = new LinearLayout(p);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setGravity(Gravity.CENTER);
        f.setPadding(p.dp(8), p.dp(10), p.dp(8), p.dp(8));
        f.setBackground(Estilo.fila(p, Estilo.TARJETA2, Estilo.TARJETA3, 24));
        ImageView i = Icono.vista(p, icono, Estilo.ACENTO, 34);
        f.addView(i, new LinearLayout.LayoutParams(-1, p.dp(44)));
        TextView t = Estilo.texto(p, texto, 16, Estilo.TEXTO, 600);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(0, p.dp(6), 0, 0);
        f.addView(t, new LinearLayout.LayoutParams(-1, -2));
        f.setContentDescription(texto);
        return Estilo.boton(f, () -> cerrar(accion));
    }

    void mostrar() {
        LayoutParams l = new LayoutParams(p.dp(640), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        l.topMargin = p.dp(12);
        addView(carta, l);
        carta.setVisibility(INVISIBLE);
        post(() -> { carta.setVisibility(VISIBLE); r.poner(0); r.ir(1); });
    }

    /** Deslizar hacia arriba lo guarda. */
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) desde = e.getY();
        return e.getActionMasked() == MotionEvent.ACTION_MOVE && desde - e.getY() > p.dp(40);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE && desde - e.getY() > p.dp(40)) cerrar(null);
        return super.onTouchEvent(e);
    }

    void cerrar(Runnable despues) {
        if (cerrando) return;
        cerrando = true;
        luego = despues;
        r.ir(0);
    }
}
