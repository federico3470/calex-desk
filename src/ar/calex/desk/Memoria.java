package ar.calex.desk;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Lo que Calex recuerda de vos. Se guarda en el celular (y se copia al otro por Bluetooth), nunca en un servidor aparte:
 * viaja con cada mensaje como un documento, igual que un archivo adjunto.
 * «Calex, acordate que…» guarda y «Calex, olvidate de…» borra.
 */
final class Memoria {
    static final int GUARDAR = 1, OLVIDAR = 2;
    static final String TODO = "\u0000todo";

    static final class Pedido {
        final int que;
        final String texto;
        Pedido(int que, String texto) { this.que = que; this.texto = texto; }
    }

    static final class Dato {
        final String id, texto;
        final long cuando;
        Dato(String id, String texto, long cuando) { this.id = id; this.texto = texto; this.cuando = cuando; }
    }

    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL;
    private static final Pattern NOMBRE = Pattern.compile("^(?:(?:hey|ey|oye|che|hola)[\\s,]+)?cal[ée]x[\\s,.:!¡]*", F);
    private static final Pattern FRASE_RECORDAR = Pattern.compile("^(?:por favor[\\s,]+)?(?:acord[aá]te|acu[eé]rdate|record[aá]|recuerda|no te olvides|no olvides|anot[aá](?=\\s+que)|guard[aá] en (?:tu|la) memoria)"
        + "(?:\\s+(?:de\\s+)?esto)?(?:\\s+(?:de que|que|de))?[\\s,:]+(.+)$", F);
    private static final Pattern FRASE_OLVIDAR = Pattern.compile("^(?:por favor[\\s,]+)?(?:olvid[aá]te|olv[ií]date|olvid[aá]|borr[aá] de (?:tu|la) memoria)"
        + "(?:\\s+(?:de que|de lo de|de lo que|del|de|lo de|lo que|que))?[\\s,:]+(.+)$", F);
    private static final Pattern TODO_FRASE = Pattern.compile("^(?:todo|todo lo que (?:sabes|sab[eé]s|recordas|record[aá]s|te dije|guardaste))$");
    private static final String[] VACIAS = { "que", "de", "del", "el", "la", "los", "las", "lo", "un", "una", "mi", "mis", "y", "en", "es", "con", "por", "para", "a", "al" };

    private Memoria() { }

    /** Si la frase pide recordar u olvidar algo; null si es una charla común. */
    static Pedido leer(String frase) {
        if (frase == null) return null;
        String s = NOMBRE.matcher(frase.trim()).replaceFirst("").trim();
        Matcher m = FRASE_RECORDAR.matcher(s);
        if (m.find()) {
            String t = pulir(m.group(1));
            return t.length() < 3 ? null : new Pedido(GUARDAR, Character.toUpperCase(t.charAt(0)) + t.substring(1));
        }
        m = FRASE_OLVIDAR.matcher(s);
        if (m.find()) {
            String t = pulir(m.group(1));
            if (TODO_FRASE.matcher(normal(t)).matches()) return new Pedido(OLVIDAR, TODO);
            return t.length() < 2 ? null : new Pedido(OLVIDAR, t);
        }
        return null;
    }

    private static String pulir(String t) {
        t = t.trim().replaceAll("(?i)[\\s,]*por favor$", "").replaceAll("^[«\"“]+|[»\"”.!¡?¿\\s]+$", "").trim();
        return t.length() > 400 ? t.substring(0, 400) : t;
    }

