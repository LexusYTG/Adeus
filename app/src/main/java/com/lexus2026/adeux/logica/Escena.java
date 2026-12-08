package com.lexus2026.adeux.logica;

import static com.lexus2026.adeux.logica.Util.*;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Random;

/**
 * Vistas locales de un planeta: costa mirando al continente, playa mirando al mar, bajo el agua y aérea.
 *
 * NADA aquí es inventado: el relieve sale de PlanetV.hgt/crat, el mar de PlanetV.level, el color y la
 * densidad de la vida de las capas (flora, algas, plancton, fauna, esponjas) y de la lista de linajes
 * (PlanetV.esp), la atmósfera de PlanetV.atm/tipo, la luz de PlanetV.starT/light.
 * Se toma un parche de 41x41 celdas del mapa alrededor de una celda de costa real y se dibuja en 3D.
 * Corre en el hilo de render.
 */
public final class Escena {
    public static final int MODO_COSTA = 1, MODO_TIERRA = 2, MODO_SUB = 3, MODO_AEREA = 4;

    static final int R = 20, S = 3, NC = 2 * R + 1, NV = 2 * R * S + 1;
    static final float CS = 2f, DS = CS / S, VS = 8f;
    static final int MAXP = 16000, MAXD = 160000, G = 24;
    static final float[] SH = {0.80f, 1.0f, 0.88f, 0.70f};
    /** Genes de forma neutros (para linajes de los que no se conoce la forma). */
    static final float[] MORF0 = new float[Life.MN];
    static { java.util.Arrays.fill(MORF0, 0.5f); }
    static float mg(float[] m, int i) { return m != null && i < m.length ? m[i] : 0.5f; }

    static final String VERT =
            "attribute vec4 a_position;\n"
          + "attribute vec4 a_color;\n"
          + "attribute vec4 a_anim;\n"
          + "uniform mat4 u_proj;\n"
          + "uniform vec3 u_eye;\n"
          + "uniform float u_wave;\n"
          + "uniform float u_time;\n"
          + "uniform float u_mode;\n"
          + "uniform vec4 u_inst;\n"
          + "uniform vec2 u_dir;\n"
          + "uniform vec4 u_body;\n"
          + "uniform vec4 u_misc;\n"
          + "varying vec4 v_color;\n"
          + "varying float v_dist;\n"
          + "void main() {\n"
          + "  vec4 p = a_position;\n"
          + "  p.w = 1.0;\n"
          + "  if (u_mode > 1.5) {\n"
          + "    vec3 l = p.xyz;\n"
          + "    float ty = a_anim.x;\n"
          + "    if (ty > 0.5 && ty < 1.5) {\n"
          + "      float ph = a_anim.y + u_time * u_misc.y;\n"
          + "      l.x += a_anim.w * a_anim.z * (sin(ph) - sin(a_anim.y));\n"
          + "      l.y += a_anim.w * 0.44 * a_anim.z * (max(0.0, cos(ph)) - max(0.0, cos(a_anim.y)));\n"
          + "    } else {\n"
          + "      float s = clamp(l.x / max(u_body.x, 0.001) + 0.5, 0.0, 1.0);\n"
          + "      float env = u_misc.x > 0.5 ? pow(1.0 - s, 1.3) + 0.12 : (1.0 - s) * (1.0 - s) * 0.8 + 0.05;\n"
          + "      l.z += u_body.y * env * (sin(6.2831855 * s - (u_body.z + u_time * u_body.w)) - sin(6.2831855 * s - u_body.z));\n"
          + "    }\n"
          + "    p.x = u_inst.x + u_dir.x * l.x - u_dir.y * l.z;\n"
          + "    p.y = u_inst.y + l.y;\n"
          + "    p.z = u_inst.z + u_dir.y * l.x + u_dir.x * l.z;\n"
          + "  } else if (u_mode > 0.5) {\n"
          + "    float g = 0.6 * sin(u_time * a_anim.y - (p.x * 0.8 + p.z * 0.6) * 0.35) + 0.4 * sin(u_time * 0.37 + p.x * 0.21);\n"
          + "    float g0 = 0.6 * sin(-(p.x * 0.8 + p.z * 0.6) * 0.35) + 0.4 * sin(p.x * 0.21);\n"
          + "    float d = a_anim.w * a_anim.z * a_anim.z * (g - g0);\n"
          + "    p.x += 0.8 * d;\n"
          + "    p.z += 0.6 * d;\n"
          + "  }\n"
          + "  p.y += u_wave * (sin(p.x * 0.9 + u_time * 1.3) + sin(p.z * 0.7 + u_time * 1.1)) * 0.5;\n"
          + "  v_color = a_color;\n"
          + "  v_dist = length(p.xyz - u_eye);\n"
          + "  gl_Position = u_proj * p;\n"
          + "}\n";

    static final String FRAG =
            "#ifdef GL_ES\n"
          + "precision mediump float;\n"
          + "#endif\n"
          + "varying vec4 v_color;\n"
          + "varying float v_dist;\n"
          + "uniform vec3 u_fog;\n"
          + "uniform float u_fogK;\n"
          + "uniform float u_gain;\n"
          + "void main() {\n"
          + "  vec3 c = v_color.rgb * u_gain;\n"
          + "  float f = clamp(1.0 - exp(-v_dist * u_fogK), 0.0, 1.0);\n"
          + "  gl_FragColor = vec4(mix(c, u_fog, f), v_color.a);\n"
          + "}\n";

    private static final class Ani {
        float bx, bz, ph, spd, rad, depth;
        boolean mar;
        Procedural.Cuerpo cu;
        Mesh mesh;
        int nv;
        float bL, bAmp, bW0, bWf;
    }

    // ------------------------------------------------------------ recursos GL
    private ShaderProgram sh;
    private boolean fallo;
    private String logFallo = "";
    private Mesh terreno, plantas, agua, dinam, vegMesh;
    private int vegN, rn;
    private float[] rbuf = new float[8 * 4096];
    private final Procedural.Ctx recCtx = new Procedural.Ctx() {
        void tri(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float col) {
            push(ax, ay, az, col); push(bx, by, bz, col); push(cx, cy, cz, col);
        }
        float suelo(float x, float z) { return recPlano ? 0f : yAt(x, z); }
    };
    private boolean recPlano;

    private void push(float x, float y, float z, float col) {
        if (rn + 8 > rbuf.length) rbuf = java.util.Arrays.copyOf(rbuf, rbuf.length * 2);
        float w = 0f;
        if (recCtx.tagT == 1f) {
            float den = Math.max(1.0e-4f, recCtx.tagHip - recCtx.tagFoot);
            w = Math.max(0f, Math.min(1f, (recCtx.tagHip - y) / den));
        }
        rbuf[rn++] = x; rbuf[rn++] = y; rbuf[rn++] = z; rbuf[rn++] = col;
        rbuf[rn++] = recCtx.tagT; rbuf[rn++] = recCtx.tagPh; rbuf[rn++] = w; rbuf[rn++] = recCtx.tagAmp;
    }

    private Mesh malla(int nv) {
        return new Mesh(true, nv, 0, VertexAttribute.Position(), VertexAttribute.ColorPacked(), new VertexAttribute(com.badlogic.gdx.graphics.VertexAttributes.Usage.Generic, 4, "a_anim"));
    }

    private void construirCache() {
        rn = 0;
        recPlano = false;
        recCtx.tagT = 0f;
        for (Procedural.Planta v : vegs) {
            int r0 = rn;
            Procedural.planta(recCtx, v, 0f, 1);
            float maxY = v.y + 0.05f;
            for (int i = r0; i < rn; i += 8) if (rbuf[i + 1] > maxY) maxY = rbuf[i + 1];
            float amp = v.tipo == 1 ? 0.30f : v.tipo == 2 ? 0.04f : v.c < 0.2f ? 0.015f : v.c < 0.45f ? 0.10f : 0.16f;
            float den = Math.max(0.05f, maxY - v.y);
            for (int i = r0; i < rn; i += 8) {
                float w = (rbuf[i + 1] - v.y) / den;
                rbuf[i + 4] = 3f; rbuf[i + 5] = 1.3f; rbuf[i + 6] = w < 0f ? 0f : (w > 1f ? 1f : w); rbuf[i + 7] = amp * v.sz;
            }
        }
        if (rn > 0) {
            vegN = rn / 8;
            vegMesh = malla(vegN);
            vegMesh.setVertices(rbuf, 0, rn);
        }
        recPlano = true;
        for (Ani a : anis) {
            rn = 0;
            recCtx.tagT = 0f;
            Procedural.animal(recCtx, a.cu, 0f, 0f, 0f, 1f, 0f, 0f, 1);
            recCtx.tagT = 0f;
            if (rn == 0) continue;
            a.nv = rn / 8;
            a.mesh = malla(a.nv);
            a.mesh.setVertices(rbuf, 0, rn);
            Procedural.Cuerpo c = a.cu;
            float lx = Procedural.lr(0.7f, 1.3f, c.g[Life.M_LARGO]);
            a.bL = c.sz * (a.mar ? 1.15f : 1.25f) * lx;
            a.bAmp = c.sz * (a.mar ? 0.11f : 0.035f) * (0.6f + 0.8f * c.g[Life.M_COLA]);
            a.bW0 = c.ph;
            a.bWf = (a.mar ? 7f : 4f) * c.fr;
        }
        recPlano = false;
    }

