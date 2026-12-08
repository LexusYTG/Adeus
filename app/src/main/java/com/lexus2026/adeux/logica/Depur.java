package com.lexus2026.adeux.logica;

import android.os.Debug;
import android.system.Os;
import android.system.OsConstants;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.LockSupport;

final class Depur {
    static final String G_FIS = "Física";
    static final String G_VIDA = "Vida";
    static final String G_CALC = "Cálculo";
    static final String G_MAPA = "Mapa y nube";
    static final String G_GUARD = "Guardián";
    static final String G_REND = "Render";
    static final String VUELTA = "vuelta completa";
    static final String[] GRUPOS = {G_FIS, G_VIDA, G_CALC, G_MAPA, G_GUARD, G_REND};
    static final String[] CATS = {"Simulación", "Vida", "Cálculo", "Mapa y nube", "Render", "Interfaz", "Runtime y GC", "Binder", "Otros"};

    static final CopyOnWriteArrayList<Seg> SEGS = new CopyOnWriteArrayList<>();

    static final class Seg {
        final String grupo, nombre;
        private long n, suma, max;
        volatile long enCurso, latido, total;
        final float[] ring = new float[20];
        int ri;

        Seg(String grupo, String nombre) {
            this.grupo = grupo; this.nombre = nombre;
            SEGS.add(this);
        }

        synchronized void add(long ns) {
            n++; suma += ns; total++;
            if (ns > max) max = ns;
            latido = System.nanoTime();
        }

        synchronized void tomar(long[] o) {
            o[0] = n; o[1] = suma; o[2] = max;
            n = 0; suma = 0; max = 0;
        }
    }

    static final Seg SIM_VUELTA = new Seg(G_FIS, VUELTA);
    static final Seg SIM_COLA = new Seg(G_FIS, "órdenes de la interfaz");
    static final Seg SIM_AVANZAR = new Seg(G_FIS, "integrar el universo");
    static final Seg SIM_SYNC = new Seg(G_FIS, "sincronizar sistemas");
    static final Seg SIM_FOTOVIDA = new Seg(G_FIS, "avisar a vida y cálculo");
    static final Seg SIM_GESTION = new Seg(G_FIS, "gestionar galaxias");
    static final Seg SIM_PUBLICAR = new Seg(G_FIS, "publicar foto");
    static final Seg SIM_PLANETA = new Seg(G_FIS, "publicar planeta");
    static final Seg SIM_GUARDAR = new Seg(G_FIS, "guardar archivo");
    static final Seg VIDA_VUELTA = new Seg(G_VIDA, VUELTA);
    static final Seg VIDA_LIFE = new Seg(G_VIDA, "Life.avanzar (un mundo)");
    static final Seg VIDA_PLANETA = new Seg(G_VIDA, "armar el planeta mirado");
    static final Seg CALC_VUELTA = new Seg(G_CALC, VUELTA);
    static final Seg CALC_DEUDA = new Seg(G_CALC, "poner al día un planeta");
    static final Seg MAPA = new Seg(G_MAPA, "pintar mapa");
    static final Seg NUBE = new Seg(G_MAPA, "nube de galaxias");
    static final Seg GUARDIAN = new Seg(G_GUARD, "revisión de estabilidad");
    static final Seg REND = new Seg(G_REND, "render() en CPU");
    static final Seg REND_PANEL = new Seg(G_REND, "este panel");

    static volatile int vidasN;
    static volatile float vidaPend, vidaPaso;

    static long ini(Seg s) {
        long t = System.nanoTime();
        s.enCurso = t;
        return t;
    }

    static void fin(Seg s, long t) {
        s.enCurso = 0L;
        s.add(System.nanoTime() - t);
    }

    static void limpiarGrupo(String g) {
        for (Seg s : SEGS) if (s.grupo.equals(g)) s.enCurso = 0L;
    }

