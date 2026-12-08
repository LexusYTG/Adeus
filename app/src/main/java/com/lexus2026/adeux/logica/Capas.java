package com.lexus2026.adeux.logica;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/**
 * Vista de capas para planetas gaseosos y estrellas: un shader a pantalla completa.
 * Modo aéreo: se ve el cuerpo como esfera desde una altitud dada (casquete de nubes / fotosfera, limbo, corona).
 * Modo superficie: de pie sobre la capa de referencia (techo de nubes a ~1 bar o fotosfera), con las capas de arriba y de abajo.
 */
final class Capas {
    static final String VERT =
            "attribute vec2 a_position;\n" +
            "varying vec2 v_uv;\n" +
            "void main() {\n" +
            "    v_uv = a_position;\n" +
            "    gl_Position = vec4(a_position, 0.0, 1.0);\n" +
            "}\n";

    static final String FRAG_SRC =
            "varying vec2 v_uv;\n" +
            "uniform vec2 u_res;\n" +
            "uniform vec3 u_cam, u_fwd, u_right, u_up, u_sun;\n" +
            "uniform vec3 u_c1, u_c2, u_c3;\n" +
            "uniform float u_mode, u_kind, u_seed, u_time, u_alt, u_tanf;\n" +
            "\n" +
            "vec3 SD;\n" +
            "\n" +
            "vec3 espacio(vec3 rd) {\n" +
            "    float s = hash(floor(rd * 260.0) + SD);\n" +
            "    float st = pow(s, 60.0) * 1.5;\n" +
            "    return vec3(0.004, 0.006, 0.014) + vec3(st);\n" +
            "}\n" +
            "\n" +
            "// ---------------------------------------------------------------- superficie esférica (vista aérea)\n" +
            "vec3 gasColor(vec3 n, float det) {\n" +
            "    float lat = n.y;\n" +
            "    float shear = 1.0 + 0.35 * sin(lat * 5.0 + u_seed * 9.0);\n" +
            "    float a = u_time * 0.012 * shear;\n" +
            "    vec3 q = vec3(cos(a) * n.x + sin(a) * n.z, n.y, -sin(a) * n.x + cos(a) * n.z);\n" +
            "    float w = fbm(vec3(q.x * 2.2, q.y * 3.0, q.z * 2.2) * det + SD);\n" +
            "    float band = 0.5 + 0.5 * sin(lat * (13.0 + 5.0 * fract(u_seed * 7.0)) * min(det, 6.0) + w * 3.6 + u_seed * 6.0);\n" +
            "    float t = fbm(vec3(q.x * 7.0, q.y * 26.0, q.z * 7.0) * det + w * 1.7 + SD);\n" +
            "    vec3 base = mix(u_c2, u_c1, band);\n" +
            "    base = mix(base, u_c3, smoothstep(0.62, 0.95, band) * 0.55);\n" +
            "    base *= 0.72 + 0.55 * t;\n" +
            "    float lat0 = -0.30 + 0.12 * sin(u_seed * 20.0);\n" +
            "    float lon = atan(q.z, q.x);\n" +
            "    float dl = mod(lon - u_seed * 6.28 + 3.1416, 6.2832) - 3.1416;\n" +
            "    vec2 d = vec2(dl * sqrt(max(1.0 - lat0 * lat0, 0.05)) / 0.55, (lat - lat0) / 0.16);\n" +
            "    float rr = length(d);\n" +
            "    float ang = atan(d.y, d.x) + (1.0 - min(rr, 1.0)) * 5.0 + u_time * 0.02;\n" +
            "    float sw = fbm(vec3(cos(ang), sin(ang), rr * 2.0) * 2.5 + SD);\n" +
            "    base = mix(base, mix(u_c2 * vec3(1.2, 0.8, 0.7), vec3(1.0, 0.93, 0.85), sw), (1.0 - smoothstep(0.45, 1.0, rr)) * 0.85);\n" +
            "    return base * (1.0 - 0.35 * smoothstep(0.72, 1.0, abs(lat)));\n" +
            "}\n" +
            "\n" +
            "vec3 estrellaColor(vec3 n, float det, float mu) {\n" +
            "    float a = u_time * 0.01;\n" +
            "    vec3 q = vec3(cos(a) * n.x + sin(a) * n.z, n.y, -sin(a) * n.x + cos(a) * n.z);\n" +
            "    float g1 = fbm(q * 14.0 * det + SD + vec3(u_time * 0.03));\n" +
            "    float g2 = fbm(q * 42.0 * det + SD * 1.3 - vec3(u_time * 0.05));\n" +
            "    float cells = smoothstep(0.30, 0.78, g1) * 0.65 + g2 * 0.45;\n" +
            "    vec3 col = mix(u_c2, u_c1, cells) + u_c1 * pow(cells, 4.0) * 0.45;\n" +
            "    float sp = smoothstep(0.64, 0.74, fbm(q * 2.6 + SD * 0.7));\n" +
            "    col = mix(col, u_c2 * 0.25, sp * 0.9);\n" +
            "    return col * (0.40 + 0.60 * pow(mu, 0.55)) * 1.25;\n" +
            "}\n" +
            "\n" +
            "vec3 aerea(vec3 rd) {\n" +
            "    vec3 ro = u_cam;\n" +
            "    bool star = u_kind > 0.5;\n" +
            "    vec3 col = espacio(rd);\n" +
            "    float b = dot(ro, rd);\n" +
            "    float c = dot(ro, ro) - 1.0;\n" +
            "    float disc = b * b - c;\n" +
            "    float det = clamp(0.5 / (u_alt + 0.003), 1.0, 120.0);\n" +
            "    vec3 sun = normalize(u_sun);\n" +
            "    float tc = -b;\n" +
            "    vec3 cp = ro + rd * tc;\n" +
            "    float bb = length(cp);\n" +
            "    if (disc > 0.0 && (-b - sqrt(disc)) > 0.0) {\n" +
            "        float t = -b - sqrt(disc);\n" +
            "        vec3 n = normalize(ro + rd * t);\n" +
            "        float mu = max(dot(n, -rd), 0.0);\n" +
            "        if (star) {\n" +
            "            col = estrellaColor(n, det, mu);\n" +
            "        } else {\n" +
            "            vec3 base = gasColor(n, det);\n" +
            "            float dia = smoothstep(-0.12, 0.35, dot(n, sun));\n" +
            "            col = base * (0.03 + dia);\n" +
            "            col += u_c3 * pow(1.0 - mu, 3.0) * 0.5 * (0.2 + 0.8 * dia);\n" +
            "            // neblina de la capa alta entre la cámara y las nubes\n" +
            "            float tOut = -b - sqrt(max(b * b - (dot(ro, ro) - 1.06), 0.0));\n" +
            "            float path = t - max(tOut, 0.0);\n" +
            "            float haze = 1.0 - exp(-path * 38.0);\n" +
            "            col = mix(col, u_c3 * (0.15 + 0.85 * dia), haze * 0.55);\n" +
            "        }\n" +
            "    } else if (tc > 0.0 && bb > 1.0) {\n" +
            "        float h = bb - 1.0;\n" +
            "        if (star) {\n" +
            "            vec3 dir = normalize(cp);\n" +
            "            float ang = atan(dot(cp, u_up), dot(cp, u_right));\n" +
            "            float pr = pow(noise(vec3(cos(ang) * 2.6, sin(ang) * 2.6, u_time * 0.07 + u_seed * 9.0)), 3.0);\n" +
            "            col += u_c1 * (exp(-h * 26.0) * 1.1 + exp(-h * 6.0) * 0.35);\n" +
            "            col += u_c3 * pr * exp(-h * 8.0) * smoothstep(0.0, 0.015, h) * 1.6;\n" +
            "            float rays = noise(vec3(ang * 5.0, u_seed, u_time * 0.03));\n" +
            "            col += u_c1 * exp(-h * 2.2) * 0.12 * rays;\n" +
            "        } else {\n" +
            "            vec3 dir = normalize(cp);\n" +
            "            float lit = 0.25 + 0.75 * smoothstep(-0.3, 0.6, dot(dir, sun));\n" +
            "            col += u_c3 * exp(-h * 24.0) * 0.7 * lit;\n" +
            "        }\n" +
            "    }\n" +
            "    return col;\n" +
            "}\n" +
            "\n" +
            "// ---------------------------------------------------------------- superficie relativa (de pie sobre la capa de referencia)\n" +
            "float capaH(int i) {\n" +
            "    if (i == 0) return 6.0;\n" +
            "    if (i == 1) return 2.2;\n" +
            "    if (i == 2) return 0.0;\n" +
            "    if (i == 3) return -1.6;\n" +
            "    return -3.4;\n" +
            "}\n" +
            "\n" +
            "vec3 superficieGas(vec3 rd) {\n" +
            "    vec3 ro = vec3(0.0, u_alt, 0.0);\n" +
            "    vec3 sun = normalize(u_sun);\n" +
            "    float lit = 0.25 + 0.75 * smoothstep(-0.15, 0.5, sun.y);\n" +
            "    vec3 hz = u_c3 * 0.85 * lit;\n" +
            "    vec3 cenit = mix(vec3(0.01, 0.02, 0.06), u_c1 * 0.5 * lit, exp(-u_alt * 0.12));\n" +
            "    vec3 prof = mix(hz, u_c2 * 0.25 + vec3(0.22, 0.06, 0.0), smoothstep(0.0, 0.4, -rd.y));\n" +
            "    vec3 col = rd.y > 0.0 ? mix(hz, cenit, smoothstep(0.0, 0.55, rd.y)) : prof;\n" +
            "    col += vec3(1.0, 0.95, 0.85) * (pow(max(dot(rd, sun), 0.0), 300.0) * 1.4 + pow(max(dot(rd, sun), 0.0), 9.0) * 0.18);\n" +
            "    for (int k = 0; k < 5; k++) {\n" +
            "        int idx = rd.y < 0.0 ? 4 - k : k;\n" +
            "        float Ly = capaH(idx);\n" +
            "        if (abs(rd.y) < 0.0004) continue;\n" +
            "        float t = (Ly - ro.y) / rd.y;\n" +
            "        if (t <= 0.0) continue;\n" +
            "        vec3 p = ro + rd * t;\n" +
            "        float fi = float(idx);\n" +
            "        vec2 uv = vec2(p.x * 0.10 + u_time * (0.10 + fi * 0.035), p.z * 0.30);\n" +
            "        float dn = fbm(vec3(uv, fi * 3.1 + u_seed * 7.0));\n" +
            "        float fine = fbm(vec3(uv * 4.0, fi * 1.7 + u_time * 0.02));\n" +
            "        float thick = idx == 0 ? 0.40 : (idx == 1 ? 0.60 : 0.95);\n" +
            "        float a = smoothstep(0.36, 0.72, dn) * thick * exp(-t * 0.05);\n" +
            "        vec3 lc = idx == 0 ? u_c3 : (idx == 1 ? u_c1 : (idx == 2 ? mix(u_c1, u_c3, 0.4) : (idx == 3 ? u_c2 : u_c2 * 0.5 + vec3(0.25, 0.07, 0.0))));\n" +
            "        lc *= (0.70 + 0.55 * dn) * (0.85 + 0.3 * fine);\n" +
            "        float shade = idx >= 3 ? 0.55 + 0.45 * lit : lit;\n" +
            "        col = mix(col, lc * shade, clamp(a, 0.0, 1.0));\n" +
            "    }\n" +
            "    return col;\n" +
            "}\n" +
            "\n" +
            "vec3 superficieEstrella(vec3 rd) {\n" +
            "    vec3 ro = vec3(0.0, u_alt, 0.0);\n" +
            "    vec3 hz = u_c1 * 0.95;\n" +
            "    vec3 col;\n" +
            "    if (rd.y < -0.0005) {\n" +
            "        float t = -ro.y / rd.y;\n" +
            "        vec3 p = ro + rd * t;\n" +
            "        float sh = noise(vec3(p.xz * 0.5, u_time * 0.2)) * 0.03 * min(t * 0.1, 1.0);\n" +
            "        vec2 g = p.xz + vec2(sh * 20.0, 0.0);\n" +
            "        float c1 = fbm(vec3(g * 1.3, u_time * 0.12 + SD.x));\n" +
            "        float c2 = fbm(vec3(g * 4.5, u_time * 0.20 + SD.y));\n" +
            "        float cells = smoothstep(0.30, 0.74, c1) * 0.65 + c2 * 0.45;\n" +
            "        vec3 gcol = mix(u_c2, u_c1, cells) + u_c1 * pow(cells, 4.0) * 0.5;\n" +
            "        float sp = smoothstep(0.60, 0.70, fbm(vec3(g * 0.04, u_seed * 5.0)));\n" +
            "        gcol = mix(gcol, u_c2 * 0.22, sp * 0.9);\n" +
            "        col = mix(gcol * 1.3, hz * 1.1, 1.0 - exp(-t * 0.012));\n" +
            "    } else {\n" +
            "        float y = max(rd.y, 0.0);\n" +
            "        col = hz * exp(-y * 7.0) * 0.75;\n" +
            "        float ang = atan(rd.z, rd.x);\n" +
            "        float pl = pow(noise(vec3(ang * 3.0, y * 4.0, u_time * 0.12 + u_seed)), 3.0);\n" +
            "        col += u_c3 * pl * exp(-y * 2.2) * 1.3;\n" +
            "        float arco = noise(vec3(ang * 1.5, u_seed, u_time * 0.05));\n" +
            "        float loop = (1.0 - smoothstep(0.0, 0.03, abs(y - 0.14 - 0.5 * arco * arco))) * smoothstep(0.55, 0.8, arco);\n" +
            "        col += u_c3 * loop * 1.4;\n" +
            "        col += vec3(0.02, 0.005, 0.0);\n" +
            "    }\n" +
            "    return col;\n" +
            "}\n" +
            "\n" +
            "void main() {\n" +
            "    SD = vec3(u_seed * 11.0, u_seed * 7.0, u_seed * 5.0);\n" +
            "    float asp = u_res.x / u_res.y;\n" +
            "    vec2 uv = v_uv;\n" +
            "    vec3 rd = normalize(u_fwd + u_right * (uv.x * u_tanf * asp) + u_up * (uv.y * u_tanf));\n" +
            "    vec3 col;\n" +
            "    if (u_mode < 0.5) col = aerea(rd);\n" +
            "    else col = u_kind > 0.5 ? superficieEstrella(rd) : superficieGas(rd);\n" +
            "    col = col / (1.0 + col * 0.25);\n" +
            "    col = pow(col, vec3(0.92));\n" +
            "    gl_FragColor = vec4(col, 1.0);\n" +
            "}\n";

