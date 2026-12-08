package com.lexus2026.adeux.logica;

import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType;

/**
 * Dibuja una criatura en 2D a partir de sus rasgos (Life.Sp) y de las proteínas de su genoma.
 * Se ve como lo que es: una célula si es microscópica, una planta/musgo si vive anclada y de la luz,
 * una esponja si está anclada y se alimenta, y un animal (con patas, aletas, ojos...) si se mueve.
 */
final class Criatura {
    private Criatura() {}

    static void el(ShapeRenderer sr, float cx, float cy, float rx, float ry) {
        sr.ellipse(cx - rx, cy - ry, 2f * rx, 2f * ry, 24);
    }

    static void col(ShapeRenderer sr, float[] c, float k, float a) {
        sr.setColor(Math.min(1f, c[0] * k), Math.min(1f, c[1] * k), Math.min(1f, c[2] * k), a);
    }

    static float lr(float a, float b, float t) { return a + (b - a) * t; }
    static float u01(float v) { return v < 0f ? 0f : v > 1f ? 1f : v; }

    /** Gen de forma i del linaje (0..1; 0.5 = neutro). */
    static float mg(Life.Sp s, int i) { return s.morf != null && i < s.morf.length ? s.morf[i] : 0.5f; }

    /** Color secundario del linaje (pintas, rayas, vientre): su pigmento desplazado por un gen. */
    static float[] c2De(Life.Sp s) {
        float sat = Math.min(1f, (s.hetero ? 0.5f : 0.65f) * lr(0.6f, 1.4f, mg(s, Life.M_COLOR)));
        return Util.hsv(s.hue + (mg(s, Life.M_MATIZ2) - 0.5f) * 0.6f, Math.min(1f, sat * 0.9f), s.hetero ? 0.8f : 0.7f);
    }

    /** Genoma aproximado de un linaje de la simulación: sale de su plan corporal (para dibujarlo en el bestiario). */
    static int[] genomaDe(PlanetV.Esp e) {
        int[] g = new int[Genes.SLOTS];
        java.util.Arrays.fill(g, -1);
        int n = 0;
        boolean multi = e.lc >= 1f;
        if (e.hetero) g[n++] = 6;
        if (e.anclada) g[n++] = 11;
        if (!multi && !e.anclada) g[n++] = 8;                           // unicelular libre: flagelo
        if (e.hetero && multi) {
            int ojos = e.cS > 0.03f ? Math.min(4, 1 + (int) (e.cS * 14f)) : 0;
            for (int k = 0; k < ojos; k++) g[n++] = 16;
            if (e.cS > 0.15f) g[n++] = 15;
            int mv = e.cM > 0.4f ? 3 : e.cM > 0.2f ? 2 : e.cM > 0.05f ? 1 : 0;
            if (!e.anclada) for (int k = 0; k < mv; k++) g[n++] = (e.terrestre && !(e.marino && e.bioMar > e.bioTierra)) ? 10 : 9;
            if (e.cE > 0.25f) g[n++] = 13;
            int ho = e.cE > 0.12f ? Math.min(3, 1 + (int) ((e.cE - 0.12f) * 12f)) : 0;
            for (int k = 0; k < ho; k++) g[n++] = 17;
        } else if (!e.hetero && e.anclada && e.c >= 0.2f) g[n++] = 12;
        return g;
    }

    static Life.Sp spDe(PlanetV.Esp e) {
        Life.Sp s = new Life.Sp();
        s.c = e.c; s.hue = e.hue; s.hetero = e.hetero; s.anchored = e.anclada;
        s.tierra = e.terrestre ? 0.6f : 0f; s.photo = e.planta ? 0.8f : 0f; s.mov = 0.2f; s.tOpt = e.tOpt;
        s.lc = e.lc; s.cF = e.cF; s.cD = e.cD; s.cM = e.cM; s.cS = e.cS; s.cE = e.cE;
        if (e.morf != null) s.morf = e.morf.clone();
        return s;
    }

