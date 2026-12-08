package com.lexus2026.adeux.logica;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Random;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Hilo de simulación. Es el ÚNICO dueño de Universo: física, clima y guardado (I/O) viven aquí. La vida corre en su
 * propio hilo (VidaSim) y no frena a la física.
 * El render (hilo de libgdx) manda órdenes con post() y lee la última foto publicada (Snap / PlanetV).
 */
public final class Sim implements Runnable {
    static final long PRESUPUESTO_NS = 22_000_000L;   // tiempo máximo de cálculo por vuelta
    static final float CHUNK = 0.05f;                 // años por llamada a Universo.avanzar
    static final long AUTOGUARDADO_MS = 30_000L;
    static final long PLAN_MS = 1000L / VidaSim.HZ;     // el planeta que se mira se publica a ritmo fijo (5 Hz), no por años simulados

    private final Universo uni = new Universo();
    private final ConcurrentLinkedQueue<Runnable> cola = new ConcurrentLinkedQueue<>();
    private final File archivo;
    private final File dirGal;                 // un archivo binario por galaxia (ver GalaxiaIO)
    private int anclaId = -1;                  // galaxia pedida con un clic: no se cierra mientras la cámara viaja hacia ella
    private volatile Snap snap;
    private final Calculo calc = new Calculo(uni);
    private final VidaSim vida = new VidaSim(uni, calc);
    private volatile float rate;
    private volatile boolean corre = true;
    private volatile int idLibre = 1;
    private int ultimoId = 0;
    private Thread hilo;

    // solo hilo de simulación
    private int watchId = -1;
    private boolean sucio = true, planSucio = true, cambioDesdeGuardado = false, limitado = false;
    private float rateReal = 0f;
    private long ver = 0;

    private final boolean visitante;

    public Sim(File archivo) { this(archivo, false); }

    /** visitante: universo propio ya formado (se genera la primera vez) y vida que brota sola en mundos propicios. */
    public Sim(File archivo, boolean visitante) {
        this.archivo = archivo;
        this.dirGal = new File(archivo.getAbsoluteFile().getParentFile(), archivo.getName() + ".gal");
        this.visitante = visitante;
        uni.vidaAutonoma = true;
        calc.enlazar(vida);
        if (!visitante) uni.cosmos = new Cosmos(Cosmos.VACIO);       // modo creador: sin galaxias preformadas
    }

    public void iniciar() {
        hilo = new Thread(this, "adeus-sim");
        hilo.setDaemon(true);
        hilo.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        hilo.start();
        calc.iniciar();
        vida.iniciar();
        uni.guardian.iniciar();
    }

    /** Guarda (bloqueando hasta 2 s: se usa al pausar la app) y detiene el hilo. */
    public void detener() {
        guardarSync();
        corre = false;
        vida.detener();
        calc.detener();
        uni.guardian.detener();
    }

    // ------------------------------------------------------------------ API para el render (no bloqueante)
    public Snap snap() { return snap; }
    public PlanetV plan() { return vida.plan(); }
    public void setRate(float aniosPorSeg) { rate = aniosPorSeg; }

    private volatile float fx, fy, fz, fcd = Float.MAX_VALUE;
    /** El render dice a dónde mira la cámara (universo x, y, z) y a qué distancia: la simulación abre las galaxias cercanas. */
    public void enfoque(float x, float y, float z, float dist) { fx = x; fy = y; fz = z; fcd = dist; }
    public void post(Runnable r) { cola.add(r); }

    public synchronized int reservarId() { ultimoId = Math.max(ultimoId + 1, idLibre); return ultimoId; }

    public void activar(final int sysId) {
        post(() -> { uni.activarSistema(uni.sistema(sysId)); sucio = true; planSucio = true; cambioDesdeGuardado = true; });
    }

    public void crear(final int id, final String nombre, final float masa, final float temp, final float spin,
                      final int nRock, final int nGas, final float rOut, final float ux, final float uy,
                      final long seed, final boolean binaria, final float q, final float sep) {
        post(() -> {
            Sys s = uni.crear(id, nombre, masa, temp, spin, nRock, nGas, rOut, ux, uy, seed, binaria, q, sep);
            uni.activarSistema(s); sucio = true; cambioDesdeGuardado = true;
        });
    }

    /** Sobrecarga con tipo de objeto (0 estrella, 1 enana blanca, 2 púlsar, 3 agujero negro). */
    public void crear(final int id, final String nombre, final float masa, final float temp, final float spin,
                      final int nRock, final int nGas, final float rOut, final float ux, final float uy,
                      final long seed, final boolean binaria, final float q, final float sep, final byte tipo) {
        post(() -> {
            Sys s = uni.crear(id, nombre, masa, temp, spin, nRock, nGas, rOut, ux, uy, seed, binaria, q, sep, tipo);
            uni.activarSistema(s); sucio = true; cambioDesdeGuardado = true;
        });
    }

    /** Como crear(), colocando el sistema también en altura (uz). */
    public void crear(final int id, final String nombre, final float masa, final float temp, final float spin,
                      final int nRock, final int nGas, final float rOut, final float ux, final float uy,
                      final long seed, final boolean binaria, final float q, final float sep, final byte tipo, final float uz) {
        post(() -> {
            Sys s = uni.crear(id, nombre, masa, temp, spin, nRock, nGas, rOut, ux, uy, seed, binaria, q, sep, tipo);
            s.uz = uz;
            uni.asignarGalaxia(s);
            uni.activarSistema(s); sucio = true; cambioDesdeGuardado = true;
        });
    }

    /**
     * Crea una galaxia: un disco espiral de n sistemas, más un núcleo denso (bulbo de gigantes viejas y remanentes)
     * con un agujero negro supermasivo en el centro. El resto de las estrellas se dibuja como polvo estelar.
     */
    public void crearGalaxia(final String nombre, final float cx, final float cy, final float cz, final int n, final long seed) {
        post(() -> construirGalaxia(uni.nuevaGalaxia(nombre, cx, cy, cz, (int) (seed ^ (seed >>> 32))), n, seed, true));
    }