    private static final String FRAG =
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
            "precision highp float;\n" +
            "#else\n" +
            "precision mediump float;\n" +
            "#endif\n" + Esferas.RUIDO + FRAG_SRC;

    private ShaderProgram sh;
    private Mesh quad;
    private boolean fallo;

    // parámetros
    boolean superficie, estrella;
    float alt = 0.3f, seed, tiempo;
    float lon, lat, tilt = 0.4f, yaw, pitch = 0.2f;
    final float[] c1 = new float[3], c2 = new float[3], c3 = new float[3];
    final float[] sun = {0.8f, 0.25f, 0.5f};

    boolean listo() {
        if (fallo) return false;
        if (sh != null) return true;
        ShaderProgram.pedantic = false;
        ShaderProgram p = new ShaderProgram(VERT, FRAG);
        if (!p.isCompiled()) { fallo = true; Gdx.app.error("Capas", p.getLog()); p.dispose(); return false; }
        sh = p;
        quad = new Mesh(true, 4, 6, new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
        quad.setVertices(new float[]{-1, -1, 1, -1, 1, 1, -1, 1});
        quad.setIndices(new short[]{0, 1, 2, 0, 2, 3});
        return true;
    }

    void dispose() { if (sh != null) sh.dispose(); if (quad != null) quad.dispose(); sh = null; quad = null; }

    void dibujar(float W, float H, float fovDeg) {
        float tanf = (float) Math.tan(Math.toRadians(fovDeg) * 0.5);
        float fx, fy, fz, rx, ry, rz, ux, uy, uz, cx, cy, cz;
        if (superficie) {
            float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
            fx = cp * (float) Math.sin(yaw); fy = sp; fz = cp * (float) Math.cos(yaw);
            rx = fy * 0f - fz * 1f; ry = 0f; rz = fx * 1f - fy * 0f;        // f x (0,1,0)
            float rl = (float) Math.sqrt(rx * rx + rz * rz); if (rl < 1e-6f) rl = 1f;
            rx /= rl; rz /= rl;
            ux = ry * fz - rz * fy; uy = rz * fx - rx * fz; uz = rx * fy - ry * fx;   // r x f
            cx = 0f; cy = alt; cz = 0f;
        } else {
            float cl = (float) Math.cos(lat), sl = (float) Math.sin(lat), co = (float) Math.cos(lon), so = (float) Math.sin(lon);
            float upx = cl * co, upy = sl, upz = cl * so;
            float nx = -sl * co, ny = cl, nz = -sl * so;
            float ct = (float) Math.cos(tilt), st = (float) Math.sin(tilt);
            fx = -upx * ct + nx * st; fy = -upy * ct + ny * st; fz = -upz * ct + nz * st;
            ux = upx * st + nx * ct; uy = upy * st + ny * ct; uz = upz * st + nz * ct;
            rx = ny * upz - nz * upy; ry = nz * upx - nx * upz; rz = nx * upy - ny * upx;   // n x up
            cx = upx * (1f + alt); cy = upy * (1f + alt); cz = upz * (1f + alt);
        }
        Gdx.gl.glDisable(GL20.GL_BLEND);
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        sh.bind();
        sh.setUniformf("u_res", W, H);
        sh.setUniformf("u_cam", cx, cy, cz);
        sh.setUniformf("u_fwd", fx, fy, fz);
        sh.setUniformf("u_right", rx, ry, rz);
        sh.setUniformf("u_up", ux, uy, uz);
        float ang = tiempo * 0.015f;
        sh.setUniformf("u_sun", sun[0] * (float) Math.cos(ang) + sun[2] * (float) Math.sin(ang), sun[1], -sun[0] * (float) Math.sin(ang) + sun[2] * (float) Math.cos(ang));
        sh.setUniformf("u_c1", c1[0], c1[1], c1[2]);
        sh.setUniformf("u_c2", c2[0], c2[1], c2[2]);
        sh.setUniformf("u_c3", c3[0], c3[1], c3[2]);
        sh.setUniformf("u_mode", superficie ? 1f : 0f);
        sh.setUniformf("u_kind", estrella ? 1f : 0f);
        sh.setUniformf("u_seed", seed);
        sh.setUniformf("u_time", tiempo);
        sh.setUniformf("u_alt", alt);
        sh.setUniformf("u_tanf", tanf);
        quad.render(sh, GL20.GL_TRIANGLES);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }
}