    /** cx, cy = centro; S = semialto de la caja de dibujo; t = reloj para la animación. */
    static void dibujar(Adeus a, Life.Sp s, int[] g, float cx, float cy, float S, float t) {
        a.shape(false, ShapeType.Filled);
        ShapeRenderer sr = a.sr;
        boolean planta = s.anchored && !s.hetero;
        boolean esponja = s.anchored && s.hetero;
        boolean micro = s.c < 0.12f && !s.anchored;
        float satK = lr(0.6f, 1.4f, mg(s, Life.M_COLOR));
        float[] c = Util.hsv(s.hue, Math.min(1f, (s.hetero ? 0.5f : 0.65f) * satK), s.hetero ? 0.75f : 0.65f);

        if (micro) {
            sr.setColor(0.02f, 0.10f, 0.14f, 0.95f);
            sr.circle(cx, cy, S, 40);
        } else if (s.tierra < 0.3f && !planta && !esponja) {
            sr.setColor(0.05f, 0.18f, 0.34f, 0.55f);
            sr.circle(cx, cy, S * 1.08f, 40);
        } else {
            sr.setColor(0.14f, 0.20f, 0.28f, 0.5f);
            sr.circle(cx, cy, S * 1.08f, 40);
        }

        if (micro) celula(sr, s, g, c, cx, cy, S, t);
        else if (planta) planta(sr, s, g, c, cx, cy, S, t);
        else if (esponja) esponja(sr, s, g, c, cx, cy, S, t);
        else animal(sr, s, g, c, cx, cy, S, t);
    }