    private static final long[] topNs = new long[5];
    private static final float[] topEdad = new float[5];
    private static final int[] topNiv = new int[5], topLin = new int[5], topIdx = new int[5];

    static synchronized void vidaLife(int idx, float edad, int nivel, int lin, long ns) {
        int p = -1;
        for (int i = 0; i < 5; i++) if (ns > topNs[i]) { p = i; break; }
        if (p < 0) return;
        for (int i = 4; i > p; i--) {
            topNs[i] = topNs[i - 1]; topEdad[i] = topEdad[i - 1]; topNiv[i] = topNiv[i - 1]; topLin[i] = topLin[i - 1]; topIdx[i] = topIdx[i - 1];
        }
        topNs[p] = ns; topEdad[p] = edad; topNiv[p] = nivel; topLin[p] = lin; topIdx[p] = idx;
    }

    private static synchronized void copiarTop(Datos d, boolean reiniciar) {
        d.topNs = topNs.clone(); d.topEdad = topEdad.clone(); d.topNiv = topNiv.clone(); d.topLin = topLin.clone(); d.topIdx = topIdx.clone();
        if (reiniciar) java.util.Arrays.fill(topNs, 0L);
    }

    static final float[] FT = new float[120];
    static int fi, nCuadros;
    private static long ultCuadro;

    static long cuadroIni() {
        long t = System.nanoTime();
        if (ultCuadro != 0L) {
            FT[fi] = (t - ultCuadro) * 1e-6f;
            fi = (fi + 1) % FT.length;
            if (nCuadros < FT.length) nCuadros++;
        }
        ultCuadro = t;
        return t;
    }

    static void cuadroFin(long t0) { REND.add(System.nanoTime() - t0); }

    static final class Hilo {
        String nombre, cat, jest = "", tope = "";
        char est;
        int n;
        float cpu;
    }

    static final class Fila {
        String grupo, nombre;
        float hz, promMs, maxMs, maxRecMs, ocup, cursoMs, latidoMs;
        long total;
    }

    static final class Datos {
        float dt, cpuProc;
        int cores, nHilosProc;
        ArrayList<Hilo> hilos = new ArrayList<>();
        ArrayList<Fila> filas = new ArrayList<>();
        long javaTotal, javaUsado, javaMax, natAlloc, natTotal, rss, swap;
        int pss, gfx, memJava, memNat, memCode, memStack, memOtro, memSys;
        long gcN, gcMs, gcBlN, gcBlMs, bytesAlloc;
        float gcPorS, gcMsPorS, gcBlPorS, allocMBs;
        float[] hCpu, hHeap, hAlloc;
        long[] topNs;
        float[] topEdad;
        int[] topNiv, topLin, topIdx;
    }

    private static volatile boolean activo;
    private static volatile Datos datos;
    private static Thread hilo;

    static synchronized void activar(boolean on) {
        activo = on;
        if (on && hilo == null) {
            hilo = new Thread(Depur::bucle, "adeus-depur");
            hilo.setDaemon(true);
            hilo.setPriority(Thread.MIN_PRIORITY);
            hilo.start();
        }
        if (on && hilo != null) LockSupport.unpark(hilo);
    }

    static Datos datos() { return datos; }

    static Fila fila(Datos d, Seg s) {
        if (d == null) return null;
        for (Fila f : d.filas) if (f.grupo.equals(s.grupo) && f.nombre.equals(s.nombre)) return f;
        return null;
    }

    static String atasco(Datos d, String grupo) {
        if (d == null) return null;
        Fila mejor = null;
        for (Fila f : d.filas) {
            if (!f.grupo.equals(grupo) || f.nombre.equals(VUELTA) || f.cursoMs < 400f) continue;
            if (mejor == null || f.cursoMs > mejor.cursoMs) mejor = f;
        }
        if (mejor != null) return String.format(java.util.Locale.US, "%s hace %.1f s", mejor.nombre, mejor.cursoMs / 1000f);
        for (Fila f : d.filas) {
            if (f.grupo.equals(grupo) && f.nombre.equals(VUELTA) && f.cursoMs >= 400f)
                return String.format(java.util.Locale.US, "vuelta sin terminar hace %.1f s", f.cursoMs / 1000f);
        }
        return null;
    }

