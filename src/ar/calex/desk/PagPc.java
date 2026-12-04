package ar.calex.desk;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Monitoreo de la PC. Solo existe mientras la PC está conectada. */
@SuppressLint("ViewConstructor")
final class PagPc extends LinearLayout {
    private final Principal p;
    private final TextView nombre, detalle;
    private final Medida cpu, gpu, ram;
    private final LinearLayout abajo;

    PagPc(Principal p) {
        super(p);
        this.p = p;
        setOrientation(VERTICAL);
        LinearLayout cabeza = new LinearLayout(p);
        cabeza.setGravity(Gravity.CENTER_VERTICAL);
        nombre = Estilo.unaLinea(Estilo.texto(p, "Tu PC", 24, Estilo.TEXTO, 700));
        cabeza.addView(nombre, new LayoutParams(0, -2, 1));
        detalle = Estilo.texto(p, "", 16, Estilo.TEXTO2, 400);
        detalle.setFontFeatureSettings("tnum");
        cabeza.addView(detalle);
        addView(cabeza, new LayoutParams(-1, p.dp(46)));
        LinearLayout fila = new LinearLayout(p);
        cpu = new Medida(p, "Procesador");
        gpu = new Medida(p, "Placa de video");
        ram = new Medida(p, "Memoria");
        for (Medida m : new Medida[] { cpu, gpu, ram }) {
            LayoutParams l = new LayoutParams(0, -1, 1);
            if (m != cpu) l.leftMargin = p.dp(12);
            fila.addView(m, l);
        }
        addView(fila, new LayoutParams(-1, 0, 1));
        abajo = new LinearLayout(p);
        LayoutParams l = new LayoutParams(-1, p.dp(84));
        l.topMargin = p.dp(12);
        addView(abajo, l);
    }

    private static String num(double n) { return String.format(new Locale("es", "AR"), n < 10 ? "%.1f" : "%.0f", n); }

    void poner(JSONObject j) {
        nombre.setText(j.optString("nombre", "Tu PC"));
        long min = j.optLong("prendida");
        detalle.setText("↓ " + velocidad(j.optDouble("baja")) + "    ↑ " + velocidad(j.optDouble("sube")) + "    Prendida hace " + (min < 60 ? min + " min" : min / 60 + " h " + min % 60 + " min"));
        cpu.poner(j.optInt("cpu"), j.optString("cpuN"));
        boolean hay = j.has("gpu");
        gpu.setVisibility(hay ? VISIBLE : GONE);
        if (hay) gpu.poner(j.optInt("gpu"), j.optInt("gpuC") + " °C · " + num(j.optDouble("vram")) + " de " + num(j.optDouble("vramT")) + " GB");
        double usa = j.optDouble("ram"), total = Math.max(0.1, j.optDouble("ramT", 1));
        ram.poner((int) Math.round(usa * 100 / total), num(usa) + " de " + num(total) + " GB");
        JSONArray d = j.optJSONArray("discos");
        int n = d == null ? 0 : Math.min(4, d.length());
        while (abajo.getChildCount() > n) abajo.removeViewAt(n);
        for (int i = 0; i < n; i++) {
            if (abajo.getChildCount() <= i) {
                LayoutParams l = new LayoutParams(0, -1, 1);
                if (i > 0) l.leftMargin = p.dp(12);
                abajo.addView(new Disco(p), l);
            }
            JSONObject o = d.optJSONObject(i);
            ((Disco) abajo.getChildAt(i)).poner(o.optString("n"), o.optDouble("u"), o.optDouble("t", 1));
        }
    }

    private static String velocidad(double kb) { return kb < 1000 ? Math.round(kb) + " KB/s" : num(kb / 1000) + " MB/s"; }