    // ------------------------------------------------------------------ microorganismo
    static void celula(ShapeRenderer sr, Life.Sp s, int[] g, float[] c, float cx, float cy, float S, float t) {
        float[] c2 = c2De(s);
        float pat = u01((mg(s, Life.M_PATRON) - 0.4f) / 0.6f);
        float wob = 1f + 0.06f * (float) Math.sin(t * 2.2f);
        float rx = Math.min(S * 0.9f, S * 0.5f * wob * lr(0.7f, 1.3f, mg(s, Life.M_LARGO)) * lr(0.85f, 1.15f, mg(s, Life.M_ESCALA)));
        float ry = Math.min(S * 0.8f, S * 0.36f / wob * lr(0.7f, 1.3f, mg(s, Life.M_ALTO)) * lr(0.85f, 1.15f, mg(s, Life.M_ESCALA)));
        float cola = lr(0.3f, 1.7f, mg(s, Life.M_COLA));
        int nf = Math.min(3, Genes.cuenta(g, Genes.V_FLAGELO));
        for (int k = 0; k < nf; k++) {
            float x0 = cx - rx * 0.95f, y0 = cy + (k - (nf - 1) * 0.5f) * ry * 0.5f;
            float px = x0, py = y0;
            sr.setColor(c[0] * 0.8f, c[1] * 0.8f, c[2] * 0.8f, 1f);
            for (int i = 1; i <= 10; i++) {
                float nx = x0 - i * S * 0.085f * cola;
                float ny = y0 + (float) Math.sin(t * 6f + i * 0.7f + k) * S * 0.06f * (i / 10f);
                sr.rectLine(px, py, nx, ny, S * 0.03f);
                px = nx; py = ny;
            }
        }
        if (nf == 0 && s.mov > 0.2f) {
            sr.setColor(c[0] * 0.8f, c[1] * 0.8f, c[2] * 0.8f, 0.9f);
            for (int i = 0; i < 16; i++) {
                float an = i * 0.3927f;
                float ex = cx + (float) Math.cos(an) * rx, ey = cy + (float) Math.sin(an) * ry;
                float w = (float) Math.sin(t * 7f + i) * S * 0.015f;
                sr.rectLine(ex, ey, ex + (float) Math.cos(an) * S * 0.09f + w, ey + (float) Math.sin(an) * S * 0.09f, S * 0.015f);
            }
        }
        // espinas: ornamento alto
        float orn = lr(0.4f, 1.6f, mg(s, Life.M_ORNATO));
        if (orn > 1.2f) {
            sr.setColor(c[0] * 0.7f, c[1] * 0.7f, c[2] * 0.7f, 1f);
            for (int i = 0; i < 12; i++) {
                float an = i * 0.5236f + 0.2f;
                float ex = cx + (float) Math.cos(an) * rx, ey = cy + (float) Math.sin(an) * ry;
                float nx = (float) Math.cos(an), ny = (float) Math.sin(an);
                sr.triangle(ex - ny * S * 0.025f, ey + nx * S * 0.025f, ex + ny * S * 0.025f, ey - nx * S * 0.025f, ex + nx * S * 0.1f * orn, ey + ny * S * 0.1f * orn);
            }
        }
        col(sr, c, 1.3f, 0.95f); el(sr, cx, cy, rx * 1.07f, ry * 1.09f);
        col(sr, c, 0.9f, 0.95f); el(sr, cx, cy, rx, ry);
        if (pat > 0.05f) {
            sr.setColor(c2[0], c2[1], c2[2], 0.7f * pat);
            for (int k = 0; k < 7; k++) {
                float an = k * 0.8976f + 0.4f;
                float rr = 0.45f + 0.25f * ((k * 5) % 3) / 2f;
                sr.circle(cx + (float) Math.cos(an) * rx * rr, cy + (float) Math.sin(an) * ry * rr, ry * 0.12f, 8);
            }
        }
        sr.setColor(c[0] * 0.45f, c[1] * 0.45f, c[2] * 0.45f, 1f);
        sr.circle(cx + rx * 0.15f, cy, ry * 0.38f * lr(0.7f, 1.3f, mg(s, Life.M_CABEZA)), 16);
        if (!s.hetero && s.photo > 0.35f) {
            int np = 3 + (int) (mg(s, Life.M_FROND) * 4.99f);
            sr.setColor(0.2f, 0.85f, 0.3f, 0.95f);
            for (int k = 0; k < np; k++) {
                float an = k * 6.2831855f / np + t * 0.3f;
                sr.circle(cx + (float) Math.cos(an) * rx * 0.62f, cy + (float) Math.sin(an) * ry * 0.62f, ry * 0.14f, 10);
            }
        }
        if (s.hetero) {
            sr.setColor(0.05f, 0.03f, 0.05f, 1f);
            sr.triangle(cx + rx, cy + ry * 0.28f, cx + rx * 0.55f, cy, cx + rx, cy - ry * 0.28f);
            sr.setColor(1f, 1f, 1f, 1f);
            sr.triangle(cx + rx * 0.98f, cy + ry * 0.18f, cx + rx * 0.82f, cy + ry * 0.04f, cx + rx * 0.98f, cy + ry * 0.02f);
            sr.triangle(cx + rx * 0.98f, cy - ry * 0.02f, cx + rx * 0.82f, cy - ry * 0.04f, cx + rx * 0.98f, cy - ry * 0.18f);
        }
        sr.setColor(1f, 1f, 1f, 0.25f);
        sr.circle(cx - rx * 0.3f, cy + ry * 0.35f, ry * 0.16f, 10);
        sr.circle(cx - rx * 0.5f, cy - ry * 0.2f, ry * 0.11f, 10);
    }

    // ------------------------------------------------------------------ planta
    static void suelo(ShapeRenderer sr, float cx, float gy, float S) {
        sr.setColor(0.30f, 0.22f, 0.14f, 1f);
        sr.rect(cx - S * 0.95f, gy - S * 0.14f, S * 1.9f, S * 0.14f);
        sr.setColor(0.22f, 0.30f, 0.16f, 1f);
        sr.rect(cx - S * 0.95f, gy - S * 0.02f, S * 1.9f, S * 0.02f);
    }

