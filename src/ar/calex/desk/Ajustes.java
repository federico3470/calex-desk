package ar.calex.desk;

import android.content.Context;
import android.content.SharedPreferences;

/** Preferencias guardadas en el celular. */
final class Ajustes {
    static final String[] COLORES = { "Crema", "Ámbar", "Coral", "Rosa", "Lila", "Cielo", "Menta" };
    static final int[] TONOS = { 0xFFF2E6CE, 0xFFFFB84D, 0xFFFF8A73, 0xFFFF9DC0, 0xFFC5A8FF, 0xFF7CC4FF, 0xFF7CE8B5 };
    static final String[] ESPERAS = { "30 segundos", "1 minuto", "2 minutos", "5 minutos", "Nunca" };
    static final int[] ESPERA = { 30, 60, 120, 300, 0 };

    static final String[] LETRAS = { "Normal", "Grandes", "Muy grandes" };
    static final float[] ESCALA = { 1f, 1.15f, 1.3f };

    /** Por defecto, letras grandes. */
    static int letra(Context c) { return Math.min(2, de(c).getInt("letras", 1)); }

        static SharedPreferences de(Context c) { return c.getSharedPreferences("desk", Context.MODE_PRIVATE); }
    static int tono(Context c) { return TONOS[Math.min(TONOS.length - 1, de(c).getInt("color", 0))]; }
}
