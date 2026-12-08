package ar.calex.desk;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * El robot, con volumen, brillos y sombras. Son formas, no imágenes: se ve nítido en cualquier pantalla, 4K incluida.
 * Se dibuja alrededor del cero; mide unas 180 × 120 unidades.
 */
final class Robot {
    static final int OJO = 0, ARCO = 1, LINEA = 2, CORAZON = 3, EQUIS = 4, ESTRELLA = 5, ESPIRAL = 6, APRETADO = 7;
    static final int SONRISA = 0, RECTA = 1, O = 2, RISA = 3, TRISTE = 4, SILBIDO = 5, DIENTES = 6, GATO = 7, BOSTEZO = 8, CHICA = 9;

    /** Lo que sale volando del robot. */
    static final int NOTA = 0, ZETA = 1, CORAZONCITO = 2, GOTA = 3, BICHO = 4, CHISPA = 5, PREGUNTA = 6, EXCLAMA = 7;

    float giro, cabeceo, miraX, miraY, rubor = 1, abre = 1, gordo, antena, luz, t;
    int ojoI, ojoD, boca, ceja;
    boolean cachetes, auriculares;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), l = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int tono, claro, metal, oscuro, vidrio, vidrio2, brillo;
    private Shader sCasco, sVidrio, sOreja, sOjo, sBola, sBorde, sHalo, sHaloBola, sRubor, sReflejo, sPiso, sCanto,
        sLado, sTapa, sAura, sSombraVisor, sCantoAbajo;

    Robot() {
        l.setStyle(Paint.Style.STROKE);
        l.setStrokeCap(Paint.Cap.ROUND);
        l.setStrokeJoin(Paint.Join.ROUND);
    }

    private static int m(int a, int b, float k) {
        int r = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) {
            int x = a >> s & 255, y = b >> s & 255;
            r |= Math.round(x + (y - x) * k) << s;
        }
        return r;
    }

    private static int a(int c, int alfa) { return c & 0xFFFFFF | alfa << 24; }

    void color(int c) {
        if (c == tono) return;
        tono = c;
        claro = m(0xFFFFFFFF, c, 0.22f);
        metal = m(0xFFA7AEBE, c, 0.40f);
        oscuro = m(0xFF262A38, c, 0.20f);
        vidrio = m(0xFF04050A, c, 0.05f);
        vidrio2 = m(0xFF1B2030, c, 0.16f);
        brillo = m(c, 0xFFFFFFFF, 0.72f);
        Shader.TileMode q = Shader.TileMode.CLAMP;
        sCasco = new LinearGradient(0, -46, 0, 50, new int[] { claro, metal, m(metal, oscuro, 0.55f), oscuro }, new float[] { 0, 0.38f, 0.74f, 1 }, q);
        sBorde = new LinearGradient(0, -44, 0, 20, new int[] { 0xE0FFFFFF, 0x00FFFFFF }, null, q);
        sVidrio = new LinearGradient(0, -30, 0, 38, new int[] { vidrio2, vidrio, vidrio }, new float[] { 0, 0.5f, 1 }, q);
        sOreja = new LinearGradient(0, -18, 0, 20, new int[] { m(metal, claro, 0.4f), m(metal, oscuro, 0.5f), oscuro }, null, q);
        sOjo = new LinearGradient(0, -17, 0, 17, new int[] { brillo, c, m(c, 0xFF000000, 0.22f) }, null, q);
        sHalo = new RadialGradient(0, 0, 33, new int[] { a(c, 88), a(c, 40), a(c, 0) }, new float[] { 0, 0.5f, 1 }, q);
        sHaloBola = new RadialGradient(0, 0, 15, new int[] { a(c, 150), a(c, 0) }, null, q);
        sRubor = new RadialGradient(0, 0, 9, new int[] { 0xB0FF6F91, 0x00FF6F91 }, null, q);
        sReflejo = new LinearGradient(0, -31, 0, 39, new int[] { 0x2EFFFFFF, 0x05FFFFFF }, null, q);
        sCanto = new LinearGradient(0, -10, 0, 43, new int[] { 0x00FFFFFF, 0xA0FFFFFF }, null, q);
        sPiso = new LinearGradient(0, 24, 0, 48, new int[] { a(c, 0), a(c, 95) }, null, q);
        sBola = new RadialGradient(-2, -2, 9, new int[] { 0xFFFFFFFF, c, m(c, 0xFF000000, 0.45f) }, new float[] { 0, 0.45f, 1 }, q);
        sLado = new LinearGradient(-78, 0, 78, 0, new int[] { a(oscuro, 130), a(oscuro, 0), a(oscuro, 0), a(oscuro, 130) },
            new float[] { 0, 0.22f, 0.78f, 1 }, q);
        sTapa = new LinearGradient(0, -44, 0, -33, new int[] { 0x38FFFFFF, 0x00FFFFFF }, null, q);
        sAura = new RadialGradient(0, 6, 132, new int[] { a(c, 42), a(c, 14), a(c, 0) }, new float[] { 0, 0.55f, 1 }, q);
        sSombraVisor = new LinearGradient(0, -31, 0, -12, new int[] { 0x5A000000, 0x00000000 }, null, q);
        sCantoAbajo = new LinearGradient(0, 30, 0, 39, new int[] { 0x00000000, 0x3CFFFFFF }, null, q);
    }

    private void lleno(Shader s, int c) {
        p.setShader(s);
        p.setColor(c);
    }

    void dibujar(Canvas c) {
        float g = Math.max(-1, Math.min(1, giro)), b = Math.max(-1, Math.min(1, cabeceo));
        lleno(sAura, 0xFF000000); // resplandor del color sobre el fondo
        c.drawCircle(0, 6, 130, p);
        // antena
        float ax = -g * 7 + antena;
        l.setShader(null);
        l.setStrokeWidth(4);
        l.setColor(oscuro);
        c.drawLine(-g * 5, -42, ax, -58, l);
        l.setStrokeWidth(1);
        l.setColor(metal);
        c.drawLine(-g * 5 - 1, -42, ax - 1, -58, l);
        c.save();
        c.translate(ax, -62);
        c.save();
        c.scale(0.8f + 0.5f * luz, 0.8f + 0.5f * luz);
        lleno(sHaloBola, 0xFF000000);
        c.drawCircle(0, 0, 15, p);
        c.restore();
        lleno(sBola, 0xFF000000);
        c.drawCircle(0, 0, 6, p);
        c.restore();
        // orejas: se esconde la del lado hacia el que no mira
        for (int s = -1; s <= 1; s += 2) {
            float x = s * 80 - g * 9;
            lleno(sOreja, 0xFF000000);
            c.drawRoundRect(x - 9, -18, x + 9, 21, 7, 7, p);
            lleno(null, a(tono, 210));
            c.drawRoundRect(x + s * 6 - 1.5f, -8, x + s * 6 + 1.5f, 11, 1.5f, 1.5f, p);
        }
        // casco
        lleno(sCasco, 0xFF000000);
        c.drawRoundRect(-78, -44, 78, 50, 40, 40, p);
        Path casco = new Path();
        casco.addRoundRect(-78, -44, 78, 50, 40, 40, Path.Direction.CW);
        c.save();
        c.clipPath(casco);
        lleno(sLado, 0xFF000000); // los costados se hunden
        c.drawRect(-78, -44, 78, 50, p);
        lleno(sTapa, 0xFF000000); // luz que pega arriba
        c.drawRect(-78, -44, 78, -33, p);
        c.restore();
        l.setShader(sBorde);
        l.setStrokeWidth(2);
        l.setColor(0xFF000000);
        c.drawRoundRect(-75, -41, 75, 47, 37, 37, l);
        l.setShader(sPiso); // luz que sube desde el escritorio
        l.setStrokeWidth(2.4f);
        c.drawRoundRect(-75.5f, -41, 75.5f, 47.5f, 37.5f, 37.5f, l);
        l.setShader(null);
        lleno(null, 0x66FFFFFF);
        c.drawRoundRect(-50 - g * 8, -40, -14 - g * 8, -36, 2, 2, p);
        c.drawRoundRect(-9 - g * 8, -40, -3 - g * 8, -36, 2, 2, p);
        for (int s = -1; s <= 1; s += 2) { // tornillos
            lleno(null, a(oscuro, 190));
            c.drawCircle(s * 70 - g * 3, 3, 2.1f, p);
            lleno(null, 0x55FFFFFF);
            c.drawCircle(s * 70 - g * 3, 3.6f, 1.1f, p);
        }
        // visor: se corre más que el casco y da sensación de volumen
        c.save();
        c.translate(g * 8, 1 + b * 4);
        lleno(null, 0x36000000); // penumbra ancha: el visor está hundido
        c.drawRoundRect(-70, -39, 70, 47, 33, 33, p);
        lleno(null, 0x70000000);
        c.drawRoundRect(-65, -34, 65, 42, 30, 30, p);
        l.setShader(sCanto);
        l.setStrokeWidth(1.2f);
        c.drawRoundRect(-65.4f, -34.4f, 65.4f, 42.4f, 30.4f, 30.4f, l);
        l.setShader(null);
        lleno(sVidrio, 0xFF000000);
        c.drawRoundRect(-62, -31, 62, 39, 27, 27, p);
        Path v = new Path();
        v.addRoundRect(-62, -31, 62, 39, 27, 27, Path.Direction.CW);
        c.save();
        c.clipPath(v);
        c.save();
        c.translate(g * 6 + miraX * 1.5f, b * 3 + miraY * 1.2f);
        ojo(c, -1, ojoI, g);
        ojo(c, 1, ojoD, g);
        if (cachetes) {
            for (int s = -1; s <= 1; s += 2) {
                c.save();
                c.translate(s * 44, 17);
                c.scale(rubor, 0.6f * rubor);
                lleno(sRubor, 0xFF000000);
                c.drawCircle(0, 0, 9, p);
                c.restore();
            }
        }
        c.translate(0, 23);
        boca(c);
        c.restore();
        lleno(sSombraVisor, 0xFF000000); // el borde de arriba del vidrio se oscurece
        c.drawRect(-62, -31, 62, -10, p);
        lleno(sCantoAbajo, 0xFF000000); // y abajo entra un reflejo tenue
        c.drawRect(-62, 30, 62, 39, p);
        Path r = new Path(); // reflejo del vidrio
        r.moveTo(-44 - g * 10, -31);
        r.lineTo(-14 - g * 10, -31);
        r.lineTo(-44 - g * 10, 39);
        r.lineTo(-74 - g * 10, 39);
        r.close();
        lleno(sReflejo, 0xFF000000);
        c.drawPath(r, p);
        c.restore();
        c.restore();
        if (auriculares) auriculares(c, g);
    }

    private void auriculares(Canvas c, float g) {
        int d = m(tono, 0xFF000000, 0.55f);
        Path v = new Path();
        v.moveTo(-81 - g * 9, 0);
        v.cubicTo(-82 - g * 6, -32, -62 - g * 3, -48, -34 - g * 3, -48);
        v.lineTo(34 - g * 3, -48);
        v.cubicTo(62 - g * 3, -48, 82 - g * 6, -32, 81 - g * 9, 0);
        l.setStrokeWidth(8);
        l.setColor(d);
        c.drawPath(v, l);
        l.setStrokeWidth(1.6f);
        l.setColor(m(tono, 0xFFFFFFFF, 0.3f));
        c.drawLine(-34 - g * 3, -50.4f, 34 - g * 3, -50.4f, l);
        for (int s = -1; s <= 1; s += 2) {
            float x = s * 81 - g * 9;
            lleno(null, d);
            c.drawRoundRect(x - 12, -24, x + 12, 29, 10, 10, p);
            lleno(sOjo, 0xFF000000);
            c.drawRoundRect(x + s * 2 - 8, -17, x + s * 2 + 8, 22, 7, 7, p);
        }
    }

    private void ojo(Canvas c, int s, int tipo, float g) {
        c.save();
        c.translate(s * 27, -3);
        c.scale(1 - Math.max(0, s * g) * 0.24f, 1);
        l.setColor(tono);
        l.setStrokeWidth(5);
        Path r = new Path();
        switch (tipo) {
            case ARCO:
                c.drawArc(-12, -8, 12, 18, 198, 144, false, l);
                break;
            case LINEA:
                c.drawArc(-12, -10, 12, 8, 25, 130, false, l);
                break;
            case CORAZON:
                c.save();
                float k = 1 + 0.09f * (float) Math.sin(t * 9);
                c.scale(k, k);
                r.moveTo(0, 15);
                r.cubicTo(-26, -3, -14, -20, 0, -8);
                r.cubicTo(14, -20, 26, -3, 0, 15);
                lleno(null, 0xFFFF5C7F);
                c.drawPath(r, p);
                lleno(null, 0xB0FFFFFF);
                c.drawOval(-10, -10, -5, -5, p);
                c.restore();
                break;
            case EQUIS:
                c.drawLine(-9, -9, 9, 9, l);
                c.drawLine(9, -9, -9, 9, l);
                break;
            case ESTRELLA:
                c.save();
                c.rotate(12 * (float) Math.sin(t * 5));
                for (int i = 0; i < 10; i++) {
                    double a = Math.PI * i / 5 - Math.PI / 2, d = i % 2 == 0 ? 17 : 7.5;
                    if (i == 0) r.moveTo((float) (d * Math.cos(a)), (float) (d * Math.sin(a))); else r.lineTo((float) (d * Math.cos(a)), (float) (d * Math.sin(a)));
                }
                r.close();
                lleno(sOjo, 0xFF000000);
                c.drawPath(r, p);
                c.restore();
                break;
            case ESPIRAL:
                for (int i = 0; i <= 44; i++) {
                    double a = i * 0.36 - t * 7, d = i * 0.33;
                    if (i == 0) r.moveTo(0, 0); else r.lineTo((float) (d * Math.cos(a)), (float) (d * Math.sin(a)));
                }
                l.setStrokeWidth(2.6f);
                c.drawPath(r, l);
                break;
            case APRETADO:
                c.drawLine(-9 * -s, -9, 7 * -s, 0, l);
                c.drawLine(7 * -s, 0, -9 * -s, 9, l);
                break;
            default:
                float w = 11 + gordo, h = Math.max(1.6f, (16 + gordo) * Math.min(1.1f, abre)), y = (16 - Math.min(16, h)) * 0.25f;
                c.save(); // resplandor
                c.translate(0, y);
                c.scale(0.95f, Math.max(0.35f, Math.min(1.1f, (h + 14) / 28)));
                lleno(sHalo, 0xFF000000);
                c.drawCircle(0, 0, 33, p);
                c.restore();
                if (ceja != 0) { // párpado inclinado: hacia la nariz si está enojado
                    r.moveTo(-s * 22, ceja > 0 ? 1 : -21);
                    r.lineTo(s * 22, ceja > 0 ? -21 : 1);
                    r.lineTo(s * 22, 30);
                    r.lineTo(-s * 22, 30);
                    r.close();
                    c.clipPath(r);
                }
                lleno(sOjo, 0xFF000000);
                c.drawRoundRect(-w, y - h, w, y + h, w * 0.92f, Math.min(w, h) * 0.92f, p);
                if (h > 8) {
                    lleno(null, 0xF0FFFFFF);
                    c.drawOval(-6 + miraX * 0.5f, y - h * 0.62f, 1 + miraX * 0.5f, y - h * 0.62f + 8, p);
                    lleno(null, 0x70FFFFFF);
                    c.drawOval(3, y + h * 0.35f, 7, y + h * 0.35f + 4, p);
                }
        }
        c.restore();
    }

    private void boca(Canvas c) {
        l.setColor(m(tono, 0xFFFFFFFF, 0.15f));
        l.setStrokeWidth(3.4f);
        lleno(null, m(tono, 0xFFFFFFFF, 0.15f));
        Path r = new Path();
        switch (boca) {
            case RECTA: c.drawLine(-6, 0, 6, 0, l); break;
            case O: c.drawOval(-5, -5, 5, 6, l); break;
            case RISA:
            case BOSTEZO:
                if (boca == RISA) {
                    r.moveTo(-13, -5);
                    r.lineTo(13, -5);
                    r.cubicTo(12, 12, -12, 12, -13, -5);
                    r.close();
                } else r.addRoundRect(-10, -9, 10, 11, 10, 10, Path.Direction.CW);
                c.drawPath(r, p);
                c.save();
                c.clipPath(r);
                lleno(null, 0xFFFF6F85);
                c.drawOval(-8, 2, 8, 16, p);
                c.restore();
                break;
            case TRISTE: c.drawArc(-9, -2, 9, 12, 205, 130, false, l); break;
            case SILBIDO: c.drawOval(-3, -3, 3, 3, l); break;
            case DIENTES:
                c.drawRoundRect(-12, -5, 12, 6, 3, 3, p);
                l.setColor(vidrio);
                l.setStrokeWidth(1.4f);
                c.drawLine(-12, 0.5f, 12, 0.5f, l);
                for (int i = -6; i <= 6; i += 6) c.drawLine(i, -5, i, 6, l);
                break;
            case GATO:
                c.drawArc(-10, -7, 0, 4, 10, 160, false, l);
                c.drawArc(0, -7, 10, 4, 10, 160, false, l);
                break;
            case CHICA: c.drawOval(-5, -3, 5, 4, p); break;
            default: c.drawArc(-10, -10, 10, 6, 25, 130, false, l);
        }
    }

    /** Dibuja un objeto de unas 14 unidades, centrado en el cero. */
    void cosa(Canvas c, int que, float alfa) {
        int k = a(que == BICHO ? 0xFFFFFFFF : que == CORAZONCITO ? 0xFFFF6F91 : tono, Math.round(255 * alfa));
        lleno(null, k);
        l.setShader(null);
        l.setColor(k);
        l.setStrokeWidth(2.2f);
        Path r = new Path();
        switch (que) {
            case NOTA:
                c.drawOval(-7, 3, -1, 8, p);
                c.drawOval(2, 1, 8, 6, p);
                c.drawLine(-2, 5, -2, -6, l);
                c.drawLine(7, 3, 7, -8, l);
                l.setStrokeWidth(3.4f);
                c.drawLine(-2, -5.6f, 7, -7.6f, l);
                break;
            case ZETA:
                r.moveTo(-5, -6);
                r.lineTo(5, -6);
                r.lineTo(-5, 6);
                r.lineTo(5, 6);
                c.drawPath(r, l);
                break;
            case CORAZONCITO:
                r.moveTo(0, 7);
                r.cubicTo(-13, -2, -7, -10, 0, -4);
                r.cubicTo(7, -10, 13, -2, 0, 7);
                c.drawPath(r, p);
                break;
            case GOTA:
                r.moveTo(0, -8);
                r.cubicTo(2, -3, 5, 0, 5, 3);
                r.cubicTo(5, 9, -5, 9, -5, 3);
                r.cubicTo(-5, 0, -2, -3, 0, -8);
                c.drawPath(r, p);
                break;
            case BICHO:
                lleno(null, a(0xFFFFFFFF, 130));
                float v = 2 * (float) Math.sin(t * 60);
                c.drawOval(-6, -6 - v, -0.5f, -0.5f, p);
                c.drawOval(0.5f, -6 + v, 6, -0.5f, p);
                lleno(null, k);
                c.drawOval(-2, -2, 2, 5, p);
                break;
            case CHISPA:
                r.moveTo(0, -7);
                r.cubicTo(0.8f, -1.6f, 1.6f, -0.8f, 7, 0);
                r.cubicTo(1.6f, 0.8f, 0.8f, 1.6f, 0, 7);
                r.cubicTo(-0.8f, 1.6f, -1.6f, 0.8f, -7, 0);
                r.cubicTo(-1.6f, -0.8f, -0.8f, -1.6f, 0, -7);
                c.drawPath(r, p);
                break;
            case PREGUNTA:
                l.setStrokeWidth(3);
                r.moveTo(-4.5f, -5);
                r.cubicTo(-4, -11, 5, -11, 5, -5);
                r.cubicTo(5, -1, 0, -1, 0, 3.5f);
                c.drawPath(r, l);
                c.drawCircle(0, 9, 2, p);
                break;
            default:
                l.setStrokeWidth(3.4f);
                c.drawLine(0, -9, 0, 3, l);
                c.drawCircle(0, 8.6f, 2.1f, p);
        }
    }
}
