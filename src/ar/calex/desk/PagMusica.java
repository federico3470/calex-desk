package ar.calex.desk;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** Lo que suena, en este celular o en el otro. */
@SuppressLint("ViewConstructor")
final class PagMusica extends FrameLayout {
    private final Principal p;
    private final Tapa tapa;
    private final Halo halo;
    private final LinearLayout todo, vacio;
    private final TextView titulo, artista, origen, textoVacio, permiso;
    private final ImageView play, repetir;
    private final Avance avance;
    private Musica.Tema tema;
    private final Letra letra;
    private final TextView canta, sigue;
    private final LinearLayout grande;
    private final TextView[] coro = new TextView[5];
    private static final float[] TAMANOS = { 1f, 1.3f, 1.6f };
    private static final String[] NOMBRES_TAMANO = { "Normal", "Grande", "Enorme" };
    private int renglon = -9;
    private boolean visible, sonaba;

    PagMusica(Principal p) {
        super(p);
        this.p = p;
        setClipToPadding(false); // la luz de la tapa llega hasta los bordes de la pantalla
        halo = new Halo(p);
        addView(halo, new LayoutParams(-1, -1));
        todo = new LinearLayout(p);
        todo.setGravity(Gravity.CENTER_VERTICAL);
        tapa = new Tapa(p);
        todo.addView(tapa, new LinearLayout.LayoutParams(p.dp(270), p.dp(270)));
        LinearLayout d = new LinearLayout(p);
        d.setOrientation(LinearLayout.VERTICAL);
        d.setGravity(Gravity.CENTER_VERTICAL);
        origen = Estilo.unaLinea(Estilo.texto(p, "", 14, Estilo.ACENTO, 600));
        origen.setPadding(0, 0, p.dp(52), 0);
        titulo = Estilo.texto(p, "", 33, Estilo.TEXTO, 700);
        titulo.setMaxLines(2);
        titulo.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titulo.setPadding(0, p.dp(6), 0, p.dp(2));
        artista = Estilo.unaLinea(Estilo.texto(p, "", 21, Estilo.TEXTO2, 400));
        d.addView(origen);
        d.addView(titulo);
        d.addView(artista);
        avance = new Avance(p);
        LinearLayout.LayoutParams la = new LinearLayout.LayoutParams(-1, p.dp(52));
        la.topMargin = p.dp(10);
        d.addView(avance, la);
        LinearLayout b = new LinearLayout(p);
        b.setGravity(Gravity.CENTER);
        repetir = mando(Icono.REPETIR, "Repetir esta canción", 25, () -> {
            boolean si = !p.central.repite();
            p.central.repetir(si);
            pintarRepetir();
            p.avisar(si ? "Esta canción se repite" : "Ya no se repite");
        });
        b.addView(repetir, new LinearLayout.LayoutParams(p.dp(50), p.dp(50)));
        b.addView(mando(Icono.ANTES, "Anterior", 36, () -> p.central.orden("antes", 0)), new LinearLayout.LayoutParams(p.dp(84), p.dp(64)));
        play = mando(Icono.PAUSA, "Pausar", 46, () -> { if (tema != null) p.central.orden(tema.suena ? "pausa" : "play", 0); });
        b.addView(play, new LinearLayout.LayoutParams(p.dp(96), p.dp(64)));
        b.addView(mando(Icono.SIGUE, "Siguiente", 36, () -> p.central.orden("sigue", 0)), new LinearLayout.LayoutParams(p.dp(84), p.dp(64)));
        b.addView(mando(Icono.PARAR, "Cortar la música", 25, () -> { p.central.repetir(false); pintarRepetir(); p.central.orden("cortar", 0); p.ir(Principal.CARA); }), new LinearLayout.LayoutParams(p.dp(50), p.dp(50)));
        d.addView(b, new LinearLayout.LayoutParams(-1, -2));
        canta = Estilo.unaLinea(Estilo.texto(p, "", 20, Estilo.TEXTO, 600));
        sigue = Estilo.unaLinea(Estilo.texto(p, "", 16, Estilo.TEXTO2, 400));
        canta.setGravity(Gravity.CENTER);
        sigue.setGravity(Gravity.CENTER);
        canta.setPadding(0, p.dp(8), 0, p.dp(3));
        d.addView(canta, new LinearLayout.LayoutParams(-1, -2));
        d.addView(sigue, new LinearLayout.LayoutParams(-1, -2));
        letra = new Letra(() -> { renglon = -9; avance().invalidate(); post(latido); }); // también con la barra oculta
        LinearLayout.LayoutParams ld = new LinearLayout.LayoutParams(0, -2, 1);
        ld.leftMargin = p.dp(40);
        todo.addView(d, ld);
        addView(todo, new LayoutParams(-1, -1));

        vacio = new LinearLayout(p);
        vacio.setOrientation(LinearLayout.VERTICAL);
        vacio.setGravity(Gravity.CENTER);
        vacio.addView(Estilo.texto(p, "No suena nada", 28, Estilo.TEXTO, 700));
        textoVacio = Estilo.texto(p, "", 17, Estilo.TEXTO2, 400);
        textoVacio.setGravity(Gravity.CENTER);
        textoVacio.setMaxWidth(p.dp(460));
        textoVacio.setPadding(0, p.dp(8), 0, p.dp(18));
        vacio.addView(textoVacio);
        permiso = p.botonLleno("Permitir ver la música", p::pedirMusica);
        vacio.addView(permiso, new LinearLayout.LayoutParams(-2, -2));
        addView(vacio, new LayoutParams(-1, -1));

        // la letra en pantalla completa, como un karaoke: tocala para volver
        grande = new LinearLayout(p);
        grande.setOrientation(LinearLayout.VERTICAL);
        grande.setGravity(Gravity.CENTER);
        for (int i = 0; i < coro.length; i++) {
            coro[i] = Estilo.texto(p, "", 20, i == 2 ? Estilo.TEXTO : Estilo.TEXTO3, i == 2 ? 700 : 600);
            coro[i].setGravity(Gravity.CENTER);
            coro[i].setMaxLines(2);
            coro[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            coro[i].setShadowLayer(p.dp(8), 0, 0, 0x99000000);
            grande.addView(coro[i], new LinearLayout.LayoutParams(-1, -2));
        }
        grande.setVisibility(GONE);
        grande.setContentDescription("Letra en pantalla completa. Tocá para volver.");
        grande.setOnClickListener(v -> { p.pref.edit().putInt("letraModo", 0).apply(); renglon = -9; mostrarLetra(ultimoMs); });
        addView(grande, new LayoutParams(-1, -1));
        LayoutParams lm = new LayoutParams(p.dp(44), p.dp(44), Gravity.TOP | Gravity.END);
        lm.rightMargin = p.dp(56);
        addView(p.redondo(Icono.LETRA, "Opciones de la letra", Estilo.ACENTO, Estilo.TARJETA2, this::menuLetra), lm);
        addView(p.redondo(Icono.LISTA, "Mis playlists", Estilo.ACENTO, Estilo.TARJETA2, p.listas::abrir), new LayoutParams(p.dp(44), p.dp(44), Gravity.TOP | Gravity.END));
        mostrarLetra(0); // al final: usa todas las vistas de arriba
    }

    private View avance() { return avance; }

    /** Dos renglones: el que se canta y el que sigue. Sin letra no ocupan lugar. */
    private long ultimoMs;

    /** En pantalla completa la barra de avance está oculta y no empuja la letra: la empuja este reloj. */
    private final Runnable latido = () -> { if (tema != null) mostrarLetra(tema.ahora()); };

    private void mostrarLetra(long ms) {
        ultimoMs = ms;
        boolean si = letra().hay() && p.pref.getBoolean("letra", true), enGrande = si && tema != null && p.pref.getInt("letraModo", 0) == 1;
        removeCallbacks(latido);
        if (enGrande && visible) postDelayed(latido, 200);
        if (canta.getVisibility() != (si && !enGrande ? VISIBLE : GONE)) {
            canta.setVisibility(si && !enGrande ? VISIBLE : GONE);
            sigue.setVisibility(si && !enGrande ? VISIBLE : GONE);
        }
        if (grande.getVisibility() != (enGrande ? VISIBLE : GONE)) {
            grande.setVisibility(enGrande ? VISIBLE : GONE);
            if (tema != null) todo.setVisibility(enGrande ? INVISIBLE : VISIBLE);
            renglon = -9;
        }
        int i = si ? letra().renglon(ms + p.pref.getInt("letraDesfase", 0)) : -9;
        if (i == renglon) return;
        renglon = i;
        float k = TAMANOS[Math.min(2, p.pref.getInt("letraTam", 1))];
        if (enGrande) {
            for (int j = 0; j < coro.length; j++) {
                String s = letra().en(i + j - 2);
                coro[j].setText(j == 2 && s.isEmpty() ? "♪" : s);
                coro[j].setTextSize((j == 2 ? 34 : 22) * k);
                coro[j].setPadding(0, p.dp(j == 2 ? 14 : 6), 0, p.dp(j == 2 ? 14 : 6));
            }
            coro[2].setAlpha(0.35f);
            coro[2].animate().alpha(1).setDuration(220);
            return;
        }
        canta.setTextSize(20 * k);
        sigue.setTextSize(16 * k);
        String s = si ? letra().en(i) : "";
        canta.setText(s.isEmpty() && si ? "♪" : s);
        sigue.setText(si ? letra().en(i + 1) : "");
        canta.setAlpha(0.35f);
        canta.animate().alpha(1).setDuration(220);
    }

    /** Todo lo de la letra en un solo menú. */
    void menuLetra() {
        boolean si = p.pref.getBoolean("letra", true);
        int desfase = p.pref.getInt("letraDesfase", 0), tam = Math.min(2, p.pref.getInt("letraTam", 1));
        String sinc = desfase == 0 ? "Sincronizada con la canción" : "Corrida " + String.format(Locale.ROOT, "%+.1f", desfase / 1000f).replace('.', ',') + " s";
        Hoja h = new Hoja(p, "Letra", tema == null ? "Poné una canción para verla." : !letra.hay() && si ? "Esta canción no tiene letra sincronizada todavía." : sinc);
        h.opcion(Icono.LETRA, si ? "Ocultar la letra" : "Mostrar la letra", () -> { p.pref.edit().putBoolean("letra", !si).apply(); renglon = -9; if (tema != null) poner(tema); mostrarLetra(ultimoMs); });
        if (si) {
            boolean enGrande = p.pref.getInt("letraModo", 0) == 1;
            h.opcion(Icono.MUSICA, enGrande ? "Volver a la tapa del disco" : "Letra en pantalla completa", () -> { p.pref.edit().putInt("letraModo", enGrande ? 0 : 1).apply(); renglon = -9; mostrarLetra(ultimoMs); });
            h.opcion(null, "Tamaño: " + NOMBRES_TAMANO[tam], () -> { p.pref.edit().putInt("letraTam", (tam + 1) % 3).apply(); renglon = -9; mostrarLetra(ultimoMs); menuLetra(); });
            h.opcion(null, "La letra va atrasada: adelantar", () -> correr(500));
            h.opcion(null, "La letra va adelantada: atrasar", () -> correr(-500));
            if (desfase != 0) h.opcion(null, "Volver a la sincronización original", () -> correr(-desfase));
        }
        h.mostrar();
    }

    private void correr(int ms) {
        int d = Math.max(-10000, Math.min(10000, p.pref.getInt("letraDesfase", 0) + ms));
        p.pref.edit().putInt("letraDesfase", d).apply();
        renglon = -9;
        mostrarLetra(ultimoMs);
        p.avisar(d == 0 ? "Letra sincronizada como viene" : "Letra corrida " + String.format(Locale.ROOT, "%+.1f", d / 1000f).replace('.', ',') + " s");
    }

    private Letra letra() { return letra; }

    private ImageView mando(String icono, String nombre, int tam, Runnable r) {
        ImageView v = Icono.vista(p, icono, Estilo.TEXTO, tam);
        v.setContentDescription(nombre);
        return Estilo.boton(v, r);
    }

    private void pintarRepetir() {
        boolean si = p.central.repite();
        repetir().setImageDrawable(new Icono(p, Icono.REPETIR, si ? Estilo.ACENTO : Estilo.TEXTO2, 25));
        repetir().setBackground(si ? Estilo.fondo(p, Estilo.TARJETA3, 30) : null);
    }

    private ImageView repetir() { return repetir; }

    void mostrar(boolean si) {
        if (si) pintarRepetir();
        visible = si;
        avance.postInvalidate();
        if (si) { renglon = -9; post(latido); } else removeCallbacks(latido);
    }

    void poner(Musica.Tema t) {
        tema = t;
        todo.setVisibility(t == null || grande.getVisibility() == VISIBLE ? INVISIBLE : VISIBLE);
        if (t == null && grande.getVisibility() == VISIBLE) grande.setVisibility(GONE);
        vacio.setVisibility(t == null ? VISIBLE : GONE);
        halo.poner(t == null ? null : t.arte);
        if (t == null) {
            boolean falta = !Musica.permitido(p);
            permiso.setVisibility(falta ? VISIBLE : GONE);
            textoVacio.setText(falta ? "Calex Desk necesita el acceso a notificaciones para saber qué canción suena. Tus mensajes no se muestran, salvo que lo actives en Ajustes."
                : "Poné una canción acá o en tu " + Equipo.otro(p) + " y aparece sola.");
            return;
        }
        String o = t.equipo.isEmpty() ? t.app : t.app.isEmpty() ? t.equipo : t.app + " en " + t.equipo;
        if (!origen.getText().toString().equals(o)) origen.setText(o);
        if (!titulo.getText().toString().equals(t.titulo)) {
            titulo.setText(t.titulo);
            titulo.setTextSize(t.titulo.length() > 34 ? 26 : 33);
        }
        if (!artista.getText().toString().equals(t.artista)) artista.setText(t.artista);
        if (sonaba != t.suena || play.getTag() == null) {
            sonaba = t.suena;
            play.setTag(this);
            play.setImageDrawable(new Icono(p, t.suena ? Icono.PAUSA : Icono.PLAY, Estilo.TEXTO, 46));
            play.setContentDescription(t.suena ? "Pausar" : "Reproducir");
            tapa.tam.ir(t.suena ? 1 : 0.84f); // la tapa se achica en pausa
        }
        tapa.poner(t.arte);
        if (p.pref.getBoolean("letra", true)) letra.buscar(t.titulo, t.artista, t.dur);
        avance.invalidate();
    }

    @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
        int lado = Math.min(b - t - getPaddingTop() - getPaddingBottom() - p.dp(52), p.dp(330));
        ViewGroup.LayoutParams k = tapa.getLayoutParams();
        if (k.width != lado && lado > 0) {
            k.width = k.height = lado;
            post(tapa::requestLayout);
        }
        super.onLayout(c, l, t, r, b);
        halo.layout(0, 0, r - l, b - t);
    }

