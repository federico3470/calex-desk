package ar.calex.desk;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.Display;

/** En qué celular está la app y con cuál habla. Así el mismo APK se adapta a cualquiera. */
final class Equipo {
    static String nombre(Context c) {
        if (!Version.EQUIPO.isEmpty()) return Version.EQUIPO;
        String n = Settings.Global.getString(c.getContentResolver(), Settings.Global.DEVICE_NAME);
        return n == null || n.trim().isEmpty() ? Build.MODEL : n.trim();
    }

    /** El otro celular, para usar en una frase: «Enviar al …». */
    static String otro(Context c) {
        if (!Version.OTRO.isEmpty()) return Version.OTRO;
        String n = Ajustes.de(c).getString("btNombre", "");
        return n.isEmpty() ? "otro celular" : n;
    }

    static String otroTitulo(Context c) {
        String n = otro(c);
        return n.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + n.substring(1);
    }

    /** La frecuencia más alta de esta pantalla. */
    static int hz(Activity a) {
        if (Version.HZ > 0) return Version.HZ;
        float m = 60;
        Display d = a.getDisplay();
        if (d != null) for (Display.Mode x : d.getSupportedModes()) m = Math.max(m, x.getRefreshRate());
        return Math.round(m);
    }
}