    private void dibujarCache(PlanetV p, float t) {
        if (vegMesh != null && vegN > 0) {
            sh.setUniformf("u_mode", 1f);
            vegMesh.render(sh, GL20.GL_TRIANGLES, 0, vegN);
        }
        sh.setUniformf("u_mode", 2f);
        for (int q = 0; q < anis.size(); q++) {
            Ani a = anis.get(q);
            if (a.mesh == null) continue;
            float ang = a.ph + t * a.spd;
            float px, py, pz, fx, fz;
            if (a.mar) {
                px = a.bx + (float) Math.cos(ang) * a.rad; pz = a.bz + (float) Math.sin(ang) * a.rad;
                py = a.depth + 0.15f * (float) Math.sin(t * 0.7f + a.ph);
                if (yAt(px, pz) > py - 0.2f) continue;
                fx = -(float) Math.sin(ang); fz = (float) Math.cos(ang);
            } else {
                px = a.bx + (float) Math.cos(ang) * a.rad; pz = a.bz + (float) Math.sin(ang * 1.3f) * a.rad;
                py = yAt(px, pz);
                if (p.liquido && py < 0.05f) continue;
                float vx = -(float) Math.sin(ang), vz = 1.3f * (float) Math.cos(ang * 1.3f);
                float vl = (float) Math.sqrt(vx * vx + vz * vz);
                fx = vl > 1e-4f ? vx / vl : 1f; fz = vl > 1e-4f ? vz / vl : 0f;
            }
            sh.setUniformf("u_inst", px, py, pz, 0f);
            sh.setUniformf("u_dir", fx, fz);
            sh.setUniformf("u_body", a.bL, a.bAmp, a.bW0, a.bWf);
            sh.setUniformf("u_misc", a.mar ? 1f : 0f, a.cu.walkF, 0f, 0f);
            a.mesh.render(sh, GL20.GL_TRIANGLES, 0, a.nv);
        }
        sh.setUniformf("u_mode", 0f);
    }
    private final float[] vt = new float[NV * NV * 4];
    private short[] ix;
    private final float[] pbuf = new float[MAXP * 4];
    private final float[] dbuf = new float[MAXD * 4];
    private final float[] abuf = new float[G * G * 6 * 4];
    private int pn, dn;

    // ------------------------------------------------------------ parche del mapa
    private final float[] hl = new float[NC * NC];
    private final boolean[] seaP = new boolean[NC * NC];
    private final float[] lFlora = new float[NC * NC], lBent = new float[NC * NC], lPlank = new float[NC * NC],
            lFauna = new float[NC * NC], lSess = new float[NC * NC], lHue = new float[NC * NC];
    private final int[] lLin = new int[NC * NC];                 // linaje dominante de cada celda (id & 0xff)
    private final float[] ys = new float[NV * NV], dh = new float[NV * NV];
    private final ArrayList<Ani> anis = new ArrayList<>();
    private final ArrayList<Procedural.Planta> vegs = new ArrayList<>();      // plantas, algas y esponjas (se generan cada cuadro)
    private float camX, camY, camZ;
    private final Procedural.Ctx ctx = new Procedural.Ctx() {
        void tri(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float col) {
            dtri(ax, ay, az, bx, by, bz, cx, cy, cz, col);
        }
        float suelo(float x, float z) { return yAt(x, z); }
    };

    // ------------------------------------------------------------ estado
    private int pid = -1, modo = -1;
    private long semilla = 1L;
    private boolean sitioNuevo = true;
    private float tBuild = -99f;
    private boolean hayCosta;
    private int cx, cy;
    private float dirX = 1f, dirZ = 0f, angTierra;
    private float yaw, pitch, yawAer, pitchAer = 0.85f, dist = 70f;
    private float ex, ey, ez;
    private boolean explorador, liquidoAct;
    private int avatar = 1;                 // 0 = primera persona, 1 = explorador (humano), 2 = sonda
    private float cam3 = 4.5f, caminaT, rumbo;
    private final float[] bv = new float[24];
    private float floraC, algaC, spongeHue;
    private float aguaR = 0.14f, aguaG = 0.38f, aguaB = 0.62f;
    private boolean hielo;
    private float vw, vh, vu;

    /** Texto que acompaña a la lupa (se rellena al dibujarla). */
    public String lupaTxt = "";

    // ------------------------------------------------------------ utilidades
    static float ss(float a, float b, float x) { float t = cl((x - a) / (b - a)); return t * t * (3f - 2f * t); }
    static float cb(float r, float g, float b, float a) { return Color.toFloatBits(cl(r), cl(g), cl(b), cl(a)); }


    float hs(int a, int b, int c) { return Terreno.hash3(a, b, c, (int) (semilla & 0x7fffffffL)); }

    // ------------------------------------------------------------ API pública
    /** Olvida el sitio: la próxima vez que se entre se elige otra costa al azar. */
    public void reset() {
        pid = -1; modo = -1; sitioNuevo = true; semilla = System.nanoTime();
    }

    public void nuevoSitio() {
        semilla = semilla * 6364136223846793005L + 1442695040888963407L;
        sitioNuevo = true;
    }

    public void arrastrar(float dx, float dy) {
        if (modo == MODO_AEREA) {
            yawAer -= dx * 0.006f;
            pitchAer = Math.max(0.3f, Math.min(1.5f, pitchAer + dy * 0.006f));
        } else {
            yaw -= dx * 0.005f;
            pitch = Math.max(-1.2f, Math.min(1.2f, pitch - dy * 0.005f));
        }
    }

    public void zoom(float f) {
        if (modo == MODO_AEREA) dist = Math.max(30f, Math.min(130f, dist * f));
        else if (explorador && avatar != 0) cam3 = Math.max(2f, Math.min(12f, cam3 * f));
    }

    // ---- explorador: un cuerpo (humano o sonda) que camina por la superficie del mundo que estás viendo
    public boolean explorando() { return explorador; }
    public void explorar(boolean on) { explorador = on; if (on) { if (avatar == 0) avatar = 1; rumbo = yaw; } }
    public void cambiarAvatar() { avatar = (avatar + 1) % 3; }
    public String avatarNombre() { return avatar == 0 ? "1ª persona" : avatar == 1 ? "Explorador" : "Sonda"; }

    /** Mueve al explorador: adelante y lado en -1..1 (relativos a hacia dónde mira). Solo sobre tierra firme y dentro del paisaje cargado. */
    public void caminar(float adelante, float lado, float dt) {
        if (!explorador || (modo != MODO_TIERRA && modo != MODO_COSTA)) return;
        float mag = (float) Math.sqrt(adelante * adelante + lado * lado);
        if (mag > 0.08f) {
            if (mag > 1f) { adelante /= mag; lado /= mag; }
            float vel = avatar == 2 ? 5f : 3f;
            float fx = (float) Math.cos(yaw), fz = (float) Math.sin(yaw);
            float mx = fx * adelante - fz * lado, mz = fz * adelante + fx * lado;
            float nx = Math.max(-36f, Math.min(36f, ex + mx * vel * dt)), nz = Math.max(-36f, Math.min(36f, ez + mz * vel * dt));
            if (!(liquidoAct && yAt(nx, nz) < -0.25f)) {      // no se mete al mar
                ex = nx; ez = nz;
                rumbo = (float) Math.atan2(mz, mx);
                caminaT += vel * dt;
            }
        }
        ey += ((yAt(ex, ez) + 1.7f) - ey) * Math.min(1f, dt * 10f);
    }

    private void caja(float ox, float oy, float oz, float c, float s, float x0, float y0, float z0, float x1, float y1, float z1,
                      float r, float g, float b) {
        for (int i = 0; i < 8; i++) {
            float lx = (i & 1) == 0 ? x0 : x1, ly = (i & 2) == 0 ? y0 : y1, lz = (i & 4) == 0 ? z0 : z1;
            bv[i * 3] = ox + lx * c - lz * s; bv[i * 3 + 1] = oy + ly; bv[i * 3 + 2] = oz + lx * s + lz * c;
        }
        final int[][] f = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
        final float[] sh = {0.55f, 0.75f, 0.65f, 1f, 0.8f, 0.8f};
        for (int k = 0; k < 6; k++) {
            float col = cb(r * sh[k], g * sh[k], b * sh[k], 1f);
            int a = f[k][0] * 3, bb = f[k][1] * 3, cc2 = f[k][2] * 3, d = f[k][3] * 3;
            dtri(bv[a], bv[a + 1], bv[a + 2], bv[bb], bv[bb + 1], bv[bb + 2], bv[cc2], bv[cc2 + 1], bv[cc2 + 2], col);
            dtri(bv[a], bv[a + 1], bv[a + 2], bv[cc2], bv[cc2 + 1], bv[cc2 + 2], bv[d], bv[d + 1], bv[d + 2], col);
        }
    }

