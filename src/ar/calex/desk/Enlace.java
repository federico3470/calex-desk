package ar.calex.desk;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.zip.CRC32;

/**
 * Conversación entre los dos celulares, sobre cualquier par de flujos (en la práctica, Bluetooth).
 * Cada mensaje es: tipo (1 byte), largo (4 bytes) y datos. Los archivos van en trozos para que la música y los controles pasen en el medio.
 */
final class Enlace implements Closeable {
    interface Destino {
        OutputStream salida();
        void listo() throws IOException;
        void descartar();
    }

    interface Oyente {
        void texto(String s);
        void arte(byte[] jpg);
        Destino recibir(String nombre, long tamano) throws IOException;
        void avance(String nombre, boolean sale, long hecho, long total);
        void fin(String nombre, boolean sale, String error);
        void cerrado(Enlace e);
    }

    interface Fuente { InputStream abrir() throws IOException; }

    static final int TROZO = 16 * 1024;
    private static final int MAXIMO = 4 * 1024 * 1024;

    final boolean mio;
    private final DataInputStream entra;
    private final DataOutputStream sale;
    private final Closeable canal;
    private final Oyente oyente;
    private final ExecutorService mensajes = Executors.newSingleThreadExecutor(), archivos = Executors.newSingleThreadExecutor();
    private final Object espera = new Object();
    private String respuesta;
    private volatile boolean cerrado;

    Enlace(InputStream in, OutputStream out, Closeable canal, boolean mio, Oyente oyente) {
        entra = new DataInputStream(new BufferedInputStream(in, TROZO * 2));
        sale = new DataOutputStream(new BufferedOutputStream(out, TROZO + 64));
        this.canal = canal;
        this.mio = mio;
        this.oyente = oyente;
    }

    boolean abierto() { return !cerrado; }

    void empezar() {
        Thread t = new Thread(this::leer, "enlace");
        t.setPriority(Thread.MAX_PRIORITY);
        t.start();
    }

    private void mandar(char tipo, byte[] datos, int largo) throws IOException {
        synchronized (sale) {
            sale.writeByte(tipo);
            sale.writeInt(largo);
            sale.write(datos, 0, largo);
            sale.flush();
        }
    }

    private void encolar(char tipo, byte[] datos) {
        try {
            mensajes.execute(() -> { try { mandar(tipo, datos, datos.length); } catch (IOException e) { close(); } });
        } catch (RejectedExecutionException e) {
            // ya se cerró
        }
    }

    void texto(String s) { encolar('T', utf(s)); }
    void arte(byte[] jpg) { encolar('A', jpg); }

    void archivo(String nombre, long tamano, Fuente fuente) {
        try {
            archivos.execute(() -> {
                String error = null;
                try { enviar(nombre, tamano, fuente); }
                catch (IOException | RuntimeException e) { error = cerrado || e.getMessage() == null ? "Se cortó la conexión" : e.getMessage(); }
                oyente.fin(nombre, true, error);
            });
        } catch (RejectedExecutionException e) {
            oyente.fin(nombre, true, "Se cortó la conexión");
        }
    }

    private void enviar(String nombre, long tamano, Fuente fuente) throws IOException {
        try (InputStream in = fuente.abrir()) {
            synchronized (espera) { respuesta = null; }
            byte[] cabeza = utf(tamano + "\n" + nombre);
            mandar('B', cabeza, cabeza.length);
            CRC32 crc = new CRC32();
            byte[] b = new byte[TROZO];
            long hecho = 0;
            for (int n; (n = in.read(b)) > 0; ) {
                synchronized (espera) { if (respuesta != null && !respuesta.isEmpty()) throw new IOException(respuesta); }
                crc.update(b, 0, n);
                mandar('D', b, n);
                hecho += n;
                oyente.avance(nombre, true, hecho, tamano);
            }
            byte[] fin = utf(hecho + " " + crc.getValue());
            mandar('E', fin, fin.length);
        } catch (IOException | RuntimeException e) {
            if (!cerrado) try { mandar('X', new byte[0], 0); } catch (IOException x) { close(); }
            throw e;
        }
        synchronized (espera) {
            long tope = System.currentTimeMillis() + 60000;
            while (respuesta == null && !cerrado) {
                long falta = tope - System.currentTimeMillis();
                if (falta <= 0) throw new IOException("No se confirmó que llegara el archivo");
                try { espera.wait(falta); } catch (InterruptedException e) { throw new IOException("Se canceló"); }
            }
            if (respuesta == null) throw new IOException("Se cortó la conexión");
            if (!respuesta.isEmpty()) throw new IOException(respuesta);
        }
    }

