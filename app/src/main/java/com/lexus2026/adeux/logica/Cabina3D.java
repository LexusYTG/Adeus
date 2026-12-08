package com.lexus2026.adeux.logica;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType;
import com.badlogic.gdx.math.Vector3;

/**
 * Cabina de la nave modelada en 3D (vigas, consola, pantallas, palanca, radar holográfico) y dibujada con su propia cámara
 * fija a la nave y con profundidad real; el mundo se ve a través del parabrisas. La cabina se balancea con la inercia de
 * los giros y vibra con la velocidad. Los datos (texto) se colocan sobre las pantallas proyectando sus esquinas.
 */
final class Cabina3D {
    private final PerspectiveCamera cc = new PerspectiveCamera(60f, 1f, 1f);
    private final Vector3 v = new Vector3();
    private ShapeRenderer sr;
    private float hh, hw;

    // ---- radar: los NR objetos más cercanos, en el marco de la nave (x derecha, y arriba, -z proa)
    static final int NR = 14;
    final float[] rdD = new float[NR], rdX = new float[NR], rdY = new float[NR], rdZ = new float[NR], rdC = new float[NR * 3], rdT = new float[NR];
    final int[] rdTag = new int[NR];
    int rdN;
    private float rrx, rry, rrz, rux, ruy, ruz, rfx, rfy, rfz;

    // ---- posiciones en pantalla (px) de las pantallas de la consola, para el texto
    float cenX, cenY, izqX, izqY, derX, derY, radX, radY;

    void radarInicio(PerspectiveCamera c) {
        rdN = 0;
        rfx = c.direction.x; rfy = c.direction.y; rfz = c.direction.z;
        rux = c.up.x; ruy = c.up.y; ruz = c.up.z;
        rrx = rfy * ruz - rfz * ruy; rry = rfz * rux - rfx * ruz; rrz = rfx * ruy - rfy * rux;
    }

    /** Ofrece un objeto al radar (desplazamiento mundial desde la nave); se queda con los más cercanos. */
    void radarOfrecer(float dx, float dy, float dz, int tag, float tam) {
        float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (rdN == NR && d >= rdD[NR - 1]) return;
        int k = rdN < NR ? rdN++ : NR - 1;
        while (k > 0 && rdD[k - 1] > d) {
            rdD[k] = rdD[k - 1]; rdX[k] = rdX[k - 1]; rdY[k] = rdY[k - 1]; rdZ[k] = rdZ[k - 1]; rdTag[k] = rdTag[k - 1]; rdT[k] = rdT[k - 1];
            k--;
        }
        rdD[k] = d; rdTag[k] = tag; rdT[k] = tam;
        rdX[k] = dx * rrx + dy * rry + dz * rrz;                     // derecha
        rdY[k] = dx * rux + dy * ruy + dz * ruz;                     // arriba
        rdZ[k] = -(dx * rfx + dy * rfy + dz * rfz);                  // proa = -z
    }

    // ------------------------------------------------------------------ geometría
    private float X(float sx, float d) { return sx * hw * d; }
    private float Y(float sy, float d) { return sy * hh * d; }

    /** Bloque cuya cara frontal ocupa (cx±w/2, cy±h/2) en coordenadas de pantalla normalizadas a la profundidad dF. */
    private void bloque(float cx, float cy, float w, float h, float dF, float dep, float r, float g, float b) {
        sr.identity();
        sr.translate(X(cx, dF), Y(cy, dF), -(dF + dep / 2f));
        float W = w * hw * dF, H = h * hh * dF;
        sr.setColor(r, g, b, 1f);
        sr.box(-W / 2f, -H / 2f, dep / 2f, W, H, dep);
        if (dep > 0.05f) {                                           // filo de luz en el borde superior
            sr.setColor(Math.min(1f, r * 1.8f + 0.03f), Math.min(1f, g * 1.8f + 0.04f), Math.min(1f, b * 1.8f + 0.06f), 1f);
            sr.box(-W / 2f, H * 0.5f - H * 0.05f, dep / 2f + 0.003f, W, H * 0.05f, 0.006f + dep * 0.1f);
        }
    }

