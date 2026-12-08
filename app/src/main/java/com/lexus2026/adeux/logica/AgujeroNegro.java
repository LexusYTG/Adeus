package com.lexus2026.adeux.logica;

import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType;

import java.util.Random;

/**
 * Agujero negro del intro, reutilizable en cualquier vista: disco de acreción de partículas con órbita kepleriana,
 * brillo Doppler, imagen del disco curvada por la lente gravitatoria sobre la sombra y anillo de fotones.
 * Es independiente de la escala: solo necesita dónde cae en pantalla, el radio de su sombra en píxeles, la distancia a la
 * cámara (en radios de sombra / 1,5) y la normal del disco en el espacio de la cámara.
 */
final class AgujeroNegro {
    /** Radio de la sombra en unidades del modelo (el disco va de 2,0 a 9,5). */
    static final float R_SOMBRA = 1.5f;
    private static final int ND = 1800;

    private final float[] dR = new float[ND], dA = new float[ND], dY = new float[ND], dS = new float[ND], dB = new float[ND];
    private final float[] qx = new float[ND], qy = new float[ND], qk = new float[ND], qb = new float[ND], qz = new float[ND];
    private final boolean[] qv = new boolean[ND];
    private final float[] col = new float[3];

    AgujeroNegro() {
        Random rnd = new Random(20260611L);
        for (int i = 0; i < ND; i++) {
            float u = rnd.nextFloat();
            dR[i] = 2.0f * (float) Math.pow(9.5f / 2.0f, u);                       // más densidad hacia dentro
            dA[i] = rnd.nextFloat() * 6.2831855f;
            dY[i] = (float) rnd.nextGaussian() * 0.05f * (0.4f + dR[i] * 0.18f);
            dS[i] = 0.025f + 0.05f * rnd.nextFloat();
            dB[i] = 0.35f + 0.65f * rnd.nextFloat();
        }
    }

    /**
     * @param cx,cy  centro en píxeles
     * @param rsh    radio de la sombra en píxeles
     * @param dn     distancia de la cámara al agujero, en unidades del modelo (1e6 = sin perspectiva)
     * @param nx,ny,nz normal del disco en espacio de cámara (x derecha, y arriba, z hacia el observador)
     * @param t      tiempo (s)
     * @param al     opacidad global
     */
    void dibujar(Adeus a, float cx, float cy, float rsh, float dn, float nx, float ny, float nz, float t, float al) {
        ShapeRenderer sr = a.sr;
        float U = a.U;
        if (rsh < 0.5f || al <= 0f) return;
        a.shape(false, ShapeType.Filled);
        if (dn < R_SOMBRA + 0.08f || rsh > 6000f) {                       // dentro del horizonte: todo negro
            sr.setColor(0f, 0f, 0f, al);
            sr.rect(0f, 0f, a.W, a.H);
            return;
        }
        // base del plano del disco en espacio de cámara
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1e-6f) { nx = 0f; ny = 1f; nz = 0f; nl = 1f; }
        nx /= nl; ny /= nl; nz /= nl;
        float e1x = ny * 1f - nz * 0f, e1y = nz * 0f - nx * 1f, e1z = nx * 0f - ny * 0f;      // n x (0,0,1)
        float l1 = (float) Math.sqrt(e1x * e1x + e1y * e1y + e1z * e1z);
        if (l1 < 1e-4f) { e1x = 1f; e1y = 0f; e1z = 0f; } else { e1x /= l1; e1y /= l1; e1z /= l1; }
        float e2x = ny * e1z - nz * e1y, e2y = nz * e1x - nx * e1z, e2z = nx * e1y - ny * e1x;   // n x e1

        float u = rsh / R_SOMBRA;                                                // píxeles por unidad del modelo
        float inc = (float) Math.sqrt(nx * nx + ny * ny);                        // 0 = de frente al disco, 1 = de canto
        // dirección "arriba" del disco en pantalla (donde se curva la imagen trasera) y su perpendicular
        float ax, ay;
        if (inc > 1e-3f) { ax = nx / inc; ay = ny / inc; } else { ax = 0f; ay = 1f; }
        if (ay < 0f) { ax = -ax; ay = -ay; }
        float bx = ay, by = -ax;

