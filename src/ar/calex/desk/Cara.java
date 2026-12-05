package ar.calex.desk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Le da vida al robot: gestos, mirada y parpadeo.
 * Cuando no se mueve nada no dibuja ningún cuadro.
 */
final class Cara extends View implements Choreographer.FrameCallback {
    /** Estado que viene de afuera. */
    static final int LIBRE = 0, ESCUCHA = 1, PIENSA = 2, HABLA = 3, BAILA = 4, DUERME = 5;
    /** Gestos sueltos. */
    static final int MIRAR = 0, GUINO = 1, RISA = 2, SORPRESA = 3, BOSTEZO = 4, CURIOSO = 5, MOSCA = 6, AMOR = 7, SILBAR = 8,
        ESTORNUDO = 9, MAREO = 10, ENOJO = 11, TRISTE = 12, FIESTA = 13, NO = 14, SI = 15, SALUDO = 16, DORMITA = 17, SONROJO = 18;
    private static final float[] DURA = { 2.6f, 1.2f, 2.4f, 1.6f, 3.2f, 2.8f, 7f, 2.6f, 4f, 2.6f, 3.2f, 2.6f, 3f, 3.4f, 1.6f, 1.4f, 2.6f, 5f, 4.2f };
    private static final int[] CALLADOS = { MIRAR, MIRAR, MIRAR, GUINO };
    private static final int[] SOLOS = { MIRAR, MIRAR, MIRAR, MIRAR, GUINO, RISA, BOSTEZO, CURIOSO, MOSCA, SILBAR, ESTORNUDO, SORPRESA, FIESTA, DORMITA };

    private static final int OJO = Robot.OJO, ARCO = Robot.ARCO, LINEA = Robot.LINEA, CORAZON = Robot.CORAZON, ESTRELLA = Robot.ESTRELLA, ESPIRAL = Robot.ESPIRAL, APRETADO = Robot.APRETADO;
    private static final int B_SONRISA = Robot.SONRISA, B_LINEA = Robot.RECTA, B_O = Robot.O, B_RISA = Robot.RISA, B_TRISTE = Robot.TRISTE, B_SILBIDO = Robot.SILBIDO, B_DIENTES = Robot.DIENTES, B_GATO = Robot.GATO, B_BOSTEZO = Robot.BOSTEZO, B_CHICA = Robot.CHICA;

    private static final int NOTA = Robot.NOTA, ZETA = Robot.ZETA, CORAZONCITO = Robot.CORAZONCITO, GOTA = Robot.GOTA, CHISPA = Robot.CHISPA, PREGUNTA = Robot.PREGUNTA, EXCLAMA = Robot.EXCLAMA;

    interface Oyente {
        void seMueve(boolean si);
        void hablar();
    }

    private static final class S { // resorte liviano
        float x, v, m;
        boolean paso(float dt, float w, float z) {
            for (int i = 0; i < 4; i++) { v += (-w * w * (x - m) - 2 * z * w * v) * dt / 4; x += v * dt / 4; }
            if (Math.abs(x - m) > 0.004f || Math.abs(v) > 0.03f) return true;
            x = m;
            v = 0;
            return false;
        }
    }

    private static final class Cosa {
        int d;
        float x, y, vx, vy, vida, total;
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Robot robot = new Robot();
    private boolean reloj = true;
    private final Random azar = new Random();
    private final S hx = new S(), hy = new S(), gx = new S(), gy = new S(), lado = new S(), abre = new S(), gordo = new S();
    private final List<Cosa> cosas = new ArrayList<>();
    private final Runnable despertar = this::arrancar;
    private final Oyente oyente;
    private final boolean conReloj;
    private int estado = LIBRE, gesto = -1, ojoI, ojoD, boca, ceja, toques;
    private float t, baseX, baseY, moscaX, moscaY;
    private boolean anda, mirando, cachetes, visible, largo;
    private long cuenta, antes, ultimoToque, proximoGesto, proximoParpadeo, finParpadeo, proximaCosa, proximaDeriva;
    private final Runnable apretado = () -> { largo = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); avisarHablar(); };