    private static long clk = 100L, ultT, gc0, gcT0, bl0, blT0, ba0;
    private static int tick;
    private static final HashMap<Integer, Long> prevTicks = new HashMap<>();
    private static HashMap<String, String[]> jinfo = new HashMap<>();
    private static final float[] H_CPU = new float[120], H_HEAP = new float[120], H_ALLOC = new float[120];
    private static int pss, gfx, memJava, memNat, memCode, memStack, memOtro, memSys;

    private static void bucle() {
        try {
            long v = Os.sysconf(OsConstants._SC_CLK_TCK);
            if (v > 0L) clk = v;
        } catch (Throwable e) {
            clk = 100L;
        }
        while (true) {
            if (!activo) {
                ultT = 0L;
                prevTicks.clear();
                LockSupport.parkNanos(250_000_000L);
                continue;
            }
            try {
                datos = muestrear();
            } catch (Throwable e) {
                System.err.println("adeus-depur: " + e);
            }
            LockSupport.parkNanos(500_000_000L);
        }
    }

    private static void empujar(float[] h, float v) {
        System.arraycopy(h, 1, h, 0, h.length - 1);
        h[h.length - 1] = v;
    }

    private static Datos muestrear() {
        long ahora = System.nanoTime();
        float dt = ultT == 0L ? 0f : (ahora - ultT) * 1e-9f;
        ultT = ahora;
        Datos d = new Datos();
        d.dt = dt;
        d.cores = Runtime.getRuntime().availableProcessors();
        if (tick % 2 == 0) refrescarJava();
        leerHilos(d, dt);
        leerMemoria(d, dt);
        leerSegs(d, dt);
        empujar(H_CPU, d.cpuProc / (100f * d.cores));
        d.hCpu = H_CPU.clone(); d.hHeap = H_HEAP.clone(); d.hAlloc = H_ALLOC.clone();
        copiarTop(d, tick % 20 == 19);
        tick++;
        return d;
    }

    private static String corto(String n) { return n.length() > 15 ? n.substring(n.length() - 15) : n; }

    private static int prioridad(String e) {
        switch (e) {
            case "BLOCKED": return 4;
            case "RUNNABLE": return 3;
            case "TIMED_WAITING": return 2;
            case "WAITING": return 1;
            default: return 0;
        }
    }

    private static String frame(StackTraceElement s) {
        String c = s.getClassName();
        return c.substring(c.lastIndexOf('.') + 1) + "." + s.getMethodName() + ":" + s.getLineNumber();
    }

    private static String tope(StackTraceElement[] st) {
        if (st == null || st.length == 0) return "";
        StackTraceElement app = null;
        for (StackTraceElement s : st) if (s.getClassName().startsWith("com.lexus2026")) { app = s; break; }
        if (app == null || app == st[0]) return frame(st[0]);
        return frame(app) + " · " + frame(st[0]);
    }

    private static void refrescarJava() {
        HashMap<String, String[]> nuevo = new HashMap<>();
        Map<Thread, StackTraceElement[]> m = Thread.getAllStackTraces();
        for (Map.Entry<Thread, StackTraceElement[]> e : m.entrySet()) {
            Thread t = e.getKey();
            String nom = corto(t.getName());
            String est = t.getState().name();
            String[] ant = nuevo.get(nom);
            if (ant == null || prioridad(est) > prioridad(ant[0])) nuevo.put(nom, new String[]{est, tope(e.getValue())});
        }
        jinfo = nuevo;
    }

