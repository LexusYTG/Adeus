package com.lexus2026.adeux.logica;

import java.util.ArrayList;
import java.util.Random;

/**
 * Campo de galaxias del universo, procedural y determinista a partir de una semilla.
 * El espacio se divide en celdas cúbicas (CELDA). Cada celda se genera SOLO cuando alguien la mira, y cada galaxia
 * ocupa en ella apenas STR floats (posición, radio, tipo, semilla, órbita): nada de objetos, nombres ni sistemas.
 * El objeto Galaxia completo (forma, nombre) se construye al vuelo solo para las pocas que están cerca.
 * Cada celda tiene como mucho un "sitio": una galaxia aislada (lo normal), un par que se orbita o un grupo compacto.
 * No es seguro entre hilos: cada hilo (render, simulación) usa su propia instancia con la misma semilla.
 */
public final class Cosmos {
    public static final float CELDA = 20000f;
    public static final int RXY = 162, RZ = 162, NXY = 2 * RXY + 1, NZ = 2 * RZ + 1;
    /** floats por galaxia: x, y, z, radio, tipo, semilla(bits), orbR, orbFase, orbW, ox, oy, sitio*16+índice */
    public static final int STR = 12;
    static final int BJ = 32 - Integer.numberOfLeadingZeros(2 * RXY), BK = 32 - Integer.numberOfLeadingZeros(2 * RZ);
    /** Radio aproximado del universo (para el zoom máximo). */
    public static final float RADIO_UNIVERSO = (RXY + 0.5f) * CELDA;
    static final float[] VACIA = new float[0];
    static final float TAU = 6.2831855f;
    static final float MARGEN = 4800f;           // las galaxias de un sitio nunca se salen de su celda

    /** Semilla especial: un universo sin galaxias (el modo creador empieza vacío; las pone el jugador). */
    public static final long VACIO = Long.MIN_VALUE + 7L;
    public final long semilla;
    static final int NC = (NXY + 7) >> 3;
    private final float[][][] trozos = new float[NC * NC * NC][][];   // trozos de 8x8x8 celdas, se reservan recién al tocarlos

    public Cosmos(long semilla) { this.semilla = semilla; }

    static int idx(int i, int j, int k) { return ((k + RZ) * NXY + (j + RXY)) * NXY + (i + RXY); }

    /** Las celdas forman una esfera, no un cubo. */
    public static boolean dentro(int i, int j, int k) {
        return i * i + j * j + k * k <= RXY * RXY;
    }

    public static int celdaDe(float v) { return (int) Math.floor((v + CELDA * 0.5f) / CELDA); }

    long mezcla(int i, int j, int k, long sal) {
        long h = semilla * 0x9E3779B97F4A7C15L + i * 0xC2B2AE3D27D4EB4FL + j * 0x165667B19E3779F9L + k * 0x27D4EB2F165667C5L + sal;
        h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 29;
        return h;
    }

    float lat(int a, int b, int c, long sal) { return (mezcla(a, b, c, sal) >>> 40) / (float) (1L << 24); }

    /** Ruido de valor suave (0..1): da estructura a gran escala (cúmulos, filamentos y vacíos). */
    float ruido(float x, float y, float z, long sal) {
        int a = (int) Math.floor(x), b = (int) Math.floor(y), c = (int) Math.floor(z);
        float fx = x - a, fy = y - b, fz = z - c;
        fx = fx * fx * (3f - 2f * fx); fy = fy * fy * (3f - 2f * fy); fz = fz * fz * (3f - 2f * fz);
        float v00 = lat(a, b, c, sal) + (lat(a + 1, b, c, sal) - lat(a, b, c, sal)) * fx;
        float v10 = lat(a, b + 1, c, sal) + (lat(a + 1, b + 1, c, sal) - lat(a, b + 1, c, sal)) * fx;
        float v01 = lat(a, b, c + 1, sal) + (lat(a + 1, b, c + 1, sal) - lat(a, b, c + 1, sal)) * fx;
        float v11 = lat(a, b + 1, c + 1, sal) + (lat(a + 1, b + 1, c + 1, sal) - lat(a, b + 1, c + 1, sal)) * fx;
        float v0 = v00 + (v10 - v00) * fy, v1 = v01 + (v11 - v01) * fy;
        return v0 + (v1 - v0) * fz;
    }

