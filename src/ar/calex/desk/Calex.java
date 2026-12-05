package ar.calex.desk;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Habla con el servidor de Calex, con la misma cuenta y las mismas charlas que la app de Calex. */
final class Calex {
    static final String SITIO = "https://calex.federicoreta773.workers.dev";
    private static final Pattern ACCION = Pattern.compile("```calex-action\\s*([\\s\\S]*?)(```|$)");

    interface Listo<T> { void a(T valor, String error); }

    interface Respuesta {
        void parte(String todo);
        /** error es null si salió bien. */
        void fin(String todo, String error);
    }

    static final class Pedido {
        private volatile boolean corta;
        private volatile HttpURLConnection con;
        void cortar() {
            corta = true;
            HttpURLConnection c = con;
            if (c != null) new Thread(c::disconnect).start();
        }
    }

    private interface Tarea<T> { T hacer() throws IOException, JSONException; }

    private final SharedPreferences pref;
    private final Handler hilo = new Handler(Looper.getMainLooper());
    private final ExecutorService fondo = Executors.newCachedThreadPool();
    private final Central central;
    String charla;

    private final Context ctx;

    Calex(Context c) {
        ctx = c.getApplicationContext();
        pref = Ajustes.de(c);
        central = Central.de(c);
    }

    boolean dentro() { return !pref.getString("sesion", "").isEmpty(); }
    String sesion() { return pref.getString("sesion", ""); }

    /** Se entró desde la página de Calex. */
    void adoptar(String s) {
        pref.edit().putString("sesion", s).apply();
        estado((n, e) -> { });
    }

    String cuenta() { return pref.getString("cuenta", ""); }

    private <T> void correr(Tarea<T> t, Listo<T> l) {
        fondo.execute(() -> {
            T v = null;
            String e = null;
            try { v = t.hacer(); }
            catch (IOException x) { e = x instanceof Fallo ? x.getMessage() : "Sin conexión con Calex. Revisá internet y probá de nuevo."; }
            catch (JSONException x) { e = "Calex respondió algo que no se entiende. Probá de nuevo."; }
            T valor = v;
            String error = e;
            hilo.post(() -> l.a(valor, error));
        });
    }

    private static final class Fallo extends IOException { Fallo(String m) { super(m); } }

