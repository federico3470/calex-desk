package ar.calex.desk;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Gestor de archivos, con búsqueda por nombre y búsqueda con Calex. */
@SuppressLint("ViewConstructor")
final class PagArchivos extends LinearLayout {
    private static final class Item {
        final File f;
        final String nombre;
        final boolean carpeta;
        final long tam, fecha;
        Item(File f, boolean carpeta, long tam, long fecha) {
            this.f = f;
            nombre = f.getName();
            this.carpeta = carpeta;
            this.tam = tam;
            this.fecha = fecha;
        }
    }

    private interface Obra { void hacer() throws IOException; }

    private static final File RAIZ = Environment.getExternalStorageDirectory();
    private final Principal p;
    private final Handler hilo = new Handler(Looper.getMainLooper());
    private final ExecutorService lector = Executors.newSingleThreadExecutor(), obrero = Executors.newSingleThreadExecutor(), pintor = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> fotos = new LruCache<String, Bitmap>(24 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
    };
    private final SimpleDateFormat fecha = new SimpleDateFormat("d MMM yyyy, HH:mm", new Locale("es", "AR"));
    private final LinearLayout lugares, vacio;
    private final TextView titulo, textoVacio, botonVacio, espacio, accion;
    private final EditText busca;
    private final View atras, preguntar, limpiar;
    private final Filas filas;
    private final Rollo rollo;
    private final Set<File> elegidos = new LinkedHashSet<>();
    private List<Item> items = new ArrayList<>();
    private List<File> portapapeles = new ArrayList<>();
    private boolean mover, eligiendo, trabajando;
    private File carpeta = RAIZ;
    private Filtro filtro;
    private String frase = "";
    private volatile int turno;
    private int orden;
    private final Runnable buscarYa;

