package com.lexus2026.adeux.logica;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType;
import com.badlogic.gdx.utils.Align;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

final class PanelDepur {
    private static final String[] TABS = {"Gral", "Hilos", "Sist", "Mem", "Vida"};
    private static final float[][] COL = {{0.85f, 0.93f, 1f}, {1f, 0.85f, 0.35f}, {1f, 0.45f, 0.4f}, {0.5f, 1f, 0.6f}, {0.45f, 0.85f, 1f}};

    private static final class Ln {
        int t, c, gn;
        String a = "", b = "", sub = "";
        float f = -1f, gmax = 1f;
        float[] g, refs;
    }

    private final Adeus a;
    boolean abierto;
    int cLabels, cHits;
    private float px = -1f, py = -1f, gx, gy, tBuild = -10f;
    private int tab;
    private boolean porCat = true;
    private ArrayList<Ln> L;

    PanelDepur(Adeus a) { this.a = a; }

    void abrir() {
        abierto = true;
        Depur.activar(true);
        L = null;
    }

    void cerrar() {
        abierto = false;
        Depur.activar(false);
    }

    void onHit(String id, float x, float y, boolean down) {
        switch (id) {
            case "dbg:tab": if (down) { if (abierto) cerrar(); else abrir(); } return;
            case "dbg:x": if (down) cerrar(); return;
            case "dbg:mov":
                if (down) { gx = x - px; gy = y - py; }
                else { px = x - gx; py = y - gy; }
                return;
            case "dbg:m0": if (down) { porCat = true; L = null; } return;
            case "dbg:m1": if (down) { porCat = false; L = null; } return;
            case "dbg:cuerpo": return;
            default:
                if (down && id.length() == 6 && id.startsWith("dbg:t")) { tab = id.charAt(5) - '0'; L = null; }
        }
    }

    void dibujar() {
        float U = a.U, W = a.W, H = a.H;
        float bw = 34 * U, bh = 44 * U, bx = 64 * U, by = H / 2f - bh / 2f;
        if (abierto) ventana(U, W, H, bx + bw);
        a.btn("dbg:tab", "DBG", bx, by, bw, bh, abierto);
    }

    private void ventana(float U, float W, float H, float xMin) {
        float pw = Math.min(W - 8 * U, 300 * U), ph = Math.min(H - 60 * U, 292 * U);
        if (px < -0.5f) { px = Math.min(xMin + 6 * U, W - pw - 4 * U); py = (H - ph) / 2f; }
        px = Math.max(0f, Math.min(W - pw, px));
        py = Math.max(0f, Math.min(H - ph, py));
        float rh = 10.5f * U;
        float ty = py + ph - 17 * U;
        if (L == null || a.reloj - tBuild > 0.15f) { construir(); tBuild = a.reloj; }

        a.hit("dbg:cuerpo", px, py, pw, ph);
        a.panel(px, py, pw, ph, 0.9f);
        a.hit("dbg:mov", px, ty, pw - 22 * U, 17 * U);
        float fps = Gdx.graphics.getFramesPerSecond();
        float[] cf = COL[fps >= 50f ? 3 : fps >= 28f ? 1 : 2];
        a.txt("Depuración", px + 8 * U, ty + 8.5f * U, Align.left, 0.8f, 0.9f, 0.97f, 1f, 1f);
        a.txt(String.format(Locale.US, "%d fps", (int) fps), px + pw - 28 * U, ty + 8.5f * U, Align.right, 0.7f, cf[0], cf[1], cf[2], 1f);
        a.btn("dbg:x", "x", px + pw - 22 * U, ty + 1.5f * U, 18 * U, 14 * U, false);

        float tw = (pw - 8 * U) / TABS.length;
        float tyb = ty - 17 * U;
        for (int i = 0; i < TABS.length; i++) a.btn("dbg:t" + i, TABS[i], px + 4 * U + i * tw, tyb, tw - 2 * U, 15 * U, i == tab);
        float top = tyb - 2 * U;
        if (tab == 1) {
            float mw = (pw - 10 * U) / 2f;
            a.btn("dbg:m0", "Categorías", px + 4 * U, top - 15 * U, mw, 14 * U, porCat);
            a.btn("dbg:m1", "Nombres", px + 6 * U + mw, top - 15 * U, mw, 14 * U, !porCat);
            top -= 17 * U;
        }

        float zx = px + 4 * U, zy = py + 4 * U, zw = pw - 8 * U, zh = top - zy;
        float ch = 0f;
        for (Ln l : L) ch += alto(l) * rh;
        float off = a.scrollBegin("dbg:z" + tab, zx, zy, zw, zh, ch + 4 * U);
        float y = zy + zh + off;
        for (Ln l : L) {
            float h = alto(l) * rh;
            float yt = y;
            y -= h;
            if (yt < zy || yt - h > zy + zh) continue;
            fila(l, zx, yt, zw, h, rh, U);
        }
        a.scrollEnd();
    }

