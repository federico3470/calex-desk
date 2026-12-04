package ar.calex.desk;

import android.Manifest;
import android.annotation.SuppressLint;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Primer encuentro: el robot se presenta y deja todo listo, paso por paso. Nada es obligatorio. */
@SuppressLint("ViewConstructor")
final class Bienvenida extends FrameLayout {
    private static final int HOLA = 0, COLOR = 1, MUSICA = 2, ARCHIVOS = 3, CELULAR = 4, VOZ = 5, CALEX = 6, FIN = 7;
    private static final int[] GESTOS = { Cara.SALUDO, Cara.GUINO, Cara.SILBAR, Cara.MIRAR, Cara.CURIOSO, Cara.SORPRESA, Cara.AMOR, Cara.FIESTA };

    private final Principal p;
    private final Cara cara;
    private final LinearLayout texto, puntos;
    private final TextView titulo, detalle, boton, saltar;
    private final FrameLayout extra;
    private final Resorte entra;
    private int paso;

    Bienvenida(Principal p) {
        super(p);
        this.p = p;
        setBackground(Estilo.fondo(p, Estilo.FONDO, 0));
        setClickable(true);
        LinearLayout todo = new LinearLayout(p);
        cara = new Cara(p, false, null);
        todo.addView(cara, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout der = new LinearLayout(p);
        der.setOrientation(LinearLayout.VERTICAL);
        der.setGravity(Gravity.CENTER_VERTICAL);
        der.setPadding(0, p.dp(16), p.dp(52), p.dp(16));
        texto = new LinearLayout(p);
        texto.setOrientation(LinearLayout.VERTICAL);
        titulo = Estilo.texto(p, "", 32, Estilo.TEXTO, 700);
        detalle = Estilo.texto(p, "", 18, Estilo.TEXTO2, 400);
        detalle.setLineSpacing(0, 1.15f);
        detalle.setPadding(0, p.dp(10), 0, p.dp(8));
        extra = new FrameLayout(p);
        texto.addView(titulo);
        texto.addView(detalle);
        texto.addView(extra, new LinearLayout.LayoutParams(-1, -2));
        der.addView(texto, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout pie = new LinearLayout(p);
        pie.setGravity(Gravity.CENTER_VERTICAL);
        boton = p.botonLleno("", this::hacer);
        pie.addView(boton, new LinearLayout.LayoutParams(-2, -2));
        saltar = Estilo.texto(p, "Ahora no", 17, Estilo.ACENTO, 600);
        saltar.setPadding(p.dp(20), p.dp(12), p.dp(20), p.dp(12));
        Estilo.boton(saltar, this::seguir);
        pie.addView(saltar);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = p.dp(18);
        der.addView(pie, lp);
        puntos = new LinearLayout(p);
        for (int i = 0; i <= FIN; i++) {
            View v = new View(p);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(p.dp(7), p.dp(7));
            l.rightMargin = p.dp(8);
            puntos.addView(v, l);
        }
        LinearLayout.LayoutParams lq = new LinearLayout.LayoutParams(-1, -2);
        lq.topMargin = p.dp(26);
        der.addView(puntos, lq);
        todo.addView(der, new LinearLayout.LayoutParams(0, -1, 1.05f));
        addView(todo, new LayoutParams(-1, -1));
        entra = new Resorte(0.5f, 0.86f, 0.002f, x -> {
            texto.setTranslationX((1 - x) * p.dp(50));
            texto.setAlpha(Math.max(0, Math.min(1, x)));
        });
        cara.mostrar(true);
        ir(HOLA);
    }

    void atras() { if (paso > 0) ir(paso - 1); else if (p.pref.getBoolean("bienvenida", false)) p.finBienvenida(); }

    private void seguir() { if (paso == FIN) p.finBienvenida(); else ir(paso + 1); }

    private void ir(int n) {
        paso = n;
        extra.removeAllViews();
        if (n == COLOR) extra.addView(PagAjustes.colores(p), new LayoutParams(-1, p.dp(60)));
        for (int i = 0; i <= FIN; i++) puntos.getChildAt(i).setBackground(Estilo.fondo(p, i == n ? Estilo.ACENTO : Estilo.TARJETA3, 10));
        pintar();
        entra.poner(0);
        entra.ir(1);
        cara.gesto(GESTOS[n]);
    }

    /** Vuelve de los ajustes de Android o cambió algo: se actualiza el paso en el que está. */
    void volver() { pintar(); }

    private boolean hecho() {
        switch (paso) {
            case MUSICA: return Musica.permitido(p);
            case ARCHIVOS: return p.tieneArchivos();
            case CELULAR: return !p.central.companero().isEmpty();
            case VOZ: return p.tiene(Manifest.permission.RECORD_AUDIO);
            case CALEX: return p.calex.dentro();
            default: return true;
        }
    }

    private void pintar() {
        String[][] t = {
            { "Hola, soy tu robot", "Vivo en tu escritorio. Te muestro la música, cuido tus archivos y te presto a Calex. Preparemos todo.", "Empezar" },
            { "Elegí mi color", "Es el color de toda la app. Cuando suena una canción, cambia al de la tapa.", "Me gusta" },
            { "¿Qué escuchás?", "Activá Calex Desk en la pantalla que se abre para que vea qué canción suena. Tus mensajes no se muestran, salvo que lo actives.", "Permitir ver la música" },
            { "Tus archivos a mano", "Para abrir, mover y buscar archivos, Android pide un permiso especial.", "Permitir archivos" },
            { "Tus dos celulares", "Conectá tu " + Equipo.otro(p) + " por Bluetooth para ver su música acá y pasar archivos, sin cables.", "Elegir celular" },
            { "Hablame", "Decí «Hey Calex» y te escucho, o «Calex, sonrojate» para verme en acción. Necesito el micrófono.", "Permitir micrófono" },
            { "Calex, siempre cerca", "Entrá con tu cuenta para charlar y para buscar archivos con tus palabras.", "Entrar a Calex" },
            { "Ya está todo", "Deslizá hacia los costados para cambiar de apartado. Si me tocás, me río.", "Ir con el robot" },
        };
        titulo.setText(t[paso][0]);
        detalle.setText(t[paso][1]);
        boolean pide = paso >= MUSICA && paso <= CALEX, listo = hecho();
        boton.setText(pide && listo ? "Listo, seguir" : t[paso][2]);
        saltar.setVisibility(pide && !listo ? VISIBLE : GONE);
    }

    private void hacer() {
        if (hecho()) { seguir(); return; }
        switch (paso) {
            case MUSICA: p.pedirMusica(); break;
            case ARCHIVOS: p.pedirArchivos(); break;
            case CELULAR: p.elegirCelular(); break;
            case VOZ: p.pedirMicrofono(this::pintar); break;
            default: p.entrar();
        }
    }
}
