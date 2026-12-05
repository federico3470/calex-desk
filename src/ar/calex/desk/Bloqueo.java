package ar.calex.desk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Pantalla bloqueada: la hora y el clima en grande. No deja pasar ningún toque; se abre deslizando hacia arriba. */
final class Bloqueo extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Clima clima;
    private final Runnable abrir, tic = this::pasaMinuto, sinAyuda = () -> { ayuda = false; invalidate(); };
    private boolean ayuda = true;
    private float desde;

    Bloqueo(Context c, Clima clima, Runnable abrir) {
        super(c);
        this.clima = clima;
        this.abrir = abrir;
        setBackgroundColor(0xFF000000);
        setClickable(true);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        pasaMinuto();
        ayudar();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tic);
        removeCallbacks(sinAyuda);
        super.onDetachedFromWindow();
    }

    private void pasaMinuto() {
        removeCallbacks(tic);
        setContentDescription("Pantalla bloqueada. " + new SimpleDateFormat("H:mm", Locale.ROOT).format(new Date()) + ". " + clima.clima() + ". Tocá dos veces para desbloquear.");
        invalidate();
        postDelayed(tic, 60050 - System.currentTimeMillis() % 60000);
    }

    void ayudar() {
        ayuda = true;
        removeCallbacks(sinAyuda);
        postDelayed(sinAyuda, 4000);
        invalidate();
    }

    private void centrado(Canvas c, String s, float y, float tam, int color) {
        p.setTextSize(tam);
        p.setColor(color);
        float ancho = p.measureText(s), lugar = getWidth() * 0.9f;
        if (ancho > lugar) { p.setTextSize(tam * lugar / ancho); ancho = lugar; }
        c.drawText(s, (getWidth() - ancho) / 2, y, p);
    }

    @Override protected void onDraw(Canvas c) {
        Date ya = new Date();
        float h = getHeight();
        int min = (int) (ya.getTime() / 60000), suave = Estilo.mezcla(Estilo.color(Estilo.ACENTO), 0xFF000000, 0.25f);
        c.translate((min % 7 - 3) * h / 130, (min / 7 % 5 - 2) * h / 130); // se corre apenas, para cuidar la pantalla OLED
        p.setFontFeatureSettings("tnum");
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        centrado(c, new SimpleDateFormat("EEEE d 'de' MMMM", new Locale("es", "AR")).format(ya), h * 0.15f, h * 0.062f, suave);
        centrado(c, new SimpleDateFormat("H:mm", Locale.ROOT).format(ya), h * 0.61f, h * 0.52f, Estilo.TEXTO);
        String k = clima.clima().replace("  ", " · ");
        if (!k.isEmpty()) {
            float tam = h * 0.15f, lado = tam * 0.95f, aire = tam * 0.3f, lugar = getWidth() * 0.86f;
            p.setTextSize(tam);
            float todo = lado + aire + p.measureText(k), q = Math.min(1, lugar / todo);
            p.setTextSize(tam * q);
            p.setColor(suave);
            float x = (getWidth() - todo * q) / 2, y = h * 0.82f;
            Icono i = new Icono(getContext(), clima.icono(), Estilo.ACENTO, 20);
            i.setBounds(Math.round(x), Math.round(y - lado * q * 0.86f), Math.round(x + lado * q), Math.round(y + lado * q * 0.14f));
            i.draw(c);
            c.drawText(k, x + (lado + aire) * q, y, p);
        } else centrado(c, "Elegí tu ciudad en Ajustes para ver el clima", h * 0.8f, h * 0.055f, suave);
        if (ayuda) centrado(c, "Deslizá hacia arriba para desbloquear", h * 0.945f, h * 0.042f, Estilo.TEXTO2);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { desde = e.getY(); ayudar(); }
        else if (e.getActionMasked() == MotionEvent.ACTION_UP && desde - e.getY() > getHeight() * 0.2f) abrir.run();
        return true;
    }

    /** Solo lo usa el lector de pantalla: un toque común no desbloquea. */
    @Override public boolean performClick() {
        super.performClick();
        abrir.run();
        return true;
    }
}
