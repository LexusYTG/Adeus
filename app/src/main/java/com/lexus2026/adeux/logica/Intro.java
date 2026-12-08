package com.lexus2026.adeux.logica;

import static com.lexus2026.adeux.logica.Util.*;

import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType;
import com.badlogic.gdx.utils.Align;

import java.util.Random;

/**
 * Introducción del modo visitante: una splash screen falsa (solo texto) que se interrumpe con un chasquido y da paso a
 * una secuencia 3D (agujero negro hipermasivo, caída hacia su interior, colapso y explosión del universo).
 *
 * Todo se dibuja en coordenadas de pantalla con la proyección hecha a mano (una cámara mínima), usando el ShapeRenderer y
 * los textos de Adeus. No crea recursos de GPU: no hay nada que liberar.
 * "Narración" = texto (abajo a la derecha, salvo en la splash). "Escena" = lo que se ve en 3D.
 */
final class Intro {
    // ---- línea de tiempo (segundos)
    static final float T_FLASH = 15.9f;      // chasquido de dedos
    static final float T_A0 = 17.0f;         // escena 1: aparece el agujero negro
    static final float T_B0 = 45.6f;         // escena 2: dentro del agujero, hacia el punto multicolor
    static final float T_C0 = 56.6f;         // escena 3: explota el punto
    static final float T_F0 = 80.0f;         // fundido final
    static final float T_FIN = 81.4f;

    private static final class Cue {
        final float t0, t1; final String s; final boolean centro;
        Cue(float t0, float t1, String s, boolean centro) { this.t0 = t0; this.t1 = t1; this.s = s; this.centro = centro; }
    }

    private final Cue[] cues = {
            // splash falsa (centro)
            new Cue(0.8f, 3.4f, "Tan bello", true),
            new Cue(3.6f, 6.2f, "Tan vasto", true),
            new Cue(6.4f, 9.0f, "Tan tranquilo", true),
            new Cue(9.4f, 12.4f, "Tan... aburrido", true),
            new Cue(12.8f, 15.4f, "Hmmm... me pregunto si", true),
            new Cue(15.0f, 16.9f, "*chasquido de dedos*", true),
            // escena 1: agujero negro
            new Cue(22.0f, 26.0f, "Así empieza todo", false),
            new Cue(26.6f, 30.6f, "Un cuerpo de masa inimaginable", false),
            new Cue(31.2f, 34.8f, "Incomprensible", false),
            new Cue(35.4f, 40.6f, "Colapsando infinitamente sobre sí mismo", false),
            // escena 2: dentro
            new Cue(51.0f, 55.0f, "Cuando colapsa", false),
            // escena 3: explosión
            new Cue(61.0f, 65.0f, "Nace algo único", false),
            new Cue(65.6f, 67.8f, "En este punto", false),
            new Cue(68.0f, 70.2f, "En este sitio", false),
            new Cue(70.4f, 72.6f, "En esta era", false),
            new Cue(73.2f, 75.6f, "No tengo poder", false),
            new Cue(76.0f, 80.0f, "Aquí el único dios es el tiempo", false),
    };

    private final Adeus a;
    boolean fin;
    float T;
    private final GlyphLayout gl = new GlyphLayout();
    private final Random rnd = new Random(20260611L);
    private float W, H, U, cx, cy;

    // ---- estrellas de fondo (coordenadas normalizadas)
    private static final int NE = 320;
    private final float[] ex = new float[NE], ey = new float[NE], es = new float[NE], ep = new float[NE];

    // ---- cámara mínima
    private float cpx, cpy, cpz, fx, fy, fz, rx, ry, rz, ux, uy, uz, foc;
    private float sx, sy, sz;                           // resultado de proj()

    // ---- agujero negro: disco de acreción
    private static final int ND = 2200;
    private final float[] dR = new float[ND], dA = new float[ND], dY = new float[ND], dS = new float[ND], dB = new float[ND];
    private final float[] qx = new float[ND], qy = new float[ND], qz = new float[ND], qb = new float[ND];
    private final boolean[] qv = new boolean[ND];
    private static final int NW = 150;                  // rayos de luz estirados al caer
    private final float[] wAng = new float[NW], wLen = new float[NW], wOff = new float[NW];

