package com.lexus2026.adeux.logica;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType;
import com.badlogic.gdx.utils.Align;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Pantalla planetaria. Mapa con zoom (pellizco o botones) y desplazamiento, barra superior con menús
 * desplegables (herramientas, cámaras), panel de información, y herramientas que actúan sobre el mundo:
 * sonda, meteoritos, cometas y siembra de criaturas (apuntar tocando el mapa y lanzar).
 */
final class Planeta {
    final Adeus a;

    float cu = 0.5f, cv = 0.5f, z = 1f;     // centro (u, v hacia el norte) y zoom
    int cam = 0;                             // 0 visible, 1 térmica, 2 vida, 3 relieve
    int herr = 0;                            // 0 sonda, 1 meteorito, 2 cometa, 3 sembrar
    int tam = 1;                             // tamaño del impacto
    int menu = 0;                            // 0 ninguno, 1 herramientas, 2 cámaras
    boolean info = false, grid = false;
    Genes.Ent semilla;
    int idPlaneta = -1;
    float[] mira;                            // punto apuntado (u, v)
    String[] sonda = new String[0];
    final ArrayList<float[]> fl = new ArrayList<>();   // destellos: u, v, t, tipo
    boolean nearest;

    static final float[] TAM_MET = {1.5f, 3f, 5.5f, 9f}, TAM_COM = {1.2f, 2.2f, 3.5f, 5f};
    static final String[] TAM_NOM = {"Pequeño", "Mediano", "Grande", "Masivo"};
    static final String[] CAM_NOM = {"Visible", "Térmica", "Vida", "Relieve"};

    Planeta(Adeus a) { this.a = a; }

    // ------------------------------------------------------------------ vista del mapa
    float asp() { return a.W / a.H; }
    float zMin() { return Math.max(1f, 2f / asp()); }
    float uSpan() { return 1f / z; }
    float vSpan() { return 2f * uSpan() / asp(); }

    void clampVista() {
        z = Math.max(zMin(), Math.min(10f, z));
        float vs = vSpan();
        cu -= (float) Math.floor(cu);
        cv = vs >= 1f ? 0.5f : Math.max(vs / 2f, Math.min(1f - vs / 2f, cv));
    }

    void reiniciarVista() { cu = 0.5f; cv = 0.5f; z = zMin(); }

    void iniciar(PlanetV p) {
        idPlaneta = p.id;
        reiniciarVista();
        mira = null; sonda = new String[0]; menu = 0; fl.clear();
        if (p.gaseoso) { if (cam == 3) cam = 0; if (herr == 1 || herr == 2) herr = 0; }
    }

    void zoom(float f) { z = z / f; clampVista(); }

    void mover(float dx, float dy) {
        cu -= dx / a.W * uSpan();
        cv -= dy / a.H * vSpan();
        clampVista();
    }

    float[] aMapa(float sx, float sy) {
        float u = cu + (sx / a.W - 0.5f) * uSpan();
        float v = cv + (sy / a.H - 0.5f) * vSpan();
        u -= (float) Math.floor(u);
        return new float[]{u, v};
    }

    float[] aPantalla(float u, float v) {
        float du = u - cu;
        du -= Math.round(du);
        return new float[]{a.W / 2 + du / uSpan() * a.W, a.H / 2 + (v - cv) / vSpan() * a.H};
    }

    static int celdaX(float u) { return Math.floorMod((int) (u * Adeus.MW), Adeus.MW); }
    static int celdaY(float v) { return Math.max(0, Math.min(Adeus.MH - 1, (int) (v * Adeus.MH))); }

    float tempLocal(PlanetV p, int i, int y) {
        if (p.gaseoso) return p.T;
        boolean mar = p.liquido && p.hgt[i] < p.level;
        float dtl = Terreno.dTlat(y, p.atm);
        float alt = mar ? 0f : Math.max(0f, p.hgt[i] - (p.liquido ? p.level : 0.3f));
        return p.T + (mar ? 0.5f : 1f) * dtl - 45f * alt;
    }

    // ------------------------------------------------------------------ dibujo
    void dibujar(PlanetV p, float dr) {
        float U = a.U, W = a.W, H = a.H;
        if (p != null && p.id != idPlaneta) iniciar(p);
        a.mapa.fuente(p);
        a.mapa.camara(cam);
        Mapa.Res r = a.mapa.res();
        if (r != null && r != a.resSubido && r.id == a.planetaId) a.subir(r);
        if (p == null || a.ptex == null || a.resSubido == null || a.resSubido.id != a.planetaId) {
            a.btn("pl:volver", "Volver", W / 2 - 50 * U, 14 * U, 100 * U, 34 * U);
            return;
        }
        a.endShape();
        clampVista();
        dibujarMapa();
        capas(p, dr);
        ui(p);
    }