    static void planta(ShapeRenderer sr, Life.Sp s, int[] g, float[] c, float cx, float cy, float S, float t) {
        float[] c2 = c2De(s);
        float pat = u01((mg(s, Life.M_PATRON) - 0.4f) / 0.6f);
        float alto = lr(0.7f, 1.3f, mg(s, Life.M_ALTO)), ancho = lr(0.7f, 1.3f, mg(s, Life.M_ANCHO));
        float fr = mg(s, Life.M_FROND);
        float gy = cy - S * 0.8f;
        suelo(sr, cx, gy, S);
        if (Genes.cuenta(g, Genes.V_RAICES) > 0) {
            sr.setColor(0.45f, 0.32f, 0.2f, 1f);
            for (int k = -2; k <= 2; k++) sr.rectLine(cx + k * S * 0.05f, gy, cx + k * S * 0.22f, gy - S * 0.12f, S * 0.025f);
        }
        float Hs = Math.min(S * 1.5f, S * (0.15f + 1.2f * s.c) * alto);
        float sway = (float) Math.sin(t * 1.3f) * S * 0.03f;
        int hojas = Genes.cuenta(g, Genes.V_HOJAS);
        if (s.c < 0.2f) {
            int np = 3 + (int) (fr * 4.99f);
            for (int k = 0; k < np; k++) {
                float off = (k - (np - 1) * 0.5f) * S * 0.28f * (5f / np) * ancho;
                float v = 0.8f + 0.12f * (k & 1) + 0.05f * (k - (np - 1) * 0.5f);
                if ((k & 1) == 1 && pat > 0.05f) col(sr, c2, v, 1f); else col(sr, c, v, 1f);
                el(sr, cx + off, gy + S * 0.05f, S * 0.2f * ancho * Math.min(1f, 5f / np + 0.2f), S * (0.08f + 0.02f * (k & 1)) * alto);
            }
        } else if (s.c < 0.45f) {
            int n = Math.max(3, Math.min(13, 5 + 2 * hojas + (int) ((fr - 0.5f) * 6f)));
            float spread = 1.2f * ancho;
            for (int k = 0; k < n; k++) {
                float an = -spread + 2f * spread * k / (n - 1);
                float tx = cx + (float) Math.sin(an) * Hs * 0.8f + sway * (Math.abs(an) + 0.3f);
                float ty = gy + (float) Math.cos(an) * Hs;
                if ((k & 1) == 1 && pat > 0.05f) col(sr, c2, 0.75f + 0.25f * (k & 1), 1f); else col(sr, c, 0.75f + 0.25f * (k & 1), 1f);
                sr.triangle(cx - S * 0.05f, gy, cx + S * 0.05f, gy, tx, ty);
            }
        } else {
            sr.setColor(0.36f, 0.25f, 0.16f, 1f);
            sr.rectLine(cx, gy, cx + sway, gy + Hs * 0.7f, S * 0.10f * lr(0.6f, 1.4f, mg(s, Life.M_ANCHO)));
            float r0 = S * (0.25f + 0.3f * s.c) * lr(0.75f, 1.25f, mg(s, Life.M_CABEZA));
            if (fr >= 0.25f) { col(sr, c, 0.8f, 1f); el(sr, cx + sway - r0 * 0.6f, gy + Hs * 0.72f, r0 * 0.8f, r0 * 0.7f); }
            col(sr, c, 0.8f, 1f); el(sr, cx + sway + r0 * 0.6f, gy + Hs * 0.72f, r0 * 0.8f, r0 * 0.7f);
            if (fr >= 0.75f) { col(sr, c2, 0.9f, 1f); el(sr, cx + sway, gy + Hs * 1.0f, r0 * 0.7f, r0 * 0.6f); }
            if (pat > 0.05f) col(sr, c2, 1.0f, 1f); else col(sr, c, 1.0f, 1f);
            el(sr, cx + sway, gy + Hs * 0.88f, r0, r0 * 0.85f);
            if (hojas > 0) {
                col(sr, c, 1.25f, 1f);
                for (int k = 0; k < 5; k++) {
                    float lx = cx + sway + (k - 2) * r0 * 0.45f, ly = gy + Hs * (0.88f + 0.08f * (k & 1));
                    sr.triangle(lx - S * 0.05f, ly, lx + S * 0.05f, ly, lx, ly + S * 0.12f);
                }
            }
        }
    }