    // ---- interior: estrellas que se abren desde el punto
    private static final int NS = 460;
    private final float[] sRho = new float[NS], sAng = new float[NS], sZ0 = new float[NS], sHue = new float[NS];

    // ---- explosión
    private static final int NP = 1300, NG = 16, NGS = 90;
    private final float[] pDx = new float[NP], pDy = new float[NP], pDz = new float[NP], pR = new float[NP], pTau = new float[NP],
            pHue = new float[NP], pSz = new float[NP];
    private final float[] gDx = new float[NG], gDy = new float[NG], gDz = new float[NG], gR = new float[NG], gS = new float[NG],
            gTau = new float[NG], gHue = new float[NG], gW = new float[NG];
    private final float[] g1x = new float[NG], g1y = new float[NG], g1z = new float[NG], g2x = new float[NG], g2y = new float[NG], g2z = new float[NG];
    private final float[] gsRho = new float[NG * NGS], gsAng = new float[NG * NGS], gsCol = new float[NG * NGS];

    Intro(Adeus a) {
        this.a = a;
        for (int i = 0; i < NE; i++) {
            ex[i] = rnd.nextFloat(); ey[i] = rnd.nextFloat();
            es[i] = 0.5f + rnd.nextFloat() * rnd.nextFloat() * 1.8f; ep[i] = rnd.nextFloat() * 6.2832f;
        }
        for (int i = 0; i < ND; i++) {
            float u = rnd.nextFloat();
            dR[i] = 2.0f * (float) Math.pow(9.5f / 2.0f, u);                       // más densidad hacia dentro
            dA[i] = rnd.nextFloat() * 6.2831855f;
            dY[i] = (float) rnd.nextGaussian() * 0.05f * (0.4f + dR[i] * 0.18f);
            dS[i] = 0.025f + 0.05f * rnd.nextFloat();
            dB[i] = 0.35f + 0.65f * rnd.nextFloat();
        }
        for (int i = 0; i < NW; i++) { wAng[i] = rnd.nextFloat() * 6.2831855f; wLen[i] = 0.15f + 0.55f * rnd.nextFloat(); wOff[i] = rnd.nextFloat(); }
        for (int i = 0; i < NS; i++) {
            sRho[i] = 0.15f + 2.4f * rnd.nextFloat() * rnd.nextFloat() + 0.05f; sAng[i] = rnd.nextFloat() * 6.2831855f;
            sZ0[i] = rnd.nextFloat(); sHue[i] = rnd.nextFloat();
        }
        for (int i = 0; i < NP; i++) {
            unit(rnd, tmp3);
            pDx[i] = tmp3[0]; pDy[i] = tmp3[1]; pDz[i] = tmp3[2];
            pR[i] = 25f + 95f * (float) Math.pow(rnd.nextFloat(), 0.7);
            pTau[i] = 0.7f + 1.6f * rnd.nextFloat();
            pHue[i] = rnd.nextFloat(); pSz[i] = 0.8f + 1.4f * rnd.nextFloat();
        }
        for (int g = 0; g < NG; g++) {
            unit(rnd, tmp3);
            gDx[g] = tmp3[0]; gDy[g] = tmp3[1]; gDz[g] = tmp3[2];
            gR[g] = 30f + 70f * rnd.nextFloat();
            gS[g] = 4f + 6f * rnd.nextFloat();
            gTau[g] = 1.1f + 1.0f * rnd.nextFloat();
            gHue[g] = rnd.nextFloat();
            gW[g] = (rnd.nextBoolean() ? 1f : -1f) * (0.25f + 0.4f * rnd.nextFloat());
            unit(rnd, tmp3);                                            // normal del plano de la galaxia
            float nx = tmp3[0], ny = tmp3[1], nz = tmp3[2];
            float ax = Math.abs(nx) < 0.8f ? 1f : 0f, ay = ax == 1f ? 0f : 1f;
            float e1x = ny * 0f - nz * ay, e1y = nz * ax - nx * 0f, e1z = nx * ay - ny * ax;    // n x (ax, ay, 0)
            float l1 = (float) Math.sqrt(e1x * e1x + e1y * e1y + e1z * e1z);
            e1x /= l1; e1y /= l1; e1z /= l1;
            g1x[g] = e1x; g1y[g] = e1y; g1z[g] = e1z;
            g2x[g] = ny * e1z - nz * e1y; g2y[g] = nz * e1x - nx * e1z; g2z[g] = nx * e1y - ny * e1x;   // n x e1
            for (int j = 0; j < NGS; j++) {
                int k = g * NGS + j;
                float rho = (float) Math.sqrt(rnd.nextFloat());
                gsRho[k] = rho;
                gsAng[k] = (float) Math.log(1f + 3f * rho) * 4.2f + (j % 2) * 3.14159f + (float) rnd.nextGaussian() * 0.22f;
                gsCol[k] = rnd.nextFloat();
            }
        }
    }

