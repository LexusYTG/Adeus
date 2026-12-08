package com.lexus2026.adeux.logica;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/**
 * Esferas 3D reales (iluminadas por la estrella, con superficie procedural) y nubes de polvo para la vista del sistema.
 * Todo se dibuja relativo al foco de la cámara para no perder precisión con radios de 1e-5 UA.
 */
final class Esferas {
    private static final int LAT = 36, LON = 64, MAXP = 6000, PF = 7;

    static final String RUIDO =
            "const mat3 M3 = mat3(0.00, 0.80, 0.60, -0.80, 0.36, -0.48, -0.60, -0.48, 0.64);\n" +
            "float hash(vec3 p) {\n" +
            "    p = fract(p * 0.3183099 + vec3(0.1, 0.2, 0.3));\n" +
            "    p *= 17.0;\n" +
            "    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));\n" +
            "}\n" +
            "float noise(vec3 x) {\n" +
            "    vec3 i = floor(x);\n" +
            "    vec3 f = fract(x);\n" +
            "    f = f * f * (3.0 - 2.0 * f);\n" +
            "    float a = mix(hash(i), hash(i + vec3(1.0, 0.0, 0.0)), f.x);\n" +
            "    float b = mix(hash(i + vec3(0.0, 1.0, 0.0)), hash(i + vec3(1.0, 1.0, 0.0)), f.x);\n" +
            "    float c = mix(hash(i + vec3(0.0, 0.0, 1.0)), hash(i + vec3(1.0, 0.0, 1.0)), f.x);\n" +
            "    float d = mix(hash(i + vec3(0.0, 1.0, 1.0)), hash(i + vec3(1.0, 1.0, 1.0)), f.x);\n" +
            "    return mix(mix(a, b, f.y), mix(c, d, f.y), f.z);\n" +
            "}\n" +
            "float fbm(vec3 p) {\n" +
            "    float a = 0.5;\n" +
            "    float s = 0.0;\n" +
            "    for (int i = 0; i < 5; i++) { s += a * noise(p); p = M3 * p * 2.02 + vec3(1.7, 9.2, 3.1); a *= 0.5; }\n" +
            "    return s * 1.0323;\n" +
            "}\n";

    static final String V_E =
            "attribute vec3 a_position;\n" +
            "attribute vec3 a_normal;\n" +
            "uniform mat4 u_proj;\n" +
            "uniform vec3 u_center;\n" +
            "uniform float u_radius;\n" +
            "uniform float u_kv, u_sv;\n" +
            "varying vec3 v_n;\n" +
            "varying vec3 v_w;\n" +
            "void main() {\n" +
            "    v_n = a_normal;\n" +
            "    vec3 p = a_position;\n" +
            "    if (u_kv > 2.5) {\n" +
            "        float d = (noise(p * 1.5 + vec3(u_sv * 13.0)) - 0.5) * 0.60 + (noise(p * 3.6 + vec3(u_sv * 5.0)) - 0.5) * 0.24;\n" +
            "        p = vec3(p.x * 1.18, p.y * 0.82, p.z) * (1.0 + d);\n" +
            "    }\n" +
            "    v_w = u_center + p * u_radius;\n" +
            "    gl_Position = u_proj * vec4(v_w, 1.0);\n" +
            "}\n";