    void dibujarMapa() {
        float W = a.W, H = a.H;
        boolean cerca = false;
        if (cerca != nearest) {
            Texture.TextureFilter f = cerca ? Texture.TextureFilter.Nearest : Texture.TextureFilter.Linear;
            a.ptex.setFilter(f, f);
            nearest = cerca;
        }
        float us = uSpan(), vs = vSpan();
        float u0 = cu - us / 2f, u1 = cu + us / 2f;
        float vTop = 1f - (cv + vs / 2f), vBot = 1f - (cv - vs / 2f);
        a.sb.setProjectionMatrix(a.ortho);
        a.sb.begin();
        a.sb.setColor(1f, 1f, 1f, 1f);
        for (int k = (int) Math.floor(u0); k <= (int) Math.floor(u1 - 1e-5f); k++) {
            float ua = Math.max(u0, k), ub = Math.min(u1, k + 1);
            if (ub <= ua) continue;
            float x0 = (ua - u0) / us * W, x1 = (ub - u0) / us * W;
            a.sb.draw(a.ptex, x0, 0, x1 - x0, H, ua - k, vBot, ub - k, vTop);
        }
        a.sb.end();
    }

    /** Cuadrícula, destellos de impacto, retícula de apuntado y leyendas de cada cámara. */
    void capas(PlanetV p, float dr) {
        float U = a.U, W = a.W, H = a.H;
        float vs = vSpan();
        if (grid) {
            a.shape(false, ShapeType.Line);
            a.sr.setColor(1f, 1f, 1f, 0.18f);
            for (int k = 0; k < 12; k++) {
                float[] s = aPantalla(k / 12f, cv);
                if (s[0] >= 0 && s[0] <= W) a.sr.line(s[0], 0, s[0], H);
            }
            for (int k = 1; k < 6; k++) {
                float yy = H / 2 + (k / 6f - cv) / vs * H;
                if (yy >= 0 && yy <= H) a.sr.line(0, yy, W, yy);
            }
        }
        a.shape(false, ShapeType.Filled);
        for (int i = fl.size() - 1; i >= 0; i--) {
            float[] f = fl.get(i);
            f[2] += dr;
            if (f[2] > 0.9f) { fl.remove(i); continue; }
            float al = 1f - f[2] / 0.9f;
            float[] s = aPantalla(f[0], f[1]);
            if (f[3] == 0f) a.sr.setColor(1f, 0.6f, 0.2f, al * 0.7f);
            else if (f[3] == 1f) a.sr.setColor(0.5f, 0.9f, 1f, al * 0.7f);
            else a.sr.setColor(0.6f, 1f, 0.5f, al * 0.7f);
            a.sr.circle(s[0], s[1], 8 * U + f[2] * 70 * U, 24);
        }
        if (mira != null) {
            float[] s = aPantalla(mira[0], mira[1]);
            float pulso = 1f + 0.08f * (float) Math.sin(a.reloj * 6f);
            float rr = 10 * U;
            if (herr == 1 || herr == 2) {
                float size = (herr == 2 ? TAM_COM : TAM_MET)[tam];
                float rad = size * 0.035f * 1.6f;
                rr = Math.max(8 * U, rad / 6.2831855f / uSpan() * W);
            }
            a.shape(false, ShapeType.Line);
            if (herr == 1) a.sr.setColor(1f, 0.6f, 0.2f, 0.95f);
            else if (herr == 2) a.sr.setColor(0.5f, 0.9f, 1f, 0.95f);
            else if (herr == 3) a.sr.setColor(0.6f, 1f, 0.5f, 0.95f);
            else a.sr.setColor(1f, 1f, 1f, 0.95f);
            a.sr.circle(s[0], s[1], rr * pulso, 32);
            a.sr.line(s[0] - rr - 8 * U, s[1], s[0] - rr + 4 * U, s[1]);
            a.sr.line(s[0] + rr - 4 * U, s[1], s[0] + rr + 8 * U, s[1]);
            a.sr.line(s[0], s[1] - rr - 8 * U, s[0], s[1] - rr + 4 * U);
            a.sr.line(s[0], s[1] + rr - 4 * U, s[0], s[1] + rr + 8 * U);
        }
        // leyendas de cámara
        Mapa.Res r = a.resSubido;
        if (cam == 1 && r != null && r.cam == 1) {
            float bx = W - 150 * U, bw = 100 * U, by = 10 * U;
            a.shape(false, ShapeType.Filled);
            int seg = 20;
            for (int k = 0; k < seg; k++) {
                int c = Mapa.ironbow((k + 0.5f) / seg);
                a.sr.setColor(((c >>> 24) & 0xff) / 255f, ((c >>> 16) & 0xff) / 255f, ((c >>> 8) & 0xff) / 255f, 1f);
                a.sr.rect(bx + k * bw / seg, by, bw / seg + 0.5f, 8 * U);
            }
            a.txt((int) r.lo + " K", bx - 4 * U, by + 4 * U, Align.right, 0.6f, 0.9f, 0.95f, 1f, 1f);
            a.txt((int) r.hi + " K", bx + bw + 4 * U, by + 4 * U, Align.left, 0.6f, 0.9f, 0.95f, 1f, 1f);
        } else if (cam == 2) {
            a.txt("verde = vida   ·   verde claro = fauna   ·   gris = el resto", W - 10 * U, 14 * U, Align.right, 0.6f, 0.6f, 1f, 0.7f, 1f);
        } else if (cam == 3) {
            a.txt("azul = mar (más oscuro = más profundo)   ·   verde > marrón > blanco = altura", W - 10 * U, 14 * U, Align.right, 0.6f, 0.8f, 0.9f, 1f, 1f);
        }
    }