    private void leer() {
        Destino destino = null;
        String nombre = "";
        long total = 0, hecho = 0;
        CRC32 crc = new CRC32();
        try {
            while (!cerrado) {
                char tipo = (char) entra.readUnsignedByte();
                int largo = entra.readInt();
                if (largo < 0 || largo > MAXIMO) throw new IOException("mensaje inválido");
                byte[] d = new byte[largo];
                entra.readFully(d);
                switch (tipo) {
                    case 'T':
                        try { oyente.texto(new String(d, StandardCharsets.UTF_8)); } catch (RuntimeException e) { android.util.Log.w("CalexDesk", e); } // no corta la conexión
                        break;
                    case 'A': oyente.arte(d); break;
                    case 'R':
                        synchronized (espera) { respuesta = new String(d, StandardCharsets.UTF_8); espera.notifyAll(); }
                        break;
                    case 'B':
                        if (destino != null) destino.descartar();
                        destino = null;
                        String[] p = new String(d, StandardCharsets.UTF_8).split("\n", 2);
                        total = Long.parseLong(p[0]);
                        nombre = limpio(p[1]);
                        hecho = 0;
                        crc.reset();
                        try { destino = oyente.recibir(nombre, total); } catch (IOException e) { rechazar(nombre, e); }
                        break;
                    case 'D':
                        if (destino == null) break;
                        try {
                            destino.salida().write(d);
                            crc.update(d);
                            hecho += largo;
                            oyente.avance(nombre, false, hecho, total);
                        } catch (IOException e) { destino.descartar(); destino = null; rechazar(nombre, e); }
                        break;
                    case 'E':
                        if (destino == null) break;
                        try {
                            if (!(hecho + " " + crc.getValue()).equals(new String(d, StandardCharsets.UTF_8))) throw new IOException("El archivo llegó dañado");
                            destino.listo();
                            encolar('R', new byte[0]);
                            oyente.fin(nombre, false, null);
                        } catch (IOException e) { destino.descartar(); rechazar(nombre, e); }
                        destino = null;
                        break;
                    case 'X':
                        if (destino != null) { destino.descartar(); oyente.fin(nombre, false, "Se canceló el envío"); }
                        destino = null;
                        break;
                    default: // mensaje de una versión más nueva: se ignora
                }
            }
        } catch (IOException | RuntimeException e) {
            // se cortó la conexión o llegó algo que no es de Calex Desk
        }
        if (destino != null) { destino.descartar(); oyente.fin(nombre, false, "Se cortó la conexión"); }
        close();
    }

    private void rechazar(String nombre, IOException e) {
        String m = e.getMessage() == null || e.getMessage().isEmpty() ? "No se pudo guardar" : e.getMessage();
        encolar('R', utf(m));
        oyente.fin(nombre, false, m);
    }

    /** El nombre llega de afuera: nunca puede elegir carpeta. */
    static String limpio(String n) {
        n = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (n.startsWith(".")) n = n.substring(1);
        if (n.length() > 120) n = n.substring(n.length() - 120);
        return n.isEmpty() ? "archivo" : n;
    }

    private static byte[] utf(String s) { return s.getBytes(StandardCharsets.UTF_8); }

    @Override public void close() {
        synchronized (this) { if (cerrado) return; cerrado = true; }
        synchronized (espera) { espera.notifyAll(); }
        mensajes.shutdown();
        archivos.shutdown();
        try { canal.close(); } catch (IOException e) { /* ya estaba cerrado */ }
        oyente.cerrado(this);
    }
}