    static final String F_E =
            "varying vec3 v_n;\n" +
            "varying vec3 v_w;\n" +
            "uniform vec3 u_eye, u_light, u_col, u_col2, u_atmC;\n" +
            "uniform float u_kind, u_seed, u_water, u_atm, u_ice, u_heat, u_life, u_rot;\n" +
            "vec3 SD;\n" +
            "float crater(vec3 p) {\n" +
            "    vec3 g = p * 5.0;\n" +
            "    vec3 id = floor(g - 0.5);\n" +
            "    float res = 0.0;\n" +
            "    for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) for (int k = 0; k < 2; k++) {\n" +
            "        vec3 c = id + vec3(float(i), float(j), float(k));\n" +
            "        vec3 cen = c + 0.5 + 0.45 * (vec3(hash(c), hash(c + 7.1), hash(c + 13.3)) - 0.5);\n" +
            "        float rad = 0.28 + 0.34 * hash(c + 3.7);\n" +
            "        float d = length(g - cen) / rad;\n" +
            "        res += -(1.0 - smoothstep(0.0, 1.0, d)) * 0.85 + smoothstep(0.80, 1.0, d) * (1.0 - smoothstep(1.0, 1.4, d)) * 0.5;\n" +
            "    }\n" +
            "    return res * 0.13;\n" +
            "}\n" +
            "float hf(vec3 p, float cr) {\n" +
            "    float c = fbm(p * 2.8 + SD);\n" +
            "    float r = 1.0 - abs(2.0 * noise(p * 8.0 + SD) - 1.0);\n" +
            "    float h = c * 0.80 + 0.20 * r * smoothstep(0.4, 0.75, c);\n" +
            "    return h + cr * crater(p);\n" +
            "}\n" +
            "void main() {\n" +
            "    vec3 n = normalize(v_n);\n" +
            "    float cr = cos(u_rot);\n" +
            "    float sr = sin(u_rot);\n" +
            "    vec3 q = vec3(cr * n.x + sr * n.z, n.y, -sr * n.x + cr * n.z);\n" +
            "    SD = vec3(u_seed * 11.0, u_seed * 7.0, u_seed * 5.0);\n" +
            "    vec3 v = normalize(u_eye - v_w);\n" +
            "    float mu = max(dot(n, v), 0.0);\n" +
            "    vec3 L = normalize(u_light);\n" +
            "    if (u_kind > 1.5 && u_kind < 2.5) {\n" +
            "        float g1 = fbm(q * 14.0 + SD);\n" +
            "        float g2 = fbm(q * 42.0 + SD * 1.3);\n" +
            "        float cells = smoothstep(0.30, 0.78, g1) * 0.65 + g2 * 0.45;\n" +
            "        vec3 col = mix(u_col2, u_col, cells);\n" +
            "        col += u_col * pow(cells, 4.0) * 0.45;\n" +
            "        float sp = smoothstep(0.64, 0.74, fbm(q * 2.6 + SD * 0.7));\n" +
            "        col = mix(col, u_col2 * 0.25, sp * 0.9);\n" +
            "        col *= 0.40 + 0.60 * pow(mu, 0.55);\n" +
            "        gl_FragColor = vec4(col * 1.25, 1.0);\n" +
            "        return;\n" +
            "    }\n" +
            "    if (u_kind > 0.5 && u_kind < 1.5) {\n" +
            "        float lat = q.y;\n" +
            "        float w = fbm(vec3(q.x * 2.2, q.y * 3.0, q.z * 2.2) + SD);\n" +
            "        float band = 0.5 + 0.5 * sin(lat * (13.0 + 5.0 * fract(u_seed * 7.0)) + w * 3.6 + u_seed * 6.0);\n" +
            "        float t = fbm(vec3(q.x * 7.0, q.y * 26.0, q.z * 7.0) + w * 1.7 + SD);\n" +
            "        vec3 base = mix(u_col2, u_col, band);\n" +
            "        base = mix(base, mix(u_col, vec3(1.0, 0.96, 0.88), 0.6), smoothstep(0.62, 0.95, band) * 0.55);\n" +
            "        base *= 0.78 + 0.42 * t;\n" +
            "        float lat0 = -0.30 + 0.12 * sin(u_seed * 20.0);\n" +
            "        float lon = atan(q.z, q.x);\n" +
            "        float dl = mod(lon - u_seed * 6.28 + 3.1416, 6.2832) - 3.1416;\n" +
            "        vec2 d = vec2(dl * sqrt(max(1.0 - lat0 * lat0, 0.05)) / 0.55, (lat - lat0) / 0.16);\n" +
            "        float rr = length(d);\n" +
            "        float ang = atan(d.y, d.x) + (1.0 - min(rr, 1.0)) * 5.0;\n" +
            "        float sw = fbm(vec3(cos(ang), sin(ang), rr * 2.0) * 2.5 + SD);\n" +
            "        float sm = (1.0 - smoothstep(0.45, 1.0, rr));\n" +
            "        base = mix(base, mix(u_col2 * vec3(1.2, 0.8, 0.7), vec3(1.0, 0.93, 0.85), sw), sm * 0.85);\n" +
            "        base *= 1.0 - 0.35 * smoothstep(0.72, 1.0, abs(lat));\n" +
            "        float dia = smoothstep(-0.12, 0.35, dot(n, L));\n" +
            "        vec3 lit = base * (0.03 + dia);\n" +
            "        lit += u_atmC * pow(1.0 - mu, 3.0) * u_atm * (0.2 + 0.8 * dia);\n" +
            "        gl_FragColor = vec4(lit, 1.0);\n" +
            "        return;\n" +
            "    }\n" +
            "    // rocoso (0) o cuerpo menor (3)\n" +
            "    bool menor = u_kind > 2.5;\n" +
            "    bool seco = menor || u_atm < 0.05;\n" +
            "    float h = hf(q, seco ? 1.0 : 0.0);\n" +
            "    float lvl = menor ? -1.0 : mix(0.0, 0.60, u_water);\n" +
            "    bool oceano = u_water > 0.02 && h < lvl;\n" +
            "    vec3 e = vec3(0.012, 0.0, 0.0);\n" +
            "    vec3 gr = vec3(hf(q + e.xyy, seco ? 1.0 : 0.0) - h, hf(q + e.yxy, seco ? 1.0 : 0.0) - h, hf(q + e.yyx, seco ? 1.0 : 0.0) - h) / 0.012;\n" +
            "    vec3 tg = gr - n * dot(gr, n);\n" +
            "    float kb = oceano ? 0.0 : (menor ? 0.20 : 0.07);\n" +
            "    vec3 nn = normalize(n - kb * tg);\n" +
            "    vec3 base = mix(u_col, u_col2, smoothstep(0.30, 0.85, h));\n" +
            "    base *= 0.82 + 0.36 * fbm(q * 19.0 + SD);\n" +
            "    base = mix(base, u_col2 * 1.1, smoothstep(0.62, 0.86, h) * 0.45);\n" +
            "    float spec = 0.0;\n" +
            "    if (oceano) {\n" +
            "        float dp = clamp((lvl - h) * 3.2, 0.0, 1.0);\n" +
            "        base = mix(vec3(0.13, 0.50, 0.68), vec3(0.02, 0.11, 0.34), dp);\n" +
            "        spec = pow(max(dot(reflect(-L, n), v), 0.0), 70.0) * 0.7;\n" +
            "    } else if (!menor && u_water > 0.02 && u_atm > 0.08) {\n" +
            "        base = mix(base, vec3(0.80, 0.72, 0.52), 0.65 * (1.0 - smoothstep(lvl, lvl + 0.04, h)));\n" +
            "    }\n" +
            "    if (!menor) {\n" +
            "        float hielo = smoothstep(0.80, 0.93, abs(q.y) + 0.12 * (fbm(q * 5.0 + SD) - 0.5) - u_heat * 0.5 - (1.0 - u_ice) * 0.5);\n" +
            "        base = mix(base, vec3(0.93, 0.96, 1.0), hielo * u_ice);\n" +
            "        if (u_life > 0.0 && !oceano) {\n" +
            "            float verde = smoothstep(lvl + 0.02, lvl + 0.22, h) * (1.0 - smoothstep(0.72, 0.92, h));\n" +
            "            vec3 veg = mix(vec3(0.16, 0.46, 0.16), vec3(0.42, 0.50, 0.20), fbm(q * 9.0 + SD));\n" +
            "            base = mix(base, veg, u_life * verde);\n" +
            "        }\n" +
            "    } else {\n" +
            "        base = mix(base, base * vec3(0.55, 0.52, 0.50), (1.0 - smoothstep(-0.2, 0.1, crater(q) * 5.0)));\n" +
            "    }\n" +
            "    float ndl = dot(nn, L);\n" +
            "    float dia = smoothstep(-0.08, 0.25, dot(n, L));\n" +
            "    float dif = max(ndl, 0.0) * dia;\n" +
            "    vec3 lit = base * (0.035 + dif);\n" +
            "    lit += vec3(spec) * dia;\n" +
            "    if (!menor) {\n" +
            "        lit += vec3(1.0, 0.35, 0.1) * u_heat * (1.0 - dia) * 0.5 * smoothstep(0.5, 0.9, fbm(q * 5.0 + SD));\n" +
            "        float nube = smoothstep(0.55, 0.80, fbm(q * 4.5 + vec3(u_rot * 0.3) + SD * 0.5));\n" +
            "        lit = mix(lit, vec3(1.0) * (0.05 + dia), nube * u_atm * 0.7);\n" +
            "        float borde = pow(1.0 - mu, 3.0);\n" +
            "        lit += u_atmC * borde * u_atm * (0.2 + 0.8 * dia);\n" +
            "    }\n" +
            "    gl_FragColor = vec4(clamp(lit, 0.0, 1.0), 1.0);\n" +
            "}\n";

