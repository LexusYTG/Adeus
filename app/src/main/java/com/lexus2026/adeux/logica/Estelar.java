package com.lexus2026.adeux.logica;

public final class Estelar {
    private Estelar() {}

    public static final float ZSOL = 0.02f;
    public static final int MS = 0, HG = 1, RGB = 2, HB = 3, AGB = 4, FIN = 5;
    public static final float TAU_REF = 0.45f;
    static final float D_HG = 0.03f, D_RGB = 0.09f, D_AGB = 0.02f;

    static float dHB(float m) { return m < 2.2f ? 0.02f : 0.10f; }

    static float fz(float z, float e) { return (float) Math.pow(Math.max(z, 1.0e-4f) / ZSOL, e); }

    public static double tMS(float m, float z) {
        if (m < 0.08f) return 1.0e15;
        double t = 1.0e10 * Math.pow(m, -2.5) * fz(z, 0.07f);
        return Math.min(1.0e14, Math.max(3.0e6, t));
    }

    static float lZams(float m, float z) {
        float l;
        if (m < 0.43f) l = 0.23f * (float) Math.pow(m, 2.3);
        else if (m < 2f) l = (float) Math.pow(m, 4.0);
        else if (m < 20f) l = 1.4f * (float) Math.pow(m, 3.5);
        else l = 50088f * (float) Math.pow(m / 20f, 2.4);
        return 0.7f * l * fz(z, -0.08f);
    }

    static float rZams(float m, float z) {
        float r = m < 1f ? 0.89f * (float) Math.pow(m, 0.90) : 0.89f * (float) Math.pow(m, 0.78);
        return r * fz(z, 0.04f);
    }

    static float crecL(float m) { return 0.94f + 1.0f * Math.max(0f, Math.min(1f, (m - 1f) / 3f)); }

    static float crecR(float m) { return 0.27f + 0.73f * Math.max(0f, Math.min(1f, (m - 1f) / 2f)); }

    static void secuencia(float m, float z, float tau, float[] o) {
        float t = Math.max(0f, Math.min(1f, tau));
        float l0 = lZams(m, z), r0 = rZams(m, z);
        float t8 = (float) Math.pow(t, 8.0);
        float l = l0 * (1f + crecL(m) * t + 0.6f * t8);
        float r = r0 * (1f + crecR(m) * t + 0.6f * t8);
        o[0] = r; o[2] = l; o[1] = 5772f * (float) Math.pow(l / (r * r), 0.25);
    }

    static float lerp(float a, float b, float f) { return a + (b - a) * f; }

    static float logLerp(float a, float b, float f) { return (float) Math.exp(Math.log(a) + (Math.log(b) - Math.log(a)) * f); }

    static float suave(float f) { f = Math.max(0f, Math.min(1f, f)); return f * f * (3f - 2f * f); }

    public static float razonRef(float m, float z, double edad, float[] o, float[] ref) {
        double tm = tMS(m, z);
        float tau = (float) Math.min(1.0, edad / tm);
        secuencia(m, z, tau, o);
        secuencia(m, z, TAU_REF, ref);
        return tau;
    }

    public static int estado(float m, float z, double edad, float[] o) {
        double tm = tMS(m, z);
        double tau = edad / tm;
        if (tau < 1.0) { secuencia(m, z, (float) tau, o); return MS; }
        float rT[] = new float[3];
        secuencia(m, z, 1f, rT);
        float tT = rT[1], lT = rT[2];
        float dhb = dHB(m);
        float tot = D_HG + D_RGB + dhb + D_AGB;
        float p = (float) (tau - 1.0);
        if (p >= tot) return FIN;
        float tBase = 4800f * fz(z, -0.04f), tTip = 3500f * fz(z, -0.05f);
        float lA = 1.3f * lT;
        float lTip = Math.max(2500f, 6f * lT);
        float lHb = m < 2.2f ? 50f : 0.5f * lTip;
        float tHb = m < 2.2f ? 5000f : 4500f;
        float lAgb = 1.3f * lTip, tAgb = 3200f;
        float l, t;
        int fase;
        if (p < D_HG) {
            float f = p / D_HG;
            l = lerp(lT, lA, f);
            t = logLerp(tT, tBase, suave(f));
            fase = HG;
        } else if (p < D_HG + D_RGB) {
            float f = (p - D_HG) / D_RGB;
            l = logLerp(lA, lTip, f * f);
            t = logLerp(tBase, tTip, (float) Math.sqrt(f));
            fase = RGB;
        } else if (p < D_HG + D_RGB + dhb) {
            float f = (p - D_HG - D_RGB) / dhb;
            float g = suave(f * 8f);
            l = logLerp(lTip, lHb, g);
            t = logLerp(tTip, tHb, g);
            fase = HB;
        } else {
            float f = (p - D_HG - D_RGB - dhb) / D_AGB;
            l = logLerp(lHb, lAgb, f * f);
            t = logLerp(tHb, tAgb, (float) Math.sqrt(f));
            fase = AGB;
        }
        o[2] = l; o[1] = t;
        o[0] = (float) Math.sqrt(l) / ((t / 5772f) * (t / 5772f));
        return fase;
    }

    public static float masaBlanca(float m0) {
        return Math.max(0.2f, Math.min(1.35f, 0.109f * m0 + 0.394f));
    }

    public static float umbralAgujero(float z) { return 25f * fz(z, 0.075f); }

    public static float masaAgujero(float m0, float z) {
        return m0 * (0.30f + 0.25f * (1f - Math.min(1f, z / ZSOL)));
    }

    public static float tempBlanca(double edad, float m) {
        double t = Math.max(edad, 1.0e5) / 1.0e6;
        double teff = 30000.0 * Math.pow(1.0 + t / 150.0, -0.38) * Math.pow(0.6 / Math.max(m, 0.2), 0.1);
        return (float) Math.max(3500.0, teff);
    }
}
