package com.lexus2026.adeux.logica;

import static com.lexus2026.adeux.logica.Util.*;

import java.util.Random;

/**
 * Pintor del mapa planetario. Corre en SU PROPIO hilo: el render solo recoge los bytes ya pintados
 * (RGBA, 128x64, fila 0 arriba) y los sube a una textura. No depende de libgdx.
 */
public final class Mapa implements Runnable {
    static final int MW = Terreno.W, MH = Terreno.H;
    static final float[][] PAL = new float[256][3];
    static { for (int i = 0; i < 256; i++) PAL[i] = hsv(i / 255f, 0.7f, 0.6f); }

    /** Resultado inmutable: bytes RGBA del planeta con ese id. */
    public static final class Res {
        public final int id, cam, w, h; public final byte[] px;
        public final float lo, hi;   // rango de la cámara térmica (K)
        Res(int id, byte[] px, int cam, float lo, float hi, int w, int h) { this.id = id; this.px = px; this.cam = cam; this.lo = lo; this.hi = hi; this.w = w; this.h = h; }
    }

    private volatile PlanetV fuente;
    private volatile Res res;
    private volatile boolean corre = true;
    private volatile int cam = 0;   // 0 visible, 1 térmica, 2 vida, 3 relieve
    private final long t0 = System.nanoTime();

    public void iniciar() {
        Thread t = new Thread(this, "adeus-mapa");
        t.setDaemon(true);
        t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        t.start();
    }

    public void detener() { corre = false; }
    /** El render indica qué planeta mira (null = ninguno). */
    public void fuente(PlanetV p) { fuente = p; }
    public Res res() { return res; }
    /** Cámara con la que se pinta el mapa: 0 visible, 1 térmica, 2 vida, 3 relieve. */
    public void camara(int c) { cam = c; }

    @Override public void run() {
        PlanetV ultimo = null; long ultimoT = 0; int ultimaCam = -1, ultimoId = -1;
        while (corre) {
            PlanetV p = fuente;
            long ahora = System.nanoTime();
            if (p == null) { ultimo = null; sleep(50); continue; }
            int c = cam;
            boolean roca = esRoca(p);
            long gap = ahora - ultimoT;
            boolean toca = c != ultimaCam || p.id != ultimoId || (roca ? ((p != ultimo && gap > 700_000_000L) || gap > 3_000_000_000L) : (p != ultimo || gap > 250_000_000L));
            if (toca) {
                try {
                    long tm = System.nanoTime();
                    float fase = (ahora - t0) * 1e-9f * 0.015f;
                    res = new Res(p.id, pintar(p, fase, c), c, loTerm(p), hiTerm(p), roca ? MW * SC : MW, roca ? MH * SC : MH);
                    Depur.MAPA.add(System.nanoTime() - tm);
                } catch (Throwable e) { System.err.println("adeus-mapa: " + e); }
                ultimo = p; ultimoT = System.nanoTime(); ultimaCam = c; ultimoId = p.id;
            }
            sleep(10);
        }
    }

    private static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    static byte[] pintar(PlanetV p, float fase) { return pintar(p, fase, 0); }

    static byte[] pintar(PlanetV p, float fase, int cam) {
        if (esRoca(p)) return pintarRoca(p, fase, cam);
        byte[] out = new byte[MW * MH * 4];
        boolean gas = p.tipo == Universo.TIPO_GAS || p.tipo == Universo.TIPO_ENVOLTURA;
        int seedI = (int) (p.seed * 131f);
        float[] storm = gas ? tormentas(p) : null;
        for (int y = 0; y < MH; y++) {
            int row = MH - 1 - y;
            for (int x = 0; x < MW; x++) {
                int i = x + y * MW;
                int col = gas ? colorGas(p, i, x, y, fase, storm, seedI) : colorRoca(p, i, x, y, fase, seedI);
                if (cam != 0) col = vistaCam(p, i, x, y, cam, col, gas);
                int k = (x + row * MW) * 4;
                out[k] = (byte) (col >>> 24); out[k + 1] = (byte) (col >>> 16); out[k + 2] = (byte) (col >>> 8); out[k + 3] = (byte) 255;
            }
        }
        return out;
    }