    /**
     * Rellena una galaxia con sus sistemas (hilo de simulación): un agujero negro supermasivo en el centro, un núcleo denso
     * (bulbo de gigantes viejas y remanentes) y el disco/halo con la forma que le toca (espiral, barrada, elíptica, lenticular
     * o irregular). El resto de las estrellas se dibuja como polvo estelar.
     * maduro = true: los sistemas nacen ya formados (estrella con edad y planetas en órbita, sin disco de escombros), para que
     * haya mundos donde pueda brotar vida sin esperar miles de años de acreción.
     */
    private void construirGalaxia(Galaxia g, int n, long seed, boolean maduro) {
        java.util.Random r = new java.util.Random(seed);
        String nombre = g.nombre;
        float cx = g.cx, cy = g.cy, cz = g.cz;
        float R = g.radio, Rn = g.radioNucleo();
        float[] o = new float[5];
        double t0 = uni.t;
        boolean vieja = g.tipo == Galaxia.ELIPTICA;
        // 1) agujero negro supermasivo en el centro (sin disco de escombros: el coste sería absurdo)
        Sys c = uni.crear(reservarId(), nombre + " A*", 4.0e5f, 1800f, 0.9f, 0, 0, 30f, cx, cy, r.nextLong(), false, 0.5f, 1f, (byte) 3);
        c.uz = cz; c.gal = g.id;
        // 2) núcleo: alta densidad de gigantes, enanas blancas y agujeros negros estelares
        int nn = Math.max(6, n / 4);
        for (int i = 0; i < nn; i++) {
            g.punto(r, o, true);
            float rad = Math.max(o[0], 4f), ang = o[1] + g.giro(rad, t0, o);
            float ux = cx + rad * (float) Math.cos(ang), uy = cy + rad * (float) Math.sin(ang);
            float uz = cz + o[2];
            float[] et = new float[3];
            Galaxia.estrella(r, true, true, et);
            byte tipo = (byte) et[0]; float masa = et[1], temp = et[2];
            String nom = tipo == 3 ? Nombres.agujeroNegro(r) : Nombres.estrella(r);
            float spinN = 0.2f + 0.4f * r.nextFloat();
            int nRockN = (tipo == 0 && !maduro) ? r.nextInt(10) : 0;
            float rOutN = 30f + 20f * r.nextFloat();
            long seedN = r.nextLong();
            float[] cb = companiera(tipo, masa, seedN, ux, uy);          // agujero negro con estrella compañera (sin tocar r)
            if (cb != null && !maduro) nRockN = 6 + (int) (cb[2] * 12f);
            uni.zCrear = g.metal(rad);
            Sys s = uni.crear(reservarId(), nom, masa, temp, spinN, nRockN, 0,
                    rOutN, ux, uy, seedN, cb != null, cb != null ? cb[0] : 0.5f, cb != null ? cb[1] : 1f, tipo);
            s.uz = uz; s.gal = g.id;
            if (maduro && (tipo == 0 || cb != null)) {
                java.util.Random rp = new java.util.Random(seedN ^ 0x5DEECE66DL);
                uni.poblar(s, rp);
                uni.agregarDisco(s, 10 + rp.nextInt(50), rp.nextInt(6), rOutN, seedN);
            }
        }
        // 3) disco, halo o grumos, con la forma de la galaxia
        for (int i = 0; i < n; i++) {
            g.punto(r, o, false);
            float rad = Math.max(o[0], 6f), ang = o[1] + g.giro(rad, t0, o);
            float ux = cx + rad * (float) Math.cos(ang), uy = cy + rad * (float) Math.sin(ang);
            float uz = cz + o[2];
            float[] et = new float[3];
            Galaxia.estrella(r, vieja, false, et);
            byte tipo = (byte) et[0]; float masa = et[1], temp = et[2];
            boolean bin = tipo == 0 && r.nextFloat() < (maduro ? 0.25f : 0.3f);
            String nom = tipo == 3 ? Nombres.agujeroNegro(r) : Nombres.estrella(r);
            float spinD = 0.2f + 0.4f * r.nextFloat();
            int nRockD = maduro ? 0 : 10 + r.nextInt(50);
            int nGasD = maduro ? 0 : Math.round(r.nextInt(6) * Galaxia.factorGigantes(g.metal(rad)));
            float rOutD = 30f + 40f * r.nextFloat();
            long seedD = r.nextLong();
            float qD = 0.3f + 0.6f * r.nextFloat(), sepD = 1f + 5f * r.nextFloat();
            float[] cb = companiera(tipo, masa, seedD, ux, uy);
            if (cb != null) { bin = true; qD = cb[0]; sepD = cb[1]; }
            uni.zCrear = g.metal(rad);
            Sys s = uni.crear(reservarId(), nom, masa, temp, spinD, nRockD, nGasD, rOutD, ux, uy, seedD, bin, qD, sepD, tipo);
            s.uz = uz; s.gal = g.id;
            if (maduro && (tipo == 0 || cb != null)) {      // mismo generador que materializar(): los mismos planetas si la estrella se regenera
                java.util.Random rp = new java.util.Random(seedD ^ 0x5DEECE66DL);
                uni.poblar(s, rp);
                uni.agregarDisco(s, 10 + rp.nextInt(50), rp.nextInt(6), rOutD, seedD);
            }
        }
        sucio = true; cambioDesdeGuardado = true;
    }

