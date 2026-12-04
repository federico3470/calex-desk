package ar.calex.desk;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;

/** Sigue lo que suena en este celular; Android avisa de cada cambio, no hace falta preguntar a cada rato. */
final class Musica {
    static final class Tema {
        String titulo = "", artista = "", app = "", equipo = "";
        Bitmap arte;
        boolean suena;
        long pos, dur, cuando = SystemClock.elapsedRealtime();
        float ritmo = 1;

        long ahora() {
            long p = pos + (suena ? (long) ((SystemClock.elapsedRealtime() - cuando) * ritmo) : 0);
            return Math.max(0, dur > 0 ? Math.min(p, dur) : p);
        }
    }

    private final Context c;
    private final ComponentName permiso;
    private final Runnable aviso, leer = this::leer;
    private final Handler hilo = new Handler(Looper.getMainLooper());
    private final List<MediaController> lista = new ArrayList<>();
    private MediaController actual;
    private boolean anda;
    Tema tema;

    private final MediaController.Callback cambio = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { pronto(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { pronto(); }
        @Override public void onSessionDestroyed() { pronto(); }
    };

    Musica(Context c, Runnable aviso) {
        this.c = c;
        this.aviso = aviso;
        permiso = new ComponentName(c, Oido.class);
    }

    static boolean permitido(Context c) {
        return c.getSystemService(android.app.NotificationManager.class).isNotificationListenerAccessGranted(new ComponentName(c, Oido.class));
    }

    void empezar() {
        if (anda || !permitido(c)) return;
        try {
            MediaSessionManager m = c.getSystemService(MediaSessionManager.class);
            m.addOnActiveSessionsChangedListener(this::usar, permiso, hilo);
            anda = true;
            List<MediaController> ya = m.getActiveSessions(permiso);
            hilo.post(() -> usar(ya));
        } catch (SecurityException e) {
            // el permiso todavía no llegó; se vuelve a intentar al volver a la app
        }
    }

    private void usar(List<MediaController> nuevas) {
        for (MediaController m : lista) m.unregisterCallback(cambio);
        lista.clear();
        if (nuevas != null) lista.addAll(nuevas);
        for (MediaController m : lista) m.registerCallback(cambio, hilo);
        leer();
    }

    private void pronto() {
        hilo.removeCallbacks(leer);
        hilo.postDelayed(leer, 60);
    }

    private static boolean suena(MediaController m) {
        PlaybackState s = m.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    private void leer() {
        MediaController elegido = null;
        for (MediaController m : lista) {
            if (m.getMetadata() == null || titulo(m.getMetadata()).isEmpty()) continue;
            if (suena(m)) { elegido = m; break; }
            if (elegido == null) elegido = m;
        }
        actual = elegido;
        MediaMetadata d = elegido == null ? null : elegido.getMetadata();
        if (d == null) { tema = null; aviso.run(); return; }
        Tema t = new Tema();
        t.titulo = titulo(d);
        t.artista = primero(d, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        t.arte = d.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (t.arte == null) t.arte = d.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (t.arte == null) t.arte = d.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        t.dur = Math.max(0, d.getLong(MediaMetadata.METADATA_KEY_DURATION));
        PlaybackState s = elegido.getPlaybackState();
        if (s != null) {
            t.suena = suena(elegido);
            t.pos = Math.max(0, s.getPosition());
            if (s.getLastPositionUpdateTime() > 0) t.cuando = s.getLastPositionUpdateTime();
            if (s.getPlaybackSpeed() > 0) t.ritmo = s.getPlaybackSpeed();
        }
        try {
            PackageManager pm = c.getPackageManager();
            t.app = pm.getApplicationLabel(pm.getApplicationInfo(elegido.getPackageName(), 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            t.app = ""; // Android no deja ver el nombre de esa app
        }
        tema = t;
        aviso.run();
    }

    private static String primero(MediaMetadata d, String... claves) {
        for (String k : claves) { String v = d.getString(k); if (v != null && !v.isEmpty()) return v; }
        return "";
    }

    private static String titulo(MediaMetadata d) {
        return primero(d, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
    }

    /** Pone una playlist sin abrir la otra app. Devuelve false si ese reproductor no lo permite. */
    boolean ponerLista(String u) {
        for (MediaController m : lista) {
            boolean suya = u.startsWith("spotify:") == m.getPackageName().contains("spotify") && (u.startsWith("spotify:") || m.getPackageName().contains("youtube"));
            PlaybackState e = m.getPlaybackState();
            if (!suya || e == null || (e.getActions() & PlaybackState.ACTION_PLAY_FROM_URI) == 0) continue;
            m.getTransportControls().playFromUri(android.net.Uri.parse(u), null);
            return true;
        }
        return false;
    }

    void orden(String o, long pos) {
        if (actual == null) return;
        MediaController.TransportControls t = actual.getTransportControls();
        switch (o) {
            case "play": t.play(); break;
            case "pausa": t.pause(); break;
            case "sigue": t.skipToNext(); break;
            case "antes": t.skipToPrevious(); break;
            case "ir": t.seekTo(pos); break;
            case "cortar": t.pause(); t.stop(); break;
            default:
        }
    }
}
