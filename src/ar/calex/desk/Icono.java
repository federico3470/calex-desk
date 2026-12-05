package ar.calex.desk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

/** Iconos propios de trazo redondo. M/L/C/Z como en SVG, O = círculo, R = rectángulo redondeado; con «F» adelante van rellenos. */
final class Icono extends Drawable {
    static final String
        CARA = "R 3.5 5 17 14 4.5 M 8.8 10 L 8.8 12 M 15.2 10 L 15.2 12 M 9.5 15.2 C 11 16.2 13 16.2 14.5 15.2",
        MUSICA = "M 9 17.5 L 9 5.5 L 19 3.5 L 19 15.5 O 6.5 17.5 2.5 O 16.5 15.5 2.5",
        CARPETA = "M 3.5 8 L 3.5 6.5 C 3.5 5.4 4.4 4.5 5.5 4.5 L 9 4.5 L 11.2 7 L 18.5 7 C 19.6 7 20.5 7.9 20.5 9 L 20.5 17 C 20.5 18.1 19.6 19 18.5 19 L 5.5 19 C 4.4 19 3.5 18.1 3.5 17 L 3.5 8",
        CARPETA_LLENA = "F M 2.5 7 C 2.5 5.3 3.8 4 5.5 4 L 9 4 L 11.4 6.5 L 18.5 6.5 C 20.2 6.5 21.5 7.8 21.5 9.5 L 21.5 16.5 C 21.5 18.2 20.2 19.5 18.5 19.5 L 5.5 19.5 C 3.8 19.5 2.5 18.2 2.5 16.5 Z",
        CALEX = "M 12 3.5 C 12.6 8.6 15.4 11.4 20.5 12 C 15.4 12.6 12.6 15.4 12 20.5 C 11.4 15.4 8.6 12.6 3.5 12 C 8.6 11.4 11.4 8.6 12 3.5 Z",
        AJUSTES = "M 4 7 L 11 7 M 17 7 L 20 7 O 14 7 2.6 M 4 17 L 7 17 M 13 17 L 20 17 O 10 17 2.6",
        PLAY = "F M 7.5 4.6 C 7.5 3.6 8.6 3 9.4 3.5 L 20 10.9 C 20.8 11.4 20.8 12.6 20 13.1 L 9.4 20.5 C 8.6 21 7.5 20.4 7.5 19.4 Z",
        PAUSA = "F R 6 4 4.2 16 1.3 R 13.8 4 4.2 16 1.3",
        SIGUE = "F M 3 6.6 C 3 5.8 3.9 5.4 4.5 5.8 L 11.6 11.2 C 12.1 11.6 12.1 12.4 11.6 12.8 L 4.5 18.2 C 3.9 18.6 3 18.2 3 17.4 Z M 12 6.6 C 12 5.8 12.9 5.4 13.5 5.8 L 20.6 11.2 C 21.1 11.6 21.1 12.4 20.6 12.8 L 13.5 18.2 C 12.9 18.6 12 18.2 12 17.4 Z",
        ANTES = "F M 21 6.6 C 21 5.8 20.1 5.4 19.5 5.8 L 12.4 11.2 C 11.9 11.6 11.9 12.4 12.4 12.8 L 19.5 18.2 C 20.1 18.6 21 18.2 21 17.4 Z M 12 6.6 C 12 5.8 11.1 5.4 10.5 5.8 L 3.4 11.2 C 2.9 11.6 2.9 12.4 3.4 12.8 L 10.5 18.2 C 11.1 18.6 12 18.2 12 17.4 Z",
        BUSCAR = "O 10.8 10.8 6.3 M 15.5 15.5 L 20 20",
        CAMARA = "M 3.5 9 C 3.5 7.9 4.4 7 5.5 7 L 8 7 L 9.5 4.8 L 14.5 4.8 L 16 7 L 18.5 7 C 19.6 7 20.5 7.9 20.5 9 L 20.5 17 C 20.5 18.1 19.6 19 18.5 19 L 5.5 19 C 4.4 19 3.5 18.1 3.5 17 Z O 12 12.8 3.4",
        PODER = "M 12 3.5 L 12 11 M 7.2 6.6 C 3.6 9.4 3.9 15 7.6 17.8 C 10.2 19.8 13.8 19.8 16.4 17.8 C 20.1 15 20.4 9.4 16.8 6.6",
        PC = "R 3 4 18 12 2.5 M 9 20 L 15 20 M 12 16 L 12 20",
        LETRA = "M 4 19 L 9.5 5 L 15 19 M 6.2 14 L 12.8 14 M 17 19 L 17 10 M 15 10 L 20 10",
        RAPIDO = "F R 3.5 3.5 7.5 7.5 2.2 R 13 3.5 7.5 7.5 2.2 R 3.5 13 7.5 7.5 2.2 R 13 13 7.5 7.5 2.2",
        MIC = "R 9 3 6 11 3 M 5.5 11.5 C 5.5 15.4 8.4 18 12 18 C 15.6 18 18.5 15.4 18.5 11.5 M 12 18 L 12 21",
        SUBE = "M 12 19.5 L 12 5 M 5.8 11 L 12 4.8 L 18.2 11",
        PARAR = "F R 6.5 6.5 11 11 2.2",
        MAS = "M 12 5 L 12 19 M 5 12 L 19 12",
        PUNTOS = "F O 5.5 12 1.7 O 12 12 1.7 O 18.5 12 1.7",
        ATRAS = "M 14.8 5 L 8 12 L 14.8 19",
        FLECHA = "M 9.2 5 L 16 12 L 9.2 19",
        TILDE = "M 5 12.8 L 10 17.6 L 19 6.8",
        EQUIS = "M 6.5 6.5 L 17.5 17.5 M 17.5 6.5 L 6.5 17.5",
        LAPIZ = "M 19.5 13 L 19.5 17.5 C 19.5 18.6 18.6 19.5 17.5 19.5 L 6.5 19.5 C 5.4 19.5 4.5 18.6 4.5 17.5 L 4.5 6.5 C 4.5 5.4 5.4 4.5 6.5 4.5 L 11 4.5 M 10 14 L 10.6 11.2 L 18 3.8 L 20.2 6 L 12.8 13.4 Z",
        HOJA = "M 6 5.5 C 6 4.4 6.9 3.5 8 3.5 L 13.5 3.5 L 18 8 L 18 18.5 C 18 19.6 17.1 20.5 16 20.5 L 8 20.5 C 6.9 20.5 6 19.6 6 18.5 Z M 13.2 3.8 L 13.2 8.3 L 17.7 8.3",
        FOTO = "R 3.5 4.5 17 15 3 O 8.5 9.5 1.5 M 4 17 L 9.5 12.8 L 13 15.5 L 16 13 L 20 16.5",
        VIDEO = "R 3 6 12.5 12 3 M 15.5 11 L 21 8 L 21 16 L 15.5 13",
        ZIP = "R 5 3.5 14 17 3 M 12 4 L 12 6 M 12 8 L 12 10 M 12 12 L 12 13 R 10.5 14 3 3.5 1",
        APP = "R 4 4 6.8 6.8 2 R 13.2 4 6.8 6.8 2 R 4 13.2 6.8 6.8 2 R 13.2 13.2 6.8 6.8 2",
        SOL = "O 12 12 4 M 12 3 L 12 5 M 12 19 L 12 21 M 3 12 L 5 12 M 19 12 L 21 12 M 5.6 5.6 L 7 7 M 17 17 L 18.4 18.4 M 18.4 5.6 L 17 7 M 7 17 L 5.6 18.4",
        LUNA = "M 19.5 14.5 C 13 16.5 7.5 11 9.5 4.5 C 1.5 7.5 3 20.5 12 20.5 C 15.5 20.5 18.5 18 19.5 14.5 Z",
        NUBE = "M 7 18.5 C 2.5 18.5 2.5 12 7 12 C 7.5 5.5 16 5.5 17 11 C 22 11 22 18.5 17 18.5 Z",
        LLUVIA = "M 7 14.5 C 2.5 14.5 2.5 8.5 7 8.5 C 7.5 2.5 16 2.5 17 7.5 C 22 7.5 22 14.5 17 14.5 Z M 8 18 L 7 21 M 12.5 18 L 11.5 21 M 17 18 L 16 21",
        NIEVE = "M 7 14.5 C 2.5 14.5 2.5 8.5 7 8.5 C 7.5 2.5 16 2.5 17 7.5 C 22 7.5 22 14.5 17 14.5 Z M 8 19.5 L 8 19.6 M 12 19.5 L 12 19.6 M 16 19.5 L 16 19.6",
        TORMENTA = "M 7 14.5 C 2.5 14.5 2.5 8.5 7 8.5 C 7.5 2.5 16 2.5 17 7.5 C 22 7.5 22 14.5 17 14.5 Z M 13 13 L 10.5 17.5 L 14 17.5 L 11.5 22",
        REPETIR = "M 4 11 L 4 10 C 4 7.8 5.8 6 8 6 L 19 6 M 16 3 L 19 6 L 16 9 M 20 13 L 20 14 C 20 16.2 18.2 18 16 18 L 5 18 M 8 15 L 5 18 L 8 21",
        LISTA = "M 4 6 L 15 6 M 4 11 L 13 11 M 4 16 L 10 16 O 16 17.5 2.3 M 18.3 17.5 L 18.3 9 L 21 8",
        BT = "M 6.8 7.5 L 17 16.4 L 12 20.8 L 12 3.2 L 17 7.6 L 6.8 16.5";