    /**
     * Abre las galaxias a las que se acerca la cámara y cierra las que quedaron lejos. Al cerrar, la galaxia se guarda en su
     * archivo (si alguien la tocó o tiene vida); si no, sus sistemas se regeneran idénticos al volver.
     */
    private void gestionarGalaxias() {
        float x = fx, y = fy, z = fz, cd = fcd;
        if (cd == Float.MAX_VALUE) return;
        ArrayList<Galaxia> cand = new ArrayList<>();
        uni.cosmos.cercanas(x, y, z, 1.3f, uni.t, cand);
        for (Galaxia g : cand) {
            if (uni.galaxia(g.id) != null || cd > g.radio * 4f) continue;
            abrirProcedural(g);
        }
        for (int i = uni.galaxias.size() - 1; i >= 0; i--) {
            Galaxia g = uni.galaxias.get(i);
            if (!Galaxia.esProcedural(g.id)) continue;
            if (uni.activo != null && uni.activo.gal == g.id) continue;          // el sistema que se está mirando no se suelta
            float dx = g.cx - x, dy = g.cy - y, dz = g.cz - z;
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            boolean cerca = d <= g.radio * 3f + 400f && cd <= g.radio * 10f;
            if (g.id == anclaId) { if (cerca) anclaId = -1; continue; }
            if (cerca) continue;
            if ((g.tocada || uni.hayVida(g)) && !guardarGalaxia(g)) { g.tocada = true; continue; }    // si no se pudo guardar, se queda abierta
            uni.cerrarGalaxia(g);
            final int gid = g.id;
            abiertas.removeIf(a -> a[0] == gid);
            sucio = true;
        }
    }

    /**
     * Orden del render: el jugador se zambulló en una estrella del campo estelar. Se convierte en un sistema real
     * (determinista a partir de su semilla, así que siempre es la misma) y pasa a formar parte de la galaxia: se guarda
     * con ella como cualquier otra estrella y no se duplica al volver a entrar.
     */
    static final int MAX_ESTRELLAS_CAMPO = 12;
    private final ArrayList<long[]> abiertas = new ArrayList<>();

    private boolean protegido(Sys s) {
        if (s.tocado) return true;
        for (Body b : s.cuerpos) if (!b.star && b.life != null && !b.life.extinta()) return true;
        return false;
    }

    private void podarAbiertas() {
        int i = 0;
        while (abiertas.size() > MAX_ESTRELLAS_CAMPO && i < abiertas.size() - 1) {
            long[] a = abiertas.get(i);
            Galaxia g = uni.galaxia((int) a[0]);
            Sys s = uni.sistema((int) a[2]);
            if (g == null || s == null) { abiertas.remove(i); continue; }
            if (s == uni.activo || protegido(s)) { i++; continue; }
            if (!uni.descargarSistema(s)) { i++; continue; }
            g.proc.remove(a[1]);
            if (g.est != null) {
                ArrayList<GalaxiaIO.Estr> keep = new ArrayList<>();
                for (GalaxiaIO.Estr e : g.est) if (e.sysId != s.id) keep.add(e);
                g.est = keep.toArray(new GalaxiaIO.Estr[0]);
            }
            abiertas.remove(i);
            sucio = true;
        }
    }

    public void abrirEstrella(final int galId, final long sd, final float lx, final float ly, final float lz) {
        post(() -> {
            Galaxia g = uni.galaxia(galId);
            if (g == null || g.proc.contains(sd)) return;
            GalaxiaIO.Estr e = estrellaDeSemilla(g, sd, lx, ly, lz);
            g.proc.add(sd);
            int n = g.est == null ? 0 : g.est.length;
            GalaxiaIO.Estr[] ne = new GalaxiaIO.Estr[n + 1];
            if (n > 0) System.arraycopy(g.est, 0, ne, 0, n);
            ne[n] = e; g.est = ne;
            materializar(g, e, uni.t);
            abiertas.add(new long[]{galId, sd, e.sysId});
            podarAbiertas();
            g.tocada = true; anclaId = galId;
            sucio = true; cambioDesdeGuardado = true;
        });
    }

    /** Una estrella del disco/halo generada solo desde su semilla (mismas proporciones que generarEstrellas). */
    private GalaxiaIO.Estr estrellaDeSemilla(Galaxia g, long sd, float lx, float ly, float lz) {
        Random r = new Random(sd);
        boolean vieja = g.tipo == Galaxia.ELIPTICA;
        GalaxiaIO.Estr e = new GalaxiaIO.Estr();
        e.rad = Math.max((float) Math.sqrt(lx * lx + ly * ly), 0.01f); e.ang = (float) Math.atan2(ly, lx); e.z = lz;
        e.disco = true;
        float[] et = new float[3];
        Galaxia.estrella(r, vieja, false, et);
        e.tipo = (byte) et[0]; e.masa = et[1]; e.temp = et[2];
        e.binaria = e.tipo == 0 && r.nextFloat() < 0.25f;
        e.nombre = e.tipo == 3 ? Nombres.agujeroNegro(r) : Nombres.estrella(r);
        e.spin = 0.2f + 0.4f * r.nextFloat(); e.rOut = 30f + 40f * r.nextFloat();
        e.seed = sd;
        e.q = 0.3f + 0.6f * r.nextFloat(); e.sep = 1f + 5f * r.nextFloat();
        e.sysId = reservarId();
        ponerCompaniera(e, g);
        return e;
    }

    /** Orden del render: el jugador tocó una galaxia. Se carga entera ya, esté la cámara cerca o no. */
    public void cargarGalaxia(final int id) {
        post(() -> {
            Galaxia g = uni.galaxia(id);
            if (g == null) {
                g = uni.cosmos.porId(id, uni.t);
                if (g == null) return;
                abrirProcedural(g);
            }
            g.tocada = true; anclaId = id;
            sucio = true; cambioDesdeGuardado = true;
        });
    }

    // ------------------------------------------------------------------ galaxias procedurales: carga por demanda desde disco
    private boolean guardarGalaxia(Galaxia g) {
        ArrayList<Sys> ss = new ArrayList<>();
        for (Sys s : uni.sistemas) if (s.gal == g.id) ss.add(s);
        return GalaxiaIO.guardar(dirGal, g, ss, uni);
    }

