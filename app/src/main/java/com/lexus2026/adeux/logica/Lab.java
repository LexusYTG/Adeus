package com.lexus2026.adeux.logica;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType;
import com.badlogic.gdx.utils.Align;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Bestiario y editor genético. Solo interfaz (hilo de render). El jugador arma un genoma con clics:
 * elige una proteína del catálogo y toca un hueco de la hélice de ADN; toca una proteína ya colocada para quitarla.
 * A la izquierda se ve la criatura tal como queda.
 */
final class Lab {
    final Adeus a;

    // bestiario
    int tab = 0, selB = 0;
    float scrollB;
    float lx, ly, lw, lh;                    // rectángulo de la lista (para tocar y desplazar)
    static final float ROW = 40f;

    // editor
    Genes.Ent edit, origen;
    Adeus.Vista volverA = Adeus.Vista.PLANETA;
    int selProt = -1, selSlot = -1, catSel = 0;
    int slotOff = 0;
    static final int VIS = 12;      // huecos del genoma visibles a la vez en la hélice
    volatile String nombrePend;
    String msg = "";
    float msgT, t;

    Lab(Adeus a) { this.a = a; }

    PlanetV planetaActual() {
        PlanetV p = a.sim.plan();
        return p != null && p.id == a.planetaId ? p : null;
    }

    void aviso(String m) { msg = m; msgT = 2.6f; }

    // ------------------------------------------------------------------ navegación
    void abrirBestiario() {
        if (a.visitante) tab = 2;
        a.vista = Adeus.Vista.BESTIARIO;
        scrollB = 0f;
    }

    void abrirEditor(Genes.Ent e, Genes.Ent orig, Adeus.Vista desde) {
        edit = e; origen = orig; volverA = desde;
        selProt = -1; selSlot = -1; slotOff = 0;
        a.vista = Adeus.Vista.GENETICA;
    }

    void editorNuevo(Adeus.Vista desde) {
        Genes.Ent e = new Genes.Ent();
        e.nombre = "Criatura nueva";
        abrirEditor(e, null, desde);
        renombrar();
    }

    void atras() {
        if (a.vista == Adeus.Vista.GENETICA) a.vista = volverA;
        else a.vista = Adeus.Vista.PLANETA;
    }

    void renombrar() {
        if (edit == null) return;
        Gdx.input.getTextInput(new Input.TextInputListener() {
            @Override public void input(String text) {
                String n = text == null ? "" : text.trim();
                if (!n.isEmpty()) nombrePend = n.length() > 24 ? n.substring(0, 24) : n;
            }
            @Override public void canceled() {}
        }, "Nombre de la criatura", edit.nombre == null ? "" : edit.nombre, "");
    }

    void guardar() {
        if (edit == null) return;
        String n = edit.nombre == null || edit.nombre.trim().isEmpty() ? "Criatura " + (a.best.mias.size() + 1) : edit.nombre.trim();
        edit.nombre = n;
        if (origen != null && a.best.mias.contains(origen)) { origen.nombre = n; origen.g = edit.g.clone(); }
        else { Genes.Ent e = edit.copia(); e.nombre = n; a.best.mias.add(e); origen = e; }
        a.best.guardar();
        aviso("Guardada en Mis criaturas");
    }

    void sembrarEsta(Genes.Ent e) {
        if (e == null) return;
        a.pl.semilla = e;
        a.pl.herr = 3;
        a.pl.menu = 0;
        a.sub = Adeus.SubVista.PLANETARIA;
        a.vista = Adeus.Vista.PLANETA;
    }