    /** Datos compactos de una celda (múltiplo de STR floats; vacío si no hay nada). */
    public float[] celda(int i, int j, int k) {
        if (semilla == VACIO || !dentro(i, j, k)) return VACIA;
        int a = i + RXY, b = j + RXY, c = k + RZ;
        int t = ((c >> 3) * NC + (b >> 3)) * NC + (a >> 3);
        float[][] tz = trozos[t];
        if (tz == null) { tz = new float[512][]; trozos[t] = tz; }
        int n = ((c & 7) << 6) | ((b & 7) << 3) | (a & 7);
        float[] d = tz[n];
        if (d == null) { d = generar(i, j, k); tz[n] = d; }
        return d;
    }

    static final float DISP = 2.2f;

    float potencial(float x, float y, float z) {
        return 0.62f * ruido(x / 3.5f, y / 3.5f, z / 3.5f, 11L) + 0.38f * ruido(x / 1.6f, y / 1.6f, z / 1.6f, 29L);
    }

    float contraste(int i, int j, int k) {
        float h = 0.75f;
        float c = potencial(i, j, k);
        float lap = potencial(i + h, j, k) + potencial(i - h, j, k) + potencial(i, j + h, k) + potencial(i, j - h, k)
                + potencial(i, j, k + h) + potencial(i, j, k - h) - 6f * c;
        return lap / (h * h);
    }

    void desplazamiento(int i, int j, int k, float[] o) {
        float h = 0.5f, q = 1f / (2f * h);
        float gx = (potencial(i + h, j, k) - potencial(i - h, j, k)) * q;
        float gy = (potencial(i, j + h, k) - potencial(i, j - h, k)) * q;
        float gz = (potencial(i, j, k + h) - potencial(i, j, k - h)) * q;
        o[0] = Math.max(-0.9f, Math.min(0.9f, -DISP * gx));
        o[1] = Math.max(-0.9f, Math.min(0.9f, -DISP * gy));
        o[2] = Math.max(-0.9f, Math.min(0.9f, -DISP * gz));
    }

    public float densidad(int i, int j, int k) {
        return Math.max(0.04f, Math.min(0.97f, 0.5f + 1.0f * contraste(i, j, k)));
    }

    static int sitioDe(float u, float rho) {
        float pPar = 0.18f, pGrupo = 0.06f + 0.30f * rho * rho;
        return u < pGrupo ? 2 : u < pGrupo + pPar ? 1 : 0;
    }

    static int semillaMorfologia(Random r, float rho) {
        float pE = 0.07f + 0.60f * rho * rho, pL = 0.07f + 0.22f * rho, pI = 0.02f + 0.16f * (1f - rho);
        float pS = Math.max(0.1f, 1f - pE - pL - pI);
        float tot = pE + pL + pI + pS;
        float u = r.nextFloat() * tot;
        byte quiere = u < pE ? Galaxia.ELIPTICA : u < pE + pL ? Galaxia.LENTICULAR : u < pE + pL + pI ? Galaxia.IRREGULAR
                : (r.nextFloat() < 0.6f ? Galaxia.ESPIRAL : Galaxia.BARRADA);
        int sd = r.nextInt();
        for (int t = 0; t < 24; t++) {
            if (Galaxia.deSemilla(sd, 0f, 0f, 0f).tipo == quiere) break;
            sd = r.nextInt();
        }
        return sd;
    }

    public static final int RLOC = 6;
    static final float NUBE_KEEP = 0.007f;

    public float[] nube() {
        if (semilla == VACIO) return VACIA;
        float[] out = new float[8192 * 4];
        int n = 0;
        float[] dz3 = new float[3];
        for (int k = -RZ; k <= RZ; k++) for (int j = -RXY; j <= RXY; j++) for (int i = -RXY; i <= RXY; i++) {
            if (!dentro(i, j, k)) continue;
            long hs = mezcla(i, j, k, 77L);
            if (((hs >>> 20) & 1023) >= (int) (NUBE_KEEP * 1024f)) continue;
            float p = densidad(i, j, k);
            Random r = new Random(mezcla(i, j, k, 1L));
            if (r.nextFloat() > p) continue;
            float u = r.nextFloat();
            int sitio = sitioDe(u, p);
            if (sitio == 2) r.nextInt(3);
            desplazamiento(i, j, k, dz3);
            float bx = (i + dz3[0] + (r.nextFloat() - 0.5f) * 0.35f) * CELDA, by = (j + dz3[1] + (r.nextFloat() - 0.5f) * 0.35f) * CELDA;
            float bz = (k + dz3[2] + (r.nextFloat() - 0.5f) * 0.35f) * CELDA;
            if (n + 4 > out.length) out = java.util.Arrays.copyOf(out, out.length * 2);
            out[n++] = bx; out[n++] = by; out[n++] = bz; out[n++] = 0.5f + 0.5f * ((hs >>> 40) & 255) / 255f;
        }
        return java.util.Arrays.copyOf(out, n);
    }

