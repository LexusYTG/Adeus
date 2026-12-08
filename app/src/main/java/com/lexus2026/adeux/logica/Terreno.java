package com.lexus2026.adeux.logica;

import java.util.Arrays;
import java.util.Random;

/** Generación del relieve planetario (esfera → mapa equirectangular W×H). Puro, sin libgdx. */
public final class Terreno {
    public static final int W = 256, H = 128, N = W * H;

    public static final float[] LAT = new float[H], COSLAT = new float[H];
    static final float[] CX = new float[N], CY = new float[N], CZ = new float[N];

    static {
        for (int y = 0; y < H; y++) {
            float lat = (y + 0.5f) / H * (float) Math.PI - (float) Math.PI / 2f;
            LAT[y] = lat; COSLAT[y] = (float) Math.cos(lat);
        }
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            float lon = (x + 0.5f) / W * 6.2831855f;
            float cl = COSLAT[y];
            int i = x + y * W;
            CX[i] = cl * (float) Math.cos(lon); CY[i] = (float) Math.sin(LAT[y]); CZ[i] = cl * (float) Math.sin(lon);
        }
    }

    private Terreno() {}

    // ---------------------------------------------------------------- ruido 3D
    static float hash3(int x, int y, int z, int seed) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177 + seed * 1442695041;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xffff) / 65535f;
    }

    public static float noise3(float x, float y, float z, float seed) {
        int s = (int) (seed * 131f);
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y), zi = (int) Math.floor(z);
        float fx = x - xi, fy = y - yi, fz = z - zi;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy); fz = fz * fz * (3 - 2 * fz);
        float a = hash3(xi, yi, zi, s), b = hash3(xi + 1, yi, zi, s);
        float c = hash3(xi, yi + 1, zi, s), d = hash3(xi + 1, yi + 1, zi, s);
        float e = hash3(xi, yi, zi + 1, s), f = hash3(xi + 1, yi, zi + 1, s);
        float g = hash3(xi, yi + 1, zi + 1, s), h = hash3(xi + 1, yi + 1, zi + 1, s);
        float x1 = a + (b - a) * fx, x2 = c + (d - c) * fx, x3 = e + (f - e) * fx, x4 = g + (h - g) * fx;
        float y1 = x1 + (x2 - x1) * fy, y2 = x3 + (x4 - x3) * fy;
        return y1 + (y2 - y1) * fz;
    }

    /** Ruido de la esfera en la celda i (sin costuras ni deformación polar). */
    public static float esfera(int i, float freq, float seed) {
        return noise3(CX[i] * freq + 11.3f, CY[i] * freq + 4.7f, CZ[i] * freq + 7.1f, seed);
    }

    public static float esfera(int i, float fx, float fy, float fz, float ox, float seed) {
        return noise3(CX[i] * fx + ox, CY[i] * fy + 4.7f, CZ[i] * fz + 7.1f, seed);
    }

    // ---------------------------------------------------------------- relieve
    public static void generar(Body b) {
        float[] h = new float[N];
        for (int i = 0; i < N; i++) {
            h[i] = 0.55f * esfera(i, 2.1f, b.seed) + 0.30f * esfera(i, 4.6f, b.seed + 5f)
                 + 0.15f * esfera(i, 9.5f, b.seed + 9f);
        }
        b.hgt = h;
        b.hs = Arrays.copyOf(h, N);
        Arrays.sort(b.hs);
        float[] cr = new float[N];
        Random r = new Random(Float.floatToIntBits(b.seed) * 31L + 7);
        for (int k = 0; k < 70; k++) {
            float u = r.nextFloat(), v = (float) (Math.asin(2 * r.nextFloat() - 1) / Math.PI + 0.5);
            float rad = 0.02f + 0.16f * (float) Math.pow(r.nextFloat(), 2.5);
            cubeta(cr, u, v, rad, 0.6f * rad + 0.02f);
        }
        for (float[] c : b.craters) cubeta(cr, c[0], c[1], c[2] * 0.035f, Math.min(0.3f, 0.03f * c[2]));
        b.crat = cr;
    }

    /** Añade un impacto (copia el arreglo: los lectores del render no se ven afectados). */
    public static void impacto(Body b, float u, float v, float size) {
        if (b.crat == null) return;
        float[] cr = b.crat.clone();
        cubeta(cr, u, v, size * 0.035f, Math.min(0.3f, 0.03f * size));
        b.crat = cr;
    }

    static void cubeta(float[] cr, float u, float v, float rad, float depth) {
        float lon = u * 6.2831855f, lat = (v - 0.5f) * (float) Math.PI;
        float cl = (float) Math.cos(lat);
        float cx = cl * (float) Math.cos(lon), cy = (float) Math.sin(lat), cz = cl * (float) Math.sin(lon);
        float lim = (float) Math.cos(Math.min(3f, rad * 1.4f));
        for (int i = 0; i < N; i++) {
            float dot = CX[i] * cx + CY[i] * cy + CZ[i] * cz;
            if (dot < lim) continue;
            float d = (float) Math.acos(Math.min(1f, dot));
            if (d < rad) { float q = d / rad; cr[i] -= depth * (1f - q * q); }
            else { float q = (d - rad) / (0.4f * rad); if (q < 1f) cr[i] += 0.3f * depth * (1f - q); }
        }
    }

    // ------------------------------------------------- clima por latitud (compartido)
    /** Variación de temperatura con la latitud: la atmósfera la reparte. */
    public static float dTlat(int y, float atm) {
        return (COSLAT[y] - 0.64f) * 95f * (1f - 0.6f * Math.min(1f, atm));
    }
}