    /** Abre una galaxia del cosmos: desde su archivo si existe (por niveles) o generándola la primera vez. */
    private void abrirProcedural(Galaxia g) {
        uni.abrirGalaxia(g);
        GalaxiaIO.Cab c = GalaxiaIO.leerCabecera(GalaxiaIO.archivo(dirGal, g.id));      // niveles 0 y 1
        g.tocada = false;
        if (c != null && c.seed == g.seed) cargarDesdeArchivo(g, c);
        else generarGalaxia(g);
        idLibre = uni.nextSysId;
        synchronized (this) { ultimoId = Math.max(ultimoId, uni.nextSysId - 1); }
        sucio = true; cambioDesdeGuardado = true;
    }

    private void cargarDesdeArchivo(Galaxia g, GalaxiaIO.Cab c) {
        // 0) la forma sale de la cabecera
        c.aplicarForma(g);
        // 1) rotación de todas las estrellas: solo con lo que dice la cabecera y el tiempo transcurrido (una cuenta por estrella)
        double dt = Math.max(0.0, uni.t - c.t);
        HashMap<Integer, GalaxiaIO.Estr> porId = new HashMap<>();
        for (GalaxiaIO.Estr e : c.est) { e.ang += g.giro(e.rad, dt); porId.put(e.sysId, e); }
        g.est = c.est; g.tCrea = c.tCrea; g.tocada = true;
        for (GalaxiaIO.Estr e : c.est) g.proc.add(e.seed);
        // 2) qué sistemas tenían vida (o fueron visitados): se leen sus bloques y se colocan donde les toca ahora
        HashSet<Integer> hechos = new HashSet<>();
        for (GalaxiaIO.Idx ix : GalaxiaIO.leerIndice(c)) {
            String txt = GalaxiaIO.leerBlob(c, ix);
            ArrayList<Sys> got = new ArrayList<>();
            if (txt == null || !uni.cargarParcial(txt, got) || got.isEmpty()) continue;
            Sys s = got.get(0);
            s.gal = g.id;
            GalaxiaIO.Estr e = porId.get(ix.sysId);
            if (e != null) {
                s.ux = g.cx + e.rad * (float) Math.cos(e.ang); s.uy = g.cy + e.rad * (float) Math.sin(e.ang); s.uz = g.cz + e.z;
            }
            hechos.add(ix.sysId);
        }
        // 3) el resto se regenera de sus parámetros; su evolución (vueltas, vida) se pone al día de forma perezosa en Universo
        for (GalaxiaIO.Estr e : c.est) if (!hechos.contains(e.sysId) && !e.soloBlob) materializar(g, e, c.tCrea);
    }

    private void generarGalaxia(Galaxia g) {
        int n = Math.max(24, Math.min(90, (int) (60f * g.radio / 700f)));
        GalaxiaIO.Estr[] est = generarEstrellas(g, n, new Random(g.seed * 31L + 7L));
        g.est = est; g.tCrea = uni.t;
        for (GalaxiaIO.Estr e : est) materializar(g, e, uni.t);
    }

    private Sys materializar(Galaxia g, GalaxiaIO.Estr e, double tSync) {
        float ux = g.cx + e.rad * (float) Math.cos(e.ang), uy = g.cy + e.rad * (float) Math.sin(e.ang);
        uni.zCrear = g.metal(e.rad);
        Sys s = uni.crear(e.sysId, e.nombre, e.masa, e.temp, e.spin, 0, 0, e.rOut, ux, uy, e.seed, e.binaria, e.q, e.sep, e.tipo);
        s.uz = g.cz + e.z; s.gal = g.id; s.tSync = tSync;
        if (e.tipo == 0 || (e.tipo == 3 && e.binaria)) {
            Random rp = new Random(e.seed ^ 0x5DEECE66DL);
            uni.poblar(s, rp);
            uni.agregarDisco(s, 10 + rp.nextInt(50), rp.nextInt(6), e.rOut, e.seed);   // si poblar() lo dejó sin planetas, al menos tiene disco donde formarlos
        }
        return s;
    }

    /**
     * Agujero negro estelar con una estrella compañera (y planetas circumbinarios): {q, sep UA, riqueza de escombros 0..1} o null.
     * Sale de su propio generador (semilla del sistema + posición), así que no altera la secuencia aleatoria de la galaxia.
     */
    private static float[] companiera(int tipo, float masa, long seed, float ux, float uy) {
        if (tipo != 3 || masa > 40f) return null;                          // el supermasivo del centro no tiene compañera
        Random ar = new Random(seed ^ 0xB14C0L ^ ((long) (ux * 1000f) * 0x9E3779B97F4A7C15L) ^ (long) (uy * 1000f));
        if (ar.nextFloat() >= 0.5f) return null;
        float star = 0.4f + 1.1f * ar.nextFloat();                         // masa de la compañera (soles)
        float sep = 0.6f + 0.9f * ar.nextFloat();                          // lo bastante cerca para que su zona habitable quede dentro de la órbita estable
        return new float[]{Math.min(0.3f, star / Math.max(masa, 1f)), sep, ar.nextFloat()};
    }

    private static void ponerCompaniera(GalaxiaIO.Estr e, Galaxia g) {
        float ux = g.cx + e.rad * (float) Math.cos(e.ang), uy = g.cy + e.rad * (float) Math.sin(e.ang);
        float[] cb = companiera(e.tipo, e.masa, e.seed, ux, uy);
        if (cb == null) { if (e.tipo == 3) e.binaria = false; return; }
        e.binaria = true; e.q = cb[0]; e.sep = cb[1];
    }