    Cara(Context c, boolean conReloj, Oyente o) {
        super(c);
        this.conReloj = conReloj;
        oyente = o;
        abre.x = abre.m = 1;
        setContentDescription("Cara del robot. Mantené apretado para hablar con Calex.");
    }

    private void avisarHablar() { if (oyente != null) oyente.hablar(); }

    void estado(int e) {
        if (estado == e) return;
        estado = e;
        gesto = -1;
        t = 0;
        arrancar();
    }

    int estado() { return estado; }

    void gesto(int g) {
        gesto = g;
        t = 0;
        cosas.clear();
        arrancar();
    }

    /** Hora en la que termina la cuenta regresiva; cero si no hay. */
    void cuenta(long fin) { cuenta = fin; arrancar(); invalidate(); }
    long cuenta() { return cuenta; }

    /** Solo se anima mientras la página está a la vista. */
    void mostrar(boolean si) {
        visible = si;
        reloj = Ajustes.de(getContext()).getBoolean("reloj", true);
        if (si) arrancar(); else parar();
    }

    private void arrancar() {
        removeCallbacks(despertar);
        if (anda || !visible || !isAttachedToWindow()) return;
        anda = true;
        antes = 0;
        if (oyente != null) oyente.seMueve(true);
        Choreographer.getInstance().postFrameCallback(this);
    }

    private void parar() {
        removeCallbacks(despertar);
        Choreographer.getInstance().removeFrameCallback(this);
        if (anda && oyente != null) oyente.seMueve(false);
        anda = false;
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (visible) arrancar(); }
    @Override protected void onDetachedFromWindow() { parar(); super.onDetachedFromWindow(); }

    @Override public void doFrame(long ns) {
        if (!anda) return;
        float dt = antes == 0 ? 1 / 90f : Math.min(0.05f, (ns - antes) / 1e9f);
        antes = ns;
        t += dt;
        long ya = System.currentTimeMillis();
        boolean sigue = pensar(ya);
        for (int i = cosas.size() - 1; i >= 0; i--) {
            Cosa c = cosas.get(i);
            c.vida -= dt;
            c.x += c.vx * dt;
            c.y += c.vy * dt;
            if (c.vida <= 0) cosas.remove(i);
        }
        boolean m = hx.paso(dt, 11, 0.72f) | hy.paso(dt, 11, 0.72f) | gx.paso(dt, 22, 0.9f) | gy.paso(dt, 22, 0.9f) | lado.paso(dt, 10, 0.6f) | abre.paso(dt, 46, 1) | gordo.paso(dt, 14, 0.5f);
        invalidate();
        if (estado == DUERME && gesto < 0) { // dormido respira despacio: alcanza con pocos cuadros
            parar();
            postDelayed(despertar, 50);
        } else if (sigue || m || !cosas.isEmpty() || mirando || ya < finParpadeo) {
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            parar();
            postDelayed(despertar, Math.max(30, Math.min(cuenta > ya ? 1000 : Long.MAX_VALUE, Math.min(suda ? proximaGota : Long.MAX_VALUE, Math.min(proximoGesto, proximoParpadeo)) - ya)));
        }
    }

    private void cara(int ojos, int b) { ojoI = ojoD = ojos; boca = b; }

    private void soltar(int d, float x, float y, float vx, float vy, float vida) {
        Cosa c = new Cosa();
        c.d = d; c.x = x; c.y = y; c.vx = vx; c.vy = vy; c.vida = c.total = vida;
        cosas.add(c);
    }

    private boolean cada(long ya, int ms) {
        if (ya < proximaCosa) return false;
        proximaCosa = ya + ms;
        return true;
    }

    private static float sen(float x) { return (float) Math.sin(x); }