    private final float[] tmp3 = new float[3];

    private static void unit(Random r, float[] o) {
        float x, y, z, l;
        do { x = (float) r.nextGaussian(); y = (float) r.nextGaussian(); z = (float) r.nextGaussian(); l = x * x + y * y + z * z; } while (l < 1e-4f);
        l = (float) Math.sqrt(l);
        o[0] = x / l; o[1] = y / l; o[2] = z / l;
    }

    void saltar() { if (T < T_F0) T = T_F0; }

    private static float sm(float x) { x = x < 0f ? 0f : x > 1f ? 1f : x; return x * x * (3f - 2f * x); }
    private static float fr(float x) { return x - (float) Math.floor(x); }

    // ------------------------------------------------------------------ cuadro
    void dibujar(float dt) {
        T += dt;
        W = a.W; H = a.H; U = a.U; cx = W / 2f; cy = H / 2f;
        foc = (H * 0.5f) / (float) Math.tan(Math.toRadians(55.0) * 0.5);

        a.shape(false, ShapeType.Filled);
        a.sr.setColor(0f, 0f, 0f, 1f);
        a.sr.rect(0, 0, W, H);

        if (T < T_A0) splash(T);
        else if (T < T_B0) escenaA(T - T_A0);
        else if (T < T_C0) escenaB(T - T_B0);
        else escenaC(T - T_C0);

        // chasquido: destello + onda
        if (T >= T_FLASH && T < T_FLASH + 0.9f) {
            float k = (T - T_FLASH) / 0.9f;
            a.shape(false, ShapeType.Filled);
            a.sr.setColor(1f, 1f, 1f, (1f - k) * (1f - k) * 0.95f);
            a.sr.rect(0, 0, W, H);
            a.shape(false, ShapeType.Line);
            a.sr.setColor(1f, 1f, 1f, (1f - k) * 0.8f);
            a.sr.circle(cx, cy, H * 0.9f * k, 64);
        }
        // fundido final
        if (T >= T_F0) {
            a.shape(false, ShapeType.Filled);
            a.sr.setColor(0f, 0f, 0f, sm((T - T_F0) / (T_FIN - T_F0)));
            a.sr.rect(0, 0, W, H);
        }

        textos();

        // saltar (discreto, arriba a la derecha)
        a.hit("intro_saltar", W - 100 * U, H - 40 * U, 96 * U, 36 * U);
        a.txt("Saltar >", W - 14 * U, H - 22 * U, Align.right, 0.8f, 0.7f, 0.8f, 0.95f, 0.38f);

        if (T >= T_FIN) fin = true;
    }