    static final int SC = 3;
    static float[] cH0, cHs, cKH, cKC;
    static float cKE = -1f, cKS;

    static boolean esRoca(PlanetV p) {
        return !(p.tipo == Universo.TIPO_GAS || p.tipo == Universo.TIPO_ENVOLTURA) && p.hgt != null && p.crat != null;
    }

    static float nz(float px, float py, float pz, float f, float s) {
        return Terreno.noise3(px * f + 11.3f, py * f + 4.7f, pz * f + 7.1f, s);
    }

    static float bs(byte[] a, int i00, int i10, int i01, int i11, float w00, float w10, float w01, float w11) {
        return (w00 * (a[i00] & 0xff) + w10 * (a[i10] & 0xff) + w01 * (a[i01] & 0xff) + w11 * (a[i11] & 0xff)) / 255f;
    }

    static byte[] pintarRoca(PlanetV p, float fase, int cam) {
        final int W = MW * SC, H = MH * SC;
        byte[] out = new byte[W * H * 4];
        float[] cLon = new float[W], sLon = new float[W], cLat = new float[H], sLat = new float[H];
        for (int X = 0; X < W; X++) { float lon = (X + 0.5f) / W * 6.2831855f; cLon[X] = (float) Math.cos(lon); sLon[X] = (float) Math.sin(lon); }
        for (int Y = 0; Y < H; Y++) { float lat = (Y + 0.5f) / H * (float) Math.PI - (float) Math.PI / 2f; cLat[Y] = (float) Math.cos(lat); sLat[Y] = (float) Math.sin(lat); }
        float atm = p.atm, sd = p.seed;
        boolean sinAtm = p.tipo == Universo.TIPO_SIN_ATM;
        float eros = cl(1f - (0.9f * Math.min(1f, atm) + (p.liquido ? 0.5f * p.water : 0f)));
        int seedI = (int) (p.seed * 131f);
        if (cH0 == null || cKH != p.hgt || cKC != p.crat || cKE != eros || cKS != sd) {
            float[] h0a = new float[W * H], hsa = new float[W * H];
            for (int Y = 0; Y < H; Y++) {
                float fy = (Y + 0.5f) / SC - 0.5f;
                int iy = (int) Math.floor(fy);
                float ty = fy - iy;
                int ya = Math.max(0, Math.min(MH - 1, iy)), yb = Math.max(0, Math.min(MH - 1, iy + 1));
                for (int X = 0; X < W; X++) {
                    float fx = (X + 0.5f) / SC - 0.5f;
                    int ix = (int) Math.floor(fx);
                    float tx = fx - ix;
                    int xa = Math.floorMod(ix, MW), xb = Math.floorMod(ix + 1, MW);
                    int i00 = xa + ya * MW, i10 = xb + ya * MW, i01 = xa + yb * MW, i11 = xb + yb * MW;
                    float w00 = (1f - tx) * (1f - ty), w10 = tx * (1f - ty), w01 = (1f - tx) * ty, w11 = tx * ty;
                    float h = w00 * p.hgt[i00] + w10 * p.hgt[i10] + w01 * p.hgt[i01] + w11 * p.hgt[i11];
                    float c = w00 * p.crat[i00] + w10 * p.crat[i10] + w01 * p.crat[i01] + w11 * p.crat[i11];
                    float px = cLat[Y] * cLon[X], py = sLat[Y], pz = cLat[Y] * sLon[X];
                    float d = (nz(px, py, pz, 22f, sd + 31f) - 0.5f) * 0.07f + (nz(px, py, pz, 60f, sd + 32f) - 0.5f) * 0.035f
                            + (nz(px, py, pz, 130f, sd + 33f) - 0.5f) * 0.018f;
                    int k = X + Y * W;
                    h0a[k] = h + d;
                    hsa[k] = h + d + c * eros;
                }
            }
            cH0 = h0a; cHs = hsa; cKH = p.hgt; cKC = p.crat; cKE = eros; cKS = sd;
        }
        float[] h0a = cH0, hsa = cHs;
        float lo = loTerm(p), hi = hiTerm(p);
        float lvl = p.liquido ? p.level : 0.3f;
        for (int Y = 0; Y < H; Y++) {
            float fy = (Y + 0.5f) / SC - 0.5f;
            int iy = (int) Math.floor(fy);
            float ty = fy - iy;
            int ya = Math.max(0, Math.min(MH - 1, iy)), yb = Math.max(0, Math.min(MH - 1, iy + 1));
            float dtl = (cLat[Y] - 0.64f) * 95f * (1f - 0.6f * Math.min(1f, atm));
            int row = H - 1 - Y;
            int yd = Math.max(0, Y - 1), yu = Math.min(H - 1, Y + 1);
            for (int X = 0; X < W; X++) {
                float fx = (X + 0.5f) / SC - 0.5f;
                int ix = (int) Math.floor(fx);
                float tx = fx - ix;
                int xa = Math.floorMod(ix, MW), xb = Math.floorMod(ix + 1, MW);
                int i00 = xa + ya * MW, i10 = xb + ya * MW, i01 = xa + yb * MW, i11 = xb + yb * MW;
                float w00 = (1f - tx) * (1f - ty), w10 = tx * (1f - ty), w01 = (1f - tx) * ty, w11 = tx * ty;
                int k = X + Y * W;
                int xl = X == 0 ? W - 1 : X - 1, xr = X == W - 1 ? 0 : X + 1;
                float hdx = hsa[xl + Y * W] - hsa[xr + Y * W], hdy = hsa[X + yu * W] - hsa[X + yd * W];
                float shade = 1f + Math.max(-0.5f, Math.min(0.5f, (hdx + hdy) * (sinAtm ? 5.5f : 3.5f) * SC * 0.6f));
                float h0 = h0a[k];
                boolean mar = p.liquido && h0 < p.level;
                float alt = mar ? 0f : Math.max(0f, h0 - lvl);
                float Tc = p.T + (mar ? 0.5f : 1f) * dtl - 45f * alt;
                float px = cLat[Y] * cLon[X], py = sLat[Y], pz = cLat[Y] * sLon[X];
                float gr = nz(px, py, pz, 48f, sd + 23f);
                float r, g, b;
                if (mar) {
                    float dp = Math.min(1f, (p.level - h0) * 6f);
                    r = lerp(0.14f, 0.03f, dp); g = lerp(0.38f, 0.10f, dp); b = lerp(0.62f, 0.28f, dp);
                    float gm = 0.94f + 0.12f * gr;
                    r *= gm; g *= gm; b *= gm;
                    if (Tc < 262f) { r = lerp(r, 0.82f, 0.9f); g = lerp(g, 0.9f, 0.9f); b = lerp(b, 0.96f, 0.9f); }
                } else {
                    float e = cl((h0 - lvl) * 2.2f + 0.15f);
                    float tex = nz(px, py, pz, 9f, sd + 21f);
                    if (sinAtm) {
                        float gg = 0.26f + 0.30f * e + 0.06f * tex;
                        r = gg * 1.03f; g = gg; b = gg * 0.94f;
                    } else {
                        float wl = cl(p.water * 1.1f + atm * 0.15f);
                        r = lerp(0.68f, 0.43f, wl) + 0.1f * (e - 0.5f); g = lerp(0.56f, 0.37f, wl) + 0.08f * (e - 0.5f);
                        b = lerp(0.36f, 0.27f, wl) + 0.05f * (e - 0.5f);
                        r += 0.05f * (tex - 0.5f); g += 0.04f * (tex - 0.5f);
                    }
                    float gm = 0.86f + 0.28f * gr;
                    r *= gm; g *= gm; b *= gm;
                    if (Tc > 650f) {
                        float glow = 1f - e;
                        r = 0.20f + 0.8f * glow * (0.6f + 0.4f * tex); g = 0.10f + 0.3f * glow * tex; b = 0.08f;
                    } else if (!sinAtm && Tc < 262f && (p.water > 0.1f || p.liquido)) {
                        r = lerp(r, 0.88f, 0.85f); g = lerp(g, 0.92f, 0.85f); b = lerp(b, 0.96f, 0.85f);
                    }
                }
                float pk = 0f, bt = 0f, fl = 0f, fa = 0f, mi = 0f;
                if (p.plank != null) {
                    pk = bs(p.plank, i00, i10, i01, i11, w00, w10, w01, w11); bt = bs(p.bent, i00, i10, i01, i11, w00, w10, w01, w11);
                    fl = bs(p.flora, i00, i10, i01, i11, w00, w10, w01, w11); fa = bs(p.fauna, i00, i10, i01, i11, w00, w10, w01, w11);
                    mi = bs(p.micro, i00, i10, i01, i11, w00, w10, w01, w11);
                    float[] pig = PAL[p.hue[xa + ya * MW] & 0xff];
                    if (mar) {
                        float a = Math.min(0.8f, pk * 1.0f + 0.5f * bt);
                        if (a > 0.005f) { r = lerp(r, pig[0], a); g = lerp(g, pig[1], a); b = lerp(b, pig[2], a); }
                        if (mi > 0.02f) { float a2 = Math.min(0.3f, mi * 0.5f); r = lerp(r, 0.45f, a2); g = lerp(g, 0.30f, a2); b = lerp(b, 0.25f, a2); }
                    } else {
                        float a = Math.min(0.9f, fl * 1.2f * (0.6f + 0.8f * nz(px, py, pz, 30f, sd + 51f)));
                        if (a > 0.005f) {
                            float kk = 0.55f + 0.45f * (1f - fl);
                            r = lerp(r, pig[0] * kk, a); g = lerp(g, pig[1] * kk, a); b = lerp(b, pig[2] * kk, a);
                        }
                    }
                    if (fa > 0.05f && hash(X >> 1, Y >> 1, seedI + 5) < Math.min(1f, fa * 1.5f)) {
                        if (mar) { r = lerp(r, 1f, 0.6f); g = lerp(g, 0.75f, 0.6f); b = lerp(b, 0.55f, 0.6f); }
                        else { r *= 0.35f; g *= 0.3f; b *= 0.28f; }
                    }
                }
                if (!mar) { r *= shade; g *= shade; b *= shade; }
                if (atm >= 0.12f) {
                    float cn = 0.65f * Terreno.noise3(px * 3f + 11f + fase * 6f, py * 3f + 4.7f, pz * 3f + 7.1f, sd + 44f)
                       + 0.35f * Terreno.noise3(px * 8f + 11f + fase * 9f, py * 8f + 4.7f, pz * 8f + 7.1f, sd + 45f);
                    float cov = cl((cn - 0.5f) * 3.2f) * Math.min(0.9f, 0.25f + 0.45f * atm);
                    if (p.tipo == Universo.TIPO_VENUS) {
                        float sw = Terreno.noise3(px * 2.2f + 4f + fase * 8f, py * 5f + 4.7f, pz * 2.2f + 7.1f, sd + 17f);
                        float kk = 0.82f + 0.3f * sw;
                        r = lerp(r, 0.90f * kk, 0.9f); g = lerp(g, 0.78f * kk, 0.9f); b = lerp(b, 0.50f * kk, 0.9f);
                    } else if (cov > 0.01f) {
                        r = lerp(r, 0.97f, cov); g = lerp(g, 0.97f, cov); b = lerp(b, 1f, cov);
                    }
                    float bruma = 0.05f * Math.min(atm, 1.5f);
                    r = lerp(r, 0.55f, bruma); g = lerp(g, 0.72f, bruma); b = lerp(b, 1f, bruma);
                }
                int col;
                if (cam == 1) {
                    col = ironbow((Tc - lo) / (hi - lo));
                } else if (cam == 2) {
                    float lum = 0.3f * r + 0.59f * g + 0.11f * b;
                    float a = mar ? Math.max(pk, Math.max(bt, 0.6f * mi)) : Math.max(fl, 0.5f * mi);
                    a = Math.max(a, fa);
                    float g0 = 0.10f + 0.26f * lum;
                    float kk = cl((a - 0.01f) * 4f);
                    float rr = lerp(g0, 0.15f, kk), gg2 = lerp(g0, 0.95f, kk), bb = lerp(g0, 0.25f, kk);
                    float w = cl(fa * 1.5f);
                    if (w > 0f) { rr = lerp(rr, 0.85f, w); gg2 = lerp(gg2, 1f, w); bb = lerp(bb, 0.55f, w); }
                    col = pack(rr, gg2, bb);
                } else if (cam == 3) {
                    float sh3 = 1f + Math.max(-0.6f, Math.min(0.6f, (hdx + hdy) * 5f * SC * 0.6f));
                    float rr, gg2, bb;
                    if (mar) {
                        float dp = Math.min(1f, (p.level - h0) * 6f);
                        rr = lerp(0.20f, 0.02f, dp); gg2 = lerp(0.60f, 0.08f, dp); bb = lerp(0.85f, 0.30f, dp);
                        sh3 = 1f;
                    } else {
                        float[] cc = rampa(RELIEVE, cl((hsa[k] - lvl) * 2.2f));
                        rr = cc[0]; gg2 = cc[1]; bb = cc[2];
                    }
                    col = pack(rr * sh3, gg2 * sh3, bb * sh3);
                } else col = pack(r, g, b);
                int o = (X + row * W) * 4;
                out[o] = (byte) (col >>> 24); out[o + 1] = (byte) (col >>> 16); out[o + 2] = (byte) (col >>> 8); out[o + 3] = (byte) 255;
            }
        }
        return out;
    }