    /** Decide la pose de este instante. Devuelve true si el gesto necesita seguir dibujando. */
    private boolean pensar(long ya) {
        cara(OJO, B_SONRISA);
        ceja = 0;
        cachetes = false;
        robot.rubor = 1;
        gordo.m = lado.m = 0;
        float ap = 1;
        boolean sigue = true;
        if (ya > proximaDeriva) { // cambia apenas de lugar para cuidar la pantalla OLED
            baseX = azar.nextInt(7) - 3;
            baseY = azar.nextInt(3) - 1;
            proximaDeriva = ya + 45000;
        }
        if (gesto < 0 && estado != LIBRE) {
            switch (estado) {
                case ESCUCHA:
                    boca = B_CHICA;
                    gordo.m = 1;
                    lado.m = 1.6f;
                    hx.m = baseX + sen(t * 1.3f);
                    hy.m = baseY;
                    gx.m = gy.m = 0;
                    break;
                case PIENSA:
                    boca = B_LINEA;
                    gx.m = 3 * sen(t * 1.1f);
                    gy.m = -3;
                    hx.m = baseX + 3 * sen(t * 1.1f);
                    hy.m = baseY - 1;
                    ap = 0.82f;
                    if (cada(ya, 1300)) soltar(CHISPA, 18 + azar.nextInt(8), -8, 1, -4, 1.4f);
                    break;
                case HABLA:
                    int f = (int) (t * 9);
                    boca = new int[] { B_CHICA, B_RISA, B_LINEA, B_O, B_RISA, B_CHICA, B_O }[(f * 7 + f / 3) % 7];
                    hx.m = baseX + 2 * sen(t * 1.7f);
                    hy.m = baseY + sen(t * 5);
                    gx.m = sen(t * 0.8f);
                    gy.m = 0;
                    break;
                case BAILA:
                    float golpe = t * 1.9f; // pulsos por segundo
                    boolean cierra = ((int) (golpe / 8)) % 2 == 0;
                    cara(cierra ? ARCO : OJO, ((int) (golpe / 4)) % 3 == 0 ? B_RISA : B_GATO);
                    hx.m = baseX + (((int) (golpe / 2)) % 2 == 0 ? -4 : 4);
                    hy.m = baseY + Math.abs(sen(golpe * 3.1416f)) * -2.4f + 1.5f;
                    lado.m = ((int) (golpe / 2)) % 2 == 0 ? -1.6f : 1.6f;
                    gx.m = hx.m / 2;
                    gy.m = 0;
                    if (cada(ya, 900)) soltar(NOTA, azar.nextBoolean() ? 27 : -33, 4, azar.nextFloat() * 3 - 1.5f, -6, 2.4f);
                    break;
                default: // duerme
                    cara(LINEA, B_CHICA);
                    hx.m = baseX;
                    hy.m = baseY + 1.5f + sen(t * 1.4f);
                    if (cada(ya, 2200)) soltar(ZETA, 16, -9, 2.2f, -3, 3.4f);
            }
        } else if (gesto >= 0) {
            float k = t / DURA[gesto];
            if (k >= 1) { gesto = -1; proximoGesto = ya + 1600 + azar.nextInt(4200); }
            else ap = actuar(k, ya);
        } else if (mirando) {
            boca = B_GATO;
        } else {
            sigue = false;
            if (llamada) boca = B_LINEA;
            else if (suda) { boca = B_O; ap = 0.8f; }
            hx.m = baseX;
            hy.m = baseY;
            gx.m = gy.m = 0;
            if (ya >= proximoGesto) {
                if (proximoGesto == 0) proximoGesto = ya + 1500;
                else { int[] l = llamada ? CALLADOS : SOLOS; gesto = l[azar.nextInt(l.length)]; t = 0; moscaX = 99; return true; }
            }
        }
        if (suda && ya >= proximaGota) {
            proximaGota = ya + 4500;
            soltar(GOTA, azar.nextBoolean() ? 21 : -21, -7, 0, 8, 1.5f);
        }
        if (ya >= proximoParpadeo) {
            finParpadeo = ya + 95;
            proximoParpadeo = ya + (azar.nextInt(5) == 0 ? 260 : 2200 + azar.nextInt(3600));
        }
        abre.m = ya < finParpadeo ? 0.06f : ap;
        return sigue;
    }