    // ------------------------------------------------------------------ esponja / coral
    static void esponja(ShapeRenderer sr, Life.Sp s, int[] g, float[] c, float cx, float cy, float S, float t) {
        float[] c2 = c2De(s);
        float pat = u01((mg(s, Life.M_PATRON) - 0.4f) / 0.6f);
        float alto = lr(0.7f, 1.3f, mg(s, Life.M_ALTO)), ancho = lr(0.7f, 1.3f, mg(s, Life.M_ANCHO));
        int n = 2 + (int) (mg(s, Life.M_FROND) * 3f);
        float gy = cy - S * 0.8f;
        suelo(sr, cx, gy, S);
        for (int k = 0; k < n; k++) {
            float x = cx + (k / (n - 1f) - 0.5f) * S * 0.76f * (n > 3 ? 1.25f : 1f);
            float h = S * (0.55f + 0.3f * s.c + 0.1f * (k & 1)) * alto;
            float w = S * (0.17f + 0.05f * s.c) * ancho * Math.min(1f, 3.2f / n);
            if ((k & 1) == 1 && pat > 0.05f) col(sr, c2, 0.9f + 0.1f * (k - (n - 1) * 0.5f), 1f);
            else col(sr, c, 0.9f + 0.1f * (k - (n - 1) * 0.5f), 1f);
            el(sr, x, gy + h * 0.5f, w, h * 0.5f);
            sr.setColor(c[0] * 0.35f, c[1] * 0.35f, c[2] * 0.35f, 1f);
            el(sr, x, gy + h * 0.95f, w * 0.62f, h * 0.10f);
            sr.setColor(0f, 0f, 0f, 0.25f);
            for (int q = 0; q < 4; q++) sr.circle(x + (q - 1.5f) * w * 0.3f, gy + h * (0.25f + 0.15f * q), w * 0.08f, 8);
        }
        if (Genes.cuenta(g, Genes.V_CAPARAZON) > 0) {
            col(sr, c, 1.15f, 1f);
            for (int k = 0; k < 5; k++) {
                float x0 = cx + (k - 2) * S * 0.15f;
                sr.rectLine(x0, gy, x0 + (k - 2) * S * 0.12f + (float) Math.sin(t + k) * S * 0.02f, gy + S * 0.5f, S * 0.04f);
            }
        }
    }