    static String cat(String n) {
        if (n.startsWith("adeus-sim") || n.startsWith("adeus-guard")) return "Simulación";
        if (n.startsWith("adeus-vida")) return "Vida";
        if (n.startsWith("adeus-calc")) return "Cálculo";
        if (n.startsWith("adeus-")) return "Mapa y nube";
        if (n.startsWith("GLThread") || n.equals("RenderThread") || n.startsWith("hwuiTask")) return "Render";
        if (n.equals("main")) return "Interfaz";
        if (n.startsWith("Binder:") || n.startsWith("binder")) return "Binder";
        if (n.contains("Daemon") || n.startsWith("Jit") || n.startsWith("Signal") || n.startsWith("Profile") || n.startsWith("Heap")
                || n.startsWith("Finalizer") || n.startsWith("Reference") || n.startsWith("ADB") || n.startsWith("perfetto")) return "Runtime y GC";
        return "Otros";
    }

    private static String leer(String ruta) {
        try (FileInputStream in = new FileInputStream(ruta)) {
            byte[] b = new byte[4096];
            int n = in.read(b);
            return n > 0 ? new String(b, 0, n, StandardCharsets.UTF_8) : "";
        } catch (Throwable e) {
            return "";
        }
    }

    private static void leerHilos(Datos d, float dt) {
        File[] ds = new File("/proc/self/task").listFiles();
        LinkedHashMap<String, Hilo> m = new LinkedHashMap<>();
        HashMap<Integer, Long> nuevos = new HashMap<>();
        int pid = android.os.Process.myPid();
        float total = 0f;
        boolean hayProc = false;
        if (ds != null) {
            for (File f : ds) {
                int tid;
                try { tid = Integer.parseInt(f.getName()); } catch (NumberFormatException e) { continue; }
                String s = leer("/proc/self/task/" + tid + "/stat");
                int a = s.indexOf('('), b = s.lastIndexOf(')');
                if (a < 0 || b < a || b + 2 > s.length()) continue;
                String nom = s.substring(a + 1, b);
                String[] r = s.substring(b + 2).split(" ");
                if (r.length < 13) continue;
                long tk;
                try { tk = Long.parseLong(r[11]) + Long.parseLong(r[12]); } catch (NumberFormatException e) { continue; }
                hayProc = true;
                nuevos.put(tid, tk);
                Long p0 = prevTicks.get(tid);
                float cpu = (p0 == null || dt <= 0f) ? 0f : (tk - p0) / (float) clk / dt * 100f;
                if (tid == pid) nom = "main";
                Hilo h = m.get(nom);
                if (h == null) { h = new Hilo(); h.nombre = nom; h.cat = cat(nom); m.put(nom, h); }
                h.n++; h.cpu += cpu;
                char st = r[0].isEmpty() ? '?' : r[0].charAt(0);
                if (h.est == 0 || st == 'D' || (st == 'R' && h.est != 'D')) h.est = st;
                total += cpu;
            }
        }
        prevTicks.clear();
        prevTicks.putAll(nuevos);
        if (!hayProc) {
            for (Map.Entry<String, String[]> e : jinfo.entrySet()) {
                Hilo h = new Hilo();
                h.nombre = e.getKey(); h.cat = cat(h.nombre); h.cpu = -1f; h.est = '?'; h.n = 1;
                m.put(h.nombre, h);
            }
        }
        for (Hilo h : m.values()) {
            String[] j = jinfo.get(corto(h.nombre));
            if (j != null) { h.jest = j[0]; h.tope = j[1]; }
        }
        d.hilos = new ArrayList<>(m.values());
        d.cpuProc = total;
    }

    private static long kb(String s, String k) {
        int i = s.indexOf(k);
        if (i < 0) return 0L;
        int j = i + k.length();
        int e = s.indexOf('\n', j);
        String v = (e < 0 ? s.substring(j) : s.substring(j, e)).replaceAll("[^0-9]", "");
        try { return Long.parseLong(v); } catch (NumberFormatException x) { return 0L; }
    }

    private static long rs(String k) {
        try {
            String v = Debug.getRuntimeStat(k);
            return v == null ? 0L : Long.parseLong(v.trim());
        } catch (Throwable e) {
            return 0L;
        }
    }