    private HttpURLConnection abrir(String metodo, String ruta, JSONObject cuerpo) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(SITIO + ruta).openConnection();
        c.setRequestMethod(metodo);
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(15000);
        c.setReadTimeout(90000);
        c.setRequestProperty("User-Agent", "CalexDesk");
        if (dentro()) c.setRequestProperty("Cookie", "dot_session=" + pref.getString("sesion", ""));
        if (cuerpo != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.getOutputStream().write(cuerpo.toString().getBytes(StandardCharsets.UTF_8));
        }
        int n = c.getResponseCode();
        for (Map.Entry<String, List<String>> h : c.getHeaderFields().entrySet()) if ("set-cookie".equalsIgnoreCase(h.getKey())) for (String g : h.getValue())
            if (g.startsWith("dot_session=")) pref.edit().putString("sesion", g.substring(12).split(";", 2)[0]).apply();
        if (n == 401) throw new Fallo("Iniciá sesión en Calex desde Ajustes.");
        if (n >= 400) {
            String m = "";
            try { m = new JSONObject(leer(c.getErrorStream())).optString("error"); } catch (JSONException e) { /* sin detalle */ }
            throw new Fallo(m.isEmpty() ? "Calex no pudo responder (" + n + "). Probá de nuevo." : m);
        }
        return c;
    }

    private static String leer(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        in.close();
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    // ---------- cuenta ----------

    /** Trae el nombre de la cuenta; vacío si la sesión ya no vale. */
    void estado(Listo<String> l) {
        correr(() -> {
            JSONObject u = new JSONObject(leer(abrir("GET", "/auth/status", null).getInputStream())).optJSONObject("user");
            if (u == null) { pref.edit().remove("sesion").remove("cuenta").apply(); return ""; }
            String n = "guest".equals(u.optString("provider")) ? "Invitado" : u.optString("name");
            if (n.isEmpty()) n = u.optString("email", "Tu cuenta");
            pref.edit().putString("cuenta", n).apply();
            return n;
        }, l);
    }

    void invitado(Listo<String> l) { correr(() -> { leer(abrir("POST", "/auth/guest", new JSONObject()).getInputStream()); return "ok"; }, l); }

    /** Código que se escribe en Calex → Configuración → Vincular una TV. */
    void codigo(Listo<JSONObject> l) { correr(() -> new JSONObject(leer(abrir("POST", "/auth/tv/start", new JSONObject()).getInputStream())), l); }

    void consultar(String clave, Listo<String> l) {
        correr(() -> new JSONObject(leer(abrir("GET", "/auth/tv/poll?poll=" + Uri.encode(clave), null).getInputStream())).optString("status"), l);
    }

    /** Vuelta del inicio con Google en el navegador. */
    void canjear(String codigo, Listo<String> l) {
        correr(() -> {
            HttpURLConnection c = abrir("GET", "/auth/app?code=" + Uri.encode(codigo), null);
            c.disconnect();
            return "ok";
        }, l);
    }

    void salir(Runnable r) {
        correr(() -> leer(abrir("POST", "/auth/logout", new JSONObject()).getInputStream()), (v, e) -> {
            pref.edit().remove("sesion").remove("cuenta").apply();
            charla = null;
            r.run();
        });
    }

    // ---------- charla ----------

    Pedido hablar(String mensaje, JSONArray docs, JSONArray fotos, boolean voz, Respuesta r) {
        Pedido p = new Pedido();
        fondo.execute(() -> {
            StringBuilder todo = new StringBuilder();
            String error = null;
            try { conversar(p, mensaje, charla, docs, fotos, voz, todo, r); }
            catch (Fallo e) { error = e.getMessage(); }
            catch (IOException | JSONException e) { error = p.corta ? null : "Se cortó la conexión con Calex. Probá de nuevo."; }
            String limpio = limpiar(todo.toString()), fallo = error;
            hilo.post(() -> {
                if (!p.corta) actuar(todo.toString());
                r.fin(limpio.isEmpty() && fallo == null && !p.corta ? "Listo." : limpio, fallo);
            });
        });
        return p;
    }

    private String conversar(Pedido p, String mensaje, String id, JSONArray docs, JSONArray fotos, boolean voz, StringBuilder todo, Respuesta r) throws IOException, JSONException {
        JSONObject j = new JSONObject().put("message", mensaje).put("level", voz || r == null ? 30 : 50).put("music", r != null && central.tema() != null);
        if (id != null) j.put("chatId", id);
        if (voz) j.put("live", true);
        if (r != null) docs = Memoria.docs(ctx, mensaje, docs); // lo que Calex recuerda de vos viaja con cada mensaje
        if (docs != null && docs.length() > 0) j.put("docs", docs);
        if (fotos != null) j.put("images", fotos);
        HttpURLConnection c = abrir("POST", "/chat", j);
        p.con = c;
        long ultimo = 0;
        String nueva = null;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            for (String l; !p.corta && (l = in.readLine()) != null; ) {
                if (!l.startsWith("data:")) continue;
                JSONObject e = new JSONObject(l.substring(5));
                String t = e.optString("type");
                if (t.equals("chat")) { nueva = e.optString("id"); if (r != null) charla = nueva; }
                else if (t.equals("error")) throw new Fallo(e.optString("text"));
                else if (t.equals("token")) {
                    todo.append(e.optString("text"));
                    if (r != null && System.currentTimeMillis() - ultimo > 60) {
                        ultimo = System.currentTimeMillis();
                        String va = limpiar(todo.toString());
                        hilo.post(() -> { if (!p.corta) r.parte(va); });
                    }
                }
            }
        } finally {
            c.disconnect();
        }
        return nueva;
    }

    static String limpiar(String s) { return ACCION.matcher(s).replaceAll("").trim(); }

    /** Calex puede manejar la música («poné la siguiente»). Las demás acciones se hacen desde la app de Calex. */
    private void actuar(String s) {
        Matcher m = ACCION.matcher(s);
        if (!m.find()) return;
        String a;
        try { a = new JSONObject(m.group(1).trim()).optString("action"); } catch (JSONException e) { return; }
        if (a.endsWith(".pause")) central.orden("pausa", 0);
        else if (a.endsWith(".next")) central.orden("sigue", 0);
        else if (a.endsWith(".prev")) central.orden("antes", 0);
        else if (a.endsWith(".play")) central.orden("play", 0);
    }

    // ---------- búsqueda de archivos ----------

    /**
     * Calex traduce la frase a un filtro. Solo viaja la frase: los nombres de tus archivos no salen del celular.
     * Las instrucciones van como documento para que el servidor no busque en la web ni arme una página.
     */
    void filtro(String frase, Listo<Filtro> l) {
        correr(() -> {
            String guia = "Sos el buscador de archivos de un celular. Hoy es " + java.time.LocalDate.now() + " (" + java.time.LocalDate.now().getDayOfWeek() + "). "
                + "Respondé SOLO un objeto JSON, sin texto extra. Claves, todas opcionales: "
                + "\"palabras\": lista de palabras que tienen que estar en el NOMBRE del archivo (solo si la persona dio un nombre o tema concreto; nunca palabras como foto, archivo o video); "
                + "\"tipo\": uno de imagen, video, audio, documento, comprimido, apk, carpeta; \"ext\": lista de extensiones sin punto; "
                + "\"desde\" y \"hasta\": fechas AAAA-MM-DD; \"min_mb\" y \"max_mb\": números; \"orden\": recientes, antiguos, grandes o nombre. "
                + "Ejemplo: «los pdf pesados de esta semana» → {\"ext\":[\"pdf\"],\"desde\":\"" + java.time.LocalDate.now().minusDays(7) + "\",\"orden\":\"grandes\"}";
            JSONArray docs = new JSONArray().put(new JSONObject().put("name", "formato del buscador").put("text", guia));
            StringBuilder todo = new StringBuilder();
            String id = conversar(new Pedido(), "Pasá este pedido a JSON según el formato del buscador: «" + frase + "»", null, docs, null, false, todo, null);
            if (id != null) try { abrir("DELETE", "/chats/" + id, null).disconnect(); } catch (IOException e) { /* queda en el historial, no molesta */ }
            Filtro f = Filtro.deCalex(todo.toString());
            if (f == null) throw new Fallo("Calex no entendió qué buscar. Probá con otras palabras.");
            return f;
        }, l);
    }
}