    private static final String VERT_E = V_E.replace("attribute vec3 a_position;", RUIDO + "attribute vec3 a_position;");
    private static final String FRAG_E =
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
            "precision highp float;\n" +
            "#else\n" +
            "precision mediump float;\n" +
            "#endif\n" + RUIDO + F_E;

    private static final String VERT_P =
            "attribute vec3 a_position;\n" +
            "attribute vec4 a_data;\n" +
            "uniform mat4 u_proj;\n" +
            "uniform vec3 u_eye;\n" +
            "uniform float u_kf, u_mult, u_min, u_max;\n" +
            "varying vec4 v_d;\n" +
            "void main() {\n" +
            "    float d = max(length(a_position - u_eye), 0.00001);\n" +
            "    gl_Position = u_proj * vec4(a_position, 1.0);\n" +
            "    gl_PointSize = clamp(2.0 * a_data.x * u_kf / d * u_mult, u_min, u_max);\n" +
            "    v_d = a_data;\n" +
            "}\n";

    private static final String FRAG_P =
            "precision mediump float;\n" +
            "varying vec4 v_d;\n" +
            "uniform vec3 u_ld;\n" +
            "uniform float u_haze;\n" +
            "void main() {\n" +
            "    vec2 p = gl_PointCoord * 2.0 - 1.0;\n" +
            "    float r2 = dot(p, p);\n" +
            "    if (r2 > 1.0) discard;\n" +
            "    float sd = v_d.y;\n" +
            "    float gas = v_d.z;\n" +
            "    if (u_haze > 0.5) {\n" +
            "        float a = 1.0 - r2;\n" +
            "        a = a * a * 0.10;\n" +
            "        vec3 hc = mix(vec3(0.75, 0.62, 0.48), vec3(0.45, 0.62, 0.90), gas);\n" +
            "        gl_FragColor = vec4(hc, a);\n" +
            "        return;\n" +
            "    }\n" +
            "    vec3 roca = vec3(0.66, 0.58, 0.50) * (0.65 + 0.55 * fract(sd * 7.13));\n" +
            "    vec3 col = mix(roca, vec3(0.50, 0.68, 0.95), gas);\n" +
            "    vec3 n = vec3(p.x, -p.y, sqrt(1.0 - r2));\n" +
            "    float l = clamp(dot(n, normalize(u_ld)) * 0.8 + 0.25, 0.08, 1.0);\n" +
            "    gl_FragColor = vec4(col * l, 1.0);\n" +
            "}\n";