    private void dibujarAvatar() {
        float gy = yAt(ex, ez), c = (float) Math.cos(rumbo), s = (float) Math.sin(rumbo);
        float sw = (float) Math.sin(caminaT * 3f) * 0.25f;
        if (avatar == 1) {                                                // explorador con traje y mochila
            caja(ex, gy, ez, c, s, -0.09f + sw, 0f, 0.04f, 0.11f + sw, 0.75f, 0.2f, 0.25f, 0.28f, 0.4f);
            caja(ex, gy, ez, c, s, -0.09f - sw, 0f, -0.2f, 0.11f - sw, 0.75f, -0.04f, 0.25f, 0.28f, 0.4f);
            caja(ex, gy, ez, c, s, -0.14f, 0.75f, -0.24f, 0.14f, 1.4f, 0.24f, 0.9f, 0.45f, 0.12f);
            caja(ex, gy, ez, c, s, -0.07f - sw, 0.8f, 0.24f, 0.07f - sw, 1.32f, 0.34f, 0.85f, 0.4f, 0.12f);
            caja(ex, gy, ez, c, s, -0.07f + sw, 0.8f, -0.34f, 0.07f + sw, 1.32f, -0.24f, 0.85f, 0.4f, 0.12f);
            caja(ex, gy, ez, c, s, -0.32f, 0.85f, -0.2f, -0.14f, 1.3f, 0.2f, 0.5f, 0.52f, 0.56f);
            caja(ex, gy, ez, c, s, -0.13f, 1.42f, -0.13f, 0.13f, 1.72f, 0.13f, 0.92f, 0.78f, 0.62f);
            caja(ex, gy, ez, c, s, 0.1f, 1.5f, -0.11f, 0.15f, 1.64f, 0.11f, 0.2f, 0.45f, 0.6f);
        } else if (avatar == 2) {                                         // sonda con ruedas, mástil y panel solar
            float ro = sw * 4f;
            for (int i = 0; i < 4; i++) {
                float wx = i < 2 ? 0.38f : -0.38f, wz = (i & 1) == 0 ? 0.4f : -0.5f;
                caja(ex, gy, ez, c, s, wx - 0.14f, 0f, wz, wx + 0.14f, 0.3f + 0.02f * ro, wz + 0.1f, 0.12f, 0.12f, 0.14f);
            }
            caja(ex, gy, ez, c, s, -0.5f, 0.3f, -0.36f, 0.5f, 0.68f, 0.36f, 0.78f, 0.78f, 0.82f);
            caja(ex, gy, ez, c, s, -0.46f, 0.68f, -0.3f, 0.3f, 0.73f, 0.3f, 0.15f, 0.25f, 0.65f);
            caja(ex, gy, ez, c, s, 0.18f, 0.68f, -0.03f, 0.24f, 1.3f, 0.03f, 0.6f, 0.6f, 0.65f);
            caja(ex, gy, ez, c, s, 0.14f, 1.3f, -0.14f, 0.32f, 1.46f, 0.14f, 0.95f, 0.85f, 0.35f);
        }
    }


    public void dispose() {
        if (sh != null) sh.dispose();
        if (terreno != null) terreno.dispose();
        if (plantas != null) plantas.dispose();
        if (agua != null) agua.dispose();
        if (dinam != null) dinam.dispose();
        if (vegMesh != null) vegMesh.dispose();
        for (Ani a0 : anis) if (a0.mesh != null) a0.mesh.dispose();
        sh = null; terreno = plantas = agua = dinam = null;
    }

    /** null = se puede dibujar; si no, el motivo real por el que esta vista no existe en este mundo. */
    public String estado(PlanetV p, int m) {
        if (fallo) return "No se pudo compilar el shader de las vistas locales: " + logFallo;
        if (p.gaseoso) return "Mundo gaseoso: no tiene superficie donde pararse.";
        if (p.hgt == null || p.crat == null) return "El relieve de este mundo aún no está disponible.";
        asegurarSitio(p);
        if (m == MODO_AEREA) return null;
        if (!p.liquido) {
            // mundo seco (sin atmósfera, sin agua, de lava, helado...): se puede pisar su superficie; solo falta el mar para sumergirse
            if (m == MODO_SUB) return String.format(Locale.US, "Este mundo no tiene mar líquido (agua: %d%%). No hay donde sumergirse.", (int) (p.water * 100));
            return null;
        }
        if (!hayCosta) return "Este mundo no tiene costas: o todo es mar o todo es tierra.";
        if (m == MODO_SUB && p.T < 262f) return "El mar está congelado: no hay agua líquida para sumergirse.";
        return null;
    }

    public String[] info(PlanetV p, float t) {
        float f = fraccionDia(p, t);
        float hh = f * p.dayH;
        int h = (int) hh, mi = (int) ((hh - h) * 60f);
        float elev = elevSol(f);
        String fase = elev > 0.6f ? "mediodía" : elev > 0.1f ? "día" : elev > -0.1f ? "crepúsculo" : "noche";
        String cielo;
        if (p.atm < 0.08f || p.tipo == Universo.TIPO_SIN_ATM) cielo = "negro (sin atmósfera)";
        else if (p.tipo == Universo.TIPO_VENUS) cielo = "ocre denso";
        else if (p.tipo == Universo.TIPO_LAVA) cielo = "rojizo";
        else if (p.tipo == Universo.TIPO_HELADO) cielo = "azul pálido";
        else cielo = "azul";
        return new String[]{
                String.format(Locale.US, "Hora local %02d:%02d (%s)  ·  día de %.0f h", h, mi, fase, p.dayH),
                String.format(Locale.US, "Atmósfera: %s (%.2f)  ·  cielo %s", Adeus.atmTxt(p.atm, p.gaseoso, p.tipo), p.atm, cielo),
                String.format(Locale.US, "Estrella %d K  ·  luz %d%%  ·  O₂ %d%%", (int) p.starT, (int) (p.light * 100), (int) (p.o2 * 100)),
                "Vida: " + p.vidaTxt + "  ·  linajes: " + p.esp.length
        };
    }

    // ------------------------------------------------------------ tiempo y luz
    float fraccionDia(PlanetV p, float t) {
        float ph = (p.seed * 0.37f) % 1f;
        float f = (t / 180f + ph) % 1f;
        return f < 0f ? f + 1f : f;
    }

    /** Elevación del sol (-1..1): 1 al mediodía, 0 al amanecer/atardecer. */
    float elevSol(float f) { return (float) Math.sin((f - 0.25f) * 6.2831855f); }

    // ------------------------------------------------------------ sitio
    private void asegurarSitio(PlanetV p) {
        if (p.id == pid && !sitioNuevo) return;
        pid = p.id; sitioNuevo = false; modo = -1;
        elegirSitio(p);
    }

    private void elegirSitio(PlanetV p) {
        final int W = Terreno.W, H = Terreno.H;
        float[] h = p.hgt;
        Random r = new Random(semilla * 7919L + p.id);
        hayCosta = false;
        cx = 0; cy = H / 2; dirX = 1f; dirZ = 0f;
        if (p.liquido) {
            int[] cand = new int[Terreno.N];
            int nc = 0;
            for (int y = R + 2; y < H - R - 2; y++) for (int x = 0; x < W; x++) {
                int i = x + y * W;
                if (h[i] >= p.level) continue;
                int xl = (x + W - 1) % W, xr = (x + 1) % W;
                if (h[xl + y * W] >= p.level || h[xr + y * W] >= p.level || h[x + (y - 1) * W] >= p.level || h[x + (y + 1) * W] >= p.level)
                    cand[nc++] = i;
            }
            if (nc > 0) {
                int pick = cand[r.nextInt(nc)];
                // preferimos una costa de continente de verdad (ni islote ni lago): 25%..70% de tierra alrededor
                for (int tries = 0; tries < 80; tries++) {
                    int c = cand[r.nextInt(nc)];
                    float fr = fraccionTierra(p, c % W, c / W, 7);
                    if (fr > 0.25f && fr < 0.7f) { pick = c; break; }
                }
                cx = pick % W; cy = pick / W;
                hayCosta = true;
                float sx = 0f, sz = 0f;
                for (int dy = -7; dy <= 7; dy++) for (int dx = -7; dx <= 7; dx++) {
                    int yy = cy + dy; if (yy < 0 || yy >= H) continue;
                    int xx = ((cx + dx) % W + W) % W;
                    if (h[xx + yy * W] >= p.level) { sx += dx; sz += dy; }
                }
                float n = (float) Math.sqrt(sx * sx + sz * sz);
                if (n > 1e-3f) { dirX = sx / n; dirZ = sz / n; }
            }
        }
        if (!hayCosta) {
            cx = r.nextInt(W); cy = R + 2 + r.nextInt(H - 2 * R - 4);
        }
        angTierra = (float) Math.atan2(dirZ, dirX);
    }

    private float fraccionTierra(PlanetV p, int x0, int y0, int rad) {
        final int W = Terreno.W, H = Terreno.H;
        int tot = 0, tierra = 0;
        for (int dy = -rad; dy <= rad; dy++) for (int dx = -rad; dx <= rad; dx++) {
            int yy = y0 + dy; if (yy < 0 || yy >= H) continue;
            int xx = ((x0 + dx) % W + W) % W;
            tot++;
            if (p.hgt[xx + yy * W] >= p.level) tierra++;
        }
        return tot == 0 ? 0f : tierra / (float) tot;
    }

    private void preparar(PlanetV p, int m, float t) {
        asegurarSitio(p);
        liquidoAct = p.liquido;
        boolean cambio = m != modo;
        if (cambio || t - tBuild > 4f) {
            modo = m;
            reconstruir(p);
            tBuild = t;
            if (cambio) orientar();
        }
    }

    // ------------------------------------------------------------ construcción del paisaje
    float alturaMundo(float d) {
        float ad = Math.abs(d);
        float k = 0.30f + 0.70f * ss(0f, 0.07f, ad);
        float y = d * k * VS;
        return d < 0f ? y * 1.5f : y;
    }

