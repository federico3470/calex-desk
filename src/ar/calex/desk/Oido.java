package ar.calex.desk;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Android solo deja ver la música a quien tiene «acceso a notificaciones». En el robot, las notificaciones se muestran solo si las activás. Con la PC conectada, también le pasa
 * las notificaciones nuevas para que se vean y se respondan desde ahí; no guarda ninguna.
 * Además el sistema lo mantiene encendido, así el otro celular puede conectarse aunque la app esté cerrada.
 */
public class Oido extends NotificationListenerService {
    private static volatile Oido vivo;
    /** Lo último que se mandó de cada notificación, para no repetir las que solo se actualizan. */
    private final Map<String, String> mandadas = new ConcurrentHashMap<>();
    private final Map<String, Notification.Action> respuestas = new ConcurrentHashMap<>();
    private final Map<String, Long> respondida = new ConcurrentHashMap<>();

    /**
     * Modo concentración: solo pasan las llamadas y alarmas importantes. Al terminar vuelve como estaba.
     * Lo de antes queda guardado: si Android cierra la app en el medio, se devuelve al volver.
     */
    static void silencio(boolean si, long hasta) {
        Oido o = vivo;
        if (o == null) return;
        android.content.SharedPreferences p = Ajustes.de(o);
        try {
            if (si) {
                int antes = o.getCurrentInterruptionFilter();
                if (p.getInt("focoAntes", -1) < 0) p.edit().putInt("focoAntes", antes > 0 ? antes : INTERRUPTION_FILTER_ALL).apply();
                p.edit().putLong("focoHasta", hasta).apply();
                o.requestInterruptionFilter(INTERRUPTION_FILTER_PRIORITY);
            } else devolver(o);
        } catch (RuntimeException e) {
            // el sistema no lo dejó: el temporizador igual se ve
        }
    }

    private static void devolver(Oido o) {
        android.content.SharedPreferences p = Ajustes.de(o);
        int antes = p.getInt("focoAntes", -1);
        if (antes < 0) return;
        try { o.requestInterruptionFilter(antes); } catch (RuntimeException e) { /* el sistema no lo dejó */ }
        p.edit().remove("focoAntes").remove("focoHasta").apply();
    }

    @Override public void onListenerConnected() {
        vivo = this;
        if (Ajustes.de(this).getLong("focoHasta", 0) < System.currentTimeMillis()) devolver(this); // terminó mientras la app estaba cerrada
        Central.de(this).despertar();
    }
    @Override public void onListenerDisconnected() { if (vivo == this) vivo = null; }

    @Override public void onNotificationPosted(StatusBarNotification s) {
        Avisos.llego(this, s); // en el robot, si lo activaste
        Central central = Central.de(this);
        if (!central.conPc() || !Ajustes.de(this).getBoolean("avisosPc", true)) return;
        Notification n = s.getNotification();
        if (s.getPackageName().equals(getPackageName()) || s.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if (Notification.CATEGORY_TRANSPORT.equals(n.category) || Notification.CATEGORY_PROGRESS.equals(n.category) || Notification.CATEGORY_SERVICE.equals(n.category)) return;
        Bundle x = n.extras;
        CharSequence titulo = x.getCharSequence(Notification.EXTRA_TITLE), texto = x.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (texto == null || texto.length() == 0) texto = x.getCharSequence(Notification.EXTRA_TEXT);
        String t = titulo == null ? "" : titulo.toString().trim(), d = texto == null ? "" : texto.toString().trim();
        if (t.isEmpty() && d.isEmpty()) return;
        if ((t + "\n" + d).equals(mandadas.get(s.getKey()))) return;
        Long r0 = respondida.get(s.getKey());
        if (r0 != null && System.currentTimeMillis() - r0 < 4000) { mandadas.put(s.getKey(), t + "\n" + d); return; }
        mandadas.put(s.getKey(), t + "\n" + d);
        Notification.Action r = respuesta(n);
        if (r != null) respuestas.put(s.getKey(), r); else respuestas.remove(s.getKey());
        try {
            central.aPc(new JSONObject().put("t", "aviso").put("k", s.getKey()).put("app", app(s.getPackageName())).put("titulo", corto(t, 200)).put("texto", corto(d, 1500))
                .put("r", r != null).put("cuando", s.getPostTime()).toString());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override public void onNotificationRemoved(StatusBarNotification s) {
        respuestas.remove(s.getKey());
        respondida.remove(s.getKey());
        if (mandadas.remove(s.getKey()) == null) return;
        try { Central.de(this).aPc(new JSONObject().put("t", "avisoFuera").put("k", s.getKey()).toString()); } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private static String corto(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "…"; }

    private String app(String paquete) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(paquete, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return paquete;
        }
    }

    /** El botón «Responder» de la notificación, si tiene uno que acepta texto libre. */
    private static Notification.Action respuesta(Notification n) {
        if (n.actions == null) return null;
        Notification.Action otra = null;
        for (Notification.Action a : n.actions) {
            RemoteInput[] r = a.getRemoteInputs();
            if (r == null) continue;
            for (RemoteInput i : r) if (i.getAllowFreeFormInput()) {
                if (a.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY) return a;
                if (otra == null) otra = a;
            }
        }
        return otra;
    }

    /** Lo que escribiste en la PC. Devuelve null si salió bien o el motivo si no. */
    static String responder(String clave, String texto) {
        Oido o = vivo;
        if (o == null) return "Falta el acceso a notificaciones en el celular";
        Notification.Action a = o.respuestas.get(clave);
        if (a == null) return "Esa notificación ya no se puede responder";
        Intent i = new Intent();
        Bundle b = new Bundle();
        for (RemoteInput r : a.getRemoteInputs()) b.putCharSequence(r.getResultKey(), texto);
        RemoteInput.addResultsToIntent(a.getRemoteInputs(), i, b);
        try {
            a.actionIntent.send(o, 0, i);
        } catch (PendingIntent.CanceledException e) {
            return "La app ya no acepta respuestas a ese mensaje";
        }
        o.respondida.put(clave, System.currentTimeMillis()); // la app suele actualizarla con tu respuesta: que no vuelva a saltar en la PC
        return null;
    }

    static void descartar(String clave) {
        Oido o = vivo;
        if (o == null) return;
        try { o.cancelNotification(clave); } catch (SecurityException e) { /* el sistema no la deja quitar */ }
    }
}
