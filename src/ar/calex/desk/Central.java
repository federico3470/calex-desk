package ar.calex.desk;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONException;
import org.json.JSONObject;

/** Une la música de este celular, la del otro y los archivos que van y vienen por Bluetooth. */
@SuppressLint("MissingPermission") // se comprueba en permiso()
final class Central implements Enlace.Oyente {
    interface Vista {
        void musica();
        void enlace();
        void dePc(JSONObject j);
        void raton(String orden);
        void aviso(String app, String quien, String texto);
        void archivo(String nombre, boolean sale, int porciento, String error);
    }

    static final class Aviso {
        final String app, quien, texto;
        final long hora = System.currentTimeMillis();
        Aviso(String app, String quien, String texto) { this.app = app; this.quien = quien; this.texto = texto; }
    }

    /** Las últimas, la más nueva primero. Se olvidan al cerrar la app. */
    private final java.util.ArrayDeque<Aviso> ultimos = new java.util.ArrayDeque<>();

    List<Aviso> avisos() { return new ArrayList<>(ultimos); }

    private void mostrarAviso(String app, String quien, String texto) {
        ultimos.addFirst(new Aviso(app, quien, texto));
        if (ultimos.size() > 40) ultimos.removeLast();
        if (focoHasta() == 0) for (Vista v : vistas) v.aviso(app, quien, texto); // en concentración no interrumpe
    }

    private static final UUID CLAVE = UUID.fromString("7b0e4c52-6a1d-4c0e-9d0f-ca1e0de50001");
    @SuppressLint("StaticFieldLeak") private static Central unica; // guarda solo el contexto de la aplicación

    static synchronized Central de(Context c) {
        if (unica == null) unica = new Central(c.getApplicationContext());
        return unica;
    }

    private final Context c;
    private final SharedPreferences pref;
    private final Handler hilo = new Handler(Looper.getMainLooper());
    private final Musica local;
    private final CopyOnWriteArrayList<Vista> vistas = new CopyOnWriteArrayList<>();
    private final Object timbre = new Object();
    private volatile Enlace enlace, pc;
    private volatile Bitmap arteMandado;
    private volatile boolean alFrente;
    private volatile int porcentaje = -1;
    private volatile long ultimoRaton;
    private volatile BluetoothSocket intento;
    private Musica.Tema lejano, dePc;
    private Bitmap arteLejano, artePc;

    /** Lo que llega de la PC se trata igual, salvo su música, que no se mezcla con la del otro celular. */
    private final Enlace.Oyente oyentePc = new Enlace.Oyente() {
        @Override public void texto(String s) { Central.this.recibido(s, true); }
        @Override public void arte(byte[] jpg) {
            Bitmap b = jpg.length == 0 ? null : BitmapFactory.decodeByteArray(jpg, 0, jpg.length);
            hilo.post(() -> { artePc = b; if (dePc != null) { dePc.arte = b; avisar(); } });
        }
        @Override public Enlace.Destino recibir(String n, long t) throws IOException { return Central.this.recibir(n, t); }
        @Override public void avance(String n, boolean s, long h, long t) { Central.this.avance(n, s, h, t); }
        @Override public void fin(String n, boolean s, String e) { Central.this.fin(n, s, e); }
        @Override public void cerrado(Enlace e) { Central.this.cerrado(e); }
    };
    private boolean despierto;

    // ---------- archivos por Wi-Fi ----------

    /** Por Wi-Fi los archivos con la PC van decenas de veces más rápido que por Bluetooth. Si no hay red en común, siguen por Bluetooth. */
    private volatile Enlace rapido;
    private volatile java.net.ServerSocket puerta;

    private final Enlace.Oyente oyenteRapido = new Enlace.Oyente() {
        @Override public void texto(String s) { }
        @Override public void arte(byte[] jpg) { }
        @Override public Enlace.Destino recibir(String n, long t) throws IOException { return Central.this.recibir(n, t); }
        @Override public void avance(String n, boolean s, long h, long t) { Central.this.avance(n, s, h, t); }
        @Override public void fin(String n, boolean s, String e) { Central.this.fin(n, s, e); }
        @Override public void cerrado(Enlace e) { if (rapido == e) rapido = null; }
    };