    float yAt(float x, float z) {
        float a = x / DS + (NV - 1) * 0.5f, b = z / DS + (NV - 1) * 0.5f;
        a = Math.max(0f, Math.min(NV - 1.001f, a)); b = Math.max(0f, Math.min(NV - 1.001f, b));
        int i = (int) a, j = (int) b;
        float fa = a - i, fb = b - j;
        float y00 = ys[i + j * NV], y10 = ys[i + 1 + j * NV], y01 = ys[i + (j + 1) * NV], y11 = ys[i + 1 + (j + 1) * NV];
        return (y00 * (1f - fa) + y10 * fa) * (1f - fb) + (y01 * (1f - fa) + y11 * fa) * fb;
    }

    private void reconstruir(PlanetV p) {
        final int W = Terreno.W, H = Terreno.H;
        float ref = p.liquido ? p.level : 0.3f;
        float eros = cl(1f - (0.9f * Math.min(1f, p.atm) + (p.liquido ? 0.5f * p.water : 0f)));
        hielo = p.liquido && p.T < 262f;
        boolean vida = p.plank != null;
        float pkSum = 0f, pkN = 0f, pkMax = 0f, pkHue = 0.33f;
        for (int j = 0; j < NC; j++) {
            int my = Math.max(0, Math.min(H - 1, cy - R + j));
            for (int i = 0; i < NC; i++) {
                int mx = ((cx - R + i) % W + W) % W;
                int mi = mx + my * W;
                int k = i + j * NC;
                float h0 = p.hgt[mi];
                boolean mar = p.liquido && h0 < p.level;
                float he = h0 + p.crat[mi] * eros;
                if (p.liquido) hl[k] = mar ? Math.min(he, ref - 0.004f) : Math.max(he, ref + 0.004f);
                else hl[k] = he;
                seaP[k] = mar;
                if (vida) {
                    lFlora[k] = (p.flora[mi] & 0xff) / 255f;
                    lBent[k] = (p.bent[mi] & 0xff) / 255f;
                    lPlank[k] = (p.plank[mi] & 0xff) / 255f;
                    lFauna[k] = (p.fauna[mi] & 0xff) / 255f;
                    lSess[k] = p.sess != null ? (p.sess[mi] & 0xff) / 255f : 0f;
                    lHue[k] = (p.hue[mi] & 0xff) / 255f;
                    lLin[k] = p.lin != null ? p.lin[mi] & 0xff : 0;
                    if (mar) {
                        pkSum += lPlank[k]; pkN += 1f;
                        if (lPlank[k] > pkMax) { pkMax = lPlank[k]; pkHue = lHue[k]; }
                    }
                } else {
                    lFlora[k] = 0f; lBent[k] = 0f; lPlank[k] = 0f; lFauna[k] = 0f; lSess[k] = 0f; lHue[k] = 0f; lLin[k] = 0;
                }
            }
        }
        // rasgos de los linajes (reales): complejidad de la flora y de las algas, color de las esponjas
        floraC = 0f; algaC = 0f; spongeHue = 0.08f;
        for (PlanetV.Esp e : p.esp) {
            if (e.planta && e.anclada && e.bioTierra > 0f) floraC = Math.max(floraC, e.c);
            if (e.planta && e.anclada && e.bioMar > 0f) algaC = Math.max(algaC, e.c);
            if (e.hetero && e.anclada && e.bioMar > 0f && e.c >= 0.15f) spongeHue = e.hue;
        }
        // color del agua: el del mapa, teñido por el plancton real de la zona
        float pk = pkN > 0f ? pkSum / pkN : 0f;
        float a = Math.min(0.7f, pk * 1.0f);
        float[] pig = hsv(pkHue, 0.7f, 0.6f);
        aguaR = lerp(0.14f, pig[0], a); aguaG = lerp(0.38f, pig[1], a); aguaB = lerp(0.62f, pig[2], a);
        if (hielo) { aguaR = 0.82f; aguaG = 0.90f; aguaB = 0.96f; }

        // alturas del mundo por vértice
        for (int b = 0; b < NV; b++) {
            float v = b / (float) S;
            int j0 = Math.min((int) v, NC - 2);
            float fv = v - j0;
            for (int aa = 0; aa < NV; aa++) {
                float u = aa / (float) S;
                int i0 = Math.min((int) u, NC - 2);
                float fu = u - i0;
                float h00 = hl[i0 + j0 * NC], h10 = hl[i0 + 1 + j0 * NC], h01 = hl[i0 + (j0 + 1) * NC], h11 = hl[i0 + 1 + (j0 + 1) * NC];
                float hv = (h00 * (1f - fu) + h10 * fu) * (1f - fv) + (h01 * (1f - fu) + h11 * fu) * fv;
                dh[aa + b * NV] = hv - ref;
                ys[aa + b * NV] = alturaMundo(hv - ref);
            }
        }

        // malla del terreno
        float[] o = new float[3];
        for (int b = 0; b < NV; b++) for (int aa = 0; aa < NV; aa++) {
            int k = aa + b * NV;
            colorear(p, aa, b, o);
            int ed = Math.min(Math.min(aa, b), Math.min(NV - 1 - aa, NV - 1 - b));
            float al = ss(0f, 10f, ed);
            int q = k * 4;
            vt[q] = aa * DS - R * CS; vt[q + 1] = ys[k]; vt[q + 2] = b * DS - R * CS;
            vt[q + 3] = cb(o[0], o[1], o[2], al);
        }
        if (ix == null) {
            ix = new short[(NV - 1) * (NV - 1) * 6];
            int n = 0;
            for (int b = 0; b < NV - 1; b++) for (int aa = 0; aa < NV - 1; aa++) {
                int i00 = aa + b * NV, i10 = i00 + 1, i01 = i00 + NV, i11 = i01 + 1;
                ix[n++] = (short) i00; ix[n++] = (short) i10; ix[n++] = (short) i11;
                ix[n++] = (short) i00; ix[n++] = (short) i11; ix[n++] = (short) i01;
            }
        }
        if (terreno == null) {
            terreno = new Mesh(true, NV * NV, ix.length, VertexAttribute.Position(), VertexAttribute.ColorPacked());
            terreno.setIndices(ix);
        }
        terreno.setVertices(vt);

        construirObjetos(p);
        construirAgua();
    }

    /** Color de un vértice del terreno a partir del mapa (misma paleta que el mapa planetario). */
    private void colorear(PlanetV p, int a, int b, float[] o) {
        int k = a + b * NV;
        float yy = ys[k];
        float u = a / (float) S, v = b / (float) S;
        int ci = Math.min(NC - 1, Math.round(u)), cj = Math.min(NC - 1, Math.round(v));
        int ck = ci + cj * NC;
        float wx = a * DS - R * CS, wz = b * DS - R * CS;
        boolean liq = p.liquido;
        boolean sinAtm = p.tipo == Universo.TIPO_SIN_ATM;
        boolean bajo = liq && yy < 0f;
        int my = Math.max(0, Math.min(Terreno.H - 1, cy - R + cj));
        float dtl = Terreno.dTlat(my, p.atm);
        float d = dh[k];
        float alt = bajo ? 0f : Math.max(0f, d);
        float Tc = p.T + (bajo ? 0.5f : 1f) * dtl - 45f * alt;
        float tex = Terreno.noise3(wx * 0.4f + 20f, 3f, wz * 0.4f + 20f, p.seed + 21f);

        // normal y pendiente
        int al = Math.max(0, a - 1), ar = Math.min(NV - 1, a + 1), bd = Math.max(0, b - 1), bu = Math.min(NV - 1, b + 1);
        float nx = (ys[al + b * NV] - ys[ar + b * NV]) / ((ar - al) * DS);
        float nz = (ys[a + bd * NV] - ys[a + bu * NV]) / ((bu - bd) * DS);
        float inv = 1f / (float) Math.sqrt(nx * nx + 1f + nz * nz);
        float ndl = (-0.4f * nx * inv + 0.8f * inv + -0.45f * nz * inv);
        float shade = 0.62f + 0.5f * Math.max(0f, ndl);
        float slope = (float) Math.sqrt(nx * nx + nz * nz);

        float r, g, bl;
        if (bajo) {
            float dp = Math.min(1f, -d * 5f);
            r = lerp(0.74f, 0.20f, dp) + 0.06f * (tex - 0.5f);
            g = lerp(0.68f, 0.24f, dp) + 0.05f * (tex - 0.5f);
            bl = lerp(0.50f, 0.26f, dp) + 0.04f * (tex - 0.5f);
            float ab = Math.min(0.85f, lBent[ck] * 1.2f);
            if (ab > 0.01f) {
                float[] pig = hsv(lHue[ck], 0.7f, 0.6f);
                r = lerp(r, pig[0] * 0.9f, ab); g = lerp(g, pig[1] * 0.9f, ab); bl = lerp(bl, pig[2] * 0.9f, ab);
            }
            shade = 0.75f + 0.25f * shade;
        } else {
            float e = cl(d * 2.2f + 0.15f);
            if (sinAtm) {
                float gg = 0.26f + 0.30f * e + 0.06f * tex;
                r = gg * 1.03f; g = gg; bl = gg * 0.94f;
            } else {
                float wl = cl(p.water * 1.1f + p.atm * 0.15f);
                r = lerp(0.68f, 0.43f, wl) + 0.1f * (e - 0.5f) + 0.05f * (tex - 0.5f);
                g = lerp(0.56f, 0.37f, wl) + 0.08f * (e - 0.5f) + 0.04f * (tex - 0.5f);
                bl = lerp(0.36f, 0.27f, wl) + 0.05f * (e - 0.5f);
            }
            if (liq && Tc >= 262f && Tc <= 650f) {
                float bch = 1f - ss(0.008f, 0.05f, d);
                if (bch > 0f) { r = lerp(r, 0.86f, bch * 0.92f); g = lerp(g, 0.79f, bch * 0.92f); bl = lerp(bl, 0.56f, bch * 0.92f); }
            }
            float rock = ss(0.9f, 2.0f, slope) * 0.6f;
            if (rock > 0f) { r = lerp(r, 0.47f, rock); g = lerp(g, 0.45f, rock); bl = lerp(bl, 0.43f, rock); }
            if (Tc > 650f) {
                float glow = 1f - e;
                r = 0.20f + 0.8f * glow * (0.6f + 0.4f * tex); g = 0.10f + 0.3f * glow * tex; bl = 0.08f;
                shade = 1f;
            } else if (!sinAtm && Tc < 262f && (p.water > 0.1f || liq)) {
                r = lerp(r, 0.88f, 0.85f); g = lerp(g, 0.92f, 0.85f); bl = lerp(bl, 0.96f, 0.85f);
            }
            float fl = lFlora[ck] * (0.75f + 0.5f * tex);
            float aF = Math.min(0.9f, fl * 1.2f);
            if (aF > 0.005f && Tc >= 262f && Tc <= 650f && (d > 0.02f || !liq)) {
                float[] pig = hsv(lHue[ck], 0.7f, 0.6f);
                float kk = 0.55f + 0.45f * (1f - Math.min(1f, fl));
                r = lerp(r, pig[0] * kk, aF); g = lerp(g, pig[1] * kk, aF); bl = lerp(bl, pig[2] * kk, aF);
            }
        }
        o[0] = r * shade; o[1] = g * shade; o[2] = bl * shade;
    }