    private static float alto(Ln l) {
        switch (l.t) {
            case 0: return 0.5f;
            case 1: return 1.5f;
            case 2: return 1f;
            case 3: return 1.55f;
            case 5: return 7.5f;
            case 6: return l.sub.isEmpty() ? 1.55f : 2.5f;
            default: return 1f;
        }
    }

    private void fila(Ln l, float zx, float yt, float zw, float h, float rh, float U) {
        float x0 = zx + 3 * U, x1 = zx + zw - 3 * U;
        switch (l.t) {
            case 1:
                a.txt(l.a, x0, yt - h * 0.62f, Align.left, 0.68f, 0.45f, 0.85f, 1f, 1f);
                a.shape(false, ShapeType.Line);
                a.sr.setColor(0.4f, 0.8f, 1f, 0.3f);
                a.sr.line(zx, yt - h + 1 * U, zx + zw, yt - h + 1 * U);
                break;
            case 2: {
                float[] c = COL[l.c];
                a.txt(l.a, x0, yt - h / 2f, Align.left, 0.6f, 0.68f, 0.78f, 0.9f, 0.95f);
                a.txt(l.b, x1, yt - h / 2f, Align.right, 0.6f, c[0], c[1], c[2], 1f);
                break;
            }
            case 3:
            case 6: {
                float[] c = COL[l.c == 0 ? 4 : l.c];
                float ty = yt - rh * 0.5f;
                a.txt(l.a, x0, ty, Align.left, 0.6f, 0.78f, 0.88f, 1f, 1f);
                a.txt(l.b, x1, ty, Align.right, 0.6f, c[0], c[1], c[2], 1f);
                float by = yt - rh * 1.2f;
                a.rrect(x0, by, x1 - x0, 2.2f * U, 1f * U, 0.2f, 0.32f, 0.45f, 0.8f);
                if (l.f > 0.003f) a.rrect(x0, by, Math.max(2.2f * U, (x1 - x0) * l.f), 2.2f * U, 1f * U, c[0], c[1], c[2], 0.95f);
                if (l.t == 6 && !l.sub.isEmpty()) a.txt(l.sub, x0, by - 5f * U, Align.left, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f);
                break;
            }
            case 4: {
                float[] c = COL[l.c];
                a.txt(l.a, x0, yt - h / 2f, Align.left, 0.6f, c[0], c[1], c[2], 1f);
                break;
            }
            case 5: {
                float gh = h - rh * 1.1f - 1 * U;
                float gyy = yt - h + 1 * U;
                a.txt(l.a, x0, yt - rh * 0.5f, Align.left, 0.55f, 0.7f, 0.8f, 0.9f, 0.9f);
                a.rrect(x0, gyy, x1 - x0, gh, 2 * U, 0.01f, 0.02f, 0.04f, 0.6f);
                int n = l.gn;
                if (n > 0) {
                    float bw = (x1 - x0) / l.g.length;
                    a.shape(false, ShapeType.Filled);
                    for (int i = 0; i < n; i++) {
                        float v = l.g[i];
                        float hh = Math.min(1f, v / l.gmax) * gh;
                        if (l.c == 1 && l.refs != null && l.refs.length >= 2) {
                            if (v <= l.refs[0]) a.sr.setColor(0.5f, 1f, 0.6f, 0.9f);
                            else if (v <= l.refs[1]) a.sr.setColor(1f, 0.85f, 0.35f, 0.9f);
                            else a.sr.setColor(1f, 0.45f, 0.4f, 0.95f);
                        } else a.sr.setColor(0.4f, 0.8f, 1f, 0.85f);
                        a.sr.rect(x0 + (l.g.length - n + i) * bw, gyy, Math.max(1f, bw - 0.5f), Math.max(0.5f, hh));
                    }
                    if (l.refs != null) {
                        a.shape(false, ShapeType.Line);
                        a.sr.setColor(1f, 1f, 1f, 0.22f);
                        for (float r : l.refs) {
                            float ry = gyy + Math.min(1f, r / l.gmax) * gh;
                            a.sr.line(x0, ry, x1, ry);
                        }
                    }
                }
                break;
            }
            default:
        }
    }