    // ------------------------------------------------------------------ interfaz
    void chevron(float x, float y, float w, float h) {
        a.shape(false, ShapeType.Filled);
        a.sr.setColor(0.4f, 0.8f, 1f, 0.9f);
        float cx = x + w - 10 * a.U, cy = y + h / 2;
        a.sr.triangle(cx - 4 * a.U, cy + 3 * a.U, cx + 4 * a.U, cy + 3 * a.U, cx, cy - 3 * a.U);
    }

    void item(String id, String txt, float x, float yTop, float w, float h, boolean activo, boolean on) {
        float y = yTop - h;
        if (on) a.btn(id, txt, x, y, w, h, activo);
        else {
            a.shape(false, ShapeType.Filled);
            a.sr.setColor(0.03f, 0.06f, 0.1f, 0.85f); a.sr.rect(x, y, w, h);
            a.txt(txt, x + w / 2, y + h / 2, Align.center, 0.9f, 0.45f, 0.5f, 0.55f, 1f);
        }
    }

    void ui(PlanetV p) {
        float U = a.U, W = a.W, H = a.H;
        boolean gas = p.gaseoso;
        if (menu != 0) a.hit("pl:cerrar", 0, 0, W, H);

        // barra superior
        a.topStrip();
        float barY = a.barY(), bh = a.barH(), gp = 5 * U;
        float infoW = 56 * U, infoX = W - 8 * U - 72 * U - gp - infoW;
        String[] ids = a.visitante ? new String[]{"pl:volver", "pl:m:cam", "pl:bestiario"} : new String[]{"pl:volver", "pl:m:herr", "pl:m:cam", "pl:bestiario", "pl:editor"};
        String[] nom = a.visitante ? new String[]{"Volver", "Cámara", "Bestiario"} : new String[]{"Volver", "Herramientas", "Cámara", "Bestiario", "Editor ADN"};
        float[] pesos = a.visitante ? new float[]{1f, 1.15f, 1.2f} : new float[]{1f, 1.5f, 1.15f, 1.2f, 1.35f};
        float tot = 0f;
        for (float q : pesos) tot += q;
        float avail = infoX - 8 * U - 6 * U - gp * (ids.length - 1);
        float x = 8 * U;
        float[] chipX = new float[ids.length], chipW = new float[ids.length];
        for (int i = 0; i < ids.length; i++) {
            float w = Math.min(112 * U, avail * pesos[i] / tot);
            chipX[i] = x; chipW[i] = w;
            boolean act = (ids[i].equals("pl:m:herr") && menu == 1) || (ids[i].equals("pl:m:cam") && menu == 2);
            a.btn(ids[i], nom[i], x, barY, w, bh, act);
            if (ids[i].equals("pl:m:herr") || ids[i].equals("pl:m:cam")) chevron(x, barY, w, bh);
            x += w + gp;
        }
        a.btn("pl:info", "Info", infoX, barY, infoW, bh, info);
        a.flechaSig(72 * U);

        // título y estado de la cámara
        a.txt(p.name + "  ·  " + p.clase + "  ·  " + (int) p.T + " K", 10 * U, H - 60 * U, Align.left, 0.8f, 0.85f, 0.95f, 1f, 1f);
        a.txt("Cámara: " + CAM_NOM[cam] + "   ·   Zoom " + String.format(Locale.US, "%.1f", z / zMin()) + "x", 10 * U, H - 72 * U, Align.left, 0.62f, 0.65f, 0.8f, 0.9f, 0.95f);

        barraComposicion(p);

        // zoom con botones
        if (!info) {
            a.btn("pl:zmas", "+", W - 40 * U, H / 2 + 6 * U, 30 * U, 30 * U);
            a.btn("pl:zmenos", "-", W - 40 * U, H / 2 - 30 * U, 30 * U, 30 * U);
        }

        if (info) panelInfo(p); else a.scrollOff.remove("info");
        contexto(p);
        if (herr == 0 && sonda.length > 0) tarjetaSonda();

        // menús desplegables (al final: se dibujan y capturan por encima de todo)
        if (menu == 1) {
            float mw = 170 * U, rh = 25 * U, yt = barY - 2 * U;
            float mx = chipX[1];
            String[][] its = {
                    {"pl:h:0", "Sonda (inspeccionar)"}, {"pl:h:1", "Meteorito"}, {"pl:h:2", "Cometa"}, {"pl:h:3", "Sembrar criatura"},
                    {"-", ""},
                    {"pl:a:met", "Lluvia de meteoritos"}, {"pl:a:com", "Lluvia de cometas"}, {"pl:a:vida", "Microbios al azar"},
                    {"pl:a:grid", grid ? "Cuadrícula: sí" : "Cuadrícula: no"}, {"pl:a:reset", "Restablecer vista"}};
            int k = 0;
            for (String[] it : its) {
                if (it[0].equals("-")) { yt -= 4 * U; continue; }
                boolean impacto = it[0].equals("pl:h:1") || it[0].equals("pl:h:2") || it[0].equals("pl:a:met") || it[0].equals("pl:a:com");
                boolean act = it[0].startsWith("pl:h:") && Integer.parseInt(it[0].substring(5)) == herr;
                item(it[0], it[1], mx, yt, mw, rh, act, !(gas && impacto));
                yt -= rh;
                k++;
            }
        } else if (menu == 2) {
            float mw = 140 * U, rh = 25 * U, yt = barY - 2 * U, mx = chipX[a.visitante ? 1 : 2];
            for (int c = 0; c < 4; c++) {
                item("pl:c:" + c, CAM_NOM[c], mx, yt, mw, rh, cam == c, !(gas && c == 3));
                yt -= rh;
            }
            if (a.visitante) {
                yt -= 4 * U;
                item("pl:a:grid", grid ? "Cuadrícula: sí" : "Cuadrícula: no", mx, yt, mw, rh, false, true);
                yt -= rh;
                item("pl:a:reset", "Restablecer vista", mx, yt, mw, rh, false, true);
            }
        }
    }

