package ar.calex.desk;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract.Instances;
import java.io.IOException;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Lo que el robot sabe del día: el clima de tu ciudad (Open-Meteo) y lo próximo de tu agenda, que no sale del celular. */
final class Clima {
    interface Vista {
        void dia(String icono, String clima, String agenda);
        void avisar(String texto, int gesto);
    }

    private final Context c;
    private final SharedPreferences pref;
    private final Vista vista;
    private final Handler hilo = new Handler(Looper.getMainLooper());
    private final ExecutorService fondo = Executors.newSingleThreadExecutor();
    private final Runnable vuelta = this::revisar;
    private String icono = "", clima = "", agenda = "", avisado = "", lluviaAvisada = "";
    private long bajado;

    Clima(Context c, Vista v) {
        this.c = c;
        pref = Ajustes.de(c);
        vista = v;
    }

    boolean conAgenda() { return pref.getBoolean("agenda", false) && c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED; }

    void empezar() {
        hilo.removeCallbacks(vuelta);
        revisar();
    }

    void parar() { hilo.removeCallbacks(vuelta); }

    String icono() { return icono; }
    String clima() { return clima; }

    /** Lo que hay que saber al empezar el día. */
    String resumen() {
        String s = clima.isEmpty() ? "Buen día" : "Buen día · " + clima.replace("  ", " · ");
        if (!agenda.isEmpty()) return s + "\nEn tu agenda: " + agenda.replace("  ", " ");
        if (conAgenda()) return s + "\nNo tenés nada en la agenda por ahora";
        return pref.getString("ciudad", "").isEmpty() ? s + "\nElegí tu ciudad en Ajustes y te cuento el clima" : s;
    }

    void olvidar() { bajado = 0; empezar(); }

    private void revisar() {
        hilo.postDelayed(vuelta, 60000);
        boolean toca = System.currentTimeMillis() - bajado > 1800000;
        if (toca) bajado = System.currentTimeMillis();
        fondo.execute(() -> {
            String proximo = "", pronto = "", lluvia = "";
            if (conAgenda()) {
                long ya = System.currentTimeMillis();
                Uri.Builder u = Instances.CONTENT_URI.buildUpon();
                ContentUris.appendId(u, ya);
                ContentUris.appendId(u, ya + 12 * 3600000L);
                try (Cursor q = c.getContentResolver().query(u.build(), new String[] { Instances.TITLE, Instances.BEGIN }, Instances.ALL_DAY + "=0 AND " + Instances.BEGIN + ">" + (ya - 300000), null, Instances.BEGIN)) {
                    if (q != null && q.moveToFirst()) {
                        String t = q.getString(0) == null || q.getString(0).isEmpty() ? "Algo en tu agenda" : q.getString(0);
                        proximo = new SimpleDateFormat("H:mm", Locale.ROOT).format(new Date(q.getLong(1))) + "  " + (t.length() > 30 ? t.substring(0, 29) + "…" : t);
                        long min = Math.round((q.getLong(1) - ya) / 60000.0);
                        if (min > 0 && min <= 10) pronto = t + " en " + min + (min == 1 ? " minuto" : " minutos");
                    }
                } catch (RuntimeException e) {
                    proximo = ""; // sin calendario en este celular
                }
            }
            if (pref.getString("ciudad", "").isEmpty()) { icono = clima = ""; }
            else if (toca) {
                try { lluvia = bajar(); } catch (IOException | JSONException e) { bajado = System.currentTimeMillis() - 1500000; } // sin internet: prueba en 5 minutos
            }
            agenda = proximo;
            String i = icono, k = clima, a = proximo, p = pronto, ll = lluvia;
            hilo.post(() -> {
                vista.dia(i, k, a);
                if (!p.isEmpty() && !a.equals(avisado)) { avisado = a; vista.avisar(p, Cara.SORPRESA); }
                else if (!ll.isEmpty() && !ll.equals(lluviaAvisada)) { lluviaAvisada = ll; vista.avisar(ll, Cara.TRISTE); }
            });
        });
    }

