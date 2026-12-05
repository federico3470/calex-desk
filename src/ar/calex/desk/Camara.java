package ar.calex.desk;

import android.annotation.SuppressLint;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.YuvImage;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Range;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * El celular como cámara de la PC. La imagen va por el Wi-Fi de tu casa (por Bluetooth no entra un video):
 * el celular la sirve como MJPEG en una dirección con clave, y la PC la recibe sola porque le llega por Bluetooth.
 */
@SuppressLint({ "ViewConstructor", "MissingPermission" })
final class Camara extends FrameLayout {
    private static final int ANCHO = 1280, ALTO = 720, MAX_CLIENTES = 3;

    private final Principal p;
    private final TextureView vista;
    private final TextView estado;
    private final Object cuadro = new Object();
    private final AtomicInteger mirando = new AtomicInteger();
    private final String clave;
    private HandlerThread fondo;
    private Handler hilo;
    private CameraDevice camara;
    private CameraCaptureSession sesion;
    private ImageReader lector;
    private ServerSocket servidor;
    private Size tamano;
    private boolean trasera = true, cerrada;
    private volatile byte[] jpg;
    private volatile long numero;
    private volatile boolean codificando;
    private volatile int giro;
    private String direccion = "";

    Camara(Principal p) {
        super(p);
        this.p = p;
        setBackgroundColor(0xFF000000);
        byte[] b = new byte[12];
        new SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        clave = s.toString();
        vista = new TextureView(p);
        addView(vista, new LayoutParams(-1, -1, Gravity.CENTER));
        LinearLayout barra = new LinearLayout(p);
        barra.setGravity(Gravity.CENTER_VERTICAL);
        barra.setPadding(p.dp(16), p.dp(8), p.dp(10), p.dp(8));
        barra.setBackground(Estilo.fondo(p, Estilo.TARJETA2, 30));
        estado = Estilo.unaLinea(Estilo.texto(p, "Preparando la cámara…", 15, Estilo.TEXTO, 600));
        barra.addView(estado, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.leftMargin = p.dp(14);
        barra.addView(p.botonSuave("Girar", this::girar), l);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(-2, -2);
        l2.leftMargin = p.dp(8);
        barra.addView(p.botonSuave("Terminar", p::cerrarCamara), l2);
        LayoutParams lb = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lb.bottomMargin = p.dp(14);
        addView(barra, lb);
    }

    // ---------- empezar y terminar ----------

    /** Devuelve el motivo si no se puede. */
    String empezar() {
        String ip = ipWifi();
        if (ip == null) return "Conectá el celular al mismo Wi-Fi que la PC";
        try {
            servidor = new ServerSocket(0);
        } catch (IOException e) {
            return "No se pudo abrir la cámara para la PC";
        }
        direccion = "http://" + ip + ":" + servidor.getLocalPort() + "/" + clave;
        fondo = new HandlerThread("camara");
        fondo.start();
        hilo = new Handler(fondo.getLooper());
        new Thread(this::atender, "camara-red").start();
        vista.setSurfaceTextureListener(new Superficie());
        if (vista.isAvailable()) abrir();
        p.central.aPc(Central.json("camara", direccion));
        return null;
    }

    String direccion() { return direccion; }

    /** Abre la cámara cuando la vista previa ya tiene dónde dibujar. */
    private final class Superficie implements TextureView.SurfaceTextureListener {
        @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { abrir(); }
        @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { acomodar(); }
        @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
        @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
    }

    void terminar() {
        if (cerrada) return;
        cerrada = true;
        p.central.aPc(Central.json("camara", ""));
        cerrarCamara();
        try { if (servidor != null) servidor.close(); } catch (IOException e) { /* ya estaba cerrado */ }
        synchronized (cuadro) { cuadro.notifyAll(); }
        if (fondo != null) fondo.quitSafely();
    }

    private void cerrarCamara() {
        if (sesion != null) sesion.close();
        if (camara != null) camara.close();
        if (lector != null) lector.close();
        sesion = null;
        camara = null;
        lector = null;
    }

    private void girar() {
        trasera = !trasera;
        cerrarCamara();
        abrir();
    }

    // ---------- cámara ----------

    private String elegida(CameraManager cm) throws CameraAccessException {
        String otra = null;
        for (String id : cm.getCameraIdList()) {
            Integer f = cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);
            if (f == null) continue;
            if (f == (trasera ? CameraCharacteristics.LENS_FACING_BACK : CameraCharacteristics.LENS_FACING_FRONT)) return id;
            if (otra == null) otra = id;
        }
        return otra;
    }