    static String tipo(String nombre, boolean carpeta) {
        if (carpeta) return CARPETA_LLENA;
        switch (Filtro.tipo(nombre)) {
            case "imagen": return FOTO;
            case "video": return VIDEO;
            case "audio": return MUSICA;
            case "comprimido": return ZIP;
            case "apk": return APP;
            default: return HOJA;
        }
    }

    private final Path forma = new Path();
    private final Paint pincel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int lado, color;

    Icono(Context c, String d, int color, float tamano) {
        lado = Estilo.dp(c, tamano);
        this.color = color;
        String[] t = d.split(" ");
        int i = 0;
        boolean lleno = t[0].equals("F");
        if (lleno) i = 1;
        while (i < t.length) {
            String o = t[i++];
            float[] a = new float[o.equals("C") ? 6 : o.equals("R") ? 5 : o.equals("O") ? 3 : o.equals("Z") ? 0 : 2];
            for (int k = 0; k < a.length; k++) a[k] = Float.parseFloat(t[i++]);
            switch (o) {
                case "M": forma.moveTo(a[0], a[1]); break;
                case "L": forma.lineTo(a[0], a[1]); break;
                case "C": forma.cubicTo(a[0], a[1], a[2], a[3], a[4], a[5]); break;
                case "O": forma.addCircle(a[0], a[1], a[2], Path.Direction.CW); break;
                case "R": forma.addRoundRect(a[0], a[1], a[0] + a[2], a[1] + a[3], a[4], a[4], Path.Direction.CW); break;
                default: forma.close();
            }
        }
        pincel.setStyle(lleno ? Paint.Style.FILL : Paint.Style.STROKE);
        pincel.setStrokeWidth(1.9f);
        pincel.setStrokeCap(Paint.Cap.ROUND);
        pincel.setStrokeJoin(Paint.Join.ROUND);
    }

    static ImageView vista(Context c, String d, int color, float tamano) {
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setImageDrawable(new Icono(c, d, color, tamano));
        return v;
    }

    @Override public void draw(Canvas c) {
        pincel.setColor(Estilo.color(color));
        c.save();
        c.translate(getBounds().left, getBounds().top);
        c.scale(getBounds().width() / 24f, getBounds().height() / 24f);
        c.drawPath(forma, pincel);
        c.restore();
    }

    @Override public int getIntrinsicWidth() { return lado; }
    @Override public int getIntrinsicHeight() { return lado; }
    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { pincel.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