    /** Devuelve el aviso de lluvia, o vacío. */
    private String bajar() throws IOException, JSONException {
        JSONObject j = new JSONObject(Red.leer("https://api.open-meteo.com/v1/forecast?latitude=" + pref.getString("lat", "") + "&longitude=" + pref.getString("lon", "")
            + "&current=temperature_2m,weather_code,is_day&hourly=precipitation_probability&forecast_hours=4&timezone=auto"));
        JSONObject a = j.getJSONObject("current");
        int w = a.getInt("weather_code");
        boolean llueve = w >= 51 && w != 71 && w != 73 && w != 75 && w != 77 && w != 85 && w != 86;
        icono = w >= 95 ? Icono.TORMENTA : llueve ? Icono.LLUVIA : w >= 71 ? Icono.NIEVE : w >= 2 ? Icono.NUBE : a.optInt("is_day", 1) == 1 ? Icono.SOL : Icono.LUNA;
        clima = Math.round(a.getDouble("temperature_2m")) + "°";
        if (llueve) return "";
        JSONObject h = j.getJSONObject("hourly");
        JSONArray p = h.getJSONArray("precipitation_probability"), t = h.getJSONArray("time");
        for (int i = 1; i < p.length(); i++) if (p.optInt(i) >= 60) {
            String hora = t.getString(i).substring(11, 13).replaceFirst("^0", "");
            clima += "  Lluvia a las " + hora;
            return "Parece que llueve a las " + hora;
        }
        return "";
    }

    private void guardar(String nombre, double lat, double lon) {
        pref.edit().putString("ciudad", nombre).putString("lat", String.format(Locale.ROOT, "%.2f", lat)).putString("lon", String.format(Locale.ROOT, "%.2f", lon)).apply();
    }

    /** Guarda la ciudad. El resultado es su nombre completo, o null si no se encontró. */
    void ciudad(String nombre, Calex.Listo<String> l) {
        fondo.execute(() -> {
            String r = null, e = null;
            try {
                JSONArray a = new JSONObject(Red.leer("https://geocoding-api.open-meteo.com/v1/search?count=10&language=es&name=" + URLEncoder.encode(nombre, "UTF-8"))).optJSONArray("results");
                JSONObject j = a == null ? null : a.getJSONObject(0);
                // entre ciudades con el mismo nombre, primero la de tu país
                for (int i = a == null ? -1 : a.length() - 1; i >= 0; i--) if (Locale.getDefault().getCountry().equals(a.getJSONObject(i).optString("country_code"))) j = a.getJSONObject(i);
                if (j != null) {
                    r = j.getString("name") + ", " + j.optString("admin1", j.optString("country"));
                    guardar(j.getString("name"), j.getDouble("latitude"), j.getDouble("longitude"));
                }
            } catch (IOException | JSONException x) {
                e = x instanceof JSONException ? "El servicio del clima respondió algo raro. Probá de nuevo." : Red.porque(x, "El servicio del clima");
            }
            if (r == null) { // respaldo: el buscador de lugares del propio celular
                try {
                    List<Address> l2 = new Geocoder(c, new Locale("es", "AR")).getFromLocationName(nombre, 1);
                    if (l2 != null && !l2.isEmpty()) {
                        Address d = l2.get(0);
                        r = d.getLocality() != null ? d.getLocality() : nombre;
                        guardar(r, d.getLatitude(), d.getLongitude());
                        e = null;
                    } else if (e == null) e = "No encontré «" + nombre + "». Probá con otra ciudad cercana.";
                } catch (IOException | RuntimeException x) {
                    if (e == null) e = "No encontré «" + nombre + "». Probá con otra ciudad cercana.";
                }
            }
            String v = r, m = e;
            hilo.post(() -> { l.a(v, m); if (v != null) olvidar(); });
        });
    }
}