    // ------------------------------------------------------------------ animal
    static void animal(ShapeRenderer sr, Life.Sp s, int[] g, float[] c, float cx, float cy0, float S, float t) {
        float[] c2 = c2De(s);
        float pat = u01((mg(s, Life.M_PATRON) - 0.4f) / 0.6f);
        float mL = lr(0.7f, 1.3f, mg(s, Life.M_LARGO)), mA = lr(0.7f, 1.3f, mg(s, Life.M_ALTO)), mH = lr(0.7f, 1.3f, mg(s, Life.M_CABEZA));
        float mP = lr(0.5f, 1.5f, mg(s, Life.M_PATAS)), mC = lr(0.3f, 1.7f, mg(s, Life.M_COLA)), mF = lr(0.4f, 1.6f, mg(s, Life.M_ALETA));
        float mO = lr(0.6f, 1.4f, mg(s, Life.M_OJOS)), mN = lr(0.4f, 1.6f, mg(s, Life.M_ORNATO));
        float L0 = S * (0.35f + 0.35f * s.c) * lr(0.8f, 1.2f, mg(s, Life.M_ESCALA));
        float Lh = Math.min(S * 0.85f, L0 * mL), Bh = Math.min(S * 0.6f, L0 * 0.5f * mA);
        float cy = cy0 + (float) Math.sin(t * 2f) * S * 0.02f;
        int ojos = Genes.cuenta(g, Genes.V_OJOS), patas = Genes.cuenta(g, Genes.V_PATAS), aletas = Genes.cuenta(g, Genes.V_ALETAS);
        int cuernos = Genes.cuenta(g, Genes.V_CUERNOS);
        boolean flag = Genes.cuenta(g, Genes.V_FLAGELO) > 0, caparazon = Genes.cuenta(g, Genes.V_CAPARAZON) > 0;
        boolean cerebro = Genes.cuenta(g, Genes.V_CEREBRO) > 0;
        float hx = cx + Lh * 0.95f, hy = cy + Bh * 0.15f, hr = Bh * 0.62f * mH;

        // patas
        if (patas > 0) {
            int nl = Math.min(6, patas * 2);
            float legLen = Math.min(Bh * 1.1f + S * 0.1f, S * 0.9f - Bh * 0.6f) * mP;
            sr.setColor(c[0] * 0.55f, c[1] * 0.55f, c[2] * 0.55f, 1f);
            for (int i = 0; i < nl; i++) {
                float x = cx - Lh * 0.55f + (nl == 1 ? 0f : i * (Lh * 1.1f) / (nl - 1));
                float sw = (float) Math.sin(t * 5f + i * 1.7f) * Lh * 0.12f;
                sr.rectLine(x, cy - Bh * 0.6f, x + sw, cy - Bh * 0.6f - legLen, S * 0.045f);
            }
        }
        // cola
        if (aletas > 0 || flag) {
            float tip = (float) Math.sin(t * 5f) * Bh * 0.45f;
            col(sr, c, 0.8f, 1f);
            sr.triangle(cx - Lh * 0.85f, cy + Bh * 0.3f * mF, cx - Lh * 0.85f, cy - Bh * 0.3f * mF, cx - Lh * (0.85f + 0.65f * mC), cy + tip);
        } else if (patas > 0) {
            col(sr, c, 0.7f, 1f);
            sr.rectLine(cx - Lh * 0.9f, cy + Bh * 0.1f, cx - Lh * (0.9f + 0.4f * mC), cy + Bh * 0.5f + (float) Math.sin(t * 3f) * Bh * 0.1f, S * 0.06f);
        } else {
            col(sr, c, 0.7f, 1f);
            sr.triangle(cx - Lh * 0.9f, cy + Bh * 0.2f, cx - Lh * 0.9f, cy - Bh * 0.2f, cx - Lh * (0.9f + 0.35f * mC), cy);
        }
        // aletas dorsal y pectoral
        if (aletas > 0) {
            col(sr, c, 0.85f, 1f);
            sr.triangle(cx - Lh * 0.2f, cy + Bh * 0.9f, cx + Lh * 0.3f, cy + Bh * 0.9f, cx, cy + Bh * (0.9f + 0.85f * mF));
            col(sr, c, 0.7f, 0.95f);
            sr.triangle(cx + Lh * 0.1f, cy - Bh * 0.2f, cx - Lh * 0.25f, cy - Bh * 0.2f, cx - Lh * 0.15f + (float) Math.sin(t * 4f) * Lh * 0.1f, cy - Bh * (0.2f + 0.85f * mF));
        }
        // cuerpo y vientre
        col(sr, c, 1f, 1f); el(sr, cx, cy, Lh, Bh);
        if (pat > 0.05f) sr.setColor(Math.min(1f, lr(c[0] * 1.3f, c2[0] * 1.1f, pat * 0.7f)), Math.min(1f, lr(c[1] * 1.3f, c2[1] * 1.1f, pat * 0.7f)), Math.min(1f, lr(c[2] * 1.3f, c2[2] * 1.1f, pat * 0.7f)), 0.9f);
        else col(sr, c, 1.3f, 0.9f);
        el(sr, cx, cy - Bh * 0.28f, Lh * 0.88f, Bh * 0.55f);
        if (pat > 0.05f) {                                   // pintas o rayas del linaje, en su color secundario
            sr.setColor(c2[0], c2[1], c2[2], 0.8f * pat);
            if (mg(s, Life.M_TIPO) > 0.5f) {
                for (int k = 0; k < 7; k++) {
                    float px = cx - Lh * 0.65f + k * Lh * 0.2f, u = (px - cx) / Lh;
                    float hh = Bh * (float) Math.sqrt(Math.max(0f, 1f - u * u));
                    sr.circle(px, cy + ((k & 1) == 0 ? hh * 0.45f : -hh * 0.1f), Bh * 0.13f, 10);
                }
            } else {
                for (int k = 0; k < 5; k++) {
                    float px = cx - Lh * 0.55f + k * Lh * 0.26f, u = (px - cx) / Lh;
                    float hh = Bh * (float) Math.sqrt(Math.max(0f, 1f - u * u));
                    sr.rectLine(px, cy + hh * 0.92f, px + Lh * 0.04f, cy - hh * 0.35f, Bh * 0.13f);
                }
            }
        }
        if (caparazon) {
            col(sr, c, 0.55f, 0.95f); el(sr, cx - Lh * 0.05f, cy + Bh * 0.35f, Lh * 0.85f, Bh * 0.85f);
            col(sr, c, 0.4f, 1f);
            for (int k = -1; k <= 1; k++) sr.circle(cx + k * Lh * 0.4f, cy + Bh * 0.5f, Bh * 0.14f, 10);
        }
        // cabeza
        col(sr, c, 1.05f, 1f); sr.circle(hx, hy, hr, 20);
        if (cerebro) { sr.setColor(0.95f, 0.6f, 0.7f, 1f); sr.circle(hx - hr * 0.1f, hy + hr * 0.95f, hr * 0.45f, 14); }
        for (int k = 0; k < Math.min(3, cuernos); k++) {
            float bx = hx - hr * 0.4f + k * hr * 0.45f;
            sr.setColor(0.92f, 0.88f, 0.75f, 1f);
            sr.triangle(bx - hr * 0.15f, hy + hr * 0.8f, bx + hr * 0.15f, hy + hr * 0.8f, bx + hr * 0.1f, hy + hr * (0.8f + 0.9f * mN));
        }
        float[][] ep = {{0.35f, 0.25f}, {0.0f, 0.4f}, {0.5f, 0.55f}, {-0.2f, 0.15f}};
        for (int k = 0; k < Math.min(4, ojos); k++) {
            float er = hr * (k == 0 ? 0.30f : 0.22f) * mO;
            sr.setColor(1f, 1f, 1f, 1f); sr.circle(hx + hr * ep[k][0], hy + hr * ep[k][1], er, 12);
            sr.setColor(0.03f, 0.03f, 0.05f, 1f); sr.circle(hx + hr * ep[k][0] + er * 0.25f, hy + hr * ep[k][1], er * 0.5f, 10);
        }
        if (s.hetero) {
            sr.setColor(0.08f, 0.03f, 0.04f, 1f);
            sr.triangle(hx + hr * 0.98f, hy - hr * 0.1f, hx + hr * 0.45f, hy - hr * 0.4f, hx + hr * 0.45f, hy + hr * 0.05f);
            sr.setColor(1f, 1f, 1f, 1f);
            sr.triangle(hx + hr * 0.9f, hy - hr * 0.12f, hx + hr * 0.75f, hy - hr * 0.12f, hx + hr * 0.82f, hy - hr * 0.3f);
        } else {
            sr.setColor(0.08f, 0.04f, 0.04f, 1f);
            sr.rectLine(hx + hr * 0.4f, hy - hr * 0.35f, hx + hr * 0.9f, hy - hr * 0.25f, S * 0.02f);
        }
    }
}
