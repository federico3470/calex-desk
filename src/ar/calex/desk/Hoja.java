package ar.calex.desk;

import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Menú o aviso que aparece con un resorte desde abajo. Se cierra tocando afuera o con Atrás. */
final class Hoja extends FrameLayout {
    private final Principal p;
    private final View velo;
    private final LinearLayout carta, lista;
    private final Resorte r;
    private boolean cerrando, hayFilas;
    private Runnable luego;
    Runnable alCerrar;

    Hoja(Principal p, String titulo, String detalle) {
        super(p);
        this.p = p;
        velo = new View(p);
        velo.setBackgroundColor(0xFF000000);
        velo.setAlpha(0);
        velo.setOnClickListener(v -> cerrar(null));
        addView(velo, new LayoutParams(-1, -1));
        carta = new LinearLayout(p);
        carta.setOrientation(LinearLayout.VERTICAL);
        carta.setBackground(Estilo.fondo(p, Estilo.TARJETA2, 22));
        carta.setClipToOutline(true);
        carta.setClickable(true);
        int m = p.dp(22);
        TextView t = Estilo.texto(p, titulo, 19, Estilo.TEXTO, 700);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        t.setPadding(m, p.dp(18), m, p.dp(detalle == null ? 12 : 4));
        carta.addView(t);
        if (detalle != null) {
            TextView d = Estilo.texto(p, detalle, 15, Estilo.TEXTO2, 400);
            d.setLineSpacing(0, 1.12f);
            d.setPadding(m, 0, m, p.dp(14));
            carta.addView(d);
        }
        Rollo rollo = new Rollo(p);
        lista = new LinearLayout(p);
        lista.setOrientation(LinearLayout.VERTICAL);
        rollo.addView(lista, new LayoutParams(-1, -2));
        carta.addView(rollo, new LinearLayout.LayoutParams(-1, -2, 1));
        r = new Resorte(0.36f, 0.84f, 0.002f, x -> {
            carta.setTranslationY((1 - x) * (carta.getHeight() + p.dp(60)));
            velo.setAlpha(Math.max(0, Math.min(1, x)) * 0.55f);
        });
        r.alLlegar = () -> {
            if (!cerrando) return;
            p.quitar(this);
            if (alCerrar != null) alCerrar.run();
            if (luego != null) luego.run();
        };
    }

    Hoja vista(View v) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.setMargins(p.dp(22), 0, p.dp(22), p.dp(16));
        lista.addView(v, l);
        return this;
    }

    Hoja opcion(String icono, String texto, Runnable accion) { return fila(icono, texto, Estilo.TEXTO, accion); }
    Hoja peligro(String icono, String texto, Runnable accion) { return fila(icono, texto, Estilo.ROJO, accion); }
    Hoja elegible(String texto, boolean elegido, Runnable accion) { return fila(elegido ? Icono.TILDE : null, texto, elegido ? Estilo.ACENTO : Estilo.TEXTO, accion); }

    private Hoja fila(String icono, String texto, int color, Runnable accion) {
        if (hayFilas) {
            View raya = new View(p);
            raya.setBackgroundColor(0x26FFFFFF);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, 1);
            l.leftMargin = p.dp(22);
            lista.addView(raya, l);
        }
        hayFilas = true;
        LinearLayout f = new LinearLayout(p);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(p.dp(22), 0, p.dp(18), 0);
        f.setBackground(Estilo.fila(p, Estilo.NADA, Estilo.TARJETA3, 0));
        f.addView(Estilo.texto(p, texto, 17, color, 400), new LinearLayout.LayoutParams(0, -2, 1));
        if (icono != null) f.addView(Icono.vista(p, icono, color, 21));
        f.setOnClickListener(v -> { Estilo.toque(v); cerrar(accion); });
        lista.addView(f, new LinearLayout.LayoutParams(-1, p.dp(50)));
        return this;
    }

    /** Fila con su propio dibujo. Mantenerla apretada hace lo segundo. */
    Hoja propia(View f, Runnable accion, Runnable larga) {
        hayFilas = true;
        f.setBackground(Estilo.fila(p, Estilo.NADA, Estilo.TARJETA3, 0));
        f.setOnClickListener(v -> { Estilo.toque(v); cerrar(accion); });
        f.setOnLongClickListener(v -> { Estilo.golpe(v); cerrar(larga); return true; });
        lista.addView(f, new LinearLayout.LayoutParams(-1, -2));
        return this;
    }

    /** Campo de texto con su botón. */
    Hoja campo(String etiqueta, String valor, String boton, java.util.function.Consumer<String> accion) {
        vista(Estilo.texto(p, etiqueta, 13, Estilo.TEXTO2, 400));
        ((LinearLayout.LayoutParams) lista.getChildAt(lista.getChildCount() - 1).getLayoutParams()).bottomMargin = p.dp(6);
        EditText e = p.campo("");
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setText(valor);
        e.setBackground(Estilo.fondo(p, Estilo.TARJETA3, 11));
        e.setPadding(p.dp(13), p.dp(11), p.dp(13), p.dp(11));
        int punto = valor.lastIndexOf('.');
        Runnable hacer = () -> {
            String s = e.getText().toString().trim();
            if (s.isEmpty()) { e.requestFocus(); return; }
            cerrar(() -> accion.accept(s));
        };
        e.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setOnEditorActionListener((v, a, k) -> { hacer.run(); return true; });
        vista(e);
        vista(p.botonLleno(boton, hacer));
        e.post(() -> { p.teclado(e); e.setSelection(0, punto > 0 ? punto : valor.length()); });
        return this;
    }

    Hoja mostrar() {
        int alto = LayoutParams.WRAP_CONTENT;
        LayoutParams l = new LayoutParams(p.dp(400), alto, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        l.setMargins(0, p.dp(14), 0, p.dp(14));
        addView(carta, l);
        carta.setVisibility(INVISIBLE);
        p.poner(this);
        post(() -> { carta.setVisibility(VISIBLE); r.poner(0); r.ir(1); });
        return this;
    }

    void cerrar(Runnable despues) {
        if (cerrando) return;
        cerrando = true;
        luego = despues;
        p.sinTeclado();
        r.ir(0);
    }
}