    void panelInfo(PlanetV p) {
        float U = a.U, W = a.W, H = a.H;
        float pw = 198 * U, px = W - pw - 8 * U, top = H - 50 * U, ph = 262 * U;
        a.panel(px, top - ph, pw, ph, 0.9f);
        a.hit("pl:panel", px, top - ph, pw, ph);
        float x = px + 10 * U, w = pw - 28 * U;
        boolean gas = p.gaseoso;
        a.txt(p.name, x, top - 12 * U, Align.left, 1f, 0.9f, 0.97f, 1f, 1f);
        a.txt(p.clase, x, top - 27 * U, Align.left, 0.72f, 0.65f, 0.8f, 0.95f, 0.95f);
        float zy = top - ph + 6 * U, zh = ph - 6 * U - 36 * U;
        final String[] cvl = p.civ == null ? new String[0] : p.civ;
        float off = a.scrollBegin("info", px + 4 * U, zy, pw - 8 * U, zh, (264 + 12 * cvl.length + (cvl.length > 0 ? 6 : 0)) * U);
        float y = zy + zh + off - 24 * U;
        a.medidor("Atmósfera", Adeus.atmTxt(p.atm, gas, p.tipo), gas ? 1f : p.atm / 2.5f, x, y, w, 0.5f, 0.75f, 1f);
        y -= 28 * U;
        a.medidor("Temperatura", String.format(Locale.US, "%d K (%d °C)", (int) p.T, (int) (p.T - 273.15f)),
                p.T / 800f, x, y, w, p.T > 373f ? 1f : p.T < 250f ? 0.6f : 0.4f, p.T > 373f ? 0.45f : 0.8f, p.T < 250f ? 1f : 0.45f);
        y -= 28 * U;
        a.medidor("Agua", gas ? "-" : (p.liquido ? (int) (p.water * 100) + "%" : (p.water > 0.02f ? (int) (p.water * 100) + "% (hielo/vapor)" : "Seco")),
                gas ? 0f : p.water, x, y, w, 0.3f, 0.55f, 0.95f);
        y -= 28 * U;
        a.medidor("Gravedad", String.format(Locale.US, "%.1f g", p.g), p.g / 3f, x, y, w, 0.85f, 0.7f, 0.4f);
        y -= 28 * U;
        float h = p.hab;
        a.medidor("Habitabilidad", h > 0.5f ? "Alta" : h > 0.2f ? "Media" : h > 0.03f ? "Baja" : "Nula", h, x, y, w, 1f - h, 0.4f + 0.6f * h, 0.3f);
        y -= 22 * U;
        int pl = 0, an = 0;
        for (PlanetV.Esp e : p.esp) { if (e.planta) pl++; else an++; }
        String[] ln0 = {
                String.format(Locale.US, "Masa: %.2f masas terrestres", p.me),
                String.format(Locale.US, "Día: %.0f h  ·  luz %d%%", p.dayH, (int) (p.light * 100)),
                String.format(Locale.US, "Estrella: %d K", (int) p.starT),
                "Vida: " + p.vidaTxt,
                p.edadVida > 0f ? "Desde hace " + Util.fmtAniosJuego(p.edadVida / Universo.BIO) : "Sin historia de vida",
                String.format(Locale.US, "Linajes: %d (%d plantas, %d animales)", p.esp.length, pl, an),
                String.format(Locale.US, "Gases: O2 %d%%  ·  CO2 %d%%", (int) (p.o2 * 100), (int) (p.co2 * 100)),
                "Nutrientes: " + (p.nutMar >= 0f ? "mar " + (int) (p.nutMar * 100) + "%" : "-")
                        + (p.nutTierra >= 0f ? "  ·  tierra " + (int) (p.nutTierra * 100) + "%" : ""),
                String.format(Locale.US, "Materia orgánica: %d%%", (int) (p.detritos * 100))
        };
        for (int i = 0; i < ln0.length; i++) a.txt(ln0[i], x, y - i * 12 * U, Align.left, 0.64f, 0.8f, 0.88f, 0.95f, 0.95f);
        float yc = y - (ln0.length + 0.5f) * 12 * U;
        for (int i = 0; i < cvl.length; i++) {                  // civilización / vida inteligente
            boolean tit = i == 0 && cvl.length > 1;
            if (tit) a.txt(cvl[i], x, yc - i * 12 * U, Align.left, 0.7f, 1f, 0.85f, 0.45f, 1f);
            else a.txt(cvl[i], x, yc - i * 12 * U, Align.left, 0.64f, 1f, 0.9f, 0.7f, 0.95f);
        }
        a.scrollEnd();
    }

