package ar.calex.desk;

import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Letra con tiempos, de LRCLIB. Solo se le manda el título y el artista. */
final class Letra {
    private static final Pattern RENGLON = Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\]([^\\[\\n]*)");
    private final ExecutorService fondo = Executors.newSingleThreadExecutor();
    private final Handler hilo = new Handler(Looper.getMainLooper());
    private final Runnable listo;
    private String clave = "";
    private List<String> texto = new ArrayList<>();
    private List<Long> tiempo = new ArrayList<>();

    Letra(Runnable listo) { this.listo = listo; }

    boolean hay() { return !texto.isEmpty(); }

    void buscar(String titulo, String artista, long dur) {
        String k = titulo + "\n" + artista;
        if (k.equals(clave)) return;
        clave = k;
        texto = new ArrayList<>();
        tiempo = new ArrayList<>();
        fondo.execute(() -> {
            if (!k.equals(clave)) return;
            List<String> l = new ArrayList<>();
            List<Long> t = new ArrayList<>();
            boolean fallo = false;
            try { bajar(limpio(titulo), limpio(artista), dur, l, t); } catch (IOException | JSONException e) { fallo = true; }
            boolean reintentar = fallo;
            hilo.post(() -> {
                if (!k.equals(clave)) return;
                if (reintentar) clave = ""; // sin internet: se prueba en el próximo cambio
                texto = l;
                tiempo = t;
                listo.run();
            });
        });
    }

    /** Saca lo que no es del título: «(Official Video)», «- Remastered 2011», «feat. …». */
    static String limpio(String s) {
        String r = s.replaceAll("(?i)\\s*[(\\[][^)\\]]*(official|oficial|video|audio|lyric|letra|remaster|live|en vivo|feat|ft\\.|hd|4k)[^)\\]]*[)\\]]", "")
            .replaceAll("(?i)\\s+-\\s+(remaster|live|en vivo|radio edit|single version|\\d{4} remaster).*$", "").replaceAll("(?i)\\s+(feat\\.?|ft\\.)\\s.*$", "").replaceAll("(?i)(vevo|\\s+-\\s+topic)$", "").trim();
        return r.isEmpty() ? s : r;
    }

    private static void bajar(String titulo, String artista, long dur, List<String> l, List<Long> t) throws IOException, JSONException {
        // en YouTube el artista suele venir adentro del título
        String consulta = titulo.contains(" - ") ? "q=" + URLEncoder.encode(titulo, "UTF-8") : "track_name=" + URLEncoder.encode(titulo, "UTF-8") + "&artist_name=" + URLEncoder.encode(artista, "UTF-8");
        HttpURLConnection c = (HttpURLConnection) new URL("https://lrclib.net/api/search?" + consulta).openConnection();
        c.setRequestProperty("User-Agent", "CalexDesk");
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0 && o.size() < 3_000_000; ) o.write(b, 0, n);
        }
        JSONArray a = new JSONArray(o.toString("UTF-8"));
        String mejor = "";
        double cerca = dur > 0 ? 6 : 1e9; // otra versión de la canción tendría los tiempos corridos
        for (int i = 0; i < a.length(); i++) {
            JSONObject j = a.getJSONObject(i);
            String s = j.isNull("syncedLyrics") ? "" : j.optString("syncedLyrics");
            double d = dur > 0 ? Math.abs(j.optDouble("duration", 0) - dur / 1000.0) : i;
            if (!s.isEmpty() && d < cerca) { cerca = d; mejor = s; }
        }
        Matcher m = RENGLON.matcher(mejor);
        while (m.find()) {
            t.add((long) ((Integer.parseInt(m.group(1)) * 60 + Double.parseDouble(m.group(2))) * 1000));
            l.add(m.group(3).trim());
        }
    }

    /** Renglón que se canta en ese momento; -1 antes del primero. */
    int renglon(long ms) {
        int i = -1;
        while (i + 1 < tiempo.size() && tiempo.get(i + 1) <= ms + 250) i++;
        return i;
    }

    String en(int i) { return i < 0 || i >= texto.size() ? "" : texto.get(i); }
}