    private ShaderProgram shE, shP;
    private Mesh esfera, puntos;
    private boolean fallo;
    private final float[] pbuf = new float[MAXP * PF];
    private int pn;
    private PerspectiveCamera cr;
    String log = "";

    // parámetros de la esfera que se va a dibujar
    float cx, cy, cz, rad, seed, water, atm, ice, heat, life, rot;
    int kind;                       // 0 rocoso, 1 gaseoso, 2 estrella
    final float[] c1 = new float[3], c2 = new float[3], ac = {0.45f, 0.70f, 1f}, ld = new float[3];

    boolean listo() {
        if (fallo) return false;
        if (shE != null) return true;
        ShaderProgram.pedantic = false;
        ShaderProgram e = new ShaderProgram(VERT_E, FRAG_E);
        if (!e.isCompiled()) { falla(e); return false; }
        ShaderProgram p = new ShaderProgram(VERT_P, FRAG_P);
        if (!p.isCompiled()) { e.dispose(); falla(p); return false; }
        shE = e; shP = p;
        crearMalla();
        return true;
    }

    private void falla(ShaderProgram s) {
        fallo = true;
        String lg = s.getLog();
        log = lg == null ? "" : (lg.length() > 120 ? lg.substring(0, 120) : lg);
        Gdx.app.error("Esferas", log);
        s.dispose();
    }

    private void crearMalla() {
        int nv = (LAT + 1) * (LON + 1);
        float[] v = new float[nv * 6];
        int k = 0;
        for (int i = 0; i <= LAT; i++) {
            float th = (float) Math.PI * i / LAT;
            float y = (float) Math.cos(th), r = (float) Math.sin(th);
            for (int j = 0; j <= LON; j++) {
                float ph = 2f * (float) Math.PI * j / LON;
                float x = r * (float) Math.cos(ph), z = r * (float) Math.sin(ph);
                v[k++] = x; v[k++] = y; v[k++] = z;
                v[k++] = x; v[k++] = y; v[k++] = z;
            }
        }
        short[] ix = new short[LAT * LON * 6];
        k = 0;
        for (int i = 0; i < LAT; i++) for (int j = 0; j < LON; j++) {
            short a = (short) (i * (LON + 1) + j), b = (short) (a + LON + 1);
            ix[k++] = a; ix[k++] = b; ix[k++] = (short) (a + 1);
            ix[k++] = (short) (a + 1); ix[k++] = b; ix[k++] = (short) (b + 1);
        }
        esfera = new Mesh(true, nv, ix.length, VertexAttribute.Position(), VertexAttribute.Normal());
        esfera.setVertices(v);
        esfera.setIndices(ix);
    }