    private float actuar(float k, long ya) {
        float ap = 1;
        switch (gesto) {
            case MIRAR:
                int semilla = (int) (proximoGesto % 4);
                float a = k < 0.5f ? (semilla < 2 ? -1 : 1) : k < 0.85f ? (semilla % 2 == 0 ? 1 : -0.4f) : 0;
                gx.m = 4 * a;
                gy.m = semilla == 3 ? -2 : 1;
                hx.m = baseX + 6 * a;
                hy.m = baseY + (semilla == 3 ? -2 : 0);
                break;
            case GUINO:
                if (k > 0.2f && k < 0.7f) { ojoD = ARCO; lado.m = 2; boca = B_RISA; }
                break;
            case RISA:
                cara(ARCO, B_RISA);
                cachetes = true;
                hy.m = baseY + 1.6f * sen(t * 22);
                break;
            case SORPRESA:
                boca = B_O;
                gordo.m = 2;
                hy.m = baseY - 3;
                if (k < 0.1f && cada(ya, 1000)) soltar(EXCLAMA, 27, -12, 0, -1, 1.2f);
                break;
            case BOSTEZO:
                if (k > 0.2f && k < 0.75f) { cara(LINEA, B_BOSTEZO); hy.m = baseY - 2; } else { ap = 0.5f; boca = B_LINEA; hy.m = baseY + 1; }
                break;
            case CURIOSO:
                boca = B_CHICA;
                lado.m = k < 0.5f ? 3.2f : -3.2f;
                hx.m = baseX + (k < 0.5f ? 4 : -4);
                gx.m = hx.m / 2;
                if (k < 0.1f && cada(ya, 1000)) soltar(PREGUNTA, 27, -10, 0, -1.5f, 2);
                break;
            case MOSCA:
                moscaX = 30 * sen(t * 1.5f + 1) + 5 * sen(t * 6);
                moscaY = 11 * sen(t * 2.3f) + 2 * sen(t * 9);
                gx.m = Math.max(-4, Math.min(4, moscaX / 5));
                gy.m = Math.max(-4, Math.min(4, moscaY / 3));
                hx.m = baseX + moscaX / 6;
                hy.m = baseY + moscaY / 6;
                boca = B_CHICA;
                if (k > 0.94f) { cara(APRETADO, B_LINEA); moscaX = 99; }
                break;
            case AMOR:
                cara(CORAZON, B_RISA);
                cachetes = true;
                hy.m = baseY + sen(t * 7);
                if (cada(ya, 420)) soltar(CORAZONCITO, azar.nextInt(60) - 30, 8, 0, -9, 1.8f);
                break;
            case SILBAR:
                boca = B_SILBIDO;
                ap = 0.75f;
                gx.m = 3;
                gy.m = -3;
                hx.m = baseX + 3 * sen(t * 2);
                if (cada(ya, 800)) soltar(NOTA, 8, 6, 7, -5, 1.8f);
                break;
            case ESTORNUDO:
                if (k < 0.55f) { ap = 0.5f; boca = B_O; hy.m = baseY - 5 * k; }
                else if (k < 0.75f) { cara(APRETADO, B_DIENTES); hy.m = baseY + 5; if (cada(ya, 90)) soltar(CHISPA, azar.nextInt(10) - 5, 13, azar.nextInt(40) - 20, 10, 0.5f); }
                break;
            case MAREO:
                cara(ESPIRAL, B_O);
                hx.m = baseX + 4 * sen(t * 5);
                lado.m = 2.5f * sen(t * 5 + 1.5f);
                break;
            case ENOJO:
                boca = B_DIENTES;
                ceja = 5;
                hx.m = baseX + (k < 0.6f ? 1.2f * sen(t * 40) : 0);
                break;
            case TRISTE:
                boca = B_TRISTE;
                ceja = -4;
                gy.m = 3;
                hy.m = baseY + 2;
                if (cada(ya, 1100)) soltar(GOTA, 20, 5, 0, 9, 1);
                break;
            case FIESTA:
                cara(ESTRELLA, B_RISA);
                cachetes = true;
                hy.m = baseY - 2.6f * Math.abs(sen(t * 6));
                if (cada(ya, 130)) soltar(CHISPA, azar.nextInt(70) - 35, -17, azar.nextInt(7) - 3, 13, 2.4f);
                break;
            case NO:
                boca = B_LINEA;
                hx.m = baseX + 6 * sen(t * 12);
                break;
            case SI:
                hy.m = baseY + 4 * sen(t * 12);
                break;
            case SONROJO: // mira para otro lado, se pone colorado y sonríe
                cachetes = true;
                robot.rubor = 1 + 0.9f * Math.min(1, k * 5);
                lado.m = 1.8f;
                hy.m = baseY + 2;
                if (k < 0.55f) {
                    boca = B_CHICA;
                    ap = 0.72f;
                    gx.m = -4;
                    gy.m = 3;
                    hx.m = baseX - 4;
                } else {
                    cara(ARCO, B_GATO);
                    hx.m = baseX + 1.5f * sen(t * 5);
                }
                if (k > 0.3f && cada(ya, 900)) soltar(CORAZONCITO, azar.nextInt(50) - 25, 6, 0, -8, 1.6f);
                break;
            case SALUDO:
                cara(k < 0.5f ? ARCO : OJO, B_RISA);
                cachetes = true;
                lado.m = 2.6f * sen(t * 8);
                hy.m = baseY - 1;
                break;
            default: // se duerme y se despierta de golpe
                if (k < 0.8f) { ap = k < 0.35f ? 0.45f : 0.1f; boca = B_CHICA; hy.m = baseY + 5 * k; } else { boca = B_O; gordo.m = 2; hy.m = baseY - 2; }
        }
        return ap;
    }

