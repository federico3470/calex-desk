package ar.calex.desk;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

/**
 * Aspecto de iOS en oscuro. Los colores ACENTO, TARJETA… no son fijos: son papeles que se resuelven al dibujar,
 * así toda la app cambia junta con la tapa de la canción (o con el color elegido en Ajustes si no suena nada).
 */
final class Estilo {
    static final int ACENTO = 1, TARJETA = 2, TARJETA2 = 3, TARJETA3 = 4, FONDO = 5, SOBRE = 6, SUAVE = 7;
    static final int TEXTO = 0xFFFFFFFF, TEXTO2 = 0xA6EBEBF5, TEXTO3 = 0x70EBEBF5, VERDE = 0xFF30D158, ROJO = 0xFFFF6961, NADA = 0;

    private static final Typeface NORMAL = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface MEDIA = Typeface.create(NORMAL, 600, false), FUERTE = Typeface.create(NORMAL, 700, false);
    private static int acento = 0xFFF2E6CE, meta;
    /** Vidrio líquido: tarjetas translúcidas con brillo en el borde. Se puede apagar en Ajustes. */
    static boolean vidrio = true;
    private static ValueAnimator cambio;

    static int color(int c) {
        switch (c) {
            case ACENTO: return acento;
            case FONDO: return mezcla(0xFF000000, acento, 0.055f);
            case TARJETA: return mezcla(0xFF1C1C1E, acento, 0.085f);
            case TARJETA2: return mezcla(0xFF2C2C2E, acento, 0.11f);
            case TARJETA3: return mezcla(0xFF3D3D40, acento, 0.14f);
            case SOBRE: return Color.luminance(acento) > 0.36f ? 0xFF111113 : 0xFFFFFFFF;
            case SUAVE: return (acento & 0xFFFFFF) | 0x33000000;
            default: return c;
        }
    }

    static int mezcla(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
            Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
            Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** Pasa de un color a otro en toda la pantalla. */
    static void tenir(View raiz, int nuevo) {
        if (nuevo == meta) return;
        meta = nuevo;
        if (cambio != null) cambio.cancel();
        int desde = acento;
        cambio = ValueAnimator.ofFloat(0, 1).setDuration(650);
        cambio.setInterpolator(new PathInterpolator(0.32f, 0.72f, 0, 1));
        cambio.addUpdateListener(a -> {
            float k = (float) a.getAnimatedValue();
            acento = mezcla(desde, nuevo, k);
            repintar(raiz, a.getAnimatedFraction() >= 1);
        });
        cambio.start();
    }

    /** Mientras cambia solo se repinta lo que está a la vista; al terminar, todo. */
    static void repintar(View v, boolean todo) {
        if (!todo && v.getVisibility() != View.VISIBLE) return;
        if (v instanceof TextView && v.getTag(R.id.papel) != null) ((TextView) v).setTextColor(color((int) v.getTag(R.id.papel)));
        if (v.getBackground() != null) v.getBackground().invalidateSelf();
        v.invalidate();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) repintar(((ViewGroup) v).getChildAt(i), todo);
    }

    /** El color más vivo de la tapa, aclarado lo necesario para leerse sobre negro. */
    static int deTapa(Bitmap tapa) {
        Bitmap b = Bitmap.createScaledBitmap(tapa, 24, 24, true);
        if (b.getConfig() == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false);
        int[] p = new int[576];
        b.getPixels(p, 0, 24, 0, 0, 24, 24);
        return vivo(p);
    }

    static int vivo(int[] pixeles) {
        float[] peso = new float[24], sat = new float[24], hsv = new float[3];
        float x = 0;
        for (int c : pixeles) {
            Color.colorToHSV(c, hsv);
            float w = hsv[1] * hsv[1] * hsv[2];
            if (hsv[1] < 0.18f || hsv[2] < 0.15f) continue;
            int k = Math.min(23, (int) (hsv[0] / 15));
            peso[k] += w;
            sat[k] += w * hsv[1];
            x += w;
        }
        if (x < pixeles.length * 0.012f) return 0xFFE9E9EE; // tapa en blanco y negro
        int mejor = 0;
        for (int k = 1; k < 24; k++) if (peso[k] > peso[mejor]) mejor = k;
        hsv[0] = mejor * 15 + 7.5f;
        hsv[1] = Math.max(0.35f, Math.min(0.72f, sat[mejor] / peso[mejor]));
        hsv[2] = 1;
        int c = Color.HSVToColor(hsv);
        while (Color.luminance(c) < 0.30f && hsv[1] > 0.1f) { hsv[1] -= 0.04f; c = Color.HSVToColor(hsv); }
        return c;
    }