    // ------------------------------------------------------------ objetos: plantas, algas, esponjas, piedras, animales
    private void pv(float x, float y, float z, float c) {
        int k = pn * 4;
        pbuf[k] = x; pbuf[k + 1] = y; pbuf[k + 2] = z; pbuf[k + 3] = c;
        pn++;
    }

    private void pir(float x, float y, float z, float rx, float h, float r, float g, float b) {
        if (pn + 12 > MAXP) return;
        for (int k = 0; k < 4; k++) {
            int m = (k + 1) & 3;
            float c = cb(r * SH[k], g * SH[k], b * SH[k], 1f);
            pv(x + (k == 1 || k == 2 ? rx : -rx), y, z + (k >= 2 ? rx : -rx), c);
            pv(x + (m == 1 || m == 2 ? rx : -rx), y, z + (m >= 2 ? rx : -rx), c);
            pv(x, y + h, z, c);
        }
    }

    private void dv(float x, float y, float z, float c) {
        int k = dn * 4;
        dbuf[k] = x; dbuf[k + 1] = y; dbuf[k + 2] = z; dbuf[k + 3] = c;
        dn++;
    }

    private void dtri(float ax, float ay, float az, float bx, float by, float bz, float cx_, float cy_, float cz, float c) {
        if (dn + 3 > MAXD) return;
        dv(ax, ay, az, c); dv(bx, by, bz, c); dv(cx_, cy_, cz, c);
    }

    private void dpir(float x, float y, float z, float rx, float h, float r, float g, float b) {
        if (dn + 12 > MAXD) return;
        for (int k = 0; k < 4; k++) {
            int m = (k + 1) & 3;
            float c = cb(r * SH[k], g * SH[k], b * SH[k], 1f);
            dv(x + (k == 1 || k == 2 ? rx : -rx), y, z + (k >= 2 ? rx : -rx), c);
            dv(x + (m == 1 || m == 2 ? rx : -rx), y, z + (m >= 2 ? rx : -rx), c);
            dv(x, y + h, z, c);
        }
    }

    /** Octaedro alargado orientado hacia (fx, fz): cuerpo de animal o de pez. */
    private void octa(float x, float y, float z, float fx, float fz, float L, float Hh, float Wd,
                      float r, float g, float b, float r2, float g2, float b2) {
        if (dn + 24 > MAXD) return;
        float rx = -fz, rz = fx;
        float nx = x + fx * L * 0.5f, nz = z + fz * L * 0.5f;
        float tx = x - fx * L * 0.5f, tz = z - fz * L * 0.5f;
        float lx = x + rx * Wd * 0.5f, lz = z + rz * Wd * 0.5f;
        float qx = x - rx * Wd * 0.5f, qz = z - rz * Wd * 0.5f;
        float ty = y + Hh * 0.5f, by = y - Hh * 0.5f;
        float c1 = cb(r, g, b, 1f), c2 = cb(r * 0.85f, g * 0.85f, b * 0.85f, 1f);
        float c3 = cb(r2, g2, b2, 1f), c4 = cb(r2 * 0.85f, g2 * 0.85f, b2 * 0.85f, 1f);
        dtri(nx, y, nz, x, ty, z, lx, y, lz, c1);
        dtri(nx, y, nz, qx, y, qz, x, ty, z, c2);
        dtri(tx, y, tz, lx, y, lz, x, ty, z, c2);
        dtri(tx, y, tz, x, ty, z, qx, y, qz, c1);
        dtri(nx, y, nz, lx, y, lz, x, by, z, c3);
        dtri(nx, y, nz, x, by, z, qx, y, qz, c4);
        dtri(tx, y, tz, x, by, z, lx, y, lz, c4);
        dtri(tx, y, tz, qx, y, qz, x, by, z, c3);
    }

    private PlanetV.Esp elegir(ArrayList<PlanetV.Esp> lista, boolean mar, float h) {
        float tot = 0f;
        for (PlanetV.Esp e : lista) tot += mar ? e.bioMar : e.bioTierra;
        if (tot <= 0f) return null;
        float x = h * tot, acc = 0f;
        for (PlanetV.Esp e : lista) {
            acc += mar ? e.bioMar : e.bioTierra;
            if (x <= acc) return e;
        }
        return lista.get(lista.size() - 1);
    }