    /** Barra siempre visible (arriba a la izquierda): aire, suelo y nutrientes del planeta. */
    void barraComposicion(PlanetV p) {
        float U = a.U, H = a.H;
        float x = 10 * U, w = 214 * U;
        a.panel(x - 4 * U, H - 150 * U, w + 8 * U, 100 * U, 0.7f);
        String pres = !p.gaseoso && p.atm >= 0.08f ? String.format(Locale.US, " (%.2f atm)", p.atm) : "";
        mezcla(Composicion.atmosfera(p), "Atmósfera" + pres, "Sin atmósfera", x, H - 96 * U, w);
        mezcla(Composicion.suelo(p), "Suelo", "sin superficie sólida", x, H - 118 * U, w);
        float y = H - 140 * U;
        float nv = Composicion.nutrientes(p);
        if (nv < 0f) {
            boolean sinSuelo = p.tipo == Universo.TIPO_GAS || p.tipo == Universo.TIPO_ENVOLTURA;
            a.txt("Nutrientes del suelo: " + (sinSuelo ? "sin superficie sólida" : "sin tierra firme"), x, y + 10 * U, Align.left, 0.55f, 0.75f, 0.85f, 0.92f, 0.95f);
            return;
        }
        a.txt("Nutrientes del suelo", x, y + 10 * U, Align.left, 0.55f, 0.85f, 0.93f, 1f, 0.95f);
        a.txt((int) (nv * 100) + "%" + (Composicion.potencial(p) ? " (potencial)" : ""), x + w, y + 10 * U, Align.right, 0.55f, 0.92f, 0.96f, 1f, 1f);
        a.shape(false, ShapeType.Filled);
        a.sr.setColor(0.15f, 0.22f, 0.32f, 0.9f); a.sr.rect(x, y, w, 6 * U);
        float k = Math.max(0f, Math.min(1f, nv));
        a.sr.setColor(0.80f - 0.40f * k, 0.40f + 0.45f * k, 0.20f + 0.10f * k, 0.95f);
        a.sr.rect(x, y, w * k, 6 * U);
    }