    // ------------------------------------------------------------------ textos (narración)
    private void textos() {
        for (Cue c : cues) {
            if (T < c.t0 || T > c.t1) continue;
            float al = sm((T - c.t0) / 0.7f) * sm((c.t1 - T) / 0.7f);
            if (al <= 0.01f) continue;
            if (c.centro) {
                float sc = 2.1f;
                if (c.s.startsWith("Tan...")) {                 // lleva el bostezo 🥱 dibujado a un lado
                    float tw = ancho(c.s, sc), r = 15 * U, gap = 16 * U;
                    float x0 = cx - (tw + gap + 2 * r) / 2f;
                    a.txt(c.s, x0 + tw / 2f, cy, Align.center, sc, 0.9f, 0.95f, 1f, al);
                    bostezo(x0 + tw + gap + r, cy + 2 * U, r, al);
                } else {
                    a.txt(c.s, cx, cy, Align.center, c.s.startsWith("*") ? 1.7f : sc, 0.9f, 0.95f, 1f, al * (c.s.startsWith("*") ? 0.8f : 1f));
                }
            } else {
                a.shape(false, ShapeType.Filled);
                a.sr.setColor(0.6f, 0.85f, 1f, 0.45f * al);
                a.sr.rect(W - 30 * U - 40 * U, 62 * U, 40 * U, 1.5f * U);
                a.txt(c.s, W - 30 * U, 46 * U, Align.right, 1.2f, 0.92f, 0.96f, 1f, al);
            }
        }
        if (T < T_FLASH) a.txt("A  D  E  U  S", cx, H - 34 * U, Align.center, 0.9f, 0.55f, 0.75f, 0.95f, 0.35f * sm(T / 2f));
    }

    private float ancho(String s, float sc) {
        a.font.getData().setScale(sc * U * 0.85f);
        gl.setText(a.font, s);
        return gl.width;
    }

    /** Cara que bosteza (aprox. de 🥱), dibujada con formas porque la fuente de mapa de bits no tiene emojis. */
    private void bostezo(float x, float y, float r, float al) {
        a.shape(false, ShapeType.Filled);
        a.sr.setColor(1f, 0.82f, 0.25f, al);
        a.sr.circle(x, y, r, 28);
        a.sr.setColor(0.4f, 0.22f, 0.05f, al);
        a.sr.rectLine(x - 0.62f * r, y + 0.34f * r, x - 0.2f * r, y + 0.24f * r, 0.17f * r);   // ojos entrecerrados
        a.sr.rectLine(x + 0.2f * r, y + 0.24f * r, x + 0.62f * r, y + 0.34f * r, 0.17f * r);
        a.sr.ellipse(x - 0.28f * r, y - 0.75f * r, 0.56f * r, 0.72f * r);                      // boca abierta
        a.sr.setColor(0.95f, 0.45f, 0.4f, al);
        a.sr.ellipse(x - 0.16f * r, y - 0.72f * r, 0.32f * r, 0.26f * r);                      // lengua
    }