    private void construirObjetos(PlanetV p) {
        pn = 0;
        for (Ani a0 : anis) if (a0.mesh != null) a0.mesh.dispose();
        if (vegMesh != null) { vegMesh.dispose(); vegMesh = null; vegN = 0; }
        anis.clear();
        vegs.clear();
        ArrayList<PlanetV.Esp> fMar = new ArrayList<>(), fTierra = new ArrayList<>();
        ArrayList<PlanetV.Esp> fEsp = new ArrayList<>();
        for (PlanetV.Esp e : p.esp) {
            if (e.hetero && e.anclada && e.bioMar > 0f && e.c >= 0.15f) fEsp.add(e);
            if (!e.hetero || e.c < 0.3f) continue;
            if (e.bioMar > 0f) fMar.add(e);
            if (e.bioTierra > 0f) fTierra.add(e);
        }
        float[] sp = hsv(spongeHue, 0.55f, 0.85f);
        int nRoca = 0, nAnim = 0, nFlora = 0, nAlga = 0, nEsp = 0;
        for (int j = 1; j < NC - 1; j++) for (int i = 1; i < NC - 1; i++) {
            int k = i + j * NC;
            float x = (i - R) * CS, z = (j - R) * CS;
            boolean mar = seaP[k];
            if (!mar) {
                float fl = lFlora[k];
                if (fl > 0.12f && nFlora < 320) {
                    float[] pig = hsv(lHue[k], 0.7f, 0.6f);
                    PlanetV.Esp pl = porLin(p, lLin[k], true);
                    int cnt = (int) (fl * 3.5f + hs(i, j, 1));
                    for (int q = 0; q < cnt && nFlora < 320; q++) {
                        float px = x + (hs(i, j, 10 + q) - 0.5f) * CS, pz = z + (hs(i, j, 20 + q) - 0.5f) * CS;
                        float py = yAt(px, pz);
                        if (p.liquido && py < 0.15f) continue;
                        float kk = 0.7f + 0.5f * hs(i, j, 30 + q);
                        vegs.add(nuevaPlanta(0, pl, floraC, pig, 0.7f, 0.6f, px, py, pz, kk, hs(i, j, 40 + q), hs(i, j, 41 + q), q + 17 * (i + NC * j)));
                        nFlora++;
                    }
                }
                float fa = lFauna[k];
                if (fa > 0.06f && nAnim < 60) {
                    PlanetV.Esp e = elegir(fTierra, false, hs(i, j, 50));
                    if (e != null) anis.add(animal(e, x, z, false, hs(i, j, 51), hs(i, j, 52), hs(i, j, 53)));
                    nAnim++;
                }
            } else {
                float bt = lBent[k];
                if (bt > 0.06f && nAlga < 420) {
                    float[] pig = hsv(lHue[k], 0.7f, 0.6f);
                    PlanetV.Esp pa = porLin(p, lLin[k], false);
                    int cnt = 1 + (int) (bt * 4f);
                    for (int q = 0; q < cnt && nAlga < 420; q++) {
                        float px = x + (hs(i, j, 60 + q) - 0.5f) * CS, pz = z + (hs(i, j, 70 + q) - 0.5f) * CS;
                        float py = yAt(px, pz);
                        if (py > -0.15f) continue;
                        float kk = 0.8f + 0.5f * hs(i, j, 80 + q);
                        vegs.add(nuevaPlanta(1, pa, algaC, pig, 0.7f, 0.6f, px, py, pz, kk, hs(i, j, 90 + q), hs(i, j, 91 + q), q + 17 * (i + NC * j)));
                        nAlga++;
                    }
                }
                float ssf = lSess[k];
                if (ssf > 0.06f && nEsp < 140) {
                    int cnt = 1 + (int) (ssf * 3f);
                    for (int q = 0; q < cnt && nEsp < 140; q++) {
                        float px = x + (hs(i, j, 100 + q) - 0.5f) * CS, pz = z + (hs(i, j, 110 + q) - 0.5f) * CS;
                        float py = yAt(px, pz);
                        if (py > -0.15f) continue;
                        float kk = 0.8f + 0.4f * hs(i, j, 120 + q);
                        vegs.add(nuevaPlanta(2, elegir(fEsp, true, hs(i, j, 125 + q)), 0.3f, sp, 0.55f, 0.85f, px, py, pz, kk, hs(i, j, 130 + q), hs(i, j, 140 + q), q + 17 * (i + NC * j)));
                        nEsp++;
                    }
                }
                float fa = lFauna[k];
                if (fa > 0.05f && nAnim < 140) {
                    PlanetV.Esp e = elegir(fMar, true, hs(i, j, 150));
                    if (e != null) anis.add(animal(e, x, z, true, hs(i, j, 151), hs(i, j, 152), hs(i, j, 153)));
                    nAnim++;
                }
            }
            // piedras: en pendientes fuertes y esparcidas por el fondo y la orilla
            float sl = (float) Math.hypot(yAt(x + CS * 0.5f, z) - yAt(x - CS * 0.5f, z), yAt(x, z + CS * 0.5f) - yAt(x, z - CS * 0.5f)) / CS;
            float chance = 0.05f + 0.5f * ss(0.4f, 1.0f, sl);
            if (nRoca < 150 && hs(i, j, 160) < chance) {
                float px = x + (hs(i, j, 161) - 0.5f) * CS, pz = z + (hs(i, j, 162) - 0.5f) * CS;
                float py = yAt(px, pz);
                float kk = 0.7f + 0.5f * hs(i, j, 163);
                pir(px, py - 0.03f, pz, 0.22f + 0.30f * hs(i, j, 164), 0.18f + 0.30f * hs(i, j, 165), 0.46f * kk, 0.44f * kk, 0.42f * kk);
                nRoca++;
            }
        }
        if (plantas == null) plantas = new Mesh(true, MAXP, 0, VertexAttribute.Position(), VertexAttribute.ColorPacked());
        plantas.setVertices(pbuf, 0, pn * 4);
        construirCache();
    }

    /** Linaje de planta dominante en una celda (por el byte de linaje de la capa), o null si no se encuentra. */
    private PlanetV.Esp porLin(PlanetV p, int lin, boolean tierra) {
        for (PlanetV.Esp e : p.esp) {
            if (!e.planta || (e.id & 0xff) != lin) continue;
            if ((tierra ? e.bioTierra : e.bioMar) > 0f) return e;
        }
        return null;
    }

    /** Una planta, alga o esponja individual: genes del linaje con variación propia, plan corporal y colores. */
    private Procedural.Planta nuevaPlanta(int tipo, PlanetV.Esp e, float cFallback, float[] base, float sat, float val,
                                          float x, float y, float z, float kk, float h1, float h2, int key) {
        Procedural.Planta v = new Procedural.Planta();
        v.tipo = tipo; v.seed = (int) (hs(key, 7, 3) * 1000003f) + key;
        float[] m = e != null ? e.morf : MORF0;
        for (int i = 0; i < Life.MN; i++) v.g[i] = cl(mg(m, i) + (hs(i, key, 5) - 0.5f) * 0.16f);   // ningún individuo es igual a otro
        v.c = e != null ? e.c : cFallback;
        v.cF = e != null ? e.cF : 0.7f;
        v.cE = e != null ? e.cE : 0.3f;
        v.x = x; v.y = y; v.z = z; v.kk = kk; v.h1 = h1; v.h2 = h2;
        v.sz = 0.85f + 0.3f * hs(key, 11, 5);
        v.pat = cl((v.g[Life.M_PATRON] - 0.4f) / 0.6f);
        float[] b2 = e != null ? hsv(e.hue + (v.g[Life.M_MATIZ2] - 0.5f) * 0.6f, sat, val) : base;
        for (int k = 0; k < 3; k++) { v.a[k] = base[k] * kk; v.b[k] = b2[k] * kk; }
        return v;
    }

    private Ani animal(PlanetV.Esp e, float x, float z, boolean mar, float h1, float h2, float h3) {
        Ani a = new Ani();
        a.mar = mar; a.bx = x + (h1 - 0.5f) * CS; a.bz = z + (h2 - 0.5f) * CS;
        a.ph = h3 * 6.2831855f;
        a.spd = 0.25f + 0.5f * h1; a.rad = 0.8f + 1.6f * h2;
        Procedural.Cuerpo c = new Procedural.Cuerpo();
        a.cu = c;
        float[] m = e.morf != null ? e.morf : MORF0;
        int key = (int) (h1 * 100000f) ^ (e.id * 31);
        for (int i = 0; i < Life.MN; i++) c.g[i] = cl(mg(m, i) + (hs(i, key, 3) - 0.5f) * 0.16f);   // variación individual
        c.cD = e.cD; c.cM = e.cM; c.cS = e.cS; c.cE = e.cE; c.lc = e.lc;
        c.mar = mar;
        c.sz = ((mar ? 0.30f : 0.35f) + 0.9f * e.c) * lerp(0.8f, 1.2f, c.g[Life.M_ESCALA]) * (0.9f + 0.2f * h2);
        c.ph = a.ph; c.rad = a.rad;
        c.fr = 0.7f + 0.9f * a.spd;
        float v = a.spd * a.rad;
        c.walkF = Math.max(3f, Math.min(10f, 6.2831855f * v / (0.32f * c.sz)));
        c.pares = 1 + (e.cM > 0.2f ? 1 : 0) + (e.cM > 0.4f ? 1 : 0);           // pares de patas: salen de las células móviles
        c.cuernos = e.cE > 0.12f ? Math.min(3, 1 + (int) ((e.cE - 0.12f) * 12f)) : 0;   // espinas o cuernos: células estructurales
        c.ojos = e.cS > 0.15f ? 2 : e.cS > 0.03f ? 1 : 0;                       // pares de ojos: células sensoriales
        float satK = lerp(0.6f, 1.4f, c.g[Life.M_COLOR]);
        float[] col = mar ? hsv(e.hue, Math.min(1f, 0.45f * satK), 0.85f) : hsv(e.hue, Math.min(1f, 0.5f * satK), 0.42f);
        float[] c2 = hsv(e.hue + (c.g[Life.M_MATIZ2] - 0.5f) * 0.6f, 0.5f, mar ? 0.95f : 0.6f);
        float kb = mar ? 1.15f : 1.2f, ob = mar ? 0.1f : 0f;
        c.est.set(col[0], col[1], col[2]);
        c.est.r2 = col[0] * kb + ob; c.est.g2 = col[1] * kb + ob; c.est.b2 = col[2] * kb + ob;
        c.est.pr = c2[0]; c.est.pg = c2[1]; c.est.pb = c2[2];
        c.est.pat = cl((c.g[Life.M_PATRON] - 0.4f) / 0.6f);
        c.est.freq = lerp(2f, 6f, c.g[Life.M_COLOR]);
        c.est.manchas = c.g[Life.M_TIPO] > 0.5f;
        float ground = yAt(a.bx, a.bz);
        a.depth = mar ? Math.min(-0.45f, ground + 0.6f + 1.2f * h1) : 0f;
        return a;
    }

    private void construirAgua() {
        float half = R * CS, step = 2f * half / G;
        int n = 0;
        for (int gz = 0; gz < G; gz++) for (int gx = 0; gx < G; gx++) {
            float x0 = -half + gx * step, z0 = -half + gz * step, x1 = x0 + step, z1 = z0 + step;
            float[] xs = {x0, x1, x1, x0, x1, x0}, zs = {z0, z0, z1, z0, z1, z1};
            for (int q = 0; q < 6; q++) {
                float edge = Math.min(half - Math.abs(xs[q]), half - Math.abs(zs[q]));
                float al = (hielo ? 0.96f : 0.80f) * ss(0f, 8f, edge);
                int k = n * 4;
                abuf[k] = xs[q]; abuf[k + 1] = 0f; abuf[k + 2] = zs[q];
                abuf[k + 3] = cb(aguaR, aguaG, aguaB, al);
                n++;
            }
        }
        if (agua == null) agua = new Mesh(true, G * G * 6, 0, VertexAttribute.Position(), VertexAttribute.ColorPacked());
        agua.setVertices(abuf, 0, n * 4);
    }