    private void sp() { L.add(new Ln()); }

    private void hd(String s) { Ln l = new Ln(); l.t = 1; l.a = s; L.add(l); }

    private void kv(String x, String y, int c) { Ln l = new Ln(); l.t = 2; l.a = x; l.b = y; l.c = c; L.add(l); }

    private void tx(String s, int c) { Ln l = new Ln(); l.t = 4; l.a = s; l.c = c; L.add(l); }

    private void bar(String x, String y, float f, int c) {
        Ln l = new Ln(); l.t = 3; l.a = x; l.b = y; l.f = Math.max(0f, Math.min(1f, f)); l.c = c; L.add(l);
    }

    private void hilo(String x, String y, float f, int c, String sub) {
        Ln l = new Ln(); l.t = 6; l.a = x; l.b = y; l.f = Math.max(0f, Math.min(1f, f)); l.c = c; l.sub = sub == null ? "" : sub; L.add(l);
    }

    private void gr(String x, float[] g, int gn, float gmax, boolean colores, float... refs) {
        Ln l = new Ln(); l.t = 5; l.a = x; l.g = g; l.gn = gn; l.gmax = Math.max(0.001f, gmax); l.c = colores ? 1 : 0; l.refs = refs.length == 0 ? null : refs; L.add(l);
    }

    private static String fmt(long b) {
        return b >= 1073741824L ? String.format(Locale.US, "%.2f GB", b / 1073741824f) : String.format(Locale.US, "%.1f MB", b / 1048576f);
    }

    private static String fmtKb(int kb) { return fmt(kb * 1024L); }

    private static float max(float[] v, float min) {
        float m = min;
        for (float x : v) if (x > m) m = x;
        return m;
    }

    private void construir() {
        L = new ArrayList<>();
        Depur.Datos d = Depur.datos();
        switch (tab) {
            case 0: tabGral(d); break;
            case 1: tabHilos(d); break;
            case 2: tabSist(d); break;
            case 3: tabMem(d); break;
            default: tabVida(d);
        }
    }

    private void estado(String nombre, String grupo, Depur.Seg loop, Depur.Datos d) {
        Depur.Fila f = Depur.fila(d, loop);
        if (f == null) { kv(nombre, "midiendo…", 0); return; }
        String at = Depur.atasco(d, grupo);
        if (at != null) {
            kv(nombre, "ATASCADO", 2);
            tx("   " + at, 2);
            return;
        }
        kv(nombre, String.format(Locale.US, "ok · %.0f vueltas/s · %.0f%% ocup.", f.hz, f.ocup), f.ocup > 90f ? 1 : 3);
    }