    static float hash(int x, int y, int s) { return Terreno.hash3(x, y, 7, s); }

    static int pack(float r, float g, float b) {
        int ir = (int) (cl(r) * 255f), ig = (int) (cl(g) * 255f), ib = (int) (cl(b) * 255f);
        return (ir << 24) | (ig << 16) | (ib << 8) | 0xff;
    }

    static float[] tormentas(PlanetV p) {
        Random r = new Random((long) (p.seed * 977f));
        int n = p.me >= 10f ? 3 : 1;
        float[] s = new float[n * 4];
        for (int k = 0; k < n; k++) {
            s[k * 4] = r.nextFloat() * 6.2831855f;
            s[k * 4 + 1] = (r.nextFloat() - 0.5f) * 1.6f;
            s[k * 4 + 2] = 0.12f + 0.2f * r.nextFloat();
            s[k * 4 + 3] = r.nextBoolean() ? 1f : -1f;
        }
        return s;
    }

    static int colorGas(PlanetV p, int i, int x, int y, float fase, float[] storm, int seedI) {
        float lat = Terreno.LAT[y];
        boolean giant = p.me >= 10f, env = p.tipo == Universo.TIPO_ENVOLTURA;
        float bandK = giant ? 12f : 8f;
        float warp = Terreno.esfera(i, 1.2f, 0.4f, 1.2f, 3f + fase * 2f, p.seed) - 0.5f;
        float turb = Terreno.esfera(i, 4.5f, 1.5f, 4.5f, 5f + fase * 3f, p.seed + 7f);
        float band = 0.5f + 0.5f * (float) Math.sin(lat * bandK + 4f * warp);
        float contrast = giant ? 1f : env ? 0.3f : 0.5f;
        float[] c1, c2;
        float T = p.teq;
        if (env) { c1 = new float[]{0.86f, 0.82f, 0.68f}; c2 = new float[]{0.66f, 0.62f, 0.50f}; }
        else if (T < 110f) { c1 = new float[]{0.62f, 0.82f, 0.94f}; c2 = new float[]{0.36f, 0.56f, 0.82f}; }
        else if (T < 300f) { c1 = new float[]{0.82f, 0.88f, 0.90f}; c2 = new float[]{0.56f, 0.72f, 0.80f}; }
        else if (T < 700f) { c1 = new float[]{0.88f, 0.74f, 0.54f}; c2 = new float[]{0.58f, 0.40f, 0.28f}; }
        else { c1 = new float[]{0.50f, 0.30f, 0.22f}; c2 = new float[]{0.20f, 0.10f, 0.10f}; }
        float m = cl(band * 0.75f + turb * 0.45f * contrast + 0.1f);
        float r = lerp(c2[0], c1[0], m), g = lerp(c2[1], c1[1], m), b = lerp(c2[2], c1[2], m);
        float haze = (1f - contrast) * 0.45f;
        r = lerp(r, 0.9f, haze); g = lerp(g, 0.9f, haze); b = lerp(b, 0.88f, haze);
        float lon = (x + 0.5f) / MW * 6.2831855f;
        for (int k = 0; k < storm.length; k += 4) {
            float dl = lon - storm[k]; if (dl > 3.1416f) dl -= 6.2831855f; if (dl < -3.1416f) dl += 6.2831855f;
            float dla = lat - storm[k + 1];
            float d2 = (dl * dl * 0.5f + dla * dla * 2.2f) / (storm[k + 2] * storm[k + 2]);
            if (d2 < 1f) {
                float sw = 0.5f + 0.5f * (float) Math.sin(Math.atan2(dla, dl) * storm[k + 3] * 2f + d2 * 5f);
                float a = (1f - d2) * 0.7f * contrast;
                r = lerp(r, 0.72f + 0.2f * sw, a); g = lerp(g, 0.42f + 0.25f * sw, a); b = lerp(b, 0.30f + 0.2f * sw, a);
            }
        }
        if (T > 700f) { r += 0.15f * (1f - m); g += 0.04f; }
        if (p.plank != null) {
            float pk = (p.plank[i] & 0xff) / 255f;
            if (pk > 0.01f) {
                float[] c = PAL[p.hue[i] & 0xff];
                float a = Math.min(0.65f, pk * 1.1f);
                r = lerp(r, c[0] * 1.2f, a); g = lerp(g, c[1] * 1.2f, a); b = lerp(b, c[2] * 1.2f, a);
            }
            float fa = (p.fauna[i] & 0xff) / 255f;
            if (fa > 0.06f && hash(x, y, seedI + 5) < Math.min(1f, fa * 1.4f)) { r = lerp(r, 1f, 0.55f); g = lerp(g, 0.92f, 0.55f); b = lerp(b, 0.8f, 0.55f); }
        }
        return pack(r, g, b);
    }