    // ------------------------------------------------------------------ eventos
    void onHit(String id, float x, float y, boolean down) {
        if (!down) return;
        if (a.visitante && !id.equals("lab:atras")) return;
        if (id.startsWith("lab:slot:")) { slot(Integer.parseInt(id.substring(9))); return; }
        if (id.startsWith("lab:prot:")) {
            int p = Integer.parseInt(id.substring(9));
            selProt = selProt == p ? -1 : p;
            if (selSlot >= 0 && selProt >= 0 && edit != null) { edit.g[selSlot] = selProt; selSlot = -1; }
            return;
        }
        if (id.startsWith("lab:cat:")) { catSel = Integer.parseInt(id.substring(8)); return; }
        if (id.startsWith("lab:tab:")) { tab = Integer.parseInt(id.substring(8)); selB = 0; scrollB = 0f; return; }
        switch (id) {
            case "lab:atras": atras(); break;
            case "lab:nombre": renombrar(); break;
            case "lab:gup": slotOff = Math.max(0, slotOff - 6); break;
            case "lab:gdown": slotOff = Math.min(Genes.SLOTS - VIS, slotOff + 6); break;
            case "lab:guardar": guardar(); break;
            case "lab:nuevo": editorNuevo(a.vista == Adeus.Vista.GENETICA ? volverA : Adeus.Vista.BESTIARIO); break;
            case "lab:bestiario": abrirBestiario(); break;
            case "lab:editor": if (edit == null) editorNuevo(Adeus.Vista.PLANETA); else abrirEditor(edit, origen, Adeus.Vista.PLANETA); break;
            case "lab:copiar": { Genes.Ent e = seleccionada(); if (e != null) { Genes.Ent c = e.copia(); c.nombre = e.nombre + " (copia)"; abrirEditor(c, null, Adeus.Vista.BESTIARIO); } break; }
            case "lab:editar": { Genes.Ent e = seleccionada(); if (e != null) abrirEditor(e.copia(), e, Adeus.Vista.BESTIARIO); break; }
            case "lab:eliminar": {
                Genes.Ent e = seleccionada();
                if (e != null && !e.base) { a.best.mias.remove(e); a.best.guardar(); selB = Math.max(0, selB - 1); }
                break;
            }
            case "lab:sembrar": sembrarEsta(seleccionada()); break;
        }
    }

    void slot(int k) {
        if (edit == null || k < 0 || k >= Genes.SLOTS) return;
        if (selProt >= 0) { edit.g[k] = selProt; selSlot = -1; }
        else if (edit.g[k] >= 0) { edit.g[k] = -1; selSlot = -1; }
        else selSlot = selSlot == k ? -1 : k;
    }

    Genes.Ent seleccionada() {
        ArrayList<Genes.Ent> l = tab == 0 ? a.best.base : a.best.mias;
        if (tab > 1 || selB < 0 || selB >= l.size()) return null;
        return l.get(selB);
    }

    void tap(float x, float y) {
        if (a.vista != Adeus.Vista.BESTIARIO) return;
        if (x < lx || x > lx + lw || y < ly || y > ly + lh) return;
        int idx = (int) Math.floor((ly + lh + scrollB - y) / (ROW * a.U));
        if (idx >= 0 && idx < cuenta(planetaActual())) selB = idx;
    }

    void mover(float x, float y, float dy) {
        if (a.vista != Adeus.Vista.BESTIARIO) return;
        if (x >= lx && x <= lx + lw && y >= ly && y <= ly + lh) scrollB = Math.max(0f, scrollB + dy);
    }

    int cuenta(PlanetV p) {
        return tab == 0 ? a.best.base.size() : tab == 1 ? a.best.mias.size() : (p == null ? 0 : p.esp.length);
    }

    // ------------------------------------------------------------------ utilidades de dibujo
    void tdir(String s, float x, float y, float sc, float r, float g, float b, float maxW) {
        a.font.getData().setScale(sc * a.U * 0.85f);
        a.font.setColor(r, g, b, 1f);
        a.font.draw(a.sb, s, x, y, 0, s.length(), maxW, Align.left, false, "..");
    }

    void cabecera(String titulo) {
        a.topBar(titulo);
        a.btn("lab:atras", "< Atrás", 8 * a.U, a.barY(), 76 * a.U, a.barH());
    }

    void marco(float x, float y, float w, float h) { this.a.panel(x, y, w, h, 0.84f); }