    /** Luz de los colores de la tapa detrás de todo. */
    private static final class Halo extends View {
        private final Paint q = new Paint(Paint.FILTER_BITMAP_FLAG);
        private Bitmap chica, origen;

        Halo(Context c) { super(c); }

        void poner(Bitmap b) {
            if (b == origen) return;
            origen = b;
            // dos pasadas: queda suave, sin cuadrados
            chica = b == null ? null : Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, 40, 40, true), 5, 5, true), 48, 24, true);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            if (chica == null) return;
            q.setAlpha(105);
            c.drawBitmap(chica, null, new Rect(-getWidth() / 12, -getHeight() / 12, getWidth() * 13 / 12, getHeight() * 13 / 12), q);
        }
    }

    private static final class Tapa extends View {
        private final Paint q = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Icono nota;
        private Path forma = new Path();
        private Bitmap nueva, vieja;
        private float paso = 1;
        private ValueAnimator cambio;
        final Resorte tam = new Resorte(0.5f, 0.62f, 0.0006f, x -> { setScaleX(x); setScaleY(x); });

        Tapa(Context c) {
            super(c);
            nota = new Icono(c, Icono.MUSICA, Estilo.TEXTO3, 90);
            tam.x = tam.meta = 1;
        }

        void poner(Bitmap b) {
            if (b == nueva || (b != null && nueva != null && b.getWidth() == nueva.getWidth() && b.sameAs(nueva))) return;
            vieja = nueva;
            nueva = b;
            if (cambio != null) cambio.cancel();
            cambio = ValueAnimator.ofFloat(0, 1).setDuration(380);
            cambio.addUpdateListener(a -> {
                paso = (float) a.getAnimatedValue();
                if (paso >= 1) vieja = null;
                invalidate();
            });
            cambio.start();
        }

        @Override protected void onSizeChanged(int w, int h, int a, int b) { forma = Estilo.esquina(w, h, Estilo.dp(getContext(), 16)); }

        private void pintar(Canvas c, Bitmap b, int alfa) {
            if (b == null) return;
            q.setAlpha(alfa);
            int s = Math.min(b.getWidth(), b.getHeight()), x = (b.getWidth() - s) / 2, y = (b.getHeight() - s) / 2;
            c.drawBitmap(b, new Rect(x, y, x + s, y + s), new Rect(0, 0, getWidth(), getHeight()), q);
        }

        @Override protected void onDraw(Canvas c) {
            c.save();
            c.clipPath(forma);
            c.drawColor(Estilo.color(Estilo.TARJETA2));
            if (nueva == null) {
                int m = getWidth() * 3 / 10;
                nota.setBounds(m, m, getWidth() - m, getHeight() - m);
                nota.draw(c);
            }
            pintar(c, vieja, 255);
            pintar(c, nueva, Math.round(255 * paso));
            c.restore();
        }
    }

    /** Línea de avance: engorda al tocarla y se arrastra desde cualquier lado. */
    private final class Avance extends View {
        private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Resorte gordo = new Resorte(0.3f, 0.8f, 0.004f, x -> invalidate());
        private boolean dedo;
        private float inicioX;
        private long inicioPos, pos;

        Avance(Context c) {
            super(c);
            q.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            q.setFontFeatureSettings("tnum");
            setContentDescription("Avance de la canción");
        }

        private String hora(long ms) {
            long s = ms / 1000;
            return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
        }

        @Override protected void onDraw(Canvas c) {
            if (tema == null || tema.dur <= 0) return;
            long k = dedo ? pos : tema.ahora();
            post(() -> mostrarLetra(k));
            float alto = p.dp(7 + 7 * gordo.x), y = p.dp(15), w = getWidth(), f = Math.max(0, Math.min(1, k / (float) tema.dur));
            q.setColor(0x38FFFFFF);
            c.drawRoundRect(0, y - alto / 2, w, y + alto / 2, alto / 2, alto / 2, q);
            c.save();
            c.clipRect(0, 0, w * f, getHeight());
            q.setColor(Estilo.color(Estilo.ACENTO));
            c.drawRoundRect(0, y - alto / 2, w, y + alto / 2, alto / 2, alto / 2, q);
            c.restore();
            q.setColor(Estilo.TEXTO2);
            q.setTextSize(13 * getResources().getDisplayMetrics().scaledDensity);
            c.drawText(hora(k), 0, y + p.dp(27), q);
            String resta = "-" + hora(tema.dur - k);
            c.drawText(resta, w - q.measureText(resta), y + p.dp(27), q);
            if (visible && tema.suena && !dedo) postInvalidateDelayed(250);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (tema == null || tema.dur <= 0) return false;
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                dedo = true;
                inicioX = e.getX();
                inicioPos = pos = tema.ahora();
                getParent().requestDisallowInterceptTouchEvent(true);
                Estilo.toque(this);
                gordo.ir(1);
            } else if (a == MotionEvent.ACTION_MOVE) {
                pos = Math.max(0, Math.min(tema.dur, inicioPos + (long) ((e.getX() - inicioX) / getWidth() * tema.dur)));
                invalidate();
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                dedo = false;
                gordo.ir(0);
                if (a == MotionEvent.ACTION_UP && Math.abs(e.getX() - inicioX) > p.dp(3)) {
                    p.central.orden("ir", pos);
                    tema.pos = pos;
                    tema.cuando = SystemClock.elapsedRealtime();
                }
            }
            return true;
        }
    }
}
