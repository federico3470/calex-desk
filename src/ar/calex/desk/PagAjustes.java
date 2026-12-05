package ar.calex.desk;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Configuración, en grupos como los de iOS. */
@SuppressLint("ViewConstructor")
final class PagAjustes extends FrameLayout {
    private final Principal p;
    private final LinearLayout izq, der;
    private LinearLayout grupo;

    PagAjustes(Principal p) {
        super(p);
        this.p = p;
        Rollo rollo = new Rollo(p);
        LinearLayout todo = new LinearLayout(p);
        izq = new LinearLayout(p);
        der = new LinearLayout(p);
        izq.setOrientation(LinearLayout.VERTICAL);
        der.setOrientation(LinearLayout.VERTICAL);
        todo.addView(izq, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
        l.leftMargin = p.dp(20);
        todo.addView(der, l);
        rollo.addView(todo);
        addView(rollo, new LayoutParams(-1, -1));
    }

    void refrescar() { if (izq.getChildCount() > 0) armar(); }

    void armar() {
        izq.removeAllViews();
        der.removeAllViews();

        grupo(izq, "Color cuando no suena nada", null);
        grupo.addView(colores(p), new LinearLayout.LayoutParams(-1, p.dp(60)));
        llave("Tomar el color de la canción", "tapa", true, p::musica);

        grupo(izq, "Conexión por Bluetooth", null);
        fila(Equipo.otroTitulo(p), p.central.conectado() ? "Conectado" : p.central.companero().isEmpty() ? "Elegir" : "Buscando…", p::elegirCelular);
        fila("PC", p.central.conPc() ? "Conectada" : p.central.pc().isEmpty() ? "Elegir" : "Sin conexión", () -> p.elegirEquipo(true));

        grupo(izq, "Calex", null);
        if (p.calex.dentro()) fila(p.calex.cuenta().isEmpty() ? "Tu cuenta" : p.calex.cuenta(), "Salir", () ->
            new Hoja(p, "¿Salir de Calex?", "Tus charlas quedan guardadas en tu cuenta.").peligro(null, "Salir de la cuenta", () -> p.calex.salir(() -> { p.charla.salir(); armar(); })).mostrar());
        else fila("Entrar a Calex", "", p::entrar);
        int guardados = Memoria.datos(p).size();
        fila("Lo que Calex recuerda", guardados == 0 ? "Nada" : guardados == 1 ? "1 dato" : guardados + " datos", this::memoria);
        llave("Calex con el color de la música", "calexTono", true, p::musica);

        grupo(izq, "PC", "Lo copiado viaja entre la PC y los dos celulares. Las contraseñas no salen del celular.");
        llave("Notificaciones en la PC", "avisosPc", true, () -> { if (p.pref.getBoolean("avisosPc", true) && !Musica.permitido(p)) p.pedirMusica(); });
        llave("Compartir lo copiado", "portapapeles", true, null);
        llave("Mi música en la PC", "musicaEnPc", true, null);
        fila("Control de la PC", p.central.conPc() ? "Conectada" : p.central.sePuedePrender() ? "Prender" : "", p::controlPc);

        grupo(izq, "Permisos", null);
        permiso("Ver la música que suena", Musica.permitido(p), p::pedirMusica);
        permiso("Archivos", p.tieneArchivos(), p::pedirArchivos);
        permiso("Bluetooth", p.central.permiso(), () -> p.pedirBluetooth(this::armar));
        permiso("Micrófono", p.tiene(Manifest.permission.RECORD_AUDIO), () -> p.pedirMicrofono(this::armar));

        grupo(der, "Robot", null);
        llave("Mostrar la hora", "reloj", true, p.cara::invalidate);
        fila("Clima", p.pref.getString("ciudad", "").isEmpty() ? "Elegir ciudad" : p.pref.getString("ciudad", ""), () ->
            new Hoja(p, "Clima", null).campo("Ciudad", p.pref.getString("ciudad", ""), "Guardar ciudad", n -> p.clima.ciudad(n, (v, e) -> { p.avisar(e != null ? e : "El robot ya sabe el clima de " + v); armar(); })).mostrar());
        llave("Avisarme de mi agenda", "agenda", false, () -> p.pedirAgenda(p.clima::empezar));
        llave("Notificaciones en el robot", "avisos", false, () -> { if (Avisos.activos(p) && !Musica.permitido(p)) p.pedirMusica(); armar(); });
        if (Avisos.activos(p)) {
            fila("Elegir apps", "", () -> Avisos.elegir(p));
            llave("Mostrar también el mensaje", "avisosTexto", false, null);
        }
        llave("Micrófono siempre activo", "hey", true, p::vigilar);
        llave("Dormir de 1 a 6", "duerme", true, p::musica);
        fila("Volver solo después de", Ajustes.ESPERAS[p.pref.getInt("espera", 1)], () -> elegir("Volver solo después de", "espera", Ajustes.ESPERAS, 1));
        llave("Mostrar la canción al sonar", "musicaSola", true, null);
        llave("Mostrar la letra", "letra", true, p::musica);

        String[] hz = { "Variable", "Siempre " + Equipo.hz(p) + " Hz", "Ahorro" };
        grupo(der, "Pantalla", "Variable usa " + Equipo.hz(p) + " Hz cuando algo se mueve y baja a lo mínimo del panel cuando queda quieto.");
        fila("Frecuencia", hz[p.pref.getInt("hz", 0)], () -> elegir("Frecuencia", "hz", hz, 0));
        llave("Bajar el brillo a los 5 minutos", "atenuar", false, null);
        fila("Tamaño de las letras", Ajustes.LETRAS[Ajustes.letra(p)], () -> elegir("Tamaño de las letras", "letras", Ajustes.LETRAS, 1, p::recrear));
        llave("Vidrio líquido", "vidrio", true, p::recrear);

        grupo(der, "Calex Desk para " + Equipo.nombre(p), null);
        fila("Ver la bienvenida", "", p::empezarBienvenida);
        fila("Buscar actualizaciones", Version.NUMERO, () -> Novedad.buscar(p));
        der.addView(new View(p), new LinearLayout.LayoutParams(1, p.dp(10)));
        izq.addView(new View(p), new LinearLayout.LayoutParams(1, p.dp(10)));
    }

    private void elegir(String titulo, String clave, String[] opciones, int defecto) { elegir(titulo, clave, opciones, defecto, null); }

    private void elegir(String titulo, String clave, String[] opciones, int defecto, Runnable luego) {
        Hoja h = new Hoja(p, titulo, null);
        for (int i = 0; i < opciones.length; i++) {
            int n = i;
            h.elegible(opciones[i], p.pref.getInt(clave, defecto) == i, () -> {
                p.pref.edit().putInt(clave, n).apply();
                armar();
                p.reajustar();
                if (luego != null) luego.run();
            });
        }
        h.mostrar();
    }

    /** Lo que Calex recuerda: tocá un dato para borrarlo. */
    void memoria() {
        java.util.List<Memoria.Dato> l = Memoria.datos(p);
        Hoja h = new Hoja(p, "Lo que Calex recuerda", l.isEmpty() ? "Todavía nada. Decile «Calex, acordate que…» y lo guarda en este celular y en tu " + Equipo.otro(p) + "."
            : "Se guarda en tus celulares y viaja con cada mensaje. Tocá un dato para borrarlo.");
        for (int i = l.size() - 1; i >= 0; i--) {
            Memoria.Dato d = l.get(i);
            h.opcion(Icono.EQUIS, d.texto, () -> new Hoja(p, "¿Olvidar esto?", d.texto).peligro(null, "Olvidar", () -> { Memoria.quitar(p, d.id); armar(); memoria(); }).mostrar());
        }
        h.opcion(Icono.MAS, "Agregar un dato", () -> new Hoja(p, "Algo para que Calex recuerde", null)
            .campo("Por ejemplo: mi cumpleaños es el 5 de mayo", "", "Guardar", t -> { Memoria.agregar(p, t); armar(); p.avisar("Calex ya lo sabe"); }).mostrar());
        h.mostrar();
    }

    private void grupo(LinearLayout donde, String titulo, String nota) {
        TextView t = Estilo.texto(p, titulo, 15, Estilo.TEXTO2, 600);
        t.setPadding(p.dp(16), p.dp(donde.getChildCount() == 0 ? 2 : 20), 0, p.dp(7));
        donde.addView(t);
        grupo = new LinearLayout(p);
        grupo.setOrientation(LinearLayout.VERTICAL);
        grupo.setBackground(Estilo.fondo(p, Estilo.TARJETA, 18));
        grupo.setClipToOutline(true);
        donde.addView(grupo, new LinearLayout.LayoutParams(-1, -2));
        if (nota == null) return;
        TextView n = Estilo.texto(p, nota, 13, Estilo.TEXTO2, 400);
        n.setPadding(p.dp(16), p.dp(7), p.dp(16), 0);
        donde.addView(n);
    }

    private LinearLayout base(String texto) {
        if (grupo.getChildCount() > 0) {
            View raya = new View(p);
            raya.setBackgroundColor(0x1FFFFFFF);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, 1);
            l.leftMargin = p.dp(16);
            grupo.addView(raya, l);
        }
        LinearLayout f = new LinearLayout(p);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(p.dp(16), 0, p.dp(12), 0);
        f.addView(Estilo.unaLinea(Estilo.texto(p, texto, 17, Estilo.TEXTO, 400)), new LinearLayout.LayoutParams(0, -2, 1));
        grupo.addView(f, new LinearLayout.LayoutParams(-1, p.dp(48)));
        return f;
    }