    // ------------------------------------------------------------------ BESTIARIO
    void dibujaBestiario(float dr) {
        float U = a.U, W = a.W, H = a.H;
        PlanetV p = planetaActual();
        cabecera(null);
        if (a.visitante) tab = 2;
        String[] tn = {"Base", "Mías", "En el planeta"};
        float tw = 92 * U;
        if (!a.visitante) {
            for (int k = 0; k < 3; k++) a.btn("lab:tab:" + k, tn[k], 92 * U + k * (tw + 6 * U), a.barY(), tw, a.barH(), tab == k);
            a.btn("lab:nuevo", "Nuevo ADN", W - 112 * U, a.barY(), 104 * U, a.barH());
        }

        lx = 8 * U; ly = 8 * U; lw = W * 0.42f; lh = H - 8 * U - 52 * U;
        marco(lx, ly, lw, lh);
        int n = cuenta(p);
        float rowH = ROW * U;
        float maxS = Math.max(0f, n * rowH - lh);
        if (scrollB > maxS) scrollB = maxS;
        if (selB >= n) selB = Math.max(0, n - 1);

        if (n == 0) {
            a.txt(tab == 1 ? "Aún no creaste ninguna criatura. Usa Nuevo ADN."
                    : tab == 2 ? "Este planeta no tiene vida (o aún no se cargó)." : "—",
                    lx + lw / 2, ly + lh / 2, Align.center, 0.8f, 0.6f, 0.7f, 0.8f, 0.9f);
        } else {
            a.endShape();
            Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
            Gdx.gl.glScissor((int) lx, (int) ly, (int) lw, (int) lh);
            a.shape(false, ShapeType.Filled);
            for (int i = 0; i < n; i++) {
                float yt = ly + lh + scrollB - i * rowH, yb = yt - rowH;
                if (yb > ly + lh || yt < ly) continue;
                if (i == selB) { a.sr.setColor(0.10f, 0.28f, 0.34f, 0.9f); a.sr.rect(lx + 2 * U, yb + 1 * U, lw - 4 * U, rowH - 2 * U); }
                float hue = hueDe(p, i);
                float[] c = Util.hsv(hue, 0.7f, 0.75f);
                a.sr.setColor(c[0], c[1], c[2], 1f);
                a.sr.circle(lx + 16 * U, yb + rowH / 2, 7 * U, 14);
            }
            a.endShape();
            a.sb.setProjectionMatrix(a.ortho);
            a.sb.begin();
            for (int i = 0; i < n; i++) {
                float yt = ly + lh + scrollB - i * rowH;
                if (yt - rowH > ly + lh || yt < ly) continue;
                tdir(nombreDe(p, i), lx + 32 * U, yt - 9 * U, 0.85f, 0.93f, 0.97f, 1f, lw - 40 * U);
                tdir(subDe(p, i), lx + 32 * U, yt - 24 * U, 0.6f, 0.6f, 0.72f, 0.82f, lw - 40 * U);
            }
            a.sb.end();
            Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        }

        // detalle
        float dx = lx + lw + 8 * U, dw = W - dx - 8 * U, dy = 8 * U, dh = lh;
        marco(dx, dy, dw, dh);
        if (n > 0) detalle(p, dx, dy, dw, dh);
    }

    float hueDe(PlanetV p, int i) {
        if (tab == 2) return p.esp[i].hue;
        ArrayList<Genes.Ent> l = tab == 0 ? a.best.base : a.best.mias;
        return Genes.toSp(l.get(i).g).hue;
    }

    String nombreDe(PlanetV p, int i) {
        if (tab == 2) return p.esp[i].nombre;
        return (tab == 0 ? a.best.base : a.best.mias).get(i).nombre;
    }

    String subDe(PlanetV p, int i) {
        if (tab == 2) return String.format(Locale.US, "Biomasa %.1f%%", (p.esp[i].bioMar + p.esp[i].bioTierra) / Life.N * 100f);
        Genes.Ent e = (tab == 0 ? a.best.base : a.best.mias).get(i);
        return Genes.clase(Genes.toSp(e.g)) + "  ·  " + Genes.usadas(e.g) + " proteínas";
    }

