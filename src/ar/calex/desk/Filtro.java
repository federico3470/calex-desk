package ar.calex.desk;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Qué archivos buscar. Lo arma Calex a partir de una frase, y se aplica en el celular. */
final class Filtro {
    static final List<String> TIPOS = Arrays.asList("imagen", "video", "audio", "documento", "comprimido", "apk", "carpeta");

    String[] palabras = {}, ext = {};
    String tipo = "", orden = "recientes";
    long desde, hasta = Long.MAX_VALUE, min, max = Long.MAX_VALUE;

    static Filtro porNombre(String q) {
        Filtro f = new Filtro();
        f.palabras = plano(q).trim().split("\\s+");
        return f;
    }

    /** Lee el JSON simple que devuelve Calex; lo que no entiende lo ignora. Null si no hay nada útil. */
    static Filtro deCalex(String r) {
        int a = r.indexOf('{'), b = r.lastIndexOf('}');
        if (a < 0 || b <= a) return null;
        String j = r.substring(a, b + 1);
        Filtro f = new Filtro();
        f.palabras = lista(j, "palabras");
        f.ext = lista(j, "ext");
        for (int i = 0; i < f.ext.length; i++) f.ext[i] = f.ext[i].replace(".", "");
        String t = valor(j, "tipo"), o = valor(j, "orden");
        if (TIPOS.contains(t)) f.tipo = t;
        boolean ordena = o.matches("recientes|antiguos|grandes|nombre");
        if (ordena) f.orden = o;
        long d = dia(valor(j, "desde")), h = dia(valor(j, "hasta"));
        if (d > 0) f.desde = d;
        if (h > 0) f.hasta = h + 86400000L - 1;
        double mi = numero(valor(j, "min_mb")), ma = numero(valor(j, "max_mb"));
        if (mi > 0) f.min = (long) (mi * 1048576);
        if (ma > 0) f.max = (long) (ma * 1048576);
        boolean algo = ordena || f.palabras.length + f.ext.length > 0 || !f.tipo.isEmpty() || d > 0 || h > 0 || mi > 0 || ma > 0;
        return algo ? f : null;
    }

    boolean pasa(String nombre, boolean carpeta, long tamano, long fecha) {
        if (carpeta && !tipo.equals("carpeta") && (min > 0 || max < Long.MAX_VALUE || desde > 0 || hasta < Long.MAX_VALUE || ext.length > 0 || orden.equals("grandes"))) return false;
        if (!tipo.isEmpty() && !tipo.equals(carpeta ? "carpeta" : tipo(nombre))) return false;
        if (ext.length > 0 && !Arrays.asList(ext).contains(extension(nombre))) return false;
        if (fecha < desde || fecha > hasta || (!carpeta && (tamano < min || tamano > max))) return false;
        String n = plano(nombre);
        for (String p : palabras) if (!n.contains(p)) return false;
        return true;
    }

    static String extension(String n) {
        int p = n.lastIndexOf('.');
        return p <= 0 ? "" : n.substring(p + 1).toLowerCase(Locale.ROOT);
    }

    static String tipo(String n) {
        String e = " " + extension(n) + " ";
        if (e.equals("  ")) return "otro";
        if (" jpg jpeg png webp gif heic heif bmp svg dng ".contains(e)) return "imagen";
        if (" mp4 mkv webm mov avi 3gp m4v ".contains(e)) return "video";
        if (" mp3 flac m4a ogg opus wav aac wma ".contains(e)) return "audio";
        if (" pdf doc docx xls xlsx ppt pptx txt md csv odt ods odp rtf epub html json xml ".contains(e)) return "documento";
        if (" zip rar 7z tar gz xz tgz ".contains(e)) return "comprimido";
        if (" apk apks xapk apkm ".contains(e)) return "apk";
        return "otro";
    }

    static String plano(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private static String valor(String j, String k) {
        Matcher m = Pattern.compile("\"" + k + "\"\\s*:\\s*(?:\"([^\"]*)\"|(-?[0-9.]+))").matcher(j);
        return !m.find() ? "" : plano(m.group(1) != null ? m.group(1) : m.group(2)).trim();
    }

    private static String[] lista(String j, String k) {
        Matcher m = Pattern.compile("\"" + k + "\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(j);
        List<String> l = new ArrayList<>();
        if (m.find()) {
            Matcher p = Pattern.compile("\"([^\"]+)\"").matcher(m.group(1));
            while (p.find()) if (!p.group(1).trim().isEmpty()) l.add(plano(p.group(1)).trim());
        }
        return l.toArray(new String[0]);
    }

    private static double numero(String s) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return 0; }
    }

    private static long dia(String s) {
        try { return java.time.LocalDate.parse(s).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli(); }
        catch (RuntimeException e) { return 0; }
    }
}
