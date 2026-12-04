package ar.calex.desk;

import android.app.Notification;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Notificaciones en el robot. Están apagadas hasta que las activás, y solo mira las apps que elegís. */
final class Avisos {
    private static final List<String> CHARLA = Arrays.asList("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.instagram.android", "com.facebook.orca", "com.discord",
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.google.android.dialer", "com.samsung.android.dialer", "com.samsung.android.incallui", "org.thoughtcrime.securesms");
    private static String ultimo = "";
    private static long cuando;

    static boolean activos(Context c) { return Ajustes.de(c).getBoolean("avisos", false); }

    private static Set<String> elegidas(Context c) {
        SharedPreferences p = Ajustes.de(c);
        return new HashSet<>(p.getStringSet("avisosDe", new HashSet<>(CHARLA)));
    }

    /** Llega del sistema. Devuelve sin hacer nada si no es de una app elegida o no es un mensaje nuevo. */
    static void llego(Context c, StatusBarNotification s) {
        if (!activos(c) || s.getPackageName().equals(c.getPackageName()) || !elegidas(c).contains(s.getPackageName())) return;
        Notification n = s.getNotification();
        boolean llamada = Notification.CATEGORY_CALL.equals(n.category);
        if (!llamada && (s.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0)) return;
        if (Notification.CATEGORY_TRANSPORT.equals(n.category) || Notification.CATEGORY_PROGRESS.equals(n.category) || Notification.CATEGORY_SERVICE.equals(n.category)) return;
        Bundle b = n.extras;
        String quien = String.valueOf(b.getCharSequence(Notification.EXTRA_TITLE, "")).trim(), texto = String.valueOf(b.getCharSequence(Notification.EXTRA_TEXT, "")).trim();
        if (quien.isEmpty()) return;
        String clave = s.getPackageName() + quien + (llamada ? "" : texto);
        long ya = System.currentTimeMillis();
        if (clave.equals(ultimo) && ya - cuando < (llamada ? 60000 : 20000)) return; // la misma, actualizada
        ultimo = clave;
        cuando = ya;
        String app = s.getPackageName();
        try {
            PackageManager pm = c.getPackageManager();
            app = pm.getApplicationLabel(pm.getApplicationInfo(app, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            app = ""; // Android no deja ver el nombre
        }
        boolean conTexto = Ajustes.de(c).getBoolean("avisosTexto", false);
        Central.de(c).avisoNuevo(app, llamada ? "Te llama " + quien : quien, conTexto && !llamada ? (texto.length() > 160 ? texto.substring(0, 159) + "…" : texto) : "");
    }

    /** Elegir de qué apps. Cada toque se guarda al momento. */
    static void elegir(Principal p) {
        PackageManager pm = p.getPackageManager();
        Set<String> si = elegidas(p);
        List<String[]> l = new ArrayList<>();
        Set<String> vistas = new HashSet<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String n = r.activityInfo.packageName;
            if (!n.equals(p.getPackageName()) && vistas.add(n)) l.add(new String[] { n, r.loadLabel(pm).toString() });
        }
        Collections.sort(l, (a, b) -> {
            boolean x = si.contains(a[0]), y = si.contains(b[0]);
            return x != y ? (x ? -1 : 1) : a[1].toLowerCase(Locale.ROOT).compareTo(b[1].toLowerCase(Locale.ROOT));
        });
        LinearLayout todo = new LinearLayout(p);
        todo.setOrientation(LinearLayout.VERTICAL);
        for (String[] a : l) {
            LinearLayout f = new LinearLayout(p);
            f.setGravity(Gravity.CENTER_VERTICAL);
            f.addView(Estilo.unaLinea(Estilo.texto(p, a[1], 17, Estilo.TEXTO, 400)), new LinearLayout.LayoutParams(0, -2, 1));
            ImageView t = Icono.vista(p, Icono.TILDE, Estilo.ACENTO, 22);
            t.setVisibility(si.contains(a[0]) ? FrameLayout.VISIBLE : FrameLayout.INVISIBLE);
            f.addView(t);
            f.setOnClickListener(v -> {
                Estilo.toque(v);
                if (!si.remove(a[0])) si.add(a[0]);
                t.setVisibility(si.contains(a[0]) ? FrameLayout.VISIBLE : FrameLayout.INVISIBLE);
                Ajustes.de(p).edit().putStringSet("avisosDe", new HashSet<>(si)).apply();
            });
            todo.addView(f, new LinearLayout.LayoutParams(-1, p.dp(48)));
        }
        new Hoja(p, "¿De qué apps?", "El robot solo te avisa de las que tengan tilde.").vista(todo).mostrar();
    }
}