    void detalle(PlanetV p, float dx, float dy, float dw, float dh) {
        float U = a.U;
        float cx = dx + dw / 2, S = Math.min(dw * 0.30f, 62 * U);
        float cy = dy + dh - 14 * U - S - 4 * U;
        if (tab == 2) {
            PlanetV.Esp e = p.esp[selB];
            Criatura.dibujar(a, Criatura.spDe(e), Criatura.genomaDe(e), cx, cy, S, t);
            a.txt(e.nombre, cx, cy - S - 14 * U, Align.center, 1f, 0.95f, 0.98f, 1f, 1f);
            a.txt(e.detalle, cx, cy - S - 30 * U, Align.center, 0.62f, 0.7f, 0.85f, 0.95f, 0.95f);
            a.txt("Hábitat: " + (e.marino && e.terrestre ? "mar y tierra" : e.marino ? "mar" : "tierra")
                    + "  ·  " + (e.planta ? "planta/alga" : "animal"), cx, cy - S - 46 * U, Align.center, 0.7f, 0.7f, 0.85f, 0.95f, 0.95f);
            a.txt("Linaje real de la simulación (solo lectura)", cx, dy + 14 * U, Align.center, 0.6f, 0.55f, 0.65f, 0.75f, 0.9f);
            return;
        }
        Genes.Ent e = seleccionada();
        if (e == null) return;
        Life.Sp s = Genes.toSp(e.g);
        Criatura.dibujar(a, s, e.g, cx, cy, S, t);
        a.txt(e.nombre, cx, cy - S - 14 * U, Align.center, 1f, 0.95f, 0.98f, 1f, 1f);
        a.txt(Genes.clase(s) + (e.base ? "  ·  base" : "  ·  tuya"), cx, cy - S - 29 * U, Align.center, 0.72f, 0.7f, 0.9f, 1f, 0.95f);
        float y = cy - S - 46 * U;
        String[] ln = {
                String.format(Locale.US, "Temperatura óptima %d K (±%d)", (int) s.tOpt, (int) s.tTol),
                String.format(Locale.US, "Complejidad %d%%  ·  Crecimiento %.2f", (int) (s.c * 100), s.r),
                String.format(Locale.US, "Movilidad %d%%  ·  Tolera la tierra %d%%", (int) (s.mov * 100), (int) (s.tierra * 100)),
                "Energía: " + (s.hetero ? "depreda a otros" : s.photo > 0.5f ? "luz" : s.photo > 0.1f ? "luz y roca" : "roca")
        };
        for (int i = 0; i < ln.length; i++) a.txt(ln[i], dx + 14 * U, y - i * 13 * U, Align.left, 0.68f, 0.78f, 0.88f, 0.95f, 0.95f);

        float bw = 96 * U, bh = 28 * U, by = dy + 8 * U;
        if (e.base) {
            a.btn("lab:copiar", "Copiar y editar", dx + 8 * U, by, 112 * U, bh);
            a.btn("lab:sembrar", "Sembrar", dx + 126 * U, by, bw, bh);
        } else {
            a.btn("lab:editar", "Editar", dx + 8 * U, by, bw, bh);
            a.btn("lab:sembrar", "Sembrar", dx + 8 * U + (bw + 6 * U), by, bw, bh);
            a.btn("lab:eliminar", "Eliminar", dx + 8 * U + 2 * (bw + 6 * U), by, bw, bh);
        }
    }