    /** Empieza el bloque 3D del fotograma (cámara relativa al foco). Hay que terminar antes el ShapeRenderer. */
    void inicio(PerspectiveCamera camRel) {
        cr = camRel;
        pn = 0;
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDepthFunc(GL20.GL_LEQUAL);
        Gdx.gl.glClear(GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    void fin() {
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** Cada esfera usa su propio rango de profundidad: se borra el búfer antes de dibujarla (se pintan de atrás hacia adelante). */
    void limpiarProfundidad() {
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glClear(GL20.GL_DEPTH_BUFFER_BIT);
    }

    /** Dibuja la esfera descrita por los campos públicos. */
    void esfera() {
        shE.bind();
        shE.setUniformMatrix("u_proj", cr.combined);
        shE.setUniformf("u_eye", cr.position.x, cr.position.y, cr.position.z);
        shE.setUniformf("u_center", cx, cy, cz);
        shE.setUniformf("u_radius", rad);
        shE.setUniformf("u_kind", (float) kind);
        shE.setUniformf("u_kv", (float) kind);
        shE.setUniformf("u_sv", seed);
        shE.setUniformf("u_col", c1[0], c1[1], c1[2]);
        shE.setUniformf("u_col2", c2[0], c2[1], c2[2]);
        shE.setUniformf("u_atmC", ac[0], ac[1], ac[2]);
        shE.setUniformf("u_light", ld[0], ld[1], ld[2]);
        shE.setUniformf("u_seed", seed);
        shE.setUniformf("u_water", water);
        shE.setUniformf("u_atm", atm);
        shE.setUniformf("u_ice", ice);
        shE.setUniformf("u_heat", heat);
        shE.setUniformf("u_life", life);
        shE.setUniformf("u_rot", rot);
        esfera.render(shE, GL20.GL_TRIANGLES);
    }

    /** Añade una partícula de escombro (posición relativa al foco, radio de vista en UA). */
    void punto(float x, float y, float z, float radio, float sd, float gas) {
        if (pn >= MAXP) return;
        int k = pn * PF;
        pbuf[k] = x; pbuf[k + 1] = y; pbuf[k + 2] = z;
        pbuf[k + 3] = radio; pbuf[k + 4] = sd; pbuf[k + 5] = gas; pbuf[k + 6] = 0f;
        pn++;
    }

    /** Dibuja las partículas acumuladas: primero una neblina aditiva (la nube), luego las rocas sombreadas. */
    void puntosDibujar(float kf, float lx, float ly, float lz, float minPx, float maxPx) {
        if (pn == 0) return;
        if (puntos == null) {
            puntos = new Mesh(false, MAXP, 0, VertexAttribute.Position(),
                    new VertexAttribute(VertexAttributes.Usage.Generic, 4, "a_data"));
        }
        puntos.setVertices(pbuf, 0, pn * PF);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        shP.bind();
        shP.setUniformMatrix("u_proj", cr.combined);
        shP.setUniformf("u_eye", cr.position.x, cr.position.y, cr.position.z);
        shP.setUniformf("u_kf", kf);
        shP.setUniformf("u_ld", lx, ly, lz);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE);
        Gdx.gl.glDepthMask(false);
        shP.setUniformf("u_haze", 1f);
        shP.setUniformf("u_mult", 4f);
        shP.setUniformf("u_min", minPx * 3f);
        shP.setUniformf("u_max", maxPx * 2f);
        puntos.render(shP, GL20.GL_POINTS, 0, pn);
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shP.setUniformf("u_haze", 0f);
        shP.setUniformf("u_mult", 1f);
        shP.setUniformf("u_min", minPx);
        shP.setUniformf("u_max", maxPx);
        puntos.render(shP, GL20.GL_POINTS, 0, pn);
        Gdx.gl.glDisable(GL20.GL_BLEND);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        pn = 0;
    }
}