    /** Las estrellas de una galaxia nueva: agujero negro central, núcleo denso y disco/halo con la forma que le toca. */
    private GalaxiaIO.Estr[] generarEstrellas(Galaxia g, int n, Random r) {
        ArrayList<GalaxiaIO.Estr> L = new ArrayList<>();
        float[] o = new float[5];
        double t0 = uni.t;
        boolean vieja = g.tipo == Galaxia.ELIPTICA;
        GalaxiaIO.Estr c = new GalaxiaIO.Estr();
        c.sysId = reservarId(); c.nombre = g.nombre + " A*"; c.masa = 4.0e5f; c.temp = 1800f; c.spin = 0.9f; c.rOut = 30f;
        c.seed = r.nextLong(); c.tipo = 3;
        L.add(c);
        int nn = Math.max(6, n / 4);
        for (int i = 0; i < nn; i++) {
            g.punto(r, o, true);
            GalaxiaIO.Estr e = new GalaxiaIO.Estr();
            e.rad = Math.max(o[0], 4f); e.ang = o[1] + g.giro(e.rad, t0, o); e.z = o[2];
            float[] et = new float[3];
            Galaxia.estrella(r, true, true, et);
            e.tipo = (byte) et[0]; e.masa = et[1]; e.temp = et[2];
            e.nombre = e.tipo == 3 ? Nombres.agujeroNegro(r) : Nombres.estrella(r);
            e.spin = 0.2f + 0.4f * r.nextFloat(); e.rOut = 30f + 20f * r.nextFloat(); e.seed = r.nextLong();
            e.sysId = reservarId();
            ponerCompaniera(e, g);
            L.add(e);
        }
        for (int i = 0; i < n; i++) {
            g.punto(r, o, false);
            GalaxiaIO.Estr e = new GalaxiaIO.Estr();
            e.rad = Math.max(o[0], 6f); e.ang = o[1] + g.giro(e.rad, t0, o); e.z = o[2];
            e.disco = true;
            float[] et = new float[3];
            Galaxia.estrella(r, vieja, false, et);
            e.tipo = (byte) et[0]; e.masa = et[1]; e.temp = et[2];
            e.binaria = e.tipo == 0 && r.nextFloat() < 0.25f;
            e.nombre = e.tipo == 3 ? Nombres.agujeroNegro(r) : Nombres.estrella(r);
            e.spin = 0.2f + 0.4f * r.nextFloat(); e.rOut = 30f + 40f * r.nextFloat(); e.seed = r.nextLong();
            e.q = 0.3f + 0.6f * r.nextFloat(); e.sep = 1f + 5f * r.nextFloat();
            e.sysId = reservarId();
            ponerCompaniera(e, g);
            L.add(e);
        }
        return L.toArray(new GalaxiaIO.Estr[0]);
    }

    /**
     * Universo del modo visitante: solo se elige la semilla del cosmos. Las galaxias (miles) no existen en memoria hasta que
     * te acercas a ellas; sus sistemas ya formados se generan entonces (ver gestionarGalaxias).
     */
    private void generarVisitante(long seed) {
        uni.cosmos = new Cosmos(seed);
        uni.cosmosFijado = true;
        idLibre = uni.nextSysId;
        sucio = true; cambioDesdeGuardado = true;
    }

    /** Crea un planeta o luna a mano en el sistema activo. hostId < 0: orbita las estrellas; si no, es luna de ese cuerpo. */
    public void crearCuerpo(final float masaTierras, final float gasFrac, final float dist, final float incl,
                            final String nombre, final int hostId) {
        post(() -> {
            Body b = uni.crearCuerpo(uni.activo, masaTierras, gasFrac, dist, incl, nombre, hostId);
            if (b != null) { sucio = true; planSucio = true; cambioDesdeGuardado = true; }
        });
    }

    public void mirar(final int bodyId) {
        post(() -> {
            watchId = bodyId; planSucio = true; vida.limpiar();
            Body b = uni.cuerpo(uni.activo, bodyId);
            if (b != null) { uni.asegurarTerreno(b); calc.pedir(b); }
        });
    }

    public void impacto(final int bodyId, final float u, final float v, final float size, final boolean cometa) {
        post(() -> {
            Body b = uni.cuerpo(uni.activo, bodyId);
            if (b != null) { uni.impacto(b, u, v, size, cometa); planSucio = true; sucio = true; cambioDesdeGuardado = true; }
        });
    }

    public void sembrar(final int bodyId) {
        post(() -> {
            Body b = uni.cuerpo(uni.activo, bodyId);
            if (b != null) { uni.sembrar(uni.activo, b); planSucio = true; sucio = true; cambioDesdeGuardado = true; }
        });
    }

    public void sembrarCriatura(final int bodyId, final float[] rasgos, final float u, final float v) {
        post(() -> {
            Body b = uni.cuerpo(uni.activo, bodyId);
            if (b != null) { uni.sembrarCriatura(uni.activo, b, rasgos, u, v); planSucio = true; sucio = true; cambioDesdeGuardado = true; }
        });
    }

    public void capturar(final int hostId, final int objId) {
        post(() -> {
            Sys a = uni.activo;
            Body h = uni.cuerpo(a, hostId), o = uni.cuerpo(a, objId);
            if (uni.capturar(a, h, o)) { planSucio = true; sucio = true; cambioDesdeGuardado = true; }
        });
    }

    public void moverOrbita(final int bodyId, final float r) {
        post(() -> {
            Body b = uni.cuerpo(uni.activo, bodyId);
            if (b != null) { uni.moverOrbita(uni.activo, b, r); sucio = true; planSucio = true; cambioDesdeGuardado = true; }
        });
    }

