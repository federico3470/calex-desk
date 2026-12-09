package ar.calex.desk;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Pantalla única: la cara y los demás apartados. */
public class Principal extends Activity implements Central.Vista {
    static final int CARA = 0, MUSICA = 1, ARCHIVOS = 2, CALEX = 3, FUNCIONES = 4, AJUSTES = 5, PC = 6;

    Central central;
    Calex calex;
    Voz voz;
    Cara cara;
    SharedPreferences pref;
    PagMusica musica;
    PagArchivos archivos;
    PagCalex charla;
    PagFunciones funciones;
    PagAjustes ajustes;
    private PagPc pc;
    Clima clima;
    Listas listas;
    private Puntero puntero;
    private PanelAvisos panel;
    private long rueda;
    private FrameLayout raiz;
    private Paginas paginas;
    private View lampara;
    private Camara camara;
    private Rapido menuRapido;
    private float bajaX, bajaY;
    private boolean bajando;
    private TextView aviso, subtitulo;
    private LinearLayout puntos, menu;
    private Bienvenida bienvenida;
    private Resorte subeAviso;
    private Calex.Pedido pedido;
    private final List<Hoja> hojas = new ArrayList<>();
    private final Handler hilo = new Handler(Looper.getMainLooper());
    private final Runnable ocio = this::ocioso, bajaAviso = () -> subeAviso.ir(0), lento = () -> pantalla(false), atenuar = () -> brillo(0.12f);
    private final Runnable silencio = this::sinMusica;
    private boolean abierta, sonaba, tecladoAbierto, rapido;
    private Runnable trasPermiso;
    private String arteTono = "";
    private android.graphics.Bitmap tapaTono;
    private int tonoTapa;
    private final android.content.ClipboardManager.OnPrimaryClipChangedListener copio = this::mirarCopiado;