    private float[] generar(int i, int j, int k) {
        Random r = new Random(mezcla(i, j, k, 1L));
        float p = densidad(i, j, k);
        if (r.nextFloat() > p) return VACIA;
        float u = r.nextFloat();
        int sitio = sitioDe(u, p);
        int n = sitio == 0 ? 1 : sitio == 1 ? 2 : 3 + r.nextInt(3);
        float[] dz3 = new float[3];
        desplazamiento(i, j, k, dz3);
        float bx = (i + dz3[0] + (r.nextFloat() - 0.5f) * 0.35f) * CELDA, by = (j + dz3[1] + (r.nextFloat() - 0.5f) * 0.35f) * CELDA;
        float bz = (k + dz3[2] + (r.nextFloat() - 0.5f) * 0.35f) * CELDA;
        float[] d = new float[n * STR];
        int[] sem = new int[n];
        Galaxia[] f = new Galaxia[n];
        for (int m = 0; m < n; m++) { sem[m] = semillaMorfologia(r, p); f[m] = Galaxia.deSemilla(sem[m], 0f, 0f, 0f); }
        float[] rad = new float[n];
        for (int m = 0; m < n; m++) rad[m] = f[m].radio * (sitio == 2 ? 0.65f : 1f);
        if (sitio == 2) rad[0] = f[0].radio * 0.8f;
        float sentido = r.nextBoolean() ? 1f : -1f;
        float fase0 = r.nextFloat() * TAU;
        for (int m = 0; m < n; m++) {
            int o = m * STR;
            d[o] = bx; d[o + 1] = by; d[o + 2] = bz; d[o + 3] = rad[m]; d[o + 4] = f[m].tipo;
            d[o + 5] = Float.intBitsToFloat(sem[m]); d[o + 9] = bx; d[o + 10] = by; d[o + 11] = sitio * 16 + m;
        }
        if (sitio == 1) {                                          // par: ambas giran alrededor del baricentro común
            float sep = (rad[0] + rad[1]) * (1.25f + 0.9f * r.nextFloat());
            float m0 = rad[0] * rad[0], m1 = rad[1] * rad[1];
            float vrel = 3.5e-6f * (0.7f + 0.6f * r.nextFloat());
            float w = sentido * vrel / sep;
            d[6] = sep * m1 / (m0 + m1); d[7] = fase0; d[8] = w;
            d[STR + 6] = sep * m0 / (m0 + m1); d[STR + 7] = fase0 + 3.14159f; d[STR + 8] = w;
        } else if (sitio == 2) {                                   // grupo: una dominante quieta y las demás orbitándola
            float rm = 0f;
            for (int m = 1; m < n; m++) rm = Math.max(rm, rad[m]);
            for (int m = 1; m < n; m++) {
                int o = m * STR;
                float ro = rad[0] + rm * (0.8f + 1.3f * (m - 1));
                d[o + 6] = ro; d[o + 7] = r.nextFloat() * TAU; d[o + 8] = sentido * 3.0e-6f / ro;
                d[o + 2] = bz + (r.nextFloat() - 0.5f) * 500f;
            }
        }
        // posición inicial coherente (t = 0)
        float[] pos = new float[2];
        for (int m = 0; m < n; m++) { posicion(d, m * STR, 0.0, pos); d[m * STR] = pos[0]; d[m * STR + 1] = pos[1]; }
        return d;
    }

    /** Centro (x, y) de la galaxia que empieza en d[o] en el instante t. */
    public static void posicion(float[] d, int o, double t, float[] out) {
        float orbR = d[o + 6];
        if (orbR <= 0f) { out[0] = d[o]; out[1] = d[o + 1]; return; }
        double a = (d[o + 7] + (double) d[o + 8] * t) % 6.283185307179586;
        out[0] = d[o + 9] + orbR * (float) Math.cos(a); out[1] = d[o + 10] + orbR * (float) Math.sin(a);
    }

    public static int idDe(int i, int j, int k, int n) {
        return Galaxia.BASE_PROC | ((i + RXY) << (3 + BK + BJ)) | ((j + RXY) << (3 + BK)) | ((k + RZ) << 3) | n;
    }