    private void tabGral(Depur.Datos d) {
        Snap s = a.snap;
        float fps = Gdx.graphics.getFramesPerSecond();
        int n = Depur.nCuadros;
        float avg = 0f, mx = 0f;
        int lentos = 0;
        float[] g = new float[Depur.FT.length];
        int ini = n < Depur.FT.length ? 0 : Depur.fi;
        for (int i = 0; i < n; i++) {
            float v = Depur.FT[(ini + i) % Depur.FT.length];
            g[i] = v; avg += v;
            if (v > mx) mx = v;
            if (v > 33.4f) lentos++;
        }
        if (n > 0) avg /= n;
        hd("Rendimiento");
        kv("FPS", String.format(Locale.US, "%d  (prom %.0f)", (int) fps, avg > 0f ? 1000f / avg : 0f), fps >= 50f ? 3 : fps >= 28f ? 1 : 2);
        kv("Cuadro", String.format(Locale.US, "%.1f ms · máx %.0f ms · lentos %d", avg, mx, lentos), mx > 100f ? 2 : mx > 40f ? 1 : 0);
        Depur.Fila fr = Depur.fila(d, Depur.REND);
        if (fr != null) kv("render() en CPU", String.format(Locale.US, "%.1f ms · máx %.0f ms", fr.promMs, fr.maxRecMs), fr.promMs > 20f ? 1 : 0);
        gr("Tiempo de cuadro (ms)", g, n, 50f, true, 16.7f, 33.3f);
        if (d != null) {
            float sat = d.cpuProc / (100f * d.cores);
            bar("CPU del proceso", String.format(Locale.US, "%.0f%%  (%d núcleos)", d.cpuProc, d.cores), sat, sat > 0.85f ? 2 : sat > 0.6f ? 1 : 0);
            kv("Hilos del proceso", String.valueOf(d.nHilosProc), 0);
        }
        hd("Memoria");
        Runtime rt = Runtime.getRuntime();
        long usado = rt.totalMemory() - rt.freeMemory(), mxh = rt.maxMemory();
        float fh = usado / (float) mxh;
        bar("Heap de Java", fmt(usado) + " / " + fmt(mxh), fh, fh > 0.85f ? 2 : fh > 0.6f ? 1 : 0);
        if (d != null) kv("RSS del proceso", fmt(d.rss), 0);
        hd("Hilos lógicos");
        estado("Física (adeus-sim)", Depur.G_FIS, Depur.SIM_VUELTA, d);
        estado("Vida (adeus-vida)", Depur.G_VIDA, Depur.VIDA_VUELTA, d);
        if (s != null) {
            hd("Tiempo simulado");
            kv("Año", String.format(Locale.US, "%.1f", s.t), 0);
            kv("Ritmo pedido / logrado", String.format(Locale.US, "%.2f / %.2f años/s", s.rate, s.rateReal), s.limitado ? 1 : 0);
            if (s.limitado) kv("Limitado por CPU", "sí", 1);
            int vivos = 0;
            if (s.sVida != null) for (int i = 0; i < s.ns; i++) if (s.sVida[i] > 0) vivos++;
            hd("Sistemas activos");
            kv("Sistemas abiertos", String.valueOf(s.ns), 0);
            kv("Galaxias en la foto", String.valueOf(s.ng), 0);
            kv("Cuerpos del sistema activo", s.activoId >= 0 ? s.n + " (" + s.nEstrellas + " estrellas)" : "ninguno", 0);
            kv("Sistemas con vida", String.valueOf(vivos), 0);
            kv("Mundos en el hilo de vida", String.valueOf(Depur.vidasN), 0);
        }
        hd("Interfaz");
        kv("Vista", a.vista.name(), 0);
        kv("Etiquetas / zonas táctiles", cLabels + " / " + cHits, 0);
        kv("Texturas gestionadas", String.valueOf(Texture.getNumManagedTextures()), 0);
    }

    private void filaHilo(Depur.Hilo h, String sang) {
        float sat = h.cpu < 0f ? 0f : h.cpu / (100f * h.n);
        String nom = sang + "[" + h.est + "] " + h.nombre + (h.n > 1 ? " ×" + h.n : "");
        String val = h.cpu < 0f ? "n/d" : String.format(Locale.US, "%.0f%%", h.cpu);
        int c = "BLOCKED".equals(h.jest) ? 1 : sat > 0.85f ? 2 : sat > 0.5f ? 1 : 0;
        String sub = "";
        if (h.nombre.startsWith("adeus-") || h.nombre.startsWith("GLThread") || h.nombre.equals("main") || "BLOCKED".equals(h.jest))
            sub = sang + (h.jest.isEmpty() ? "" : h.jest + " · ") + h.tope;
        hilo(nom, val, sat, c, sub);
    }