    // ------------------------------------------------------------ cámara
    private void orientar() {
        float t;
        switch (modo) {
            case MODO_COSTA:
                t = 6f;
                while (t < 22f && yAt(-dirX * t, -dirZ * t) > -0.3f) t += 1f;
                ex = -dirX * t; ez = -dirZ * t; ey = 1.7f;
                yaw = angTierra; pitch = 0.04f;
                break;
            case MODO_TIERRA:
                t = 1f;
                while (t < 20f && yAt(dirX * t, dirZ * t) < 0.3f) t += 1f;
                t += 3f;
                ex = dirX * t; ez = dirZ * t; ey = yAt(ex, ez) + 1.7f;
                yaw = angTierra + 3.1415927f; pitch = -0.02f;
                break;
            case MODO_SUB:
                t = 6f;
                while (t < 22f && yAt(-dirX * t, -dirZ * t) > -1.6f) t += 1f;
                ex = -dirX * t; ez = -dirZ * t;
                ey = Math.min(-0.45f, yAt(ex, ez) + 1.2f);
                yaw = angTierra; pitch = -0.10f;
                break;
            default:
                yawAer = angTierra + 0.6f; pitchAer = 0.85f; dist = 70f;
                break;
        }
    }

    private void camara(PerspectiveCamera cam) {
        if (modo == MODO_AEREA) {
            float cp = (float) Math.cos(pitchAer);
            cam.position.set(dist * cp * (float) Math.cos(yawAer), dist * (float) Math.sin(pitchAer), dist * cp * (float) Math.sin(yawAer));
            cam.up.set(0f, 1f, 0f);
            cam.lookAt(0f, 0f, 0f);
        } else {
            float cp = (float) Math.cos(pitch);
            float ddx = cp * (float) Math.cos(yaw), ddy = (float) Math.sin(pitch), ddz = cp * (float) Math.sin(yaw);
            if (explorador && avatar != 0 && (modo == MODO_TIERRA || modo == MODO_COSTA)) {
                // tercera persona: la cámara orbita detrás del cuerpo y mira hacia él
                float qx = Math.max(-39f, Math.min(39f, ex - ddx * cam3)), qz = Math.max(-39f, Math.min(39f, ez - ddz * cam3));
                float qy = Math.max(ey - ddy * cam3 + 0.4f, yAt(qx, qz) + 0.5f);
                cam.position.set(qx, qy, qz);
                cam.direction.set(ex - qx, (ey - 0.15f) - qy, ez - qz).nor();
            } else {
                cam.position.set(ex, ey, ez);
                cam.direction.set(ddx, ddy, ddz).nor();
            }
            cam.up.set(0f, 1f, 0f);
        }
        cam.near = 0.3f; cam.far = 600f;
        cam.update();
    }

    // ------------------------------------------------------------ cielo
    private final float[] zen = new float[3], hor = new float[3];
    private float tCielo;

    private void calcCielo(PlanetV p, float elev) {
        boolean vac = p.atm < 0.08f || p.tipo == Universo.TIPO_SIN_ATM;
        if (vac) { zen[0] = zen[1] = 0f; zen[2] = 0.01f; hor[0] = hor[1] = 0f; hor[2] = 0.01f; return; }
        float[] sc = Util.bb(p.starT);
        float day = ss(-0.12f, 0.28f, elev);
        float tw = ss(-0.25f, 0f, elev) * (1f - ss(0f, 0.22f, elev));
        float[] z;
        switch (p.tipo) {
            case Universo.TIPO_VENUS: z = new float[]{0.80f, 0.58f, 0.28f}; break;
            case Universo.TIPO_LAVA: z = new float[]{0.50f, 0.18f, 0.10f}; break;
            case Universo.TIPO_HELADO: z = new float[]{0.50f, 0.62f, 0.78f}; break;
            default: z = new float[]{0.22f, 0.45f, 0.88f}; break;
        }
        float dens = cl(p.atm * 0.9f);
        for (int i = 0; i < 3; i++) {
            float lc = 0.5f + 0.5f * sc[i];
            zen[i] = cl(z[i] * dens * lc * day);
            hor[i] = cl(lerp(z[i] * dens, 0.92f, 0.45f * dens) * lc * day);
        }
        hor[0] = cl(hor[0] + 0.75f * tw * dens); hor[1] = cl(hor[1] + 0.38f * tw * dens); hor[2] = cl(hor[2] + 0.15f * tw * dens);
        zen[2] = cl(zen[2] + 0.012f * dens);
    }

    // ------------------------------------------------------------ dibujo
    private boolean crearShader() {
        if (sh != null) return true;
        if (fallo) return false;
        ShaderProgram.pedantic = false;
        ShaderProgram s = new ShaderProgram(VERT, FRAG);
        if (!s.isCompiled()) {
            fallo = true;
            String lg = s.getLog();
            logFallo = lg == null ? "" : (lg.length() > 120 ? lg.substring(0, 120) : lg);
            Gdx.app.error("Escena", lg);
            s.dispose();
            return false;
        }
        sh = s;
        return true;
    }

