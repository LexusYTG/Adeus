package com.lexus2026.adeux.logica;

import java.util.Random;

/**
 * Campo estelar procedural de UNA galaxia, con la misma lógica de carga local que Cosmos (cero objetos por estrella).
 * No hay nada precalculado ni guardado: la densidad de la galaxia es una FUNCIÓN analítica de su forma (bulbo, barra, brazos,
 * halo, grumos), y cada nodo del árbol de celdas se calcula SOLO cuando alguien lo mira, y queda en una caché acotada
 * (como los trozos de Cosmos). Las estrellas de una celda se generan al vuelo y de forma determinista (hash celda+índice)
 * únicamente cuando la celda se ve grande; lejos, las celdas vecinas se acumulan en un nodo superior (un punto = miles
 * de estrellas). Nivel 0 = hoja de 4096x4096 celdas (0,34 u en una galaxia de radio 700); nivel NIV-1 = 4x4.
 */
public final class CampoEstelar {
    public static final int NIV = 11, N0 = 4096;
    /** Estrellas de una galaxia de radio 700 (cientos de millones); escala con el área del disco. */
    public static final float ESTRELLAS_700 = 4.0e8f;
    static final float TAU = 6.2831855f;
    static final int CM = 1 << 16;                 // ranuras de la caché de nodos (mapeo directo)

    public final int galId, seed;
    public final float R, total;
    /** Siempre listo: no hay nada que construir. */
    public final boolean listo = true;

    private final byte tipo;
    private final int brazos;
    private final float fBulbo, pitch, fase, barra, orient, ecc, Rn;
    private final float[] cl;                      // grumos de una irregular (x, y, sigma) × n
    private final float[] t3 = new float[3];
    private final float k;                         // estrellas por unidad de densidad·área

    private long[] ckey;
    private float[] ccnt, czs, ccol;
    private float tc, tz, tcl;

    public CampoEstelar(Galaxia g) {
        galId = g.id; seed = g.seed; R = g.radio;
        total = ESTRELLAS_700 * (R / 700f) * (R / 700f);
        tipo = g.tipo; brazos = Math.max(1, g.brazos); fBulbo = g.fBulbo; pitch = g.pitch; fase = g.fase; barra = g.barra;
        orient = g.orient; ecc = g.ecc; Rn = g.radioNucleo();
        if (tipo == Galaxia.IRREGULAR) {            // mismos grumos que Galaxia.punto
            Random q = new Random(seed ^ 0x5DEECE66DL);
            int n = 3 + q.nextInt(4);
            cl = new float[n * 3];
            for (int i = 0; i < n; i++) {
                float d = R * 0.55f * (float) Math.sqrt(q.nextFloat()), a = q.nextFloat() * TAU;
                cl[i * 3] = d * (float) Math.cos(a); cl[i * 3 + 1] = d * (float) Math.sin(a); cl[i * 3 + 2] = R * (0.12f + 0.12f * q.nextFloat());
            }
        } else cl = null;
        // normalización: integral numérica de la densidad sobre el plano
        int M = 128; float S = 2f * R / M, z = 0f;
        for (int j = 0; j < M; j++) for (int i = 0; i < M; i++) {
            dens(-R + (i + 0.5f) * S, -R + (j + 0.5f) * S, t3);
            z += t3[0];
        }
        z *= S * S;
        k = z > 0f ? total / z : 0f;
    }

    private static void acc(float[] o, float p, float sz, float c) {
        if (p <= 0f) return;
        o[0] += p; o[1] += p * sz * sz; o[2] += p * c;
    }

    private static float gauss(float d, float s) { return (float) Math.exp(-0.5f * d * d / (s * s)) / (s * 2.5066283f); }

    private static float envuelve(float a) {
        a = (float) (a % 6.283185307179586);
        if (a > 3.1415927f) a -= TAU; else if (a < -3.1415927f) a += TAU;
        return a;
    }