    static int colorRoca(PlanetV p, int i, int x, int y, float fase, int seedI) {
        float[] h = p.hgt, cr = p.crat;
        float atm = p.atm;
        boolean sinAtm = p.tipo == Universo.TIPO_SIN_ATM;
        float eros = cl(1f - (0.9f * Math.min(1f, atm) + (p.liquido ? 0.5f * p.water : 0f)));
        float h0 = h[i];
        float hh = h0 + cr[i] * eros;
        int xl = (x + MW - 1) % MW, xr = (x + 1) % MW, yd = Math.max(0, y - 1), yu = Math.min(MH - 1, y + 1);
        float hl = h[xl + y * MW] + cr[xl + y * MW] * eros, hr = h[xr + y * MW] + cr[xr + y * MW] * eros;
        float hdn = h[x + yd * MW] + cr[x + yd * MW] * eros, hup = h[x + yu * MW] + cr[x + yu * MW] * eros;
        float shade = 1f + Math.max(-0.5f, Math.min(0.5f, ((hl - hr) + (hup - hdn)) * (sinAtm ? 5.5f : 3.5f)));
        boolean mar = p.liquido && h0 < p.level;
        float dtl = Terreno.dTlat(y, atm);
        float alt = mar ? 0f : Math.max(0f, h0 - (p.liquido ? p.level : 0.3f));
        float Tc = p.T + (mar ? 0.5f : 1f) * dtl - 45f * alt;
        float r, g, b;
        if (mar) {
            float dp = Math.min(1f, (p.level - h0) * 6f);
            r = lerp(0.14f, 0.03f, dp); g = lerp(0.38f, 0.10f, dp); b = lerp(0.62f, 0.28f, dp);
            if (Tc < 262f) { r = lerp(r, 0.82f, 0.9f); g = lerp(g, 0.9f, 0.9f); b = lerp(b, 0.96f, 0.9f); }
        } else {
            float e = cl((h0 - (p.liquido ? p.level : 0.3f)) * 2.2f + 0.15f);
            float tex = Terreno.esfera(i, 9f, p.seed + 21f);
            if (sinAtm) {
                float gg = 0.26f + 0.30f * e + 0.06f * tex;
                r = gg * 1.03f; g = gg; b = gg * 0.94f;
            } else {
                float wl = cl(p.water * 1.1f + atm * 0.15f);
                r = lerp(0.68f, 0.43f, wl) + 0.1f * (e - 0.5f); g = lerp(0.56f, 0.37f, wl) + 0.08f * (e - 0.5f);
                b = lerp(0.36f, 0.27f, wl) + 0.05f * (e - 0.5f);
                r += 0.05f * (tex - 0.5f); g += 0.04f * (tex - 0.5f);
            }
            if (Tc > 650f) {
                float glow = 1f - e;
                r = 0.20f + 0.8f * glow * (0.6f + 0.4f * tex); g = 0.10f + 0.3f * glow * tex; b = 0.08f;
            } else if (!sinAtm && Tc < 262f && (p.water > 0.1f || p.liquido)) {
                r = lerp(r, 0.88f, 0.85f); g = lerp(g, 0.92f, 0.85f); b = lerp(b, 0.96f, 0.85f);
            }
            r *= shade; g *= shade; b *= shade;
        }
        // vida
        if (p.plank != null) {
            float pk = (p.plank[i] & 0xff) / 255f, bt = (p.bent[i] & 0xff) / 255f, fl = (p.flora[i] & 0xff) / 255f;
            float fa = (p.fauna[i] & 0xff) / 255f, mi = (p.micro[i] & 0xff) / 255f;
            float[] pig = PAL[p.hue[i] & 0xff];
            if (mar) {
                float a = Math.min(0.8f, pk * 1.0f + 0.5f * bt);
                if (a > 0.005f) { r = lerp(r, pig[0], a); g = lerp(g, pig[1], a); b = lerp(b, pig[2], a); }
                if (mi > 0.02f) { float a2 = Math.min(0.3f, mi * 0.5f); r = lerp(r, 0.45f, a2); g = lerp(g, 0.30f, a2); b = lerp(b, 0.25f, a2); }
            } else {
                float a = Math.min(0.9f, fl * 1.2f);
                if (a > 0.005f) {
                    float k = 0.55f + 0.45f * (1f - fl);
                    r = lerp(r, pig[0] * k, a); g = lerp(g, pig[1] * k, a); b = lerp(b, pig[2] * k, a);
                }
            }
            if (fa > 0.05f && hash(x, y, seedI + 5) < Math.min(1f, fa * 1.5f)) {
                if (mar) { r = lerp(r, 1f, 0.6f); g = lerp(g, 0.75f, 0.6f); b = lerp(b, 0.55f, 0.6f); }
                else { r *= 0.35f; g *= 0.3f; b *= 0.28f; }
            }
        }
        // atmósfera: nubes, bruma, y para mundos densos una cubierta opaca
        if (atm >= 0.12f) {
            float cn = Terreno.esfera(i, 3.0f, 3.0f, 3.0f, 11f + fase * 6f, p.seed + 44f);
            float cov = cl((cn - 0.5f) * 3.2f) * Math.min(0.9f, 0.25f + 0.45f * atm);
            if (p.tipo == Universo.TIPO_VENUS) {
                float sw = Terreno.esfera(i, 2.2f, 5f, 2.2f, 4f + fase * 8f, p.seed + 17f);
                float k = 0.82f + 0.3f * sw;
                r = lerp(r, 0.90f * k, 0.9f); g = lerp(g, 0.78f * k, 0.9f); b = lerp(b, 0.50f * k, 0.9f);
            } else if (cov > 0.01f) {
                r = lerp(r, 0.97f, cov); g = lerp(g, 0.97f, cov); b = lerp(b, 1f, cov);
            }
            float bruma = 0.05f * Math.min(atm, 1.5f);
            r = lerp(r, 0.55f, bruma); g = lerp(g, 0.72f, bruma); b = lerp(b, 1f, bruma);
        }
        return pack(r, g, b);
    }