    /** Viga entre dos puntos de pantalla normalizados a la profundidad d. */
    private void viga(float x0, float y0, float x1, float y1, float d, float th, float dep, float r, float g, float b) {
        float ax = X(x0, d), ay = Y(y0, d), bx = X(x1, d), by = Y(y1, d);
        float dx = bx - ax, dy = by - ay;
        float L = (float) Math.sqrt(dx * dx + dy * dy);
        float ang = (float) Math.toDegrees(Math.atan2(dy, dx));
        float H = th * hh * d;
        sr.identity();
        sr.translate((ax + bx) / 2f, (ay + by) / 2f, -(d + dep / 2f));
        sr.rotate(0f, 0f, 1f, ang);
        sr.setColor(r, g, b, 1f);
        sr.box(-L / 2f, -H / 2f, dep / 2f, L, H, dep);
        sr.setColor(Math.min(1f, r * 1.9f + 0.03f), Math.min(1f, g * 1.9f + 0.04f), Math.min(1f, b * 1.9f + 0.06f), 1f);
        sr.box(-L / 2f, H * 0.22f, dep / 2f + 0.004f, L, H * 0.16f, dep + 0.008f);
    }

    private void marco(float cx, float cy, float w, float h, float d, float r, float g, float b, float al) {
        sr.identity();
        sr.translate(0f, 0f, -d);
        sr.setColor(r, g, b, al);
        float W = w * hw * d, H = h * hh * d;
        sr.rect(X(cx, d) - W / 2f, Y(cy, d) - H / 2f, W, H);
    }

    private float px, py;
    private void proyectar(float cx, float cy, float d, float W, float H) {
        v.set(X(cx, d), Y(cy, d), -d);
        cc.project(v, 0f, 0f, W, H);
        px = v.x; py = v.y;
    }