    /** Densidad superficial relativa en (x, y) locales: o = {Σ densidad, Σ densidad·σz², Σ densidad·color}. Misma mezcla que Galaxia.punto. */
    private void dens(float x, float y, float[] o) {
        o[0] = 0f; o[1] = 0f; o[2] = 0f;
        float r2 = x * x + y * y, r = (float) Math.sqrt(r2);
        if (r > R) return;
        float wB = fBulbo, wD = 1f - wB;
        // bulbo: |gauss| radial
        float sg = Rn * 1.125f, reff = (float) Math.sqrt(r2 + 0.0144f * sg * sg);
        float pb = wB * (float) Math.exp(-r2 / (2f * sg * sg)) / (sg * 2.5066283f * 3.1415927f * reff);
        acc(o, pb, Rn * 0.45f * (1f - 0.3f * Math.min(r / Rn, 1.5f)), 0.925f);
        if (tipo == Galaxia.ELIPTICA) {
            float c = (float) Math.cos(orient), s = (float) Math.sin(orient);
            float u = x * c + y * s, v = -x * s + y * c;
            float sx = R * 0.30f, sy = R * 0.30f * (1f - ecc);
            float p = wD * (float) Math.exp(-0.5f * (u * u / (sx * sx) + v * v / (sy * sy))) / (TAU * sx * sy);
            acc(o, p, R * 0.10f * (1f - 0.5f * ecc), 0.80f);
            return;
        }
        if (tipo == Galaxia.IRREGULAR) {
            float p = 0f; int n = cl.length / 3;
            for (int i = 0; i < n; i++) {
                float dx = x - cl[i * 3], dy = y - cl[i * 3 + 1], sg2 = cl[i * 3 + 2];
                p += (float) Math.exp(-0.5f * (dx * dx + dy * dy) / (sg2 * sg2)) / (TAU * sg2 * sg2);
            }
            acc(o, wD * p / n, R * 0.04f, 0.275f);
            return;
        }
        // disco: espiral, barrada o lenticular
        float ang = (float) Math.atan2(y, x);
        float zd = 6f * (1f - 0.7f * r / R);
        float wRest = wD;
        if (tipo == Galaxia.BARRADA) {
            float bl = R * 0.26f;
            if (r >= 0.15f * bl && r <= bl) {
                float pbar = 0f;
                for (int d = 0; d < 2; d++) pbar += gauss(envuelve(ang - barra - d * 3.1415927f), 0.07f);
                acc(o, wD * 0.35f * 0.5f * pbar / (0.85f * bl * r), zd * 0.5f, 0.70f);
            }
            wRest = wD * 0.65f;
        }
        float r0 = 0.8f * Rn;
        if (r < r0) return;
        float d0 = 1f / (3.1415927f * (R * R - r0 * r0));
        float pa = tipo == Galaxia.LENTICULAR ? 0f : 0.72f;
        if (pa > 0f) {
            float base = tipo == Galaxia.BARRADA ? barra : fase;
            float lg = (float) Math.log(1f + 2.2f * r / R) * pitch, sa = 0f;
            for (int q = 0; q < brazos; q++) sa += gauss(envuelve(ang - base - lg - q * TAU / brazos), 0.26f);
            acc(o, wRest * pa * d0 * TAU * sa / brazos, zd, 0.35f);
        }
        acc(o, wRest * (1f - pa) * d0, zd, tipo == Galaxia.LENTICULAR ? 0.675f : 0.35f);
    }

    /** Datos del nodo (L, i, j), calculados al vuelo y cacheados: out = {estrellas, sigma de altura, color}. false si está vacío. */
    public boolean nodo(int L, int i, int j, float[] out) {
        if (ckey == null) {
            ckey = new long[CM]; java.util.Arrays.fill(ckey, -1L);
            ccnt = new float[CM]; czs = new float[CM]; ccol = new float[CM];
        }
        long key = ((long) L << 50) | ((long) i << 25) | (long) j;
        int h = mix((int) (key ^ (key >>> 32))) & (CM - 1);
        if (ckey[h] != key) {
            calcular(L, i, j);
            ckey[h] = key; ccnt[h] = tc; czs[h] = tz; ccol[h] = tcl;
        }
        out[0] = ccnt[h]; out[1] = czs[h]; out[2] = ccol[h];
        return out[0] >= 0.5f;
    }