    private void fila(String texto, String valor, Runnable r) {
        LinearLayout f = base(texto);
        f.addView(Estilo.texto(p, valor, 17, Estilo.TEXTO2, 400));
        if (r == null) return;
        f.setBackground(Estilo.fila(p, Estilo.NADA, Estilo.TARJETA2, 0));
        f.addView(Icono.vista(p, Icono.FLECHA, Estilo.TEXTO3, 17));
        f.setOnClickListener(v -> { Estilo.toque(v); r.run(); });
    }

    private void permiso(String texto, boolean si, Runnable r) {
        if (si) base(texto).addView(Icono.vista(p, Icono.TILDE, Estilo.VERDE, 21));
        else fila(texto, "Permitir", r);
    }

    private void llave(String texto, String clave, boolean defecto, Runnable r) {
        LinearLayout f = base(texto);
        Llave l = new Llave(p, p.pref.getBoolean(clave, defecto));
        l.setContentDescription(texto);
        l.setOnCheckedChangeListener((v, si) -> {
            p.pref.edit().putBoolean(clave, si).apply();
            if (r != null) r.run();
        });
        f.addView(l, new LinearLayout.LayoutParams(p.dp(51), p.dp(44)));
        f.setOnClickListener(v -> l.performClick());
    }

    /** Muestras de color; también las usa la bienvenida. */
    static LinearLayout colores(Principal p) {
        LinearLayout f = new LinearLayout(p);
        f.setGravity(Gravity.CENTER);
        for (int i = 0; i < Ajustes.TONOS.length; i++) {
            int n = i;
            View v = new Muestra(p, n);
            v.setContentDescription(Ajustes.COLORES[i]);
            Estilo.boton(v, () -> {
                p.pref.edit().putInt("color", n).apply();
                p.musica();
                for (int k = 0; k < f.getChildCount(); k++) f.getChildAt(k).invalidate();
            });
            f.addView(v, new LinearLayout.LayoutParams(0, p.dp(48), 1));
        }
        return f;
    }

