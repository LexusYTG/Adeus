package com.lexus2026.adeux.logica;

final class Clima {
    private Clima() {}

    static final int NB = 24;
    static final float SIGMA = 5.670374e-8f;
    static final float S0 = 1361f;
    private static final float[][] INS = new float[160][];

    static float[] insolacion(float obl) {
        int k = Math.max(0, Math.min(159, Math.round(obl / 0.01f)));
        float[] r = INS[k];
        if (r == null) { r = calcular(k * 0.01f); INS[k] = r; }
        return r;
    }

    private static float[] calcular(float eps) {
        float[] out = new float[NB];
        final int NL = 36;
        double se = Math.sin(eps);
        double tot = 0.0;
        for (int i = 0; i < NB; i++) {
            double x = -1.0 + (i + 0.5) * 2.0 / NB;
            double phi = Math.asin(x);
            double sp = Math.sin(phi), cp = Math.cos(phi);
            double acc = 0.0;
            for (int l = 0; l < NL; l++) {
                double lam = 2.0 * Math.PI * (l + 0.5) / NL;
                double sd = se * Math.sin(lam);
                double cd = Math.sqrt(Math.max(0.0, 1.0 - sd * sd));
                double td = cd > 1.0e-9 ? sd / cd : 0.0;
                double tp = cp > 1.0e-9 ? sp / cp : 1.0e9;
                double c = -tp * td;
                double h0 = c >= 1.0 ? 0.0 : c <= -1.0 ? Math.PI : Math.acos(c);
                acc += (h0 * sp * sd + cp * cd * Math.sin(h0)) / Math.PI;
            }
            out[i] = (float) (acc / NL);
            tot += out[i];
        }
        float media = (float) (tot / NB);
        if (media > 0f) for (int i = 0; i < NB; i++) out[i] /= media;
        return out;
    }

    static float resolver(float f, float atm, float agua, float tau, float obl, float[] T) {
        float[] s = insolacion(obl);
        float gh = 1f + 0.75f * tau;
        float D = atm < 0.08f ? 0.01f : 0.65f * (float) Math.pow(Math.max(atm, 0.02f), 0.7);
        float dx = 2f / NB;
        float k = D / (dx * dx);
        float a0 = Universo.albedo(atm, agua, 300f);
        float t0 = Universo.TE_CERO * (float) Math.pow(Math.max(f, 1.0e-6f) * (1f - a0), 0.25) * (float) Math.pow(gh, 0.25);
        for (int i = 0; i < NB; i++) {
            float x = -1f + (i + 0.5f) * dx;
            T[i] = t0 * (1f + 0.09f * (1f - 3f * x * x));
        }
        float flujo = f * S0 * 0.25f;
        for (int it = 0; it < 140; it++) {
            float maxd = 0f;
            for (int i = 0; i < NB; i++) {
                float xm = -1f + i * dx, xp = xm + dx;
                float aL = i > 0 ? 1f - xm * xm : 0f, aR = i < NB - 1 ? 1f - xp * xp : 0f;
                float ti = T[i];
                float tl = i > 0 ? T[i - 1] : ti, tr = i < NB - 1 ? T[i + 1] : ti;
                float diff = k * (aR * (tr - ti) - aL * (ti - tl));
                float A = Universo.albedo(atm, agua, ti);
                float absb = flujo * s[i] * (1f - A);
                float t2 = ti * ti;
                float olr = SIGMA * t2 * t2 / gh;
                float g = absb - olr + diff;
                float dg = -4f * SIGMA * t2 * ti / gh - k * (aR + aL);
                float nt = ti - 0.7f * g / dg;
                if (!(nt > 20f)) nt = 20f; else if (nt > 2000f) nt = 2000f;
                float d = Math.abs(nt - ti);
                if (d > maxd) maxd = d;
                T[i] = nt;
            }
            if (maxd < 0.01f) break;
        }
        float m = 0f;
        for (int i = 0; i < NB; i++) m += T[i];
        return m / NB;
    }

    static float hielo(float[] T, float agua) {
        if (agua < 0.02f) return 0f;
        int c = 0;
        for (int i = 0; i < NB; i++) if (T[i] < 263f) c++;
        return c / (float) NB;
    }

    static long clave(float f, float atm, float agua, float tau, float obl) {
        long a = Math.round(f * 2000.0);
        long b = Math.round(atm * 100.0);
        long c = Math.round(agua * 100.0);
        long d = Math.round(tau * 100.0);
        long e = Math.round(obl / 0.005f);
        return (((a * 1000003L + b) * 1009L + c) * 1013L + d) * 1019L + e;
    }

    static float interpolar(float[] T, float seno) {
        float p = (seno + 1f) * 0.5f * NB - 0.5f;
        int i0 = (int) Math.floor(p);
        float fr = p - i0;
        int a = Math.max(0, Math.min(NB - 1, i0)), b = Math.max(0, Math.min(NB - 1, i0 + 1));
        return T[a] + (T[b] - T[a]) * fr;
    }
}