    // ------------------------------------------------------------------ EDITOR GENÉTICO
    void dibujaEditor(float dr) {
        t += dr;
        if (msgT > 0f) msgT -= dr;
        float U = a.U, W = a.W, H = a.H;
        if (edit == null) { editorNuevo(Adeus.Vista.PLANETA); }
        String pn = nombrePend;
        if (pn != null) { nombrePend = null; edit.nombre = pn; }
        Life.Sp s = Genes.toSp(edit.g);

        cabecera("Editor genético");

        // ---- izquierda: la criatura
        float x0 = 8 * U, x1 = W / 2 - 6 * U, lwid = x1 - x0;
        float prevH = 128 * U, prevY = H - 52 * U - prevH;
        marco(x0, prevY, lwid, prevH);
        float S = Math.min(66 * U, lwid / 2 - 8 * U);
        Criatura.dibujar(a, s, edit.g, x0 + lwid / 2, prevY + prevH / 2, S, t);
        a.hit("lab:nombre", x0, prevY - 26 * U, lwid, 26 * U);
        String nm = edit.nombre == null ? "" : edit.nombre;
        a.shape(false, ShapeType.Filled);
        a.sr.setColor(0.06f, 0.12f, 0.18f, 0.9f); a.sr.rect(x0 + 4 * U, prevY - 25 * U, lwid - 8 * U, 21 * U);
        a.shape(false, ShapeType.Line);
        a.sr.setColor(1f, 0.85f, 0.4f, 0.9f); a.sr.rect(x0 + 4 * U, prevY - 25 * U, lwid - 8 * U, 21 * U);
        a.txt(nm.trim().isEmpty() ? "Toca aquí para ponerle nombre" : nm + "   [editar]", x0 + lwid / 2, prevY - 14 * U, Align.center, 0.9f, 0.95f, 0.98f, 1f, 1f);
        a.txt(Genes.clase(s) + "  ·  " + Genes.usadas(edit.g) + "/" + Genes.SLOTS + " proteínas", x0 + lwid / 2, prevY - 36 * U, Align.center, 0.72f, 0.7f, 0.9f, 1f, 0.95f);

        float bw = (lwid - 12 * U) / 2f, by = prevY - 60 * U;
        a.medidor("Temp. óptima", (int) s.tOpt + " K", (s.tOpt - 150f) / 450f, x0, by, bw, 1f, 0.55f, 0.35f);
        a.medidor("Tolerancia", "±" + (int) s.tTol + " K", s.tTol / 70f, x0 + bw + 12 * U, by, bw, 0.9f, 0.8f, 0.4f);
        a.medidor("Complejidad", (int) (s.c * 100) + "%", s.c, x0, by - 26 * U, bw, 0.9f, 0.5f, 0.9f);
        a.medidor("Crecimiento", String.format(Locale.US, "%.2f", s.r), s.r / 0.45f, x0 + bw + 12 * U, by - 26 * U, bw, 0.4f, 0.9f, 0.5f);
        a.medidor("Movilidad", (int) (s.mov * 100) + "%", s.mov / 0.8f, x0, by - 52 * U, bw, 0.4f, 0.7f, 1f);
        a.medidor("Tierra firme", (int) (s.tierra * 100) + "%", s.tierra, x0 + bw + 12 * U, by - 52 * U, bw, 0.7f, 0.6f, 0.4f);
        ArrayList<String> av = Genes.avisos(edit.g, s);
        for (int i = 0; i < av.size() && i < 2; i++)
            a.txt(av.get(i), x0 + 2 * U, by - 70 * U - i * 11 * U, Align.left, 0.6f, 1f, 0.85f, 0.5f, 1f);

        // ---- derecha: la pantallita del ADN
        float fx = W / 2 + 2 * U, fy = 46 * U, fw = W / 2 - 10 * U, fh = H - 46 * U - 52 * U;
        marco(fx, fy, fw, fh);
        a.shape(false, ShapeType.Filled);
        a.sr.setColor(0.2f, 0.6f, 0.7f, 0.05f);
        for (float yy = fy + 3 * U; yy < fy + fh; yy += 6 * U) a.sr.rect(fx, yy, fw, 1.5f * U);
        helice(fx, fy, fw, fh);
        paleta(fx, fy, fw, fh);

        // ---- botones
        float bb = 96 * U, gp = 8 * U, tot = 4 * bb + 3 * gp, bx = (W - tot) / 2f;
        a.btn("lab:guardar", "Guardar", bx, 6 * U, bb, 34 * U);
        a.btn("lab:nuevo", "Nuevo", bx + bb + gp, 6 * U, bb, 34 * U);
        a.btn("lab:bestiario", "Bestiario", bx + 2 * (bb + gp), 6 * U, bb, 34 * U);
        a.btn("lab:atras", "Listo", bx + 3 * (bb + gp), 6 * U, bb, 34 * U);
        if (msgT > 0f) a.txt(msg, W / 2, 44 * U, Align.center, 0.85f, 0.6f, 1f, 0.7f, Math.min(1f, msgT));
    }

