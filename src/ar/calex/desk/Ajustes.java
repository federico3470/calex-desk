package ar.calex.desk;

import android.content.Context;
import android.content.SharedPreferences;

/** Preferencias guardadas en el celular. */
final class Ajustes {
    static final String[] COLORES = { "Aurora", "Océano", "Coral", "Bosque", "Ámbar", "Rosa", "Menta" };
    static final int[] TONOS = { 0xFFB4A0FF, 0xFF8CC2FF, 0xFFFF9B8E, 0xFF7FE0A8, 0xFFFFC46B, 0xFFFF9CD3, 0xFF5FE3D0 };
    static final String[] ESPERAS = { "30 segundos", "1 minuto", "2 minutos", "5 minutos", "Nunca" };
    static final int[] ESPERA = { 30, 60, 120, 300, 0 };

    static final String[] LETRAS = { "Normal", "Grandes", "Muy grandes" };
    static final float[] ESCALA = { 1f, 1.15f, 1.3f };

    /** Por defecto, letras grandes. */
    static int letra(Context c) { return Math.min(2, de(c).getInt("letras", 1)); }

        static SharedPreferences de(Context c) { return c.getSharedPreferences("desk", Context.MODE_PRIVATE); }
    static int tono(Context c) { return TONOS[Math.min(TONOS.length - 1, de(c).getInt("color", 0))]; }
}