    /** Dibuja el cielo, el paisaje y los seres vivos. Llamar tras endShape() en Adeus. */
    public void dibujar(PlanetV p, int m, float t, float W, float H, float U, Matrix4 ortho,
                        ShapeRenderer sr, PerspectiveCamera cam) {
        if (!crearShader()) return;
        vw = W; vh = H; vu = U;
        Life.focoX = explorador ? cx : -1; Life.focoY = cy;
        preparar(p, m, t);
        camara(cam);
        boolean sub = m == MODO_SUB;
        float f = fraccionDia(p, t);
        float elev = elevSol(f);
        boolean vac = p.atm < 0.08f || p.tipo == Universo.TIPO_SIN_ATM;
        float day = ss(-0.12f, 0.28f, elev);
        calcCielo(p, elev);
        tCielo = t;

        float gain, fogK;
        float[] fog = new float[3];
        float ambient = vac ? 0.05f : 0.18f;
        gain = ambient + (1f - ambient) * ss(0f, 0.35f, elev) * Math.min(1f, p.light * 1.2f + 0.15f);
        if (!vac) gain = Math.min(1f, gain + 0.25f * ss(-0.25f, 0f, elev) * (1f - ss(0f, 0.2f, elev)));
        if (sub) {
            float lz = 0.25f + 0.75f * day;
            fog[0] = aguaR * 0.45f * lz; fog[1] = aguaG * 0.45f * lz; fog[2] = aguaB * 0.45f * lz;
            fogK = 0.10f + 0.18f * Math.min(1f, p.plank != null ? avgPlank() : 0f);
            gain = 0.35f + 0.65f * gain;
        } else {
            fog[0] = hor[0]; fog[1] = hor[1]; fog[2] = hor[2];
            fogK = vac ? 0f : (m == MODO_AEREA ? 0.003f : 0.012f + 0.02f * Math.min(1f, p.atm));
        }

        // fondo 2D
        float[] top = new float[3], bot = new float[3];
        if (sub) {
            float lz = 0.3f + 0.7f * day;
            top[0] = aguaR * 1.1f * lz; top[1] = aguaG * 1.1f * lz; top[2] = aguaB * 1.1f * lz;
            bot[0] = fog[0]; bot[1] = fog[1]; bot[2] = fog[2];
        } else {
            top[0] = zen[0]; top[1] = zen[1]; top[2] = zen[2];
            bot[0] = hor[0]; bot[1] = hor[1]; bot[2] = hor[2];
        }
        fondo(p, sub, vac, elev, day, top, bot, ortho, sr, cam);

        // mundo 3D
        Gdx.gl.glClear(GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDepthFunc(GL20.GL_LEQUAL);
        sh.bind();
        sh.setUniformMatrix("u_proj", cam.combined);
        sh.setUniformf("u_eye", cam.position.x, cam.position.y, cam.position.z);
        sh.setUniformf("u_fog", fog[0], fog[1], fog[2]);
        sh.setUniformf("u_fogK", fogK);
        sh.setUniformf("u_gain", gain);
        sh.setUniformf("u_time", t);
        sh.setUniformf("u_wave", 0f);
        sh.setUniformf("u_mode", 0f);
        terreno.render(sh, GL20.GL_TRIANGLES);
        if (pn > 0) plantas.render(sh, GL20.GL_TRIANGLES, 0, pn);
        camX = cam.position.x; camY = cam.position.y; camZ = cam.position.z;
        construirDinamicos(p, t);
        if (dn > 0) {
            if (dinam == null) dinam = new Mesh(false, MAXD, 0, VertexAttribute.Position(), VertexAttribute.ColorPacked());
            dinam.setVertices(dbuf, 0, dn * 4);
            dinam.render(sh, GL20.GL_TRIANGLES, 0, dn);
        }
        dibujarCache(p, t);
        if (!sub && p.liquido) {
            sh.setUniformf("u_wave", hielo ? 0f : 0.07f);
            agua.render(sh, GL20.GL_TRIANGLES);
            sh.setUniformf("u_wave", 0f);
        }
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
    }

    private float avgPlank() {
        float s = 0f, n = 0f;
        for (int k = 0; k < NC * NC; k++) if (seaP[k]) { s += lPlank[k]; n += 1f; }
        return n > 0f ? s / n : 0f;
    }

    private final Vector3 tv = new Vector3();
    private final Color ca = new Color(), cb2 = new Color(), cc = new Color(), cd = new Color();

    private void fondo(PlanetV p, boolean sub, boolean vac, float elev, float day, float[] top, float[] bot,
                       Matrix4 ortho, ShapeRenderer sr, PerspectiveCamera cam) {
        float W = vw, H = vh, U = vu;
        float fwx = cam.direction.x, fwz = cam.direction.z;
        float fl = (float) Math.sqrt(fwx * fwx + fwz * fwz);
        if (fl < 1e-4f) { fwx = 1f; fwz = 0f; fl = 1f; }
        tv.set(cam.position.x + fwx / fl * 1000f, cam.position.y, cam.position.z + fwz / fl * 1000f);
        cam.project(tv);
        float hy = tv.z > 1f ? (cam.direction.y > 0f ? -10f : H + 10f) : tv.y;
        hy = Math.max(0f, Math.min(H, hy));
        if (sub) hy = 0f;

        sr.setProjectionMatrix(ortho);
        sr.begin(ShapeType.Filled);
        if (hy > 0f) { sr.setColor(bot[0], bot[1], bot[2], 1f); sr.rect(0f, 0f, W, hy); }
        if (hy < H) {
            ca.set(bot[0], bot[1], bot[2], 1f); cb2.set(bot[0], bot[1], bot[2], 1f);
            cc.set(top[0], top[1], top[2], 1f); cd.set(top[0], top[1], top[2], 1f);
            sr.rect(0f, hy, W, H - hy, ca, cb2, cc, cd);
        }
        if (!sub) {
            // estrellas: siempre sin atmósfera; de noche con ella
            float na = vac ? 1f : 1f - ss(-0.15f, 0.1f, elev);
            if (na > 0.02f) {
                float fyaw = (float) Math.atan2(cam.direction.z, cam.direction.x);
                float fpit = (float) Math.asin(Math.max(-1f, Math.min(1f, cam.direction.y)));
                float fovV = cam.fieldOfView * 0.017453292f, fovH = fovV * W / H;
                for (int k = 0; k < 110; k++) {
                    float az = Terreno.hash3(k, 3, 5, 99) * 6.2831855f;
                    float el = (float) Math.asin(Terreno.hash3(k, 7, 5, 99) * 1.9f - 0.9f);
                    float ra = az - fyaw;
                    while (ra > 3.1415927f) ra -= 6.2831855f;
                    while (ra < -3.1415927f) ra += 6.2831855f;
                    float sx = W / 2f + ra / fovH * W, sy = H / 2f + (el - fpit) / fovV * H;
                    if (sx < 0 || sx > W || sy < hy || sy > H) continue;
                    float br = 0.4f + 0.6f * Terreno.hash3(k, 11, 5, 99);
                    sr.setColor(1f, 1f, 1f, na * br);
                    sr.circle(sx, sy, (0.6f + 0.9f * Terreno.hash3(k, 13, 5, 99)) * U, 6);
                }
            }
            // sol
            if (elev > -0.02f) {
                float sa = 0.8f;
                float ce = (float) Math.sqrt(Math.max(0f, 1f - elev * elev));
                tv.set(cam.position.x + ce * (float) Math.cos(sa) * 300f, cam.position.y + elev * 300f, cam.position.z + ce * (float) Math.sin(sa) * 300f);
                cam.project(tv);
                if (tv.z < 1f && tv.x > -60f && tv.x < W + 60f && tv.y > -60f && tv.y < H + 60f) {
                    float[] sc = Util.bb(p.starT);
                    float sr_ = Math.min(1f, sc[0] + 0.35f), sg = Math.min(1f, sc[1] + 0.35f), sb_ = Math.min(1f, sc[2] + 0.35f);
                    if (!vac) {
                        sr.setColor(sc[0], sc[1], sc[2], 0.10f); sr.circle(tv.x, tv.y, 46f * U, 32);
                        sr.setColor(sc[0], sc[1], sc[2], 0.20f); sr.circle(tv.x, tv.y, 28f * U, 32);
                    }
                    sr.setColor(sr_, sg, sb_, 1f); sr.circle(tv.x, tv.y, (vac ? 9f : 14f) * U, 24);
                }
            }
            // lunas de este mundo y, si es luna, su planeta anfitrión: posición, tamaño y fase salen de las órbitas reales
            if (p.cielo.length > 0) {
                float f0 = fraccionDia(p, tCielo), dias = tCielo / 180f;
                float fovV2 = cam.fieldOfView * 0.017453292f;
                for (PlanetV.Cielo cu : p.cielo) {
                    float ph = (cu.fase0 + cu.ciclosDia * dias) % 1f;
                    if (ph < 0f) ph += 1f;
                    float lit = 0.5f - 0.5f * (float) Math.cos(ph * 6.2831855f);
                    float el2 = cu.fijo ? 0.55f : elevSol(f0 - ph);
                    if (el2 < -0.02f) continue;
                    float ce2 = (float) Math.sqrt(Math.max(0f, 1f - el2 * el2));
                    tv.set(cam.position.x + ce2 * (float) Math.cos(cu.az) * 300f, cam.position.y + el2 * 300f, cam.position.z + ce2 * (float) Math.sin(cu.az) * 300f);
                    cam.project(tv);
                    float rp = Math.max(2.5f * U, Math.min(0.45f * H, cu.radAng / fovV2 * H));
                    if (tv.z >= 1f || tv.x < -rp || tv.x > W + rp || tv.y < -rp || tv.y > H + rp) continue;
                    float al2 = vac ? 1f : 1f - 0.7f * day;
                    float br2 = 0.10f + 0.90f * lit;
                    sr.setColor(cu.r * br2, cu.g * br2, cu.b * br2, al2);
                    sr.circle(tv.x, tv.y, rp, 40);
                }
            }
        }
        sr.end();
    }

    private void construirDinamicos(PlanetV p, float t) {
        dn = 0;
        if (explorador && avatar != 0 && (modo == MODO_TIERRA || modo == MODO_COSTA)) dibujarAvatar();
    }

    // ------------------------------------------------------------ lupa de microorganismos
    /**
     * Lupa con los microorganismos reales del mar (linajes de complejidad baja que viven en el agua).
     * Cada uno tiene el color y la forma de su linaje: redondos los que viven de la luz, bastones los depredadores.
     */
    public void lupa(PlanetV p, float t, float lx, float ly, float rad, float U, Matrix4 ortho, ShapeRenderer sr) {
        ArrayList<PlanetV.Esp> micro = new ArrayList<>();
        for (PlanetV.Esp e : p.esp) if (e.c < 0.3f && e.bioMar > 0f) micro.add(e);
        sr.setProjectionMatrix(ortho);
        sr.begin(ShapeType.Filled);
        sr.setColor(0.02f, 0.10f, 0.14f, 0.92f);
        sr.circle(lx, ly, rad, 40);
        sr.setColor(0.35f, 0.30f, 0.22f, 1f);
        sr.rectLine(lx + rad * 0.72f, ly - rad * 0.72f, lx + rad * 1.35f, ly - rad * 1.35f, 5f * U);
        int total = 0;
        for (int q = 0; q < micro.size() && total < 70; q++) {
            PlanetV.Esp e = micro.get(q);
            Random r = new Random(e.id * 7919L + 13L);
            int cnt = 2 + (int) Math.min(14.0, Math.sqrt(e.bioMar) * 0.9);
            float[] col = hsv(e.hue, 0.7f, 0.75f);
            boolean luz = e.planta;
            for (int k = 0; k < cnt && total < 70; k++, total++) {
                float ang = r.nextFloat() * 6.2831855f, rr = (float) Math.sqrt(r.nextFloat()) * 0.72f;
                float ph = r.nextFloat() * 6.2831855f, sp = 0.4f + r.nextFloat();
                float ox = (float) Math.cos(ang) * rr * rad + (float) Math.sin(t * sp + ph) * 0.12f * rad;
                float oy = (float) Math.sin(ang) * rr * rad + (float) Math.cos(t * sp * 0.8f + ph) * 0.12f * rad;
                float d = (float) Math.sqrt(ox * ox + oy * oy);
                if (d > rad * 0.86f) { ox *= rad * 0.86f / d; oy *= rad * 0.86f / d; }
                float x = lx + ox, y = ly + oy;
                if (luz) {
                    sr.setColor(col[0], col[1], col[2], 0.95f); sr.circle(x, y, 3.4f * U, 12);
                    sr.setColor(Math.min(1f, col[0] + 0.3f), Math.min(1f, col[1] + 0.3f), Math.min(1f, col[2] + 0.3f), 1f);
                    sr.circle(x, y, 1.3f * U, 8);
                } else {
                    sr.setColor(col[0], col[1], col[2], 0.95f);
                    if ((k & 1) == 0) sr.ellipse(x - 4.6f * U, y - 1.7f * U, 9.2f * U, 3.4f * U, 10);
                    else sr.ellipse(x - 1.7f * U, y - 4.6f * U, 3.4f * U, 9.2f * U, 10);
                }
            }
        }
        sr.end();
        sr.begin(ShapeType.Line);
        sr.setColor(0.75f, 0.85f, 0.9f, 1f);
        sr.circle(lx, ly, rad, 40);
        sr.circle(lx, ly, rad + 1.5f * U, 40);
        sr.circle(lx, ly, rad + 3f * U, 40);
        sr.end();
        lupaTxt = micro.isEmpty() ? "Sin microorganismos en el agua" : "Microorganismos: " + micro.size() + (micro.size() == 1 ? " linaje" : " linajes");
    }
}