    int dp(float n) { return Estilo.dp(this, n); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Estilo.vidrio = Ajustes.de(this).getBoolean("vidrio", true);
        pref = Ajustes.de(this);
        central = Central.de(this);
        calex = new Calex(this);
        voz = new Voz(this, this::vigilar);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;

        raiz = new FrameLayout(this);
        raiz.setBackground(Estilo.fondo(this, Estilo.FONDO, 0));
        cara = new Cara(this, true, new Cara.Oyente() {
            @Override public void seMueve(boolean si) { if (si) acelerar(); }
            @Override public void hablar() { charlarConVoz(); }
        });
        clima = new Clima(this, new Clima.Vista() {
            @Override public void dia(String i, String k, String a) { cara.dia(i, k, a); if (saludando == 2) subtitulo(clima.resumen()); if (bloqueo != null) bloqueo.invalidate(); madrugar(); }
            @Override public void avisar(String t, int g) {
                Principal.this.avisar(t);
                if (paginas.pagina() == CARA && cara.estado() == Cara.LIBRE) cara.gesto(g);
            }
        });
        listas = new Listas(this);
        musica = new PagMusica(this);
        archivos = new PagArchivos(this);
        charla = new PagCalex(this);
        funciones = new PagFunciones(this);
        ajustes = new PagAjustes(this);
        pc = new PagPc(this);
        paginas = new Paginas(this, this::cambio);
        for (View v : new View[] { cara, musica, archivos, charla, funciones, ajustes }) paginas.agregar(v, true);
        paginas.agregar(pc, false);
        raiz.addView(paginas, new FrameLayout.LayoutParams(-1, -1));
        subtitulo = Estilo.texto(this, "", 19, Estilo.TEXTO, 600);
        subtitulo.setGravity(Gravity.CENTER);
        subtitulo.setMaxLines(2);
        subtitulo.setEllipsize(android.text.TextUtils.TruncateAt.START);
        subtitulo.setShadowLayer(dp(6), 0, 0, 0xFF000000);
        FrameLayout.LayoutParams ls = new FrameLayout.LayoutParams(dp(620), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        ls.bottomMargin = dp(40);
        raiz.addView(subtitulo, ls);
        subtitulo.setVisibility(View.GONE);
        aviso = Estilo.texto(this, "", 15, Estilo.TEXTO, 600);
        aviso.setPadding(dp(20), dp(11), dp(20), dp(11));
        aviso.setBackground(Estilo.fondo(this, Estilo.TARJETA3, 30));
        aviso.setMaxWidth(dp(560));
        aviso.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout.LayoutParams la = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        la.topMargin = dp(12);
        raiz.addView(aviso, la);
        subeAviso = new Resorte(0.4f, 0.75f, 0.002f, x -> { aviso.setTranslationY((x - 1) * dp(90)); aviso.setVisibility(x > 0.01f ? View.VISIBLE : View.INVISIBLE); });
        subeAviso.poner(0);
        menu = navChip();
        FrameLayout.LayoutParams lm = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        lm.topMargin = dp(14);
        lm.leftMargin = dp(24);
        raiz.addView(menu, lm);
        puntos = new LinearLayout(this);
        puntos.setOrientation(LinearLayout.HORIZONTAL);
        puntos.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams lpun = new FrameLayout.LayoutParams(-2, dp(30), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lpun.bottomMargin = dp(6);
        raiz.addView(puntos, lpun);
        puntero = new Puntero(this);
        raiz.addView(puntero, new FrameLayout.LayoutParams(dp(24), dp(32)));
        setContentView(raiz);

        raiz.setOnApplyWindowInsetsListener((v, i) -> {
            Insets corte = i.getInsets(WindowInsets.Type.displayCutout());
            int teclado = i.getInsets(WindowInsets.Type.ime()).bottom, lado = Math.max(dp(26), Math.max(corte.left, corte.right) + dp(8));
            tecladoAbierto = teclado > 0;
            int pie = dp(tecladoAbierto ? 8 : 14);
            for (View pag : new View[] { musica, archivos, funciones, ajustes, pc }) pag.setPadding(lado, dp(14), lado, pie);
            charla.setPadding(corte.left, 0, corte.right, 0); // su interfaz ya trae sus propios márgenes
            paginas.setPadding(0, 0, 0, 0);
            FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) paginas.getLayoutParams();
            if (l.bottomMargin != teclado) { l.bottomMargin = teclado; paginas.setLayoutParams(l); }
            for (Hoja h : hojas) h.setPadding(0, 0, 0, teclado);
            navegacion();
            return WindowInsets.CONSUMED;
        });
        getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(x -> { if (!tecladoAbierto) inmersivo(); });

        if (!pref.getBoolean("bienvenida", false)) empezarBienvenida();
        cambio(CARA);
        recibir(getIntent());
    }

    void empezarBienvenida() {
        bienvenida = new Bienvenida(this);
        raiz.addView(bienvenida, raiz.indexOfChild(aviso), new FrameLayout.LayoutParams(-1, -1));
        cara.mostrar(false);
        navegacion();
    }

    void finBienvenida() {
        pref.edit().putBoolean("bienvenida", true).apply();
        raiz.removeView(bienvenida);
        bienvenida = null;
        ir(CARA);
        cara.mostrar(true);
        cara.gesto(Cara.FIESTA);
        musica();
        vigilar();
        navegacion();
    }

    private void inmersivo() {
        WindowInsetsController c = getWindow().getInsetsController();
        if (c == null) return;
        c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        c.hide(WindowInsets.Type.systemBars());
    }

    @Override public void onWindowFocusChanged(boolean si) {
        super.onWindowFocusChanged(si);
        if (!si) return;
        inmersivo();
        mirarCopiado(); // Android solo deja leer lo copiado con la app al frente: lo que copiaste en otra app se manda al volver
    }

    /** Lo copiado acá va a la PC y al otro celular. Las contraseñas (marcadas como sensibles) no salen del celular. */
    private void mirarCopiado() {
        try {
            android.content.ClipData c = getSystemService(android.content.ClipboardManager.class).getPrimaryClip();
            if (c == null || c.getItemCount() == 0) return;
            android.os.PersistableBundle x = c.getDescription().getExtras();
            if (x != null && x.getBoolean("android.content.extra.IS_SENSITIVE", false)) return;
            CharSequence t = c.getItemAt(0).getText();
            if (t != null) central.copiado(t.toString());
        } catch (RuntimeException e) {
            // otra app lo está usando o es demasiado grande
        }
    }

    @Override protected void onResume() {
        super.onResume();
        abierta = true;
        central.mirar(this);
        central.frente(true);
        inmersivo();
        musica();
        enlace();
        archivos.volver();
        if (bienvenida != null) bienvenida.volver();
        cara.mostrar(bienvenida == null && bloqueo == null && paginas.pagina() == CARA);
        tocado();
        vigilar();
        focoPintar(); // si la app se reabrió en el medio de una concentración
        Novedad.obligar(this);
        if (bienvenida == null && pref.getBoolean("hey", true) && !tiene(Manifest.permission.RECORD_AUDIO) && !pref.getBoolean("pidioMic", false)) {
            pref.edit().putBoolean("pidioMic", true).apply();
            pedirMicrofono(this::vigilar);
        }
        clima.empezar();
        madrugar();
        hilo.postDelayed(this::buenDia, 900);
        getSystemService(android.content.ClipboardManager.class).addPrimaryClipChangedListener(copio);
        hilo.postDelayed(charla::preparar, 2500); // así Calex abre al instante
        if (cara.cuenta() > 0) hilo.postDelayed(alarma, Math.max(0, cara.cuenta() - System.currentTimeMillis()));
    }

    @Override protected void onPause() {
        abierta = false;
        if (saludando > 0) subtitulo("");
        saludando = 0;
        madrugar();
        clima.parar();
        central.dejar(this);
        central.frente(false);
        hilo.removeCallbacksAndMessages(null);
        getSystemService(android.content.ClipboardManager.class).removePrimaryClipChangedListener(copio);
        cerrarCamara();
        cara.mostrar(false);
        musica.mostrar(false);
        charla.callar();
        cortarVoz();
        apagarLampara();
        cerrarAvisos();
        puntero.salir();
        tecladoDeLaPc();
        brillo(-1);
        super.onPause();
    }

    @Override protected void onDestroy() { charla.cerrar(); voz.cerrar(); super.onDestroy(); }

    void ir(int i) { paginas.ir(i, true); }

    private void cambio(int i) {
        cara.mostrar(i == CARA && bienvenida == null && bloqueo == null);
        musica.mostrar(i == MUSICA);
        if (charla.getParent() != null) charla.mostrar(i == CALEX);
        if (i != CALEX && i != ARCHIVOS) sinTeclado();
        if (i != CARA) cortarVoz();
        if (i == AJUSTES) ajustes.armar();
        if (i == FUNCIONES) funciones.armar();
        if (i == ARCHIVOS) archivos.volver();
        programarOcio();
        navegacion();
    }

    // ---------- qué mostrar cuando nadie toca nada ----------

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_UP) tocado(); else acelerar();
        if (a == MotionEvent.ACTION_UP && atento) hilo.post(this::buenDia);
        if (deslizaMenu(e)) return true;
        return super.dispatchTouchEvent(e);
    }

    /** Deslizar hacia abajo desde la parte de arriba (en el robot, la música o la PC) baja el menú rápido. */
    private boolean deslizaMenu(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            int pg = paginas.pagina();
            bajando = e.getY() < raiz.getHeight() * 0.4f && (pg == CARA || pg == MUSICA || pg == PC) && menuRapido == null && hojas.isEmpty()
                && bloqueo == null && panel == null && bienvenida == null && lampara == null && camara == null;
            bajaX = e.getX();
            bajaY = e.getY();
            return false;
        }
        if (!bajando) return false;
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { bajando = false; return false; }
        float dx = e.getX() - bajaX, dy = e.getY() - bajaY;
        if (Math.abs(dx) > dp(30) && Math.abs(dx) > dy) { bajando = false; return false; } // es un cambio de apartado
        if (dy < dp(56) || dy < Math.abs(dx) * 2) return false;
        bajando = false;
        MotionEvent c = MotionEvent.obtain(e);
        c.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(c);
        c.recycle();
        abrirMenuRapido();
        return true;
    }

    void abrirMenuRapido() {
        if (menuRapido != null || bloqueo != null || bienvenida != null) return;
        Estilo.golpe(raiz);
        menuRapido = new Rapido(this);
        raiz.addView(menuRapido, raiz.indexOfChild(aviso), new FrameLayout.LayoutParams(-1, -1));
        menuRapido.mostrar();
        desenfocar();
        navegacion();
    }

    void quitarRapido(Rapido r) {
        raiz.removeView(r);
        if (menuRapido == r) menuRapido = null;
        desenfocar();
        navegacion();
    }

    /** «Menú» a la vista: así no hay que adivinar el gesto de deslizar desde arriba. */
    private LinearLayout navChip() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER);
        c.setPadding(dp(14), dp(8), dp(18), dp(8));
        c.setBackground(Estilo.fondo(this, Estilo.TARJETA2, 30));
        c.addView(Icono.vista(this, Icono.RAPIDO, Estilo.ACENTO, 18), new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView t = Estilo.texto(this, "Menú", 16, Estilo.TEXTO, 600);
        t.setPadding(dp(8), 0, 0, 0);
        c.addView(t);
        c.setContentDescription("Abrir el menú rápido");
        return Estilo.boton(c, this::abrirMenuRapido);
    }

    private android.graphics.drawable.Drawable puntoOn, puntoOff;

    /** Puntos abajo: cuántos apartados hay, cuál se está viendo y a cuál se puede saltar tocándolo. */
    private void navegacion() {
        if (puntos == null) return;
        boolean limpio = bienvenida == null && bloqueo == null && menuRapido == null && hojas.isEmpty()
            && panel == null && camara == null && lampara == null && paginas.getVisibility() == View.VISIBLE;
        menu.setVisibility(limpio && !tecladoAbierto && paginas.pagina() == CARA ? View.VISIBLE : View.GONE);
        if (!limpio) { puntos.setVisibility(View.GONE); return; }
        int n = paginas.cuantos();
        if (puntos.getChildCount() != n) {
            puntos.removeAllViews();
            if (puntoOn == null) { puntoOn = Estilo.fondo(this, Estilo.ACENTO, 30); puntoOff = Estilo.fondo(this, Estilo.TARJETA3, 30); }
            for (int i = 0; i < n; i++) {
                FrameLayout caja = new FrameLayout(this);
                caja.addView(new View(this), new FrameLayout.LayoutParams(dp(7), dp(7), Gravity.CENTER));
                caja.setContentDescription("Ir al apartado " + (i + 1));
                int id = paginas.enLugar(i + 1);
                caja.setOnClickListener(v -> { Estilo.toque(caja); ir(id); });
                puntos.addView(caja, new LinearLayout.LayoutParams(dp(30), dp(30)));
            }
        }
        int actual = paginas.lugarActual();
        for (int i = 0; i < n; i++) {
            FrameLayout caja = (FrameLayout) puntos.getChildAt(i);
            View bola = caja.getChildAt(0);
            int t = dp(i == actual ? 11 : 7);
            FrameLayout.LayoutParams lb = (FrameLayout.LayoutParams) bola.getLayoutParams();
            if (lb.width != t) { lb.width = lb.height = t; bola.setLayoutParams(lb); }
            bola.setBackground(i == actual ? puntoOn : puntoOff);
        }
        puntos.setVisibility(n > 1 ? View.VISIBLE : View.GONE);
        puntos.bringToFront();
    }

    /** Vidrio líquido: con un menú abierto, lo de atrás se ve borroso a través de él. */
    private void desenfocar() {
        if (Build.VERSION.SDK_INT < 31) return;
        boolean si = Estilo.vidrio && (menuRapido != null || !hojas.isEmpty());
        float r = dp(22);
        paginas.setRenderEffect(si ? android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP) : null);
    }

    /** Cambió el tamaño de letra o el vidrio: se arma la pantalla de nuevo. */
    void recrear() { hilo.postDelayed(this::recreate, 350); }

    /** Letras grandes en toda la app: se agranda la escala de letra de Android solo para Calex Desk. */
    @Override protected void attachBaseContext(android.content.Context b) {
        android.content.res.Configuration c = new android.content.res.Configuration(b.getResources().getConfiguration());
        c.fontScale *= Ajustes.ESCALA[Ajustes.letra(b)];
        super.attachBaseContext(b.createConfigurationContext(c));
    }

    private void tocado() {
        acelerar();
        programarOcio();
        if (lampara == null) brillo(-1);
        hilo.removeCallbacks(atenuar);
        if (pref.getBoolean("atenuar", false)) hilo.postDelayed(atenuar, 300000);
    }

    private void programarOcio() {
        hilo.removeCallbacks(ocio);
        int s = Ajustes.ESPERA[pref.getInt("espera", 1)];
        if (s > 0) hilo.postDelayed(ocio, s * 1000L);
    }

    private boolean ocupado() { return menuRapido != null || bloqueo != null || panel != null || bienvenida != null || lampara != null || camara != null || !hojas.isEmpty() || tecladoAbierto || charla.ocupado() || archivos.ocupado(); }

    private void ocioso() {
        if (ocupado()) { programarOcio(); return; }
        ir(sonaba && pref.getBoolean("musicaSola", true) ? MUSICA : CARA);
    }

    /** Sin música manda el robot. */
    private void sinMusica() { if (!sonaba && paginas.pagina() == MUSICA && !ocupado()) ir(CARA); }

    @Override public void musica() {
        Musica.Tema t = central.tema();
        boolean suena = t != null && t.suena;
        musica.poner(t);
        estadoCara();
        // toda la app toma el color de la tapa; sin música, el que elegiste en Ajustes
        int tono = Ajustes.tono(this);
        if (suena && t.arte != null && pref.getBoolean("tapa", true)) {
            String clave = t.titulo + t.artista + t.arte.getWidth();
            if (tapaTono != t.arte || !clave.equals(arteTono)) { tonoTapa = Estilo.deTapa(t.arte); tapaTono = t.arte; arteTono = clave; }
            tono = tonoTapa;
        }
        Estilo.tenir(raiz, tono);
        charla.tono(pref.getBoolean("calexTono", true) ? tono : 0); // Calex también toma el color
        central.luz(tono);
        if (suena != sonaba) {
            sonaba = suena;
            vigilar();
            hilo.removeCallbacks(silencio);
            if (!suena) hilo.postDelayed(silencio, 8000);
            else if (paginas.pagina() == CARA && pref.getBoolean("musicaSola", true) && !ocupado() && cara.estado() != Cara.ESCUCHA && cara.estado() != Cara.PIENSA && cara.estado() != Cara.HABLA) ir(MUSICA);
        }
    }

    private void estadoCara() {
        int e = cara.estado();
        if (e == Cara.ESCUCHA || e == Cara.PIENSA || e == Cara.HABLA) return;
        Musica.Tema t = central.tema();
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        cara.estado(t != null && t.suena ? Cara.BAILA : h >= 1 && h < 6 && pref.getBoolean("duerme", true) ? Cara.DUERME : Cara.LIBRE);
    }

    @Override public void enlace() {
        boolean hay = central.conPc();
        if (hay && !paginas.esta(PC)) { paginas.aparecer(PC, 1); avisar("PC conectada. Su monitoreo está al lado del robot."); }
        else if (!hay) { paginas.desaparecer(PC); puntero.salir(); sinPc(); }
        tecladoDeLaPc();
        ajustes.refrescar();
        charla.sesion();
        if (bienvenida != null) bienvenida.volver();
        navegacion();
    }

    @Override public void archivo(String nombre, boolean sale, int p, String error) {
        if (error != null) avisar((sale ? "No se envió " : "No llegó ") + nombre + ": " + error);
        else if (p < 100) avisar((sale ? "Enviando " : "Recibiendo ") + nombre + " · " + p + " %");
        else {
            avisar(sale ? nombre + " llegó bien" : nombre + " se guardó en Descargas/Calex");
            if (!sale) archivos.volver();
        }
    }

    // ---------- hablar con el robot ----------

    private void charlarConVoz() {
        int e = cara.estado();
        if (e == Cara.ESCUCHA || e == Cara.PIENSA || e == Cara.HABLA) { cortarVoz(); return; }
        if (!calex.dentro()) { avisar("Primero entrá a Calex desde Ajustes"); cara.gesto(Cara.NO); return; }
        pedirMicrofono(() -> {
            cara.estado(Cara.ESCUCHA);
            subtitulo("Te escucho…");
            voz.escuchar(new Voz.Oyente() {
                @Override public void parcial(String s) { subtitulo(s); }
                @Override public void listo(String s, String error) {
                    if (s.isEmpty()) { cortarVoz(); if (error != null) avisar(error); else cara.gesto(Cara.CURIOSO); return; }
                    subtitulo(s);
                    cara.estado(Cara.PIENSA);
                    pedido = calex.hablar(s, null, null, true, new Calex.Respuesta() {
                        @Override public void parte(String todo) { }
                        @Override public void fin(String todo, String fallo) {
                            if (cara.estado() != Cara.PIENSA) return;
                            if (fallo != null) { cortarVoz(); avisar(fallo); cara.gesto(Cara.TRISTE); return; }
                            cara.estado(Cara.HABLA);
                            subtitulo(todo);
                            voz.decir(todo, Principal.this::cortarVoz);
                        }
                    });
                }
            });
        });
    }

    /** El robot se sorprende y muestra quién escribió; en los demás apartados aparece arriba, sin interrumpir. */
    @Override public void aviso(String app, String quien, String texto) {
        String t = (app.isEmpty() ? "" : app + " · ") + quien + (texto.isEmpty() ? "" : "\n" + texto);
        int e = cara.estado();
        if (bloqueo != null) { avisar(app.isEmpty() ? "Notificación nueva" : app + " · notificación nueva"); return; } // bloqueada no muestra quién ni qué
        if (bienvenida != null || paginas.pagina() != CARA || e == Cara.ESCUCHA || e == Cara.PIENSA || e == Cara.HABLA) { avisar(t); return; }
        acelerar();
        brillo(-1);
        cara.gesto(Cara.SORPRESA);
        if (PagFunciones.puesta(this, PagFunciones.SONIDOS)) Pip.tocar(Cara.SORPRESA);
        subtitulo(t);
        hilo.removeCallbacks(borraAviso);
        hilo.postDelayed(borraAviso, 7000 + texto.length() * 30L);
    }

    private final Runnable borraAviso = () -> {
        int e = cara.estado();
        if (e != Cara.ESCUCHA && e != Cara.PIENSA && e != Cara.HABLA) subtitulo("");
    };

    @Override public void raton(String s) {
        if (s.equals("n")) { alternarAvisos(); return; }
        if (s.startsWith("w ") && girar(s.startsWith("w -") ? 1 : -1)) return;
        if (s.startsWith("k")) escribir(s.substring(1));
        else if (s.startsWith("t ")) tecla(s.substring(2).split(" "));
        else puntero.orden(s);
        tecladoDeLaPc();
    }

    /** Con el cursor de la PC acá, el teclado también es el de la PC: el de la pantalla taparía todo. */
    private void tecladoDeLaPc() {
        boolean con = puntero.getVisibility() == View.VISIBLE, estaba = (getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM) != 0;
        if (con != estaba) getWindow().setFlags(con ? WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM : 0, WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
    }

    // ---------- panel de notificaciones ----------

    private final Runnable cierraAvisos = this::cerrarAvisos;

    private void alternarAvisos() {
        tocado();
        if (bloqueo != null) { bloqueo.ayudar(); return; }
        if (panel != null) { cerrarAvisos(); return; }
        if (bienvenida != null) return;
        panel = new PanelAvisos(this);
        raiz.addView(panel, raiz.indexOfChild(aviso), new FrameLayout.LayoutParams(-1, -1));
        central.aPc("p 1"); // mientras está abierto, la rueda del mouse es para pasar notificaciones
        usandoAvisos();
        navegacion();
    }

    void usandoAvisos() {
        hilo.removeCallbacks(cierraAvisos);
        hilo.postDelayed(cierraAvisos, 15000);
    }

    void cerrarAvisos() {
        if (panel == null) return;
        hilo.removeCallbacks(cierraAvisos);
        raiz.removeView(panel);
        panel = null;
        central.aPc("p 0");
        navegacion();
    }

    /** Rueda del mouse: pasa notificaciones; en el robot y en música, que no tienen nada que bajar, pasa de apartado. */
    private boolean girar(int d) {
        if (bloqueo != null) return true;
        if (panel != null) { panel.mover(d); return true; }
        if (!hojas.isEmpty() || bienvenida != null || (paginas.pagina() != CARA && paginas.pagina() != MUSICA)) return false;
        long ya = System.currentTimeMillis();
        if (ya - rueda > 380) { rueda = ya; tocado(); paginas.correr(d); }
        return true;
    }

    /** Escribe donde esté el cursor de texto; si no hay ninguno, le escribe a Calex. */
    private void escribir(String s) {
        tocado();
        if (bloqueo != null) { bloqueo.ayudar(); return; }
        View f = getCurrentFocus();
        if (!(f instanceof EditText)) {
            if (bienvenida != null || !hojas.isEmpty()) return;
            ir(CALEX);
            charla.escribir(s);
            return;
        }
        EditText e = (EditText) f;
        int a = Math.max(0, Math.min(e.getSelectionStart(), e.getSelectionEnd())), b = Math.max(a, Math.max(e.getSelectionStart(), e.getSelectionEnd()));
        e.getText().replace(a, b, s);
    }

    /** Teclas que no escriben: borrar, flechas, Enter. El segundo dato dice si va con Ctrl. */
    private void tecla(String[] t) {
        tocado();
        if (bloqueo != null) { bloqueo.ayudar(); return; }
        int k;
        try { k = Integer.parseInt(t[0]); } catch (NumberFormatException e) { return; }
        View f = getCurrentFocus();
        if (k == android.view.KeyEvent.KEYCODE_ENTER && f instanceof EditText) { ((EditText) f).onEditorAction(((EditText) f).getImeOptions() & EditorInfo.IME_MASK_ACTION); return; }
        if (!(f instanceof EditText) && !charla.tieneFoco()) return;
        int meta = t.length > 1 && t[1].contains("c") ? android.view.KeyEvent.META_CTRL_ON | android.view.KeyEvent.META_CTRL_LEFT_ON : 0;
        if (t.length > 1 && t[1].contains("s")) meta |= android.view.KeyEvent.META_SHIFT_ON | android.view.KeyEvent.META_SHIFT_LEFT_ON;
        if (!(f instanceof EditText)) { charla.tecla(k, meta); return; }
        long ya = android.os.SystemClock.uptimeMillis();
        for (int a : new int[] { android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP }) f.dispatchKeyEvent(new android.view.KeyEvent(ya, ya, a, k, 0, meta));
    }

    private android.widget.TextView foco;
    private final Runnable focoTic = this::focoPintar;

    /** El tiempo de concentración que empezó en la PC, arriba de todo. Mantené apretado para terminarlo. */
    private void focoPintar() {
        hilo.removeCallbacks(focoTic);
        long resta = central.focoHasta() - System.currentTimeMillis();
        if (resta <= 0) { if (foco != null) foco.setVisibility(View.GONE); return; }
        if (foco == null) {
            foco = new android.widget.TextView(this);
            foco.setTextColor(0xFFFFFFFF);
            foco.setTextSize(17);
            foco.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            foco.setFontFeatureSettings("tnum");
            foco.setPadding(dp(18), dp(8), dp(18), dp(8));
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0xE61B1917);
            g.setCornerRadius(dp(22));
            g.setStroke(dp(1), 0x33FFFFFF);
            foco.setBackground(g);
            foco.setOnLongClickListener(v -> { central.terminarFoco(); avisar("Terminaste la concentración"); return true; });
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL);
            lp.topMargin = dp(14);
            raiz.addView(foco, lp);
        }
        long s = (resta + 999) / 1000;
        foco.setText("Concentración  " + (s / 60) + ":" + String.format(java.util.Locale.ROOT, "%02d", s % 60));
        foco.setVisibility(View.VISIBLE);
        foco.bringToFront();
        hilo.postDelayed(focoTic, 1000);
    }

    @Override public void dePc(org.json.JSONObject j) {
        if ("foco".equals(j.optString("t"))) { boolean estaba = foco != null && foco.getVisibility() == View.VISIBLE; focoPintar(); if (j.optLong("hasta") == 0 && estaba) avisar("Terminó la concentración"); return; }
        if (j.has("n")) { tocado(); atajo(j.optInt("n")); return; }
        if ("hecho".equals(j.optString("t"))) { avisar(j.optString("s")); return; }
        pc.poner(j);
        // promedio de unos segundos, y margen para dejar de sudar: un pico suelto no cuenta
        esfuerzo += (Math.max(j.optInt("cpu"), j.optInt("gpuC") >= 85 ? 100 : 0) - esfuerzo) * 0.18f;
        suda = esfuerzo > (suda ? 60 : 82);
        Pip.mudo = j.optInt("llamada") == 1;
        cara.pc(suda, j.optInt("juego") == 1, Pip.mudo);
    }

    private float esfuerzo;
    private boolean suda;

    private void sinPc() {
        esfuerzo = 0;
        suda = Pip.mudo = false;
        cara.pc(false, false, false);
    }

    // ---------- buen día ----------

    private int saludando; // 1 se está despertando, 2 muestra el día
    private boolean atento;
    private float quieto;
    private final android.hardware.SensorEventListener mano = new android.hardware.SensorEventListener() {
        @Override public void onSensorChanged(android.hardware.SensorEvent e) {
            float f = e.values[0] + e.values[1] * 2 + e.values[2] * 3; // cambia si se inclina o se levanta
            if (quieto != 0 && Math.abs(f - quieto) > 5) buenDia();
            quieto = quieto == 0 ? f : quieto + (f - quieto) * 0.2f;
        }
        @Override public void onAccuracyChanged(android.hardware.Sensor s, int n) { }
    };

    private static String hoy() { return java.time.LocalDate.now().toString(); }

    private boolean faltaSaludar() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 6 && h < 12 && saludando == 0 && bienvenida == null && !hoy().equals(pref.getString("buenDia", ""));
    }

    /** A la mañana, hasta saludar, se fija si alguien agarra el celular. El resto del día el sensor queda apagado. */
    private void madrugar() {
        boolean si = abierta && faltaSaludar();
        if (si == atento) return;
        atento = si;
        quieto = 0;
        android.hardware.SensorManager s = getSystemService(android.hardware.SensorManager.class);
        android.hardware.Sensor a = s.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
        if (si && a != null) s.registerListener(mano, a, android.hardware.SensorManager.SENSOR_DELAY_NORMAL); else s.unregisterListener(mano);
    }

    /** La primera vez del día el robot se despierta y cuenta el clima y la agenda. Solo si está a la vista: no saca a nadie de otro apartado. */
    private void buenDia() {
        int e = cara.estado();
        if (!abierta || !faltaSaludar() || paginas.pagina() != CARA || ocupado() || e == Cara.ESCUCHA || e == Cara.PIENSA || e == Cara.HABLA) return;
        saludando = 1;
        tocado();
        estadoCara();
        hilo.postDelayed(() -> cara.gesto(Cara.BOSTEZO), 500);
        hilo.postDelayed(() -> {
            saludando = 2;
            pref.edit().putString("buenDia", hoy()).apply();
            madrugar();
            cara.gesto(Cara.SALUDO);
            subtitulo(clima.resumen());
            hilo.removeCallbacks(borraAviso);
        }, 3700);
        hilo.postDelayed(() -> { saludando = 0; borraAviso.run(); }, 17000);
    }

    /** Los números siguen el orden en que se deslizan los apartados: 1 es el robot. */
    private boolean atajo(int n) {
        if (n == 0) { bloquear(bloqueo == null); return true; }
        if (bloqueo != null) { bloqueo.ayudar(); return false; }
        int cual = paginas.enLugar(n);
        if (cual < 0 || bienvenida != null || !hojas.isEmpty()) return false;
        ir(cual);
        return true;
    }

    // ---------- pantalla bloqueada ----------

    private Bloqueo bloqueo;

    /** Ctrl + Enter + 0: tapa todo con la hora y el clima. Lo que estaba abierto queda como estaba. */
    private void bloquear(boolean si) {
        if (si == (bloqueo != null) || bienvenida != null) return;
        if (!si) {
            raiz.removeView(bloqueo);
            bloqueo = null;
            paginas.setVisibility(View.VISIBLE);
            cambio(paginas.pagina());
            return;
        }
        cerrarAvisos();
        apagarLampara();
        for (Hoja h : new ArrayList<>(hojas)) h.cerrar(null);
        charla.callar();
        cortarVoz();
        sinTeclado();
        cara.mostrar(false);
        musica.mostrar(false);
        paginas.setVisibility(View.INVISIBLE);
        bloqueo = new Bloqueo(this, clima, () -> bloquear(false));
        raiz.addView(bloqueo, raiz.indexOfChild(aviso), new FrameLayout.LayoutParams(-1, -1));
        navegacion();
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        if (e.getKeyCode() == android.view.KeyEvent.KEYCODE_ALT_RIGHT && e.isCtrlPressed()) {
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) alternarAvisos();
            return true;
        }
        int n = e.getKeyCode() - android.view.KeyEvent.KEYCODE_0;
        if (n < 0 || n > 9) n = e.getKeyCode() - android.view.KeyEvent.KEYCODE_NUMPAD_0;
        if (e.isCtrlPressed() && n >= 0 && n <= 9) {
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) { tocado(); if (atajo(n) && paginas.pagina() == CALEX) charla.enfocar(); }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Atento todo el tiempo con la app abierta, también con música. Se calla solo mientras él habla o dicta. */
    void vigilar() {
        boolean libre = abierta && bienvenida == null && pref.getBoolean("hey", true) && tiene(Manifest.permission.RECORD_AUDIO) && !voz.ocupada() && !charla.escucha();
        if (libre) voz.vigilar(this::oyo); else voz.noVigilar();
    }

    private void oyo(int que) {
        tocado();
        String orden = Ordenes.paraPc(que);
        if (orden != null) {
            boolean hay = central.conPc();
            if (hay) central.aPc("c " + orden); else avisar("La PC no está conectada");
            if (paginas.pagina() == CARA && bloqueo == null) cara.gesto(hay ? Cara.SI : Cara.NO);
            return;
        }
        if (bloqueo != null) return;
        if (que == Ordenes.LLAMADO) {
            Estilo.golpe(raiz);
            ir(CALEX);
            charla.llamado();
            return;
        }
        ir(CARA);
        cara.gesto(que);
        if (PagFunciones.puesta(this, PagFunciones.SONIDOS)) Pip.tocar(que);
    }

    private void subtitulo(String s) { subtitulo.setText(s); subtitulo.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE); }

    // ---------- funciones que se agregan ----------

    void decidir() {
        ir(CARA);
        cara.gesto(Cara.CURIOSO);
        hilo.postDelayed(() -> {
            boolean si = new java.util.Random().nextBoolean();
            cara.gesto(si ? Cara.SI : Cara.NO);
            subtitulo(si ? "Sí" : "No");
            hilo.postDelayed(() -> { if (cara.estado() != Cara.ESCUCHA) subtitulo(""); }, 2200);
        }, 1500);
    }

    /** Cuenta regresiva en la pantalla del robot. Cero la cancela. */
    void concentrarse(int minutos) {
        cara.cuenta(minutos == 0 ? 0 : System.currentTimeMillis() + minutos * 60000L);
        hilo.removeCallbacks(alarma);
        if (minutos > 0) hilo.postDelayed(alarma, minutos * 60000L);
        if (minutos > 0) ir(CARA);
    }

    private final Runnable alarma = this::terminoCuenta;

    private void terminoCuenta() {
        cara.cuenta(0);
        ir(CARA);
        cara.gesto(Cara.FIESTA);
        Pip.tocar(Cara.FIESTA);
        avisar("¡Terminó el tiempo!");
    }

    void prenderLampara() {
        lampara = new View(this);
        lampara.setBackgroundColor(Estilo.mezcla(0xFFFFFFFF, Estilo.color(Estilo.ACENTO), 0.6f));
        lampara.setContentDescription("Apagar la lámpara");
        lampara.setOnClickListener(v -> apagarLampara());
        raiz.addView(lampara, new FrameLayout.LayoutParams(-1, -1));
        brillo(1);
        navegacion();
    }

    /** El celular como cámara de la PC, por el Wi-Fi. */
    void abrirCamara() {
        if (camara != null) return;
        pedir(Manifest.permission.CAMERA, () -> {
            if (camara != null) return;
            Camara c = new Camara(this);
            String error = c.empezar();
            if (error != null) { avisar(error); return; }
            camara = c;
            raiz.addView(c, raiz.indexOfChild(aviso), new FrameLayout.LayoutParams(-1, -1));
            avisar(central.conPc() ? "La imagen ya va a la PC" : "Abrí Calex Desk en la PC, o " + c.direccion() + " en el navegador");
            navegacion();
        });
    }

    /** Prender, bloquear, suspender, reiniciar o apagar la PC. Con la PC apagada solo queda prenderla. */
    void controlPc() {
        String nombre = central.pcNombre().isEmpty() ? "tu PC" : central.pcNombre();
        if (central.conPc()) {
            new Hoja(this, "Control de " + nombre, "Conectada por Bluetooth.")
                .opcion(Icono.PC, "Bloquear", () -> { central.controlar("bloquear"); avisar("PC bloqueada"); })
                .opcion(null, "Subir el volumen", () -> central.controlar("subir"))
                .opcion(null, "Bajar el volumen", () -> central.controlar("bajar"))
                .opcion(null, "Suspender", () -> confirmar("¿Suspender " + nombre + "?", "Se puede volver a prender desde acá si tiene Wake on LAN.", "Suspender", "suspender"))
                .opcion(null, "Reiniciar", () -> confirmar("¿Reiniciar " + nombre + "?", "Lo que no hayas guardado se pierde.", "Reiniciar", "reiniciar"))
                .peligro(Icono.PODER, "Apagar", () -> confirmar("¿Apagar " + nombre + "?", "Lo que no hayas guardado se pierde. Después la podés prender desde acá.", "Apagar", "apagar"))
                .mostrar();
            return;
        }
        Hoja h = new Hoja(this, "Prender " + nombre, central.sePuedePrender()
            ? "El celular le manda una señal por el Wi-Fi de tu casa. Tiene que estar conectado a la misma red que la PC."
            : "Abrí Calex Desk en la PC y conectala una vez: así el celular aprende cómo prenderla.");
        if (central.sePuedePrender()) h.opcion(Icono.PODER, "Prender la PC", () -> {
            avisar("Mandando la señal…");
            central.prenderPc(e -> {
                if (e != null) { avisar(e); return; }
                avisar("Señal enviada. Si en un minuto no prende, revisá Wake on LAN en la PC.");
                cara.gesto(Cara.SORPRESA);
            });
        });
        h.opcion(Icono.FLECHA, "Cómo prepararla", () -> new Hoja(this, "Para prenderla desde el celular",
            "1. En la PC, abrí Calex Desk → Configuración → «Preparar para prender desde el celular».\n"
            + "2. En la BIOS activá «Wake on LAN» (a veces se llama «Power On By PCI-E»).\n"
            + "3. Conectá la PC al router con cable: por Wi-Fi casi ninguna prende estando apagada.\n"
            + "4. Apagala desde Inicio o desde acá. Si la desenchufás, se pierde.").mostrar());
        h.mostrar();
    }

    private void confirmar(String titulo, String detalle, String accion, String orden) {
        new Hoja(this, titulo, detalle).peligro(null, accion, () -> { if (!central.controlar(orden)) avisar("La PC se desconectó"); }).mostrar();
    }

    void cerrarCamara() {
        if (camara == null) return;
        camara.terminar();
        raiz.removeView(camara);
        camara = null;
        navegacion();
    }

    private void apagarLampara() {
        if (lampara == null) return;
        raiz.removeView(lampara);
        lampara = null;
        brillo(-1);
        navegacion();
    }

    private void cortarVoz() {
        voz.parar();
        voz.callar();
        if (pedido != null) pedido.cortar();
        pedido = null;
        subtitulo("");
        cara.estado(Cara.LIBRE);
        estadoCara();
        vigilar();
    }

    // ---------- frecuencia variable ----------

    /** Al máximo mientras algo se mueve; si se queda quieto, la mínima que permita la pantalla. */
    void acelerar() {
        hilo.removeCallbacks(lento);
        pantalla(true);
        hilo.postDelayed(lento, 2500);
    }

    /** El cursor de la PC cuenta como alguien usando la app. */
    void despertarPantalla() { tocado(); }

    /** Se cambió una preferencia de pantalla. */
    void reajustar() {
        getWindow().getAttributes().preferredDisplayModeId = 0;
        acelerar();
        programarOcio();
    }

    void pantalla(boolean alta) {
        int modo = pref.getInt("hz", 0); // 0 variable, 1 siempre al máximo, 2 ahorro
        boolean quiere = modo == 1 || (modo == 0 && alta);
        if (quiere == rapido && getWindow().getAttributes().preferredDisplayModeId != 0) return;
        rapido = quiere;
        Display d = getDisplay();
        if (d == null) return;
        Display.Mode ahora = d.getMode(), mejor = ahora;
        for (Display.Mode m : d.getSupportedModes()) {
            if (m.getPhysicalWidth() != ahora.getPhysicalWidth() || m.getPhysicalHeight() != ahora.getPhysicalHeight() || m.getRefreshRate() > Equipo.hz(this) + 1) continue;
            if (mejor.getRefreshRate() > Equipo.hz(this) + 1 || (quiere ? m.getRefreshRate() > mejor.getRefreshRate() : m.getRefreshRate() < mejor.getRefreshRate())) mejor = m;
        }
        WindowManager.LayoutParams l = getWindow().getAttributes();
        if (l.preferredDisplayModeId == mejor.getModeId()) return;
        l.preferredDisplayModeId = mejor.getModeId();
        getWindow().setAttributes(l);
    }

    private void brillo(float b) {
        WindowManager.LayoutParams l = getWindow().getAttributes();
        if (l.screenBrightness == b) return;
        l.screenBrightness = b;
        getWindow().setAttributes(l);
    }

    // ---------- permisos ----------

    boolean tiene(String permiso) { return checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED; }

    private void pedir(String permiso, Runnable r) {
        if (tiene(permiso)) { r.run(); return; }
        trasPermiso = r;
        requestPermissions(new String[] { permiso }, 1);
    }

    void pedirMicrofono(Runnable r) { pedir(Manifest.permission.RECORD_AUDIO, r); }
    void pedirAgenda(Runnable r) { pedir(Manifest.permission.READ_CALENDAR, r); }
    void pedirBluetooth(Runnable r) { if (Build.VERSION.SDK_INT < 31) r.run(); else pedir(Manifest.permission.BLUETOOTH_CONNECT, r); }

    @Override public void onRequestPermissionsResult(int n, String[] q, int[] si) {
        Runnable r = trasPermiso;
        trasPermiso = null;
        if (si.length > 0 && si[0] == PackageManager.PERMISSION_GRANTED) { central.despertar(); if (r != null) r.run(); return; }
        if (q.length > 0 && !shouldShowRequestPermissionRationale(q[0])) {
            new Hoja(this, "Falta un permiso", "Android ya no lo pregunta. Activalo en Permisos, dentro de los datos de la app.")
                .opcion(Icono.FLECHA, "Abrir los datos de la app", this::abrirDatos).mostrar();
        }
    }

    void abrirDatos() { abrir(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }

    void pedirMusica() {
        Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, new android.content.ComponentName(this, Oido.class).flattenToString());
        try { startActivity(i); } catch (RuntimeException e) { abrir(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
    }

    boolean tieneArchivos() { return Environment.isExternalStorageManager(); }

    void pedirArchivos() {
        try { startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))); }
        catch (RuntimeException e) { abrir(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
    }

    void abrir(Intent i) {
        try { startActivity(i); } catch (RuntimeException e) { avisar("No hay ninguna app para abrir esto"); }
    }

    // ---------- lo que llega de otras apps ----------

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); recibir(i); }

    private void recibir(Intent i) {
        if (i == null || i.getAction() == null) return;
        Uri d = i.getData();
        if (Intent.ACTION_VIEW.equals(i.getAction()) && d != null && "login".equals(d.getHost()) && d.getQueryParameter("code") != null) {
            calex.canjear(d.getQueryParameter("code"), (v, e) -> calex.estado((n, e2) -> {
                avisar(e != null ? e : n == null || n.isEmpty() ? "El inicio de sesión caducó. Probá de nuevo." : "Entraste como " + n);
                enlace();
            }));
            i.setAction(null);
            return;
        }
        String texto = i.getStringExtra(Intent.EXTRA_TEXT);
        if (Intent.ACTION_SEND.equals(i.getAction()) && Listas.parece(texto)) {
            i.setAction(null);
            ir(MUSICA);
            listas.agregar(texto);
            return;
        }
        ArrayList<Uri> l = new ArrayList<>();
        if (Intent.ACTION_SEND.equals(i.getAction())) { Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM); if (u != null) l.add(u); }
        else if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) { ArrayList<Uri> m = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM); if (m != null) l.addAll(m); }
        i.setAction(null);
        if (!l.isEmpty()) esperarYEnviar(l, 12);
    }

    /** Al compartir, la app recién se abre: le da unos segundos al Bluetooth para conectarse. */
    private void esperarYEnviar(List<Uri> l, int intentos) {
        if (central.conectado()) { for (Uri u : l) central.enviar(u); return; }
        if (intentos == 0 || central.companero().isEmpty()) { avisar("El otro celular no está conectado. Abrí Calex Desk en los dos."); return; }
        avisar("Conectando con " + central.nombreCompanero() + "…");
        new Handler(Looper.getMainLooper()).postDelayed(() -> esperarYEnviar(l, intentos - 1), 1500);
    }

    // ---------- versión vieja ----------

    private FrameLayout bloqueVersion;

    /** Esta versión quedó vieja: una pantalla que tapa todo, sin salida, hasta actualizar. */
    void bloquearPorVersion(String v) {
        if (isFinishing()) return;
        if (bloqueVersion == null) {
            bloqueVersion = new FrameLayout(this);
            bloqueVersion.setBackgroundColor(0xFF0D0C0B);
            bloqueVersion.setClickable(true); // nada de lo de atrás recibe toques
            bloqueVersion.setFocusable(true);
            LinearLayout l = new LinearLayout(this);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setGravity(android.view.Gravity.CENTER);
            l.setPadding(dp(32), dp(32), dp(32), dp(32));
            android.widget.TextView t = new android.widget.TextView(this);
            t.setText("Hay que actualizar Calex Desk");
            t.setTextColor(0xFFFFFFFF);
            t.setTextSize(26);
            t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            t.setGravity(android.view.Gravity.CENTER);
            android.widget.TextView d = new android.widget.TextView(this);
            d.setTag("detalle");
            d.setTextColor(0xFFB8B2A8);
            d.setTextSize(16);
            d.setGravity(android.view.Gravity.CENTER);
            d.setPadding(0, dp(12), 0, dp(28));
            android.widget.TextView b = new android.widget.TextView(this);
            b.setText("Actualizar ahora");
            b.setTextColor(0xFF141210);
            b.setTextSize(17);
            b.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            b.setPadding(dp(28), dp(14), dp(28), dp(14));
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0xFFF2E6CE);
            g.setCornerRadius(dp(26));
            b.setBackground(g);
            b.setOnClickListener(x -> Novedad.instalarObligada(this));
            l.addView(t);
            l.addView(d);
            l.addView(b);
            bloqueVersion.addView(l, new FrameLayout.LayoutParams(-1, -1));
            raiz.addView(bloqueVersion, new FrameLayout.LayoutParams(-1, -1));
        }
        ((android.widget.TextView) bloqueVersion.findViewWithTag("detalle")).setText("Esta versión (" + Version.NUMERO + ") ya no se puede usar. Instalá la " + v + " para seguir.");
        bloqueVersion.setVisibility(View.VISIBLE);
        bloqueVersion.bringToFront();
    }

    // ---------- piezas comunes ----------

    void avisar(String s) {
        aviso.setText(s);
        subeAviso.ir(1);
        hilo.removeCallbacks(bajaAviso);
        hilo.postDelayed(bajaAviso, 2600 + s.length() * 25L);
    }

    void poner(Hoja h) {
        hojas.add(h);
        raiz.addView(h, raiz.indexOfChild(aviso), new FrameLayout.LayoutParams(-1, -1));
        desenfocar();
        navegacion();
    }

    void quitar(Hoja h) {
        hojas.remove(h);
        raiz.removeView(h);
        desenfocar();
        navegacion();
    }

    EditText campo(String pista) {
        EditText e = new EditText(this);
        e.setHint(pista);
        e.setHintTextColor(Estilo.TEXTO3);
        e.setTextColor(Estilo.TEXTO);
        e.setTextSize(17);
        e.setSingleLine(true);
        e.setBackground(null);
        e.setPadding(0, 0, 0, 0);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_SEARCH);
        return e;
    }

    TextView botonLleno(String s, Runnable r) {
        TextView t = Estilo.texto(this, s, 17, Estilo.SOBRE, 600);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(22), dp(12), dp(22), dp(12));
        t.setBackground(Estilo.fondo(this, Estilo.ACENTO, 14));
        return Estilo.boton(t, r);
    }

    TextView botonSuave(String s, Runnable r) {
        TextView t = Estilo.texto(this, s, 15, Estilo.ACENTO, 600);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setBackground(Estilo.fondo(this, Estilo.TARJETA2, 30));
        return Estilo.boton(t, r);
    }

    /** Botón redondo de 44 dp, como pide iOS. */
    View redondo(String icono, String nombre, int color, int fondo, Runnable r) {
        android.widget.ImageView v = Icono.vista(this, icono, color, 22);
        v.setContentDescription(nombre);
        v.setBackground(Estilo.fondo(this, fondo, 30));
        v.setMinimumWidth(dp(44));
        v.setMinimumHeight(dp(44));
        return Estilo.boton(v, r);
    }

    void teclado(EditText e) {
        e.requestFocus();
        getSystemService(InputMethodManager.class).showSoftInput(e, 0);
    }

    void sinTeclado() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(raiz.getWindowToken(), 0);
        View f = getCurrentFocus();
        if (f != null) f.clearFocus();
    }

    /** Entrar a Calex: desde este celular o con el código que se usa para las TV. */
    void entrar() {
        new Hoja(this, "Entrar a Calex", "Usás la misma cuenta y las mismas charlas que en la app de Calex.")
            .opcion(Icono.FLECHA, "Continuar con Google", () -> abrir(new Intent(Intent.ACTION_VIEW, Uri.parse(Calex.SITIO + "/auth/start/google?app=1"))))
            .opcion(Icono.APP, "Usar un código desde otro equipo", this::entrarConCodigo)
            .opcion(Icono.CARA, "Seguir como invitado", () -> calex.invitado((v, e) -> calex.estado((n, e2) -> { avisar(e != null ? e : "Entraste como invitado"); enlace(); })))
            .mostrar();
    }

    private void entrarConCodigo() {
        avisar("Generando el código…");
        calex.codigo((j, e) -> {
            if (e != null) { avisar(e); return; }
            String c = j.optString("code");
            Hoja h = new Hoja(this, c.length() == 6 ? c.substring(0, 3) + " " + c.substring(3) : c, "Abrí Calex donde ya tengas tu cuenta, entrá a Configuración → Vincular una TV y escribí este código.");
            boolean[] viva = { true };
            h.alCerrar = () -> viva[0] = false;
            h.mostrar();
            mirarCodigo(j.optString("poll"), h, viva);
        });
    }

    private void mirarCodigo(String clave, Hoja h, boolean[] viva) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (!viva[0]) return;
            calex.consultar(clave, (s, e) -> {
                if (!viva[0]) return;
                if ("ok".equals(s)) calex.estado((n, e2) -> { h.cerrar(null); avisar("Entraste como " + calex.cuenta()); enlace(); });
                else if ("expired".equals(s)) { h.cerrar(null); avisar("El código venció. Pedí uno nuevo."); }
                else mirarCodigo(clave, h, viva);
            });
        }, 2500);
    }

    /** Elige con qué celular hablar por Bluetooth, entre los ya vinculados. */
    void elegirCelular() { elegirEquipo(false); }

    void elegirEquipo(boolean pc) {
        pedirBluetooth(() -> {
            Intent ajustesBt = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            if (!central.encendido()) {
                new Hoja(this, "El Bluetooth está apagado", "Prendelo para conectar tus equipos.").opcion(Icono.BT, "Abrir Bluetooth", () -> abrir(ajustesBt)).mostrar();
                return;
            }
            List<android.bluetooth.BluetoothDevice> l = central.vinculados(pc);
            Hoja h = new Hoja(this, pc ? "Elegí tu PC" : "Elegí tu " + Equipo.otro(this), pc ? (l.isEmpty() ? "Primero vinculá la PC en los ajustes de Bluetooth. Después volvé acá." : "Después abrí Calex Desk en la PC y elegí este celular.") : l.isEmpty() ? "Primero vinculá los dos celulares en los ajustes de Bluetooth. Después volvé acá." : "Hacé lo mismo en el otro celular: los dos tienen que elegirse.");
            for (android.bluetooth.BluetoothDevice d : l) h.elegible(nombre(d), d.getAddress().equals(pc ? central.pc() : central.companero()), () -> { central.elegir(d, pc); avisar(pc ? "Listo. Ahora abrí Calex Desk en la PC." : "Buscando " + nombre(d) + "…"); });
            h.opcion(Icono.BT, pc ? "Vincular otra PC" : "Vincular otro celular", () -> abrir(ajustesBt));
            if (!(pc ? central.pc() : central.companero()).isEmpty()) h.peligro(null, "Dejar de conectar", () -> central.elegir(null, pc));
            h.mostrar();
        });
    }

    @SuppressWarnings("MissingPermission") private static String nombre(android.bluetooth.BluetoothDevice d) { return d.getName() == null ? "Celular sin nombre" : d.getName(); }

    @Override public void onBackPressed() {
        if (bloqueo != null) bloqueo.ayudar();
        else if (panel != null) cerrarAvisos();
        else if (lampara != null) apagarLampara();
        else if (menuRapido != null && hojas.isEmpty()) menuRapido.cerrar(null);
        else if (!hojas.isEmpty()) hojas.get(hojas.size() - 1).cerrar(null);
        else if (camara != null) cerrarCamara();
        else if (bienvenida != null) bienvenida.atras();
        else if (paginas.pagina() == ARCHIVOS && archivos.atras()) return;
        else if (paginas.pagina() == CALEX) charla.atras(() -> ir(CARA));
        else if (paginas.pagina() != CARA) ir(CARA);
        else super.onBackPressed();
    }
}