    // ------------------------------------------------------------------ cámara mínima
    private void camara(float px, float py, float pz, float tx, float ty, float tz) {
        cpx = px; cpy = py; cpz = pz;
        float dx = tx - px, dy = ty - py, dz = tz - pz;
        float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-6f) l = 1e-6f;
        fx = dx / l; fy = dy / l; fz = dz / l;
        // right = f x up(0,1,0)
        rx = -fz; ry = 0f; rz = fx;
        float rl = (float) Math.sqrt(rx * rx + rz * rz);
        if (rl < 1e-5f) { rx = 1f; rz = 0f; rl = 1f; }
        rx /= rl; rz /= rl;
        // up = right x f
        ux = ry * fz - rz * fy; uy = rz * fx - rx * fz; uz = rx * fy - ry * fx;
    }

    private boolean proj(float x, float y, float z) {
        float dx = x - cpx, dy = y - cpy, dz = z - cpz;
        float zc = dx * fx + dy * fy + dz * fz;
        if (zc < 0.05f) return false;
        sx = cx + foc * (dx * rx + dy * ry + dz * rz) / zc;
        sy = cy + foc * (dx * ux + dy * uy + dz * uz) / zc;
        sz = zc;
        return true;
    }

    private void estrellasFondo(float alfa, float deriva) {
        a.shape(false, ShapeType.Filled);
        for (int i = 0; i < NE; i++) {
            float tw = 0.65f + 0.35f * (float) Math.sin(T * (0.6f + es[i]) + ep[i]);
            float x = fr(ex[i] - deriva * (0.4f + es[i] * 0.3f)) * W, y = ey[i] * H;
            float s = es[i] * U;
            a.sr.setColor(0.8f, 0.88f, 1f, alfa * tw * (0.25f + 0.25f * es[i]));
            a.sr.rect(x, y, s, s);
        }
    }

    // ------------------------------------------------------------------ splash falsa
    private void splash(float t) {
        // nebulosa tenue y estrellas a la deriva: todo muy tranquilo
        a.shape(false, ShapeType.Filled);
        float k = sm(t / 2.5f);
        for (int i = 0; i < 5; i++) {
            float px = W * (0.15f + 0.18f * i) + (float) Math.sin(t * 0.15f + i * 1.7f) * 40 * U, py = H * (0.35f + 0.3f * (float) Math.sin(i * 2.3f + 0.5f));
            a.sr.setColor(0.18f + 0.05f * i, 0.22f, 0.5f - 0.05f * i, 0.035f * k);
            a.sr.circle(px, py, H * (0.35f + 0.05f * i), 40);
        }
        estrellasFondo(k, t * 0.004f);
        if (t > T_FLASH - 0.1f) {                      // tras el chasquido, negro
            a.shape(false, ShapeType.Filled);
            a.sr.setColor(0f, 0f, 0f, Math.min(1f, (t - (T_FLASH - 0.1f)) / 0.7f));
            a.sr.rect(0, 0, W, H);
        }
    }

    // ------------------------------------------------------------------ escena 1: agujero negro hipermasivo
    private static final float R_SOMBRA = 1.5f;

    private void escenaA(float t) {
        float ap = sm(t / 3.5f);
        float D;
        if (t < 21f) {                                  // se acerca... se acerca más... más... aún más (cuatro empujes)
            float s = t / 21f * 4f; int i = Math.min(3, (int) s); float f = s - i;
            D = 140f * (float) Math.pow(0.07, (i + sm(f)) / 4f);
        } else {                                        // y de a poco se va metiendo dentro
            D = 9.8f * (float) Math.pow(0.04, sm((t - 21f) / 7.6f));
        }
        float incl = 0.16f + 0.14f * sm(t / 24f), az = 0.12f + 0.04f * t;
        float cp = (float) Math.cos(incl);
        camara(D * cp * (float) Math.sin(az), D * (float) Math.sin(incl), D * cp * (float) Math.cos(az), 0f, 0f, 0f);

        estrellasFondo(ap * (1f - sm((t - 24f) / 4f)), 0f);

        // disco: posiciones y sombreado
        float rot = t * 1.1f;
        for (int i = 0; i < ND; i++) {
            float ang = dA[i] + rot * 1.8f * (float) Math.pow(dR[i], -1.5) * 4f;
            float wx = dR[i] * (float) Math.cos(ang), wz = dR[i] * (float) Math.sin(ang);
            qv[i] = proj(wx, dY[i], wz);
            if (!qv[i]) continue;
            qx[i] = sx; qy[i] = sy; qz[i] = sz;
            float dop = (-(float) Math.sin(ang)) * rx + ((float) Math.cos(ang)) * rz;        // velocidad tangencial vista desde la cámara
            qb[i] = dB[i] * (1f + 0.6f * dop);
        }

        float rsh = D > R_SOMBRA + 0.05f ? foc * R_SOMBRA / (float) Math.sqrt(D * D - R_SOMBRA * R_SOMBRA) : 1e6f;
        float pxu = foc / D;                           // píxeles por unidad a la profundidad del agujero

        a.shape(false, ShapeType.Filled);
        // brillo de la lente gravitatoria alrededor de la sombra
        if (rsh < 4000f) {
            for (int k = 0; k < 7; k++) {
                a.sr.setColor(1f, 0.62f - 0.04f * k, 0.25f, (0.025f + 0.012f * k) * ap);
                a.sr.circle(cx, cy, rsh * (1.9f - 0.13f * k), 48);
            }
        }
        // mitad trasera del disco + su imagen curvada por encima de la sombra
        for (int i = 0; i < ND; i++) {
            if (!qv[i] || qz[i] <= D) continue;
            float[] c = colorDisco(dR[i]);
            float al = Math.min(1f, 0.55f * qb[i]) * ap;
            float s = Math.max(1.3f * U, Math.min(10f * U, dS[i] * foc / qz[i]));
            a.sr.setColor(c[0], c[1], c[2], al);
            a.sr.rect(qx[i] - s / 2f, qy[i] - s / 2f, s, s);
            float rp = dR[i] * pxu, ddx = qx[i] - cx;
            if (Math.abs(ddx) < rp) {
                float yy = cy + (float) Math.sqrt(rp * rp - ddx * ddx);
                a.sr.setColor(c[0], c[1], c[2], al * 0.7f);
                a.sr.rect(qx[i] - s / 2f, yy - s / 2f, s, s);
            }
        }
        // sombra
        a.sr.setColor(0f, 0f, 0f, 1f);
        if (rsh >= 4000f) a.sr.rect(0, 0, W, H);
        else a.sr.circle(cx, cy, rsh, 64);
        if (rsh < 4000f) {
            a.shape(false, ShapeType.Line);
            a.sr.setColor(1f, 0.85f, 0.6f, 0.75f * ap);
            a.sr.circle(cx, cy, rsh * 1.02f, 64);
            a.shape(false, ShapeType.Filled);
        }
        // mitad delantera del disco
        for (int i = 0; i < ND; i++) {
            if (!qv[i] || qz[i] > D) continue;
            float[] c = colorDisco(dR[i]);
            float s = Math.max(1.3f * U, Math.min(12f * U, dS[i] * foc / qz[i]));
            a.sr.setColor(c[0], c[1], c[2], Math.min(1f, 0.6f * qb[i]) * ap);
            a.sr.rect(qx[i] - s / 2f, qy[i] - s / 2f, s, s);
        }
        // al caer, la luz se estira en rayos
        if (t > 21f) {
            float wv = sm((t - 21f) / 7.6f);
            for (int i = 0; i < NW; i++) {
                float r0 = (rsh < 4000f ? rsh : H * 0.04f) * (1f + 0.25f * wOff[i]) + wOff[i] * 14 * U;
                float r1 = r0 + wv * H * wLen[i];
                float cs = (float) Math.cos(wAng[i]), sn = (float) Math.sin(wAng[i]);
                a.sr.setColor(1f, 0.78f - 0.3f * wOff[i], 0.45f, 0.35f * wv);
                a.sr.rectLine(cx + cs * r0, cy + sn * r0, cx + cs * r1, cy + sn * r1, 1.3f * U);
            }
        }
    }

    private final float[] col3 = new float[3];

    /** Del blanco azulado del borde interior al rojo oscuro del exterior. */
    private float[] colorDisco(float r) {
        float k = clamp((r - 2.0f) / 7.5f, 0f, 1f);
        if (k < 0.2f) { float u = k / 0.2f; col3[0] = lerp(0.8f, 1f, u); col3[1] = lerp(0.88f, 0.9f, u); col3[2] = lerp(1f, 0.62f, u); }
        else if (k < 0.55f) { float u = (k - 0.2f) / 0.35f; col3[0] = 1f; col3[1] = lerp(0.9f, 0.55f, u); col3[2] = lerp(0.62f, 0.2f, u); }
        else { float u = (k - 0.55f) / 0.45f; col3[0] = lerp(1f, 0.6f, u); col3[1] = lerp(0.55f, 0.15f, u); col3[2] = lerp(0.2f, 0.08f, u); }
        return col3;
    }

    // ------------------------------------------------------------------ escena 2: dentro, hacia el punto multicolor
    private void escenaB(float t) {
        float u = t / (T_C0 - T_B0);
        float ent = sm(t / 1.5f);
        // posición acumulada del avance (acelera)
        float zph = 0.10f * t + 0.35f * t * t * t / 363f;
        float vel = 0.10f + 0.35f * u * u;
        a.shape(false, ShapeType.Filled);
        for (int i = 0; i < NS; i++) {
            float z = 1f - fr(sZ0[i] + zph);
            float z2 = Math.min(1f, z + 0.045f * (vel / 0.1f) * 0.6f);
            float zd = 1f + 60f * z, zd2 = 1f + 60f * z2;
            float r1 = foc * sRho[i] / zd, r2 = foc * sRho[i] / zd2;
            if (r1 > W) continue;
            float cs = (float) Math.cos(sAng[i]), sn = (float) Math.sin(sAng[i]);
            float[] c = hsv(0.58f + 0.3f * sHue[i] + 0.1f * u, 0.45f * (0.3f + u), 1f);
            float al = (float) Math.pow(1f - z, 1.4) * ent * (0.35f + 0.5f * sHue[i]);
            a.sr.setColor(c[0], c[1], c[2], al);
            a.sr.rectLine(cx + cs * r2, cy + sn * r2, cx + cs * r1, cy + sn * r1, (0.8f + 1.4f * (1f - z)) * U);
        }
        // anillos de materia que se contraen
        a.shape(false, ShapeType.Line);
        for (int k = 0; k < 4; k++) {
            float ph = fr(0.17f * t + k / 4f);
            a.sr.setColor(1f, 0.35f, 0.22f, 0.2f * (float) Math.sin(3.14159f * ph) * (0.4f + u) * ent);
            a.sr.circle(cx, cy, H * 0.75f * (1f - ph), 56);
        }
        a.shape(false, ShapeType.Filled);
        // el punto multicolor del centro (crece, vibra y se satura de luz)
        float shake = sm((u - 0.8f) / 0.2f) * 7f * U;
        float px = cx + (float) rnd.nextGaussian() * shake * 0.4f, py = cy + (float) rnd.nextGaussian() * shake * 0.4f;
        float rp = (1.5f + 11f * (float) Math.pow(u, 2.5)) * U * sm(t / 2.5f);
        for (int k = 5; k >= 0; k--) {
            float[] c = hsv(fr(0.15f * k + 0.5f * T), 0.75f, 1f);
            a.sr.setColor(c[0], c[1], c[2], 0.22f * sm(t / 2.5f));
            a.sr.circle(px, py, rp * (1f + 0.55f * k), 28);
        }
        for (int k = 0; k < 8; k++) {
            float an = k * 0.7854f + T * 0.9f;
            float[] c = hsv(fr(k / 8f + 0.3f * T), 0.7f, 1f);
            a.sr.setColor(c[0], c[1], c[2], 0.5f * sm(t / 2.5f));
            a.sr.rectLine(px, py, px + (float) Math.cos(an) * rp * 3.4f, py + (float) Math.sin(an) * rp * 3.4f, 0.9f * U);
        }
        a.sr.setColor(1f, 1f, 1f, sm(t / 2.5f));
        a.sr.circle(px, py, Math.max(rp * 0.55f, 1.2f * U), 20);
        // la luz se acumula antes del estallido
        float wb = sm((u - 0.9f) / 0.1f) * 0.85f;
        if (wb > 0f) { a.sr.setColor(1f, 1f, 1f, wb); a.sr.rect(0, 0, W, H); }
        // la caída desde el agujero negro entra sin corte: los rayos de la escena anterior se apagan
        if (t < 1.2f) {
            float wv = 1f - sm(t / 1.2f);
            for (int i = 0; i < NW; i++) {
                float r0 = H * 0.04f + wOff[i] * 14 * U, r1 = r0 + H * wLen[i];
                float cs = (float) Math.cos(wAng[i]), sn = (float) Math.sin(wAng[i]);
                a.sr.setColor(1f, 0.78f - 0.3f * wOff[i], 0.45f, 0.35f * wv);
                a.sr.rectLine(cx + cs * r0, cy + sn * r0, cx + cs * r1, cy + sn * r1, 1.3f * U);
            }
        }
    }

    // ------------------------------------------------------------------ escena 3: explota el punto
    private void escenaC(float t) {
        float ec = 1f - (float) Math.pow(1f - Math.min(1f, t / 16f), 3);
        float dist = 28f + 160f * ec, yaw = 0.5f + 0.08f * t, pit = 0.28f, cpch = (float) Math.cos(pit);
        camara(dist * cpch * (float) Math.sin(yaw), dist * (float) Math.sin(pit), dist * cpch * (float) Math.cos(yaw), 0f, 0f, 0f);
        a.shape(false, ShapeType.Filled);

        // polvo y cuerpos: salen disparados a velocidades absurdas y frenan
        boolean estela = t < 3.5f;
        for (int i = 0; i < NP; i++) {
            float e1 = 1f - (float) Math.exp(-t / pTau[i]);
            float x = pDx[i] * pR[i] * e1, y = pDy[i] * pR[i] * e1, z = pDz[i] * pR[i] * e1;
            if (!proj(x, y, z)) continue;
            float px = sx, py = sy, pz = sz;
            float[] c = hsv(pHue[i] * 0.25f + (pHue[i] > 0.7f ? 0.55f : 0.02f), 0.55f, 1f);
            float al = Math.min(1f, 0.55f + 0.4f * pHue[i]);
            if (estela) {
                float e0 = 1f - (float) Math.exp(-Math.max(0f, t - 0.05f) / pTau[i]);
                if (proj(pDx[i] * pR[i] * e0, pDy[i] * pR[i] * e0, pDz[i] * pR[i] * e0)) {
                    a.sr.setColor(c[0], c[1], c[2], al * 0.8f);
                    a.sr.rectLine(sx, sy, px, py, Math.max(1f * U, pSz[i] * U * 0.8f));
                    continue;
                }
            }
            float s = Math.max(1f * U, Math.min(7f * U, pSz[i] * U * 38f / pz * 3f));
            a.sr.setColor(c[0], c[1], c[2], al);
            a.sr.rect(px - s / 2f, py - s / 2f, s, s);
        }

        // galaxias
        for (int g = 0; g < NG; g++) {
            float e1 = 1f - (float) Math.exp(-t / gTau[g]);
            float ccx = gDx[g] * gR[g] * e1, ccy = gDy[g] * gR[g] * e1, ccz = gDz[g] * gR[g] * e1;
            float sEf = gS[g] * (0.15f + 0.85f * e1);
            float giro = gW[g] * t;
            if (!proj(ccx, ccy, ccz)) continue;
            float gx0 = sx, gy0 = sy, gz0 = sz;
            a.sr.setColor(1f, 0.85f, 0.55f, 0.16f);
            a.sr.circle(gx0, gy0, Math.max(2.5f * U, sEf * 0.45f * foc / gz0), 20);
            for (int j = 0; j < NGS; j++) {
                int k = g * NGS + j;
                float ph = gsAng[k] + giro, rr = sEf * gsRho[k];
                float cs = (float) Math.cos(ph) * rr, sn = (float) Math.sin(ph) * rr;
                float wx = ccx + cs * g1x[g] + sn * g2x[g], wy = ccy + cs * g1y[g] + sn * g2y[g], wz = ccz + cs * g1z[g] + sn * g2z[g];
                if (!proj(wx, wy, wz)) continue;
                float[] c;
                if (gsRho[k] < 0.28f) { col3[0] = 1f; col3[1] = 0.88f; col3[2] = 0.6f; c = col3; }
                else c = hsv(fr(gHue[g] * 0.3f + 0.55f + 0.12f * gsCol[k]), 0.55f, 1f);
                float s = Math.max(1.1f * U, Math.min(5f * U, 1.1f * U * 60f / sz));
                a.sr.setColor(c[0], c[1], c[2], 0.35f + 0.5f * gsCol[k]);
                a.sr.rect(sx - s / 2f, sy - s / 2f, s, s);
            }
        }

        // el estallido: onda de choque y destello
        if (t < 2.4f) {
            a.shape(false, ShapeType.Line);
            a.sr.setColor(1f, 0.9f, 0.7f, 0.7f * (1f - t / 2.4f));
            a.sr.circle(cx, cy, H * 1.3f * (1f - (float) Math.exp(-t * 1.8f)), 72);
            a.shape(false, ShapeType.Filled);
        }
        if (t < 1.4f) {
            float k = 1f - t / 1.4f;
            a.sr.setColor(1f, 1f, 1f, k * k);
            a.sr.rect(0, 0, W, H);
        }
    }
}