    private void tabHilos(Depur.Datos d) {
        if (d == null) { tx("Reuniendo datos…", 0); return; }
        hd("Hilo de cálculo");
        Depur.Fila fc = Depur.fila(d, Depur.CALC_VUELTA), fq = Depur.fila(d, Depur.CALC_DEUDA);
        if (fc != null) kv("Vuelta", String.format(Locale.US, "%.1f ms · máx %.0f", fc.promMs, fc.maxRecMs), fc.maxRecMs > 250f ? 2 : 0);
        if (fq != null) kv("Poner al día un planeta", String.format(Locale.US, "%.1f ms · máx %.0f", fq.promMs, fq.maxRecMs), fq.maxRecMs > 500f ? 1 : 0);
        hd(porCat ? "Hilos por categoría" : "Hilos por nombre");
        ArrayList<Depur.Hilo> hs = new ArrayList<>(d.hilos);
        Collections.sort(hs, (x, y) -> Float.compare(y.cpu, x.cpu));
        if (porCat) {
            for (String cat : Depur.CATS) {
                float suma = 0f;
                int cnt = 0;
                for (Depur.Hilo h : hs) if (h.cat.equals(cat)) { suma += Math.max(0f, h.cpu); cnt += h.n; }
                if (cnt == 0) continue;
                bar(cat + " (" + cnt + ")", String.format(Locale.US, "%.0f%%", suma), suma / 100f, suma > 150f ? 2 : suma > 80f ? 1 : 4);
                for (Depur.Hilo h : hs) if (h.cat.equals(cat)) filaHilo(h, "   ");
            }
        } else {
            for (Depur.Hilo h : hs) filaHilo(h, "");
        }
    }

    private void tabSist(Depur.Datos d) {
        if (d == null) { tx("Reuniendo datos…", 0); return; }
        for (String g : Depur.GRUPOS) {
            hd(g);
            for (Depur.Fila f : d.filas) {
                if (!f.grupo.equals(g)) continue;
                boolean curso = f.cursoMs >= 100f;
                if (f.total == 0L && !curso) { kv(f.nombre, "sin actividad", 0); continue; }
                float peor = Math.max(f.maxRecMs, f.cursoMs);
                int c = f.cursoMs >= 400f || peor > 250f ? 2 : peor > 80f ? 1 : 0;
                String val = String.format(Locale.US, "%.0f/s · %.1f ms · máx %.0f", f.hz, f.promMs, f.maxRecMs);
                hilo(f.nombre, val, f.ocup / 100f, c, curso ? String.format(Locale.US, "   en curso hace %.1f s", f.cursoMs / 1000f) : "");
            }
        }
    }

    private void tabMem(Depur.Datos d) {
        Runtime rt = Runtime.getRuntime();
        long usado = rt.totalMemory() - rt.freeMemory(), mxh = rt.maxMemory();
        float fh = usado / (float) mxh;
        hd("Heap de Java");
        bar("Usado / máximo", fmt(usado) + " / " + fmt(mxh), fh, fh > 0.85f ? 2 : fh > 0.6f ? 1 : 0);
        kv("Reservado por el runtime", fmt(rt.totalMemory()), 0);
        if (d != null) {
            gr("Heap usado (MB) · últimos 60 s", d.hHeap, d.hHeap.length, max(d.hHeap, 1f) * 1.1f, false);
            hd("Proceso");
            kv("RSS", fmt(d.rss), 0);
            if (d.pss > 0) kv("PSS", fmtKb(d.pss), 0);
            kv("Swap", fmt(d.swap), 0);
            kv("Heap nativo", fmt(d.natAlloc) + " / " + fmt(d.natTotal), 0);
            if (d.pss > 0) {
                kv("PSS · Java", fmtKb(d.memJava), 0);
                kv("PSS · nativo", fmtKb(d.memNat), 0);
                kv("PSS · código", fmtKb(d.memCode), 0);
                kv("PSS · gráficos", fmtKb(d.gfx), 0);
                kv("PSS · pilas", fmtKb(d.memStack), 0);
                kv("PSS · otros", fmtKb(d.memOtro), 0);
                kv("PSS · sistema", fmtKb(d.memSys), 0);
            }
            hd("Recolector de basura (GC)");
            if (d.gcN == 0L && d.bytesAlloc == 0L) {
                tx("El runtime no expone estadísticas de GC", 1);
            } else {
                kv("Recolecciones totales", d.gcN + " · " + d.gcMs + " ms", 0);
                kv("Bloqueantes", d.gcBlN + " · " + d.gcBlMs + " ms", d.gcBlPorS > 0.5f ? 1 : 0);
                kv("GC por segundo", String.format(Locale.US, "%.1f", d.gcPorS), d.gcPorS > 5f ? 2 : d.gcPorS > 2f ? 1 : 0);
                kv("Tiempo en GC por segundo", String.format(Locale.US, "%.0f ms", d.gcMsPorS), d.gcMsPorS > 100f ? 2 : d.gcMsPorS > 30f ? 1 : 0);
                kv("Reserva de memoria", String.format(Locale.US, "%.1f MB/s", d.allocMBs), d.allocMBs > 50f ? 1 : 0);
                gr("Reserva (MB/s) · últimos 60 s", d.hAlloc, d.hAlloc.length, max(d.hAlloc, 1f) * 1.1f, false);
            }
        }
        hd("Gráficos");
        kv("Texturas gestionadas", String.valueOf(Texture.getNumManagedTextures()), 0);
    }

