package com.lexus2026.adeux.logica;

/** Utilidades numéricas y de color compartidas (antes estaban copiadas en 8 clases). */
public final class Util {
    private Util() {}

    public static float cl(float v) { return v < 0f ? 0f : v > 1f ? 1f : v; }
    public static float cl(float v, float a, float b) { return v < a ? a : v > b ? b : v; }
    public static float clamp(float v, float a, float b) { return v < a ? a : v > b ? b : v; }
    /** Años de juego -> texto. Todo el juego mide el tiempo en años (reloj, años/s, vida); ya no se muestran Myr. */
    public static String fmtAniosJuego(float a) {
        if (a < 1000f) return String.format(java.util.Locale.US, "%d años", Math.round(a));
        if (a < 1.0e6f) return String.format(java.util.Locale.US, "%.1f mil años", a / 1.0e3f);
        return String.format(java.util.Locale.US, "%.2f millones de años", a / 1.0e6f);
    }

    public static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    /** Color de cuerpo negro (K) -> rgb 0..1. */
    public static float[] bb(float T) {
        float t = T / 100f, r, g, b;
        if (t <= 66) r = 255; else r = 329.698727446f * (float) Math.pow(t - 60, -0.1332047592);
        if (t <= 66) g = 99.4708025861f * (float) Math.log(t) - 161.1195681661f;
        else g = 288.1221695283f * (float) Math.pow(t - 60, -0.0755148492);
        if (t >= 66) b = 255; else if (t <= 19) b = 0;
        else b = 138.5177312231f * (float) Math.log(t - 10) - 305.0447927307f;
        return new float[]{cl(r / 255f), cl(g / 255f), cl(b / 255f)};
    }

    public static float[] hsv(float h, float s, float v) {
        h = (h - (float) Math.floor(h)) * 6f;
        int i = (int) h; float f = h - i;
        float p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f));
        switch (i % 6) {
            case 0: return new float[]{v, t, p};
            case 1: return new float[]{q, v, p};
            case 2: return new float[]{p, v, t};
            case 3: return new float[]{p, q, v};
            case 4: return new float[]{t, p, v};
            default: return new float[]{v, p, q};
        }
    }
}