    private void abrir() {
        if (cerrada || !vista.isAvailable()) return;
        CameraManager cm = p.getSystemService(CameraManager.class);
        try {
            String id = elegida(cm);
            if (id == null) { estado.setText("Este celular no tiene cámara"); return; }
            CameraCharacteristics c = cm.getCameraCharacteristics(id);
            StreamConfigurationMap mapa = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            tamano = mejor(mapa.getOutputSizes(ImageFormat.YUV_420_888));
            Integer sensor = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
            int s = sensor == null ? 90 : sensor, pantalla = rotacion();
            giro = trasera ? (s - pantalla + 360) % 360 : (s + pantalla) % 360;
            Range<Integer> fps = null;
            Range<Integer>[] rangos = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
            if (rangos != null) for (Range<Integer> r : rangos) if (r.getUpper() == 30 && (fps == null || r.getLower() > fps.getLower())) fps = r;
            Range<Integer> elegidos = fps;
            lector = ImageReader.newInstance(tamano.getWidth(), tamano.getHeight(), ImageFormat.YUV_420_888, 3);
            lector.setOnImageAvailableListener(this::llego, hilo);
            acomodar();
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) {
                    if (cerrada) { d.close(); return; }
                    camara = d;
                    sesion(d, elegidos);
                }
                @Override public void onDisconnected(CameraDevice d) { d.close(); }
                @Override public void onError(CameraDevice d, int e) {
                    d.close();
                    post(() -> estado.setText(e == ERROR_CAMERA_IN_USE || e == ERROR_MAX_CAMERAS_IN_USE ? "Otra app está usando la cámara" : "La cámara dejó de responder"));
                }
            }, hilo);
        } catch (CameraAccessException | RuntimeException e) {
            estado.setText("No se pudo abrir la cámara");
        }
    }

    @SuppressWarnings("deprecation") // createCaptureSession con lista sigue siendo la forma más simple desde Android 11
    private void sesion(CameraDevice d, Range<Integer> fps) {
        try {
            SurfaceTexture t = vista.getSurfaceTexture();
            t.setDefaultBufferSize(tamano.getWidth(), tamano.getHeight());
            Surface pantalla = new Surface(t), red = lector.getSurface();
            CaptureRequest.Builder b = d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
            b.addTarget(pantalla);
            b.addTarget(red);
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
            if (fps != null) b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps);
            d.createCaptureSession(Arrays.asList(pantalla, red), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) {
                    if (cerrada || camara != d) { s.close(); return; }
                    sesion = s;
                    try { s.setRepeatingRequest(b.build(), null, hilo); } catch (CameraAccessException | IllegalStateException e) { return; }
                    post(Camara.this::mostrarEstado);
                }
                @Override public void onConfigureFailed(CameraCaptureSession s) { post(() -> estado.setText("La cámara no aceptó esta resolución")); }
            }, hilo);
        } catch (CameraAccessException | RuntimeException e) {
            post(() -> estado.setText("No se pudo abrir la cámara"));
        }
    }

    private void mostrarEstado() {
        if (cerrada) return;
        int n = mirando.get();
        estado.setText(n > 0 ? "La PC está mirando · " + (trasera ? "trasera" : "frontal") : p.central.conPc() ? "Esperando a la PC…" : "Abrí " + direccion + " en la PC");
    }

    private static Size mejor(Size[] l) {
        Size r = null;
        for (Size s : l) {
            if (s.getWidth() * 9 != s.getHeight() * 16 || s.getWidth() > ANCHO) continue;
            if (r == null || s.getWidth() > r.getWidth()) r = s;
        }
        if (r != null) return r;
        for (Size s : l) if (s.getWidth() <= ANCHO && (r == null || s.getWidth() * s.getHeight() > r.getWidth() * r.getHeight())) r = s;
        return r != null ? r : l[0];
    }

    private int rotacion() {
        switch (p.getDisplay() == null ? Surface.ROTATION_90 : p.getDisplay().getRotation()) {
            case Surface.ROTATION_0: return 0;
            case Surface.ROTATION_180: return 180;
            case Surface.ROTATION_270: return 270;
            default: return 90;
        }
    }

    /** La vista previa derecha y sin deformar, como en el ejemplo de Camera2. */
    private void acomodar() {
        if (tamano == null || vista.getWidth() == 0) return;
        int r = p.getDisplay() == null ? Surface.ROTATION_90 : p.getDisplay().getRotation();
        float w = vista.getWidth(), h = vista.getHeight();
        Matrix m = new Matrix();
        RectF v = new RectF(0, 0, w, h), b = new RectF(0, 0, tamano.getHeight(), tamano.getWidth());
        float cx = v.centerX(), cy = v.centerY();
        if (r == Surface.ROTATION_90 || r == Surface.ROTATION_270) {
            b.offset(cx - b.centerX(), cy - b.centerY());
            m.setRectToRect(v, b, Matrix.ScaleToFit.FILL);
            float k = Math.min(h / tamano.getHeight(), w / tamano.getWidth());
            m.postScale(k, k, cx, cy);
            m.postRotate(90 * (r - 2), cx, cy);
        } else if (r == Surface.ROTATION_180) {
            m.postRotate(180, cx, cy);
        }
        vista.setTransform(m);
    }

    // ---------- de cada cuadro a JPEG ----------

    private void llego(ImageReader r) {
        Image i;
        try { i = r.acquireLatestImage(); } catch (IllegalStateException e) { return; }
        if (i == null) return;
        try {
            if (mirando.get() == 0 || codificando) return;
            codificando = true;
            int w = i.getWidth(), h = i.getHeight();
            byte[] nv21 = nv21(i);
            if (giro == 180) girar180(nv21, w, h);
            ByteArrayOutputStream o = new ByteArrayOutputStream(w * h / 6);
            new YuvImage(nv21, ImageFormat.NV21, w, h, null).compressToJpeg(new Rect(0, 0, w, h), 72, o);
            synchronized (cuadro) {
                jpg = o.toByteArray();
                numero++;
                cuadro.notifyAll();
            }
        } catch (RuntimeException e) {
            // un cuadro roto se salta
        } finally {
            codificando = false;
            i.close();
        }
    }

    /** YUV_420_888, con sus pasos y saltos, a NV21 (Y y después V/U intercalados). */
    static byte[] nv21(Image i) {
        int w = i.getWidth(), h = i.getHeight();
        byte[] out = new byte[w * h * 3 / 2];
        Image.Plane[] pl = i.getPlanes();
        ByteBuffer y = pl[0].getBuffer();
        int fila = pl[0].getRowStride(), k = 0;
        if (fila == w) { y.get(out, 0, w * h); k = w * h; }
        else for (int f = 0; f < h; f++) { y.position(f * fila); y.get(out, k, w); k += w; }
        ByteBuffer u = pl[1].getBuffer(), v = pl[2].getBuffer();
        int filaUv = pl[1].getRowStride(), paso = pl[1].getPixelStride();
        for (int f = 0; f < h / 2; f++) for (int c = 0; c < w / 2; c++) {
            int at = f * filaUv + c * paso;
            out[k++] = v.get(at);
            out[k++] = u.get(at);
        }
        return out;
    }

    /** Con el celular dado vuelta, la imagen sale cabeza abajo: se da vuelta acá, sin pasar por un Bitmap. */
    static void girar180(byte[] d, int w, int h) {
        for (int a = 0, b = w * h - 1; a < b; a++, b--) { byte t = d[a]; d[a] = d[b]; d[b] = t; }
        for (int a = w * h, b = d.length - 2; a < b; a += 2, b -= 2) {
            byte t = d[a]; d[a] = d[b]; d[b] = t;
            t = d[a + 1]; d[a + 1] = d[b + 1]; d[b + 1] = t;
        }
    }

    // ---------- la red ----------

    private String ipWifi() {
        ConnectivityManager cm = p.getSystemService(ConnectivityManager.class);
        for (Network n : cm.getAllNetworks()) {
            android.net.NetworkCapabilities cap = cm.getNetworkCapabilities(n);
            if (cap == null || !(cap.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || cap.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
            LinkProperties lp = cm.getLinkProperties(n);
            if (lp != null) for (LinkAddress a : lp.getLinkAddresses()) if (a.getAddress() instanceof Inet4Address && a.getAddress().isSiteLocalAddress()) return a.getAddress().getHostAddress();
        }
        return null;
    }

    private void atender() {
        while (!cerrada) {
            Socket s;
            try { s = servidor.accept(); } catch (IOException e) { return; }
            if (mirando.get() >= MAX_CLIENTES) { try { s.close(); } catch (IOException e) { /* nada */ } continue; }
            new Thread(() -> mandar(s), "camara-pc").start();
        }
    }

    /** Lee el pedido; si trae la clave, manda cuadros hasta que la PC corte. */
    private void mandar(Socket s) {
        boolean cuenta = false;
        try (Socket x = s) {
            x.setSoTimeout(5000);
            x.setTcpNoDelay(true);
            String pedido = linea(x.getInputStream());
            if (pedido == null || !pedido.startsWith("GET /" + clave + " ") && !pedido.startsWith("GET /" + clave + "?")) {
                x.getOutputStream().write("HTTP/1.0 404 Not Found\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                return;
            }
            for (String l; (l = linea(x.getInputStream())) != null && !l.isEmpty(); ) { /* cabeceras que no hacen falta */ }
            OutputStream o = x.getOutputStream();
            o.write(("HTTP/1.0 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=calexdesk\r\nCache-Control: no-cache, no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            mirando.incrementAndGet();
            cuenta = true;
            post(this::mostrarEstado);
            long visto = -1;
            while (!cerrada) {
                byte[] j;
                synchronized (cuadro) {
                    while (!cerrada && numero == visto) cuadro.wait(2000);
                    if (cerrada) break;
                    j = jpg;
                    visto = numero;
                }
                if (j == null) continue;
                o.write(("--calexdesk\r\nContent-Type: image/jpeg\r\nContent-Length: " + j.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                o.write(j);
                o.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                o.flush();
            }
        } catch (IOException | InterruptedException e) {
            // la PC cerró la ventana
        } finally {
            if (cuenta) { mirando.decrementAndGet(); post(this::mostrarEstado); }
        }
    }

    private static String linea(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) >= 0; ) {
            if (c == '\n') return b.toString().trim();
            if (b.length() > 2048) return null;
            b.append((char) c);
        }
        return b.length() == 0 ? null : b.toString();
    }
}