    private static final class Muestra extends View {
        private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int n;

        Muestra(Context c, int n) { super(c); this.n = n; }

        @Override protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, y = getHeight() / 2f, d = getResources().getDisplayMetrics().density;
            boolean este = Ajustes.de(getContext()).getInt("color", 0) == n;
            q.setColor(Ajustes.TONOS[n]);
            q.setStyle(Paint.Style.FILL);
            c.drawCircle(x, y, (este ? 11.5f : 15) * d, q);
            if (!este) return;
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(2.5f * d);
            c.drawCircle(x, y, 17 * d, q);
        }
    }

    /** Interruptor de iOS: la perilla se estira mientras se toca. */
    private static final class Llave extends CompoundButton {
        private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Resorte r = new Resorte(0.34f, 0.78f, 0.003f, x -> invalidate()), e = new Resorte(0.25f, 0.9f, 0.003f, x -> invalidate());

        Llave(Context c, boolean si) {
            super(c);
            setButtonDrawable(null);
            setBackground(null);
            setClickable(true);
            super.setChecked(si);
            r.x = r.meta = si ? 1 : 0;
        }

        @Override public void setChecked(boolean si) {
            super.setChecked(si);
            if (r != null) r.ir(si ? 1 : 0);
        }

        @Override public boolean performClick() {
            Estilo.toque(this);
            return super.performClick();
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            if (e != null) e.ir(isPressed() ? 1 : 0);
        }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density, w = getWidth(), h = 31 * d, y = (getHeight() - h) / 2;
            q.setColor(Estilo.mezcla(Estilo.color(Estilo.TARJETA3), Estilo.VERDE, Math.max(0, Math.min(1, r.x))));
            c.drawRoundRect(0, y, w, y + h, h / 2, h / 2, q);
            float lado = 27 * d, an = lado + 6 * d * e.x, x = 2 * d + (w - 4 * d - an) * r.x;
            q.setColor(0xFFFFFFFF);
            c.drawRoundRect(x, y + 2 * d, x + an, y + 2 * d + lado, lado / 2, lado / 2, q);
        }
    }
}