        // partículas: nivel de detalle según el tamaño en pantalla
        int n = rsh < 5f * U ? 0 : (int) Math.max(110f, Math.min(ND, ND * rsh / (46f * U)));
        float rot = t * 0.33f;
        for (int i = 0; i < n; i++) {
            float ang = dA[i] + rot * 7.9f * (float) Math.pow(dR[i], -1.5);
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            float ox = dR[i] * (ca * e1x + sa * e2x) + dY[i] * nx;
            float oy = dR[i] * (ca * e1y + sa * e2y) + dY[i] * ny;
            float oz = dR[i] * (ca * e1z + sa * e2z) + dY[i] * nz;
            float dep = dn - oz;
            if (dep < 0.4f) { qv[i] = false; continue; }
            float fac = dn / dep;
            qv[i] = true;
            qx[i] = cx + ox * u * fac; qy[i] = cy + oy * u * fac; qz[i] = oz; qk[i] = fac;
            float tx = -sa * e1x + ca * e2x;                                      // velocidad tangencial hacia la derecha de la pantalla
            qb[i] = dB[i] * (1f + 0.6f * tx);
        }

        // halo de la lente
        if (n > 0 || rsh > 3f * U) {
            for (int k = 0; k < 7; k++) {
                sr.setColor(1f, 0.62f - 0.04f * k, 0.25f, (0.025f + 0.012f * k) * al);
                sr.circle(cx, cy, rsh * (1.9f - 0.13f * k), 40);
            }
        }
        if (n == 0) {                                                             // lejos: disco como elipse de brillo + sombra
            sr.setColor(0.5f, 0.6f, 1f, 0.07f * al); sr.circle(cx, cy, rsh * 4.2f, 24);
            sr.setColor(1f, 0.55f, 0.2f, 0.28f * al); sr.circle(cx, cy, rsh * 2.5f, 24);
            sr.setColor(1f, 0.85f, 0.55f, 0.95f * al); sr.circle(cx, cy, rsh * 1.9f, 24);
            sr.setColor(0f, 0f, 0f, al); sr.circle(cx, cy, rsh * 1.25f, 24);
            return;
        }
        float arco = Math.min(1f, inc * 3f);
        // mitad trasera del disco + su imagen curvada por encima de la sombra
        for (int i = 0; i < n; i++) {
            if (!qv[i] || qz[i] >= 0f) continue;
            float[] c = colorDisco(dR[i]);
            float ap = Math.min(1f, 0.55f * qb[i]) * al;
            float s = Math.max(1.3f * U, Math.min(10f * U, dS[i] * u * qk[i]));
            sr.setColor(c[0], c[1], c[2], ap);
            sr.rect(qx[i] - s / 2f, qy[i] - s / 2f, s, s);
            float rp = dR[i] * u, ddx = qx[i] - cx, ddy = qy[i] - cy;
            float along = ddx * bx + ddy * by;
            if (Math.abs(along) < rp) {
                float h = (float) Math.sqrt(rp * rp - along * along);
                sr.setColor(c[0], c[1], c[2], ap * 0.7f * arco);
                sr.rect(cx + bx * along + ax * h - s / 2f, cy + by * along + ay * h - s / 2f, s, s);
            }
        }
        // anillo de fotones y sombra
        sr.setColor(1f, 0.85f, 0.6f, 0.75f * al); sr.circle(cx, cy, rsh * 1.035f, 64);
        sr.setColor(0f, 0f, 0f, al); sr.circle(cx, cy, rsh, 64);
        // mitad delantera
        for (int i = 0; i < n; i++) {
            if (!qv[i] || qz[i] < 0f) continue;
            float[] c = colorDisco(dR[i]);
            float s = Math.max(1.3f * U, Math.min(12f * U, dS[i] * u * qk[i]));
            sr.setColor(c[0], c[1], c[2], Math.min(1f, 0.6f * qb[i]) * al);
            sr.rect(qx[i] - s / 2f, qy[i] - s / 2f, s, s);
        }
    }

    /** Del blanco azulado del borde interior al rojo oscuro del exterior. */
    private float[] colorDisco(float r) {
        float k = Math.max(0f, Math.min(1f, (r - 2.0f) / 7.5f));
        if (k < 0.2f) { float u = k / 0.2f; col[0] = lerp(0.8f, 1f, u); col[1] = lerp(0.88f, 0.9f, u); col[2] = lerp(1f, 0.62f, u); }
        else if (k < 0.55f) { float u = (k - 0.2f) / 0.35f; col[0] = 1f; col[1] = lerp(0.9f, 0.55f, u); col[2] = lerp(0.62f, 0.2f, u); }
        else { float u = (k - 0.55f) / 0.45f; col[0] = lerp(1f, 0.6f, u); col[1] = lerp(0.55f, 0.15f, u); col[2] = lerp(0.2f, 0.08f, u); }
        return col;
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
}