    /** Un número grande con su último minuto y medio de historia. */
    private static final class Medida extends View {
        private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG), letra = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] historia = new int[60];
        private final String titulo;
        private String dato = "";
        private int n;

        Medida(Context c, String titulo) {
            super(c);
            this.titulo = titulo;
            setBackground(Estilo.fondo(c, Estilo.TARJETA, 20));
        }

        void poner(int v, String d) {
            v = Math.max(0, Math.min(100, v));
            System.arraycopy(historia, 1, historia, 0, historia.length - 1);
            historia[historia.length - 1] = v;
            n = Math.min(historia.length, n + 1);
            dato = d;
            setContentDescription(titulo + ": " + v + " %. " + d);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float u = getResources().getDisplayMetrics().density, s = getResources().getDisplayMetrics().scaledDensity, x = 18 * u, w = getWidth();
            int ya = historia[historia.length - 1];
            letra.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
            letra.setColor(Estilo.TEXTO2);
            letra.setTextSize(15 * s);
            c.drawText(titulo, x, 28 * u, letra);
            letra.setColor(Estilo.TEXTO);
            letra.setTextSize(50 * s);
            c.drawText(ya + " %", x - 2 * u, 80 * u, letra);
            letra.setColor(Estilo.TEXTO2);
            letra.setTextSize(14 * s);
            c.drawText(android.text.TextUtils.ellipsize(dato, new android.text.TextPaint(letra), w - 2 * x, android.text.TextUtils.TruncateAt.END).toString(), x, 103 * u, letra);
            float arriba = 120 * u, pie = getHeight() - 16 * u, paso = (w - 2 * x) / (historia.length - 1);
            if (pie - arriba < 20 * u) return;
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(u);
            q.setColor(0x1FFFFFFF);
            c.drawLine(x, pie, w - x, pie, q);
            if (n < 2) return;
            Path l = new Path();
            int desde = historia.length - n;
            for (int i = desde; i < historia.length; i++) {
                float y = pie - (pie - arriba) * historia[i] / 100f;
                if (i == desde) l.moveTo(x + i * paso, y); else l.lineTo(x + i * paso, y);
            }
            int color = Estilo.color(Estilo.ACENTO);
            q.setStrokeWidth(2 * u);
            q.setStrokeJoin(Paint.Join.ROUND);
            q.setColor(color);
            c.drawPath(l, q);
            l.lineTo(w - x, pie);
            l.lineTo(x + desde * paso, pie);
            l.close();
            q.setStyle(Paint.Style.FILL);
            q.setColor((color & 0xFFFFFF) | 0x1F000000);
            c.drawPath(l, q);
            q.setColor(color);
            c.drawCircle(w - x, pie - (pie - arriba) * ya / 100f, 4 * u, q);
        }
    }

    private static final class Disco extends View {
        private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        private String texto = "", libre = "";
        private float lleno;

        Disco(Context c) {
            super(c);
            setBackground(Estilo.fondo(c, Estilo.TARJETA, 18));
        }

        void poner(String n, double usa, double total) {
            texto = "Disco " + n;
            lleno = (float) (usa / total);
            libre = (lleno > 0.93f ? "⚠ Quedan " : "Quedan ") + num(total - usa) + " GB";
            setContentDescription(texto + ". " + libre);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float u = getResources().getDisplayMetrics().density, x = 18 * u, w = getWidth() - 2 * x, y = getHeight() - 24 * u;
            q.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
            q.setColor(Estilo.TEXTO);
            c.drawText(texto, x, 32 * u, q);
            q.setColor(lleno > 0.93f ? Estilo.TEXTO : Estilo.TEXTO2);
            c.drawText(libre, x + w - q.measureText(libre), 32 * u, q);
            q.setColor(0x24FFFFFF);
            c.drawRoundRect(x, y, x + w, y + 8 * u, 4 * u, 4 * u, q);
            q.setColor(lleno > 0.93f ? Estilo.ROJO : Estilo.color(Estilo.ACENTO));
            c.drawRoundRect(x, y, x + Math.max(8 * u, w * lleno), y + 8 * u, 4 * u, 4 * u, q);
        }
    }
}
