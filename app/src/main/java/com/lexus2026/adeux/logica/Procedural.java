package com.lexus2026.adeux.logica;

import static com.lexus2026.adeux.logica.Util.*;

/**
 * Generador procedural de organismos en 3D. No hay modelos prehechos: cada cuadro se genera la malla completa
 * a partir de los genes de forma del linaje (Life.M_*), su plan corporal (tipos de célula) y el tiempo.
 *
 * Animales: una columna vertebral de anillos (cola, torso, cuello, cabeza) cuyo perfil de radios sale de los genes,
 * ondulada por una onda que viaja a lo largo del cuerpo; patas de dos huesos con cinemática inversa que se apoyan
 * en el relieve real; aletas, ojos, cuernos y crestas generados sobre esa columna.
 * Plantas: ramas recursivas (tipo L-system) cuyo ángulo, largo y ramificación salen de los genes; una ráfaga que
 * viaja por el espacio y el tiempo las dobla más cuanto más altas y más finas son.
 * Todo se deforma en el tiempo (ondas, marcha, viento, respiración) y en el espacio (curvatura del cuerpo,
 * apoyo de las patas en el terreno, fase del viento según la posición).
 */
final class Procedural {
    private Procedural() {}

    /** Dónde se escriben los triángulos y cómo se consulta el relieve. */
    abstract static class Ctx {
        abstract void tri(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float col);
        abstract float suelo(float x, float z);
        float tagT, tagPh, tagAmp, tagHip, tagFoot;
    }

    /** Colores de un cuerpo: lomo, vientre, color del patrón y cómo se reparte. */
    static final class Est {
        float r, g, b, r2, g2, b2, pr, pg, pb, pat, freq;
        boolean manchas;
        Est set(float r, float g, float b) {
            this.r = r; this.g = g; this.b = b; r2 = r; g2 = g; b2 = b; pr = r; pg = g; pb = b; pat = 0f; freq = 3f; manchas = false;
            return this;
        }
    }

    /** Un animal individual: sus genes (con variación propia), su plan corporal y su estilo. */
    static final class Cuerpo {
        final float[] g = new float[Life.MN];
        float cD, cM, cS, cE, lc;
        float sz, ph, rad, fr = 1f, walkF = 1f;
        boolean mar;
        int pares = 2, cuernos, ojos;
        final Est est = new Est();
    }

    /** Una planta, alga o esponja individual. tipo: 0 terrestre, 1 alga, 2 esponja o coral. */
    static final class Planta {
        int tipo, seed;
        final float[] g = new float[Life.MN];
        float c, cF, cE;
        float x, y, z, kk, h1, h2, sz = 1f, pat;
        final float[] a = new float[3], b = new float[3];
    }

    // ------------------------------------------------------------------ utilidades
    static float lr(float a, float b, float t) { return a + (b - a) * t; }
    static float sstep(float a, float b, float x) { float t = cl((x - a) / (b - a)); return t * t * (3f - 2f * t); }

