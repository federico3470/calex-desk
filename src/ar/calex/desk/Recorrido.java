package ar.calex.desk;

/**
 * Repite el camino del mouse tal como fue en la PC. El Bluetooth entrega los movimientos a los tirones, así que cada uno
 * trae la hora en que pasó; se muestran con un atraso parejo, el menor que alcance para tapar esos tirones. No adivina nada.
 */
final class Recorrido {
    private static final int N = 64;
    private final double[] t = new double[N];
    private final float[] px = new float[N], py = new float[N];
    private int cuantos;
    private double base = Double.MAX_VALUE, atraso = 8, usa = 8, vez;
    float x, y;

    void empezar(float x, float y) {
        this.x = x;
        this.y = y;
        cuantos = 0;
        base = Double.MAX_VALUE;
        atraso = usa = 8;
        vez = 0;
    }

    /** Horas en milisegundos: hecho, según la PC; llego, según el celular. */
    void punto(double hecho, double llego, float nx, float ny) {
        double viaje = llego - hecho;
        base = Math.min(viaje, base == Double.MAX_VALUE ? viaje : base + 0.01); // el viaje más rápido; se afloja de a poco por si los relojes se corren
        atraso = Math.max(Math.max(6, atraso * 0.9996), Math.min(58, viaje - base + 9));
        double antes = cuantos == 0 ? -1e18 : t[cuantos - 1];
        if (cuantos == 0 || hecho - antes > 60) agregar(hecho - 8, cuantos == 0 ? x : px[cuantos - 1], cuantos == 0 ? y : py[cuantos - 1]); // estaba quieto: arranca desde ahí
        agregar(Math.max(hecho, cuantos == 0 ? hecho : t[cuantos - 1] + 0.5), nx, ny);
    }

    private void agregar(double h, float nx, float ny) {
        if (cuantos == N) {
            System.arraycopy(t, 1, t, 0, N - 1);
            System.arraycopy(px, 1, px, 0, N - 1);
            System.arraycopy(py, 1, py, 0, N - 1);
            cuantos--;
        }
        t[cuantos] = h;
        px[cuantos] = nx;
        py[cuantos++] = ny;
    }

    /** Calcula dónde mostrarlo ahora. Devuelve false cuando ya llegó al final. */
    boolean mostrar(double ahora) {
        if (cuantos == 0) return false;
        double paso = vez == 0 ? 0 : Math.min(50, ahora - vez);
        vez = ahora;
        usa += Math.max(-0.02 * paso, Math.min(0.18 * paso, atraso - usa)); // el atraso cambia de a poco: de golpe se vería como un temblor
        double h = ahora - base - usa;
        int i = 0;
        while (i < cuantos && t[i] <= h) i++;
        if (i == 0) return true;
        if (i == cuantos) {
            x = px[cuantos - 1];
            y = py[cuantos - 1];
            return false;
        }
        float k = (float) ((h - t[i - 1]) / (t[i] - t[i - 1]));
        x = px[i - 1] + (px[i] - px[i - 1]) * k;
        y = py[i - 1] + (py[i] - py[i - 1]) * k;
        return true;
    }
}
