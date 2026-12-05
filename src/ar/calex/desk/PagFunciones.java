package ar.calex.desk;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Funciones ocultas: no aparecen en ningún lado hasta que las agregás. */
@SuppressLint("ViewConstructor")
final class PagFunciones extends LinearLayout {
    static final int BUSCAR = 0, COPIAR = 1, FOCO = 2, SONIDOS = 3, DECIDIR = 4, LAMPARA = 5, CAMARA = 6, CONTROL = 7;
    private static final String[][] QUE = {
        { "Encontrar el otro celular", "Lo hace sonar, aunque esté en silencio", Icono.BT },
        { "Pasar lo copiado", "Lo que copiaste acá se pega en el otro", Icono.HOJA },
        { "Concentración", "El robot cuenta el tiempo y te avisa", Icono.TILDE },
        { "Sonidos 8-bit", "El robot hace ruiditos cuando lo tocás", Icono.MUSICA },
        { "¿Sí o no?", "El robot decide por vos", Icono.CARA },
        { "Lámpara", "Toda la pantalla prendida con tu color", Icono.CALEX },
        { "Cámara para la PC", "Este celular como cámara web, por Wi-Fi", Icono.CAMARA },
        { "Control de la PC", "Prenderla, apagarla, bloquearla", Icono.PODER },
    };

    private final Principal p;
    private final LinearLayout grilla;
    private final TextView editar;
    private boolean editando;

    PagFunciones(Principal p) {
        super(p);
        this.p = p;
        setOrientation(VERTICAL);
        LinearLayout cabeza = new LinearLayout(p);
        cabeza.setGravity(Gravity.CENTER_VERTICAL);
        cabeza.addView(Estilo.texto(p, "Funciones", 24, Estilo.TEXTO, 700), new LayoutParams(0, -2, 1));
        editar = p.botonSuave("", () -> { editando = !editando; armar(); });
        cabeza.addView(editar, new LayoutParams(-2, -2));
        addView(cabeza, new LayoutParams(-1, p.dp(48)));
        Rollo rollo = new Rollo(p);
        grilla = new LinearLayout(p);
        grilla.setOrientation(VERTICAL);
        rollo.addView(grilla);
        LayoutParams l = new LayoutParams(-1, 0, 1);
        l.topMargin = p.dp(8);
        addView(rollo, l);
    }

    /** Las funciones nuevas vienen puestas; las demás se agregan a mano. */
    static boolean puesta(Context c, int f) { return Ajustes.de(c).getBoolean("funcion" + f, f >= CAMARA); }

    void armar() {
        grilla.removeAllViews();
        editar.setText(editando ? "Terminar" : "Agregar funciones");
        LinearLayout fila = null;
        int n = 0;
        for (int i = 0; i < QUE.length; i++) {
            if (!editando && !puesta(p, i)) continue;
            if (n % 3 == 0) {
                fila = new LinearLayout(p);
                LayoutParams l = new LayoutParams(-1, p.dp(132));
                l.bottomMargin = p.dp(12);
                grilla.addView(fila, l);
            }
            fila.addView(ficha(i), lugar(n++));
        }
        while (n % 3 != 0) fila.addView(new FrameLayout(p), lugar(n++));
        if (n > 0) return;
        TextView t = Estilo.texto(p, "Todavía no agregaste ninguna. Hay " + QUE.length + " funciones escondidas.", 17, Estilo.TEXTO2, 400);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, p.dp(90), 0, 0);
        grilla.addView(t, new LayoutParams(-1, -2));
    }

    private LayoutParams lugar(int n) {
        LayoutParams l = new LayoutParams(0, -1, 1);
        if (n % 3 != 0) l.leftMargin = p.dp(12);
        return l;
    }

    private LinearLayout ficha(int i) {
        boolean si = puesta(p, i);
        LinearLayout f = new LinearLayout(p);
        f.setOrientation(VERTICAL);
        f.setPadding(p.dp(18), p.dp(16), p.dp(14), p.dp(12));
        f.setBackground(Estilo.fila(p, Estilo.TARJETA, Estilo.TARJETA2, 20));
        LinearLayout a = new LinearLayout(p);
        ImageView icono = Icono.vista(p, QUE[i][2], Estilo.ACENTO, 26);
        icono.setScaleType(ImageView.ScaleType.FIT_START);
        a.addView(icono, new LayoutParams(0, p.dp(26), 1));
        if (editando) a.addView(Icono.vista(p, si ? Icono.TILDE : Icono.MAS, si ? Estilo.VERDE : Estilo.TEXTO2, 24));
        f.addView(a, new LayoutParams(-1, p.dp(26)));
        TextView t = Estilo.unaLinea(Estilo.texto(p, QUE[i][0], 18, Estilo.TEXTO, 600));
        t.setPadding(0, p.dp(12), 0, p.dp(2));
        f.addView(t);
        TextView d = Estilo.texto(p, i == FOCO && p.cara.cuenta() > 0 ? "Contando. Tocá para cambiar" : QUE[i][1], 14, Estilo.TEXTO2, 400);
        d.setMaxLines(2);
        f.addView(d);
        Estilo.boton(f, () -> {
            if (!editando) { usar(i); return; }
            p.pref.edit().putBoolean("funcion" + i, !si).apply();
            if (si && i == FOCO) p.concentrarse(0);
            armar();
        });
        return f;
    }

    private boolean conOtro() {
        if (p.central.conectado()) return true;
        if (p.central.companero().isEmpty()) p.elegirCelular();
        else p.avisar("El " + Equipo.otro(p) + " no está conectado. Abrí Calex Desk ahí también.");
        return false;
    }

    void usar(int i) {
        switch (i) {
            case BUSCAR:
                if (conOtro()) { p.central.sonar(); p.avisar("Tu " + Equipo.otro(p) + " está sonando"); }
                break;
            case COPIAR:
                ClipData c = p.getSystemService(ClipboardManager.class).getPrimaryClip();
                CharSequence s = c == null || c.getItemCount() == 0 ? null : c.getItemAt(0).coerceToText(p);
                if (s == null || s.length() == 0) p.avisar("No hay nada copiado");
                else if (s.length() > 200000) p.avisar("El texto copiado es demasiado largo");
                else if (conOtro()) { p.central.pasarTexto(s.toString()); p.avisar("Listo, pegalo en tu " + Equipo.otro(p)); }
                break;
            case FOCO:
                Hoja h = new Hoja(p, "Concentración", "Dejá Calex Desk abierto: el robot te avisa al terminar.");
                for (int m : new int[] { 5, 15, 25, 50 }) h.opcion(null, m + " minutos", () -> p.concentrarse(m));
                if (p.cara.cuenta() > 0) h.peligro(null, "Cancelar la cuenta", () -> { p.concentrarse(0); armar(); });
                h.mostrar();
                break;
            case SONIDOS:
                Pip.tocar(Cara.FIESTA);
                p.avisar("Ya está activo: tocá al robot");
                break;
            case DECIDIR: p.decidir(); break;
            case CAMARA: p.abrirCamara(); break;
            case CONTROL: p.controlPc(); break;
            case LAMPARA: p.prenderLampara(); break;
        }
    }
}