    PagArchivos(Principal p) {
        super(p);
        this.p = p;
        LinearLayout izq = new LinearLayout(p);
        izq.setOrientation(VERTICAL);
        Rollo ri = new Rollo(p);
        lugares = new LinearLayout(p);
        lugares.setOrientation(VERTICAL);
        ri.addView(lugares);
        izq.addView(ri, new LayoutParams(-1, 0, 1));
        espacio = Estilo.texto(p, "", 13, Estilo.TEXTO2, 400);
        espacio.setPadding(p.dp(12), p.dp(8), 0, 0);
        izq.addView(espacio);
        addView(izq, new LayoutParams(p.dp(190), -1));

        LinearLayout der = new LinearLayout(p);
        der.setOrientation(VERTICAL);
        LayoutParams ld = new LayoutParams(0, -1, 1);
        ld.leftMargin = p.dp(20);
        addView(der, ld);
        LinearLayout cabeza = new LinearLayout(p);
        cabeza.setGravity(Gravity.CENTER_VERTICAL);
        atras = p.redondo(Icono.ATRAS, "Volver", Estilo.ACENTO, Estilo.NADA, this::atras);
        cabeza.addView(atras, new LayoutParams(p.dp(44), p.dp(44)));
        titulo = Estilo.unaLinea(Estilo.texto(p, "", 24, Estilo.TEXTO, 700));
        cabeza.addView(titulo, new LayoutParams(0, -2, 1));
        accion = p.botonSuave("", () -> { if (eligiendo) menu(new ArrayList<>(elegidos)); else pegar(); });
        LayoutParams la = new LayoutParams(-2, -2);
        la.setMargins(p.dp(8), 0, p.dp(8), 0);
        cabeza.addView(accion, la);
        LinearLayout caja = new LinearLayout(p);
        caja.setGravity(Gravity.CENTER_VERTICAL);
        caja.setBackground(Estilo.fondo(p, Estilo.TARJETA, 30));
        caja.setPadding(p.dp(14), 0, 0, 0);
        caja.addView(Icono.vista(p, Icono.BUSCAR, Estilo.TEXTO2, 18));
        busca = p.campo("Buscar o pedirle a Calex");
        busca.setTextSize(16);
        busca.setPadding(p.dp(9), 0, 0, 0);
        caja.addView(busca, new LayoutParams(0, p.dp(44), 1));
        limpiar = p.redondo(Icono.EQUIS, "Borrar la búsqueda", Estilo.TEXTO2, Estilo.NADA, this::cerrarBusqueda);
        caja.addView(limpiar, new LayoutParams(p.dp(40), p.dp(44)));
        preguntar = p.redondo(Icono.CALEX, "Buscar con Calex", Estilo.SOBRE, Estilo.ACENTO, this::pedirACalex);
        caja.addView(preguntar, new LayoutParams(p.dp(44), p.dp(44)));
        cabeza.addView(caja, new LayoutParams(p.dp(300), p.dp(44)));
        LayoutParams lm = new LayoutParams(p.dp(44), p.dp(44));
        lm.leftMargin = p.dp(8);
        cabeza.addView(p.redondo(Icono.PUNTOS, "Más opciones", Estilo.ACENTO, Estilo.TARJETA, this::menuCarpeta), lm);
        der.addView(cabeza, new LayoutParams(-1, p.dp(48)));

        FrameLayout cuerpo = new FrameLayout(p);
        cuerpo.setBackground(Estilo.fondo(p, Estilo.TARJETA, 20));
        cuerpo.setClipToOutline(true);
        rollo = new Rollo(p);
        filas = new Filas(p, p.dp(58), p.dp(8), new Filas.Fuente() {
            @Override public int cantidad() { return items.size(); }
            @Override public View crear() { return new Fila(); }
            @Override public void llenar(View v, int i) { ((Fila) v).llenar(items.get(i)); }
        });
        filas.en(rollo);
        cuerpo.addView(rollo, new FrameLayout.LayoutParams(-1, -1));
        vacio = new LinearLayout(p);
        vacio.setOrientation(VERTICAL);
        vacio.setGravity(Gravity.CENTER);
        textoVacio = Estilo.texto(p, "", 17, Estilo.TEXTO2, 400);
        textoVacio.setGravity(Gravity.CENTER);
        textoVacio.setMaxWidth(p.dp(400));
        textoVacio.setPadding(0, 0, 0, p.dp(16));
        vacio.addView(textoVacio);
        botonVacio = p.botonLleno("", () -> { if (p.tieneArchivos()) pedirACalex(); else p.pedirArchivos(); });
        vacio.addView(botonVacio, new LayoutParams(-2, -2));
        cuerpo.addView(vacio, new FrameLayout.LayoutParams(-1, -1));
        LayoutParams lc = new LayoutParams(-1, 0, 1);
        lc.topMargin = p.dp(8);
        der.addView(cuerpo, lc);

        buscarYa = () -> buscar(Filtro.porNombre(busca.getText().toString()), "");
        busca.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                hilo.removeCallbacks(buscarYa);
                frase = "";
                if (s.toString().trim().length() > 1 && p.tieneArchivos()) hilo.postDelayed(buscarYa, 280);
                else if (filtro != null) { filtro = null; leer(); }
                pintarCabeza();
            }
        });
        busca.setOnEditorActionListener((v, a, e) -> { pedirACalex(); return true; });
        lugar(Icono.APP, "Todo", RAIZ);
        lugar(Icono.BT, "Recibidos", new File(RAIZ, "Download/Calex"));
        lugar(Icono.CARPETA, "Descargas", new File(RAIZ, "Download"));
        lugar(Icono.FOTO, "Cámara", new File(RAIZ, "DCIM"));
        lugar(Icono.FOTO, "Imágenes", new File(RAIZ, "Pictures"));
        lugar(Icono.VIDEO, "Videos", new File(RAIZ, "Movies"));
        lugar(Icono.MUSICA, "Música", new File(RAIZ, "Music"));
        lugar(Icono.HOJA, "Documentos", new File(RAIZ, "Documents"));
        pintarCabeza();
    }

    private void lugar(String icono, String nombre, File f) {
        LinearLayout l = new LinearLayout(p);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(p.dp(12), 0, p.dp(8), 0);
        l.addView(Icono.vista(p, icono, Estilo.ACENTO, 22));
        TextView t = Estilo.texto(p, nombre, 17, Estilo.TEXTO, 400);
        t.setPadding(p.dp(12), 0, 0, 0);
        l.addView(t);
        l.setTag(f);
        l.setOnClickListener(v -> { Estilo.toque(v); soltarBusqueda(); abrirCarpeta(f); });
        lugares.addView(l, new LayoutParams(-1, p.dp(44)));
    }

    boolean ocupado() { return trabajando || eligiendo; }

    void volver() {
        if (filtro == null && !eligiendo) leer();
        espacio.setText(peso(RAIZ.getUsableSpace()) + " libres de " + peso(RAIZ.getTotalSpace()));
    }

    private void abrirCarpeta(File f) {
        carpeta = f;
        elegir(false);
        rollo.irA(0, false);
        leer();
    }

    private void leer() {
        if (!p.tieneArchivos()) { mostrar(new ArrayList<>()); return; }
        int mio = ++turno;
        File f = carpeta;
        String como = orden == 1 ? "recientes" : orden == 2 ? "grandes" : "nombre";
        lector.execute(() -> {
            List<Item> l = new ArrayList<>();
            File[] fs = f.listFiles();
            if (fs != null) for (File x : fs) if (!x.getName().startsWith(".")) l.add(new Item(x, x.isDirectory(), x.length(), x.lastModified()));
            ordenar(l, como, true);
            hilo.post(() -> { if (mio == turno) mostrar(l); });
        });
    }

    private static void ordenar(List<Item> l, String como, boolean carpetasPrimero) {
        Comparator<Item> c = como.equals("grandes") ? (a, b) -> Long.compare(b.tam, a.tam) : como.equals("recientes") ? (a, b) -> Long.compare(b.fecha, a.fecha)
            : como.equals("antiguos") ? (a, b) -> Long.compare(a.fecha, b.fecha) : (a, b) -> a.nombre.compareToIgnoreCase(b.nombre);
        Collections.sort(l, (a, b) -> carpetasPrimero && a.carpeta != b.carpeta ? (a.carpeta ? -1 : 1) : c.compare(a, b));
    }

    private void mostrar(List<Item> l) {
        items = l;
        filas.refrescar();
        boolean permiso = p.tieneArchivos();
        vacio.setVisibility(l.isEmpty() ? VISIBLE : GONE);
        textoVacio.setText(!permiso ? "Para ver y ordenar tus archivos, Android pide un permiso especial."
            : filtro == null ? "Esta carpeta está vacía."
            : frase.isEmpty() ? "Ningún archivo se llama así. Calex puede buscarlo por tipo, fecha o tamaño."
            : "No hay archivos que coincidan con «" + frase + "».");
        botonVacio.setText(permiso ? "Buscar con Calex" : "Dar permiso");
        botonVacio.setVisibility(!permiso || (filtro != null && frase.isEmpty()) ? VISIBLE : GONE);
        pintarCabeza();
    }

    private void pintarCabeza() {
        limpiar.setVisibility(busca.getText().length() > 0 ? VISIBLE : GONE);
        atras.setVisibility(eligiendo || filtro != null || !carpeta.equals(RAIZ) ? VISIBLE : GONE);
        titulo.setText(eligiendo ? (elegidos.size() == 1 ? "1 elegido" : elegidos.size() + " elegidos")
            : filtro != null ? (items.size() == 1 ? "1 resultado" : items.size() + " resultados")
            : carpeta.equals(RAIZ) ? "Archivos" : carpeta.getName().equals("Download") ? "Descargas" : carpeta.getName());
        String a = eligiendo ? (elegidos.isEmpty() ? "" : "Acciones") : portapapeles.isEmpty() || filtro != null ? "" : mover ? "Mover acá" : "Pegar acá";
        accion.setText(a);
        accion.setVisibility(a.isEmpty() ? GONE : VISIBLE);
        for (int i = 0; i < lugares.getChildCount(); i++) {
            View v = lugares.getChildAt(i);
            v.setBackground(Estilo.fila(p, filtro == null && v.getTag().equals(carpeta) ? Estilo.TARJETA2 : Estilo.NADA, Estilo.TARJETA3, 12));
        }
    }

    /** Botón Atrás: primero sale de lo que esté abierto. */
    boolean atras() {
        if (eligiendo) { elegir(false); return true; }
        if (filtro != null || busca.getText().length() > 0) { cerrarBusqueda(); return true; }
        if (carpeta.equals(RAIZ)) return false;
        abrirCarpeta(carpeta.getParentFile());
        return true;
    }

    private void soltarBusqueda() {
        filtro = null;
        frase = "";
        if (busca.getText().length() > 0) busca.setText("");
        p.sinTeclado();
    }

    private void cerrarBusqueda() {
        soltarBusqueda();
        leer();
    }

    private void elegir(boolean si) {
        eligiendo = si;
        elegidos.clear();
        filas.refrescar();
        pintarCabeza();
    }

    // ---------- buscar ----------

    private void buscar(Filtro f, String pedido) {
        if (!p.tieneArchivos()) { p.pedirArchivos(); return; }
        filtro = f;
        frase = pedido;
        int mio = ++turno;
        lector.execute(() -> {
            List<Item> l = new ArrayList<>();
            String[] col = { MediaStore.Files.FileColumns.DATA, MediaStore.Files.FileColumns.SIZE, MediaStore.Files.FileColumns.DATE_MODIFIED, MediaStore.Files.FileColumns.MIME_TYPE };
            try (Cursor c = p.getContentResolver().query(MediaStore.Files.getContentUri("external"), col, null, null, null)) {
                while (c != null && c.moveToNext() && mio == turno) {
                    String ruta = c.getString(0);
                    if (ruta == null) continue;
                    File x = new File(ruta);
                    boolean dir = c.isNull(3) && (f.palabras.length > 0 || f.tipo.equals("carpeta")) && x.getName().indexOf('.') < 0 && x.isDirectory();
                    if (c.isNull(3) && !dir && x.getName().indexOf('.') < 0) continue;
                    if (!x.getName().startsWith(".") && f.pasa(x.getName(), dir, c.getLong(1), c.getLong(2) * 1000)) l.add(new Item(x, dir, c.getLong(1), c.getLong(2) * 1000));
                }
            }
            ordenar(l, f.orden, false);
            List<Item> r = l.size() > 1000 ? new ArrayList<>(l.subList(0, 1000)) : l;
            hilo.post(() -> { if (mio == turno) { rollo.irA(0, false); mostrar(r); } });
        });
    }

    private void pedirACalex() {
        String q = busca.getText().toString().trim();
        if (q.isEmpty()) {
            p.teclado(busca);
            p.avisar("Escribí qué buscás, por ejemplo: los videos más pesados");
            return;
        }
        hilo.removeCallbacks(buscarYa);
        p.sinTeclado();
        if (!p.calex.dentro()) { p.entrar(); return; }
        p.avisar("Calex está buscando…");
        preguntar.setEnabled(false);
        preguntar.setAlpha(0.5f);
        p.calex.filtro(q, (f, e) -> {
            preguntar.setEnabled(true);
            preguntar.setAlpha(1);
            if (!busca.getText().toString().trim().equals(q)) return;
            if (e != null) p.avisar(e); else buscar(f, q);
        });
    }

    // ---------- menús ----------

    private void menuCarpeta() {
        new Hoja(p, "Archivos", null)
            .opcion(Icono.MAS, "Nueva carpeta", () -> new Hoja(p, "Nueva carpeta", null).campo("Nombre", "Carpeta nueva", "Crear carpeta", n -> {
                File f = new File(carpeta, Enlace.limpio(n));
                if (f.exists()) p.avisar("Ya hay algo con ese nombre");
                else if (!f.mkdirs()) p.avisar("Android no deja crear carpetas acá");
                leer();
            }).mostrar())
            .opcion(Icono.TILDE, "Elegir varios", () -> elegir(true))
            .elegible("Ordenar por nombre", orden == 0, () -> { orden = 0; leer(); })
            .elegible("Ordenar por fecha", orden == 1, () -> { orden = 1; leer(); })
            .elegible("Ordenar por tamaño", orden == 2, () -> { orden = 2; leer(); }).mostrar();
    }

    private void menu(List<File> l) {
        File f = l.get(0);
        boolean uno = l.size() == 1, hayCarpeta = false;
        for (File x : l) hayCarpeta |= x.isDirectory();
        Hoja h = new Hoja(p, uno ? f.getName() : l.size() + " elegidos", null);
        if (!hayCarpeta) h.opcion(Icono.BT, "Enviar al " + Equipo.otro(p), () -> enviar(l, false));
        if (!hayCarpeta && !p.central.pc().isEmpty()) h.opcion(Icono.BT, "Enviar a la PC", () -> enviar(l, true));
        if (uno && !hayCarpeta) h.opcion(Icono.CALEX, "Preguntarle a Calex", () -> preguntar(f));
        if (!hayCarpeta) h.opcion(Icono.SUBE, "Compartir", () -> compartir(l));
        h.opcion(Icono.HOJA, "Copiar", () -> tomar(l, false));
        h.opcion(Icono.CARPETA, "Mover", () -> tomar(l, true));
        if (uno) h.opcion(Icono.LAPIZ, "Cambiar nombre", () -> new Hoja(p, "Cambiar nombre", null).campo("Nombre", f.getName(), "Guardar nombre", n -> {
            File d = new File(f.getParentFile(), Enlace.limpio(n));
            if (d.exists()) p.avisar("Ya hay algo con ese nombre");
            else if (!f.renameTo(d)) p.avisar("No se pudo cambiar el nombre");
            recargar();
        }).mostrar());
        if (uno && !eligiendo) h.opcion(Icono.TILDE, "Elegir varios", () -> { elegir(true); elegidos.add(f); filas.refrescar(); pintarCabeza(); });
        String que = uno ? (hayCarpeta ? "Borrar la carpeta y su contenido" : "Borrar el archivo") : "Borrar " + l.size() + " elementos";
        h.peligro(Icono.EQUIS, "Borrar", () -> new Hoja(p, uno ? "¿Borrar «" + f.getName() + "»?" : "¿Borrar " + l.size() + " elementos?", "No se puede recuperar.")
            .peligro(null, que, () -> obra("Borrando…", "Listo, se borró", () -> { for (File x : l) borrar(x); })).mostrar());
        h.mostrar();
    }

    private void recargar() {
        elegir(false);
        if (filtro != null) buscar(filtro, frase); else leer();
    }

    private void enviar(List<File> l, boolean aPc) {
        if (aPc && !p.central.conPc()) { p.avisar("La PC no está conectada. Abrí Calex Desk en la PC."); return; }
        if (!aPc && !p.central.conectado()) {
            if (p.central.companero().isEmpty()) p.elegirCelular();
            else p.avisar("El " + Equipo.otro(p) + " no está conectado. Abrí Calex Desk ahí también.");
            return;
        }
        for (File f : l) p.central.enviar(f, aPc);
        elegir(false);
    }

    private void tomar(List<File> l, boolean m) {
        portapapeles = l;
        mover = m;
        elegir(false);
        cerrarBusqueda();
        p.avisar("Andá a la carpeta de destino y tocá «" + (m ? "Mover" : "Pegar") + " acá»");
    }

    private void pegar() {
        List<File> l = portapapeles;
        File d = carpeta;
        boolean m = mover;
        portapapeles = new ArrayList<>();
        obra(m ? "Moviendo…" : "Copiando…", m ? "Listo, se movió" : "Listo, se copió", () -> {
            for (File f : l) {
                if ((d.getCanonicalPath() + "/").startsWith(f.getCanonicalPath() + "/")) throw new IOException("Una carpeta no puede ir adentro de sí misma");
                if (m && d.equals(f.getParentFile())) continue;
                File n = libre(new File(d, f.getName()));
                if (m && f.renameTo(n)) continue;
                copiar(f, n);
                if (m) borrar(f);
            }
        });
    }

    private void obra(String mientras, String fin, Obra o) {
        trabajando = true;
        p.avisar(mientras);
        obrero.execute(() -> {
            String e = null;
            try { o.hacer(); } catch (IOException | RuntimeException x) { e = x.getMessage() == null ? "No se pudo terminar" : x.getMessage(); }
            String error = e;
            hilo.post(() -> { trabajando = false; p.avisar(error == null ? fin : error); recargar(); });
        });
    }

    private static File libre(File f) {
        String n = f.getName(), ext = Filtro.extension(n).isEmpty() ? "" : n.substring(n.lastIndexOf('.')), base = n.substring(0, n.length() - ext.length());
        for (int i = 2; f.exists(); i++) f = new File(f.getParentFile(), base + " " + i + ext);
        return f;
    }

    private static void copiar(File a, File b) throws IOException {
        if (a.isDirectory()) {
            if (!b.mkdirs()) throw new IOException("Android no deja escribir en esa carpeta");
            File[] l = a.listFiles();
            if (l == null) throw new IOException("No se pudo leer «" + a.getName() + "»");
            for (File x : l) copiar(x, new File(b, x.getName()));
            return;
        }
        if (b.getParentFile().getUsableSpace() < a.length()) throw new IOException("No hay espacio suficiente");
        try {
            Files.copy(a.toPath(), b.toPath(), StandardCopyOption.COPY_ATTRIBUTES);
        } catch (IOException e) {
            b.delete();
            throw new IOException("No se pudo copiar «" + a.getName() + "»");
        }
    }

    private static void borrar(File f) throws IOException {
        File[] l = Files.isSymbolicLink(f.toPath()) ? null : f.listFiles();
        if (l != null) for (File x : l) borrar(x);
        if (!f.delete() && f.exists()) throw new IOException("No se pudo borrar «" + f.getName() + "»");
    }

    private static String mime(File f) {
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(Filtro.extension(f.getName()));
        return m == null ? "application/octet-stream" : m;
    }

    private void abrir(File f) {
        p.abrir(new Intent(Intent.ACTION_VIEW).setDataAndType(Prestar.uri(f), mime(f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private void compartir(List<File> l) {
        ArrayList<Uri> u = new ArrayList<>();
        for (File f : l) u.add(Prestar.uri(f));
        ClipData clip = ClipData.newRawUri("", u.get(0));
        for (int i = 1; i < u.size(); i++) clip.addItem(new ClipData.Item(u.get(i)));
        Intent i = u.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u.get(0))
            : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u);
        i.setType(u.size() == 1 ? mime(l.get(0)) : "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).setClipData(clip);
        p.abrir(Intent.createChooser(i, null));
        elegir(false);
    }

    // ---------- mostrarle un archivo a Calex ----------

    private void preguntar(File f) {
        String tipo = Filtro.tipo(f.getName()), e = Filtro.extension(f.getName());
        boolean texto = !e.isEmpty() && " txt md csv json xml html log ini java js py css yml srt ".contains(" " + e + " ");
        if (!texto && !tipo.equals("imagen") && !e.equals("pdf")) { p.avisar("Calex puede leer fotos, PDF y archivos de texto"); return; }
        obrero.execute(() -> {
            JSONArray docs = null, imgs = null;
            try {
                if (texto) {
                    byte[] b = new byte[56000];
                    int n = 0;
                    try (InputStream in = new FileInputStream(f)) {
                        for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0; ) n += k;
                    }
                    docs = new JSONArray().put(new JSONObject().put("name", f.getName()).put("text", new String(b, 0, n, StandardCharsets.UTF_8)));
                } else {
                    imgs = tipo.equals("imagen") ? new JSONArray().put(foto(BitmapFactory.decodeFile(f.getPath(), muestra(f)))) : paginas(f);
                }
            } catch (IOException | JSONException | RuntimeException x) {
                hilo.post(() -> p.avisar("No se pudo leer «" + f.getName() + "»"));
                return;
            }
            JSONArray d = docs, i = imgs;
            hilo.post(() -> p.charla.adjuntar(f.getName(), d, i));
        });
    }

    /** Las primeras cuatro páginas del PDF, como fotos. */
    private static JSONArray paginas(File f) throws IOException {
        JSONArray l = new JSONArray();
        try (ParcelFileDescriptor d = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer r = new PdfRenderer(d)) {
            for (int i = 0; i < Math.min(4, r.getPageCount()); i++) {
                try (PdfRenderer.Page g = r.openPage(i)) {
                    float k = 1300f / Math.max(g.getWidth(), g.getHeight());
                    Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(g.getWidth() * k)), Math.max(1, Math.round(g.getHeight() * k)), Bitmap.Config.ARGB_8888);
                    b.eraseColor(Color.WHITE);
                    g.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    l.put(foto(b));
                }
            }
        }
        return l;
    }

    private static BitmapFactory.Options muestra(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / 1300);
        o.inJustDecodeBounds = false;
        return o;
    }

    private static String foto(Bitmap b) throws IOException {
        if (b == null) throw new IOException();
        float k = Math.min(1, 1300f / Math.max(b.getWidth(), b.getHeight()));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true).compress(Bitmap.CompressFormat.JPEG, 80, o);
        return "data:image/jpeg;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    static String peso(long b) {
        if (b < 1000) return b + " B";
        String[] u = { "KB", "MB", "GB", "TB" };
        double n = b;
        int i = -1;
        while (n >= 1000 && i < 3) { n /= 1000; i++; }
        return String.format(new Locale("es", "AR"), n < 10 ? "%.1f %s" : "%.0f %s", n, u[i]);
    }

    private final class Fila extends LinearLayout {
        private final ImageView icono = new ImageView(p), fin = new ImageView(p);
        private final TextView nombre = Estilo.unaLinea(Estilo.texto(p, "", 17, Estilo.TEXTO, 400)), dato = Estilo.unaLinea(Estilo.texto(p, "", 13, Estilo.TEXTO2, 400));
        private Item it;

        Fila() {
            super(p);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(p.dp(14), 0, p.dp(6), 0);
            setBackground(Estilo.fila(p, Estilo.NADA, Estilo.TARJETA2, 0));
            icono.setBackground(Estilo.fondo(p, Estilo.TARJETA2, 9));
            icono.setClipToOutline(true);
            addView(icono, new LayoutParams(p.dp(42), p.dp(42)));
            LinearLayout t = new LinearLayout(p);
            t.setOrientation(VERTICAL);
            t.addView(nombre);
            t.addView(dato);
            LayoutParams l = new LayoutParams(0, -2, 1);
            l.leftMargin = p.dp(13);
            addView(t, l);
            fin.setScaleType(ImageView.ScaleType.CENTER);
            addView(fin, new LayoutParams(p.dp(48), -1));
            fin.setOnClickListener(v -> { if (eligiendo) tocar(); else menu(Collections.singletonList(it.f)); });
            setOnClickListener(v -> tocar());
            setOnLongClickListener(v -> { Estilo.golpe(v); if (!eligiendo) menu(Collections.singletonList(it.f)); return true; });
        }

        private void tocar() {
            if (eligiendo) {
                if (!elegidos.remove(it.f)) elegidos.add(it.f);
                Estilo.toque(this);
                llenar(it);
                pintarCabeza();
            } else if (it.carpeta) {
                soltarBusqueda();
                abrirCarpeta(it.f);
            } else abrir(it.f);
        }

        void llenar(Item i) {
            it = i;
            nombre.setText(i.nombre);
            String d = (i.carpeta ? "" : peso(i.tam) + " · ") + fecha.format(new Date(i.fecha));
            dato.setText(filtro != null && i.f.getParentFile() != null ? i.f.getParentFile().getName() + " · " + d : d);
            boolean si = elegidos.contains(i.f);
            fin.setImageDrawable(new Icono(p, !eligiendo ? Icono.PUNTOS : si ? Icono.TILDE : "O 12 12 8", si ? Estilo.ACENTO : Estilo.TEXTO3, 21));
            fin.setContentDescription((eligiendo ? "Elegir " : "Opciones de ") + i.nombre);
            icono.setScaleType(ImageView.ScaleType.CENTER);
            icono.setImageDrawable(new Icono(p, Icono.tipo(i.nombre, i.carpeta), Estilo.ACENTO, 23));
            String t = Filtro.tipo(i.nombre), clave = i.f.getPath() + i.fecha;
            icono.setTag(clave);
            if (i.carpeta || !(t.equals("imagen") || t.equals("video"))) return;
            Bitmap b = fotos.get(clave);
            if (b != null) { poner(b); return; }
            pintor.execute(() -> {
                if (!clave.equals(icono.getTag())) return; // la fila ya pasó de largo
                try {
                    Size s = new Size(128, 128);
                    Bitmap m = t.equals("imagen") ? ThumbnailUtils.createImageThumbnail(i.f, s, null) : ThumbnailUtils.createVideoThumbnail(i.f, s, null);
                    fotos.put(clave, m);
                    hilo.post(() -> { if (clave.equals(icono.getTag())) poner(m); });
                } catch (IOException | RuntimeException e) {
                    // sin miniatura queda el icono
                }
            });
        }

        private void poner(Bitmap b) {
            icono.setScaleType(ImageView.ScaleType.CENTER_CROP);
            icono.setImageBitmap(b);
        }
    }
}