    void mezcla(Composicion.Mezcla m, String etq, String vacio, float x, float y, float w) {
        float U = a.U;
        if (m == null) {
            a.txt(etq + ": " + vacio, x, y + 10 * U, Align.left, 0.55f, 0.75f, 0.85f, 0.92f, 0.95f);
            return;
        }
        a.txt(etq + ":  " + m.leyenda(4), x, y + 10 * U, Align.left, 0.55f, 0.85f, 0.93f, 1f, 0.95f);
        a.shape(false, ShapeType.Filled);
        float cx = x;
        for (int i = 0; i < m.nom.size(); i++) {
            float sw = w * m.val.get(i);
            float[] c = Composicion.color(m.nom.get(i));
            a.sr.setColor(c[0], c[1], c[2], 0.95f);
            a.sr.rect(cx, y, sw, 6 * U);
            cx += sw;
        }
    }

    void tarjetaSonda() {
        float U = a.U;
        float w = 270 * U, h = (sonda.length * 12 + 12) * U, x = 70 * U, y = 8 * U;
        a.panel(x, y, w, h, 0.88f);
        for (int i = 0; i < sonda.length; i++)
            a.txt(sonda[i], x + 8 * U, y + h - 11 * U - i * 12 * U, Align.left, 0.64f, 0.88f, 0.95f, 1f, 1f);
    }

    void contexto(PlanetV p) {
        float U = a.U, W = a.W;
        if (herr == 1 || herr == 2) {
            boolean met = herr == 1;
            float bw = 66 * U, gp = 4 * U, lz = 84 * U;
            float tot = 4 * bw + 3 * gp + 8 * U + lz, x0 = (W - tot) / 2f;
            for (int k = 0; k < 4; k++) a.btn("pl:t:" + k, TAM_NOM[k], x0 + k * (bw + gp), 6 * U, bw, 34 * U, tam == k);
            a.btn("pl:lanzar", "Lanzar", x0 + 4 * (bw + gp) + 4 * U, 6 * U, lz, 34 * U, mira != null);
            String h;
            if (mira == null) h = "Toca el mapa para apuntar el " + (met ? "meteorito" : "cometa");
            else {
                float size = (met ? TAM_MET : TAM_COM)[tam];
                h = String.format(Locale.US, "Lat %.0f°  Lon %.0f°  ·  la vida muere en unos %d° de radio%s",
                        (mira[1] - 0.5f) * 180f, mira[0] * 360f - 180f, (int) (size * 3.2f), met ? "" : "  ·  trae agua");
            }
            a.txt(h, W / 2, 52 * U, Align.center, 0.72f, 1f, 0.85f, 0.6f, 1f);
        } else if (herr == 3) {
            ArrayList<Genes.Ent> L = a.best.sembrables();
            if (semilla == null || !L.contains(semilla)) semilla = L.isEmpty() ? null : L.get(0);
            if (semilla == null) return;
            float cw = 170 * U, ar = 28 * U, gp = 4 * U, lz = 84 * U;
            float tot = ar + gp + cw + gp + ar + 8 * U + lz, x0 = (W - tot) / 2f;
            a.btn("pl:semprev", "<", x0, 6 * U, ar, 34 * U);
            String nm = semilla.nombre.length() > 22 ? semilla.nombre.substring(0, 21) + "." : semilla.nombre;
            a.btn("pl:semelegir", nm, x0 + ar + gp, 6 * U, cw, 34 * U);
            a.btn("pl:semnext", ">", x0 + ar + gp + cw + gp, 6 * U, ar, 34 * U);
            a.btn("pl:sembrar", "Sembrar", x0 + ar + gp + cw + gp + ar + 8 * U, 6 * U, lz, 34 * U, mira != null);
            String av = avisoSiembra(p);
            String h = mira == null ? "Toca el mapa para elegir dónde sembrar  ·  toca el nombre para abrir el bestiario"
                    : av != null ? av : Genes.clase(Genes.toSp(semilla.g)) + ": condiciones aceptables en este punto";
            a.txt(h, W / 2, 52 * U, Align.center, 0.72f, av != null ? 1f : 0.7f, av != null ? 0.8f : 1f, av != null ? 0.45f : 0.7f, 1f);
        }
    }