    /** Azar determinista 0..1 a partir de dos enteros. */
    static float h01(int a, int b) {
        int h = a * 374761393 + b * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xffff) / 65535f;
    }

    /** Un triángulo con sombreado por su normal (luz fija desde arriba y un costado; sin cara trasera). */
    static void T(Ctx m, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float r, float g, float b) {
        float ux = bx - ax, uy = by - ay, uz = bz - az, vx = cx - ax, vy = cy - ay, vz = cz - az;
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float sh = 0.8f;
        if (l > 1e-9f) sh = 0.66f + 0.34f * Math.abs((nx * 0.30f + ny * 0.80f + nz * 0.52f) / l);
        m.tri(ax, ay, az, bx, by, bz, cx, cy, cz, Escena.cb(r * sh, g * sh, b * sh, 1f));
    }

    /** Octaedro (ojos, hojas, burbujas): 8 triángulos. */
    static void esfera(Ctx m, float x, float y, float z, float rx, float ry, float rz, float rot, float r, float g, float b) {
        float c = (float) Math.cos(rot), s = (float) Math.sin(rot);
        float ax = x + c * rx, az = z + s * rx, bx = x - c * rx, bz = z - s * rx;
        float cx = x - s * rz, cz = z + c * rz, dx = x + s * rz, dz = z - c * rz;
        float ty = y + ry, by = y - ry;
        T(m, ax, y, az, cx, y, cz, x, ty, z, r, g, b);
        T(m, cx, y, cz, bx, y, bz, x, ty, z, r, g, b);
        T(m, bx, y, bz, dx, y, dz, x, ty, z, r, g, b);
        T(m, dx, y, dz, ax, y, az, x, ty, z, r, g, b);
        T(m, ax, y, az, cx, y, cz, x, by, z, r * 0.8f, g * 0.8f, b * 0.8f);
        T(m, cx, y, cz, bx, y, bz, x, by, z, r * 0.8f, g * 0.8f, b * 0.8f);
        T(m, bx, y, bz, dx, y, dz, x, by, z, r * 0.8f, g * 0.8f, b * 0.8f);
        T(m, dx, y, dz, ax, y, az, x, by, z, r * 0.8f, g * 0.8f, b * 0.8f);
    }

    // ------------------------------------------------------------------ superficie de revolución con perfil variable (loft)
    private static final int MAXR = 16, MAXK = 8;
    private static final float[] VX = new float[MAXR * MAXK], VY = new float[MAXR * MAXK], VZ = new float[MAXR * MAXK];
    private static final float[] FSX = new float[MAXR], FSZ = new float[MAXR], FUX = new float[MAXR], FUY = new float[MAXR], FUZ = new float[MAXR],
            FTX = new float[MAXR], FTY = new float[MAXR], FTZ = new float[MAXR];
    private static final float[] CO = new float[MAXK], SI = new float[MAXK];
    private static float colR, colG, colB;

    /** Marco local (tangente, lado, arriba) de cada anillo a lo largo de la curva. */
    private static void marcos(float[] cx, float[] cy, float[] cz, int n) {
        for (int i = 0; i < n; i++) {
            int a = i > 0 ? i - 1 : i, b = i < n - 1 ? i + 1 : i;
            float tx = cx[b] - cx[a], ty = cy[b] - cy[a], tz = cz[b] - cz[a];
            float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
            if (tl < 1e-9f) { tx = 1f; ty = 0f; tz = 0f; tl = 1f; }
            tx /= tl; ty /= tl; tz /= tl;
            float sx = -tz, sz = tx;
            float sl = (float) Math.sqrt(sx * sx + sz * sz);
            if (sl < 1e-5f) { sx = 1f; sz = 0f; } else { sx /= sl; sz /= sl; }
            FTX[i] = tx; FTY[i] = ty; FTZ[i] = tz;
            FSX[i] = sx; FSZ[i] = sz;
            FUX[i] = -sz * ty; FUY[i] = sz * tx - sx * tz; FUZ[i] = sx * ty;
        }
    }

    /** Color de la cara (anillo i, lado k): lomo oscuro, vientre claro, rayas o manchas del patrón, luz según la orientación. */
    private static void colorear(Est e, float u, int i, int k, float sinMid) {
        float w = sstep(0.15f, -0.6f, sinMid);
        float r = lr(e.r, e.r2, w), g = lr(e.g, e.g2, w), b = lr(e.b, e.b2, w);
        if (e.pat > 0.02f) {
            float f = 0f;
            if (!e.manchas) {
                float band = (float) Math.sin(u * e.freq * 6.2831855f);
                if (band > 0.3f) f = e.pat * sstep(0.3f, 0.7f, band) * (1f - w * 0.7f);
            } else {
                float hh = (((i * 73856093) ^ (k * 19349663)) & 1023) / 1023f;
                if (hh < 0.30f) f = e.pat * (1f - w * 0.8f);
            }
            r = lr(r, e.pr, f); g = lr(g, e.pg, f); b = lr(b, e.pb, f);
        }
        float light = 0.78f + 0.22f * sinMid;
        colR = r * light; colG = g * light; colB = b * light;
    }

    /**
     * Cuerpo generado como secciones elípticas (rw ancho, rh alto) a lo largo de una curva. capA y capB cierran los extremos
     * con una punta de esa longitud (0 = abierto).
     */
    static void loft(Ctx m, float[] cx, float[] cy, float[] cz, float[] rw, float[] rh, int n, int K, Est e, float capA, float capB) {
        if (n < 2) return;
        if (n > MAXR) n = MAXR;
        if (K > MAXK) K = MAXK;
        marcos(cx, cy, cz, n);
        for (int k = 0; k < K; k++) {
            float a = k * 6.2831855f / K;
            CO[k] = (float) Math.cos(a); SI[k] = (float) Math.sin(a);
        }
        for (int i = 0; i < n; i++) for (int k = 0; k < K; k++) {
            int q = i * K + k;
            VX[q] = cx[i] + FSX[i] * rw[i] * CO[k] + FUX[i] * rh[i] * SI[k];
            VY[q] = cy[i] + FUY[i] * rh[i] * SI[k];
            VZ[q] = cz[i] + FSZ[i] * rw[i] * CO[k] + FUZ[i] * rh[i] * SI[k];
        }
        for (int i = 0; i < n - 1; i++) {
            float u = i / (float) (n - 1);
            for (int k = 0; k < K; k++) {
                int k2 = (k + 1) % K;
                float am = (k + 0.5f) * 6.2831855f / K;
                colorear(e, u, i, k, (float) Math.sin(am));
                int a0 = i * K + k, a1 = i * K + k2, b0 = (i + 1) * K + k, b1 = (i + 1) * K + k2;
                T(m, VX[a0], VY[a0], VZ[a0], VX[b0], VY[b0], VZ[b0], VX[b1], VY[b1], VZ[b1], colR, colG, colB);
                T(m, VX[a0], VY[a0], VZ[a0], VX[b1], VY[b1], VZ[b1], VX[a1], VY[a1], VZ[a1], colR, colG, colB);
            }
        }
        if (capA > 0f) {
            float px = cx[0] - FTX[0] * capA, py = cy[0] - FTY[0] * capA, pz = cz[0] - FTZ[0] * capA;
            for (int k = 0; k < K; k++) {
                int k2 = (k + 1) % K;
                colorear(e, 0f, 0, k, (float) Math.sin((k + 0.5f) * 6.2831855f / K));
                T(m, VX[k], VY[k], VZ[k], VX[k2], VY[k2], VZ[k2], px, py, pz, colR, colG, colB);
            }
        }
        if (capB > 0f) {
            int l = n - 1;
            float px = cx[l] + FTX[l] * capB, py = cy[l] + FTY[l] * capB, pz = cz[l] + FTZ[l] * capB;
            for (int k = 0; k < K; k++) {
                int k2 = (k + 1) % K;
                colorear(e, 1f, l, k, (float) Math.sin((k + 0.5f) * 6.2831855f / K));
                T(m, VX[l * K + k], VY[l * K + k], VZ[l * K + k], VX[l * K + k2], VY[l * K + k2], VZ[l * K + k2], px, py, pz, colR, colG, colB);
            }
        }
    }

    // ------------------------------------------------------------------ ANIMAL
    private static final float[] KS = new float[6], KR = new float[6];
    private static final float[] BX = new float[MAXR], BY = new float[MAXR], BZ = new float[MAXR], BRW = new float[MAXR], BRH = new float[MAXR];
    private static final float[] BSX = new float[MAXR], BSZ = new float[MAXR], BUX = new float[MAXR], BUY = new float[MAXR], BUZ = new float[MAXR],
            BTX = new float[MAXR], BTY = new float[MAXR], BTZ = new float[MAXR];
    private static final float[] LX = new float[4], LY = new float[4], LZ = new float[4], LRW = new float[4], LRH = new float[4];
    private static final Est ESTHUESO = new Est().set(0.92f, 0.88f, 0.75f);
    private static final Est ESTPATA = new Est();
    private static final float[] KH = {0f, 0.35f, 0.75f, 1f}, KW = {0.85f, 1.15f, 1.0f, 0.78f};

    /** Radio relativo (0..1+) del cuerpo en la posición s (0 = punta de la cola, 1 = hocico), interpolando los puntos clave. */
    private static float perfil(float s) {
        for (int i = 0; i < 5; i++) {
            if (s <= KS[i + 1] || i == 4) {
                float d = KS[i + 1] - KS[i];
                float t = d < 1e-5f ? 1f : cl((s - KS[i]) / d);
                t = t * t * (3f - 2f * t);
                return KR[i] + (KR[i + 1] - KR[i]) * t;
            }
        }
        return KR[5];
    }

    /**
     * Genera el animal completo. (px, py, pz): en tierra, el punto del suelo bajo el centro; en el mar, el centro del cuerpo.
     * (fx, fz): rumbo. lod: 0 detalle completo, 1 medio, 2 lejano.
     */
    static void animal(Ctx m, Cuerpo b, float px, float py, float pz, float fx, float fz, float t, int lod) {
        final float[] g = b.g;
        final boolean mar = b.mar;
        final float sz = b.sz;
        float lx = lr(0.7f, 1.3f, g[Life.M_LARGO]), hy = lr(0.7f, 1.3f, g[Life.M_ALTO]), wd = lr(0.7f, 1.3f, g[Life.M_ANCHO]);
        float lgG = lr(0.5f, 1.5f, g[Life.M_PATAS]), tl = lr(0.3f, 1.7f, g[Life.M_COLA]), fn = lr(0.4f, 1.6f, g[Life.M_ALETA]);
        float orn = lr(0.4f, 1.6f, g[Life.M_ORNATO]), oj = lr(0.6f, 1.4f, g[Life.M_OJOS]);
        float gut = 0.85f + 0.5f * b.cD;                                      // más tejido digestivo, más panza
        float L = sz * (mar ? 1.15f : 1.25f) * lx;
        float Rh = sz * (mar ? 0.21f : 0.22f) * hy * gut, Rw = sz * (mar ? 0.14f : 0.19f) * wd * gut;
        float hdG = g[Life.M_CABEZA];
        float sT = mar ? lr(0.10f, 0.24f, g[Life.M_COLA]) : lr(0.12f, 0.40f, g[Life.M_COLA]);
        // perfil de radios: punta de cola, base de cola, torso, cuello, cabeza, hocico
        KS[0] = 0f; KS[1] = sT; KS[2] = (sT + 0.74f) * 0.5f; KS[3] = 0.74f; KS[4] = 0.88f; KS[5] = 1f;
        KR[0] = 0.05f;
        KR[1] = mar ? 0.24f : lr(0.30f, 0.50f, g[Life.M_COLA]);
        KR[2] = 1f;
        KR[3] = mar ? 0.88f : lr(0.45f, 0.80f, hdG);
        KR[4] = lr(0.40f, 0.80f, hdG) * (0.9f + 0.4f * b.cS) * (mar ? 1.15f : 1f);     // más células sensoriales, cabeza mayor
        KR[5] = 0.14f;

        int NS = lod == 0 ? 12 : lod == 1 ? 8 : 5;
        int K = lod == 0 ? 8 : lod == 1 ? 6 : 4;
        float rx = -fz, rz = fx;
        float legL = sz * (0.22f * lgG + 0.05f);
        float l1 = 0.55f * legL, l2 = 0.60f * legL;
        float hipH = mar ? 0f : 0.85f * (l1 + l2) + 0.4f * Rh;
        float w = t * (mar ? 7f : 4f) * b.fr + b.ph;                           // fase de la onda del cuerpo
        float walk = t * b.walkF + b.ph;                                       // fase de la marcha
        float neckUp = sz * 0.5f * cl(g[Life.M_CABEZA] + g[Life.M_PATAS] - 0.9f);
        float baseY = mar ? py : py + hipH + sz * 0.012f * (float) Math.sin(2f * walk);
        float amp = sz * (mar ? 0.11f : 0.035f) * (0.6f + 0.8f * g[Life.M_COLA]);
        float rad = Math.max(0.6f, b.rad);
        for (int i = 0; i <= NS; i++) {
            float s = i / (float) NS;
            float along = (s - 0.5f) * L;
            float env = mar ? (float) Math.pow(1f - s, 1.3f) + 0.12f : (1f - s) * (1f - s) * 0.8f + 0.05f;
            // onda que viaja de la cabeza a la cola + curvatura del cuerpo hacia el centro de su ronda
            float lat = amp * env * (float) Math.sin(6.2831855f * s - w) + along * along * 0.5f / rad;
            float yy = baseY;
            if (mar) yy += sz * 0.03f * (float) Math.sin(w * 0.5f + s * 3f);
            else yy += neckUp * sstep(0.62f, 1f, s);
            BX[i] = px + fx * along + rx * lat;
            BY[i] = yy;
            BZ[i] = pz + fz * along + rz * lat;
            float pr = perfil(s);
            BRW[i] = Rw * pr; BRH[i] = Rh * pr;
        }
        loft(m, BX, BY, BZ, BRW, BRH, NS + 1, K, b.est, Rh * 0.12f, Rh * 0.35f * lr(0.7f, 1.3f, hdG));
        for (int i = 0; i <= NS; i++) {
            BSX[i] = FSX[i]; BSZ[i] = FSZ[i];
            BUX[i] = FUX[i]; BUY[i] = FUY[i]; BUZ[i] = FUZ[i];
            BTX[i] = FTX[i]; BTY[i] = FTY[i]; BTZ[i] = FTZ[i];
        }

        // ojos
        if (lod < 2) for (int pr = 0; pr < b.ojos; pr++) {
            int ie = Math.min(NS, Math.max(1, Math.round((0.92f - 0.07f * pr) * NS)));
            for (int sd = -1; sd <= 1; sd += 2) {
                float ox = BX[ie] + BSX[ie] * sd * BRW[ie] * 0.82f + BUX[ie] * BRH[ie] * (0.32f + 0.25f * pr) + BTX[ie] * BRH[ie] * 0.10f;
                float oy = BY[ie] + BUY[ie] * BRH[ie] * (0.32f + 0.25f * pr) + BTY[ie] * BRH[ie] * 0.10f;
                float oz = BZ[ie] + BSZ[ie] * sd * BRW[ie] * 0.82f + BUZ[ie] * BRH[ie] * (0.32f + 0.25f * pr) + BTZ[ie] * BRH[ie] * 0.10f;
                float e0 = BRH[ie] * 0.30f * oj * (pr == 0 ? 1f : 0.75f);
                esfera(m, ox, oy, oz, e0, e0, e0, 0f, 0.96f, 0.96f, 0.92f);
                esfera(m, ox + BTX[ie] * e0 * 0.5f + BSX[ie] * sd * e0 * 0.2f, oy + BTY[ie] * e0 * 0.5f, oz + BTZ[ie] * e0 * 0.5f + BSZ[ie] * sd * e0 * 0.2f,
                        e0 * 0.55f, e0 * 0.55f, e0 * 0.55f, 0f, 0.04f, 0.04f, 0.06f);
            }
        }
        // cuernos o espinas curvos en la cabeza (células estructurales)
        if (lod < 2) for (int h = 0; h < b.cuernos; h++) {
            int ih = Math.min(NS, Math.max(1, Math.round(0.88f * NS)));
            float off = (h - (b.cuernos - 1) * 0.5f) * BRW[ih] * 0.55f;
            float bxh = BX[ih] + BSX[ih] * off + BUX[ih] * BRH[ih] * 0.85f, byh = BY[ih] + BUY[ih] * BRH[ih] * 0.85f, bzh = BZ[ih] + BSZ[ih] * off + BUZ[ih] * BRH[ih] * 0.85f;
            float len = sz * 0.20f * orn * (0.7f + b.cE);
            float r0 = sz * 0.03f * orn;
            for (int j = 0; j < 3; j++) {
                float u = j * 0.5f;
                float back = len * 0.55f * u * u;
                LX[j] = bxh + BUX[ih] * len * u * 0.9f - BTX[ih] * back + BSX[ih] * off * u * 0.5f;
                LY[j] = byh + BUY[ih] * len * u * 0.9f - BTY[ih] * back;
                LZ[j] = bzh + BUZ[ih] * len * u * 0.9f - BTZ[ih] * back + BSZ[ih] * off * u * 0.5f;
                LRW[j] = LRH[j] = r0 * (1f - 0.9f * u);
            }
            loft(m, LX, LY, LZ, LRW, LRH, 3, 4, ESTHUESO, 0f, r0 * 0.6f);
        }
        // crestas dorsales (células estructurales abundantes)
        if (lod == 0 && b.cE > 0.2f) for (int i = Math.round(0.30f * NS); i <= Math.round(0.72f * NS) && i < NS; i += 2) {
            float hgt = BRH[i] * (0.35f + 0.8f * b.cE) * orn * 0.6f, br = BRW[i] * 0.18f;
            float tx = BX[i] + BUX[i] * BRH[i] * 0.95f, ty = BY[i] + BUY[i] * BRH[i] * 0.95f, tz = BZ[i] + BUZ[i] * BRH[i] * 0.95f;
            float ax = tx + BUX[i] * hgt, ay = ty + BUY[i] * hgt, az = tz + BUZ[i] * hgt;
            float c0x = BSX[i] * br, c0z = BSZ[i] * br, c1x = BTX[i] * br, c1y = BTY[i] * br, c1z = BTZ[i] * br;
            T(m, tx + c0x + c1x, ty + c1y, tz + c0z + c1z, tx - c0x + c1x, ty + c1y, tz - c0z + c1z, ax, ay, az, 0.92f, 0.88f, 0.75f);
            T(m, tx - c0x + c1x, ty + c1y, tz - c0z + c1z, tx - c0x - c1x, ty - c1y, tz - c0z - c1z, ax, ay, az, 0.85f, 0.80f, 0.68f);
            T(m, tx - c0x - c1x, ty - c1y, tz - c0z - c1z, tx + c0x - c1x, ty - c1y, tz + c0z - c1z, ax, ay, az, 0.92f, 0.88f, 0.75f);
            T(m, tx + c0x - c1x, ty - c1y, tz + c0z - c1z, tx + c0x + c1x, ty + c1y, tz + c0z + c1z, ax, ay, az, 0.85f, 0.80f, 0.68f);
        }

        if (mar) {
            m.tagT = 2f;
            finasMar(m, b, NS, lod, t, w, sz, fn, tl);
            m.tagT = 0f;
        } else {
            // patas de dos huesos con cinemática inversa: el pie se apoya en el relieve real
            int np = b.pares;
            float stride = sz * 0.16f * lgG;
            float lr0 = sz * 0.05f * lr(0.8f, 1.5f, cl(b.cM * 2f));
            ESTPATA.set(b.est.r * 0.7f, b.est.g * 0.7f, b.est.b * 0.7f);
            for (int pr = 0; pr < np; pr++) {
                float sh = np == 1 ? (sT + 0.10f + 0.70f) * 0.5f : lr(sT + 0.12f, 0.68f, pr / (np - 1f));
                int ih = Math.min(NS - 1, Math.max(1, Math.round(sh * NS)));
                for (int sd = -1; sd <= 1; sd += 2) {
                    float ph = walk + pr * 3.1415927f + (sd > 0 ? 3.1415927f : 0f);          // marcha en diagonal
                    float hx = BX[ih] + BSX[ih] * sd * BRW[ih] * 0.72f - BUX[ih] * BRH[ih] * 0.45f;
                    float hyy = BY[ih] - BUY[ih] * BRH[ih] * 0.45f;
                    float hz = BZ[ih] + BSZ[ih] * sd * BRW[ih] * 0.72f - BUZ[ih] * BRH[ih] * 0.45f;
                    float sw = (float) Math.sin(ph), lift = Math.max(0f, (float) Math.cos(ph));
                    float ax = hx + fx * stride * sw, az = hz + fz * stride * sw;
                    float ay = m.suelo(ax, az) + sz * 0.015f + lift * sz * 0.07f * lgG;
                    m.tagT = 1f; m.tagPh = ph; m.tagAmp = stride; m.tagHip = hyy; m.tagFoot = ay;
                    pata(m, hx, hyy, hz, ax, ay, az, l1, l2, fx, fz, lr0, lod);
                    m.tagT = 0f;
                }
            }
        }
    }

    /** Pata de dos huesos (cadera, rodilla, pie) resuelta por cinemática inversa; la rodilla se dobla hacia adelante. */
    private static void pata(Ctx m, float hx, float hy, float hz, float ax, float ay, float az, float l1, float l2, float fx, float fz, float rad, int lod) {
        float dx = ax - hx, dy = ay - hy, dz = az - hz;
        float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 1e-6f) return;
        dx /= d; dy /= d; dz /= d;
        float maxd = (l1 + l2) * 0.999f, mind = Math.abs(l1 - l2) + 0.01f;
        if (d > maxd) d = maxd;
        if (d < mind) d = mind;
        ax = hx + dx * d; ay = hy + dy * d; az = hz + dz * d;
        if (lod >= 2) {
            LX[0] = hx; LY[0] = hy; LZ[0] = hz; LRW[0] = LRH[0] = rad;
            LX[1] = ax; LY[1] = ay; LZ[1] = az; LRW[1] = LRH[1] = rad * 0.55f;
            loft(m, LX, LY, LZ, LRW, LRH, 2, 4, ESTPATA, 0f, 0f);
            return;
        }
        float a = (l1 * l1 - l2 * l2 + d * d) / (2f * d);
        float hh = (float) Math.sqrt(Math.max(0f, l1 * l1 - a * a));
        float dot = fx * dx + fz * dz;
        float bx = fx - dx * dot, by = -dy * dot, bz = fz - dz * dot;
        float bl = (float) Math.sqrt(bx * bx + by * by + bz * bz);
        if (bl < 1e-5f) { bx = 0f; by = 1f; bz = 0f; } else { bx /= bl; by /= bl; bz /= bl; }
        LX[0] = hx; LY[0] = hy; LZ[0] = hz; LRW[0] = LRH[0] = rad;
        LX[1] = hx + dx * a + bx * hh; LY[1] = hy + dy * a + by * hh; LZ[1] = hz + dz * a + bz * hh; LRW[1] = LRH[1] = rad * 0.8f;
        LX[2] = ax; LY[2] = ay; LZ[2] = az; LRW[2] = LRH[2] = rad * 0.55f;
        loft(m, LX, LY, LZ, LRW, LRH, 3, lod == 0 ? 5 : 4, ESTPATA, 0f, rad * 0.5f);
    }

    /** Aletas dorsal, pectorales y caudal: superficies ondulantes sobre la columna del cuerpo. */
    private static void finasMar(Ctx m, Cuerpo b, int NS, int lod, float t, float w, float sz, float fn, float tl) {
        float fs = 0.6f + 0.8f * cl(b.cM * 2f);
        float pat = b.est.pat;
        float fr = lr(b.est.r * 0.9f, b.est.pr, pat * 0.8f), fg = lr(b.est.g * 0.9f, b.est.pg, pat * 0.8f), fb = lr(b.est.b * 0.9f, b.est.pb, pat * 0.8f);
        // caudal: abanico de tres lóbulos que sigue la onda del cuerpo
        float tx = BX[0] - BTX[0] * sz * 0.05f, ty = BY[0] - BTY[0] * sz * 0.05f, tz = BZ[0] - BTZ[0] * sz * 0.05f;
        float fl = sz * 0.35f * tl * fs, fh = sz * 0.30f * fn * fs;
        float lat = (float) Math.sin(-w + 0.9f) * fl * 0.5f;
        float mx = tx - BTX[0] * fl * 1.15f + BSX[0] * lat, my = ty - BTY[0] * fl * 1.15f, mz = tz - BTZ[0] * fl * 1.15f + BSZ[0] * lat;
        float ux = tx - BTX[0] * fl + BUX[0] * fh + BSX[0] * lat * 0.7f, uy = ty - BTY[0] * fl + BUY[0] * fh, uz = tz - BTZ[0] * fl + BUZ[0] * fh + BSZ[0] * lat * 0.7f;
        float dx = tx - BTX[0] * fl - BUX[0] * fh + BSX[0] * lat * 0.7f, dy = ty - BTY[0] * fl - BUY[0] * fh, dz = tz - BTZ[0] * fl - BUZ[0] * fh + BSZ[0] * lat * 0.7f;
        T(m, tx, ty, tz, ux, uy, uz, mx, my, mz, fr, fg, fb);
        T(m, tx, ty, tz, mx, my, mz, dx, dy, dz, fr, fg, fb);
        if (lod >= 2) return;
        // dorsal: una vela a lo largo del lomo que ondula
        int i0 = Math.max(1, Math.round(0.36f * NS)), i1 = Math.max(i0 + 1, Math.round(0.72f * NS));
        if (i1 > NS) i1 = NS;
        for (int j = i0; j < i1; j++) {
            float aa = (float) Math.sin(3.1415927f * (j - i0 + 0.5f) / (i1 - i0));
            float ha = sz * 0.30f * fn * fs * (0.25f + 0.75f * aa);
            float ab = (float) Math.sin(3.1415927f * (j - i0 + 1.5f) / (i1 - i0));
            float hb = sz * 0.30f * fn * fs * (0.25f + 0.75f * Math.max(0f, ab));
            float ax = BX[j] + BUX[j] * BRH[j] * 0.95f, ay = BY[j] + BUY[j] * BRH[j] * 0.95f, az = BZ[j] + BUZ[j] * BRH[j] * 0.95f;
            float bx = BX[j + 1] + BUX[j + 1] * BRH[j + 1] * 0.95f, by = BY[j + 1] + BUY[j + 1] * BRH[j + 1] * 0.95f, bz = BZ[j + 1] + BUZ[j + 1] * BRH[j + 1] * 0.95f;
            float fa = (float) Math.sin(w * 1.2f - j * 0.8f) * ha * 0.25f, fb2 = (float) Math.sin(w * 1.2f - (j + 1) * 0.8f) * hb * 0.25f;
            float tax = ax + BUX[j] * ha - BTX[j] * ha * 0.5f + BSX[j] * fa, tay = ay + BUY[j] * ha - BTY[j] * ha * 0.5f, taz = az + BUZ[j] * ha - BTZ[j] * ha * 0.5f + BSZ[j] * fa;
            float tbx = bx + BUX[j + 1] * hb - BTX[j + 1] * hb * 0.5f + BSX[j + 1] * fb2, tby = by + BUY[j + 1] * hb - BTY[j + 1] * hb * 0.5f, tbz = bz + BUZ[j + 1] * hb - BTZ[j + 1] * hb * 0.5f + BSZ[j + 1] * fb2;
            T(m, ax, ay, az, bx, by, bz, tbx, tby, tbz, fr, fg, fb);
            T(m, ax, ay, az, tbx, tby, tbz, tax, tay, taz, fr, fg, fb);
        }
        // pectorales: abanicos de cuatro rayos que aletean
        int ir = Math.min(NS - 1, Math.max(1, Math.round(0.70f * NS)));
        float len = sz * 0.25f * fn * fs;
        for (int sd = -1; sd <= 1; sd += 2) {
            float rx0 = BX[ir] + BSX[ir] * sd * BRW[ir] * 0.9f - BUX[ir] * BRH[ir] * 0.35f;
            float ry0 = BY[ir] - BUY[ir] * BRH[ir] * 0.35f;
            float rz0 = BZ[ir] + BSZ[ir] * sd * BRW[ir] * 0.9f - BUZ[ir] * BRH[ir] * 0.35f;
            float px_ = 0f, py_ = 0f, pz_ = 0f;
            for (int r = 0; r <= 4; r++) {
                float an = 0.2f + 1.2f * r / 4f;
                float ll = len * (0.7f + 0.3f * (float) Math.sin(r * 0.9f + 1f));
                float flap = (float) Math.sin(w * 0.8f + r * 0.6f + (sd > 0 ? 0f : 1.7f)) * ll * 0.3f;
                float ox = BSX[ir] * sd * (float) Math.cos(an) - BTX[ir] * (float) Math.sin(an);
                float oz = BSZ[ir] * sd * (float) Math.cos(an) - BTZ[ir] * (float) Math.sin(an);
                float oy = -BTY[ir] * (float) Math.sin(an) - 0.25f;
                float qx = rx0 + ox * ll, qy = ry0 + oy * ll + flap, qz = rz0 + oz * ll;
                if (r > 0) T(m, rx0, ry0, rz0, px_, py_, pz_, qx, qy, qz, fr * 0.95f, fg * 0.95f, fb * 0.95f);
                px_ = qx; py_ = qy; pz_ = qz;
            }
        }
    }

    // ------------------------------------------------------------------ PLANTAS
    private static final float WX = 0.8f, WZ = 0.6f;                 // dirección del viento
    private static final Est ESTMADERA = new Est().set(0.36f, 0.25f, 0.16f);
    private static final Est ESTTUBO = new Est();

    /** Ráfaga: una onda que viaja por el espacio y el tiempo (−1..1 aprox.). */
    private static float rafaga(float x, float z, float t, float f) {
        return 0.6f * (float) Math.sin(t * f - (x * WX + z * WZ) * 0.35f) + 0.4f * (float) Math.sin(t * 0.37f + x * 0.21f);
    }

    static void planta(Ctx m, Planta p, float t, int lod) {
        if (p.tipo == 1) alga(m, p, t, lod);
        else if (p.tipo == 2) esponja(m, p, t, lod);
        else if (p.c < 0.2f) musgo(m, p, t, lod);
        else if (p.c < 0.45f) helecho(m, p, t, lod);
        else arbol(m, p, t, lod);
    }

    /** Colonia de cúpulas que respiran. */
    private static void musgo(Ctx m, Planta p, float t, int lod) {
        float[] g = p.g;
        float alto = lr(0.7f, 1.3f, g[Life.M_ALTO]), ancho = lr(0.7f, 1.3f, g[Life.M_ANCHO]);
        int n = 3 + (int) (g[Life.M_FROND] * 5.99f);
        if (lod == 1) n = Math.min(n, 4);
        if (lod >= 2) n = Math.min(n, 2);
        for (int i = 0; i < n; i++) {
            float ang = i * 2.399f + p.seed, rr = i == 0 ? 0f : (0.10f + 0.22f * h01(p.seed, i)) * ancho;
            float cx = p.x + (float) Math.cos(ang) * rr, cz = p.z + (float) Math.sin(ang) * rr;
            float rx = (0.10f + 0.10f * h01(p.seed, i + 40)) * ancho * p.sz;
            float h = (0.10f + 0.12f * h01(p.seed, i + 80)) * alto * p.sz * (0.92f + 0.08f * (float) Math.sin(t * 0.8f + i));
            float[] c = (i & 1) == 1 && p.pat > 0.05f ? p.b : p.a;
            domo(m, cx, p.y, cz, rx, h, ang, c[0], c[1], c[2]);
        }
    }

    private static void domo(Ctx m, float cx, float cy, float cz, float rx, float h, float rot, float r, float g, float b) {
        for (int k = 0; k < 6; k++) {
            float a0 = rot + k * 1.0471976f, a1 = a0 + 1.0471976f;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float ax = cx + c0 * rx, az = cz + s0 * rx, bx = cx + c1 * rx, bz = cz + s1 * rx;
            float dx = cx + c0 * rx * 0.62f, dz = cz + s0 * rx * 0.62f, ex = cx + c1 * rx * 0.62f, ez = cz + s1 * rx * 0.62f;
            float y1 = cy + h * 0.72f;
            T(m, ax, cy, az, bx, cy, bz, ex, y1, ez, r, g, b);
            T(m, ax, cy, az, ex, y1, ez, dx, y1, dz, r, g, b);
            T(m, dx, y1, dz, ex, y1, ez, cx, cy + h, cz, r * 1.1f, g * 1.1f, b * 1.1f);
        }
    }

    /** Roseta de frondas arqueadas con folíolos; se mecen con la ráfaga. */
    private static void helecho(Ctx m, Planta p, float t, int lod) {
        float[] g = p.g;
        float alto = lr(0.7f, 1.3f, g[Life.M_ALTO]) * lr(0.8f, 1.2f, g[Life.M_ESCALA]), ancho = lr(0.7f, 1.3f, g[Life.M_ANCHO]);
        int nF = 3 + (int) (g[Life.M_FROND] * 5.99f);
        if (lod == 1) nF = Math.min(nF, 4);
        if (lod >= 2) nF = 2;
        int NL = lod == 0 ? 6 : lod == 1 ? 4 : 2;
        float len = (0.45f + 0.5f * p.h1) * alto * 1.2f * p.sz;
        for (int f = 0; f < nF; f++) {
            float az = f * 6.2831855f / nF + h01(p.seed, f) * 0.8f;
            float dxh = (float) Math.cos(az), dzh = (float) Math.sin(az);
            float sx = -dzh, sz = dxh;
            float fl = len * (0.75f + 0.5f * h01(p.seed, f + 17));
            float[] c = (f & 1) == 1 && p.pat > 0.05f ? p.b : p.a;
            float ppx = p.x, ppy = p.y, ppz = p.z;
            for (int j = 1; j <= NL; j++) {
                float u = j / (float) NL;
                float hor = fl * 0.8f * ancho * u, yy = fl * (1.1f * u - 0.9f * u * u);
                float off = 0.2f * fl * u * u * rafaga(p.x + dxh * hor, p.z + dzh * hor, t, 1.6f + 0.1f * f);
                float qx = p.x + dxh * hor + WX * off, qy = p.y + yy, qz = p.z + dzh * hor + WZ * off;
                float w0 = 0.012f * (1.2f - u);
                T(m, ppx - sx * w0, ppy, ppz - sz * w0, ppx + sx * w0, ppy, ppz + sz * w0, qx + sx * w0, qy, qz + sz * w0, 0.28f, 0.34f, 0.16f);
                T(m, ppx - sx * w0, ppy, ppz - sz * w0, qx + sx * w0, qy, qz + sz * w0, qx - sx * w0, qy, qz - sz * w0, 0.28f, 0.34f, 0.16f);
                float ll = fl * 0.22f * (1f - 0.55f * u) * (0.8f + 0.4f * p.cF);
                float mx = (ppx + qx) * 0.5f, my = (ppy + qy) * 0.5f, mz = (ppz + qz) * 0.5f;
                T(m, ppx, ppy, ppz, qx, qy, qz, mx + sx * ll + dxh * ll * 0.35f, my - ll * 0.25f, mz + sz * ll + dzh * ll * 0.35f, c[0], c[1], c[2]);
                T(m, ppx, ppy, ppz, qx, qy, qz, mx - sx * ll + dxh * ll * 0.35f, my - ll * 0.25f, mz - sz * ll + dzh * ll * 0.35f, c[0] * 0.92f, c[1] * 0.92f, c[2] * 0.92f);
                ppx = qx; ppy = qy; ppz = qz;
            }
        }
    }

    /** Árbol: tronco y ramas recursivas (ángulo, largo y ramificación vienen de los genes) con hojas en las puntas. */
    private static void arbol(Ctx m, Planta p, float t, int lod) {
        float[] g = p.g;
        float alto = lr(0.7f, 1.3f, g[Life.M_ALTO]) * lr(0.8f, 1.2f, g[Life.M_ESCALA]);
        float hh = (0.8f + 1.6f * p.c) * alto * p.sz;
        float th = hh * (0.6f + 0.8f * p.h1);
        float r0 = lr(0.04f, 0.10f, g[Life.M_ANCHO]) * (0.7f + 0.9f * p.cE) * p.sz;
        float fr = g[Life.M_FROND];
        int D = lod == 0 ? (fr < 0.45f ? 2 : 3) : lod == 1 ? 1 : 0;
        float dx0 = (h01(p.seed, 3) - 0.5f) * 0.3f, dz0 = (h01(p.seed, 4) - 0.5f) * 0.3f;
        float len0 = th * (D == 0 ? 0.55f : 0.42f);
        rama(m, p, p.x, p.y, p.z, dx0, 1f, dz0, len0, r0, D, p.seed * 31 + 7, t, th, p.y, lod);
    }

    private static void rama(Ctx m, Planta p, float x, float y, float z, float dx, float dy, float dz, float len, float rad, int depth, int seed, float t, float Ht, float y0, int lod) {
        float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= dl; dy /= dl; dz /= dl;
        float tx = x + dx * len, ty = y + dy * len, tz = z + dz * len;
        float hw = cl((ty - y0) / Ht);
        // el viento dobla más cuanto más alta es la punta y menos leñosa la planta
        float amp = 0.10f * Ht * (1.1f - p.cE) * hw * (float) Math.sqrt(hw);
        float off = amp * rafaga(tx, tz, t, 1.5f);
        float mx = x + dx * len * 0.5f + WX * off * 0.35f, my = y + dy * len * 0.5f, mz = z + dz * len * 0.5f + WZ * off * 0.35f;
        tx += WX * off; tz += WZ * off; ty -= 0.15f * Math.abs(off);
        LX[0] = x; LY[0] = y; LZ[0] = z; LRW[0] = LRH[0] = rad;
        LX[1] = mx; LY[1] = my; LZ[1] = mz; LRW[1] = LRH[1] = rad * 0.8f;
        LX[2] = tx; LY[2] = ty; LZ[2] = tz; LRW[2] = LRH[2] = rad * 0.55f;
        loft(m, LX, LY, LZ, LRW, LRH, 3, lod == 0 ? 5 : 4, ESTMADERA, 0f, 0f);
        if (depth > 0) {
            float fr = p.g[Life.M_FROND];
            int nb = fr < 0.5f ? 2 : 3;
            float ang0 = lr(0.35f, 0.95f, p.g[Life.M_ANCHO]);
            // base ortonormal alrededor de la dirección de la rama
            float hx = Math.abs(dy) < 0.9f ? 0f : 1f, hy = Math.abs(dy) < 0.9f ? 1f : 0f;
            float ux = dy * 0f - dz * hy, uy = dz * hx - dx * 0f, uz = dx * hy - dy * hx;
            float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            ux /= ul; uy /= ul; uz /= ul;
            float vx = dy * uz - dz * uy, vy = dz * ux - dx * uz, vz = dx * uy - dy * ux;
            for (int j = 0; j < nb; j++) {
                float phi = (j + h01(seed, j)) * 6.2831855f / nb;
                float a = ang0 * (0.8f + 0.4f * h01(seed, j + 9));
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cp = (float) Math.cos(phi), sp = (float) Math.sin(phi);
                float ndx = dx * ca + (ux * cp + vx * sp) * sa;
                float ndy = dy * ca + (uy * cp + vy * sp) * sa + 0.25f;       // fototropismo: tienden hacia arriba
                float ndz = dz * ca + (uz * cp + vz * sp) * sa;
                rama(m, p, tx, ty, tz, ndx, ndy, ndz, len * 0.72f, rad * 0.62f, depth - 1, seed * 7 + j + 1, t, Ht, y0, lod);
            }
        } else {
            float hr = lr(0.12f, 0.30f, p.g[Life.M_CABEZA]) * (0.6f + 0.9f * p.cF) * p.sz * (1f + 0.06f * (float) Math.sin(t * 3f + seed));
            float[] c = (seed & 1) == 1 && p.pat > 0.05f ? p.b : p.a;
            esfera(m, tx, ty + hr * 0.2f, tz, hr, hr * 0.7f, hr, seed * 0.7f, c[0], c[1], c[2]);
        }
    }

    /** Alga: cintas que se mecen con la corriente. */
    private static void alga(Ctx m, Planta p, float t, int lod) {
        float[] g = p.g;
        float alto = lr(0.7f, 1.3f, g[Life.M_ALTO]), ancho = lr(0.7f, 1.3f, g[Life.M_ANCHO]);
        float fr = g[Life.M_FROND];
        int n = fr < 0.4f ? 1 : fr < 0.75f ? 2 : 3;
        float H = (0.5f + 1.6f * p.c) * (0.6f + 0.8f * p.h1) * alto * p.sz;
        float wB = (0.07f + 0.06f * p.c) * ancho * 1.4f * p.sz;
        int NSEG = lod == 0 ? 6 : lod == 1 ? 4 : 2;
        for (int b = 0; b < n; b++) {
            float az = b * 2.1f + p.seed;
            float ox = b == 0 ? 0f : (float) Math.cos(az) * 0.09f, oz = b == 0 ? 0f : (float) Math.sin(az) * 0.09f;
            float wx = (float) Math.cos(az), wz = (float) Math.sin(az);
            float hb = H * (1f - 0.18f * b);
            float[] c = (b & 1) == 1 && p.pat > 0.05f ? p.b : p.a;
            float pLx = p.x + ox - wx * wB, pLz = p.z + oz - wz * wB, pRx = p.x + ox + wx * wB, pRz = p.z + oz + wz * wB, pY = p.y;
            for (int j = 1; j <= NSEG; j++) {
                float u = j / (float) NSEG;
                float sway = 0.35f * hb * u * u * (float) Math.sin(t * 0.9f - u * 2.4f + p.seed + b);
                float cx = p.x + ox + WX * sway, cz = p.z + oz + WZ * sway, cy = p.y + hb * u;
                float w0 = wB * (1f - 0.7f * u);
                float lx = cx - wx * w0, lz = cz - wz * w0, rx = cx + wx * w0, rz = cz + wz * w0;
                T(m, pLx, pY, pLz, pRx, pY, pRz, lx, cy, lz, c[0], c[1], c[2]);
                T(m, pRx, pY, pRz, rx, cy, rz, lx, cy, lz, c[0] * 0.92f, c[1] * 0.92f, c[2] * 0.92f);
                pLx = lx; pLz = lz; pRx = rx; pRz = rz; pY = cy;
            }
        }
    }

    /** Esponja o coral: tubos que respiran, de perfil abombado. */
    private static void esponja(Ctx m, Planta p, float t, int lod) {
        float[] g = p.g;
        float alto = lr(0.7f, 1.3f, g[Life.M_ALTO]), ancho = lr(0.7f, 1.3f, g[Life.M_ANCHO]);
        int n = 1 + (int) (g[Life.M_FROND] * 2.99f);
        if (lod >= 2) n = 1;
        int K = lod == 0 ? 6 : 4;
        for (int a = 0; a < n; a++) {
            float ang = a * 2.2f + p.seed, rr = a == 0 ? 0f : 0.17f;
            float cx = p.x + (float) Math.cos(ang) * rr, cz = p.z + (float) Math.sin(ang) * rr;
            float r = (0.20f + 0.12f * p.h1) * ancho * (n > 1 ? 0.7f : 1f) * p.sz * (1f + 0.05f * (float) Math.sin(t * 0.6f + a * 1.3f + p.seed));
            float h = (0.30f + 0.25f * p.h2) * alto * (1f - 0.15f * a) * p.sz;
            float[] c = (a & 1) == 1 && p.pat > 0.05f ? p.b : p.a;
            ESTTUBO.set(c[0], c[1], c[2]);
            ESTTUBO.r2 = c[0] * 0.8f; ESTTUBO.g2 = c[1] * 0.8f; ESTTUBO.b2 = c[2] * 0.8f;
            for (int j = 0; j < 4; j++) {
                LX[j] = cx; LY[j] = p.y + h * KH[j]; LZ[j] = cz;
                LRW[j] = LRH[j] = r * KW[j];
            }
            loft(m, LX, LY, LZ, LRW, LRH, 4, K, ESTTUBO, 0f, 0f);
            // borde oscuro de la boca del tubo
            T(m, cx - r * 0.6f, p.y + h, cz, cx + r * 0.6f, p.y + h, cz, cx, p.y + h * 0.86f, cz + r * 0.5f, c[0] * 0.35f, c[1] * 0.35f, c[2] * 0.35f);
        }
    }
}
