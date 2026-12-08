package com.lexus2026.adeux.logica;

import static com.lexus2026.adeux.logica.Util.*;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Random;

/**
 * Ecosistema de un planeta. La vida NO es un número: es un conjunto de linajes (especies) con rasgos
 * heredables que se reparten por el mapa. Nadie decide qué pasa: los linajes mutan al azar, y los que
 * rinden más en ese ambiente prosperan y los demás se extinguen.
 *
 *  - Siembra: 3 cepas de microorganismos en unas pocas celdas.
 *  - Un linaje que "rinde más" anclándose al fondo/suelo y comiendo roca/luz se vuelve planta primitiva.
 *  - Un linaje que muta a heterótrofo se come a los demás: depredador.
 *  - Cada linaje tiene un plan corporal: número de células (lc = log2) y proporción de tipos de célula (fotosintéticas,
 *    digestivas, móviles, sensoriales, estructurales). La complejidad, el modo de vida (sin fotosíntesis = heterótrofo), la
 *    dieta efectiva y el tamaño salen de ese plan, con costos de mantenimiento y de soporte reales.
 *  - La complejidad sube lentamente: los cuerpos grandes sombrean, se defienden y cazan mejor, pero cuestan más y necesitan soporte.
 *  - La fotosíntesis oxida el planeta; sin oxígeno no hay ozono (la tierra firme es letal por UV) ni animales grandes.
 *  - El salto a tierra depende de que un linaje gane tolerancia a la tierra a tiempo. Puede no ocurrir nunca.
 *
 * Tiempo interno en Myr de vida (se muestra siempre en años de juego: 1 año de juego = Universo.BIO Myr).
 * Toda esta clase corre en el hilo de simulación. No depende de libgdx.
 */
public final class Life {
    public static final int W = Terreno.W, H = Terreno.H, N = Terreno.N;
    public static final float STEP = 0.5f;      // Myr por subpaso
    static final float MUT = 0.18f;             // frecuencia de mutación (ver calibración)
    static final float KNU = 0.5f;              // nutriente contenido en una celda llena de biomasa (por unidad de necesidad)
    // genes morfológicos (0..1; 0.5 = forma neutra): cómo se ve el linaje en 2D y en 3D. Mutan junto con el resto de los rasgos.
    public static final int MN = 15, M_LARGO = 0, M_ALTO = 1, M_CABEZA = 2, M_PATAS = 3, M_COLA = 4, M_ALETA = 5, M_OJOS = 6,
            M_ORNATO = 7, M_PATRON = 8, M_MATIZ2 = 9, M_COLOR = 10, M_FROND = 11, M_ESCALA = 12, M_TIPO = 13, M_ANCHO = 14;
    static final float JOVEN = 15f;             // Myr durante los que un linaje recién nacido está protegido del reemplazo

    public static final class Sp {
        public int id, parent;
        public boolean hetero, anchored;
        public float tOpt = 290f, tTol = 25f;
        public float photo = 0.8f;      // 0 = vive de la roca, 1 = vive de la luz
        public float r = 0.12f;         // crecimiento base por Myr
        public float mov = 0.15f;       // movilidad (difusión)
        public float c = 0.02f;         // complejidad 0..1 (también el tamaño del cuerpo)
        public float tierra = 0f;       // tolerancia a la tierra firme 0..1
        public float hue = 0.33f;       // pigmento
        public float birth;
        // metabolismo
        public float aer = 0.25f;       // 0 anaerobio estricto (el O2 lo envenena) .. 1 aerobio (rinde más con O2)
        public float needN = 0.5f;      // nutrientes que necesita por unidad de biomasa
        public float fix = 0f;          // fijación de nitrógeno del aire (reduce lo que toma del suelo)
        public float uvT = 0f;          // protección propia contra el ultravioleta
        public float eff = 1f;          // eficiencia energética (mitocondrias)
        public float dA = 0.5f, dH = 0.5f, dD = 0f;   // dieta (heterótrofos): plantas, animales, materia muerta
        // plan corporal: lc = log2 del número de células (0 = unicelular); fracciones de cada tipo de célula (suman 1)
        public float lc = 0f;
        public float cF = 1f, cD = 0f, cM = 0f, cS = 0f, cE = 0f;   // fotosintéticas, digestivas, móviles, sensoriales, estructurales
        public float crowd;             // saturación del mar donde vive (no se guarda)
        public float mutAcum;
        public float[] suit;
        public int suitVer = -1, suitSig;
        public float mente = 0f;        // inteligencia 0..1: cerebro, aprendizaje, herramientas (solo heterótrofos grandes)
        public float[] morf = new float[MN];
        { java.util.Arrays.fill(morf, 0.5f); }

        Sp copy() {
            Sp s = new Sp();
            s.mente = mente;
            s.parent = id; s.hetero = hetero; s.anchored = anchored; s.tOpt = tOpt; s.tTol = tTol; s.photo = photo;
            s.r = r; s.mov = mov; s.c = c; s.tierra = tierra; s.hue = hue;
            s.aer = aer; s.needN = needN; s.fix = fix; s.uvT = uvT; s.eff = eff; s.dA = dA; s.dH = dH; s.dD = dD;
            s.lc = lc; s.cF = cF; s.cD = cD; s.cM = cM; s.cS = cS; s.cE = cE;
            s.morf = morf.clone();
            return s;
        }

        /** Diferenciación 0..1: cuántos tipos de célula hay y qué tan repartidos (0 si es unicelular). */
        public float dif() {
            if (lc < 1f) return 0f;
            float q = cF * cF + cD * cD + cM * cM + cS * cS + cE * cE;
            return clamp((1f - q) / 0.8f, 0f, 1f);
        }

        /** La complejidad sale del plan corporal: tamaño (número de células) y diferenciación. */
        public void derivar() {
            lc = clamp(lc, 0f, 22f);
            c = clamp(0.02f + 0.68f * lc / 20f + 0.3f * dif(), 0f, 1f);
        }

        /** Hace valer el modo de vida: heterótrofo = ninguna célula fotosintética; autótrofo = al menos 30 % de ellas. */
        public void fijarTrofia() {
            if (lc < 1f) { cF = hetero ? 0f : 1f; cD = hetero ? 1f : 0f; cM = 0f; cS = 0f; cE = 0f; return; }
            if (hetero) {
                float t = cD + cM + cS + cE;
                if (t < 1e-3f) { cF = 0f; cD = 0.5f; cM = 0.25f; cS = 0.1f; cE = 0.15f; return; }
                cF = 0f; cD /= t; cM /= t; cS /= t; cE /= t;
                if (cD < 0.1f) { float k = 0.9f / Math.max(1e-3f, 1f - cD); cM *= k; cS *= k; cE *= k; cD = 0.1f; }
            } else {
                float t = cF + cD + cM + cS + cE;
                if (t < 1e-3f) { cF = 0.7f; cD = 0f; cM = 0f; cS = 0f; cE = 0.3f; return; }
                cF /= t; cD /= t; cM /= t; cS /= t; cE /= t;
                if (cF < 0.3f) { float k = 0.7f / Math.max(1e-3f, 1f - cF); cD *= k; cM *= k; cS *= k; cE *= k; cF = 0.3f; }
            }
        }

        /** Dado el plan de células actual, fija el tamaño del cuerpo para que la complejidad sea c0 (partidas viejas y genomas). */
        public void desdeC(float c0) {
            float x = clamp(c0 - 0.02f, 0f, 1f);
            lc = 1f;                                           // provisional: dif() mide la diferenciación del plan
            float sub = (x - 0.3f * dif()) / 0.68f * 20f;
            lc = clamp(sub >= 1f ? sub : Math.min(0.99f, x / 0.68f * 20f), 0f, 22f);
            fijarTrofia();
            derivar();
        }

        /** Plan por defecto de un linaje que no lo trae (partidas anteriores). */
        void planPorDefecto() {
            if (hetero) { cF = 0f; cD = 0.5f; cM = 0.25f; cS = 0.1f; cE = 0.15f; }
            else { cF = 0.7f; cD = 0f; cM = 0f; cS = 0f; cE = 0.3f; }
            desdeC(c);
        }
    }

    /** Condiciones del planeta en este instante (las fija Universo). */
    public static final class Env {
        public float T, teq, light, atm, me;
        public float level = -1f;       // nivel del mar en alturas del relieve (-1 = sin mar líquido)
        public boolean gas;
        public float[] hgt;
        public float[] perfil;
    }

    /** Capas ya agregadas para dibujar (0..255). */
    public static final class Capas {
        public final byte[] plank = new byte[N], bent = new byte[N], flora = new byte[N],
                fauna = new byte[N], micro = new byte[N], hue = new byte[N], sess = new byte[N], lin = new byte[N];
    }

    public final ArrayList<Sp> sp = new ArrayList<>();
    public final ArrayList<float[]> n = new ArrayList<>();
    public volatile float edad, o2;               // las lee el render/la foto desde otros hilos
    public float ferr, oscuro, acc, seedL;
    public float co2 = -1f;                       // CO2 relativo del planeta (se fija al iniciar)
    private final float[] nut = new float[N], det = new float[N];   // nutrientes y materia orgánica muerta por celda
    private boolean recInit;
    public int nextId = 1;
    public boolean gas;
    public volatile int nivel = 1;
    // civilizaciones (ver civPaso): la actual o, si ya cayó, la última
    public volatile Civ civ;
    public final ArrayList<String> civHist = new ArrayList<>();
    public int civN;                              // cuántas civilizaciones nacieron en este mundo
    public float civEspera;                       // años de juego que faltan para que pueda surgir otra

    // cachés (no se guardan)
    private float[] cv;
    private static final float[] LATL = new float[H];
    private final float[] Tc = new float[N], Lc = new float[N], wet = new float[N], dep = new float[N];
    private final boolean[] sea = new boolean[N];
    private float lastLevel = -9f; private boolean lastSea; private int nSea;
    private float[][] SUIT = new float[0][], DN = new float[0][];
    private void capacidad(int S) {
        if (SUIT.length >= S) return;
        int c = Math.max(S, SUIT.length + SUIT.length / 2 + 8);
        float[][] a = new float[c][], b = new float[c][];
        for (int i = 0; i < c; i++) {
            a[i] = i < SUIT.length ? SUIT[i] : null;
            b[i] = i < DN.length ? DN[i] : new float[N];
        }
        SUIT = a; DN = b;
    }

    public static volatile int focoX = -1, focoY = -1;
    static final int NBIN = 12, ADAPT_CADA = 8, TAU_LEAP = 4, RFOCO = 28;
    static final float ADAPT_T = 0.02f, ADAPT_P = 0.01f;
    private static final float[][] KER = new float[NBIN][NBIN];
    private static final float[] ARR = new float[258];
    static {
        for (int bp = 0; bp < NBIN; bp++) for (int bq = 0; bq < NBIN; bq++) {
            float z = 2f * (bp - bq) - 0.5f;
            float sg = z < 0f ? 1.5f : 9f;
            KER[bp][bq] = (float) Math.exp(-z * z / (2f * sg * sg));
        }
        for (int i = 0; i < ARR.length; i++) ARR[i] = (float) Math.exp(-1.2f + 2.1f * i / 256f);
    }

    private static float arr(float T, float topt) {
        float x = 7543f * (T - topt) / (Math.max(T, 150f) * Math.max(topt, 150f));
        if (x < -1.2f) x = -1.2f; else if (x > 0.9f) x = 0.9f;
        float f = (x + 1.2f) * (256f / 2.1f);
        int i = (int) f;
        if (i > 256) i = 256;
        float a = f - i;
        return ARR[i] + (ARR[i + 1] - ARR[i]) * a;
    }

    private long envKey = Long.MIN_VALUE;
    private int envVer, pasoN;
    private final byte[] marca = new byte[N], scratch = new byte[N];
    private final int[] ua = new int[N], unid = new int[N];
    private int nUa;
    private int[][] actL = new int[0][];
    private int[] nAct = new int[0];
    private final byte[] blkSt = new byte[(W >> 2) * (H >> 2)];
    private float[] gT = new float[0], gP = new float[0];
    private float[] pAtk, pYO, pNeedE, pMovE, pFsW, pFsL, pFAuto, pFDig, pArm, pXc, pEfS, pDHe, pKM;
    private int[] pBin;
    private Sp[] pP;
    private float pDt, pUvDose, pLimC, pDecK;

    private static int firma(Sp p, float pf) {
        int h = Math.round(p.tOpt * 20f);
        h = h * 31 + Math.round(p.tTol * 20f);
        h = h * 31 + Math.round(p.tierra * 100f);
        h = h * 31 + (p.anchored ? 1 : 0);
        h = h * 31 + Math.round(pf * 100f);
        return h;
    }

    private long claveEnv(Env e) {
        long k = gas ? 1L : 0L;
        k = k * 1000003L + Math.round(e.T * 4f);
        k = k * 1000003L + Math.round(e.teq * 4f);
        k = k * 1000003L + Math.round(e.light * (1f - 0.85f * oscuro) * 400f);
        k = k * 1000003L + Math.round(e.atm * 100f);
        k = k * 1000003L + Math.round(e.level * 500f);
        k = k * 1000003L + (e.hgt == null ? 0 : System.identityHashCode(e.hgt));
        if (e.perfil != null) for (int i = 0; i < e.perfil.length; i++) k = k * 31L + Math.round(e.perfil[i] * 4f);
        return k;
    }
    private final int[] QUEUE = new int[N], DIST = new int[N];

    private static final float[] EXPT = new float[258];
    static { for (int i = 0; i < EXPT.length; i++) EXPT[i] = (float) Math.exp(-i / 32.0); }
    /** exp(-z2) por tabla (z2 en 0..8). */
    static float fexp(float z2) {
        if (z2 >= 8f) return 0f;
        float f = z2 * 32f; int i = (int) f; float a = f - i;
        return EXPT[i] + (EXPT[i + 1] - EXPT[i]) * a;
    }

    static { for (int y = 0; y < H; y++) LATL[y] = 0.35f + 0.65f * (float) Math.pow(Terreno.COSLAT[y], 0.6); }

    public Life(float seed, boolean gas, Random r) {
        this.seedL = seed; this.gas = gas;
        ferr = 0.4f + 0.6f * r.nextFloat();
        initCv();
    }