    private void tabVida(Depur.Datos d) {
        hd("Hilo de la vida");
        estado("Estado", Depur.G_VIDA, Depur.VIDA_VUELTA, d);
        kv("Mundos simulándose", String.valueOf(Depur.vidasN), 0);
        float pend = Depur.vidaPend;
        kv("Vida pendiente", String.format(Locale.US, "%.3f Myr", pend), pend > 50f ? 2 : pend > 5f ? 1 : 0);
        kv("Myr por actualización", String.format(Locale.US, "%.3f", Depur.vidaPaso), 0);
        if (d == null) { tx("Reuniendo datos…", 0); return; }
        Depur.Fila fv = Depur.fila(d, Depur.VIDA_VUELTA), fl = Depur.fila(d, Depur.VIDA_LIFE), fpl = Depur.fila(d, Depur.VIDA_PLANETA);
        if (fv != null) kv("Tiempo por vuelta", String.format(Locale.US, "%.1f ms · máx %.0f", fv.promMs, fv.maxRecMs), fv.maxRecMs > 250f ? 2 : fv.maxRecMs > 80f ? 1 : 0);
        if (fl != null) kv("Life.avanzar por mundo", String.format(Locale.US, "%.1f ms · máx %.0f", fl.promMs, fl.maxRecMs), fl.maxRecMs > 250f ? 2 : fl.maxRecMs > 80f ? 1 : 0);
        if (fpl != null) kv("Armar planeta mirado", String.format(Locale.US, "%.1f ms · máx %.0f", fpl.promMs, fpl.maxRecMs), 0);
        sp();
        hd("Hilo de física");
        Depur.Fila fs = Depur.fila(d, Depur.SIM_VUELTA);
        if (fs != null) kv("Ocupación del hilo de física", String.format(Locale.US, "%.0f%%", fs.ocup), fs.ocup > 90f ? 1 : 0);
        String at = Depur.atasco(d, Depur.G_FIS);
        if (at != null) tx("   atascado: " + at, 2);
        sp();
        hd("Mundos más lentos (10 s)");
        boolean hay = false;
        if (d.topNs != null) {
            for (int i = 0; i < d.topNs.length; i++) {
                if (d.topNs[i] <= 0L) continue;
                hay = true;
                float ms = d.topNs[i] * 1e-6f;
                kv(String.format(Locale.US, "#%d · %.1f Myr · %d linajes · niv %d", d.topIdx[i], d.topEdad[i], d.topLin[i], d.topNiv[i]),
                        String.format(Locale.US, "%.0f ms", ms), ms > 500f ? 2 : ms > 100f ? 1 : 0);
            }
        }
        if (!hay) tx("sin datos todavía", 0);
    }
}
