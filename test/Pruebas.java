package ar.calex.desk;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class Pruebas {
    static final class Lado implements Enlace.Oyente {
        final BlockingQueue<String> q = new LinkedBlockingQueue<>();
        final ByteArrayOutputStream llego = new ByteArrayOutputStream();
        boolean lleno;
        public void texto(String s) { q.add("T" + s); }
        public void arte(byte[] b) { q.add("A" + b.length); }
        public Enlace.Destino recibir(String n, long t) throws IOException {
            if (lleno) throw new IOException("sin lugar");
            llego.reset();
            return new Enlace.Destino() {
                public OutputStream salida() { return llego; }
                public void listo() { }
                public void descartar() { llego.reset(); }
            };
        }
        public void avance(String n, boolean s, long h, long t) { }
        public void fin(String n, boolean s, String e) { q.add((s ? "S" : "R") + n + "|" + e); }
        public void cerrado(Enlace e) { q.add("C"); }
        String dame() throws InterruptedException { return q.poll(5, TimeUnit.SECONDS); }
    }

    static void igual(Object a, Object b) { if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(a + " != " + b); }

    public static void main(String[] z) throws Exception {
        try (ServerSocket s = new ServerSocket(0)) {
            Socket x = new Socket("localhost", s.getLocalPort()), y = s.accept();
            Lado a = new Lado(), b = new Lado();
            Enlace ea = new Enlace(x.getInputStream(), x.getOutputStream(), x, true, a), eb = new Enlace(y.getInputStream(), y.getOutputStream(), y, false, b);
            ea.empezar();
            eb.empezar();
            ea.texto("canción ñ 🎵");
            igual(b.dame(), "Tcanción ñ 🎵");
            eb.arte(new byte[90000]);
            igual(a.dame(), "A90000");
            byte[] datos = new byte[700001];
            new Random(1).nextBytes(datos);
            ea.archivo("../../fo:to.jpg", datos.length, () -> new ByteArrayInputStream(datos));
            igual(b.dame(), "R_.._fo_to.jpg|null");
            igual(a.dame(), "S../../fo:to.jpg|null");
            igual(Arrays.equals(datos, b.llego.toByteArray()), true);
            b.lleno = true;
            ea.archivo("grande", datos.length, () -> new ByteArrayInputStream(datos));
            igual(b.dame(), "Rgrande|sin lugar");
            igual(a.dame(), "Sgrande|sin lugar");
            b.lleno = false;
            ea.archivo("vacio", 0, () -> new ByteArrayInputStream(new byte[0]));
            igual(b.dame(), "Rvacio|null");
            igual(a.dame(), "Svacio|null");
            ea.archivo("roto", 5, () -> { throw new IOException("no abre"); });
            igual(a.dame(), "Sroto|no abre");
            eb.close();
            igual(b.dame(), "C");
            igual(a.dame(), "C");
        }
        Filtro f = Filtro.deCalex("Claro:\n```json\n{\"ext\":[\".PDF\"],\"min_mb\":2,\"orden\":\"grandes\",\"desde\":\"2026-12-01\"}\n```");
        long ya = java.time.LocalDate.of(2026, 12, 3).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        igual(f.pasa("Informe.pdf", false, 3 << 20, ya), true);
        igual(f.pasa("Informe.pdf", false, 1 << 20, ya), false);
        igual(f.pasa("Informe.pdf", false, 3 << 20, ya - 9 * 86400000L), false);
        igual(f.pasa("Carpeta", true, 4096, ya), false);
        igual(Filtro.deCalex("no sé"), "null");
        igual(Filtro.deCalex("{}"), "null");
        igual(Filtro.porNombre("cancion MATE").pasa("La Canción del mate.mp3", false, 1, 1), true);
        igual(Ordenes.leer("hey cal ex"), Ordenes.LLAMADO);
        igual(Ordenes.leer("[unk] hey cal ex [unk]"), Ordenes.LLAMADO);
        igual(Ordenes.leer("cal ex son roja té"), Cara.SONROJO);
        igual(Ordenes.leer("hey cal ex baila"), Cara.FIESTA);
        igual(Ordenes.leer("cal ex"), Ordenes.NADA);
        igual(Ordenes.paraPc(Ordenes.leer("cal ex bloquea la pc")), "bloquear");
        igual(Ordenes.paraPc(Ordenes.leer("hey cal ex subí el volumen [unk]")), "subir");
        igual(Ordenes.paraPc(Ordenes.leer("cal ex abrí youtube")), "youtube");
        igual(Ordenes.paraPc(Ordenes.leer("cal ex saca una captura")), "captura");
        igual(Ordenes.leer("bloquea la pc"), Ordenes.NADA); // sin el nombre no hace nada
        igual(Ordenes.paraPc(Ordenes.leer("cal ex baila")), "null");
        igual(Ordenes.leer("cuál es"), Ordenes.NADA);
        igual(Ordenes.leer("[unk]"), Ordenes.NADA);
        igual(Listas.reconocer("Mirá https://open.spotify.com/intl-es/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc"), "spotify:playlist:37i9dQZF1DXcBWIGoYBM5M");
        igual(Listas.reconocer("https://music.youtube.com/playlist?list=PLabcdefghijk123&si=x"), "https://music.youtube.com/playlist?list=PLabcdefghijk123");
        igual(Listas.reconocer("https://open.spotify.com/track/37i9dQZF1DXcBWIGoYBM5M"), "");
        // el mouse va parejo, pero los datos llegan en tandas de 40 ms: el cursor igual tiene que avanzar parejo
        Recorrido c = new Recorrido();
        c.empezar(0, 0);
        float antes = 0, peor = 0, mejor = 99;
        int i = 0;
        for (double ahora = 0; ahora < 1500; ahora += 11.1) {
            for (; i < 187 && Math.ceil(i * 8 / 40.0) * 40 + 12 <= ahora; i++) c.punto(5000 + i * 8, ahora, i * 4, 0);
            c.mostrar(ahora);
            if (ahora > 400 && ahora < 1450) { peor = Math.max(peor, c.x - antes); mejor = Math.min(mejor, c.x - antes); }
            antes = c.x;
        }
        System.out.println("cursor: cada cuadro avanza entre " + mejor + " y " + peor + " (ideal 5.55)");
        if (peor > 7 || mejor < 4) throw new AssertionError("el cursor tiembla");
        // memoria de Calex
        Memoria.Pedido m = Memoria.leer("Calex, acordate que mi cumple es el 5 de mayo.");
        igual(m.que, Memoria.GUARDAR); igual(m.texto, "Mi cumple es el 5 de mayo");
        igual(Memoria.leer("Hey Calex acordate de que la clave del wifi es casa123").texto, "La clave del wifi es casa123");
        igual(Memoria.leer("no te olvides que soy hincha de Boca, por favor").texto, "Soy hincha de Boca");
        igual(Memoria.leer("anotá que mi perro se llama Toto").texto, "Mi perro se llama Toto");
        igual(Memoria.leer("recordame en 20 minutos sacar la ropa"), null);
        igual(Memoria.leer("¿qué hora es?"), null);
        igual(Memoria.leer("anotá esto"), null);
        m = Memoria.leer("Calex, olvidate de mi cumple");
        igual(m.que, Memoria.OLVIDAR); igual(m.texto, "mi cumple");
        igual(Memoria.leer("olvidate de todo").texto, Memoria.TODO);
        java.util.List<String> datos = Arrays.asList("Mi cumple es el 5 de mayo", "Soy hincha de Boca", "Mi perro se llama Toto");
        igual(Memoria.coinciden(datos, "mi cumple"), "[0]");
        igual(Memoria.coinciden(datos, "lo de Boca"), "[1]");
        igual(Memoria.coinciden(datos, "cumpleaños"), "[]");
        igual(Memoria.coinciden(datos, Memoria.TODO), "[0, 1, 2]");
        // prender la PC
        byte[] w = Despertador.paquete("00:1A:2b-3c4d5E");
        igual(w.length, 102); igual(w[5], (byte) 0xFF); igual(w[6], (byte) 0x00); igual(w[11], (byte) 0x5E); igual(w[101], (byte) 0x5E);
        igual(Arrays.toString(Despertador.difusion(new byte[] { (byte) 192, (byte) 168, 1, 20 }, 24)), "[-64, -88, 1, -1]");
        igual(Arrays.toString(Despertador.difusion(new byte[] { 10, 0, 5, 9 }, 22)), "[10, 0, 7, -1]");
        System.out.println("pruebas: bien");
        System.exit(0);
    }
}
