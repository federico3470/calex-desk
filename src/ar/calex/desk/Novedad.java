package ar.calex.desk;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Busca la última versión publicada y la instala. Android pide tu confirmación y solo acepta la actualización
 * si tiene la misma firma. También recibe el aviso del sistema para mostrar esa confirmación.
 */
public class Novedad extends BroadcastReceiver {
    private static final String REPO = "federico3470/calex-desk";
    private static boolean ocupado;

    static void buscar(Principal p) {
        if (ocupado) return;
        ocupado = true;
        p.avisar("Buscando actualizaciones…");
        new Thread(() -> {
            String dice, url = null, version = "", notas = "";
            try {
                // el enlace «latest» manda a la última versión y, a diferencia de la API de GitHub, no tiene cupo por conexión
                String l = Red.destino("https://github.com/" + REPO + "/releases/latest");
                int i = l.indexOf("/tag/v");
                version = i < 0 ? "" : l.substring(i + 6).replaceAll("[^0-9.]", "");
                dice = version.isEmpty() ? "Todavía no hay actualizaciones publicadas" : "Ya tenés la última versión (" + Version.NUMERO + ")";
                if (mayor(version, Version.NUMERO)) {
                    url = "https://github.com/" + REPO + "/releases/download/v" + version + "/CalexDesk.apk";
                    try { notas = new JSONObject(Red.leer("https://api.github.com/repos/" + REPO + "/releases/tags/v" + version)).optString("body").replaceAll("\\*\\*|`", "").trim(); }
                    catch (IOException | JSONException e) { notas = ""; } // sin el detalle de novedades se actualiza igual
                }
            } catch (IOException e) {
                dice = Red.porque(e, "GitHub");
            }
            String d = dice, u = url, v = version, n = notas.length() > 400 ? notas.substring(0, 400) + "…" : notas;
            p.runOnUiThread(() -> {
                ocupado = false;
                if (u == null) p.avisar(d);
                else new Hoja(p, "Calex Desk " + v, n.isEmpty() ? "Hay una versión nueva." : n).opcion(Icono.SUBE, "Descargar e instalar", () -> instalar(p, u)).mostrar();
            });
        }).start();
    }

    private static long revisada;
    /** La versión más nueva, si esta quedó vieja. Mientras no se actualiza, la app no se puede usar. */
    static volatile String obligada;

    /** Al abrir la app: si hay una versión más nueva, la pide sí o sí. Sin internet no bloquea. */
    static void obligar(Principal p) {
        if (obligada != null) { p.runOnUiThread(() -> p.bloquearPorVersion(obligada)); return; }
        if (System.currentTimeMillis() - revisada < 30 * 60 * 1000L) return;
        revisada = System.currentTimeMillis();
        new Thread(() -> {
            try {
                String l = Red.destino("https://github.com/" + REPO + "/releases/latest");
                int i = l.indexOf("/tag/v");
                String v = i < 0 ? "" : l.substring(i + 6).replaceAll("[^0-9.]", "");
                if (!v.isEmpty() && mayor(v, Version.NUMERO)) {
                    obligada = v;
                    p.runOnUiThread(() -> p.bloquearPorVersion(v));
                }
            } catch (IOException | RuntimeException e) {
                revisada = 0; // se vuelve a fijar la próxima vez que se abra
            }
        }).start();
    }

    static void instalarObligada(Principal p) {
        String v = obligada;
        if (v != null) instalar(p, "https://github.com/" + REPO + "/releases/download/v" + v + "/CalexDesk.apk");
    }

    static boolean mayor(String a, String b) {
        String[] x = a.split("\\D+"), y = b.split("\\D+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int m = i < x.length && !x[i].isEmpty() ? Integer.parseInt(x[i]) : 0, n = i < y.length && !y[i].isEmpty() ? Integer.parseInt(y[i]) : 0;
            if (m != n) return m > n;
        }
        return false;
    }

    private static void instalar(Principal p, String url) {
        if (!p.getPackageManager().canRequestPackageInstalls()) {
            p.abrir(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + p.getPackageName())));
            p.avisar("Permití instalar y volvé a buscar la actualización");
            return;
        }
        ocupado = true;
        p.avisar("Descargando…");
        new Thread(() -> {
            String r = "Confirmá la instalación";
            try {
                PackageInstaller i = p.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams q = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                q.setAppPackageName(p.getPackageName());
                int id = i.createSession(q);
                try (PackageInstaller.Session s = i.openSession(id)) {
                    try (InputStream in = Red.abrir(url).getInputStream(); OutputStream out = s.openWrite("desk.apk", 0, -1)) {
                        copiar(in, out, 100_000_000);
                        s.fsync(out);
                    }
                    int f = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(p, id, new Intent(p, Novedad.class), f).getIntentSender());
                }
            } catch (IOException | RuntimeException e) {
                r = Red.porque(e, "GitHub");
            }
            String d = r;
            p.runOnUiThread(() -> { ocupado = false; p.avisar(d); });
        }).start();
    }

    private static void copiar(InputStream in, OutputStream out, long tope) throws IOException {
        byte[] b = new byte[65536];
        long t = 0;
        for (int n; (n = in.read(b)) > 0; ) {
            t += n;
            if (t > tope) throw new IOException("demasiado grande");
            out.write(b, 0, n);
        }
    }

    @Override public void onReceive(Context c, Intent i) {
        if (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE) != PackageInstaller.STATUS_PENDING_USER_ACTION) return;
        Intent confirmar = i.getParcelableExtra(Intent.EXTRA_INTENT);
        if (confirmar != null) c.startActivity(confirmar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
