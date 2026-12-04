package ar.calex.desk;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Tus playlists de Spotify y YouTube Music. Se agregan compartiéndolas con Calex Desk o pegando el enlace. */
final class Listas {
    private static final Pattern SPOTIFY = Pattern.compile("(?:open\\.spotify\\.com/(?:intl-\\w+/)?|spotify:)(playlist|album|artist)[/:]([A-Za-z0-9]{10,40})"),
        YOUTUBE = Pattern.compile("(?:music\\.|www\\.|m\\.)?youtube\\.com/playlist\\?(?:[^\\s#]*&)?list=([A-Za-z0-9_-]{10,80})"),
        ENLACE = Pattern.compile("https://(?:spotify\\.link|spotify\\.app\\.link)/\\S+");
    private static final ExecutorService fondo = Executors.newFixedThreadPool(2);

    private final Principal p;

    Listas(Principal p) { this.p = p; }

    private JSONArray todas() {
        try { return new JSONArray(p.pref.getString("playlists", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    /** «spotify:playlist:…» o la dirección de YouTube Music; vacío si el texto no trae ninguna playlist. */
    static String reconocer(String s) {
        Matcher m = SPOTIFY.matcher(s);
        if (m.find()) return "spotify:" + m.group(1) + ":" + m.group(2);
        m = YOUTUBE.matcher(s);
        return m.find() ? "https://music.youtube.com/playlist?list=" + m.group(1) : "";
    }

    static boolean parece(String s) { return s != null && (!reconocer(s).isEmpty() || ENLACE.matcher(s).find()); }

    void agregar(String texto) {
        p.avisar("Agregando la playlist…");
        fondo.execute(() -> {
            String error = null, titulo = "";
            try {
                String u = reconocer(texto);
                Matcher corto = ENLACE.matcher(texto);
                if (u.isEmpty() && corto.find()) u = reconocer(Red.destino(corto.group())); // enlaces cortos de Spotify
                if (u.isEmpty()) throw new IOException("Ese enlace no es de una playlist de Spotify ni de YouTube Music");
                boolean sp = u.startsWith("spotify:");
                String web = sp ? "https://open.spotify.com/" + u.substring(8).replace(':', '/') : u.replace("music.", "www.");
                JSONObject j = new JSONObject(Red.leer((sp ? "https://open.spotify.com/oembed?url=" : "https://www.youtube.com/oembed?format=json&url=") + URLEncoder.encode(web, "UTF-8")));
                titulo = j.optString("title", "Playlist");
                JSONArray l = new JSONArray();
                l.put(new JSONObject().put("u", u).put("t", titulo).put("i", j.optString("thumbnail_url")));
                JSONArray antes = todas();
                for (int i = 0; i < antes.length(); i++) if (!antes.getJSONObject(i).getString("u").equals(u)) l.put(antes.getJSONObject(i));
                p.pref.edit().putString("playlists", l.toString()).apply();
            } catch (Red.Codigo e) {
                error = "Esa playlist es privada o ya no existe. Hacela pública en Spotify y probá de nuevo.";
            } catch (JSONException e) {
                error = "No se pudo leer la playlist. Probá de nuevo.";
            } catch (IOException e) {
                error = e.getClass() == IOException.class && e.getMessage() != null ? e.getMessage() : Red.porque(e, "El servicio de música");
            }
            String d = error != null ? error : "«" + titulo + "» ya está en tus playlists";
            boolean bien = error == null;
            p.runOnUiThread(() -> { p.avisar(d); if (bien) abrir(); });
        });
    }

    /** El menú de playlists. */
    void abrir() {
        JSONArray l = todas();
        Hoja h = new Hoja(p, "Mis playlists", l.length() == 0 ? "En Spotify o YouTube Music tocá Compartir en una playlist y elegí Calex Desk. También podés pegar el enlace acá." : null);
        for (int i = 0; i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o != null) h.propia(fila(o), () -> poner(o), () -> quitar(o));
        }
        h.opcion(Icono.MAS, "Agregar con un enlace", () -> new Hoja(p, "Agregar playlist", null).campo("Enlace de Spotify o YouTube Music", copiado(), "Agregar playlist", this::agregar).mostrar());
        h.opcion(Icono.FLECHA, "Abrir mi biblioteca de Spotify", () -> p.abrir(new Intent(Intent.ACTION_VIEW, Uri.parse("spotify:collection"))));
        h.mostrar();
    }

    private String copiado() {
        ClipData c = p.getSystemService(ClipboardManager.class).getPrimaryClip();
        CharSequence s = c == null || c.getItemCount() == 0 ? null : c.getItemAt(0).getText();
        return s != null && parece(s.toString()) ? s.toString().trim() : "";
    }

    private void quitar(JSONObject o) {
        new Hoja(p, "¿Quitar «" + o.optString("t") + "»?", "Se quita de este menú. En tu cuenta de música no cambia nada.").peligro(null, "Quitar del menú", () -> {
            JSONArray l = new JSONArray(), antes = todas();
            for (int i = 0; i < antes.length(); i++) if (!antes.optJSONObject(i).optString("u").equals(o.optString("u"))) l.put(antes.optJSONObject(i));
            p.pref.edit().putString("playlists", l.toString()).apply();
            abrir();
        }).mostrar();
    }

    private void poner(JSONObject o) {
        String u = o.optString("u");
        if (!p.central.conPc()) { aca(u); return; }
        new Hoja(p, o.optString("t"), null)
            .opcion(Icono.PLAY, "Poner en este celular", () -> aca(u))
            .opcion(Icono.PLAY, "Abrir en la PC", () -> { p.central.aPc("u " + u); p.avisar("Abriendo en la PC…"); }).mostrar();
    }

    /** Si el reproductor acepta la orden, suena sin salir de acá; si no, se abre su app. */
    private void aca(String u) {
        if (p.central.ponerLista(u)) { p.avisar("Poniendo la playlist…"); return; }
        p.abrir(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
    }

    private View fila(JSONObject o) {
        LinearLayout f = new LinearLayout(p);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(p.dp(22), p.dp(6), p.dp(18), p.dp(6));
        ImageView i = Icono.vista(p, Icono.MUSICA, Estilo.TEXTO2, 22);
        i.setBackground(Estilo.fondo(p, Estilo.TARJETA3, 8));
        i.setClipToOutline(true);
        f.addView(i, new LinearLayout.LayoutParams(p.dp(50), p.dp(50)));
        LinearLayout t = new LinearLayout(p);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(Estilo.unaLinea(Estilo.texto(p, o.optString("t"), 17, Estilo.TEXTO, 600)));
        TextView d = Estilo.texto(p, o.optString("u").startsWith("spotify:") ? "Spotify" : "YouTube Music", 14, Estilo.TEXTO2, 400);
        t.addView(d);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
        l.leftMargin = p.dp(14);
        f.addView(t, l);
        tapa(p, o.optString("i"), i);
        return f;
    }

    private static void tapa(Context c, String url, ImageView v) {
        if (!url.startsWith("https://")) return;
        fondo.execute(() -> {
            File f = new File(c.getCacheDir(), "tapa" + Integer.toHexString(url.hashCode()));
            try {
                if (f.length() == 0) try (InputStream in = Red.abrir(url).getInputStream(); OutputStream o = new FileOutputStream(f)) {
                    byte[] b = new byte[16384];
                    for (int n, t = 0; (n = in.read(b)) > 0 && t < 4_000_000; t += n) o.write(b, 0, n);
                }
                Bitmap b = BitmapFactory.decodeFile(f.getPath());
                if (b == null) { f.delete(); return; }
                v.post(() -> { v.setScaleType(ImageView.ScaleType.CENTER_CROP); v.setImageBitmap(b); });
            } catch (IOException e) {
                f.delete(); // sin tapa queda el icono
            }
        });
    }
}