    void helice(float fx, float fy, float fw, float fh) {
        float U = a.U;
        float hxC = fx + 66 * U, A = 36 * U;
        float y0 = fy + fh - 24 * U, y1 = fy + 14 * U;
        int n = 74;
        a.shape(false, ShapeType.Filled);
        a.txt("ADN  genes " + (slotOff + 1) + "-" + (slotOff + VIS) + " de " + Genes.SLOTS, fx + 8 * U, fy + fh - 10 * U, Align.left, 0.6f, 0.5f, 0.9f, 1f, 0.9f);
        // peldaños
        for (int i = 0; i < n; i += 3) {
            float yy = y1 + i * (y0 - y1) / n, ph = t * 1.2f + i * 0.35f;
            float sx = (float) Math.sin(ph) * A;
            a.sr.setColor(0.4f, 0.7f, 0.9f, 0.22f);
            a.sr.rectLine(hxC + sx, yy, hxC - sx, yy, 1.4f * U);
        }
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < n; i++) {
                float yy = y1 + i * (y0 - y1) / n, ph = t * 1.2f + i * 0.35f;
                float sx = (float) Math.sin(ph) * A, z = (float) Math.cos(ph);
                if ((pass == 0) != (z < 0f)) continue;
                float r = pass == 0 ? 2.2f * U : 3.2f * U, al = pass == 0 ? 0.5f : 1f;
                a.sr.setColor(0.35f, 0.65f, 1f, al); a.sr.circle(hxC + sx, yy, r, 8);
                a.sr.setColor(1f, 0.5f, 0.7f, al); a.sr.circle(hxC - sx, yy, r, 8);
            }
        }
        // huecos para las proteínas
        for (int k = slotOff; k < Math.min(Genes.SLOTS, slotOff + VIS); k++) {
            float yk = y0 - (k - slotOff + 0.5f) * (y0 - y1) / VIS;
            int id = edit.g[k];
            a.hit("lab:slot:" + k, hxC - A - 10 * U, yk - 10 * U, 2 * A + 20 * U, 20 * U);
            boolean sel = selSlot == k;
            if (id >= 0) {
                float[] c = Genes.CATCOL[Genes.PROT[id].cat];
                a.sr.setColor(1f, 1f, 1f, 0.9f); a.sr.rect(hxC - 31 * U, yk - 8.5f * U, 62 * U, 17 * U);
                a.sr.setColor(c[0], c[1], c[2], 1f); a.sr.rect(hxC - 30 * U, yk - 7.5f * U, 60 * U, 15 * U);
            } else {
                if (sel) { a.sr.setColor(1f, 0.85f, 0.4f, 1f); a.sr.circle(hxC, yk, 9 * U, 16); }
                a.sr.setColor(0.10f, 0.20f, 0.26f, 0.95f); a.sr.circle(hxC, yk, 7 * U, 16);
                a.sr.setColor(0.4f, 0.8f, 1f, 0.6f); a.sr.circle(hxC, yk, 2 * U, 8);
            }
            a.txt("" + (k + 1), hxC - A - 12 * U, yk, Align.right, 0.55f, 0.5f, 0.7f, 0.8f, 0.8f);
        }
        a.shape(false, ShapeType.Filled);
        for (int k = slotOff; k < Math.min(Genes.SLOTS, slotOff + VIS); k++) {
            int id = edit.g[k];
            if (id < 0) continue;
            float yk = y0 - (k - slotOff + 0.5f) * (y0 - y1) / VIS;
            String nm = Genes.PROT[id].nombre;
            if (nm.length() > 11) nm = nm.substring(0, 10) + ".";
            a.txt(nm, hxC, yk, Align.center, 0.58f, 0.04f, 0.06f, 0.08f, 1f);
        }
        float bx = hxC + A + 14 * U;
        a.btn("lab:gup", "^", bx, y0 - 20 * U, 22 * U, 22 * U, slotOff > 0);
        a.btn("lab:gdown", "v", bx, y1, 22 * U, 22 * U, slotOff < Genes.SLOTS - VIS);
    }

    void paleta(float fx, float fy, float fw, float fh) {
        float U = a.U;
        float px = fx + 138 * U, pw = fw - 146 * U;
        float cw = (pw - 8 * U) / 3f, ch = 21 * U;
        for (int k = 0; k < Genes.CATEG.length; k++) {
            float cx = px + (k % 3) * (cw + 4 * U);
            float cyy = fy + fh - 8 * U - ch - (k / 3) * (ch + 4 * U);
            a.btn("lab:cat:" + k, Genes.CATEG[k], cx, cyy, cw, ch, catSel == k);
        }
        float yTop = fy + fh - 8 * U - 2 * (ch + 4 * U) - 4 * U;
        int cnt = 0;
        for (Genes.Prot q : Genes.PROT) if (q.cat == catSel) cnt++;
        float rowH = Math.min(21 * U, (yTop - (fy + 44 * U)) / Math.max(1, cnt));
        int fila = 0;
        for (int id = 0; id < Genes.PROT.length; id++) {
            Genes.Prot p = Genes.PROT[id];
            if (p.cat != catSel) continue;
            float yb = yTop - (fila + 1) * rowH;
            a.hit("lab:prot:" + id, px, yb, pw, rowH - 2 * U);
            a.shape(false, ShapeType.Filled);
            if (selProt == id) a.sr.setColor(0.18f, 0.34f, 0.40f, 0.95f); else a.sr.setColor(0.06f, 0.12f, 0.18f, 0.85f);
            a.sr.rect(px, yb, pw, rowH - 2 * U);
            float[] c = Genes.CATCOL[p.cat];
            a.sr.setColor(c[0], c[1], c[2], 1f); a.sr.rect(px, yb, 4 * U, rowH - 2 * U);
            if (selProt == id) { a.shape(false, ShapeType.Line); a.sr.setColor(1f, 0.85f, 0.4f, 0.95f); a.sr.rect(px, yb, pw, rowH - 2 * U); }
            a.txt(p.nombre, px + 9 * U, yb + (rowH - 2 * U) / 2, Align.left, 0.72f, 0.92f, 0.96f, 1f, 1f);
            a.txt(p.resumen(), px + pw - 4 * U, yb + (rowH - 2 * U) / 2, Align.right, 0.5f, 0.65f, 0.78f, 0.88f, 0.95f);
            fila++;
        }
        float dy = fy + 6 * U;
        if (selProt >= 0) {
            Genes.Prot p = Genes.PROT[selProt];
            float[] c = Genes.CATCOL[p.cat];
            a.txt(p.nombre, px, dy + 32 * U, Align.left, 0.78f, c[0], c[1], c[2], 1f);
            a.txt(p.desc, px, dy + 19 * U, Align.left, 0.58f, 0.8f, 0.88f, 0.95f, 1f);
            a.txt(selSlot >= 0 ? "Toca de nuevo una proteína para ponerla en el hueco " + (selSlot + 1) : "Ahora toca un hueco de la hélice para colocarla",
                    px, dy + 7 * U, Align.left, 0.55f, 1f, 0.85f, 0.5f, 1f);
        } else {
            a.txt("Elige una proteína y toca un hueco de la hélice.", px, dy + 22 * U, Align.left, 0.58f, 0.7f, 0.82f, 0.92f, 0.95f);
            a.txt("Toca una ya colocada para quitarla.", px, dy + 9 * U, Align.left, 0.58f, 0.7f, 0.82f, 0.92f, 0.95f);
        }
    }
}