    private static int ms(Debug.MemoryInfo mi, String k) {
        try {
            String v = mi.getMemoryStat(k);
            return v == null ? 0 : Integer.parseInt(v.trim());
        } catch (Throwable e) {
            return 0;
        }
    }

    private static void leerMemoria(Datos d, float dt) {
        Runtime rt = Runtime.getRuntime();
        d.javaTotal = rt.totalMemory(); d.javaUsado = d.javaTotal - rt.freeMemory(); d.javaMax = rt.maxMemory();
        d.natAlloc = Debug.getNativeHeapAllocatedSize(); d.natTotal = Debug.getNativeHeapSize();
        String st = leer("/proc/self/status");
        d.rss = kb(st, "VmRSS:") * 1024L; d.swap = kb(st, "VmSwap:") * 1024L; d.nHilosProc = (int) kb(st, "Threads:");
        if (tick % 6 == 0) {
            try {
                Debug.MemoryInfo mi = new Debug.MemoryInfo();
                Debug.getMemoryInfo(mi);
                pss = mi.getTotalPss();
                gfx = ms(mi, "summary.graphics"); memJava = ms(mi, "summary.java-heap"); memNat = ms(mi, "summary.native-heap");
                memCode = ms(mi, "summary.code"); memStack = ms(mi, "summary.stack"); memOtro = ms(mi, "summary.private-other"); memSys = ms(mi, "summary.system");
            } catch (Throwable e) {
                pss = 0;
            }
        }
        d.pss = pss; d.gfx = gfx; d.memJava = memJava; d.memNat = memNat; d.memCode = memCode; d.memStack = memStack; d.memOtro = memOtro; d.memSys = memSys;
        long gc = rs("art.gc.gc-count"), gcT = rs("art.gc.gc-time"), bl = rs("art.gc.blocking-gc-count"), blT = rs("art.gc.blocking-gc-time"), ba = rs("art.gc.bytes-allocated");
        d.gcN = gc; d.gcMs = gcT; d.gcBlN = bl; d.gcBlMs = blT; d.bytesAlloc = ba;
        if (dt > 0f) {
            d.gcPorS = (gc - gc0) / dt; d.gcMsPorS = (gcT - gcT0) / dt; d.gcBlPorS = (bl - bl0) / dt; d.allocMBs = (ba - ba0) / dt / 1048576f;
        }
        gc0 = gc; gcT0 = gcT; bl0 = bl; blT0 = blT; ba0 = ba;
        empujar(H_HEAP, d.javaUsado / 1048576f);
        empujar(H_ALLOC, Math.max(0f, d.allocMBs));
    }

    private static void leerSegs(Datos d, float dt) {
        long ahora = System.nanoTime();
        long[] o = new long[3];
        ArrayList<Fila> fs = new ArrayList<>();
        for (Seg s : SEGS) {
            s.tomar(o);
            Fila f = new Fila();
            f.grupo = s.grupo; f.nombre = s.nombre;
            f.hz = dt > 0f ? o[0] / dt : 0f;
            f.promMs = o[0] > 0L ? o[1] / (float) o[0] * 1e-6f : 0f;
            f.maxMs = o[2] * 1e-6f;
            f.ocup = dt > 0f ? o[1] * 1e-9f / dt * 100f : 0f;
            s.ring[s.ri] = f.maxMs;
            s.ri = (s.ri + 1) % s.ring.length;
            float mr = 0f;
            for (float v : s.ring) if (v > mr) mr = v;
            f.maxRecMs = mr;
            long ec = s.enCurso;
            f.cursoMs = ec == 0L ? 0f : (ahora - ec) * 1e-6f;
            long lt = s.latido;
            f.latidoMs = lt == 0L ? -1f : (ahora - lt) * 1e-6f;
            f.total = s.total;
            fs.add(f);
        }
        d.filas = fs;
    }
}