    static String normal(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /** Las posiciones de los datos que coinciden con lo que se pidió olvidar. */
    static List<Integer> coinciden(List<String> textos, String objetivo) {
        List<Integer> r = new ArrayList<>();
        if (TODO.equals(objetivo)) { for (int i = 0; i < textos.size(); i++) r.add(i); return r; }
        List<String> palabras = new ArrayList<>();
        for (String w : normal(objetivo).split(" ")) if (!w.isEmpty() && java.util.Arrays.binarySearch(ordenadas(), w) < 0) palabras.add(w);
        if (palabras.isEmpty()) return r;
        for (int i = 0; i < textos.size(); i++) {
            String t = " " + normal(textos.get(i)) + " ";
            boolean todas = true;
            for (String w : palabras) if (!t.contains(" " + w + " ") && !(w.length() >= 4 && t.contains(" " + w))) { todas = false; break; }
            if (todas) r.add(i);
        }
        return r;
    }

    private static String[] orden;
    private static synchronized String[] ordenadas() {
        if (orden == null) { orden = VACIAS.clone(); java.util.Arrays.sort(orden); }
        return orden;
    }

    // ---------- guardado ----------

    private static SharedPreferences pref(Context c) { return Ajustes.de(c); }

    private static JSONObject estado(Context c) {
        try { return new JSONObject(pref(c).getString("memoria", "{}")); } catch (JSONException e) { return new JSONObject(); }
    }

    static synchronized List<Dato> datos(Context c) {
        List<Dato> l = new ArrayList<>();
        JSONArray a = estado(c).optJSONArray("l");
        if (a != null) for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) l.add(new Dato(o.optString("id"), o.optString("t"), o.optLong("c")));
        }
        return l;
    }

    private static void escribir(Context c, List<Dato> l, JSONArray borrados) {
        try {
            JSONArray a = new JSONArray();
            for (Dato d : l) a.put(new JSONObject().put("id", d.id).put("t", d.texto).put("c", d.cuando));
            pref(c).edit().putString("memoria", new JSONObject().put("l", a).put("b", borrados).toString()).apply();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JSONArray borrados(Context c) {
        JSONArray b = estado(c).optJSONArray("b");
        return b == null ? new JSONArray() : b;
    }

    static synchronized void agregar(Context c, String texto) {
        List<Dato> l = datos(c);
        for (Dato d : l) if (normal(d.texto).equals(normal(texto))) return;
        l.add(new Dato(Long.toString(System.currentTimeMillis(), 36) + Integer.toString(new java.util.Random().nextInt(1 << 20), 36), texto, System.currentTimeMillis()));
        while (l.size() > 200) l.remove(0);
        escribir(c, l, borrados(c));
        Central.de(c).mandarMemoria();
    }

    /** Devuelve cuántos datos borró. */
    static synchronized int olvidar(Context c, String objetivo) {
        List<Dato> l = datos(c);
        List<String> textos = new ArrayList<>();
        for (Dato d : l) textos.add(d.texto);
        List<Integer> fuera = coinciden(textos, objetivo);
        if (fuera.isEmpty()) return 0;
        JSONArray b = borrados(c);
        for (int i = fuera.size() - 1; i >= 0; i--) b.put(l.remove((int) fuera.get(i)).id);
        while (b.length() > 500) b.remove(0);
        escribir(c, l, b);
        Central.de(c).mandarMemoria();
        return fuera.size();
    }

    static synchronized void quitar(Context c, String id) {
        List<Dato> l = datos(c);
        JSONArray b = borrados(c);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id.equals(id)) { l.remove(i); b.put(id); }
        escribir(c, l, b);
        Central.de(c).mandarMemoria();
    }

    /** Lo que se le manda al otro celular. */
    static synchronized JSONObject paraMandar(Context c) { return estado(c); }

    /** Junta lo de los dos celulares: queda todo lo que ninguno de los dos borró. Devuelve true si cambió algo. */
    static synchronized boolean unir(Context c, JSONObject otro) {
        List<Dato> l = datos(c);
        JSONArray b = borrados(c), b2 = otro.optJSONArray("b"), l2 = otro.optJSONArray("l");
        java.util.Set<String> fuera = new java.util.HashSet<>(), ids = new java.util.HashSet<>();
        for (int i = 0; i < b.length(); i++) fuera.add(b.optString(i));
        boolean cambio = false;
        if (b2 != null) for (int i = 0; i < b2.length(); i++) if (fuera.add(b2.optString(i))) { b.put(b2.optString(i)); cambio = true; }
        for (int i = l.size() - 1; i >= 0; i--) if (fuera.contains(l.get(i).id)) { l.remove(i); cambio = true; }
        for (Dato d : l) ids.add(d.id);
        if (l2 != null) for (int i = 0; i < l2.length(); i++) {
            JSONObject o = l2.optJSONObject(i);
            if (o == null || fuera.contains(o.optString("id")) || ids.contains(o.optString("id"))) continue;
            l.add(new Dato(o.optString("id"), o.optString("t"), o.optLong("c")));
            ids.add(o.optString("id"));
            cambio = true;
        }
        if (!cambio) return false;
        java.util.Collections.sort(l, (x, y) -> Long.compare(x.cuando, y.cuando));
        while (l.size() > 200) l.remove(0);
        while (b.length() > 500) b.remove(0);
        escribir(c, l, b);
        return true;
    }

    // ---------- lo que viaja con cada mensaje ----------

    /**
     * Atiende el pedido de recordar u olvidar (si lo hay) y arma el documento que acompaña al mensaje.
     * Devuelve los documentos que ya había más el de la memoria.
     */
    static JSONArray docs(Context c, String mensaje, JSONArray antes) {
        StringBuilder nota = new StringBuilder();
        Pedido p = leer(mensaje);
        if (p != null && p.que == GUARDAR) {
            agregar(c, p.texto);
            nota.append("La persona te acaba de pedir que recuerdes esto y Calex Desk ya lo guardó: «").append(p.texto).append("». Confirmalo en una frase corta.\n\n");
        } else if (p != null) {
            int n = olvidar(c, p.texto);
            nota.append(n > 0 ? "La persona te pidió olvidar algo y Calex Desk ya borró " + (n == 1 ? "un dato" : n + " datos") + ". Confirmalo en una frase corta.\n\n"
                : "La persona te pidió olvidar «" + p.texto + "», pero no había nada parecido guardado. Decíselo en una frase corta.\n\n");
        }
        List<Dato> l = datos(c);
        JSONArray r = antes == null ? new JSONArray() : antes;
        if (l.isEmpty() && nota.length() == 0) return r;
        StringBuilder t = new StringBuilder(nota);
        if (l.isEmpty()) t.append("No tenés nada guardado sobre la persona.");
        else {
            t.append("Cosas que la persona te pidió que recuerdes (las guarda en su celular). Usalas cuando vengan al caso, sin repetirlas porque sí:\n");
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            for (Dato d : l) t.append("- ").append(f.format(new java.util.Date(d.cuando))).append(": ").append(d.texto).append('\n');
            t.append("Si te pregunta qué recordás, contáselo. Para guardar algo nuevo tiene que decir «acordate que…», y para borrar, «olvidate de…».");
        }
        try { r.put(new JSONObject().put("name", "Memoria de Calex").put("text", t.toString())); } catch (JSONException e) { throw new IllegalStateException(e); }
        return r;
    }
}