    static int dp(Context c, float n) { return Math.round(n * c.getResources().getDisplayMetrics().density); }

    static TextView texto(Context c, CharSequence s, float tam, int color, int peso) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(tam);
        colorear(t, color);
        t.setTypeface(peso >= 700 ? FUERTE : peso >= 600 ? MEDIA : NORMAL);
        t.setLetterSpacing(tam >= 24 ? -0.022f : -0.01f);
        return t;
    }

    static void colorear(TextView t, int color) {
        t.setTag(R.id.papel, color > 0 && color < 10 ? color : null);
        t.setTextColor(color(color));
    }

    static TextView unaLinea(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    /** Esquina continua como la de iOS, no un arco de círculo. */
    static Path esquina(float w, float h, float r) {
        Path p = new Path();
        float m = Math.min(w, h) / 2;
        if (r * 1.5287f > m) {
            p.addRoundRect(0, 0, w, h, Math.min(r, m), Math.min(r, m), Path.Direction.CW);
            return p;
        }
        float a = 1.52866f * r, b = 1.08849f * r, c = 0.86841f * r, d = 0.63149f * r, e = 0.07491f * r, f = 0.37282f * r, g = 0.16906f * r;
        p.moveTo(a, 0);
        p.lineTo(w - a, 0);
        p.cubicTo(w - b, 0, w - c, 0, w - d, e);
        p.cubicTo(w - f, g, w - g, f, w - e, d);
        p.cubicTo(w, c, w, b, w, a);
        p.lineTo(w, h - a);
        p.cubicTo(w, h - b, w, h - c, w - e, h - d);
        p.cubicTo(w - g, h - f, w - f, h - g, w - d, h - e);
        p.cubicTo(w - c, h, w - b, h, w - a, h);
        p.lineTo(a, h);
        p.cubicTo(b, h, c, h, d, h - e);
        p.cubicTo(f, h - g, g, h - f, e, h - d);
        p.cubicTo(0, h - c, 0, h - b, 0, h - a);
        p.lineTo(0, a);
        p.cubicTo(0, b, 0, c, e, d);
        p.cubicTo(g, f, f, g, d, e);
        p.cubicTo(c, 0, b, 0, a, 0);
        p.close();
        return p;
    }

    static Drawable fondo(Context c, int color, float radio) { return new Fondo(color, color, dp(c, radio)); }

    /** Para filas: se enciende al tocarla. */
    static Drawable fila(Context c, int normal, int tocada, float radio) { return new Fondo(normal, tocada, dp(c, radio)); }

    /** Grano finísimo en mosaico: le da cuerpo al vidrio sin ensuciar la lectura. */
    private static Bitmap grano;

    static Bitmap grano() {
        if (grano == null) {
            int s = 160, n = s * s;
            int[] px = new int[n];
            java.util.Random azar = new java.util.Random(11);
            for (int i = 0; i < n; i++) {
                int v = azar.nextInt(1000);
                if (v < 85) px[i] = 0x16FFFFFF;
                else if (v < 170) px[i] = 0x14000000;
            }
            grano = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            grano.setPixels(px, 0, s, 0, 0, s, s);
        }
        return grano;
    }

    static final class Fondo extends Drawable {
        private final Paint pincel = new Paint(Paint.ANTI_ALIAS_FLAG), borde = new Paint(Paint.ANTI_ALIAS_FLAG),
            luz = new Paint(Paint.ANTI_ALIAS_FLAG), sombra = new Paint(Paint.ANTI_ALIAS_FLAG), trama = new Paint();
        private final int normal, tocada;
        private final float d = android.content.res.Resources.getSystem().getDisplayMetrics().density;
        private final float radio;
        private boolean toca;
        private Path forma = new Path();
        private int visto = 0x7FFFFFFF, vistoAncho, vistoAlto;

        Fondo(int normal, int tocada, float radio) {
            this.normal = normal;
            this.tocada = tocada;
            this.radio = radio;
            trama.setShader(new android.graphics.BitmapShader(grano(), android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT));
        }

        @Override protected void onBoundsChange(Rect r) {
            forma = esquina(r.width(), r.height(), radio);
            forma.offset(r.left, r.top);
            if (r.height() <= 0) return;
            android.graphics.Shader.TileMode q = android.graphics.Shader.TileMode.CLAMP;
            // el brillo de arriba, el reflejo del borde y la sombra de abajo no dependen del tinte: se arman una vez
            borde.setStyle(Paint.Style.STROKE);
            borde.setStrokeWidth(Math.max(1, d));
            borde.setShader(new android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom,
                new int[] { 0x86FFFFFF, 0x16FFFFFF, 0x0AFFFFFF, 0x46FFFFFF }, new float[] { 0, 0.35f, 0.65f, 1 }, q));
            luz.setShader(new android.graphics.LinearGradient(0, r.top, 0, r.top + Math.min(r.height(), 140 * d),
                0x2EFFFFFF, 0x00FFFFFF, q));
            sombra.setShader(new android.graphics.LinearGradient(0, r.top + r.height() * 0.55f, 0, r.bottom,
                0x00000000, 0x2C000000, q));
        }

        /** Solo el relleno depende del tinte; se rearma cuando el color cambia (la animación lo cambia cada cuadro). */
        private void preparar(int k, int base, Rect r) {
            if (base == visto && r.width() == vistoAncho && r.height() == vistoAlto) return;
            visto = base;
            vistoAncho = r.width();
            vistoAlto = r.height();
            int l = r.left, t = r.top, an = r.width(), al = r.height();
            android.graphics.Shader.TileMode q = android.graphics.Shader.TileMode.CLAMP;
            if (k == FONDO) {
                // un resplandor suave arriba, como si la luz saliera del robot
                int a = color(ACENTO);
                pincel.setShader(new android.graphics.RadialGradient(l + an * 0.5f, t + al * 0.12f, (an + al) * 0.6f,
                    new int[] { mezcla(0xFF000000, a, 0.18f), mezcla(0xFF000000, a, 0.055f), 0xFF000000 },
                    new float[] { 0, 0.5f, 1 }, q));
            } else if (k == ACENTO) {
                pincel.setShader(new android.graphics.LinearGradient(l, t, l, r.bottom,
                    mezcla(base, 0xFFFFFFFF, 0.13f), mezcla(base, 0xFF000000, 0.06f), q));
            } else {
                pincel.setShader(null);
            }
        }

        @Override public boolean isStateful() { return normal != tocada; }
        @Override protected boolean onStateChange(int[] s) {
            boolean t = false;
            for (int x : s) t |= x == android.R.attr.state_pressed;
            if (t == toca) return false;
            toca = t;
            invalidateSelf();
            return true;
        }
        @Override public void draw(Canvas c) {
            int k = toca ? tocada : normal;
            if (k == NADA) return;
            Rect r = getBounds();
            if (r.width() <= 0 || r.height() <= 0) return;
            int base = color(k);
            preparar(k, base, r);
            if (k == FONDO) {
                c.drawRect(r, pincel);
                if (vidrio) c.drawRect(r, trama);
                return;
            }
            boolean cristal = vidrio && (k == TARJETA || k == TARJETA2 || k == TARJETA3);
            pincel.setColor(cristal ? (base & 0xFFFFFF) | (k == TARJETA ? 0xA6000000 : 0xB8000000) : base);
            c.drawPath(forma, pincel);
            if (cristal) {
                c.save();
                c.clipPath(forma);
                c.drawPath(forma, luz);
                c.drawPath(forma, sombra);
                c.drawPath(forma, trama);
                c.drawPath(forma, borde);
                c.restore();
            } else if (k == ACENTO) {
                c.save();
                c.clipPath(forma);
                c.drawPath(forma, luz);
                c.restore();
            }
        }
        @Override public void getOutline(Outline o) { o.setRoundRect(getBounds(), Math.min(radio, getBounds().height() / 2f)); }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { pincel.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Botón que se achica con un resorte mientras lo tocás. */
    static <T extends View> T boton(T v, Runnable accion) {
        Resorte r = new Resorte(0.28f, 0.72f, 0.001f, x -> { v.setScaleX(x); v.setScaleY(x); });
        r.x = r.meta = 1;
        v.setOnTouchListener((w, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) r.ir(0.91f);
            else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) r.ir(1);
            return false;
        });
        v.setOnClickListener(w -> { toque(w); accion.run(); });
        return v;
    }

    static void toque(View v) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); }
    static void golpe(View v) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); }
}