    private void initCv() {
        if (!gas) return;
        cv = new float[N];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int i = x + y * W;
            float a = Terreno.esfera(i, 1.4f, seedL + 3f), b = Terreno.esfera(i, 3.1f, seedL + 8f);
            float v = 0.5f + 0.4f * (float) Math.sin(Terreno.LAT[y] * 9f + 4f * (a - 0.5f)) + 0.4f * (b - 0.5f);
            cv[i] = v < 0 ? 0 : v > 1 ? 1 : v;
        }
    }

    public boolean extinta() { return sp.isEmpty(); }

    // ------------------------------------------------------------------ siembra
    private static final float[] PALETA = {0.33f, 0.40f, 0.27f, 0.47f, 0.0f, 0.95f, 0.78f, 0.12f};

    public synchronized void sembrar(Env e, Random r) {
        entorno(e);
        for (int k = 0; k < 3; k++) {
            Sp p = new Sp();
            p.id = nextId++; p.birth = edad;
            p.tOpt = (gas ? e.teq * 1.55f : e.T) + (float) r.nextGaussian() * 18f;
            p.tTol = 22f + 10f * r.nextFloat();
            p.photo = k < 2 ? 0.85f : 0.15f;
            p.aer = o2 > 0.15f ? 0.35f : 0.08f;
            p.r = 0.15f + 0.06f * r.nextFloat();
            p.mov = 0.12f + 0.10f * r.nextFloat();
            p.hue = PALETA[r.nextInt(PALETA.length)];
            for (int i = 0; i < MN; i++) p.morf[i] = clamp(0.5f + (float) r.nextGaussian() * 0.13f, 0f, 1f);   // cada cepa con su propia forma
            float[] d = new float[N];
            int best = -1; float bs = -1f;
            for (int t = 0; t < 400; t++) {
                int c = r.nextInt(N);
                float su = suitab(p, c, e, factorPresion(e));
                if (su > bs) { bs = su; best = c; }
            }
            if (best >= 0) {
                int cx = best % W, cy = best / W;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int yy = cy + dy; if (yy < 0 || yy >= H) continue;
                    int xx = (cx + dx + W) % W;
                    d[xx + yy * W] = (dx == 0 && dy == 0) ? 0.08f : 0.04f;
                }
            }
            sp.add(p); n.add(d);
        }
    }

    /** Siembra un linaje del jugador (rasgos en el formato de Genes.rasgos) alrededor del punto (u, v). */
    public synchronized boolean sembrarCriatura(Env e, float[] t, float u, float v) {
        if (t == null || t.length < 10) return false;
        entorno(e);
        Sp p = new Sp();
        p.id = nextId++; p.birth = edad;
        p.tOpt = t[0]; p.tTol = t[1]; p.photo = t[2]; p.r = t[3]; p.mov = t[4]; p.c = t[5];
        p.tierra = t[6]; p.hue = t[7]; p.hetero = t[8] > 0.5f; p.anchored = t[9] > 0.5f;
        if (t.length >= 18) {
            p.aer = t[10]; p.needN = t[11]; p.fix = t[12]; p.uvT = t[13]; p.eff = t[14];
            p.dA = t[15]; p.dH = t[16]; p.dD = t[17];
        }
        if (t.length >= 24) {
            p.lc = t[18]; p.cF = t[19]; p.cD = t[20]; p.cM = t[21]; p.cS = t[22]; p.cE = t[23];
            p.fijarTrofia(); p.derivar();
        } else p.planPorDefecto();
        if (t.length >= 24 + MN) for (int i = 0; i < MN; i++) p.morf[i] = clamp(t[24 + i], 0f, 1f);
        float[] d = new float[N];
        int cx = Math.floorMod((int) (u * W), W);
        int cy = Math.max(0, Math.min(H - 1, (int) (v * H)));
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            int yy = cy + dy; if (yy < 0 || yy >= H) continue;
            int xx = Math.floorMod(cx + dx, W);
            d[xx + yy * W] = (dx == 0 && dy == 0) ? 0.12f : 0.06f;
        }
        sp.add(p); n.add(d);
        return true;
    }

    // ------------------------------------------------------------------ eventos
    /** Impacto: borra la vida del área y enfría la luz (invierno de impacto). */
    public synchronized void impactoLocal(float u, float v, float size) {
        float lon = u * 6.2831855f, lat = (v - 0.5f) * (float) Math.PI;
        float cl = (float) Math.cos(lat);
        float cx = cl * (float) Math.cos(lon), cy = (float) Math.sin(lat), cz = cl * (float) Math.sin(lon);
        float rad = size * 0.035f * 1.6f;
        float lim = (float) Math.cos(Math.min(3f, rad));
        for (int i = 0; i < N; i++) {
            if (Terreno.CX[i] * cx + Terreno.CY[i] * cy + Terreno.CZ[i] * cz < lim) continue;
            float muerto = 0f;
            for (float[] d : n) { muerto += d[i]; d[i] = 0f; }
            det[i] = Math.min(1f, det[i] + 0.3f * muerto);
        }
        oscuro = Math.min(1f, oscuro + size * 0.05f);
    }

    /** Colisión de planetas/escombro grande: mata una fracción y oscurece. */
    public synchronized void golpe(float frac, Random r) {
        if (frac <= 0) return;
        float u = r.nextFloat(), v = r.nextFloat();
        impactoLocal(u, v, Math.min(60f, 4f + frac * 400f));
    }

    // ------------------------------------------------------------------ física del ecosistema
    /**
     * Avanza el ecosistema. El bloqueo se toma paso a paso (no durante todo el avance), de modo que quien lea o
     * modifique este ecosistema desde otro hilo espera como mucho un paso.
     */
    public void avanzar(float dtMyr, Env e, Random rnd) {
        synchronized (this) {
            if (sp.isEmpty()) return;
            consolidar();
            if (!(dtMyr > 0f) || Float.isInfinite(dtMyr)) return;
            if (!(acc >= 0f) || Float.isInfinite(acc)) acc = 0f;
            acc = Math.min(acc + dtMyr, 8f * STEP);
        }
        float usado = 0f;
        for (int k = 0; k < 8; k++) {
            synchronized (this) {
                if (!(acc >= 1.0e-4f) || sp.isEmpty()) { if (!(acc >= 0f)) acc = 0f; break; }
                float d = Math.min(acc, STEP);
                paso(e, rnd, d);
                acc -= d; usado += d;
            }
            try { Thread.sleep(1); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
        }
        synchronized (this) {
            if (usado > 0f) civPaso(usado, e, rnd);
        }
    }

    // ------------------------------------------------------------------ salto evolutivo (incremental)
    /** Foto del árbol de linajes durante un salto evolutivo, para dibujarlo en pantalla (inmutable una vez publicada). */
    public static final class ArbolV {
        public int[] id, par;
        public float[] nac;          // fecha de nacimiento de cada linaje vivo
        public float e0, e1;         // edad del ecosistema al empezar y al terminar el salto
        public float prog;           // 0..1
        public int hechos, total, vivos;
        public boolean activo;
        public String nombre = "";
    }

    static final int LOTE = 8;
    private float sjMyr, sjE0, sjDtLote, sjAmb;
    private int sjK, sjDone, sjFase, sjAsent;       // sjFase: 0 = sin salto, 1 = ramificando, 2 = asentando
    private long sjFin;
    public volatile ArbolV arbolV;

    public synchronized boolean saltoActivo() { return sjFase != 0; }

    /** El árbol se muestra mientras el salto avanza y unos segundos después. */
    public boolean arbolVisible() { return arbolV != null && (sjFase != 0 || System.nanoTime() - sjFin < 6_000_000_000L); }

    /**
     * Empieza un salto evolutivo: pone al día el ecosistema tras una ausencia larga SIN simularla paso a paso. Los linajes
     * actuales son los fundadores de un árbol que se arma al vuelo: de ellos brotan descendientes (con las mismas
     * mutaciones que en la simulación real) y entre ramificaciones se aplican selección y extinciones en forma cerrada.
     * Cuántos linajes nacen depende del planeta (más benigno = más rápido). No hace nada por sí solo: se avanza con saltoPaso.
     */
    public synchronized void saltoIniciar(float myr, Env e) {
        consolidar();
        if (sjFase != 0 || sp.isEmpty() || myr <= 0f) return;
        sjE0 = edad; sjMyr = myr; sjDone = 0; sjK = 1; sjAsent = 0;
        entorno(e);
        float amb = clamp(1f - Math.abs(e.T - 290f) / 120f, 0.15f, 1f);
        float pres = factorPresion(e);
        final float tref = gas ? e.teq : e.T;                    // temperatura de referencia para filtrar mutaciones (≤ 0: sin filtro)
        float nm = 0f; for (int i = 0; i < N; i++) nm += nut[i]; nm /= N;
        float alim = clamp((nm / (nm + 0.12f)) / 0.77f, 0.05f, 1.15f);
        float o2f = clamp(o2 * 5f, 0f, 1f);
        float nt = 0f; int cn = 0;
        for (int i = 0; i < N; i++) if (!sea[i]) { nt += nut[i]; cn++; }
        nt = cn > 0 ? nt / cn : nm;
        float suelo = clamp((nt / (nt + 0.12f)) / 0.77f, 0.05f, 1.15f);       // composición del suelo
        // civilización: su tiempo corre aparte (eras, crisis); de ahí sale el avance tecnológico, una sola vez por carga
        Civ k0 = civ;
        boolean teniaCiv = k0 != null && k0.viva;
        double pob0 = teniaCiv ? k0.pob : 0.0;
        float yrs = myr / Universo.BIO;                                         // años de juego transcurridos
        civPaso(myr, e, edadRnd);
        int civId = civ != null && civ.viva ? civ.esp : -1;
        final int S0 = sp.size();                                   // solo los linajes que ya existían: las ramas nuevas no se ramifican en este mismo salto
        final float[] bm = new float[S0];
        float bmPlantas = 0f, bmAnimales = 0f, detMedio = 0f;
        for (int i = 0; i < S0; i++) {
            bm[i] = biomasa(i) / N;
            if (sp.get(i).hetero) bmAnimales += bm[i]; else bmPlantas += bm[i];
        }
        for (int c = 0; c < N; c++) detMedio += det[c];
        detMedio /= N;
        final float limCo2 = co2 < 0f ? 1f : clamp((co2 / (co2 + 0.12f)) / 0.77f, 0.05f, 1.15f);
        for (int i = 0; i < S0; i++) {
            Sp base = sp.get(i);
            float aire = 1f - base.aer * (1f - (0.3f + 0.7f * o2f));
            if (!base.hetero) aire *= limCo2;
            float fav = amb * pres * aire;
            float alimI;
            if (!base.hetero) alimI = alim;
            else {
                float wd = base.dA + base.dH;
                float otrosA = Math.max(0f, bmAnimales - bm[i]);
                float comida = wd > 1e-3f ? (base.dA * bmPlantas + base.dH * otrosA) / wd : bmPlantas;
                comida += base.dD * detMedio;
                alimI = clamp((comida / (comida + 0.05f)) / 0.77f, 0.05f, 1.15f);
            }
            if (base.id == civId) {
                // civ: criatura x tiempo x mutagénico / individuos x factorTec^avance. El linaje se mejora en el lugar: ni se pierde ni se ramifica.
                double avance = civ.tec;
                double lambda = (double) yrs * MUT * CIV_ESC / Math.max(1.0, civ.pob) * Math.pow(FACTOR_TEC, avance);
                long k = lambda < 30 ? poisson(lambda, edadRnd) : Math.round(lambda + edadRnd.nextGaussian() * Math.sqrt(lambda));
                if (k > MAX_MUT) k = MAX_MUT;
                Sp cur = cadena(base, (int) Math.min(k, 60L), tref, e, edadRnd);
                if (cur != base) { cur.id = base.id; cur.parent = base.parent; cur.birth = base.birth; sp.set(i, cur); }
                continue;
            }
            float bio = (float) Math.sqrt(Math.max(0.01f, biomasa(i) / N));
            // criatura x tiempo x mutagénico x favorabilidad (planeta x aire x alimento): el descendiente reemplaza al anterior
            double lambda = (double) myr * MUT * bio * fav * alimI * RAMIF;
            long k = lambda < 30 ? poisson(lambda, edadRnd) : Math.round(lambda + edadRnd.nextGaussian() * Math.sqrt(lambda));
            if (k > MAX_MUT) k = MAX_MUT;
            Sp cur = cadena(base, (int) Math.min(k, 40L), tref, e, edadRnd);      // deriva con selección: no se aleja de lo que el planeta tolera
            if (cur != base) { cur.id = base.id; cur.parent = base.parent; cur.birth = base.birth; sp.set(i, cur); }
            // ramas: cada linaje activo deja descendientes que viven a su lado (como en la simulación normal), no solo se reemplaza
            int nBr = (int) Math.min(3L, Math.round(Math.log(1.0 + k)));
            for (int b = 0; b < nBr && sp.size() < LIN_MAX; b++) {
                Sp rama = cadena(crearHijo(cur, e, edadRnd), edadRnd.nextInt(4), tref, e, edadRnd);
                float fr = ajusteT(rama, tref), fp = ajusteT(cur, tref);
                if (fr < fp && edadRnd.nextFloat() * fp > fr) continue;               // una rama mal adaptada no prospera
                rama.parent = cur.id; rama.birth = sjE0 + myr * (0.2f + 0.8f * edadRnd.nextFloat());
                incorporar(rama, i);
            }
        }
        edad = sjE0 + myr;
        seleccionar(myr, e, amb, edadRnd);                          // O2, tierra y cerebro derivan en forma cerrada
        // expansión: con el tiempo cada linaje se reparte por donde puede vivir (si no, el mundo queda como recién sembrado)
        {
            float frac = 1f - (float) Math.exp(-myr / 40f);
            int S2 = sp.size();
            final int KMAX = 8;
            float[][] su2 = new float[S2][N]; float[] tot = new float[N], thr = new float[N];
            for (int s2 = 0; s2 < S2; s2++) { Sp q = sp.get(s2); for (int c = 0; c < N; c++) su2[s2][c] = suitab(q, c, e, pres); }
            float[] tmp = new float[S2];
            for (int c = 0; c < N; c++) {
                for (int s2 = 0; s2 < S2; s2++) tmp[s2] = su2[s2][c];
                if (S2 > KMAX) { java.util.Arrays.sort(tmp); thr[c] = tmp[S2 - KMAX]; }
                float t0 = 0f;
                for (int s2 = 0; s2 < S2; s2++) if (su2[s2][c] >= thr[c]) t0 += su2[s2][c];
                tot[c] = t0;
            }
            for (int s2 = 0; s2 < S2; s2++) {
                float esc = sp.get(s2).hetero ? 0.25f : 0.6f;
                float[] d = n.get(s2);
                for (int c = 0; c < N; c++) {
                    float tgt = (su2[s2][c] > 0.03f && su2[s2][c] >= thr[c]) ? esc * su2[s2][c] / Math.max(1f, tot[c]) : 0f;
                    float v = d[c] + (tgt - d[c]) * frac;
                    d[c] = v < 1e-3f ? 0f : (v > 1f ? 1f : v);
                }
            }
        }
        if (teniaCiv && civ != null && civ.viva && civ.esp == civId) {
            // población: comida x favorabilidad x suelo, elevado al tiempo desde que se formó; los nuevos se suman a los anteriores
            int idx = indiceDe(civId);
            Sp q = idx >= 0 ? sp.get(idx) : null;
            if (q != null) {
                float aire = 1f - q.aer * (1f - (0.3f + 0.7f * o2f));
                double g = alim * (amb * pres * aire) * suelo;
                double crec = Math.pow(Math.exp(0.012 * g), (double) yrs);
                double pn = Math.max(1.0, pob0) * crec;
                civ.pob = Math.max(10.0, Math.min(pn, civCapacidad(q)));
                civ.ini = false;
            }
        }
        sjFase = 0; sjFin = System.nanoTime();                      // el reparto ya se hizo en forma cerrada: no hay asentamiento paso a paso
        publicarArbol();
    }

    static final float CIV_ESC = 5000f;        // individuos de referencia en la cuenta de mutación de una civilización
    static final double FACTOR_TEC = 1.5;      // cada era de avance multiplica el ritmo de mejora
    static final float RAMIF = 0.5f;           // probabilidad de que una mutación prospere y reemplace
    static final int LIN_MAX = 60;             // tope de linajes que puede dejar un salto (cada paso de la simulación es cuadrático en esto)

    /** Qué tan bien le sienta la temperatura del planeta a un linaje (1 = su óptimo; sin referencia, siempre 1). */
    private static float ajusteT(Sp q, float tref) {
        if (tref <= 0f) return 1f;
        float z = (tref - q.tOpt) / q.tTol;
        return (float) Math.exp(-z * z);
    }

    /** Cadena de mutaciones con selección: las que empeoran el ajuste al planeta se aceptan solo a veces, y no cambian la forma de vida. */
    private Sp cadena(Sp base, int pasos, float tref, Env e, Random rnd) {
        Sp cur = base;
        for (int j = 0; j < pasos; j++) {
            Sp h = crearHijo(cur, e, rnd);
            if (h.hetero != base.hetero || h.anchored != base.anchored) continue;       // un cambio de dieta o de anclaje es otra rama, no una mejora del mismo linaje
            float fh = ajusteT(h, tref), fc = ajusteT(cur, tref);
            if (fh < fc && rnd.nextFloat() * fc > fh) continue;
            cur = h;
        }
        return cur;
    }
    static final long MAX_MUT = Long.MAX_VALUE;
    private final Random edadRnd = new Random();


    /** Población máxima que sostiene el mundo para esta civilización (misma cuenta que civVive). */
    private double civCapacidad(Sp q) {
        boolean ac = civ.acuatica; int hab = 0;
        for (int c = 0; c < N; c++) if ((ac ? sea[c] : !sea[c]) && Math.abs(Tc[c] - q.tOpt) < 1.6f * q.tTol) hab++;
        return Math.max(60.0, Math.max(20, hab) * 60.0 * Civ.PMULT[civ.era()] * (ac ? 0.4 : 1.0));
    }

    private static long poisson(double l, Random r) {
        double L = Math.exp(-l), p = 1.0; long k = 0;
        do { k++; p *= r.nextDouble(); } while (p > L);
        return k - 1;
    }

    /** Avanza el salto hasta agotar el presupuesto de tiempo (ns). true si todavía queda por hacer. */
    public boolean saltoPaso(Env e, Random rnd, long limNs) {
        long t0 = System.nanoTime();
        while (System.nanoTime() - t0 < limNs) {
            int fase;
            synchronized (this) { fase = sjFase; }
            if (fase == 0) break;
            if (fase == 1) {
                synchronized (this) {
                    if (sp.isEmpty()) { sjFase = 0; sjFin = System.nanoTime(); publicarArbol(); break; }
                    int k = sjDone;
                    edad = sjE0 + sjMyr * (k + 1) / sjK;             // la fecha de nacimiento del linaje queda en su lugar del árbol
                    if (k % LOTE == 0) seleccionar(sjDtLote, e, sjAmb, rnd);
                    if (!sp.isEmpty()) {
                        float tot = 0f; float[] w = new float[sp.size()];
                        for (int i = 0; i < w.length; i++) { w[i] = (float) Math.sqrt(Math.max(0f, biomasa(i))) * (sp.get(i).hetero ? 3f : 1f); tot += w[i]; }
                        int idx = rnd.nextInt(w.length);
                        if (tot > 0f) {                              // se ramifican más los abundantes, sin que las plantas se coman todo
                            float x = rnd.nextFloat() * tot;
                            for (int i = 0; i < w.length; i++) { x -= w[i]; if (x <= 0f) { idx = i; break; } }
                        }
                        mutar(idx, e, rnd);
                    }
                    civPaso(sjMyr / sjK, e, rnd);                    // las civilizaciones también viven durante el salto
                    sjDone++;
                    if (sjDone >= sjK) { edad = sjE0 + sjMyr; sjFase = 2; sjAsent = 0; }
                }
            } else {
                avanzar(25f, e, rnd);                                // asienta poblaciones y espacio
                synchronized (this) { if (++sjAsent >= 3) { sjFase = 0; sjFin = System.nanoTime(); } }
            }
            publicarArbol();
        }
        synchronized (this) { return sjFase != 0; }
    }

    private synchronized void publicarArbol() {
        ArbolV a = new ArbolV();
        int n = sp.size();
        a.id = new int[n]; a.par = new int[n]; a.nac = new float[n];
        for (int i = 0; i < n; i++) { Sp q = sp.get(i); a.id[i] = q.id; a.par[i] = q.parent; a.nac[i] = q.birth; }
        a.e0 = sjE0; a.e1 = sjE0 + sjMyr; a.total = sjK; a.hechos = sjDone; a.vivos = n;
        a.activo = sjFase != 0;
        a.prog = sjFase == 0 ? 1f : sjFase == 1 ? 0.9f * sjDone / Math.max(1, sjK) : 0.9f + 0.1f * sjAsent / 3f;
        arbolV = a;
    }

    /** Selección en forma cerrada durante dt Myr: los rasgos derivan atraídos por lo que conviene aquí; algún linaje sin descendientes se extingue. */
    private void seleccionar(float dt, Env e, float amb, Random rnd) {
        final float k = 0.02f;
        float a = 1f - (float) Math.exp(-k * dt);
        float sd = (float) Math.sqrt((1.0 - Math.exp(-2.0 * k * dt)) / (2.0 * k)) * (0.4f + amb);
        // Oxigenación en forma cerrada: mientras haya fotosintéticos, el O2 sube hacia un equilibrio que depende del planeta.
        boolean fotos = false;
        if (!gas) for (Sp s : sp) if (!s.hetero && s.photo > 0.5f) { fotos = true; break; }
        if (fotos) {
            ferr = Math.max(0f, ferr - dt * 0.0015f);
            if (ferr <= 0.05f) o2 = clamp(o2 + (0.24f * amb - o2) * (1f - (float) Math.exp(-dt / 250f)), 0f, 1f);
        }
        final float ox = clamp(o2 * 5f, 0f, 1f);
        final float prog = (1f - (float) Math.exp(-0.004f * dt)) * (0.3f + amb);      // avance hacia cuerpos grandes
        final float progM = (1f - (float) Math.exp(-0.0015f * dt)) * amb;              // los cerebros tardan mucho más
        final float colon = 1f - (float) Math.exp(-dt / 60f);
        for (Sp s : sp) {
            // tendencia a la complejidad: sin esto, un linaje solo sube de tamaño por mutaciones sueltas y nunca pasa de pez
            if (ox > 0.1f && s.lc >= 1f) {
                float lcT = s.hetero ? 8f + 12f * amb * ox : (s.tierra > 0.3f ? 5f + 9f * amb * ox : 5f + 4f * amb * ox);
                if (s.lc < lcT) s.lc += (lcT - s.lc) * prog;
            }
            if (!gas && ox > 0.3f) {                              // con ozono, algunos linajes salen a la tierra y se adaptan
                if (s.tierra < 0.2f && rnd.nextFloat() < 0.25f * colon) s.tierra = clamp(s.tierra + 0.25f + 0.5f * rnd.nextFloat(), 0f, 1f);
                else if (s.tierra >= 0.2f) s.tierra = clamp(s.tierra + (1f - s.tierra) * prog * 0.8f, 0f, 1f);
            }
            if (s.hetero && s.lc >= 10f && ox > 0.3f && edad > 1500f) {
                float mT = amb * ox * (s.cS > 0.05f ? 1f : 0.3f);
                if (s.mente < mT) s.mente += (mT - s.mente) * progM * 0.7f;
                if (s.mente > 0.15f && s.cS < 0.12f) s.cS += 0.02f;
                if (s.mente > 0.3f && s.cM < 0.15f) s.cM += 0.02f;
            }
            s.fijarTrofia(); s.derivar();
            if (e.T > 0f) s.tOpt += (e.T - s.tOpt) * a * (ajusteT(s, e.T) < 0.6f ? 0.5f : 0.1f);   // solo se corrigen los mal adaptados: los demás conservan su nicho
            s.tOpt = clamp(s.tOpt + (float) rnd.nextGaussian() * 0.8f * sd, 150f, 450f);
            s.tTol = clamp(s.tTol + (25f - s.tTol) * a * 0.3f + (float) rnd.nextGaussian() * 0.5f * sd, 8f, 60f);
            s.hue = clamp(s.hue + (float) rnd.nextGaussian() * 0.02f * sd, 0f, 1f);
            s.r = clamp(s.r + (float) rnd.nextGaussian() * 0.003f * sd, 0.03f, 0.6f);
            s.mov = clamp(s.mov + (float) rnd.nextGaussian() * 0.004f * sd, 0f, 1f);
            s.tierra = clamp(s.tierra + (float) rnd.nextGaussian() * 0.01f * sd, 0f, 1f);
            s.photo = clamp(s.photo + (float) rnd.nextGaussian() * 0.01f * sd, 0f, 1f);
            s.aer = clamp(s.aer + (float) rnd.nextGaussian() * 0.01f * sd, 0f, 1f);
            for (int i = 0; i < MN; i++) s.morf[i] = clamp(s.morf[i] + (float) rnd.nextGaussian() * 0.015f * sd, 0f, 1f);
        }
        float pExt = 1f - (float) Math.exp(-dt / (40f * (0.4f + amb)));
        if (sp.size() > 2 && rnd.nextFloat() < pExt) {
            int v = victima(-1);                                     // un linaje con descendientes vivos no se extingue
            if (v >= 0) { sp.remove(v); n.remove(v); }
        }
    }

    private float factorPresion(Env e) {
        if (gas) return e.me < 30f ? 1f : Math.max(0.05f, (30f / e.me) * (30f / e.me));
        return e.atm > 1.5f ? Math.max(0.12f, 2.25f / (e.atm * e.atm)) : 1f;
    }

    private void entorno(Env e) {
        long ck = claveEnv(e);
        if (recInit && ck == envKey) return;
        envKey = ck; envVer++;
        float baseL = e.light * (1f - 0.85f * oscuro);
        if (gas) {
            if (cv == null) initCv();
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
                int i = x + y * W;
                Tc[i] = e.teq * (1f + 1.1f * cv[i]);
                Lc[i] = baseL * (1f - 0.6f * cv[i]) * LATL[y];
                sea[i] = false;
            }
            if (!recInit) iniciarReservas(e);
            return;
        }
        boolean liq = e.level >= 0f;
        for (int y = 0; y < H; y++) {
            float dtl = e.perfil != null ? Clima.interpolar(e.perfil, (float) Math.sin(Terreno.LAT[y])) - e.T : Terreno.dTlat(y, e.atm);
            for (int x = 0; x < W; x++) {
                int i = x + y * W;
                float h = e.hgt[i];
                boolean sc = liq && h < e.level;
                sea[i] = sc; dep[i] = sc ? e.level - h : 0f;
                float alt = sc ? 0f : Math.max(0f, h - (liq ? e.level : 0.35f));
                float t = e.T + (sc ? 0.5f : 1f) * dtl - 45f * alt;
                Tc[i] = t;
                Lc[i] = baseL * LATL[y] * ((sc && t < 255f) ? 0.2f : 1f);
            }
        }
        if (Math.abs(e.level - lastLevel) > 0.004f || liq != lastSea) {
            lastLevel = e.level; lastSea = liq;
            humedad(e);
        }
        if (!recInit) iniciarReservas(e);
    }

    private void iniciarReservas(Env e) {
        recInit = true;
        if (co2 < 0f) co2 = clamp(0.25f + 0.3f * e.atm, 0.2f, 0.8f);
        for (int i = 0; i < N; i++) {
            float q = Terreno.esfera(i, 2.0f, seedL + 31f);
            boolean agua = gas || sea[i];
            nut[i] = clamp((agua ? 0.4f : 0.5f) + 0.35f * (q - 0.5f), 0.1f, 0.9f);
            det[i] = 0f;
        }
    }

    private void humedad(Env e) {
        int qh = 0, qt = 0; nSea = 0;
        float rain = 0.35f + 0.65f * Math.min(1f, e.atm);
        for (int i = 0; i < N; i++) {
            if (sea[i]) { DIST[i] = 0; QUEUE[qt++] = i; nSea++; } else DIST[i] = -1;
        }
        if (qt == 0) { for (int i = 0; i < N; i++) wet[i] = 0.05f; return; }
        while (qh < qt) {
            int i = QUEUE[qh++]; int x = i % W, y = i / W; int d = DIST[i] + 1;
            int j = (x + 1) % W + y * W; if (DIST[j] < 0) { DIST[j] = d; QUEUE[qt++] = j; }
            j = (x + W - 1) % W + y * W; if (DIST[j] < 0) { DIST[j] = d; QUEUE[qt++] = j; }
            if (y + 1 < H) { j = i + W; if (DIST[j] < 0) { DIST[j] = d; QUEUE[qt++] = j; } }
            if (y > 0) { j = i - W; if (DIST[j] < 0) { DIST[j] = d; QUEUE[qt++] = j; } }
        }
        for (int i = 0; i < N; i++) wet[i] = sea[i] ? 1f : Math.min(1f, 0.10f + (float) Math.exp(-DIST[i] / 12f) * rain);
    }

    private float suitab(Sp p, int c, Env e, float pf) {
        float z = (Tc[c] - p.tOpt) / p.tTol;
        float ft = fexp(z * z);
        float med;
        if (gas) med = 1f;
        else if (sea[c]) med = p.anchored ? (dep[c] < 0.14f ? 1f : 0f) : 1f;
        else med = (float) Math.sqrt(Math.min(1f, p.tierra / 0.7f)) * (0.3f + 0.7f * wet[c]);   // adaptación gradual: las formas intermedias ya tienen un pie en la costa
        return ft * med * pf;
    }

    private final class Celda {
        final int[] pi;
        final float[] pv, su, ov, crNl, crDl;
        final float[] preyA = new float[NBIN], preyH = new float[NBIN], predA = new float[NBIN], predH = new float[NBIN];
        final float[] shade = new float[17];
        float gppL, decL, nOut, dOut;

        Celda(int S) {
            pi = new int[S]; pv = new float[S]; su = new float[S]; ov = new float[S]; crNl = new float[S]; crDl = new float[S];
        }

        void calc(int kp, boolean land, boolean mar, boolean agua, float tcv, float lcv, float depv, float nc, float dc, float w) {
            final Sp[] P = pP;
            final float dt = pDt;
            float A = 0f, Hh = 0f;
            for (int k = 0; k < kp; k++) { if (P[pi[k]].hetero) Hh += pv[k]; else A += pv[k]; }
            float tf = clamp((tcv - 250f) / 60f, 0.1f, 1.5f);
            float dec = Math.min(dc, dc * pDecK * tf * dt);
            float nutUse = 0f, detAdd = 0f, detEat = 0f, fixAdd = 0f;
            float tox0 = 1f - 0.6f * Math.min(1f, depv * 5f);
            for (int b = 0; b < NBIN; b++) { preyA[b] = 0f; preyH[b] = 0f; predA[b] = 0f; predH[b] = 0f; }
            for (int b = 0; b < 17; b++) shade[b] = 0f;
            float totA = 0f;
            for (int k = 0; k < kp; k++) {
                int s = pi[k]; Sp q = P[s]; float v = pv[k]; int b = pBin[s];
                if (q.hetero) {
                    preyH[b] += v / (1f + 2f * q.c);
                    predA[b] += pAtk[s] * v * q.dA;
                    predH[b] += pAtk[s] * v * pDHe[s];
                } else {
                    preyA[b] += v / (1f + 2f * q.c);
                    int cb = Math.min(15, Math.max(0, (int) (q.c * 16f)));
                    shade[cb] += v; totA += v;
                }
            }
            for (int b = 15; b >= 0; b--) shade[b] += shade[b + 1];
            for (int k = 0; k < kp; k++) {
                int s = pi[k]; Sp p = P[s]; float v = pv[k]; int bs = pBin[s];
                float suk = su[k];
                float graz = 0f, food = 0f;
                for (int b = 0; b < NBIN; b++) graz += KER[b][bs] * (p.hetero ? predH[b] : predA[b]);
                if (p.hetero) {
                    for (int b = 0; b < NBIN; b++) food += KER[bs][b] * (p.dA * preyA[b] + pDHe[s] * preyH[b]);
                    food -= KER[bs][bs] * pDHe[s] * v / (1f + 2f * p.c);
                    graz -= KER[bs][bs] * pAtk[s] * v * pDHe[s];
                    if (food < 0f) food = 0f;
                }
                if (graz < 0f) graz = 0f;
                graz /= (1f + 2f * p.c) * pArm[s];
                if (mar) { float oc = A + Hh; crNl[s] += w * v * (oc > 1f ? 1f : oc); crDl[s] += w * v; }
                float uv = land ? 0.22f * pUvDose * (1f - 0.8f * p.tierra) * (1f - 0.7f * p.uvT) : 0f;
                float tox = p.aer < 0.2f ? (0.2f - p.aer) * 5f * Math.max(0f, o2 - 0.1f) * 0.5f * tox0 : 0f;
                float kT = arr(tcv, p.tOpt);
                float kMu = pKM[s] * kT;
                float d, mu;
                if (!p.hetero) {
                    int tb = Math.min(15, Math.max(0, (int) ((p.c - 0.05f) * 16f)));
                    float cr = 0.5f * totA + 0.5f * shade[tb];
                    if (cr > 1f) cr = 1f;
                    float prod = p.photo * lcv + (1f - p.photo) * 0.35f;
                    float limN = nc / (nc + 0.12f * pNeedE[s]);
                    float g = p.r * kMu * pEfS[s] * pFAuto[s] * (land ? pFsL[s] : pFsW[s]) * suk * prod * limN * pLimC;
                    mu = 0.012f * kMu + 0.01f * (1f - suk) + uv + tox + pXc[s];
                    d = g * (1f - cr) - mu - graz;
                    gppL += w * p.photo * v * limN * pLimC;
                    nutUse += Math.max(0f, g * (1f - cr)) * v * dt * pNeedE[s] * KNU;
                    fixAdd += p.fix * v * dt * 0.006f;
                } else {
                    float fd = dc * 2f * p.dD;
                    float gain = 0.35f * pEfS[s] * pFDig[s] * (land ? pFsL[s] : pFsW[s]) * pAtk[s] * kT * (food + fd) * pYO[s] * suk;
                    mu = (0.025f + 0.03f * p.c) * kMu + 0.015f * (1f - suk) + uv + tox + pXc[s];
                    d = gain * (1f - 0.6f * Hh) - mu - graz;
                    if (fd > 0f) detEat += 0.5f * gain * v * dt * fd / (food + fd);
                }
                detAdd += (Math.max(0f, mu) + 0.5f * graz) * v * dt * p.needN * KNU;
                ov[k] = v + dt * d * v;
            }
            float ncN = nc + dt * ((agua ? 0.004f : 0.003f) - (agua ? 0.010f : 0.006f) * nc) - nutUse + 0.8f * dec + fixAdd;
            float dcN = dc - dec + detAdd - detEat;
            nOut = ncN < 0f ? 0f : (ncN > 1f ? 1f : ncN);
            dOut = dcN < 0f ? 0f : (dcN > 1f ? 1f : dcN);
            decL += w * dec;
        }
    }

    private boolean llenoBloque(int bx, int by) {
        int x0 = bx * 4, y0 = by * 4;
        for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) if (marca[(x0 + i) + (y0 + j) * W] == 0) return false;
        return true;
    }

    private boolean esGrueso(int blk, int foX, int foY) {
        int bw = W >> 2, bh = H >> 2;
        int bx = blk % bw, by = blk / bw;
        if (foX >= 0) {
            int dx = Math.abs(bx * 4 + 2 - foX);
            dx = Math.min(dx, W - dx);
            int dy = Math.abs(by * 4 + 2 - foY);
            if (dx * dx + dy * dy < RFOCO * RFOCO) return false;
        }
        if (!llenoBloque(bx, by)) return false;
        boolean s0 = sea[bx * 4 + by * 4 * W];
        for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) if (sea[(bx * 4 + i) + (by * 4 + j) * W] != s0) return false;
        if (!llenoBloque((bx + 1) % bw, by) || !llenoBloque((bx + bw - 1) % bw, by)) return false;
        if (by > 0 && !llenoBloque(bx, by - 1)) return false;
        if (by < bh - 1 && !llenoBloque(bx, by + 1)) return false;
        return true;
    }

    private void paso(Env e, Random rnd, final float dt) {
        final int S = sp.size();
        capacidad(S);
        entorno(e);
        edad += dt;
        pasoN++;
        final float pf = factorPresion(e);
        final Sp[] P = sp.toArray(new Sp[0]);
        final float[][] nn = n.toArray(new float[0][]);
        final int TH = Hilos.PAR;
        final int ver = envVer;
        Hilos.paralelo(TH, tk -> {
            for (int s = tk; s < S; s += TH) {
                Sp p = P[s];
                if (p.suit == null) { p.suit = new float[N]; p.suitVer = -1; }
                int sig = firma(p, pf);
                if (p.suitVer != ver || p.suitSig != sig) {
                    float[] su = p.suit;
                    for (int c = 0; c < N; c++) su[c] = suitab(p, c, e, pf);
                    p.suitVer = ver; p.suitSig = sig;
                }
                SUIT[s] = p.suit;
            }
        });

        final float[] atk = new float[S], yO = new float[S], needE = new float[S];
        final float[] movE = new float[S], fsW = new float[S], fsL = new float[S], fAuto = new float[S], fDig = new float[S];
        final float[] arm = new float[S], xc = new float[S], efS = new float[S], dHe = new float[S], kM = new float[S];
        final int[] bin = new int[S];
        final float[] crN = new float[S], crD = new float[S];
        for (int s = 0; s < S; s++) {
            Sp p = P[s];
            boolean mc = p.lc >= 1f;
            float dif = p.dif();
            float kk = clamp((p.lc - 6f) / 14f, 0f, 1f);
            movE[s] = mc ? p.mov * (0.25f + 0.75f * Math.min(1f, p.cM / 0.2f)) : p.mov;
            float sens = mc ? 1f + 0.5f * Math.min(1f, p.cS / 0.15f) : 1f;
            atk[s] = 0.7f * (1f + 0.8f * p.c) * (0.4f + movE[s]) * sens * (1f + 1.2f * p.mente);
            dHe[s] = p.dH * (mc ? 0.35f + 0.65f * Math.min(1f, (p.cM + p.cS) / 0.2f) : 1f);
            fAuto[s] = mc ? 0.35f + 0.65f * Math.min(1f, p.cF / 0.5f) : 1f;
            fDig[s] = mc ? 0.4f + 0.6f * Math.min(1f, p.cD / 0.3f) : 1f;
            efS[s] = p.eff * (mc ? 1f + 0.3f * dif * Math.min(1f, p.lc / 6f) : 1f);
            arm[s] = 1f + 2f * p.cE + 1.5f * p.mente;
            xc[s] = mc ? 0.03f * p.cS + 0.015f * p.cM + 0.012f * dif * Math.min(1f, p.lc / 20f) : 0f;
            xc[s] += 0.045f * p.mente * p.mente;
            fsW[s] = apoyo(p.cE, 0.12f * kk, kk);
            fsL[s] = apoyo(p.cE, 0.30f * kk, kk);
            float needO = 0.03f + Math.max(0f, p.c - 0.12f) * 1.2f;
            yO[s] = 0.5f + 0.5f * p.aer * Math.min(1f, o2 / needO);
            needE[s] = p.needN * (1f - 0.7f * p.fix);
            kM[s] = (float) Math.pow(2.0, -0.05 * Math.max(0f, p.lc));
            bin[s] = Math.max(0, Math.min(NBIN - 1, (int) (p.lc / 2f)));
        }
        pAtk = atk; pYO = yO; pNeedE = needE; pMovE = movE; pFsW = fsW; pFsL = fsL; pFAuto = fAuto; pFDig = fDig;
        pArm = arm; pXc = xc; pEfS = efS; pDHe = dHe; pKM = kM; pBin = bin; pP = P;
        pDt = dt;
        pUvDose = (1f - 0.9f * Math.min(1f, 1.2f * o2)) * (1f - 0.5f * Math.min(1f, e.atm));
        pLimC = clamp((co2 / (co2 + 0.12f)) / 0.77f, 0f, 1.15f);
        pDecK = 0.10f * (0.5f + 0.5f * Math.min(1f, o2 * 4f));
        final float decK = pDecK;

        if (actL.length < S) {
            int[][] a2 = new int[S + 8][];
            System.arraycopy(actL, 0, a2, 0, actL.length);
            actL = a2;
            nAct = new int[S + 8];
        }
        Hilos.paralelo(TH, tk -> {
            for (int s = tk; s < S; s += TH) {
                if (actL[s] == null) actL[s] = new int[N];
                float[] d = nn[s];
                int[] L = actL[s];
                int k = 0;
                for (int c = 0; c < N; c++) if (d[c] > 0f) L[k++] = c;
                nAct[s] = k;
            }
        });
        java.util.Arrays.fill(marca, (byte) 0);
        nUa = 0;
        for (int s = 0; s < S; s++) {
            int[] L = actL[s];
            int k = nAct[s];
            for (int q = 0; q < k; q++) { int c = L[q]; if (marca[c] == 0) { marca[c] = 1; ua[nUa++] = c; } }
        }
        java.util.Arrays.fill(blkSt, (byte) 0);
        int nu = 0;
        final int foX = focoX, foY = focoY;
        final int bwid = W >> 2;
        for (int q = 0; q < nUa; q++) {
            int c = ua[q];
            int blk = ((c / W) >> 2) * bwid + ((c % W) >> 2);
            if (blkSt[blk] == 0) blkSt[blk] = (byte) (esGrueso(blk, foX, foY) ? 2 : 1);
            if (blkSt[blk] == 1) unid[nu++] = c;
            else if (blkSt[blk] == 2) { unid[nu++] = ~blk; blkSt[blk] = 3; }
        }
        final int nuF = nu;

        final float[] gppT = new float[TH], decT = new float[TH];
        final float[][] crNT = new float[TH][], crDT = new float[TH][];
        Hilos.paralelo(TH, tk -> {
            final int u0 = (int) ((long) nuF * tk / TH), u1 = (int) ((long) nuF * (tk + 1) / TH);
            final Celda K = new Celda(S);
            final float[] sumV = new float[S], sumS = new float[S];
            final int[] cntS = new int[S];
            final float[] rat = new float[S];
            for (int q = u0; q < u1; q++) {
                int u = unid[q];
                if (u >= 0) {
                    int c = u;
                    int kp = 0;
                    for (int s = 0; s < S; s++) {
                        float v = nn[s][c];
                        if (v > 0f) { K.pi[kp] = s; K.pv[kp] = v; K.su[kp] = SUIT[s][c]; kp++; }
                    }
                    boolean mar = sea[c];
                    K.calc(kp, !gas && !mar, mar, gas || mar, Tc[c], Lc[c], dep[c], nut[c], det[c], 1f);
                    for (int k = 0; k < kp; k++) {
                        float nv = K.ov[k];
                        DN[K.pi[k]][c] = nv < 1e-3f ? 0f : (nv > 1f ? 1f : nv);
                    }
                    nut[c] = K.nOut; det[c] = K.dOut;
                } else {
                    int blk = ~u;
                    int x0 = (blk % bwid) * 4, y0 = (blk / bwid) * 4;
                    java.util.Arrays.fill(sumV, 0f); java.util.Arrays.fill(sumS, 0f); java.util.Arrays.fill(cntS, 0);
                    float tc = 0f, lc = 0f, dp = 0f, nc = 0f, dcc = 0f;
                    for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) {
                        int c = (x0 + i) + (y0 + j) * W;
                        tc += Tc[c]; lc += Lc[c]; dp += dep[c]; nc += nut[c]; dcc += det[c];
                        for (int s = 0; s < S; s++) {
                            float v = nn[s][c];
                            if (v > 0f) { sumV[s] += v; sumS[s] += SUIT[s][c]; cntS[s]++; }
                        }
                    }
                    int kp = 0;
                    for (int s = 0; s < S; s++) {
                        if (sumV[s] > 0f) { K.pi[kp] = s; K.pv[kp] = sumV[s] / 16f; K.su[kp] = sumS[s] / cntS[s]; kp++; }
                    }
                    boolean mar = sea[x0 + y0 * W];
                    K.calc(kp, !gas && !mar, mar, gas || mar, tc / 16f, lc / 16f, dp / 16f, nc / 16f, dcc / 16f, 16f);
                    float dN = K.nOut - nc / 16f, dD = K.dOut - dcc / 16f;
                    for (int k = 0; k < kp; k++) rat[K.pi[k]] = K.pv[k] > 0f ? K.ov[k] / K.pv[k] : 0f;
                    for (int j = 0; j < 4; j++) for (int i = 0; i < 4; i++) {
                        int c = (x0 + i) + (y0 + j) * W;
                        for (int k = 0; k < kp; k++) {
                            int s = K.pi[k];
                            float v = nn[s][c];
                            if (v > 0f) {
                                float nv = v * rat[s];
                                DN[s][c] = nv < 1e-3f ? 0f : (nv > 1f ? 1f : nv);
                            }
                        }
                        float a = nut[c] + dN, b = det[c] + dD;
                        nut[c] = a < 0f ? 0f : (a > 1f ? 1f : a);
                        det[c] = b < 0f ? 0f : (b > 1f ? 1f : b);
                    }
                }
            }
            final int c0 = (int) ((long) N * tk / TH), c1 = (int) ((long) N * (tk + 1) / TH);
            float decE = 0f;
            for (int c = c0; c < c1; c++) {
                if (marca[c] != 0) continue;
                float dc = det[c], ncv = nut[c];
                float tf = clamp((Tc[c] - 250f) / 60f, 0.1f, 1.5f);
                float dec = Math.min(dc, dc * decK * tf * dt);
                boolean agua = gas || sea[c];
                ncv += dt * ((agua ? 0.004f : 0.003f) - (agua ? 0.010f : 0.006f) * ncv) + 0.8f * dec;
                dc -= dec;
                nut[c] = ncv < 0f ? 0f : (ncv > 1f ? 1f : ncv);
                det[c] = dc < 0f ? 0f : (dc > 1f ? 1f : dc);
                decE += dec;
            }
            gppT[tk] = K.gppL; decT[tk] = K.decL + decE;
            crNT[tk] = K.crNl; crDT[tk] = K.crDl;
        });
        float gpp = 0f, decTot = 0f;
        for (int k = 0; k < TH; k++) {
            gpp += gppT[k]; decTot += decT[k];
            for (int s = 0; s < S; s++) { crN[s] += crNT[k][s]; crD[s] += crDT[k][s]; }
        }

        final float[] B = new float[S], Bsea = new float[S], Bland = new float[S];
        final boolean adapt = pasoN % ADAPT_CADA == 0;
        if (gT.length < S) { gT = new float[S + 8]; gP = new float[S + 8]; }
        final float[] gTl = gT, gPl = gP;
        Hilos.paralelo(TH, tk -> {
            final byte[] mk = TH == 1 ? scratch : new byte[N];
            for (int s = tk; s < S; s += TH) {
                Sp p = P[s];
                float[] a = DN[s], out = nn[s], su = SUIT[s];
                int[] L = actL[s];
                int cnt = nAct[s];
                float D = p.anchored ? 0.015f : Math.max(0.02f, Math.min(0.45f, movE[s]));
                float Dx = gas ? Math.min(0.45f, D * 3f) : D, Dy = gas ? D * 0.5f : D;
                for (int q = 0; q < cnt; q++) mk[L[q]] = 1;
                java.util.Arrays.fill(out, 0f);
                for (int q = 0; q < cnt; q++) { int c = L[q]; out[c] = a[c]; }
                for (int q = 0; q < cnt; q++) {
                    int i = L[q];
                    float ai = a[i];
                    int x = i % W, y = i / W;
                    int j = (x + 1) % W + y * W;
                    float aj = mk[j] != 0 ? a[j] : 0f;
                    if (su[i] > 0.03f && su[j] > 0.03f) { float f = Dx * dt * (ai - aj); out[i] -= f; out[j] += f; }
                    if (y + 1 < H) {
                        j = i + W;
                        aj = mk[j] != 0 ? a[j] : 0f;
                        if (su[i] > 0.03f && su[j] > 0.03f) { float f = Dy * dt * (ai - aj); out[i] -= f; out[j] += f; }
                    }
                    j = (x + W - 1) % W + y * W;
                    if (mk[j] == 0 && su[i] > 0.03f && su[j] > 0.03f) { float f = Dx * dt * (0f - ai); out[j] -= f; out[i] += f; }
                    if (y > 0) {
                        j = i - W;
                        if (mk[j] == 0 && su[i] > 0.03f && su[j] > 0.03f) { float f = Dy * dt * (0f - ai); out[j] -= f; out[i] += f; }
                    }
                }
                for (int q = 0; q < cnt; q++) mk[L[q]] = 0;
                float b = 0f, bs = 0f, bl = 0f, gt = 0f, gp = 0f, ws = 0f;
                for (int c = 0; c < N; c++) {
                    float v = out[c];
                    if (v < 1e-3f) { out[c] = 0f; continue; }
                    if (v > 1f) { v = 1f; out[c] = 1f; }
                    b += v; if (sea[c]) bs += v; else bl += v;
                    if (adapt) { float w = v * su[c]; gt += w * (Tc[c] - p.tOpt); gp += w * (Lc[c] - 0.35f); ws += w; }
                }
                B[s] = b; Bsea[s] = bs; Bland[s] = bl;
                if (adapt) { gTl[s] = ws > 1e-6f ? 2f * gt / (ws * p.tTol) : 0f; gPl[s] = ws > 1e-6f ? gp / ws : 0f; }
                p.crowd = crD[s] > 0f ? crN[s] / crD[s] : 0f;
            }
        });

        float resp = 0;
        for (int s = 0; s < S; s++) resp += B[s] / N * P[s].aer * (0.2f + P[s].c) * (P[s].hetero ? 1f : 0.3f);
        float prod = 0.015f * (gpp / N) * dt;
        float bruta = prod;
        if (ferr > 0f) { float a = Math.min(ferr, prod * 0.8f); ferr -= a; prod -= a; }
        o2 += prod - dt * (0.003f * o2 + 0.02f * resp * o2) - (decTot / N) * 0.05f;
        if (o2 < 0f) o2 = 0f; if (o2 > 1f) o2 = 1f;
        float mete = 1f;
        if (!e.gas) { mete = (float) Math.exp((e.T - 288f) / 20f); if (mete < 0.15f) mete = 0.15f; else if (mete > 8f) mete = 8f; }
        co2 += dt * (0.006f - 0.008f * co2 * mete) - 1.5f * bruta + dt * 0.02f * resp * o2 + (decTot / N) * 0.3f;
        if (co2 < 0.02f) co2 = 0.02f; if (co2 > 1f) co2 = 1f;
        oscuro = Math.max(0f, oscuro - dt * 0.5f);

        if (adapt) {
            float dtA = dt * ADAPT_CADA;
            for (int s = 0; s < S; s++) {
                Sp p = P[s];
                float bs = B[s] / N;
                if (bs < 1e-3f) continue;
                float sc = (float) Math.sqrt(bs);
                p.tOpt += clamp(ADAPT_T * p.tTol * gTl[s] * sc * dtA, -3f, 3f);
                if (!p.hetero) p.photo = clamp(p.photo + ADAPT_P * gPl[s] * sc * dtA, 0f, 1f);
            }
        }

        for (int s = 0; s < S; s++) P[s].mutAcum += dt * MUT * (float) Math.sqrt(B[s] / N);
        if (pasoN % TAU_LEAP == 0) {
            for (int s = 0; s < S; s++) {
                Sp p = P[s];
                double lam = p.mutAcum;
                p.mutAcum = 0f;
                if (lam <= 0.0) continue;
                long k = lam < 30.0 ? poisson(lam, rnd) : Math.round(lam + rnd.nextGaussian() * Math.sqrt(lam));
                if (k > 3L) k = 3L;
                for (long j = 0; j < k; j++) { if (s < sp.size()) mutar(s, e, rnd); }
            }
        }

        for (int s = sp.size() - 1; s >= 0; s--) {
            float b = 0f; float[] d = n.get(s); for (int c = 0; c < N; c++) b += d[c];
            if (b < 0.02f) { sp.remove(s); n.remove(s); }
        }
        calcNivel(P, B, Bsea, Bland);
    }

    /** Soporte estructural: 1 si las células estructurales alcanzan lo que el tamaño exige; si no, el crecimiento se resiente. */
    private static float apoyo(float cE, float req, float kk) {
        if (kk <= 0f) return 1f;
        float def = 1f - cE / req;
        return def <= 0f ? 1f : 1f - 0.65f * def * Math.min(1f, kk * 8f);
    }

    private float biomasa(int s) { float b = 0f; float[] d = n.get(s); for (int c = 0; c < N; c++) b += d[c]; return b; }

    /** Lo que vale un linaje para no ser reemplazado: la biomasa pesa más cuanto más complejo es, y los recién nacidos están protegidos. */
    private float valor(Sp q, float b) {
        float v = b * (1f + 4f * q.c + 3f * q.mente);
        if (q.hetero) v *= 3f;                       // los animales son pocos y viven de menos biomasa: se los protege del reemplazo
        if (edad - q.birth < JOVEN) v *= 100f;
        return v;
    }

    private boolean tieneHijos(int s) {
        int id = sp.get(s).id;
        for (int q = 0; q < sp.size(); q++) if (q != s && sp.get(q).parent == id) return true;
        return false;
    }

    /** Linaje menos valioso (distinto de 'excluir' y sin descendientes vivos), o -1 si no hay. */
    private int victima(int excluir) {
        int worst = -1; float wv = 1e30f;
        for (int s = 0; s < sp.size(); s++) {
            if (s == excluir || tieneHijos(s) || miembros(gremio(sp.get(s))) <= 1 || (civ != null && civ.viva && sp.get(s).id == civ.esp)) continue;     // un linaje con descendientes vivos no se reemplaza: solo se extingue si pierde de verdad
            float v = valor(sp.get(s), biomasa(s));
            if (v < wv) { wv = v; worst = s; }
        }
        return worst;
    }

    /** Cambia un poco la proporción de un tipo de célula (la fotosíntesis no aparece de golpe en un animal). */
    private static void mutarCuerpo(Sp s, Random r) {
        int i = r.nextInt(5);
        if (s.hetero && i == 0) i = 1 + r.nextInt(4);
        float d = (float) r.nextGaussian() * 0.08f;
        switch (i) {
            case 0: s.cF = Math.max(0f, s.cF + d); break;
            case 1: s.cD = Math.max(0f, s.cD + d); break;
            case 2: s.cM = Math.max(0f, s.cM + d); break;
            case 3: s.cS = Math.max(0f, s.cS + d); break;
            default: s.cE = Math.max(0f, s.cE + d); break;
        }
    }

    private static void mutarDieta(Sp s, Random r) {
        float a = Math.max(0.02f, s.dA + (float) r.nextGaussian() * 0.15f);
        float h = Math.max(0.02f, s.dH + (float) r.nextGaussian() * 0.15f);
        float d = Math.max(0f, s.dD + (float) r.nextGaussian() * 0.10f);
        float t = a + h + d;
        s.dA = a / t; s.dH = h / t; s.dD = d / t;
    }

    /** Un descendiente de 'par' con sus mutaciones (no lo agrega a la lista). */
    private Sp crearHijo(Sp par, Env e, Random rnd) {
        Sp ch = par.copy();
        ch.id = nextId++; ch.birth = edad;
        ch.tOpt = clamp(ch.tOpt + (float) rnd.nextGaussian() * 5f, 150f, 450f);
        ch.tTol = clamp(ch.tTol * (float) Math.exp(rnd.nextGaussian() * 0.08), 10f, 60f);
        ch.r = clamp(ch.r * (float) Math.exp(rnd.nextGaussian() * 0.10), 0.04f, 0.35f);
        ch.mov = clamp(ch.mov * (float) Math.exp(rnd.nextGaussian() * 0.15), 0.03f, 0.9f);
        ch.hue = (ch.hue + (float) rnd.nextGaussian() * 0.03f + 1f) % 1f;
        ch.lc = clamp(ch.lc + (float) rnd.nextGaussian() * 1.2f + 0.3f, 0f, 22f);   // tamaño: número de células
        if (!ch.hetero) ch.photo = clamp(ch.photo + (float) rnd.nextGaussian() * 0.05f, 0f, 1f);
        // donde el mar de la costa está saturado, los que toleran la tierra encuentran un nicho libre
        if (!gas) ch.tierra = clamp(ch.tierra + (float) rnd.nextGaussian() * 0.05f + 0.03f * par.crowd + (o2 > 0.12f ? 0.02f : 0f), 0f, 1f);   // con capa de ozono, la costa invita
        if (!gas && rnd.nextFloat() < 0.06f) ch.anchored = !ch.anchored;
        ch.aer = clamp(ch.aer + (float) rnd.nextGaussian() * 0.04f, 0f, 1f);
        ch.needN = clamp(ch.needN * (float) Math.exp(rnd.nextGaussian() * 0.06), 0.15f, 1.2f);
        ch.eff = clamp(ch.eff * (float) Math.exp(rnd.nextGaussian() * 0.04), 0.6f, 1.6f);
        if (rnd.nextFloat() < 0.15f) ch.fix = clamp(ch.fix + (float) rnd.nextGaussian() * 0.15f, 0f, 1f);
        if (rnd.nextFloat() < 0.15f) ch.uvT = clamp(ch.uvT + (float) rnd.nextGaussian() * 0.15f, 0f, 1f);
        if (!ch.hetero) {
            if (rnd.nextFloat() < 0.05f) {
                ch.hetero = true; ch.photo = 0f; ch.mov = Math.max(ch.mov, 0.2f); ch.lc = Math.max(ch.lc, 0.9f);
                ch.cF = 0f; ch.cD = 0.5f; ch.cM = 0.25f; ch.cS = 0.1f; ch.cE = 0.15f;      // pierde la fotosíntesis: plan de animal
                ch.dA = 0.6f; ch.dH = 0.4f; ch.dD = 0f; ch.aer = Math.max(ch.aer, 0.4f);
            }
        } else if (rnd.nextFloat() < 0.03f) {
            ch.hetero = false; ch.photo = 0.5f;
            ch.cF = 0.7f; ch.cD = 0f; ch.cM = 0f; ch.cS = 0f; ch.cE = 0.3f;               // gana fotosíntesis: plan de planta
        }
        if (ch.hetero && rnd.nextFloat() < 0.3f) mutarDieta(ch, rnd);
        if (ch.hetero && rnd.nextFloat() < 0.5f) ch.lc += 0.9f;
        if (ch.lc >= 1f && rnd.nextFloat() < 0.6f) mutarCuerpo(ch, rnd);
        // cerebro: solo en animales grandes. Hay un sesgo suave hacia más mente cuando hay oxígeno y el linaje ya percibe y se mueve;
        // si no rinde, la selección (costo metabólico) lo descarta.
        if (ch.hetero && ch.lc >= 10f) {
            float sesgo = (edad > 1500f ? 0.02f : 0.004f) * clamp(o2 * 4f, 0f, 1f) * (ch.cS > 0.08f ? 1f : 0.25f);
            ch.mente = clamp(ch.mente + (float) rnd.nextGaussian() * 0.05f + sesgo, 0f, 1f);
            if (ch.mente > 0.15f && ch.cS < 0.12f) ch.cS += 0.02f;          // un cerebro necesita sentidos
            if (ch.mente > 0.3f && ch.cM < 0.15f) ch.cM += 0.02f;           // y manos / cuerpo ágil
        } else ch.mente = ch.hetero ? ch.mente * 0.9f : 0f;
        ch.fijarTrofia();
        ch.derivar();
        // forma: pequeñas derivas en varios genes y, de vez en cuando, un cambio grande en uno solo
        for (int i = 0; i < MN; i++) if (rnd.nextFloat() < 0.35f) ch.morf[i] = clamp(ch.morf[i] + (float) rnd.nextGaussian() * 0.07f, 0f, 1f);
        if (rnd.nextFloat() < 0.05f) { int i = rnd.nextInt(MN); ch.morf[i] = clamp(ch.morf[i] + (float) rnd.nextGaussian() * 0.25f, 0f, 1f); }

        return ch;
    }

    private void mutar(int idx, Env e, Random rnd) {
        if (idx >= sp.size()) return;
        Sp par = sp.get(idx);
        float[] pd = n.get(idx);
        Sp ch = crearHijo(par, e, rnd);
        incorporar(ch, idx);
    }

    static final int CAP = 4;

    private int miembros(int g) { int k = 0; for (Sp q : sp) if (gremio(q) == g) k++; return k; }

    private void consolidar() {
        int S = sp.size();
        if (S <= CAP) return;
        int cid = civ != null && civ.viva ? civ.esp : -1;
        java.util.ArrayList<Integer>[] gr = new java.util.ArrayList[16];
        for (int i = 0; i < S; i++) { int g = gremio(sp.get(i)); if (gr[g] == null) gr[g] = new java.util.ArrayList<>(); gr[g].add(i); }
        java.util.ArrayList<Integer> quitar = new java.util.ArrayList<>();
        for (java.util.ArrayList<Integer> l : gr) {
            if (l == null || l.size() <= CAP) continue;
            final float[] bm = new float[S];
            for (int i : l) bm[i] = sp.get(i).id == cid ? 1e9f : biomasa(i);
            l.sort((x, y) -> Float.compare(bm[y], bm[x]));
            int k = l.get(0);
            for (int t = CAP; t < l.size(); t++) {
                int i = l.get(t);
                float[] dk = n.get(k), di = n.get(i);
                for (int c = 0; c < N; c++) dk[c] = Math.min(1f, dk[c] + di[c]);
                quitar.add(i);
            }
        }
        if (quitar.isEmpty()) return;
        java.util.HashMap<Integer, Integer> pad = new java.util.HashMap<>();
        for (int i : quitar) pad.put(sp.get(i).id, sp.get(i).parent);
        for (Sp q : sp) { int g = 0; while (pad.containsKey(q.parent) && g++ < 1000) q.parent = pad.get(q.parent); }
        java.util.Collections.sort(quitar);
        for (int j = quitar.size() - 1; j >= 0; j--) { int i = quitar.get(j); sp.remove(i); n.remove(i); }
    }

    static int gremio(Sp p) {
        boolean ac = p.tierra < 0.3f;
        if (!p.hetero) {
            if (p.lc < 1f) return ac ? 0 : 1;
            if (ac) return !p.anchored ? 2 : (p.lc < 8f ? 3 : 4);
            return p.lc < 8f ? 5 : (p.lc < 14f ? 6 : 7);
        }
        if (p.lc < 1f) return 8;
        if (p.mente >= 0.55f) return ac ? 10 : 9;
        if (ac) return p.lc < 4f ? 14 : 11;
        return p.dA >= p.dH ? 12 : 13;
    }

    private void incorporar(Sp ch, int pi) {
        int g = gremio(ch);
        int cid = civ != null && civ.viva ? civ.esp : -1;
        float[] pd = n.get(pi);
        int w = -1; float wv = 1e30f, cnt = 0;
        for (int j = 0; j < sp.size(); j++) {
            Sp o = sp.get(j);
            if (gremio(o) != g) continue;
            cnt++;
            if (o.id == cid || j == pi) continue;
            float b = biomasa(j);
            if (b < wv) { wv = b; w = j; }
        }
        if (cnt >= CAP) {
            if (w < 0) return;
            Sp o = sp.get(w);
            ch.id = o.id; ch.parent = o.parent; ch.birth = o.birth;
            sp.set(w, ch);
            float[] dd = n.get(w);
            for (int c = 0; c < N; c++) { float v = pd[c] * 0.12f; dd[c] = Math.min(1f, dd[c] + v); pd[c] -= v; }
            return;
        }
        float[] cd = new float[N];
        for (int c = 0; c < N; c++) { float v = pd[c] * 0.12f; cd[c] = v; pd[c] -= v; }
        sp.add(ch); n.add(cd);
    }

    private void calcNivel(Sp[] P, float[] B, float[] Bsea, float[] Bland) {
        float plankSea = 0, anchSea = 0, landAuto = 0, faunaSea = 0, faunaLand = 0;
        for (int s = 0; s < P.length; s++) {
            Sp p = P[s];
            if (!p.hetero) {
                if (gas) plankSea += B[s];
                else if (p.anchored) { anchSea += Bsea[s]; landAuto += Bland[s]; }
                else { plankSea += Bsea[s]; landAuto += Bland[s] * 0.5f; }
            } else if (p.c >= 0.3f) { faunaSea += Bsea[s] + (gas ? Bland[s] : 0f); faunaLand += gas ? 0f : Bland[s]; }
        }
        float ref = gas ? N : Math.max(40f, nSea);
        int nv = 1;
        if (plankSea > 0.12f * ref) nv = 2;
        if (anchSea > 0.01f * N) nv = Math.max(nv, 3);
        if (landAuto > 0.02f * N) nv = Math.max(nv, 4);
        if (faunaSea > 0.004f * N) nv = Math.max(nv, 5);
        if (faunaLand > 0.002f * N) nv = Math.max(nv, 6);
        for (int s = 0; s < P.length; s++) {                         // 7: hay una especie con cerebro grande (aún sin civilización)
            Sp q = P[s];
            if (q.hetero && q.mente >= 0.55f && q.lc >= 12f && B[s] > 0.002f * N) { nv = Math.max(nv, 7); break; }
        }
        if (civ != null && civ.viva && civ.era() >= 2) nv = 8;                         // 8: civilización
        nivel = nv;
    }


    // ------------------------------------------------------------------ colonización
    public synchronized int civEra() { return civ != null && civ.viva ? civ.era() : -1; }
    public synchronized String civNombre() { return civ != null ? civ.nombre : ""; }
    public synchronized float civEstab() { return civ != null ? civ.estab : 0.5f; }
    public synchronized void civNota(String t) { if (civ != null && civ.viva) civ.ultimo = t; }
    public synchronized Sp civEspecie() {
        Civ k = civ;
        if (k == null || !k.viva) return null;
        int i = indiceDe(k.esp);
        return i < 0 ? null : sp.get(i).copy();
    }

    /** Una civilización llega a este mundo con su especie y sus cultivos, y funda una colonia. false si no puede vivir aquí. */
    public synchronized boolean fundarColonia(Sp esp, String nombre, float estab, Env e, Random r) {
        if (gas || e.hgt == null || (civ != null && civ.viva)) return false;
        entorno(e);
        if (o2 < 0.18f) o2 = 0.18f;                                   // la colonia ajusta el aire lo justo para respirar
        float pf = factorPresion(e);
        Sp p = esp.copy(); p.id = nextId++; p.birth = edad;
        int best = -1; float bs = -1f;
        for (int t = 0; t < 600; t++) {
            int c = r.nextInt(N);
            if (sea[c]) continue;
            float su = suitab(p, c, e, pf);
            if (su > bs) { bs = su; best = c; }
        }
        if (best < 0 || bs < 0.2f) return false;
        Sp cu = new Sp();                                             // cultivos que trae consigo
        cu.id = nextId++; cu.birth = edad; cu.hetero = false;
        cu.planPorDefecto();
        cu.tOpt = p.tOpt; cu.tTol = Math.min(60f, p.tTol + 10f); cu.photo = 0.9f; cu.r = 0.2f; cu.tierra = 1f; cu.aer = 0.3f;
        cu.fijarTrofia(); cu.derivar();
        float[] dp = new float[N], dc = new float[N];
        int cx = best % W, cy = best / W;
        for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
            int yy = cy + dy; if (yy < 0 || yy >= H) continue;
            int xx = Math.floorMod(cx + dx, W), i = xx + yy * W;
            if (sea[i]) continue;
            boolean c0 = dx == 0 && dy == 0;
            dp[i] = c0 ? 0.15f : 0.08f; dc[i] = c0 ? 0.35f : 0.2f;
        }
        sp.add(p); n.add(dp); sp.add(cu); n.add(dc);
        Civ nuevo = new Civ();
        nuevo.esp = p.id; nuevo.acuatica = false; nuevo.nombre = nombre;
        nuevo.tec = 8.0f; nuevo.pob = 3000.0; nuevo.estab = estab;
        nuevo.ultimo = "Colonia fundada";
        civN++; civ = nuevo; nivel = 8;
        return true;
    }

    // ------------------------------------------------------------------ civilizaciones
    /** Mente mínima de un linaje para que pueda fundar una civilización. */
    static final float UMBRAL_CIV = 0.62f;
    static final String[] CRISIS = {"guerra", "sequía", "epidemia", "erupción", "hambruna", "invasión"};
    static final String[] FIN = {"guerra nuclear", "colapso climático", "pandemia", "máquinas descontroladas", "guerra total"};

    private int indiceDe(int id) {
        for (int s = 0; s < sp.size(); s++) if (sp.get(s).id == id) return s;
        return -1;
    }

    /**
     * Hace pasar dtMyr de vida (con el bloqueo tomado). Una civilización nace cuando un linaje grande reúne suficiente cerebro y
     * población; avanza por diez eras con velocidad según su inteligencia, su población y su estabilidad; sufre crisis que la
     * hacen retroceder y, desde la era industrial, un riesgo de destruirse a sí misma. Presiona a los demás linajes y al clima.
     */
    private void civPaso(float dtMyr, Env e, Random rnd) {
        if (gas || sp.isEmpty() || dtMyr <= 0f || e.hgt == null) return;
        float dy = dtMyr / Universo.BIO;                              // años de juego
        if (civ != null && civ.viva) { civVive(dy, e, rnd); return; }
        if (civEspera > 0f) { civEspera = Math.max(0f, civEspera - dy); if (civEspera > 0f) return; }
        int best = -1; float bv = 0f;
        for (int s = 0; s < sp.size(); s++) {
            Sp q = sp.get(s);
            if (!q.hetero || q.lc < 13f || q.mente < UMBRAL_CIV) continue;
            float b = biomasa(s);
            if (b < 0.004f * N) continue;                             // hace falta una población viable
            float v = q.mente * (float) Math.sqrt(b);
            if (v > bv) { bv = v; best = s; }
        }
        if (best < 0) return;
        if (rnd.nextFloat() >= 1f - (float) Math.exp(-dy / 250f)) return;   // surge, de media, unos 250 años después de reunir las condiciones
        entorno(e);
        Sp q = sp.get(best);
        float[] d = n.get(best);
        float bm = 0f, bt = 0f;
        for (int c = 0; c < N; c++) { if (sea[c]) bm += d[c]; else bt += d[c]; }
        Civ nuevo = new Civ();
        nuevo.esp = q.id;
        nuevo.acuatica = bt < 0.3f * bm || q.tierra < 0.25f;
        nuevo.nombre = epiteto(q.id * 31 + civN * 977 + 5, seedL);
        nuevo.tec = 0.05f;
        nuevo.pob = 1500.0 + 3000.0 * rnd.nextFloat();
        nuevo.estab = clamp(0.25f + 0.5f * rnd.nextFloat() + 0.15f * q.mente, 0.15f, 0.9f);
        nuevo.ultimo = "Nace: " + nuevo.nombreTxt();
        civN++;
        civ = nuevo;
        nivel = 7;
    }

    static final double HX = 30000.0;

    private int handy(Civ k, float h, double cap) {
        final double beta = 0.03, am = 0.01, aM = 0.07, s = 5.0e-4, rho = 5.0e-3, gam = 0.01, lam = 100.0;
        double kappa = 1.0 + 9.0 * (1.0 - k.estab) * (1.0 - k.estab);
        if (!k.ini) {
            double esc0 = cap / HX;
            double p0 = Math.max(k.pob, 1.0) / esc0;
            double elite = k.estab > 0.66f ? 0.0 : 0.1 * (1.0 - k.estab);
            k.xc = p0 / (1.0 + elite);
            k.xe = p0 - k.xc;
            k.nat = lam;
            k.riq = rho * (k.xc + kappa * k.xe);
            k.pico = p0;
            k.cap0 = cap;
            k.ini = true;
        }
        if (cap != k.cap0 && cap > 0.0) {
            double f = k.cap0 / cap;
            k.xc *= f; k.xe *= f; k.riq *= f; k.pico *= f;
            k.cap0 = cap;
        }
        int ns = (int) Math.min(200.0, Math.ceil(h / 20.0));
        double hh = h / (double) ns;
        double dl = 6.67e-6 * (1.0 + 0.25 * k.tec);
        double xc = k.xc, xe = k.xe, y = k.nat, w = k.riq;
        for (int i = 0; i < ns; i++) {
            double wth = rho * (xc + kappa * xe);
            double cf = wth > 1e-12 ? Math.min(1.0, w / wth) : 1.0;
            double Cc = cf * s * xc, Ce = cf * kappa * s * xe;
            double ac = xc > 1e-9 ? am + Math.max(0.0, 1.0 - Cc / (s * xc)) * (aM - am) : aM;
            double ae = xe > 1e-9 ? am + Math.max(0.0, 1.0 - Ce / (s * xe)) * (aM - am) : aM;
            double prod = dl * xc * y;
            double nxc = xc * Math.exp((beta - ac) * hh);
            double nxe = xe * Math.exp((beta - ae) * hh);
            if (k.estab > 0.8f) nxe *= Math.exp(-0.004 * hh);
            double ny = (y + hh * gam * y * (lam - y)) / (1.0 + hh * dl * xc);
            if (ny > lam) ny = lam; else if (ny < 0.0) ny = 0.0;
            w = Math.max(0.0, w + hh * (prod - Cc - Ce));
            double wmax = 50.0 * rho * (nxc + kappa * nxe) + 1.0;
            if (w > wmax) w = wmax;
            xc = nxc; xe = nxe; y = ny;
        }
        k.xc = xc; k.xe = xe; k.nat = y; k.riq = w;
        double tot = xc + xe;
        k.pob = Math.max(1.0, tot * cap / HX);
        k.pico = Math.max(tot, k.pico * Math.exp(-0.0003 * h));
        if (tot < 25.0 && k.anios > 200f) return 2;
        if (!k.crisisAct && k.pico > 400.0 && tot < 0.5 * k.pico) {
            k.crisisAct = true;
            if (y < 40.0) k.causaCrisis = "agotamiento de los recursos naturales";
            else if (xe > 0.3 * xc && kappa > 2.0) k.causaCrisis = "colapso por desigualdad y exceso de élites";
            else k.causaCrisis = CRISIS[Math.abs((int) (k.anios * 7.0)) % CRISIS.length];
            return 1;
        }
        if (k.crisisAct && tot > 0.8 * k.pico) { k.crisisAct = false; k.pico = tot; }
        return 0;
    }

    private void civVive(float dy, Env e, Random rnd) {
        int idx = indiceDe(civ.esp);
        if (idx < 0) { civTermina("extinción", rnd, false); return; }
        entorno(e);
        Sp q = sp.get(idx);
        int hab = 0;                                                  // celdas donde su especie puede vivir
        final boolean ac = civ.acuatica;
        for (int c = 0; c < N; c++) {
            if ((ac ? sea[c] : !sea[c]) && Math.abs(Tc[c] - q.tOpt) < 1.6f * q.tTol) hab++;
        }
        final double habD = Math.max(20, hab);
        float rest = dy;
        final float paso = Math.max(40f, dy / 1500f);                 // a lo sumo 1500 pasos por llamada, aunque pasen millones de años
        float impacto = 0f, gasCo2 = 0f;
        while (rest > 1.0e-3f && civ.viva) {
            float h = Math.min(rest, paso);
            rest -= h;
            Civ k = civ;
            int era0 = k.era();
            double cap = Math.max(60.0, habD * 60.0 * Civ.PMULT[era0] * (ac ? 0.4 : 1.0));
            int st = handy(k, h, cap);
            float lleno = (float) Math.min(1.0, k.pob / cap);
            if (era0 < Civ.ERA.length - 1) {
                float pf = clamp((float) (Math.log10(Math.max(k.pob, 10.0)) - 2.5) / 4f, 0.25f, 1.5f);   // más gente, más inventos
                float v = (0.55f + 0.9f * q.mente) * (0.6f + 0.8f * k.estab) * pf;
                v *= clamp((float) Math.exp(0.2 * rnd.nextGaussian() * Math.sqrt(h / 40.0)), 0.3f, 3f);
                k.tec = Math.min(ac ? Civ.TEC_MAX_AC : Civ.TEC_MAX, k.tec + h / Civ.DUR[era0] * v);
            }
            k.anios += h;
            k.estab = Math.min(0.95f, k.estab + 0.00004f * h);
            int era = k.era();
            if (era > era0) k.ultimo = "Llega a: " + k.eraTxt();
            // crisis: guerras, sequías, epidemias... hacen caer la población y retroceder lo aprendido
            if (st == 1) {
                k.colapsos++;
                k.tec = Math.max(Math.max(0f, era - 1f), k.tec - (0.15f + 0.5f * rnd.nextFloat()));
                k.estab = Math.min(0.95f, k.estab + 0.03f);
                k.ultimo = "Crisis: " + k.causaCrisis + " (año " + (int) k.anios + ")";
                era = k.era();
            } else if (st == 2) {
                civTermina("colapso ecológico y social", rnd, false);
                break;
            }
            // autodestrucción: solo con tecnología capaz de hacerlo (y fuera del agua, donde no hay industria)
            if (era >= 5 && !ac) {
                final float[] fe = {0f, 0f, 0f, 0f, 0f, 1f, 1.3f, 0.9f, 0.4f, 0.1f};
                float lamX = (1.4f - k.estab) * fe[era] / 5000f;
                if (rnd.nextFloat() < 1f - (float) Math.exp(-lamX * h)) {
                    civTermina(FIN[rnd.nextInt(FIN.length)], rnd, true);
                    break;
                }
            }
            if (era >= 1) impacto += 0.00003f * h * era * lleno + 0.00008f * h * (float) Math.max(0.0, 1.0 - k.nat / 100.0) * era;                 // caza, cultivos, ciudades
            if (era >= 5) gasCo2 += 0.00004f * h * (era - 4) * lleno;           // industria
        }
        if (impacto > 0f) aplicarImpacto(Math.max(0.2f, (float) Math.exp(-impacto)), civ.esp);
        if (gasCo2 > 0f) co2 = Math.min(1f, co2 + gasCo2);
        if (civ.viva) nivel = civ.era() >= 2 ? 8 : 7;
    }

    /** La civilización termina. Si fue por autodestrucción, arrastra a buena parte de la biosfera. */
    private void civTermina(String causa, Random rnd, boolean destruccion) {
        Civ k = civ;
        k.viva = false; k.causa = causa;
        k.ultimo = "Fin: " + causa + " (año " + (int) k.anios + ")";
        civHist.add(k.nombreTxt() + " (" + k.eraTxt() + "): " + Util.fmtAniosJuego(k.anios) + ", fin por " + causa);
        while (civHist.size() > 6) civHist.remove(0);
        civEspera = 600f + 1800f * rnd.nextFloat();
        int idx = indiceDe(k.esp);
        if (idx >= 0) {
            sp.get(idx).mente *= 0.55f;                               // los supervivientes pierden mucho saber
            if (destruccion) {
                float[] d = n.get(idx);
                float f = 0.05f + 0.35f * rnd.nextFloat();
                for (int c = 0; c < N; c++) d[c] *= f;
            }
        }
        if (destruccion) {
            aplicarImpacto(0.3f + 0.4f * rnd.nextFloat(), k.esp);     // extinción masiva en tierra
            oscuro = Math.min(1f, oscuro + 0.35f);                    // invierno de impacto / nuclear
        }
        nivel = Math.min(nivel, 7);
    }

    /** Reduce lo que vive en tierra (menos la especie dominante): f es el factor que queda de la fauna grande. */
    private void aplicarImpacto(float f, int espId) {
        if (f > 0.9995f) return;
        for (int s = 0; s < sp.size(); s++) {
            Sp q = sp.get(s);
            if (q.id == espId) continue;
            float fs = (q.hetero && q.c >= 0.35f) ? f : 1f - (q.hetero ? 0.4f : 0.5f) * (1f - f);
            if (fs >= 0.9999f) continue;
            float[] d = n.get(s);
            for (int c = 0; c < N; c++) if (!sea[c]) d[c] *= fs;
        }
    }

    /** Líneas cortas para el panel del planeta (cabe en ~36 caracteres cada una). */
    public synchronized PlanetV.Asent[] asentamientos(Env e) {
        Civ k = civ;
        if (k == null || !k.viva || gas || sp.isEmpty()) return new PlanetV.Asent[0];
        entorno(e);
        Sp q = null;
        for (Sp t : sp) if (t.id == k.esp) { q = t; break; }
        if (q == null) return new PlanetV.Asent[0];
        int[] hab = new int[N]; int nh = 0;
        for (int c = 0; c < N; c++) if ((k.acuatica ? sea[c] : !sea[c]) && Math.abs(Tc[c] - q.tOpt) < 1.6f * q.tTol) hab[nh++] = c;
        if (nh == 0) return new PlanetV.Asent[0];
        int era = k.era();
        int cnt = Math.min(nh, 3 + era * 9 + (int) Math.log10(Math.max(10.0, k.pob)) * 4);
        Random rr = new Random(Double.doubleToLongBits(seedL) * 31L + 7919L * civN + k.esp);
        double[] w = new double[cnt]; double sw = 0;
        for (int i = 0; i < cnt; i++) { w[i] = 1.0 / (i + 1); sw += w[i]; }
        PlanetV.Asent[] out = new PlanetV.Asent[cnt];
        boolean[] usado = new boolean[N];
        for (int i = 0; i < cnt; i++) {
            int best = hab[rr.nextInt(nh)];
            for (int t = 0; t < 3; t++) {
                int c = hab[rr.nextInt(nh)];
                if (usado[best] || Math.abs(Tc[c] - q.tOpt) < Math.abs(Tc[best] - q.tOpt)) if (!usado[c]) best = c;
            }
            usado[best] = true;
            PlanetV.Asent a = new PlanetV.Asent();
            a.pob = k.pob * w[i] / sw;
            a.nombre = Nombres.palabra(rr);
            boolean reciente = i >= cnt * 0.7 && era >= 3 && a.pob < 5000;
            a.tipo = reciente ? "Colonia" : a.pob < 200 ? (era < 1 ? "Campamento" : "Aldea") : a.pob < 5000 ? "Pueblo" : a.pob < 1.0e6 ? "Ciudad" : "Metrópolis";
            a.u = (best % W + 0.5f) / W; a.v = (best / W + 0.5f) / H;
            out[i] = a;
        }
        return out;
    }

    public synchronized String[] civLineas() {
        ArrayList<String> L = new ArrayList<>();
        Civ k = civ;
        if (k != null && k.viva) {
            L.add(k.nombreTxt());
            L.add(k.eraTxt());
            L.add("Población: " + Civ.fmtPob(k.pob));
            L.add("Historia: " + Util.fmtAniosJuego(k.anios));
            L.add(String.format(java.util.Locale.US, "Tecnología %d%%  ·  crisis %d",
                    (int) (100f * k.tec / (k.acuatica ? Civ.TEC_MAX_AC : Civ.TEC_MAX)), k.colapsos));
            L.add("Estabilidad: " + k.estabTxt());
            if (!k.ultimo.isEmpty()) L.add(k.ultimo);
        } else {
            boolean pens = false;
            for (Sp q : sp) if (q.hetero && q.mente >= 0.45f && q.lc >= 12f) { pens = true; break; }
            if (k != null) {
                L.add(k.nombreTxt() + ": extinta");
                L.add("Causa: " + k.causa + "  ·  " + Util.fmtAniosJuego(k.anios));
            }
            if (pens) L.add(k == null ? "Vida inteligente, sin civilización aún" : "Sus herederos aún piensan");
        }
        if (civN > 1) L.add("Civilizaciones previas: " + (civN - 1));
        return L.toArray(new String[0]);
    }


    // ------------------------------------------------------------------ capas para dibujar
    public synchronized void capas(Capas out, Env e) {
        if (!gas && e.hgt != null) entorno(e);
        java.util.Arrays.fill(out.plank, (byte) 0); java.util.Arrays.fill(out.bent, (byte) 0);
        java.util.Arrays.fill(out.flora, (byte) 0); java.util.Arrays.fill(out.fauna, (byte) 0);
        java.util.Arrays.fill(out.micro, (byte) 0); java.util.Arrays.fill(out.hue, (byte) 0);
        java.util.Arrays.fill(out.sess, (byte) 0); java.util.Arrays.fill(out.lin, (byte) 0);
        float[] fl = new float[N], pl = new float[N], bt = new float[N], fa = new float[N], mi = new float[N], mx = new float[N], ss = new float[N];
        for (int s = 0; s < sp.size(); s++) {
            Sp p = sp.get(s); float[] d = n.get(s);
            for (int c = 0; c < N; c++) {
                float v = d[c]; if (v <= 0f) continue;
                if (p.hetero) {
                    if (p.c >= 0.3f) fa[c] += v; else mi[c] += v;
                    if (!gas && p.anchored && sea[c] && p.c >= 0.15f) ss[c] += v;
                }
                else {
                    if (!gas && p.anchored) { if (sea[c]) bt[c] += v; else fl[c] += v; }
                    else if (!gas && !sea[c]) fl[c] += v * 0.6f;
                    else pl[c] += v;
                    if (v > mx[c]) { mx[c] = v; out.hue[c] = (byte) Math.round(p.hue * 255f); out.lin[c] = (byte) (p.id & 0xff); }
                }
            }
        }
        for (int c = 0; c < N; c++) {
            out.plank[c] = q8(pl[c]); out.bent[c] = q8(bt[c]); out.flora[c] = q8(fl[c]);
            out.fauna[c] = q8(fa[c]); out.micro[c] = q8(mi[c]); out.sess[c] = q8(ss[c]);
        }
    }

    // ------------------------------------------------------------------ especies para la interfaz
    private static final String[] SIL1 = {"ka", "ve", "mi", "lo", "su", "ra", "te", "no", "fi", "za", "hu", "be"};
    private static final String[] SIL2 = {"len", "dor", "xis", "mar", "tun", "vel", "ria", "pho", "gan", "sel"};

    static String epiteto(int id, float seed) {
        int h = (int) (seed * 977f) * 31 + id * 7919;
        h ^= h >>> 15; h *= 0x2c1b3c6d; h ^= h >>> 12; h *= 0x297a2d39; h ^= h >>> 15;
        String a = SIL1[(h >>> 4) % SIL1.length], b = SIL2[(h >>> 11) % SIL2.length];
        String c = SIL1[(h >>> 18) % SIL1.length];
        return Character.toUpperCase(a.charAt(0)) + a.substring(1) + c + b;
    }

    static String tipoEsp(Sp p, boolean mar, boolean gas) {
        if (!p.hetero) {
            if (gas) return "Microalga aérea";
            if (mar) {
                if (p.anchored) return p.c < 0.25f ? "Alga bentónica" : (p.c < 0.5f ? "Alga laminar" : "Pradera marina");
                return p.c < 0.2f ? "Fitoplancton" : "Alga flotante";
            }
            if (!p.anchored) return "Costra fotosintética";
            return p.c < 0.2f ? "Musgo" : p.c < 0.45f ? "Helecho" : p.c < 0.7f ? "Arbusto" : "Árbol";
        }
        if (gas) return p.c < 0.3f ? "Microbio heterótrofo aéreo" : "Fauna flotante";
        if (p.lc >= 10f && !p.anchored) {                            // animales con cerebro grande
            if (p.mente >= 0.8f) return mar ? "Especie marina sapiente" : "Especie sapiente";
            if (p.mente >= 0.55f) return mar ? "Especie marina inteligente" : "Especie inteligente";
            if (p.mente >= 0.3f) return mar ? "Cefalópodo astuto" : "Vertebrado astuto";
        }
        if (mar) {
            if (p.anchored && p.c >= 0.15f) return p.c < 0.5f ? "Esponja" : "Coral";
            if (p.c < 0.12f) return "Bacteria depredadora";
            if (p.c < 0.3f) return "Protozoo";
            return p.c < 0.5f ? "Invertebrado marino" : p.c < 0.75f ? "Pez" : "Gran pez";
        }
        if (p.c < 0.12f) return "Bacteria del suelo";
        if (p.c < 0.3f) return "Microfauna";
        return p.c < 0.5f ? "Artrópodo" : p.c < 0.75f ? "Vertebrado terrestre" : "Gran vertebrado";
    }

    /** Linajes vivos con su hábitat real (según dónde está su población en el mapa). Ordenados por biomasa. */
    public synchronized PlanetV.Esp[] especies(Env e) {
        if (!gas && e.hgt != null) entorno(e);
        int S = sp.size();
        PlanetV.Esp[] out = new PlanetV.Esp[S];
        for (int s = 0; s < S; s++) {
            Sp q = sp.get(s); float[] d = n.get(s);
            float bm = 0f, bt = 0f;
            for (int c = 0; c < N; c++) {
                float v = d[c]; if (v <= 0f) continue;
                if (gas || sea[c]) bm += v; else bt += v;
            }
            PlanetV.Esp x = new PlanetV.Esp();
            x.id = q.id; x.planta = !q.hetero; x.hetero = q.hetero; x.anclada = q.anchored;
            x.c = q.c; x.hue = q.hue; x.edad = Math.max(0f, edad - q.birth); x.tOpt = q.tOpt;
            x.lc = q.lc; x.cF = q.cF; x.cD = q.cD; x.cM = q.cM; x.cS = q.cS; x.cE = q.cE; x.morf = q.morf.clone();
            x.bioMar = bm; x.bioTierra = bt;
            float tot = bm + bt;
            x.marino = bm > 0f && bm >= 0.15f * tot;
            x.terrestre = bt > 0f && bt >= 0.15f * tot;
            boolean mar = gas || bm >= bt;
            x.nombre = tipoEsp(q, mar, gas) + " " + epiteto(q.id, seedL);
            x.detalle = String.format(java.util.Locale.US, "Biomasa %.1f%%  ·  hace %s  ·  óptimo %d K  ·  complej. %d%% (%s)  ·  %s  ·  mente %d%%",
                    tot / N * 100f, Util.fmtAniosJuego(x.edad / Universo.BIO), (int) q.tOpt, (int) (q.c * 100f), celulas(q), metabolismo(q), (int) (q.mente * 100f));
            out[s] = x;
        }
        java.util.Arrays.sort(out, (a, b) -> Float.compare(b.bioMar + b.bioTierra, a.bioMar + a.bioTierra));
        return out;
    }

    /** Estado de las reservas para el panel: {CO2, nutrientes en el mar, nutrientes en tierra, materia orgánica}; -1 si no hay dato. */
    public synchronized float[] reservas() {
        if (!recInit) return new float[]{Math.max(co2, 0f), -1f, -1f, 0f};
        float sm = 0f, sl = 0f, dd = 0f; int nm = 0, nl = 0;
        for (int c = 0; c < N; c++) {
            if (gas || sea[c]) { sm += nut[c]; nm++; } else { sl += nut[c]; nl++; }
            dd += det[c];
        }
        return new float[]{co2, nm > 0 ? sm / nm : -1f, nl > 0 ? sl / nl : -1f, dd / N};
    }

    /** Tamaño del cuerpo en palabras: lc es el log2 del número de células. */
    static String celulas(Sp q) {
        if (q.lc < 1f) return "unicelular";
        double c = Math.pow(2.0, q.lc);
        if (c < 1000.0) return String.format(java.util.Locale.US, "~%d cél.", (int) c);
        if (c < 1.0e6) return String.format(java.util.Locale.US, "~%d mil cél.", (int) (c / 1000.0));
        return String.format(java.util.Locale.US, "~%d M cél.", (int) (c / 1.0e6));
    }

    static String metabolismo(Sp q) {
        String m;
        // la dieta efectiva sale del cuerpo: cazar animales exige células móviles y sensoriales
        float wa = q.dA, wh = q.dH * (q.lc >= 1f ? 0.35f + 0.65f * Math.min(1f, (q.cM + q.cS) / 0.2f) : 1f), wd = q.dD;
        float tw = Math.max(1e-3f, wa + wh + wd);
        if (!q.hetero) m = q.photo >= 0.5f ? "fotótrofo" : "quimiolitótrofo";
        else if (wd / tw >= 0.5f) m = "descomponedor";
        else if (wa / tw >= 0.6f) m = "herbívoro";
        else if (wh / tw >= 0.6f) m = "carnívoro";
        else m = "omnívoro";
        m += q.aer >= 0.5f ? " aerobio" : q.aer < 0.2f ? " anaerobio" : " facultativo";
        if (!q.hetero && q.fix >= 0.3f) m += ", fija N";
        return m;
    }

    static byte q8(float v) { return (byte) Math.round(clamp(v, 0f, 1f) * 255f); }

    // ------------------------------------------------------------------ guardado
    public synchronized void escribir(StringBuilder sb) {
        sb.append("L|").append(edad).append('|').append(o2).append('|').append(ferr).append('|').append(oscuro)
          .append('|').append(nextId).append('|').append(acc).append('|').append(gas ? 1 : 0).append('|').append(seedL).append('|').append(co2).append('\n');
        Base64.Encoder enc = Base64.getEncoder();
        for (int s = 0; s < sp.size(); s++) {
            Sp p = sp.get(s);
            sb.append("E|").append(p.id).append('|').append(p.parent).append('|').append(p.hetero ? 1 : 0).append('|')
              .append(p.anchored ? 1 : 0).append('|').append(p.tOpt).append('|').append(p.tTol).append('|').append(p.photo)
              .append('|').append(p.r).append('|').append(p.mov).append('|').append(p.c).append('|').append(p.tierra)
              .append('|').append(p.hue).append('|').append(p.birth).append('|')
              .append(p.aer).append('|').append(p.needN).append('|').append(p.fix).append('|').append(p.uvT).append('|')
              .append(p.eff).append('|').append(p.dA).append('|').append(p.dH).append('|').append(p.dD).append('|')
              .append(p.lc).append('|').append(p.cF).append('|').append(p.cD).append('|').append(p.cM).append('|')
              .append(p.cS).append('|').append(p.cE).append('|');
            for (int i = 0; i < MN; i++) sb.append(p.morf[i]).append('|');
            sb.append(p.mente).append('|');
            float[] d = n.get(s);
            byte[] q = new byte[N];
            for (int c = 0; c < N; c++) q[c] = (byte) Math.round(Math.sqrt(clamp(d[c], 0f, 1f)) * 255.0);
            sb.append(enc.encodeToString(q)).append('\n');
        }
        if (recInit) {
            byte[] qa = new byte[N], qb = new byte[N];
            for (int c = 0; c < N; c++) {
                qa[c] = (byte) Math.round(clamp(nut[c], 0f, 1f) * 255f);
                qb[c] = (byte) Math.round(clamp(det[c], 0f, 1f) * 255f);
            }
            sb.append("U|").append(enc.encodeToString(qa)).append('|').append(enc.encodeToString(qb)).append('\n');
        }
        Civ k = civ;
        if (k != null || civN > 0) {
            sb.append("Z|").append(civN).append('|').append(civEspera).append('|');
            if (k != null) {
                sb.append(1).append('|').append(k.esp).append('|').append(k.tec).append('|').append(k.estab).append('|').append(k.anios)
                  .append('|').append(k.pob).append('|').append(k.colapsos).append('|').append(k.viva ? 1 : 0).append('|').append(k.acuatica ? 1 : 0)
                  .append('|').append(Civ.limpio(k.nombre)).append('|').append(Civ.limpio(k.causa)).append('|').append(Civ.limpio(k.ultimo))
                  .append('|').append(k.xc).append('|').append(k.xe).append('|').append(k.nat).append('|').append(k.riq).append('|').append(k.pico).append('|').append(k.cap0).append('|').append(k.ini ? 1 : 0);
            } else sb.append(0);
            sb.append('\n');
        }
        for (String h : civHist) sb.append("Y|").append(Civ.limpio(h)).append('\n');
    }

    /** Línea Z: civilizaciones de este mundo (contadores y la actual o última). */
    public synchronized void leerZ(String[] p) {
        civN = Integer.parseInt(p[1]); civEspera = Float.parseFloat(p[2]);
        if (p.length >= 15 && p[3].equals("1")) {
            Civ k = new Civ();
            k.esp = Integer.parseInt(p[4]); k.tec = Float.parseFloat(p[5]); k.estab = Float.parseFloat(p[6]);
            k.anios = Float.parseFloat(p[7]); k.pob = Double.parseDouble(p[8]); k.colapsos = Integer.parseInt(p[9]);
            k.viva = p[10].equals("1"); k.acuatica = p[11].equals("1");
            k.nombre = p[12]; k.causa = p[13]; k.ultimo = p[14];
            if (p.length >= 22) {
                k.xc = Double.parseDouble(p[15]); k.xe = Double.parseDouble(p[16]); k.nat = Double.parseDouble(p[17]);
                k.riq = Double.parseDouble(p[18]); k.pico = Double.parseDouble(p[19]); k.cap0 = Double.parseDouble(p[20]);
                k.ini = p[21].equals("1");
            }
            civ = k;
            if (k.viva) nivel = 8;
        }
    }

    /** Línea Y: una civilización anterior ya caída. */
    public synchronized void leerY(String[] p) {
        if (p.length >= 2) civHist.add(p[1]);
    }

    public static Life leerL(String[] p, Random r) {
        Life l = new Life(Float.parseFloat(p[8]), p[7].equals("1"), r);
        l.edad = Float.parseFloat(p[1]); l.o2 = Float.parseFloat(p[2]); l.ferr = Float.parseFloat(p[3]);
        l.oscuro = Float.parseFloat(p[4]); l.nextId = Integer.parseInt(p[5]); l.acc = Float.parseFloat(p[6]);
        if (p.length > 9) l.co2 = Float.parseFloat(p[9]);
        return l;
    }

    public synchronized void leerE(String[] p) {
        Sp s = new Sp();
        s.id = Integer.parseInt(p[1]); s.parent = Integer.parseInt(p[2]);
        s.hetero = p[3].equals("1"); s.anchored = p[4].equals("1");
        s.tOpt = Float.parseFloat(p[5]); s.tTol = Float.parseFloat(p[6]); s.photo = Float.parseFloat(p[7]);
        s.r = Float.parseFloat(p[8]); s.mov = Float.parseFloat(p[9]); s.c = Float.parseFloat(p[10]);
        s.tierra = Float.parseFloat(p[11]); s.hue = Float.parseFloat(p[12]); s.birth = Float.parseFloat(p[13]);
        if (p.length >= 23) {
            s.aer = Float.parseFloat(p[14]); s.needN = Float.parseFloat(p[15]); s.fix = Float.parseFloat(p[16]);
            s.uvT = Float.parseFloat(p[17]); s.eff = Float.parseFloat(p[18]);
            s.dA = Float.parseFloat(p[19]); s.dH = Float.parseFloat(p[20]); s.dD = Float.parseFloat(p[21]);
        } else if (s.hetero) s.aer = 0.7f;
        if (p.length >= 29) {
            s.lc = Float.parseFloat(p[22]); s.cF = Float.parseFloat(p[23]); s.cD = Float.parseFloat(p[24]);
            s.cM = Float.parseFloat(p[25]); s.cS = Float.parseFloat(p[26]); s.cE = Float.parseFloat(p[27]);
            s.fijarTrofia(); s.derivar();
        } else s.planPorDefecto();       // partida anterior al plan corporal: se deduce de la complejidad guardada
        if (p.length >= 29 + MN) {
            for (int i = 0; i < MN; i++) s.morf[i] = clamp(Float.parseFloat(p[28 + i]), 0f, 1f);
            if (p.length >= 30 + MN) s.mente = clamp(Float.parseFloat(p[28 + MN]), 0f, 1f);
        } else {                         // sin genes de forma guardados: una forma propia y estable para este linaje
            Random hr = new Random(s.id * 7919L + 17L);
            for (int i = 0; i < MN; i++) s.morf[i] = clamp(0.5f + (float) hr.nextGaussian() * 0.13f, 0f, 1f);
        }
        byte[] q = Base64.getDecoder().decode(p[p.length - 1]);
        float[] d = new float[N];
        for (int c = 0; c < N && c < q.length; c++) { float v = (q[c] & 0xff) / 255f; d[c] = v * v; }
        sp.add(s); n.add(d);
    }

    public synchronized void leerU(String[] p) {
        byte[] qa = Base64.getDecoder().decode(p[1]), qb = Base64.getDecoder().decode(p[2]);
        for (int c = 0; c < N && c < qa.length; c++) nut[c] = (qa[c] & 0xff) / 255f;
        for (int c = 0; c < N && c < qb.length; c++) det[c] = (qb[c] & 0xff) / 255f;
        recInit = true;
    }
}
