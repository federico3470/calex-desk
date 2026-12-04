package ar.calex.desk;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;

/** Pedidos simples a internet, con un motivo claro cuando fallan. */
final class Red {
    static final class Codigo extends IOException {
        final int n;
        Codigo(int n) { super("HTTP " + n); this.n = n; }
    }

    static HttpURLConnection abrir(String u) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "CalexDesk");
        return c;
    }

    static String leer(String u) throws IOException {
        HttpURLConnection c = abrir(u);
        if (c.getResponseCode() >= 400) throw new Codigo(c.getResponseCode());
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0 && o.size() < 3_000_000; ) o.write(b, 0, n);
        }
        return o.toString("UTF-8");
    }

    /** Adónde manda un enlace, sin seguirlo. Vacío si no manda a ningún lado. */
    static String destino(String u) throws IOException {
        HttpURLConnection c = abrir(u);
        c.setInstanceFollowRedirects(false);
        c.setRequestMethod("HEAD");
        int n = c.getResponseCode();
        if (n >= 400) throw new Codigo(n);
        String l = c.getHeaderField("Location");
        c.disconnect();
        return l == null ? "" : l;
    }

    static String porque(Exception e, String quien) {
        if (e instanceof UnknownHostException) return "Calex Desk no logra salir a internet. Revisá en los datos de la app si tiene permiso para usar la red, y si hay una VPN o un bloqueador.";
        if (e instanceof SocketTimeoutException) return quien + " tardó demasiado en responder. Probá de nuevo.";
        if (e instanceof Codigo) return quien + " no aceptó la consulta (código " + ((Codigo) e).n + "). Probá en un rato.";
        return "Se cortó la conexión con " + quien + " (" + e.getClass().getSimpleName() + "). Probá de nuevo.";
    }
}