    static String ipWifi(Context c) {
        android.net.ConnectivityManager cm = c.getSystemService(android.net.ConnectivityManager.class);
        for (android.net.Network n : cm.getAllNetworks()) {
            android.net.NetworkCapabilities cap = cm.getNetworkCapabilities(n);
            if (cap == null || !(cap.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || cap.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
            android.net.LinkProperties lp = cm.getLinkProperties(n);
            if (lp != null) for (android.net.LinkAddress a : lp.getLinkAddresses()) if (a.getAddress() instanceof java.net.Inet4Address && a.getAddress().isSiteLocalAddress()) return a.getAddress().getHostAddress();
        }
        return null;
    }

    /** Abre la puerta por Wi-Fi y le pasa a la PC la dirección y una clave por Bluetooth. Solo entra quien sabe la clave. */
    private void abrirRapido() {
        cerrarRapido();
        String ip = ipWifi(c);
        if (ip == null) return;
        byte[] k = new byte[16];
        new java.security.SecureRandom().nextBytes(k);
        StringBuilder clave = new StringBuilder();
        for (byte b : k) clave.append(String.format(java.util.Locale.ROOT, "%02x", b));
        java.net.ServerSocket p;
        try { p = new java.net.ServerSocket(0); } catch (IOException e) { return; }
        puerta = p;
        new Thread(() -> {
            while (puerta == p) {
                java.net.Socket s;
                try { s = p.accept(); } catch (IOException e) { return; }
                try {
                    s.setTcpNoDelay(true);
                    s.setSoTimeout(5000);
                    InputStream in = s.getInputStream();
                    StringBuilder l = new StringBuilder();
                    for (int b; (b = in.read()) != -1 && b != '\n' && l.length() < 64; ) l.append((char) b);
                    if (!l.toString().equals(clave.toString())) { s.close(); continue; }
                    s.setSoTimeout(0);
                    Enlace n = new Enlace(in, s.getOutputStream(), s, false, oyenteRapido), viejo = rapido;
                    rapido = n;
                    if (viejo != null) viejo.close();
                    n.empezar();
                } catch (IOException e) {
                    try { s.close(); } catch (IOException x) { /* ya estaba cerrado */ }
                }
            }
        }).start();
        try {
            aPc(new JSONObject().put("t", "rapido").put("ip", ip).put("puerto", p.getLocalPort()).put("k", clave.toString()).toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void cerrarRapido() {
        java.net.ServerSocket p = puerta;
        puerta = null;
        if (p != null) try { p.close(); } catch (IOException e) { /* ya estaba cerrada */ }
        Enlace r = rapido;
        rapido = null;
        if (r != null) r.close();
    }

    /** Para mandarle a la PC: por Wi-Fi si está, si no por Bluetooth. */
    private Enlace haciaPc() {
        Enlace r = rapido;
        return r != null && r.abierto() ? r : pc;
    }

    private Central(Context c) {
        this.c = c;
        pref = Ajustes.de(c);
        local = new Musica(c, () -> { mandarMusica(false); avisar(); });
        c.registerReceiver(new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context x, android.content.Intent i) {
                int n = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1), max = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                int e = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, 0);
                if (n < 0 || max <= 0) return;
                bateria = "{\"t\":\"bateria\",\"n\":" + (n * 100 / max) + ",\"carga\":" + (e == android.os.BatteryManager.BATTERY_STATUS_CHARGING || e == android.os.BatteryManager.BATTERY_STATUS_FULL) + "}";
                if (!bateria.equals(bateriaMandada)) { bateriaMandada = bateria; aPc(bateria); }
            }
        }, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
    }

    private volatile String bateria = "", bateriaMandada = "";

    // ---------- modo concentración ----------

    private volatile long focoHasta;

    /** Lo pone la PC: el celular se silencia y muestra el tiempo que queda. Con 0 termina. */
    private void foco(long ms) {
        focoHasta = ms > 0 ? System.currentTimeMillis() + ms : 0;
        Oido.silencio(ms > 0, focoHasta);
        hilo.removeCallbacks(finFoco);
        if (ms > 0) hilo.postDelayed(finFoco, ms);
        for (Vista v : vistas) v.dePc(focoJson());
    }

    private final Runnable finFoco = () -> foco(0);

    long focoHasta() { return focoHasta > System.currentTimeMillis() ? focoHasta : 0; }

    private JSONObject focoJson() {
        try { return new JSONObject().put("t", "foco").put("hasta", focoHasta()); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** Terminar antes desde el celular: también se termina en la PC. */
    void terminarFoco() {
        aPc("{\"t\":\"foco\",\"ms\":0}");
        foco(0);
    }

    // ---------- respaldo semanal ----------

    static final String RESPALDO = "CalexRespaldo ";
    private volatile String ultimoRespaldo;

    /** Una vez por semana, con la PC conectada: las fotos nuevas de la cámara y lo que Calex recuerda. */
    private void respaldar() {
        Enlace e = haciaPc();
        long ahora = System.currentTimeMillis(), antes = pref.getLong("respaldo", 0), semana = 7L * 24 * 3600 * 1000;
        if (e == null || !pref.getBoolean("respaldoPc", true) || ahora - antes < semana) return;
        long desde = antes == 0 ? ahora - 30L * 24 * 3600 * 1000 : antes; // la primera vez, el último mes
        new Thread(() -> {
            java.util.List<File> fotos = new java.util.ArrayList<>();
            if (Environment.isExternalStorageManager()) {
                File[] l = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Camera").listFiles();
                if (l != null) for (File f : l) if (f.isFile() && f.lastModified() > desde && f.getName().length() < 80) fotos.add(f);
            }
            java.util.Collections.sort(fotos, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            File mem = new File(c.getCacheDir(), "memoria-calex.json");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(mem)) {
                o.write(Memoria.paraMandar(c).toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } catch (IOException | JSONException x) {
                return;
            }
            String ultimo = RESPALDO + "memoria~" + Equipo.nombre(c) + " memoria-calex.json";
            for (File f : fotos) e.archivo(RESPALDO + "fotos~" + f.getName(), f.length(), () -> new FileInputStream(f));
            ultimoRespaldo = ultimo;
            respaldoHasta = ahora;
            e.archivo(ultimo, mem.length(), () -> new FileInputStream(mem));
        }).start();
    }

    private volatile long respaldoHasta;

    void mirar(Vista v) { vistas.add(v); }
    void dejar(Vista v) { vistas.remove(v); }
    private void avisar() {
        programar();
        for (Vista v : vistas) v.musica();
    }

    // ---------- repetir la canción: sirve para cualquier reproductor, también el del otro celular o la PC ----------

    private boolean repite;
    private final Runnable otraVuelta = () -> {
        Musica.Tema t = tema();
        if (!repite || t == null || !t.suena) return;
        orden("ir", 0);
        t.pos = 0;
        t.cuando = android.os.SystemClock.elapsedRealtime();
        avisar();
    };

    boolean repite() { return repite; }

    void repetir(boolean si) {
        repite = si;
        programar();
    }

    private void programar() {
        hilo.removeCallbacks(otraVuelta);
        Musica.Tema t = tema();
        if (!repite || t == null || !t.suena || t.dur < 15000) return;
        long falta = (long) ((t.dur - t.ahora()) / Math.max(0.5f, t.ritmo)) - (t == local.tema ? 900 : 1800); // a los otros equipos la orden les tarda un poco más
        hilo.postDelayed(otraVuelta, Math.max(250, falta));
    }

    boolean ponerLista(String u) { return local.ponerLista(u); }
    private void avisarEnlace() { hilo.post(() -> { for (Vista v : vistas) v.enlace(); }); }

    /** Gana lo que está sonando; si no suena nada, lo último de este celular. */
    Musica.Tema tema() {
        Musica.Tema l = local.tema, r = lejano, c = dePc;
        if (l != null && l.suena) return l;
        if (r != null && r.suena) return r;
        if (c != null && c.suena) return c;
        return l != null ? l : r != null ? r : c;
    }

    void orden(String o, long pos) {
        Musica.Tema t = tema();
        if (t == null) return;
        if (t == dePc) { aPc("o " + (o.equals("cortar") ? "pausa" : o) + " " + pos); return; }
        if (t != lejano) { local.orden(o, pos); return; }
        Enlace e = enlace;
        if (e != null) e.texto("{\"t\":\"orden\",\"o\":\"" + o + "\",\"pos\":" + pos + "}");
    }

    // ---------- Bluetooth ----------

    boolean permiso() {
        return Build.VERSION.SDK_INT < 31 || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private BluetoothAdapter radio() { return c.getSystemService(BluetoothManager.class).getAdapter(); }

    boolean encendido() { return radio() != null && radio().isEnabled(); }

    /** Los celulares (o las PC) ya vinculados en los ajustes de Android (se dejan afuera auriculares, relojes y parlantes). */
    List<BluetoothDevice> vinculados(boolean pc) {
        List<BluetoothDevice> l = new ArrayList<>();
        if (permiso() && radio() != null) for (BluetoothDevice d : radio().getBondedDevices()) {
            int clase = d.getBluetoothClass() == null ? BluetoothClass.Device.Major.UNCATEGORIZED : d.getBluetoothClass().getMajorDeviceClass();
            if (clase == (pc ? BluetoothClass.Device.Major.COMPUTER : BluetoothClass.Device.Major.PHONE) || clase == BluetoothClass.Device.Major.UNCATEGORIZED || clase == BluetoothClass.Device.Major.MISC) l.add(d);
        }
        return l;
    }

    String companero() { return pref.getString("bt", ""); }
    String nombreCompanero() { return pref.getString("btNombre", ""); }

    String pc() { return pref.getString("btPc", ""); }

    void elegir(BluetoothDevice d, boolean esPc) {
        if (esPc) pref.edit().putString("btPc", d == null ? "" : d.getAddress()).apply();
        else pref.edit().putString("bt", d == null ? "" : d.getAddress()).putString("btNombre", d == null || d.getName() == null ? "" : d.getName()).apply();
        Enlace e = esPc ? pc : enlace;
        if (e != null) e.close();
        despertar();
        avisarEnlace();
    }

    boolean conectado() {
        Enlace e = enlace;
        return e != null && e.abierto();
    }

    private volatile String luz = "";

    /** El color de la app, para el teclado RGB de la PC. */
    void luz(int c) {
        String s = String.format(java.util.Locale.ROOT, "l %06X", c & 0xFFFFFF);
        if (s.equals(luz)) return;
        luz = s;
        aPc(s);
    }

    void aPc(String s) {
        Enlace e = pc;
        if (e != null) e.texto(s);
    }

    boolean conPc() {
        Enlace e = pc;
        return e != null && e.abierto();
    }

    void frente(boolean si) {
        alFrente = si;
        aPc(si ? "f 1" : "f 0"); // la PC solo suelta el cursor si hay alguien para recibirlo
        despertar();
    }

    void despertar() {
        local.empezar();
        synchronized (this) {
            if (permiso() && !despierto) {
                despierto = true;
                new Thread(this::atender, "bt-espera").start();
                new Thread(this::llamar, "bt-llama").start();
            }
        }
        synchronized (timbre) { timbre.notifyAll(); }
    }

    private void dormir(long ms) {
        synchronized (timbre) {
            try { timbre.wait(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    /** Espera al otro celular, sin gastar batería. Solo se acepta al que elegiste. */
    private void atender() {
        while (true) {
            if (!encendido() || (companero() + pc()).isEmpty()) { dormir(60000); continue; }
            try (BluetoothServerSocket s = radio().listenUsingRfcommWithServiceRecord("Calex Desk", CLAVE)) {
                while (true) {
                    BluetoothSocket b = s.accept();
                    String quien = b.getRemoteDevice().getAddress();
                    if (quien.equals(pc())) nuevaPc(b);
                    else if (quien.equals(companero())) nuevo(b.getInputStream(), b.getOutputStream(), b, false);
                    else b.close();
                }
            } catch (IOException | SecurityException e) {
                dormir(15000); // se apagó el Bluetooth
            }
        }
    }

    /** Con la app abierta, busca al otro celular hasta encontrarlo. */
    private void llamar() {
        while (true) {
            // buscar ocupa la antena varios segundos: nunca mientras se usa el cursor de la PC
            if (System.currentTimeMillis() - ultimoRaton < 10000) { dormir(10000); continue; }
            if (!alFrente || conectado() || !encendido() || companero().isEmpty()) { dormir(60000); continue; }
            BluetoothSocket b = null;
            try {
                intento = b = radio().getRemoteDevice(companero()).createRfcommSocketToServiceRecord(CLAVE);
                b.connect();
                intento = null;
                nuevo(b.getInputStream(), b.getOutputStream(), b, true);
            } catch (IOException | SecurityException | IllegalArgumentException e) {
                if (b != null) try { b.close(); } catch (IOException x) { /* ya estaba cerrado */ }
                intento = null;
                dormir(conPc() ? 45000 : 9000);
            }
        }
    }

    /** La PC solo pasa archivos. */
    private void nuevaPc(BluetoothSocket b) throws IOException {
        Enlace n = new Enlace(b.getInputStream(), b.getOutputStream(), b, false, oyentePc), viejo = pc;
        pc = n;
        if (viejo != null) viejo.close();
        n.empezar();
        aPc(alFrente ? "f 1" : "f 0");
        hilo.post(() -> mandarMusicaPc(true));
        if (!luz.isEmpty()) aPc(luz);
        if (!bateria.isEmpty()) aPc(bateria);
        new Thread(this::abrirRapido).start();
        hilo.postDelayed(this::respaldar, 30000);
        avisarEnlace();
    }

    /** De los dos, el que va antes por orden alfabético. Cada uno lo calcula por su lado y llegan a lo mismo. */
    private boolean primero() {
        String yo = radio().getName();
        return yo != null && yo.compareTo(nombreCompanero()) < 0;
    }

    /** Si los dos se llaman a la vez queda la conexión que abrió el primero: los dos aplican la misma regla. */
    void nuevo(InputStream in, OutputStream out, Closeable canal, boolean mio) {
        Enlace n = new Enlace(in, out, canal, mio, this), viejo;
        synchronized (this) {
            viejo = enlace;
            boolean sobra = viejo != null && viejo.abierto() && viejo.mio != mio && mio != primero();
            if (!sobra) enlace = n;
            else viejo = n;
        }
        if (viejo != null) viejo.close();
        if (viejo == n) return;
        n.empezar();
        hilo.post(() -> mandarMusica(true));
        mandarMemoria();
        avisarEnlace();
    }

    /** Llegó una notificación a este celular: la muestran su robot y el del otro. */
    void avisoNuevo(String app, String quien, String texto) {
        hilo.post(() -> mostrarAviso(app, quien, texto));
        Enlace e = enlace;
        if (e == null) return;
        try { e.texto(new JSONObject().put("t", "aviso").put("app", app).put("quien", quien).put("texto", texto).toString()); } catch (JSONException x) { throw new IllegalStateException(x); }
    }

    /** Hace sonar el otro celular, para encontrarlo. */
    void sonar() { decir("sonar", ""); }
    void pasarTexto(String s) { decir("copiar", s); }

    private void decir(String t, String s) {
        Enlace e = enlace;
        if (e == null) return;
        try { e.texto(new JSONObject().put("t", t).put("s", s).toString()); } catch (JSONException x) { throw new IllegalStateException(x); }
    }

    // ---------- portapapeles compartido ----------

    private volatile String copiado;

    /** Copiaste algo en este celular: va a la PC y al otro celular. */
    void copiado(String s) {
        if (s == null || s.isEmpty() || s.length() > 200000 || s.equals(copiado) || !pref.getBoolean("portapapeles", true)) return;
        copiado = s;
        decir("copiar", s);
        aPc(json("copiar", s));
    }

    /** Llegó lo copiado en otro equipo: queda listo para pegar acá y sigue viaje al equipo que falta. */
    private void pegar(String s, boolean dePcLlego) {
        if (s.isEmpty() || s.equals(copiado)) return;
        copiado = s;
        try {
            c.getSystemService(android.content.ClipboardManager.class).setPrimaryClip(android.content.ClipData.newPlainText("Calex Desk", s));
        } catch (RuntimeException e) {
            return; // demasiado grande para el sistema
        }
        if (!pref.getBoolean("portapapeles", true)) return;
        if (dePcLlego) decir("copiar", s); else aPc(json("copiar", s));
    }

    // ---------- memoria de Calex ----------

    void mandarMemoria() {
        Enlace e = enlace;
        if (e == null) return;
        try { e.texto(new JSONObject().put("t", "memoria").put("m", Memoria.paraMandar(c)).toString()); } catch (JSONException x) { throw new IllegalStateException(x); }
    }

    // ---------- control de la PC ----------

    /** Lo que solo manda la PC. Devuelve true si ya se atendió. */
    private boolean pcDijo(JSONObject j) {
        switch (j.optString("t")) {
            case "equipo": // con qué placa de red prenderla cuando esté apagada
                pref.edit().putString("pcMac", j.optString("mac")).putString("pcBc", j.optString("bc")).putString("pcNombre", j.optString("nombre")).apply();
                return true;
            case "responder": {
                String k = j.optString("k"), error = Oido.responder(k, j.optString("s"));
                aPc(jsonError(k, error)); // sin error: la PC cierra el cartel
                return true;
            }
            case "descartar": Oido.descartar(j.optString("k")); return true;
            default: return false;
        }
    }

    static String json(String t, String s) {
        try { return new JSONObject().put("t", t).put("s", s).toString(); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private static String jsonError(String k, String error) {
        try { return error == null ? new JSONObject().put("t", "respondido").put("k", k).toString() : new JSONObject().put("t", "noRespondido").put("k", k).put("s", error).toString(); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** Bloquear, suspender, reiniciar o apagar. */
    boolean controlar(String orden) {
        if (!conPc()) return false;
        aPc("c " + orden); // la PC contesta con lo que hizo, igual que con las órdenes por voz
        return true;
    }

    String pcNombre() { return pref.getString("pcNombre", ""); }
    boolean sePuedePrender() { return !pref.getString("pcMac", "").isEmpty(); }

    /** Manda el «paquete mágico» por Wi-Fi. La PC tiene que tener Wake on LAN y estar en la misma red. */
    void prenderPc(Despertador.Listo l) { Despertador.prender(c, pref.getString("pcMac", ""), pref.getString("pcBc", ""), l); }

    private void timbrar() {
        android.media.Ringtone r = android.media.RingtoneManager.getRingtone(c, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM));
        if (r == null) return;
        r.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build());
        r.play();
        hilo.postDelayed(r::stop, 12000);
    }

    private volatile Bitmap arteMandadoPc;

    /**
     * La música de este celular también se ve en la PC, si está conectada, con sus botones para manejarla desde ahí.
     * Sin PC, se ve solo en los celulares, como siempre.
     */
    private void mandarMusicaPc(boolean todo) {
        Enlace e = pc;
        if (e == null || !pref.getBoolean("musicaEnPc", true)) return;
        Musica.Tema t = local.tema;
        try {
            JSONObject j = new JSONObject().put("t", "musicaCel").put("equipo", Equipo.nombre(c));
            if (t != null) j.put("titulo", t.titulo).put("artista", t.artista).put("app", t.app).put("suena", t.suena).put("pos", t.ahora()).put("dur", t.dur).put("ritmo", t.ritmo);
            e.texto(j.toString());
        } catch (JSONException x) {
            throw new IllegalStateException(x);
        }
        Bitmap a = t == null ? null : t.arte, antes = arteMandadoPc;
        if (!todo && (a == antes || (a != null && antes != null && a.sameAs(antes)))) return;
        arteMandadoPc = a;
        new Thread(() -> {
            byte[] jpg = tapa(a);
            if (arteMandadoPc == a) e.arte(jpg);
        }, "tapa-pc").start();
    }

    private static byte[] tapa(Bitmap a) {
        if (a == null) return new byte[0];
        float k = Math.min(1, 640f / Math.max(a.getWidth(), a.getHeight()));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        Bitmap.createScaledBitmap(a, Math.max(1, Math.round(a.getWidth() * k)), Math.max(1, Math.round(a.getHeight() * k)), true).compress(Bitmap.CompressFormat.JPEG, 84, o);
        return o.toByteArray();
    }

    private void mandarMusica(boolean todo) {
        mandarMusicaPc(todo);
        Enlace e = enlace;
        if (e == null) return;
        Musica.Tema t = local.tema;
        try {
            JSONObject j = new JSONObject().put("t", "musica").put("equipo", Equipo.nombre(c));
            if (t != null) j.put("titulo", t.titulo).put("artista", t.artista).put("app", t.app).put("suena", t.suena).put("pos", t.ahora()).put("dur", t.dur).put("ritmo", t.ritmo);
            e.texto(j.toString());
        } catch (JSONException x) {
            throw new IllegalStateException(x);
        }
        Bitmap a = t == null ? null : t.arte, antes = arteMandado;
        if (!todo && (a == antes || (a != null && antes != null && a.sameAs(antes)))) return;
        arteMandado = a;
        new Thread(() -> {
            byte[] jpg = tapa(a);
            if (arteMandado == a) e.arte(jpg);
        }, "tapa").start();
    }

    @Override public void texto(String s) { recibido(s, false); }

    private void recibido(String s, boolean dePcLlego) {
        if (!s.startsWith("{")) {
            ultimoRaton = System.currentTimeMillis();
            BluetoothSocket b = intento;
            intento = null;
            if (b != null) new Thread(() -> { try { b.close(); } catch (IOException e) { /* ya estaba cerrado */ } }).start();
        }
        hilo.post(() -> {
            if (!s.startsWith("{")) { for (Vista v : vistas) v.raton(s); return; }
            JSONObject j;
            try { j = new JSONObject(s); } catch (JSONException e) { return; }
            if ("orden".equals(j.optString("t"))) { local.orden(j.optString("o"), j.optLong("pos")); return; }
            if ("pc".equals(j.optString("t")) || "hecho".equals(j.optString("t")) || "pagina".equals(j.optString("t"))) { for (Vista v : vistas) v.dePc(j); return; }
            if ("aviso".equals(j.optString("t"))) { mostrarAviso(j.optString("app"), j.optString("quien"), j.optString("texto")); return; }
            if ("sonar".equals(j.optString("t"))) { timbrar(); return; }
            if (dePcLlego && "foco".equals(j.optString("t"))) { foco(j.optLong("ms")); return; }
            if ("copiar".equals(j.optString("t"))) { pegar(j.optString("s"), dePcLlego); return; }
            if (dePcLlego && pcDijo(j)) return;
            if (!dePcLlego && "memoria".equals(j.optString("t"))) {
                JSONObject m = j.optJSONObject("m");
                if (m != null && Memoria.unir(c, m)) for (Vista v : vistas) v.enlace();
                return;
            }
            boolean esPc = "musicaPc".equals(j.optString("t"));
            if (!esPc && !"musica".equals(j.optString("t"))) return;
            if (esPc) dePc = null; else lejano = null;
            if (!j.optString("titulo").isEmpty()) {
                Musica.Tema t = new Musica.Tema();
                t.titulo = j.optString("titulo");
                t.artista = j.optString("artista");
                t.app = j.optString("app");
                t.equipo = j.optString("equipo");
                t.suena = j.optBoolean("suena");
                t.pos = j.optLong("pos");
                t.dur = j.optLong("dur");
                t.ritmo = (float) j.optDouble("ritmo", 1);
                t.arte = esPc ? artePc : arteLejano;
                if (esPc) dePc = t; else lejano = t;
            }
            avisar();
        });
    }

    @Override public void arte(byte[] jpg) {
        Bitmap b = jpg.length == 0 ? null : BitmapFactory.decodeByteArray(jpg, 0, jpg.length);
        hilo.post(() -> {
            arteLejano = b;
            if (lejano != null) { lejano.arte = b; avisar(); }
        });
    }

    @Override public void cerrado(Enlace e) {
        synchronized (this) {
            if (pc == e) {
                pc = null;
                cerrarRapido();
                hilo.post(() -> { if (pc == null) { dePc = null; artePc = null; avisar(); } });
                avisarEnlace();
                return;
            }
            if (enlace != e) return;
            enlace = null;
        }
        hilo.post(() -> {
            if (enlace == null) { lejano = null; arteLejano = null; avisar(); }
        });
        avisarEnlace();
        synchronized (timbre) { timbre.notifyAll(); }
    }

    // ---------- archivos ----------

    boolean enviar(File f, boolean aPc) {
        Enlace e = aPc ? haciaPc() : enlace;
        if (e == null) return false;
        e.archivo(f.getName(), f.length(), () -> new FileInputStream(f));
        return true;
    }

    boolean enviar(Uri u) {
        Enlace e = enlace;
        if (e == null) return false;
        ContentResolver r = c.getContentResolver();
        String nombre = "archivo";
        long tam = 0;
        try (Cursor q = r.query(u, new String[] { OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE }, null, null, null)) {
            if (q != null && q.moveToFirst()) {
                if (q.getString(0) != null) nombre = q.getString(0);
                tam = q.getLong(1);
            }
        } catch (RuntimeException x) {
            // la otra app no dice el nombre: se usa el genérico
        }
        e.archivo(nombre, tam, () -> {
            InputStream in = r.openInputStream(u);
            if (in == null) throw new IOException("No se pudo abrir el archivo");
            return in;
        });
        return true;
    }

    /** Todo lo que llega queda en Descargas/Calex. */
    @Override public Enlace.Destino recibir(String nombre, long tam) throws IOException {
        if (tam < 0 || Environment.getDataDirectory().getUsableSpace() < tam + 100L * 1048576) throw new IOException("No hay espacio suficiente en el celular");
        return guardar(c, nombre);
    }

    static Enlace.Destino guardar(Context c, String nombre) throws IOException {
        ContentResolver r = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME, nombre);
        v.put(MediaStore.Downloads.RELATIVE_PATH, "Download/Calex");
        v.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri u;
        OutputStream o;
        try {
            u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            o = u == null ? null : r.openOutputStream(u);
        } catch (RuntimeException e) {
            throw new IOException("No se pudo guardar el archivo");
        }
        if (o == null) throw new IOException("No se pudo guardar el archivo");
        return new Enlace.Destino() {
            @Override public OutputStream salida() { return o; }
            @Override public void listo() throws IOException {
                o.close();
                ContentValues f = new ContentValues();
                f.put(MediaStore.Downloads.IS_PENDING, 0);
                r.update(u, f, null, null);
            }
            @Override public void descartar() {
                try { o.close(); } catch (IOException e) { /* se borra igual */ }
                r.delete(u, null, null);
            }
        };
    }

    @Override public void avance(String nombre, boolean sale, long hecho, long total) {
        int p = total <= 0 ? 0 : (int) Math.min(99, hecho * 100 / total);
        if (p == porcentaje) return;
        porcentaje = p;
        if (nombre.startsWith(RESPALDO)) return;
        hilo.post(() -> { for (Vista v : vistas) v.archivo(nombre, sale, p, null); });
    }

    @Override public void fin(String nombre, boolean sale, String error) {
        porcentaje = -1;
        if (nombre.startsWith(RESPALDO)) {
            if (error == null && nombre.equals(ultimoRespaldo)) pref.edit().putLong("respaldo", respaldoHasta).apply(); // llegó todo
            return;
        }
        hilo.post(() -> { for (Vista v : vistas) v.archivo(nombre, sale, 100, error); });
    }
}
