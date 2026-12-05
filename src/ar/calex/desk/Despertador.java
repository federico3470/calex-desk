package ar.calex.desk;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Prende la PC con Wake on LAN: un «paquete mágico» por la red de tu casa. Bluetooth no sirve para esto porque
 * con la PC apagada su radio también lo está; la placa de red, en cambio, queda escuchando si se lo permitís.
 */
final class Despertador {
    interface Listo { void a(String error); }

    private Despertador() { }

    /** 6 bytes 0xFF y después la dirección de la placa repetida 16 veces. */
    static byte[] paquete(String mac) {
        String h = mac.replaceAll("[^0-9A-Fa-f]", "");
        if (h.length() != 12) throw new IllegalArgumentException("dirección inválida: " + mac);
        byte[] m = new byte[6], p = new byte[102];
        for (int i = 0; i < 6; i++) m[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
        for (int i = 0; i < 6; i++) p[i] = (byte) 0xFF;
        for (int i = 6; i < p.length; i++) p[i] = m[(i - 6) % 6];
        return p;
    }

    /** La dirección de difusión de una red, por ejemplo 192.168.1.255 para 192.168.1.20/24. */
    static byte[] difusion(byte[] ip, int prefijo) {
        byte[] b = ip.clone();
        for (int i = 0; i < 32; i++) if (i >= prefijo) b[i / 8] |= (byte) (0x80 >>> (i % 8));
        return b;
    }

    static void prender(Context c, String macs, String difusiones, Listo l) {
        Handler hilo = new Handler(Looper.getMainLooper());
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        Network red = cm.getActiveNetwork();
        NetworkCapabilities cap = red == null ? null : cm.getNetworkCapabilities(red);
        if (cap == null || !(cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
            l.a("Conectá el celular al Wi-Fi de tu casa, el mismo de la PC");
            return;
        }
        Set<InetAddress> destinos = new LinkedHashSet<>();
        try {
            destinos.add(InetAddress.getByName("255.255.255.255"));
            LinkProperties lp = cm.getLinkProperties(red);
            if (lp != null) for (LinkAddress a : lp.getLinkAddresses())
                if (a.getAddress() instanceof Inet4Address) destinos.add(InetAddress.getByAddress(difusion(a.getAddress().getAddress(), a.getPrefixLength())));
            for (String d : difusiones.split(",")) if (d.trim().matches("\\d+\\.\\d+\\.\\d+\\.\\d+")) destinos.add(InetAddress.getByName(d.trim()));
        } catch (IOException e) {
            // se usa lo que se haya podido juntar
        }
        new Thread(() -> {
            String error = null;
            try (DatagramSocket s = new DatagramSocket()) {
                s.setBroadcast(true);
                red.bindSocket(s); // aunque haya datos móviles, sale por el Wi-Fi
                for (int vuelta = 0; vuelta < 3; vuelta++) {
                    for (String mac : macs.split(",")) {
                        if (mac.trim().isEmpty()) continue;
                        byte[] p = paquete(mac);
                        for (InetAddress d : destinos) for (int puerto : new int[] { 9, 7 }) {
                            try { s.send(new DatagramPacket(p, p.length, d, puerto)); } catch (IOException e) { /* esa ruta no existe en esta red */ }
                        }
                    }
                    Thread.sleep(400);
                }
            } catch (IOException | RuntimeException e) {
                error = "No se pudo mandar la señal por el Wi-Fi";
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            String fin = error;
            hilo.post(() -> l.a(fin));
        }, "despertar").start();
    }
}