    /** Construye el objeto Galaxia (con forma y nombre) de la entrada que empieza en d[o], en el instante t. */
    Galaxia aGalaxia(int i, int j, int k, int n, float[] d, int o, double t) {
        Galaxia g = Galaxia.deSemilla(Float.floatToRawIntBits(d[o + 5]), 0f, 0f, d[o + 2]);
        g.id = idDe(i, j, k, n);
        g.radio = d[o + 3]; g.orbR = d[o + 6]; g.orbFase = d[o + 7]; g.orbW = d[o + 8]; g.ox = d[o + 9]; g.oy = d[o + 10];
        int sitio = (int) d[o + 11] >> 4, idx = (int) d[o + 11] & 15;
        g.grupo = (byte) sitio;
        g.cx = d[o]; g.cy = d[o + 1];
        g.actualizar(t);
        // el nombre depende del sitio (catálogo común) y del tipo de la galaxia; las coordenadas son las del centro del sitio
        float sx = g.orbR > 0f ? g.ox : d[o], sy = g.orbR > 0f ? g.oy : d[o + 1];
        Random rn = new Random(mezcla(i, j, k, 7L));
        g.nombre = Nombres.galaxia(rn, g.tipo, sitio, idx, sx, sy, d[o + 2]);
        return g;
    }

    /** Una galaxia por su id (null si no existe en este universo). */
    public Galaxia porId(int id, double t) {
        if (!Galaxia.esProcedural(id)) return null;
        int n = id & 7, k = ((id >> 3) & ((1 << BK) - 1)) - RZ, j = ((id >> (3 + BK)) & ((1 << BJ) - 1)) - RXY, i = ((id >> (3 + BK + BJ)) & ((1 << BJ) - 1)) - RXY;
        float[] d = celda(i, j, k);
        if ((n + 1) * STR > d.length) return null;
        return aGalaxia(i, j, k, n, d, n * STR, t);
    }

    /** Galaxias cuyo centro está a menos de radio·margen del punto. Construye objetos solo para las que cumplen. */
    public void cercanas(float x, float y, float z, float margen, double t, ArrayList<Galaxia> out) {
        float reach = 1300f * margen + 6000f + CELDA * 0.6f;
        int i0 = celdaDe(x - reach), i1 = celdaDe(x + reach), j0 = celdaDe(y - reach), j1 = celdaDe(y + reach);
        int k0 = celdaDe(z - reach), k1 = celdaDe(z + reach);
        float[] pos = new float[2];
        for (int k = k0; k <= k1; k++) for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float[] d = celda(i, j, k);
            for (int o = 0, n = 0; o < d.length; o += STR, n++) {
                posicion(d, o, t, pos);
                float dx = pos[0] - x, dy = pos[1] - y, dz = d[o + 2] - z;
                float lim = d[o + 3] * margen;
                if (dx * dx + dy * dy + dz * dz <= lim * lim) out.add(aGalaxia(i, j, k, n, d, o, t));
            }
        }
    }

    /** La galaxia más cercana a un punto (recorre todo el campo; se usa una sola vez, al empezar). */
    public Galaxia masCercana(float x, float y, float z, double t) {
        float[] pos = new float[2];
        float mejor = Float.MAX_VALUE; int bi = 0, bj = 0, bk = 0, bn = -1;
        int i0 = celdaDe(x), j0 = celdaDe(y), k0 = celdaDe(z), tope = 2 * RXY + 1, hallado = -1;
        for (int r = 0; r <= tope; r++) {
            if (hallado >= 0 && r > hallado + 2) break;
            for (int k = k0 - Math.min(r, RZ * 2); k <= k0 + Math.min(r, RZ * 2); k++) for (int j = j0 - r; j <= j0 + r; j++) for (int i = i0 - r; i <= i0 + r; i++) {
                if (Math.max(Math.abs(i - i0), Math.max(Math.abs(j - j0), Math.abs(k - k0))) != r) continue;
                float[] d = celda(i, j, k);
                for (int o = 0, n = 0; o < d.length; o += STR, n++) {
                    posicion(d, o, t, pos);
                    float dx = pos[0] - x, dy = pos[1] - y, dz = d[o + 2] - z;
                    float q = dx * dx + dy * dy + dz * dz;
                    if (q < mejor) { mejor = q; bi = i; bj = j; bk = k; bn = n; if (hallado < 0) hallado = r; }
                }
            }
        }
        if (bn < 0) return null;
        float[] d = celda(bi, bj, bk);
        return aGalaxia(bi, bj, bk, bn, d, bn * STR, t);
    }
}