    private void calcular(int L, int i, int j) {
        int n = N0 >> L, ss = L <= 2 ? 1 : L <= 4 ? 2 : L <= 7 ? 3 : 4;
        float S = 2f * R / n, cell = S / ss, sa = 0f, sv = 0f, sc = 0f;
        for (int b = 0; b < ss; b++) for (int a = 0; a < ss; a++) {
            dens(-R + i * S + (a + 0.5f) * cell, -R + j * S + (b + 0.5f) * cell, t3);
            sa += t3[0]; sv += t3[1]; sc += t3[2];
        }
        if (sa <= 0f) { tc = 0f; tz = 0.5f; tcl = 0.5f; return; }
        tc = sa / (ss * ss) * S * S * k;
        tz = (float) Math.sqrt(Math.max(sv / sa, 0.25f));
        tcl = Math.max(0f, Math.min(1f, sc / sa));
    }

    /**
     * Estrella del campo más cercana a un punto (coordenadas locales de la galaxia), generada igual que al dibujarla.
     * out = {x, y, z} locales; sd[0] = su semilla (identidad estable). Devuelve la distancia al cuadrado, o -1 si no hay.
     * Se saltan las semillas de excl (ya convertidas en sistema). Recorre anillos de celdas hoja desde la del punto y corta en cuanto no puede haber algo más cerca.
     */
    public float masCercana(float px, float py, float pz, float[] out, long[] sd, java.util.Set<Long> excl) {
        float S = 2f * R / N0;
        int ci = (int) Math.floor((px + R) / S), cj = (int) Math.floor((py + R) / S);
        float best = Float.MAX_VALUE;
        float[] nd3 = new float[3];
        int rgMax = Math.min(40, (int) Math.ceil(4f / S));          // en zonas ralas (halo, bordes) la estrella más cercana está más lejos
        for (int rg = 0; rg <= rgMax; rg++) {
            if (rg >= 2) { float lb = (rg - 1) * S; if (best < lb * lb) break; }
            for (int j = cj - rg; j <= cj + rg; j++) for (int i = ci - rg; i <= ci + rg; i++) {
                if (Math.max(Math.abs(i - ci), Math.abs(j - cj)) != rg) continue;
                if (i < 0 || j < 0 || i >= N0 || j >= N0) continue;
                if (!nodo(0, i, j, nd3)) continue;
                int nd = Math.max(1, (int) Math.min(nd3[0], 1500f));      // igual que al dibujar: una celda con 0,5–2 estrellas dibuja una, y también se puede entrar
                float zsd = nd3[1];
                int hb = seed * 0x9E3779B1 ^ (i * 73856093) ^ (j * 19349663);
                for (int q = 0; q < nd; q++) {
                    int h0 = mix(hb + q * 0x2545F491);
                    int h1 = mix(h0 + 0x68E31DA4), h2 = mix(h1 + 0x1B873593), h3 = mix(h2 + 0x2C1B3C6D);
                    float x = -R + (i + u01(h0)) * S, y = -R + (j + u01(h1)) * S;
                    float z = (u01(h2) + u01(h3) - 1f) * zsd * 2.4f;
                    float dx = x - px, dy = y - py, dz = z - pz, d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 >= best) continue;
                    long id = ((long) h0 << 32) ^ (h1 & 0xFFFFFFFFL) ^ ((long) seed * 0x9E3779B97F4A7C15L);
                    if (excl != null && excl.contains(id)) continue;
                    best = d2; out[0] = x; out[1] = y; out[2] = z; sd[0] = id;
                }
            }
        }
        return best == Float.MAX_VALUE ? -1f : best;
    }

    /** Hash entero barato (determinista) y su paso a [0,1). */
    public static int mix(int h) {
        h ^= h >>> 16; h *= 0x7feb352d; h ^= h >>> 15; h *= 0x846ca68b; h ^= h >>> 16;
        return h;
    }

    public static float u01(int h) { return (h >>> 8) * (1f / 16777216f); }
}