    // ------------------------------------------------------------------ cámaras especiales
    /** Rampa térmica: negro, púrpura, rojo, naranja, amarillo, blanco. */
    static final float[][] TERMICA = {
            {0.02f, 0.00f, 0.10f}, {0.35f, 0.05f, 0.50f}, {0.80f, 0.10f, 0.20f}, {1.00f, 0.60f, 0.10f}, {1.00f, 1.00f, 0.80f}};

    static float[] rampa(float[][] st, float t) {
        t = cl(t) * (st.length - 1);
        int k = Math.min(st.length - 2, (int) t);
        float f = t - k;
        return new float[]{lerp(st[k][0], st[k + 1][0], f), lerp(st[k][1], st[k + 1][1], f), lerp(st[k][2], st[k + 1][2], f)};
    }

    static float loTerm(PlanetV p) { return Math.min(200f, p.T - 60f); }
    static float hiTerm(PlanetV p) { return Math.max(400f, p.T + 60f); }

    /** Color térmico (RGBA empaquetado) para t en 0..1. */
    static int ironbow(float t) {
        float[] c = rampa(TERMICA, t);
        return pack(c[0], c[1], c[2]);
    }

    /** Recolorea un píxel según la cámara (1 térmica, 2 vida, 3 relieve). base es el color visible ya calculado. */
    static int vistaCam(PlanetV p, int i, int x, int y, int cam, int base, boolean gas) {
        float br = ((base >>> 24) & 0xff) / 255f, bg = ((base >>> 16) & 0xff) / 255f, bb = ((base >>> 8) & 0xff) / 255f;
        float lum = 0.3f * br + 0.59f * bg + 0.11f * bb;
        if (cam == 1) {
            float tc;
            if (gas) {
                tc = p.T * (0.92f + 0.16f * lum) + 18f * (float) Math.sin(Terreno.LAT[y] * 10f);
            } else {
                float h0 = p.hgt[i];
                boolean mar = p.liquido && h0 < p.level;
                float dtl = Terreno.dTlat(y, p.atm);
                float alt = mar ? 0f : Math.max(0f, h0 - (p.liquido ? p.level : 0.3f));
                tc = p.T + (mar ? 0.5f : 1f) * dtl - 45f * alt;
            }
            float lo = loTerm(p), hi = hiTerm(p);
            return ironbow((tc - lo) / (hi - lo));
        }
        if (cam == 2) {
            float a = 0f, fa = 0f;
            if (p.plank != null) {
                float pk = (p.plank[i] & 0xff) / 255f, bt = (p.bent[i] & 0xff) / 255f, fl = (p.flora[i] & 0xff) / 255f;
                float mi = (p.micro[i] & 0xff) / 255f;
                fa = (p.fauna[i] & 0xff) / 255f;
                if (gas) a = Math.max(pk, fa);
                else if (p.liquido && p.hgt[i] < p.level) a = Math.max(pk, Math.max(bt, 0.6f * mi));
                else a = Math.max(fl, 0.5f * mi);
                a = Math.max(a, fa);
            }
            float g0 = 0.10f + 0.26f * lum;
            float k = cl((a - 0.01f) * 4f);
            float r = lerp(g0, 0.15f, k), g = lerp(g0, 0.95f, k), b = lerp(g0, 0.25f, k);
            float w = cl(fa * 1.5f);
            if (w > 0f) { r = lerp(r, 0.85f, w); g = lerp(g, 1f, w); b = lerp(b, 0.55f, w); }
            return pack(r, g, b);
        }
        if (cam == 3 && !gas) {
            float[] h = p.hgt, cr = p.crat;
            float h0 = h[i];
            float lvl = p.liquido ? p.level : 0.3f;
            int xl = (x + MW - 1) % MW, xr = (x + 1) % MW, yd = Math.max(0, y - 1), yu = Math.min(MH - 1, y + 1);
            float hl = h[xl + y * MW] + cr[xl + y * MW], hr = h[xr + y * MW] + cr[xr + y * MW];
            float hdn = h[x + yd * MW] + cr[x + yd * MW], hup = h[x + yu * MW] + cr[x + yu * MW];
            float shade = 1f + Math.max(-0.6f, Math.min(0.6f, ((hl - hr) + (hup - hdn)) * 5f));
            float r, g, b;
            if (p.liquido && h0 < lvl) {
                float dp = Math.min(1f, (lvl - h0) * 6f);
                r = lerp(0.20f, 0.02f, dp); g = lerp(0.60f, 0.08f, dp); b = lerp(0.85f, 0.30f, dp);
            } else {
                float e = cl((h0 + cr[i] - lvl) * 2.2f);
                float[] c = rampa(RELIEVE, e);
                r = c[0]; g = c[1]; b = c[2];
            }
            return pack(r * shade, g * shade, b * shade);
        }
        return base;
    }

    static final float[][] RELIEVE = {
            {0.20f, 0.55f, 0.25f}, {0.60f, 0.62f, 0.30f}, {0.55f, 0.38f, 0.26f}, {0.80f, 0.78f, 0.76f}, {1.00f, 1.00f, 1.00f}};
}