    // ------------------------------------------------------------------ dibujo
    /**
     * @param vel  velocidad relativa 0..1 (escala logarítmica) para vibración, estelas y barra
     * @param obj  velocidad objetivo 0..1
     * @param asist asistente de frenado activo
     * @param girY,girP velocidades angulares de la nave (rad/s), para el balanceo de la cabina
     */
    void dibujar(Adeus a, float vel, float obj, boolean asist, float girY, float girP, float t) {
        sr = a.sr;
        a.endShape();
        float W = a.W, H = a.H;
        cc.fieldOfView = a.cam.fieldOfView;
        cc.viewportWidth = W; cc.viewportHeight = H;
        hh = (float) Math.tan(Math.toRadians(cc.fieldOfView) * 0.5);
        hw = hh * W / H;
        float sh = vel * 0.0035f * (float) Math.sin(t * 47f);
        float ix = Math.max(-0.05f, Math.min(0.05f, -girY * 0.012f)), iy = Math.max(-0.04f, Math.min(0.04f, girP * 0.012f));
        cc.position.set(ix + sh, iy + sh * 0.7f, 0f);
        cc.direction.set(0f, 0f, -1f);
        cc.up.set(0f, 1f, 0f);
        cc.near = 0.05f; cc.far = 80f;
        cc.update();

        Gdx.gl.glClear(GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDepthFunc(GL20.GL_LEQUAL);
        Gdx.gl.glLineWidth(Math.max(1f, a.U * 1.1f));
        sr.setProjectionMatrix(cc.combined);

        // 1) estelas de velocidad: líneas 3D que se abren desde la proa (sin escribir profundidad: la cabina las tapa)
        if (vel > 0.02f) {
            Gdx.gl.glDepthMask(false);
            sr.begin(ShapeType.Line);
            sr.identity();
            for (int i = 0; i < 70; i++) {
                float an = i * 2.3999631f;                                       // ángulo áureo
                float rho = 0.25f + 2.2f * (((i * 37) % 17) / 17f);
                float z0 = 2f + 38f * frac(t * (0.35f + 0.9f * vel) + i * 0.137f);
                float L = 1.2f + vel * 16f;
                float al = 0.10f + 0.45f * vel;
                sr.setColor(0.65f, 0.82f, 1f, al * (1f - z0 / 42f));
                float cx = (float) Math.cos(an) * rho, cy = (float) Math.sin(an) * rho;
                sr.line(cx, cy, -z0, cx, cy, -(z0 + L));
            }
            sr.end();
            Gdx.gl.glDepthMask(true);
        }

        // 2) cabina sólida
        sr.begin(ShapeType.Filled);
        float[] hull = {0.060f, 0.070f, 0.090f}, mid = {0.095f, 0.110f, 0.145f}, dark = {0.035f, 0.040f, 0.055f};
        // consola
        bloque(0f, -0.90f, 2.9f, 0.72f, 0.85f, 0.55f, hull[0], hull[1], hull[2]);
        bloque(0f, -0.70f, 1.00f, 0.46f, 0.72f, 0.40f, mid[0], mid[1], mid[2]);
        bloque(-0.80f, -0.64f, 0.70f, 0.40f, 0.80f, 0.40f, mid[0], mid[1], mid[2]);
        bloque(0.80f, -0.64f, 0.70f, 0.40f, 0.80f, 0.40f, mid[0], mid[1], mid[2]);
        // pantallas
        bloque(0f, -0.70f, 0.82f, 0.32f, 0.712f, 0.01f, 0.010f, 0.035f, 0.050f);
        bloque(-0.80f, -0.64f, 0.52f, 0.26f, 0.792f, 0.01f, 0.010f, 0.030f, 0.040f);
        bloque(0.80f, -0.64f, 0.52f, 0.26f, 0.792f, 0.01f, 0.010f, 0.030f, 0.040f);
        // barra de velocidad (real) y marca de objetivo en la pantalla central
        float bw = 0.74f;
        if (vel > 0.003f) bloque(-bw / 2f + bw * vel / 2f, -0.76f, bw * vel, 0.07f, 0.708f, 0.004f, 0.20f, 0.80f, 1f);
        bloque(-bw / 2f + bw * obj, -0.76f, 0.012f, 0.13f, 0.708f, 0.004f, 1f, 0.65f, 0.20f);
        // asistente (pantalla izquierda): verde encendido / rojo apagado
        bloque(-0.80f, -0.66f, 0.12f, 0.10f, 0.788f, 0.004f, asist ? 0.2f : 0.9f, asist ? 0.9f : 0.2f, 0.25f);
        // vigas del parabrisas
        viga(-1.22f, -0.55f, -0.60f, 1.14f, 0.90f, 0.16f, 0.25f, hull[0], hull[1], hull[2]);
        viga(1.22f, -0.55f, 0.60f, 1.14f, 0.90f, 0.16f, 0.25f, hull[0], hull[1], hull[2]);
        viga(-0.62f, 1.05f, 0.62f, 1.05f, 0.90f, 0.20f, 0.30f, dark[0], dark[1], dark[2]);
        viga(0f, 1.12f, 0f, 0.93f, 0.85f, 0.045f, 0.12f, mid[0], mid[1], mid[2]);
        bloque(0f, 0.90f, 0.20f, 0.10f, 0.80f, 0.20f, mid[0], mid[1], mid[2]);
        // paneles laterales
        bloque(-1.13f, -0.15f, 0.30f, 1.05f, 0.95f, 0.30f, dark[0], dark[1], dark[2]);
        bloque(1.13f, -0.15f, 0.30f, 1.05f, 0.95f, 0.30f, dark[0], dark[1], dark[2]);
        // palanca de empuje: su ángulo es la velocidad objetivo
        sr.identity();
        sr.translate(X(0.40f, 0.70f), Y(-0.49f, 0.70f), -0.76f);
        sr.rotate(1f, 0f, 0f, 38f - 80f * obj);
        sr.setColor(0.55f, 0.58f, 0.64f, 1f);
        sr.box(-0.008f, 0f, 0.008f, 0.016f, 0.15f, 0.016f);
        sr.setColor(1f, 0.55f, 0.2f, 1f);
        sr.box(-0.016f, 0.14f, 0.016f, 0.032f, 0.04f, 0.032f);
        sr.end();

        // 3) luces y hologramas (líneas con transparencia; la cabina sí las oculta)
        Gdx.gl.glDepthMask(false);
        sr.begin(ShapeType.Line);
        sr.identity();
        sr.setColor(0.25f, 0.75f, 1f, 0.55f);
        sr.line(X(-1.3f, 0.85f), Y(-0.535f, 0.85f), -0.85f, X(1.3f, 0.85f), Y(-0.535f, 0.85f), -0.85f);
        marco(0f, -0.70f, 0.82f, 0.32f, 0.712f, 0.3f, 0.9f, 1f, 0.8f);
        marco(-0.80f, -0.64f, 0.52f, 0.26f, 0.792f, 0.3f, 0.9f, 1f, 0.6f);
        marco(0.80f, -0.64f, 0.52f, 0.26f, 0.792f, 0.3f, 0.9f, 1f, 0.6f);
        // retícula holográfica
        sr.identity();
        sr.translate(0f, 0f, -1.6f);
        float rr = 0.12f * hh * 1.6f;
        sr.setColor(1f, 0.35f, 0.25f, 0.85f);
        sr.circle(0f, 0f, rr * 0.45f, 28);
        sr.circle(0f, 0f, rr, 36);
        sr.line(-rr * 1.35f, 0f, 0f, -rr * 0.5f, 0f, 0f); sr.line(rr * 0.5f, 0f, 0f, rr * 1.35f, 0f, 0f);
        sr.line(0f, -rr * 1.35f, 0f, 0f, -rr * 0.5f, 0f); sr.line(0f, rr * 0.5f, 0f, 0f, rr * 1.35f, 0f);

        // radar esférico: tres círculos máximos, la proa y cada objeto con su "poste" de altura
        float dr = 0.80f;
        float rcx = X(0.66f, dr), rcy = Y(-0.22f, dr), rcz = -dr - 0.06f, R = 0.2f * hh * dr;
        float pulso = 0.5f + 0.5f * (float) Math.sin(t * 2.5f);
        sr.identity(); sr.translate(rcx, rcy, rcz);
        sr.setColor(0.3f, 0.85f, 1f, 0.30f + 0.15f * pulso);
        sr.circle(0f, 0f, R, 40);
        sr.rotate(1f, 0f, 0f, 90f);
        sr.circle(0f, 0f, R, 40);
        sr.identity(); sr.translate(rcx, rcy, rcz);
        sr.rotate(0f, 1f, 0f, 90f);
        sr.circle(0f, 0f, R, 40);
        sr.identity(); sr.translate(rcx, rcy, rcz);
        sr.setColor(1f, 0.4f, 0.3f, 0.9f);
        sr.line(0f, 0f, 0f, 0f, 0f, -R * 1.15f);                                       // proa
        float rng = rdN > 0 ? rdD[rdN - 1] * 1.1f : 1f;
        for (int k = 0; k < rdN; k++) {
            float d = Math.max(rdD[k], 1e-12f);
            float f = (float) Math.sqrt(Math.min(1f, d / rng)) * R / d;
            float x = rdX[k] * f, y = rdY[k] * f, z = rdZ[k] * f;
            float cr = rdC[k * 3], cg = rdC[k * 3 + 1], cb = rdC[k * 3 + 2];
            sr.setColor(cr, cg, cb, 0.35f);
            sr.line(x, 0f, z, x, y, z);
            sr.setColor(cr, cg, cb, 1f);
            float q = R * (k == 0 ? 0.075f : 0.05f);
            sr.box(x - q, y - q, z + q, 2f * q, 2f * q, 2f * q);
        }
        sr.end();

        Gdx.gl.glDepthMask(true);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glLineWidth(1f);

        // posiciones de pantalla para el texto
        proyectar(0f, -0.66f, 0.712f, W, H); cenX = px; cenY = py;
        proyectar(-0.80f, -0.58f, 0.792f, W, H); izqX = px; izqY = py;
        proyectar(0.80f, -0.58f, 0.792f, W, H); derX = px; derY = py;
        proyectar(0.66f, -0.22f, 0.80f, W, H); radX = px; radY = py;
    }

    private static float frac(float x) { return x - (float) Math.floor(x); }
}