    // ---------- dibujo ----------

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float k = Math.min(w / 232f, h / 148f), ox = w / 2f, oy = h / 2f;
        robot.color(Estilo.color(Estilo.ACENTO));
        robot.giro = (hx.x + gx.x * 1.3f) / 10;
        robot.cabeceo = (hy.x + gy.x * 0.8f) / 6;
        robot.miraX = gx.x;
        robot.miraY = gy.x;
        robot.abre = abre.x;
        robot.gordo = gordo.x * 1.2f;
        robot.antena = Math.max(-12, Math.min(12, -hx.v * 0.16f));
        robot.luz = estado == LIBRE || estado == DUERME ? 0 : 0.5f + 0.5f * sen(t * 5);
        robot.t = t;
        robot.ojoI = ojoI;
        robot.ojoD = ojoD;
        robot.boca = boca;
        robot.ceja = ceja;
        robot.cachetes = cachetes;
        robot.auriculares = estado == BAILA || juega;
        c.save();
        c.translate(ox + hx.x * 3.4f * k, oy + (9 + hy.x * 2.6f) * k);
        c.scale(k, k);
        c.rotate(lado.x * 2.2f, 0, 40);
        robot.dibujar(c);
        c.restore();
        if (gesto == MOSCA && moscaX < 90) cosa(c, Robot.BICHO, ox + moscaX * 3.6f * k, oy + moscaY * 3.6f * k, k, 1);
        for (Cosa o : cosas) cosa(c, o.d, ox + (o.x + (o.d == NOTA ? sen(o.vida * 4) * 1.5f : 0)) * 3.6f * k, oy + o.y * 3.6f * k, k, Math.min(1, o.vida / o.total * 2));
        if (cuenta > 0 || conReloj && reloj) hora(c, w, k);
        if (conReloj) esquina(c, k);
    }

    private boolean suda, juega, llamada;
    private long proximaGota;

    /** Lo que pasa en la PC: transpira si está exigida, usa auriculares en un juego y se queda serio y callado en una llamada. */
    void pc(boolean suda, boolean juega, boolean llamada) {
        if (this.suda == suda && this.juega == juega && this.llamada == llamada) return;
        boolean empieza = juega && !this.juega;
        this.suda = suda;
        this.juega = juega;
        this.llamada = llamada;
        if (empieza && estado == LIBRE) gesto(SI); else arrancar();
        invalidate();
    }

    private Icono icono;
    private String clima = "", agenda = "";

    /** Clima y próxima cita, en la esquina. */
    void dia(String dibujo, String k, String a) {
        icono = dibujo.isEmpty() ? null : new Icono(getContext(), dibujo, Estilo.ACENTO, 20);
        clima = k;
        agenda = a;
        invalidate();
    }

    private void esquina(Canvas c, float k) {
        float x = 9 * k + baseX * k / 2, y = 13 * k + baseY * k / 2;
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setColor(Estilo.mezcla(Estilo.color(Estilo.ACENTO), 0xFF000000, 0.3f));
        if (icono != null) {
            int l = Math.round(9 * k), ix = Math.round(x), iy = Math.round(y - 7.9f * k);
            icono.setBounds(ix, iy, ix + l, iy + l);
            icono.draw(c);
            p.setTextSize(8 * k);
            c.drawText(clima, x + 12 * k, y, p);
            y += 10 * k;
        }
        p.setTextSize(6 * k);
        if (!agenda.isEmpty()) c.drawText(agenda, x, y, p);
    }

    private void cosa(Canvas c, int que, float x, float y, float k, float alfa) {
        c.save();
        c.translate(x, y);
        c.scale(k, k);
        robot.cosa(c, que, alfa);
        c.restore();
    }

    private void hora(Canvas c, int w, float k) {
        Calendar q = Calendar.getInstance();
        long falta = Math.max(0, cuenta - System.currentTimeMillis() + 999) / 1000;
        String s = cuenta > 0 ? String.format(Locale.ROOT, "%d:%02d", falta / 60, falta % 60) : String.format(Locale.ROOT, "%d:%02d", q.get(Calendar.HOUR_OF_DAY), q.get(Calendar.MINUTE));
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        p.setFontFeatureSettings("tnum");
        p.setTextSize((cuenta > 0 ? 15 : 9) * k);
        p.setColor(Estilo.mezcla(Estilo.color(Estilo.ACENTO), 0xFF000000, 0.3f));
        c.drawText(s, w - p.measureText(s) - 8 * k + baseX * k / 2, (cuenta > 0 ? 18 : 13) * k + baseY * k / 2, p);
    }

    // ---------- dedo ----------

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                largo = false;
                postDelayed(apretado, 480);
                mirando = true;
                seguir(e);
                arrancar();
                return true;
            case MotionEvent.ACTION_MOVE:
                seguir(e);
                return true;
            case MotionEvent.ACTION_UP:
                soltarDedo();
                if (!largo) performClick();
                return true;
            default:
                soltarDedo();
                return true;
        }
    }

    private void seguir(MotionEvent e) {
        float dx = (e.getX() - getWidth() / 2f) / getWidth(), dy = (e.getY() - getHeight() / 2f) / getHeight();
        gx.m = dx * 9;
        gy.m = dy * 9;
        hx.m = baseX + dx * 12;
        hy.m = baseY + dy * 7;
    }

    private void soltarDedo() {
        mirando = false;
        removeCallbacks(apretado);
    }

    @Override public boolean performClick() {
        super.performClick();
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        long ya = System.currentTimeMillis();
        toques = ya - ultimoToque < 900 ? toques + 1 : 1;
        ultimoToque = ya;
        if (estado == HABLA || estado == ESCUCHA || estado == PIENSA) { avisarHablar(); return true; }
        int g = toques >= 9 ? MAREO : toques >= 5 ? ENOJO : new int[] { RISA, GUINO, AMOR, SORPRESA, SALUDO }[azar.nextInt(5)];
        gesto(g);
        if (PagFunciones.puesta(getContext(), PagFunciones.SONIDOS)) Pip.tocar(g);
        return true;
    }
}