    String avisoSiembra(PlanetV p) {
        if (mira == null || semilla == null || p.gaseoso) return null;
        Life.Sp s = Genes.toSp(semilla.g);
        int x = celdaX(mira[0]), y = celdaY(mira[1]), i = x + y * Adeus.MW;
        boolean mar = p.liquido && p.hgt[i] < p.level;
        float Tc = tempLocal(p, i, y);
        if (!mar && s.tierra < 0.3f) return "Aviso: aquí es tierra firme y esta criatura apenas la tolera.";
        if (mar && s.anchored && (p.level - p.hgt[i]) > 0.14f) return "Aviso: demasiado profundo para anclarse al fondo.";
        if (Math.abs(Tc - s.tOpt) > 2.2f * s.tTol)
            return String.format(Locale.US, "Aviso: aquí hay %d K y su óptimo es %d K (±%d). Probablemente muera.", (int) Tc, (int) s.tOpt, (int) s.tTol);
        return null;
    }

    // ------------------------------------------------------------------ acciones
    void sondear(PlanetV p, float u, float v) {
        int x = celdaX(u), y = celdaY(v), i = x + y * Adeus.MW;
        float lat = (v - 0.5f) * 180f, lon = u * 360f - 180f;
        ArrayList<String> l = new ArrayList<>();
        l.add(String.format(Locale.US, "Lat %.1f° %s   Lon %.1f° %s", Math.abs(lat), lat >= 0 ? "N" : "S", Math.abs(lon), lon >= 0 ? "E" : "O"));
        boolean mar = false;
        if (p.gaseoso) l.add("Capa de nubes - temperatura aprox. " + (int) p.T + " K");
        else {
            mar = p.liquido && p.hgt[i] < p.level;
            float ref = p.liquido ? p.level : 0.3f, h0 = p.hgt[i];
            l.add(mar ? String.format(Locale.US, "Mar - profundidad %d%% del relieve", (int) ((p.level - h0) * 100))
                    : String.format(Locale.US, "Tierra - altura %+d%% sobre %s", (int) ((h0 - ref) * 100), p.liquido ? "el nivel del mar" : "la referencia"));
            float Tc = tempLocal(p, i, y);
            l.add(String.format(Locale.US, "Temperatura local %d K (%d °C)", (int) Tc, (int) (Tc - 273.15f)));
        }
        if (p.plank != null) {
            int pk = (p.plank[i] & 0xff) * 100 / 255, bt = (p.bent[i] & 0xff) * 100 / 255, fl = (p.flora[i] & 0xff) * 100 / 255;
            int fa = (p.fauna[i] & 0xff) * 100 / 255, mi = (p.micro[i] & 0xff) * 100 / 255;
            if (p.gaseoso) l.add(String.format(Locale.US, "Microbios %d%%  ·  fauna %d%%", pk + mi, fa));
            else if (mar) l.add(String.format(Locale.US, "Plancton %d%%  ·  algas %d%%  ·  microbios %d%%", pk, bt, mi));
            else l.add(String.format(Locale.US, "Flora %d%%  ·  microbios %d%%", fl, mi));
            if (!p.gaseoso && fa > 0) l.add(String.format(Locale.US, "Fauna %d%%", fa));
        } else l.add("Sin vida en este planeta");
        sonda = l.toArray(new String[0]);
    }

    void tap(float x, float y) {
        PlanetV p = a.pv;
        if (p == null) return;
        float[] m = aMapa(x, y);
        if (m[1] < 0f || m[1] > 1f) return;
        mira = m;
        if (herr == 0) sondear(p, m[0], m[1]);
    }

