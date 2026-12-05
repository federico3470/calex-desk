package ar.calex.desk;

/**
 * Lo que el robot entiende por voz. El reconocedor solo conoce palabras del diccionario, así que «Calex» y los
 * imperativos se escriben con sílabas que suenan igual: «cal ex», «son roja té».
 */
final class Ordenes {
    static final int NADA = -1, LLAMADO = -2, PC = 100;
    private static final String[] SALUDOS = { "hey", "ey", "ei", "oye", "hola", "che" }, NOMBRES = { "cal ex", "cal es" };
    private static final Object[][] GESTOS = {
        { Cara.SONROJO, "son roja té", "son rojo te", "sonrojado", "pone te rojo", "pone te colorado", "da te vergüenza" },
        { Cara.RISA, "reí te", "re í te", "ríe te", "ríete", "sonríe", "son ríe", "pone te feliz", "pone te contento" },
        { Cara.GUINO, "guiña un ojo", "guiña me un ojo", "guiño" },
        { Cara.ENOJO, "enoja te", "en oja te", "pone te enojado", "enojado" },
        { Cara.DORMITA, "dormí te", "duerme te", "duérmete", "dormir", "duerme" },
        { Cara.SORPRESA, "despierta te", "despierta", "sorprende te", "sorpréndete", "sorpresa" },
        { Cara.FIESTA, "festeja", "festejar", "festejo", "baila", "bailar", "salta" },
        { Cara.SALUDO, "saluda", "saludar" },
        { Cara.ESTORNUDO, "estornuda", "estornudar" },
        { Cara.BOSTEZO, "bostezar", "bostezo" },
        { Cara.SILBAR, "silba", "silbar" },
        { Cara.TRISTE, "llora", "llorar", "pone te triste", "triste" },
        { Cara.AMOR, "enamora te", "enamórate", "corazones", "te quiero", "te amo", "beso" },
        { Cara.MAREO, "marea te", "mareado" },
        { Cara.NO, "decí que no", "di que no" },
        { Cara.SI, "decí que sí", "di que sí" },
        { Cara.MOSCA, "mosca" },
        { Cara.CURIOSO, "piensa", "pensar", "curioso" },
    };

    /** Lo que se le pide a la PC. El primer dato es la orden que entiende Pedidos, en Actividad.cs. */
    private static final String[][] PEDIDOS = {
        { "bloquear", "bloquea", "bloquea la pc", "bloquea la compu", "bloquea la computadora", "bloquear" },
        { "subir", "sube el volumen", "subí el volumen", "subir el volumen", "sube volumen" },
        { "bajar", "baja el volumen", "bajá el volumen", "bajar el volumen", "baja volumen" },
        { "silencio", "silencio", "silencia" },
        { "youtube", "abre youtube", "abrí youtube", "abrir youtube" },
        { "spotify", "abre spotify", "abrí spotify", "abrir spotify" },
        { "captura", "saca una captura", "saca captura", "sacar captura", "captura" },
    };

    /** La orden para la PC, o null si lo que se entendió era para el robot. */
    static String paraPc(int que) { return que >= PC ? PEDIDOS[que - PC][0] : null; }

    /** Las frases que espera el reconocedor. «cuál es» está para que no se confunda con el nombre. */
    static String gramatica() {
        StringBuilder b = new StringBuilder("[\"[unk]\",\"cuál es\",\"cual es\"");
        for (String n : NOMBRES) {
            for (String s : SALUDOS) b.append(",\"").append(s).append(' ').append(n).append('"');
            for (String[] g : PEDIDOS) for (int i = 1; i < g.length; i++) b.append(",\"").append(n).append(' ').append(g[i]).append('"');
            for (Object[] g : GESTOS) for (int i = 1; i < g.length; i++) b.append(",\"").append(n).append(' ').append(g[i]).append('"');
        }
        return b.append(']').toString();
    }

    /** Un gesto de la cara, un pedido para la PC (desde PC en adelante), LLAMADO si dijeron «Hey Calex», o NADA. */
    static int leer(String dicho) {
        String t = " " + dicho.replace("[unk]", "·").replaceAll("\\s+", " ").trim() + " ";
        int donde = -1, largo = 0;
        for (String n : NOMBRES) {
            int i = t.lastIndexOf(" " + n + " ");
            if (i > donde) { donde = i; largo = n.length() + 1; }
        }
        if (donde < 0) return NADA;
        String sigue = t.substring(donde + largo + 1);
        for (Object[] g : GESTOS) for (int i = 1; i < g.length; i++) if (sigue.startsWith(g[i] + " ")) return (Integer) g[0];
        for (int k = 0; k < PEDIDOS.length; k++) for (int i = 1; i < PEDIDOS[k].length; i++) if (sigue.startsWith(PEDIDOS[k][i] + " ")) return PC + k;
        String antes = t.substring(0, donde);
        for (String s : SALUDOS) if (antes.endsWith(" " + s)) return LLAMADO;
        return NADA;
    }
}