    public void guardarSync() {
        final CountDownLatch l = new CountDownLatch(1);
        post(() -> { try { guardarArchivo(); } finally { l.countDown(); } });
        try { l.await(2, TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
    }

    // ------------------------------------------------------------------ bucle
    @Override public void run() {
        cargarArchivo();
        if (visitante && !uni.cosmosFijado) {
            try { generarVisitante(System.nanoTime()); } catch (Throwable t) { System.err.println("adeus-sim: generar visitante falló: " + t); }
        }
        long ultimo = System.nanoTime();
        long ultimaPub = 0, ultimoPlan = 0, ultimoGuardado = System.currentTimeMillis();
        float pend = 0f, vidaPend = 0f;
        long ultimaVida = 0, ultimaCosmos = 0, ultimaGestion = 0;
        while (corre) {
            try {
                long dv = Depur.ini(Depur.SIM_VUELTA);
                Runnable r;
                boolean corrioCola = false;
                long tcola = Depur.ini(Depur.SIM_COLA);
                while ((r = cola.poll()) != null) { r.run(); corrioCola = true; }
                Depur.fin(Depur.SIM_COLA, tcola);
                if (corrioCola) {                              // entrar a un sistema: la foto nueva sale YA, antes de la vida pendiente
                    publicar();
                    ultimaPub = System.nanoTime() / 1_000_000L;
                    sucio = false;
                }

                long ahora = System.nanoTime();
                float dtReal = Math.min(0.1f, (ahora - ultimo) * 1e-9f);
                ultimo = ahora;
                float rt = rate;
                boolean avanzo = false;
                if (rt > 0f) {
                    pend += rt * dtReal;
                    long tav = Depur.ini(Depur.SIM_AVANZAR);
                    long t0 = System.nanoTime();
                    float hecho = 0f;
                    boolean recortado = false;
                    if (uni.activo == null) {                      // visor del universo: el tiempo pasa de golpe, sin integrar nada
                        uni.avanzar(pend);
                        hecho = pend; pend = 0f; avanzo = true;
                    } else while (pend > 1e-6f) {
                        float ch = Math.min(pend, CHUNK);
                        uni.avanzar(ch);
                        pend -= ch; hecho += ch; avanzo = true;
                        if (System.nanoTime() - t0 > PRESUPUESTO_NS) { recortado = true; break; }
                    }
                                        limitado = recortado;
                    if (dtReal > 0f) rateReal = rateReal * 0.9f + 0.1f * (hecho / dtReal);
                    cambioDesdeGuardado = true;
                    vidaPend += hecho;
                    Depur.fin(Depur.SIM_AVANZAR, tav);
                } else { pend = 0f; rateReal = 0f; limitado = false; }

                long ms = ahora / 1_000_000L;
                if (uni.activo == null && avanzo && ms - ultimaCosmos >= 300) {
                    long tsy = Depur.ini(Depur.SIM_SYNC);
                    boolean cambio = uni.sincronizarTodos();
                    Depur.fin(Depur.SIM_SYNC, tsy);
                    if (cambio) sucio = true;
                    ultimaCosmos = ms;
                }
                if (ms - ultimaVida >= 20) {
                    long tfv = Depur.ini(Depur.SIM_FOTOVIDA);
                    uni.acumularActiva(watchId);
                    if (vidaPend > 0f) {
                        Sys sa = uni.activo;
                        Body wb = sa == null ? null : uni.cuerpo(sa, watchId);
                        if (wb != null && !wb.star && wb.life != null && !wb.name.isEmpty()) {
                            uni.asegurarTerreno(wb);
                            vida.alimentar(wb, uni.entorno(sa, wb), vidaPend * Universo.BIO);
                        }
                        vida.tiempo(vidaPend);
                        vidaPend = 0f;
                    }
                    ultimaVida = ms;
                    Depur.fin(Depur.SIM_FOTOVIDA, tfv);
                }
                if (ms - ultimaGestion >= 250) {
                    long tgg = Depur.ini(Depur.SIM_GESTION);
                    gestionarGalaxias(); ultimaGestion = ms;
                    Depur.fin(Depur.SIM_GESTION, tgg);
                }
                if ((avanzo || sucio) && ms - ultimaPub >= 30) { publicar(); ultimaPub = ms; sucio = false; }
                if (watchId >= 0 && (planSucio || (avanzo && ms - ultimoPlan >= PLAN_MS))) {
                    publicarPlaneta(); ultimoPlan = ms; planSucio = false;
                }
                long wall = System.currentTimeMillis();
                if (cambioDesdeGuardado && wall - ultimoGuardado > AUTOGUARDADO_MS) {
                    guardarArchivo(); ultimoGuardado = wall;
                }
                Depur.fin(Depur.SIM_VUELTA, dv);
                try { Thread.sleep(rt > 0f ? 1 : 8); } catch (InterruptedException e) { return; }
            } catch (Throwable t) {
                Depur.limpiarGrupo(Depur.G_FIS);
                System.err.println("adeus-sim: " + t);
                t.printStackTrace();
                try { Thread.sleep(50); } catch (InterruptedException e) { return; }
            }
        }
    }

    // ------------------------------------------------------------------ publicación
    private void publicar() {
        long t = Depur.ini(Depur.SIM_PUBLICAR);
        try { publicarInt(); } finally { Depur.fin(Depur.SIM_PUBLICAR, t); }
    }

    private void publicarInt() {
        Snap s = new Snap();
        s.t = uni.t; s.rate = rate; s.rateReal = rateReal; s.limitado = limitado;
        int ns = uni.sistemas.size();
        s.ns = ns; s.sId = new int[ns]; s.sNombre = new String[ns];
        s.sVida = new byte[ns]; s.sVidaId = new int[ns]; s.sVidaNom = new String[ns];
        s.sUx = new float[ns]; s.sUy = new float[ns]; s.sUz = new float[ns]; s.sTipo = new byte[ns]; s.sTemp = new float[ns];
        for (int i = 0; i < ns; i++) {
            Sys q = uni.sistemas.get(i);
            s.sId[i] = q.id; s.sNombre[i] = q.nombre; s.sUx[i] = q.ux; s.sUy[i] = q.uy; s.sUz[i] = q.uz; s.sTipo[i] = q.cuerpos.isEmpty() ? 0 : q.cuerpos.get(0).tipoEst; s.sTemp[i] = q.temp;
            if (q == uni.activo || q.vidaClave != q.tSync) {
                byte mejor = 0; int mid = -1; String mnom = "";
                for (Body b : q.cuerpos) {
                    if (b.star || b.life == null || b.name.isEmpty()) continue;
                    Life lf = b.life;
                    if (lf.extinta()) continue;
                    int nv = lf.nivel;
                    if (nv > mejor) { mejor = (byte) nv; mid = b.id; mnom = b.name; }
                }
                q.vidaMejor = mejor; q.vidaMid = mid; q.vidaMnom = mnom; q.vidaClave = q.tSync;
            }
            s.sVida[i] = q.vidaMejor; s.sVidaId[i] = q.vidaMid; s.sVidaNom[i] = q.vidaMnom;
        }
        s.idLibre = uni.nextSysId;
        idLibre = uni.nextSysId;
        Sys a = uni.activo;
        if (a != null) {
            int n = a.cuerpos.size();
            s.activoId = a.id; s.n = n; s.nEstrellas = a.nEstrellas();
            s.id = new int[n]; s.star = new boolean[n];
            s.x = new float[n]; s.y = new float[n]; s.z = new float[n]; s.m = new float[n]; s.gasF = new float[n];
            s.T = new float[n]; s.hab = new float[n]; s.water = new float[n]; s.atm = new float[n]; s.sTempK = new float[n];
            s.name = new String[n]; s.clase = new String[n]; s.vida = new byte[n]; s.tipoEst = new byte[n]; s.gig = new float[n];
            s.host = new int[n]; s.lunaA = new float[n];
            for (int i = 0; i < n; i++) {
                Body b = a.cuerpos.get(i);
                s.id[i] = b.id; s.star[i] = b.star;
                s.x[i] = b.x; s.y[i] = b.y; s.z[i] = b.z; s.m[i] = b.m; s.gasF[i] = b.gasFrac();
                s.name[i] = b.name; s.sTempK[i] = b.temp; s.tipoEst[i] = b.tipoEst; s.gig[i] = b.gig;
                s.host[i] = b.host; s.lunaA[i] = b.lunaA;
                if (!b.star && !b.name.isEmpty()) {
                    float teq = uni.teq(a, b);
                    s.T[i] = uni.temp(a, b);
                    s.hab[i] = uni.hab(a, b);
                    s.water[i] = b.water;
                    s.atm[i] = b.gasFrac() >= 0.25f ? 9f : uni.atmEf(b, teq);
                    s.clase[i] = uni.clase(a, b);
                    s.vida[i] = (byte) (b.life == null || b.life.extinta() ? 0 : b.life.nivel);
                }
            }
            s.lum = a.lum();
            float[] hz = Sys.zonaHabitable(s.lum, a.tefEstelar()); s.hzIn = hz[0]; s.hzOut = hz[1];
            s.frost = 2.7f * (float) Math.sqrt(s.lum);
            float[] cm = a.cm(); s.cmx = cm[0]; s.cmy = cm[1]; s.cmz = cm[2];
            s.spin = a.spin; s.mEstelar = a.masaEstelar();
        }
        s.ng = uni.galaxias.size();
        s.cosmosSeed = uni.cosmos.semilla;
        s.gCopia = new Galaxia[s.ng];
        s.gId = new int[s.ng]; s.gNombre = new String[s.ng]; s.gRadio = new float[s.ng]; s.gX = new float[s.ng]; s.gY = new float[s.ng]; s.gZ = new float[s.ng];
        for (int i = 0; i < s.ng; i++) {
            Galaxia g = uni.galaxias.get(i);
            s.gId[i] = g.id; s.gRadio[i] = g.radio; s.gNombre[i] = g.nombre; s.gX[i] = g.cx; s.gY[i] = g.cy; s.gZ[i] = g.cz;
            s.gCopia[i] = Galaxia.esProcedural(g.id) ? null : g.copia();     // las del cosmos las dibuja el render desde la semilla
        }
        s.resumen = uni.resumen.toArray(new String[0]); s.resumenAnios = uni.resumenAnios;
        s.resumenId = uni.resumenSis; s.resumenSeq = uni.resumenSeq;
        s.vidaPend = (float) uni.deudaActiva(); s.vidaPend0 = (float) uni.deudaIni;
        s.arbol = uni.arbolActivo();
        snap = s;
    }

    private void publicarPlaneta() {
        long t = Depur.ini(Depur.SIM_PLANETA);
        try { publicarPlanetaInt(); } finally { Depur.fin(Depur.SIM_PLANETA, t); }
    }

    private void publicarPlanetaInt() {
        Sys a = uni.activo;
        Body b = uni.cuerpo(a, watchId);
        if (a == null || b == null || b.dead || b.name.isEmpty()) { vida.limpiar(); return; }
        uni.asegurarTerreno(b);
        PlanetV p = new PlanetV();
        p.id = b.id; p.ver = ++ver; p.name = b.name; p.clase = uni.clase(a, b);
        float teq = uni.teq(a, b);
        p.T = uni.temp(a, b); p.teq = teq; p.water = b.water; p.gasF = b.gasFrac(); p.me = b.me();
        p.gaseoso = p.gasF >= 0.25f;
        p.atm = p.gaseoso ? 9f : uni.atmEf(b, teq);
        p.tipo = uni.tipo(a, b); p.hab = uni.hab(a, b);
        p.g = Math.min(6f, (float) Math.pow(Math.max(p.me, 0.01f), 0.46));
        p.seed = b.seed; p.hgt = b.hgt; p.crat = b.crat;
        Life.Env e = uni.entorno(a, b);
        p.level = e.level; p.liquido = e.level >= 0f;
        p.starT = a.temp > 0f ? a.temp : 5772f;
        p.light = Math.max(0f, Math.min(1f, e.light));
        float fr = (float) (Math.abs(Math.sin(b.seed * 12.9898) * 43758.5453) % 1.0);
        p.dayH = 8f + 40f * fr;
        p.cielo = cieloDe(a, b, p.dayH);
        Life l = b.life;
        p.vidaTxt = l == null ? "Sin vida" : "";      // con vida, la completa el hilo de la vida
        vida.base(p, l, e);
    }

    /** Cuerpos que se ven en el cielo de un mundo: sus lunas y, si él mismo es luna, su planeta anfitrión. */
    private PlanetV.Cielo[] cieloDe(Sys a, Body b, float dayH) {
        ArrayList<PlanetV.Cielo> L = new ArrayList<>();
        if (a.cuerpos.isEmpty()) return new PlanetV.Cielo[0];
        Body st = a.cuerpos.get(0);
        float sa = (float) Math.atan2(st.z - b.z, st.x - b.x);
        float[] cm = a.cm();
        float mt = a.masaEstelar();
        float dx0 = b.x - cm[0], dz0 = b.z - cm[2];
        float r0 = (float) Math.sqrt(dx0 * dx0 + dz0 * dz0);
        double wS = (mt > 0f && r0 > 0.05f) ? Math.sqrt((double) Universo.G * mt / ((double) r0 * r0 * r0)) : 0.0;
        for (Body c : a.cuerpos) {
            if (c == b || c.star || c.dead) continue;
            if (c.host == b.id) L.add(cuerpoCielo(c, b, c.lunaA, c.m + b.m, sa, wS, dayH, false));
        }
        if (b.host >= 0) {
            Body h = uni.cuerpo(a, b.host);
            if (h != null && !h.dead) L.add(cuerpoCielo(h, b, b.lunaA, h.m + b.m, sa, wS, dayH, true));
        }
        return L.toArray(new PlanetV.Cielo[0]);
    }

    private PlanetV.Cielo cuerpoCielo(Body c, Body b, float dist, float msum, float sa, double wS, float dayH, boolean anfitrion) {
        float dx = c.x - b.x, dz = c.z - b.z;
        float d = Math.max(dist > 0f ? dist : (float) Math.sqrt(dx * dx + dz * dz), 1e-6f);
        PlanetV.Cielo k = new PlanetV.Cielo();
        k.nombre = c.name;
        float rad = 4.26e-5f * (float) Math.cbrt(Math.max(c.m / Universo.ME, 1e-6f)) * (1f + 0.5f * c.gasFrac());
        k.radAng = (float) Math.atan(rad / d);
        double fase = (Math.atan2(dz, dx) - sa) / (2.0 * Math.PI);
        fase -= Math.floor(fase);
        k.fase0 = (float) fase;
        double w = Math.sqrt((double) Universo.G * msum / ((double) d * d * d));
        k.ciclosDia = (float) ((w - wS) / (2.0 * Math.PI) * dayH / 8766.0);
        k.fijo = anfitrion;
        k.az = 0.8f + ((c.id * 0.6180339f) % 1f - 0.5f) * 1.2f;
        if (c.gasFrac() >= 0.25f) { k.r = 0.86f; k.g = 0.72f; k.b = 0.54f; } else { k.r = 0.66f; k.g = 0.64f; k.b = 0.60f; }
        return k;
    }

    static String textoVida(Life l, boolean gas) {
        if (l.extinta()) return "Vida extinta";
        switch (l.nivel) {
            case 1: return gas ? "Microbios en suspensión" : "Microorganismos";
            case 2: return gas ? "Nubes teñidas de vida" : "Mares verdosos";
            case 3: return "Algas y fondos vivos";
            case 4: return "Vegetación en tierra";
            case 5: return gas ? "Fauna flotante" : "Fauna en los mares";
            case 7: return "Vida inteligente";
            case 8: return "Civilización";
            default: return "Fauna terrestre";
        }
    }

    // ------------------------------------------------------------------ guardado (hilo de simulación)
    private void guardarArchivo() {
        long t = Depur.ini(Depur.SIM_GUARDAR);
        try { guardarArchivoInt(); } finally { Depur.fin(Depur.SIM_GUARDAR, t); }
    }

    private void guardarArchivoInt() {
        try {
            HashSet<Integer> enArchivo = new HashSet<>();           // primero cada galaxia abierta a su archivo, luego el guardado general
            for (Galaxia g : new ArrayList<>(uni.galaxias)) {
                if (!Galaxia.esProcedural(g.id) || !(g.tocada || uni.hayVida(g))) continue;
                if (guardarGalaxia(g)) enArchivo.add(g.id); else g.tocada = true;
            }
            String txt = uni.serializar(enArchivo);
            File tmp = new File(archivo.getPath() + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(txt.getBytes(StandardCharsets.UTF_8)); o.getFD().sync(); }
            if (!tmp.renameTo(archivo)) {
                archivo.delete();
                if (!tmp.renameTo(archivo)) System.err.println("adeus-sim: no se pudo renombrar el guardado");
            }
            cambioDesdeGuardado = false;
        } catch (Throwable t) {
            System.err.println("adeus-sim: guardado falló: " + t);
        }
    }

    private void cargarArchivo() {
        try {
            if (archivo.exists()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (InputStream in = new FileInputStream(archivo)) {
                    byte[] buf = new byte[65536]; int k;
                    while ((k = in.read(buf)) > 0) bo.write(buf, 0, k);
                }
                uni.cargar(new String(bo.toByteArray(), StandardCharsets.UTF_8));
                if (!visitante && uni.cosmos.semilla == Universo.SEMILLA_DEF) uni.cosmos = new Cosmos(Cosmos.VACIO);
            }
        } catch (Throwable t) {
            System.err.println("adeus-sim: carga falló: " + t);
        }
        idLibre = uni.nextSysId;
        sucio = true;
    }
}