    void lanzar(PlanetV p) {
        if (mira == null || p.gaseoso) return;
        boolean cometa = herr == 2;
        float size = (cometa ? TAM_COM : TAM_MET)[tam];
        a.sim.impacto(p.id, mira[0], mira[1], size, cometa);
        fl.add(new float[]{mira[0], mira[1], 0f, cometa ? 1f : 0f});
    }

    void sembrarAqui(PlanetV p) {
        if (mira == null || semilla == null) return;
        a.sim.sembrarCriatura(p.id, Genes.rasgos(semilla.g), mira[0], mira[1]);
        fl.add(new float[]{mira[0], mira[1], 0f, 2f});
    }

    void lluvia(PlanetV p, boolean cometa) {
        if (p.gaseoso) return;
        int n = cometa ? 3 : 6;
        for (int i = 0; i < n; i++) {
            float u = a.rnd.nextFloat(), v = 0.08f + 0.84f * a.rnd.nextFloat();
            float size = cometa ? 1.2f + a.rnd.nextFloat() * 1.8f : 1.5f + a.rnd.nextFloat() * a.rnd.nextFloat() * 5f;
            a.sim.impacto(p.id, u, v, size, cometa);
            fl.add(new float[]{u, v, 0f, cometa ? 1f : 0f});
        }
    }

    void microbios(PlanetV p) {
        a.sim.sembrar(p.id);
        for (int i = 0; i < 4; i++) fl.add(new float[]{a.rnd.nextFloat(), 0.15f + 0.7f * a.rnd.nextFloat(), 0f, 2f});
    }

    /** Cierra los menús abiertos. Devuelve true si había algo que cerrar. */
    boolean cerrarMenus() {
        if (menu != 0) { menu = 0; return true; }
        if (info) { info = false; return true; }
        return false;
    }

    static boolean permitidoVisitante(String id) {
        if (id.startsWith("pl:c:")) return true;
        switch (id) {
            case "pl:cerrar": case "pl:panel": case "pl:volver": case "pl:m:cam": case "pl:info": case "pl:bestiario":
            case "pl:zmas": case "pl:zmenos": case "pl:a:grid": case "pl:a:reset":
                return true;
            default: return false;
        }
    }

    void onHit(String id, float x, float y, boolean down) {
        if (!down) return;
        if (a.visitante && !permitidoVisitante(id)) return;
        PlanetV p = a.pv;
        if (id.startsWith("pl:h:")) { herr = Integer.parseInt(id.substring(5)); menu = 0; return; }
        if (id.startsWith("pl:c:")) { cam = Integer.parseInt(id.substring(5)); menu = 0; return; }
        if (id.startsWith("pl:t:")) { tam = Integer.parseInt(id.substring(5)); return; }
        switch (id) {
            case "pl:cerrar": menu = 0; break;
            case "pl:panel": break;
            case "pl:volver": menu = 0; a.salirPlaneta(); break;
            case "pl:m:herr": menu = menu == 1 ? 0 : 1; break;
            case "pl:m:cam": menu = menu == 2 ? 0 : 2; break;
            case "pl:info": info = !info; menu = 0; break;
            case "pl:bestiario": menu = 0; a.lab.abrirBestiario(); break;
            case "pl:editor": menu = 0; a.lab.onHit("lab:editor", x, y, true); break;
            case "pl:zmas": zoom(1f / 1.5f); break;
            case "pl:zmenos": zoom(1.5f); break;
            case "pl:lanzar": if (p != null) lanzar(p); break;
            case "pl:sembrar": if (p != null) sembrarAqui(p); break;
            case "pl:semelegir": a.lab.tab = 0; a.lab.abrirBestiario(); break;
            case "pl:semprev": case "pl:semnext": {
                ArrayList<Genes.Ent> L = a.best.sembrables();
                if (L.isEmpty()) break;
                int k = Math.max(0, L.indexOf(semilla));
                k = (k + (id.equals("pl:semnext") ? 1 : L.size() - 1)) % L.size();
                semilla = L.get(k);
                break;
            }
            case "pl:a:met": menu = 0; if (p != null) lluvia(p, false); break;
            case "pl:a:com": menu = 0; if (p != null) lluvia(p, true); break;
            case "pl:a:vida": menu = 0; if (p != null) microbios(p); break;
            case "pl:a:grid": grid = !grid; menu = 0; break;
            case "pl:a:reset": reiniciarVista(); menu = 0; break;
        }
    }
}
