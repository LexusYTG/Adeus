package com.lexus2026.adeux.logica;

import static com.lexus2026.adeux.logica.Util.*;

import java.util.ArrayList;
import java.util.Random;

/**
 * Universo: física N-cuerpos, clima y ecosistemas. Pertenece al hilo de simulación (Sim):
 * nada de esto se llama desde el hilo de render.
 */
public class Universo {
    public static final float G = 39.478f;
    public static final float DT_MAX = 0.006f;
    /** Suelo del paso de integración (años). Más abajo el coste se dispara; las órbitas tan cortas las vigila el guardián. */
    public static final float DT_MIN = 0.001f;
    /** Paso = ETA_DT × tiempo dinámico del pericentro más cerrado (≈ 21 pasos por órbita circular). */
    static final float ETA_DT = 0.3f;
    public static final float ME = 3.0e-6f;
    /** Cuerpos de verdad (planetoides y planetas, desde 0,4 M⊕) se resuelven con ETA_DT; el escombro menor, con este paso más holgado. */
    static final float ETA_ESC = 0.75f, M_GRANDE = 0.4f * ME;
    static final float EPS = 0.0004f;
    /** Millones de años de vida por año simulado. A 10 años/s la vida corre a 5 Myr/s. */
    public static final float BIO = 0.5f;
    /** Años estelares por año de juego: 1 = tiempo real. Un año de juego es un año: una estrella no muere en miles de años.
     *  (La vida va aparte, a BIO millones de años por año de juego, para que los ecosistemas sí se muevan.) */
    public static final double ESTELAR = 1.0;

    public static final int TIPO_SIN_ATM = 0, TIPO_ROCA = 1, TIPO_VENUS = 2, TIPO_HELADO = 3, TIPO_LAVA = 4,
            TIPO_GAS = 5, TIPO_ENVOLTURA = 6;

    public double t = 0;
    public final ArrayList<Sys> sistemas = new ArrayList<>();
    public Sys activo;
    public final Random rnd = new Random();
    public int nextBodyId = 1, nextSysId = 1;
    /** Guardián de la física: revisa fotos del estado en otro hilo y le pide a la física un paso más corto si hace falta. */
    final Guardian guardian = new Guardian();
    private int pasosFoto = 0, evento = 0;       // pasos desde la última foto; cambios discontinuos (para que el guardián no los confunda con errores)
    private Sys ultimoSis;

    private float[] X = new float[0], Y = new float[0], Z = new float[0];
    private float[] VX = new float[0], VY = new float[0], VZ = new float[0];
    private float[] AX = new float[0], AY = new float[0], AZ = new float[0];
    private float[] M = new float[0], GS = new float[0], R = new float[0];
    private boolean[] dead = new boolean[0];
    private Body[] B = new Body[0];
    private int n;
    static final int PAR_MIN = 160;                 // por debajo de esto, un solo hilo es más barato
    private float[][] PX = new float[0][], PY = new float[0][], PZ = new float[0][];
    private final int[][] cand = new int[Hilos.PAR][64];
    private final int[] nCand = new int[Hilos.PAR];

    // estrella principal y masa estelar del paso actual (para el radio de acreción efectivo)
    private float mEst = 1f, cEx = 0f, cEy = 0f, cEz = 0f;
    /**
     * Radio de acreción efectivo (UA) de un planetesimal: el mayor entre el radio visual rc(m) y una fracción del radio de
     * Hill (0,25·a·∛(m/3M★)). Así la acreción escala con la distancia como en la realidad (gravedad y enfoque), en vez
     * de ser igual a 1 UA que a 40 UA, y el disco exterior también crece en tiempos de juego.
     */
    private float rAcrecion(float m, float x, float y, float z) {
        float dx = x - cEx, dy = y - cEy, dz = z - cEz;
        float a = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float rh = 0.25f * a * (float) Math.cbrt(m / (3f * Math.max(mEst, 0.05f)));
        return Math.max(rc(m), rh);
    }

    public static float rc(float m) { return 0.03f * (float) Math.cbrt(m / 1.0e-6f); }
    static float sstep(float v) { v = clamp(v, 0f, 1f); return v * v * (3f - 2f * v); }

    // ---------------------------------------------------------------- creación
    /** Perfil radial de la densidad superficial de sólidos (unidades relativas): ley de potencias r^-1,5 de la nebulosa
     *  solar de masa mínima, salto ×4 al pasar la línea de hielo y corte exponencial en el borde exterior del disco. */
    static float sigmaSolidos(float r, float frost, float rc) {
        float fz = sstep((r - 0.6f * frost) / frost);
        return (float) Math.pow(r, -1.5) * (1f + 3f * fz) * (float) Math.exp(-Math.sqrt(r / rc));
    }

    /** Gas y polvo fino: r^-1 con el mismo corte exterior (el gas llega más lejos que los sólidos). */
    static float sigmaGas(float r, float rc) {
        return (float) Math.pow(r, -1.0) * (float) Math.exp(-Math.sqrt(r / rc));
    }

    /** Masa relativa de sólidos del disco (fracción de la masa estelar) para 200 escombros: ≈ MMSN (2·10⁻⁴ M☉ por M☉). */
    static final float F_SOLIDOS = 2.0e-4f, F_GAS = 1.2e-3f;
    /** Semillas: planetesimales de partida. Pesan como mucho 0,02 M⊕; el resto de la masa nace como polvo y gas en anillos. */
    static final float SEED_MAX = 6.0e-8f, SEED_FRAC = 0.05f;
    /** Anillos radiales (espaciados en ln r) del polvo y del gas del disco. */
    public static final int NB = 64;
    /** Un cuerpo barre su zona de alimentación una vez cada N_ORB órbitas (compresión ~300× del tiempo real, ~10⁵ órbitas). */
    static final float N_ORB = 300f;
    /** Núcleo mínimo (sólidos) para retener gas del disco: 5 M⊕. */
    static final float M_NUCLEO = 1.5e-5f;
    /** El gas del disco se disipa (fotoevaporación y viento): vida media en años de juego. */
    static final float TAU_GAS = 15000f;

    /** {rIn, ro, rc, frost, metalicidad} del disco; los comparten disco() y polvoInicial(). */
    static float zDisco = 1f;
    public float zCrear = -1f;

    private static float[] parametrosDisco(float Mtot, float lumTot, float sepBin, float rOut, long seed) {
        float rIn = Math.max(0.2f * (float) Math.sqrt(Math.max(lumTot, 1.0e-4f)),
                (float) Math.cbrt(Math.max(Mtot, 0.05f) * 9.0e-4f));
        if (sepBin > 0f) rIn = Math.max(rIn, 2.6f * sepBin + 0.2f);   // órbitas circumbinarias estables
        float ro = Math.max(rOut, rIn * 1.6f);
        float rc = Math.max(0.45f * ro, rIn * 2f);                    // radio característico del corte exponencial
        float frost = 2.7f * (float) Math.sqrt(Math.max(lumTot, 0.01f));
        float metal = (0.6f + 0.8f * new Random(seed).nextFloat()) * (float) Math.pow(Math.max(0.05f, zDisco), 0.7);
        return new float[]{rIn, ro, rc, frost, metal};
    }

    /**
     * Semillas del disco (planetesimales). Función pura (también la usa el editor para la vista previa).
     * Se siembran con densidad uniforme en ln r y su masa sigue Σ(r): sólidos ∝ r^-1,5 con salto ×4 en la línea de hielo.
     * Son chicas (≤ 0,02 M⊕): la mayor parte de la masa del disco está como polvo (ver polvoInicial) y las semillas
     * crecen barriéndolo, como en la acreción real, en vez de nacer ya con masa de planeta.
     * Órbitas casi circulares y coplanares (excentricidad de Rayleigh ~0,01; inclinación ~la mitad).
     */
    public static ArrayList<Body> disco(float Mtot, float lumTot, float sepBin, int nRock, int nGas,
                                        float rOut, long seed) {
        ArrayList<Body> out = new ArrayList<>();
        if (nRock + nGas <= 0) return out;
        Random r = new Random(seed);
        r.nextFloat();                                               // (la metalicidad usa el primer número)
        float[] pr = parametrosDisco(Mtot, lumTot, sepBin, rOut, seed);
        float rIn = pr[0], ro = pr[1], rc = pr[2], frost = pr[3], metal = pr[4];
        float lnIn = (float) Math.log(rIn), lnOut = (float) Math.log(ro);
        int nT = nRock + nGas;
        float[] w = new float[nT];
        float sumR = 0f;
        for (int i = 0; i < nT; i++) {
            boolean gasP = i >= nRock;
            float rad = (float) Math.exp(lnIn + (lnOut - lnIn) * r.nextFloat());
            Body b = new Body();
            float jit = (float) Math.exp(0.45 * r.nextGaussian());     // dispersión lognormal de masas
            w[i] = sigmaSolidos(rad, frost, rc) * rad * rad * jit;
            if (!gasP) sumR += w[i];
            b.x = rad;                                               // provisional: se guarda el radio
            out.add(b);
        }
        float mSol = F_SOLIDOS * Mtot * metal * (nRock / 200f);
        for (int i = 0; i < nT; i++) {
            boolean gasP = i >= nRock;
            Body b = out.get(i);
            float rad = b.x;
            float fz = sstep((rad - 0.6f * frost) / frost);           // 0 dentro de la línea de hielo, 1 fuera
            if (gasP) {
                b.m = 0.5f * SEED_MAX * (0.6f + 0.8f * r.nextFloat());   // polvo fino con volátiles
                b.gas = b.m * fz * (0.45f + 0.40f * r.nextFloat());      // el gas solo se conserva más allá de la línea de hielo
            } else {
                b.m = Math.min(SEED_MAX, Math.max(5.0e-9f, SEED_FRAC * mSol * w[i] / sumR));
            }
            float th = r.nextFloat() * 6.2831855f;
            float cs = (float) Math.cos(th), sn = (float) Math.sin(th);
            float vc = (float) Math.sqrt(G * Mtot / rad);
            float e = 0.012f * (float) Math.sqrt(-2.0 * Math.log(Math.max(1.0e-6, 1.0 - r.nextFloat())));   // Rayleigh
            float ph = r.nextFloat() * 6.2831855f;
            float sub = gasP ? 0.995f : 1.0f;                         // el gas, con presión, orbita un poco más lento
            float vt = vc * sub * (1f + e * (float) Math.cos(ph));
            float vr = vc * e * (float) Math.sin(ph);
            float inc = 0.5f * e;
            b.x = rad * cs; b.z = rad * sn; b.y = rad * inc * (float) r.nextGaussian();
            b.vx = -sn * vt + cs * vr; b.vz = cs * vt + sn * vr;
            b.vy = vc * inc * (float) r.nextGaussian();
        }
        return out;
    }

    /**
     * Reserva de polvo y gas del disco, por anillos: {rIn, ro, NB masas de sólidos, NB masas de gas} (masas solares).
     * Sólidos = lo que no está en las semillas; siguen Σ ∝ r^-1,5 con salto en la línea de hielo. Gas: Σ ∝ r^-1.
     */
    public static float[] polvoInicial(float Mtot, float lumTot, float sepBin, int nRock, int nGas,
                                       float rOut, long seed) {
        float[] pr = parametrosDisco(Mtot, lumTot, sepBin, rOut, seed);
        float rIn = pr[0], ro = pr[1], rc = pr[2], frost = pr[3], metal = pr[4];
        float[] out = new float[2 + 2 * NB];
        out[0] = rIn; out[1] = ro;
        float l0 = (float) Math.log(rIn), dl = ((float) Math.log(ro) - l0) / NB;
        float[] ws = new float[NB], wg = new float[NB];
        float sws = 0f, swg = 0f;
        for (int k = 0; k < NB; k++) {
            float rk = (float) Math.exp(l0 + (k + 0.5f) * dl);
            ws[k] = sigmaSolidos(rk, frost, rc) * rk * rk; sws += ws[k];
            wg[k] = sigmaGas(rk, rc) * rk * rk; swg += wg[k];
        }
        float semillas = 0f;
        ArrayList<Body> d = disco(Mtot, lumTot, sepBin, nRock, nGas, rOut, seed);
        for (int i = 0; i < nRock && i < d.size(); i++) semillas += d.get(i).m;
        float polvo = Math.max(0f, F_SOLIDOS * Mtot * metal * (nRock / 200f) - semillas);
        float gas = F_GAS * Mtot * (nGas / 300f);
        for (int k = 0; k < NB; k++) {
            out[2 + k] = polvo * ws[k] / sws;
            out[2 + NB + k] = gas * wg[k] / swg;
        }
        return out;
    }

    public static float tempSecundaria(float tempPrim, float q) { return tempPrim * (float) Math.pow(q, 0.505); }

    /** Crea un sistema. q = masa 2ª estrella / masa 1ª; sep en UA. */
    public Sys crear(int id, String nombre, float masa, float temp, float spin, int nRock, int nGas, float rOut,
                     float ux, float uy, long seed, boolean binaria, float q, float sep) {
        return crear(id, nombre, masa, temp, spin, nRock, nGas, rOut, ux, uy, seed, binaria, q, sep, (byte) 0);
    }

    /** Como crear(), con tipo de objeto central: 0 estrella, 1 enana blanca, 2 púlsar, 3 agujero negro. */
    public Sys crear(int id, String nombre, float masa, float temp, float spin, int nRock, int nGas, float rOut,
                     float ux, float uy, long seed, boolean binaria, float q, float sep, byte tipo) {
        float zc = zCrear;
        zCrear = -1f;
        zDisco = zc > 0f ? zc : 1f;
        Sys s = new Sys();
        s.zMet = zc;
        s.id = id; if (id >= nextSysId) nextSysId = id + 1;
        s.nombre = nombre; s.ux = ux; s.uy = uy; s.temp = temp; s.spin = spin;
        Body st = new Body();
        st.id = nextBodyId++; st.star = true; st.m = masa; st.temp = temp; st.name = nombre; st.tipoEst = tipo;
        s.cuerpos.add(st);
        float mTot = masa, lum = Sys.lumDe(st);
        if (binaria) {
            Body st2 = new Body();
            st2.id = nextBodyId++; st2.star = true; st2.m = masa * q; st2.temp = tipo == 0 ? tempSecundaria(temp, q) : Sys.tempMS(st2.m);
            st2.name = nombre + " B";
            mTot = st.m + st2.m; lum += Sys.lumDe(st2);
            st.x = -sep * (st2.m / mTot); st2.x = sep * (st.m / mTot);
            float vRel = (float) Math.sqrt(G * mTot / sep);
            st.vz = -vRel * (st2.m / mTot); st2.vz = vRel * (st.m / mTot);
            s.cuerpos.add(st2);
        }
        ArrayList<Body> d = disco(mTot, lum, binaria ? sep : 0f, nRock, nGas, rOut, seed);
        for (Body b : d) b.id = nextBodyId++;
        s.cuerpos.addAll(d);
        s.polvo = polvoInicial(mTot, lum, binaria ? sep : 0f, nRock, nGas, rOut, seed);
        s.tSync = t;
        zDisco = 1f;
        sistemas.add(s);
        return s;
    }

    public Sys sistema(int id) {
        for (Sys s : sistemas) if (s.id == id) return s;
        return null;
    }

    public Body cuerpo(Sys s, int id) {
        if (s == null) return null;
        for (Body b : s.cuerpos) if (b.id == id) return b;
        return null;
    }

    // ------------------------------------------------------------------ tiempo
    public void avanzar(float years) {
        t += years;
        if (activo == null) return;            // en el visor del universo no se simula nada paso a paso
        simular(activo, years);
        activo.tSync = t;
        evolucionarEstrellas(activo, years, null);
        ambiente(activo, years);
    }

    public void eventosVida(float years) {
        Sys s = activo;
        if (s == null || years <= 0f) return;
        if (vidaAutonoma) brotarVida(s, years, null);
        colonizar(s, years);
    }

    public final java.util.concurrent.ConcurrentLinkedQueue<Object[]> brotesPend = new java.util.concurrent.ConcurrentLinkedQueue<>();

    public void procesarBrotes() {
        Object[] o;
        while ((o = brotesPend.poll()) != null) brotarVida((Sys) o[0], (Double) o[1], null);
    }

    public void acumularActiva(int exceptoId) {
        Sys s = activo;
        if (s == null) return;
        if (s.tVida < 0) s.tVida = t;
        double dt = Math.max(0.0, t - s.tVida);
        s.tVida = t;
        if (dt <= 0.0) return;
        for (Body b : s.cuerpos.toArray(new Body[0])) {
            if (b.star || b.name.isEmpty() || b.life == null || b.id == exceptoId) continue;
            b.deudaSuma(dt * BIO);
        }
    }


    // -------------------------------------------------------- colonización
    private float colAcum;
    /** Las civilizaciones de era 8 colonizan los mundos de su sistema; las de era 9 también los de otros sistemas de su galaxia. */
    private void colonizar(Sys s, float years) {
        colAcum += years;
        if (colAcum < 5f) return;
        float dt = colAcum; colAcum = 0f;
        for (Body o : new ArrayList<>(s.cuerpos)) {
            if (o.star || o.life == null) continue;
            int era = o.life.civEra();
            if (era < 8) continue;
            if (rnd.nextFloat() >= 1f - (float) Math.exp(-dt * (era - 7) / 400f)) continue;
            Life.Sp esp = o.life.civEspecie();
            if (esp == null) continue;
            Sys[] ds = new Sys[1];
            Body dest = destinoColonia(s, o, esp, era >= 9 && rnd.nextFloat() < 0.5f, ds);
            if (dest == null) continue;
            asegurarTerreno(dest);
            Life lv = dest.life != null ? dest.life : new Life(dest.seed, false, rnd);
            if (lv.fundarColonia(esp, o.life.civNombre(), o.life.civEstab(), entorno(ds[0], dest), new java.util.Random(rnd.nextLong()))) {
                dest.life = lv;
                o.life.civNota("Funda una colonia en " + dest.name);
            }
        }
    }

    private Body destinoColonia(Sys s, Body origen, Life.Sp esp, boolean otroSistema, Sys[] outSys) {
        ArrayList<Body> cand = new ArrayList<>(); ArrayList<Sys> cs = new ArrayList<>();
        ArrayList<Sys> pool = new ArrayList<>();
        if (otroSistema) {
            for (Sys t : sistemas) if (t != s && t.gal == s.gal && !t.cuerpos.isEmpty()) pool.add(t);
        } else pool.add(s);
        for (Sys t : pool) for (Body b : t.cuerpos) {
            if (b == origen || b.star || b.dead || b.name.isEmpty() || b.gasFrac() >= 0.25f) continue;
            if (b.life != null && b.life.civEra() >= 0) continue;
            Life.Env e = entorno(t, b);
            if (Math.abs(e.T - esp.tOpt) < 1.6f * esp.tTol) { cand.add(b); cs.add(t); }
        }
        if (cand.isEmpty()) return null;
        int k = rnd.nextInt(cand.size());
        outSys[0] = cs.get(k);
        return cand.get(k);
    }

    // -------------------------------------------------------- física (activo)
    private void ensure(int k) {
        if (X.length >= k) return;
        int c = k + 64;
        X = new float[c]; Y = new float[c]; Z = new float[c];
        VX = new float[c]; VY = new float[c]; VZ = new float[c];
        AX = new float[c]; AY = new float[c]; AZ = new float[c];
        M = new float[c]; GS = new float[c]; R = new float[c];
        dead = new boolean[c]; B = new Body[c];
        PX = new float[Hilos.PAR][c]; PY = new float[Hilos.PAR][c]; PZ = new float[Hilos.PAR][c];
    }

    static final float M_PRUEBA = 0.05f * ME;
    private final WisdomHolman whp = new WisdomHolman(M_PRUEBA);

    private boolean usarWH() {
        if (n < 2 || !B[0].star || (n > 1 && B[1].star) || !(M[0] > 0f)) return false;
        for (int i = 1; i < n; i++) {
            if (B[i].star) return false;
            if (M[i] >= M_PRUEBA && M[i] > 0.05f * M[0]) return false;
        }
        return true;
    }

    private void pasoLF(float dt, int sub) {
        acc();
        float h = dt / sub, hh = h * 0.5f;
        for (int q = 0; q < sub; q++) {
            for (int i = 0; i < n; i++) {
                VX[i] += AX[i] * hh; VY[i] += AY[i] * hh; VZ[i] += AZ[i] * hh;
                X[i] += VX[i] * h; Y[i] += VY[i] * h; Z[i] += VZ[i] * h;
            }
            acc();
            for (int i = 0; i < n; i++) {
                VX[i] += AX[i] * hh; VY[i] += AY[i] * hh; VZ[i] += AZ[i] * hh;
            }
        }
    }

    private final ArrayList<Body> capt = new ArrayList<>();   // capturas ocurridas durante el paso

    private void simular(Sys s, float years) {
        ArrayList<Body> L = new ArrayList<>(s.cuerpos.size());
        ArrayList<Body> lunas = new ArrayList<>();
        for (Body b0 : s.cuerpos) { if (b0.host >= 0) lunas.add(b0); else L.add(b0); }
        n = L.size();
        ensure(n);
        for (int i = 0; i < n; i++) {
            Body b = L.get(i);
            B[i] = b; b.dead = false; dead[i] = false;
            X[i] = b.x; Y[i] = b.y; Z[i] = b.z; VX[i] = b.vx; VY[i] = b.vy; VZ[i] = b.vz;
            M[i] = b.m; GS[i] = b.gas;
            R[i] = b.star ? Sys.rcolEstrella(b.m) : rc(b.m);
        }
        if (s != ultimoSis) { ultimoSis = s; evento++; }
        { float[] cmE = s.cm(); cEx = cmE[0]; cEy = cmE[1]; cEz = cmE[2]; mEst = Math.max(0.05f, s.masaEstelar()); }
        for (int i = 0; i < n; i++) if (!B[i].star) R[i] = rAcrecion(M[i], X[i], Y[i], Z[i]);
        retirarInvalidos();
        float lim = limiteDt();
        int steps = Math.max(1, (int) Math.ceil(years / lim));
        float dt = years / steps, hdt = dt * 0.5f;
        boolean wh = usarWH();
        if (wh) whp.cargar(n, X, Y, Z, VX, VY, VZ, M); else acc();
        for (int k = 0; k < steps; k++) {
            if (wh) {
                if (whp.cercano) {
                    whp.cerrar();
                    whp.descargar(X, Y, Z, VX, VY, VZ);
                    pasoLF(dt, 4);
                    whp.cargar(n, X, Y, Z, VX, VY, VZ, M);
                } else whp.paso(dt);
                whp.descargar(X, Y, Z, VX, VY, VZ);
            } else {
                for (int i = 0; i < n; i++) {
                    VX[i] += AX[i] * hdt; VY[i] += AY[i] * hdt; VZ[i] += AZ[i] * hdt;
                    X[i] += VX[i] * dt; Y[i] += VY[i] * dt; Z[i] += VZ[i] * dt;
                }
            }
            boolean cambio = colisiones();
            float mt = 0, cx = 0, cy = 0, cz = 0;
            for (int i = 0; i < n && B[i].star; i++) { mt += M[i]; cx += X[i] * M[i]; cy += Y[i] * M[i]; cz += Z[i] * M[i]; }
            if (mt > 0) {
                cx /= mt; cy /= mt; cz /= mt;
                for (int i = 0; i < n; i++) {
                    if (B[i].star || dead[i]) continue;
                    float dx = X[i] - cx, dy = Y[i] - cy, dz = Z[i] - cz;
                    if (!(dx * dx + dy * dy + dz * dz <= 62500f)) { dead[i] = true; B[i].dead = true; cambio = true; }
                }
            }
            if (cambio) {
                evento++; compactar();
                wh = usarWH();
                if (wh) whp.cargar(n, X, Y, Z, VX, VY, VZ, M);
            }
            if (!wh) {
                acc();
                for (int i = 0; i < n; i++) {
                    VX[i] += AX[i] * hdt; VY[i] += AY[i] * hdt; VZ[i] += AZ[i] * hdt;
                }
            }
            if (++pasosFoto >= Guardian.CADA_PASOS) {
                pasosFoto = 0;
                int ne = 0;
                while (ne < n && B[ne].star) ne++;
                guardian.ofrecer(n, ne, B, X, Y, Z, VX, VY, VZ, M, evento);
            }
        }
        if (wh) { whp.cerrar(); whp.descargar(X, Y, Z, VX, VY, VZ); }
        if (s.polvo != null) acrecionPolvo(s, years);
        ArrayList<Body> nl = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            Body b = B[i];
            b.x = X[i]; b.y = Y[i]; b.z = Z[i]; b.vx = VX[i]; b.vy = VY[i]; b.vz = VZ[i];
            b.m = M[i]; b.gas = Math.min(GS[i], M[i]);
            nl.add(b);
        }
        lunas.addAll(capt); capt.clear();
        actualizarLunas(nl, lunas, years);
        s.cuerpos = nl;
        for (Body b : nl) if (!b.star && b.host < 0 && b.name.isEmpty() && b.me() >= 0.4f && domina(s, nl, b)) nombrar(s, b);
    }

    /**
     * Crecimiento por barrido de polvo y gas del disco. Cada cuerpo recoge el polvo de su zona de alimentación (±5 radios de
     * Hill) a un ritmo de una pasada cada N_ORB órbitas; la zona crece con ∛m, así que el crecimiento se acelera y se frena
     * solo cuando el anillo se agota (masa de aislamiento: ~0,07 M⊕ a 1 UA, varias M⊕ pasada la línea de hielo). Con 5 M⊕ de
     * núcleo empieza a atrapar el gas, cada vez más rápido. El gas del disco se disipa con TAU_GAS.
     */
    private void acrecionPolvo(Sys s, float years) {
        float[] p = s.polvo;
        if (p.length != 2 + 2 * NB || !(years > 0f)) return;
        float r0 = p[0], r1 = p[1];
        float dec = (float) Math.exp(-years / TAU_GAS);
        for (int k = 0; k < NB; k++) p[2 + NB + k] *= dec;
        for (int i = 0; i < n; i++) {
            if (dead[i] || B[i].star) continue;
            float dx = X[i] - cEx, dy = Y[i] - cEy, dz = Z[i] - cEz;
            float a = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (a < 0.5f * r0 || a > 1.5f * r1) continue;
            float m = M[i];
            float rH = a * (float) Math.cbrt(m / (3f * mEst));
            float tau = N_ORB * 6.2831855f * (float) Math.sqrt(a * a * a / (G * mEst));
            float dm = toma(p, 2, a, 5f * rH, 1f - (float) Math.exp(-years / tau));
            M[i] += dm;
            float nucleo = M[i] - GS[i];
            if (nucleo >= M_NUCLEO) {
                float tauG = 0.4f * tau * (M_NUCLEO / nucleo);
                float dg = toma(p, 2 + NB, a, 12f * rH, 1f - (float) Math.exp(-years / tauG));
                M[i] += dg; GS[i] += dg;
            }
        }
    }

    /** Saca una fracción f del polvo (o gas) que cae entre a-semi y a+semi; devuelve la masa recogida. */
    private static float toma(float[] p, int off, float a, float semi, float f) {
        float r0 = p[0], r1 = p[1];
        float l0 = (float) Math.log(r0), dl = ((float) Math.log(r1) - l0) / NB;
        float lo = (float) Math.log(Math.max(a - semi, r0)), hi = (float) Math.log(Math.min(a + semi, r1));
        if (!(hi > lo)) return 0f;
        int k0 = clampI((int) ((lo - l0) / dl), 0, NB - 1), k1 = clampI((int) ((hi - l0) / dl), 0, NB - 1);
        float got = 0f;
        for (int k = k0; k <= k1; k++) {
            float bl = l0 + k * dl;
            float ov = Math.min(hi, bl + dl) - Math.max(lo, bl);
            if (ov <= 0f) continue;
            float t = p[off + k] * (ov / dl) * f;
            p[off + k] -= t; got += t;
        }
        return got;
    }
    private static int clampI(int v, int a, int b) { return v < a ? a : v > b ? b : v; }

    /**
     * Criterio de planeta (a la manera de la UAI, "despejar la vecindad"): el cuerpo pesa al menos 5 veces lo que el resto
     * de los cuerpos que comparten su zona de alimentación (±8 radios de Hill alrededor de su órbita). Un escombro grande
     * rodeado de otros de su tamaño aún es un embrión, no un planeta.
     */
    private boolean domina(Sys s, ArrayList<Body> nl, Body b) {
        float[] cm = s.cm();
        float mt = Math.max(0.05f, s.masaEstelar());
        float a = (float) Math.sqrt(sq(b.x - cm[0]) + sq(b.y - cm[1]) + sq(b.z - cm[2]));
        float zona = 8f * a * (float) Math.cbrt(b.m / (3f * mt));
        float otros = 0f;
        for (Body o : nl) {
            if (o == b || o.star || o.host >= 0) continue;
            float ao = (float) Math.sqrt(sq(o.x - cm[0]) + sq(o.y - cm[1]) + sq(o.z - cm[2]));
            if (Math.abs(ao - a) < zona) otros += o.m;
        }
        return b.m >= 5f * otros;
    }
    private static float sq(float v) { return v * v; }

    /** El guardián pidió retirar estos cuerpos (estado imposible): se quitan antes de calcular nada con ellos. */
    private void retirarInvalidos() {
        Integer id;
        boolean hubo = false;
        while ((id = guardian.invalidos.poll()) != null) {
            for (int i = 0; i < n; i++) {
                if (B[i].id == id && !B[i].star) { dead[i] = true; B[i].dead = true; hubo = true; break; }
            }
        }
        if (hubo) { evento++; compactar(); }
    }

    /**
     * Paso máximo de integración: ETA_DT × tiempo dinámico del pericentro más cerrado entre los cuerpos (así también
     * se resuelven las órbitas excéntricas), por el factor que pide el guardián. Entre DT_MIN y DT_MAX.
     */
    private float limiteDt() {
        int ns = 0;
        float ms = 0f, cx = 0f, cy = 0f, cz = 0f, cvx = 0f, cvy = 0f, cvz = 0f;
        while (ns < n && B[ns].star) {
            float m = M[ns];
            ms += m;
            cx += X[ns] * m; cy += Y[ns] * m; cz += Z[ns] * m;
            cvx += VX[ns] * m; cvy += VY[ns] * m; cvz += VZ[ns] * m;
            ns++;
        }
        if (ns == 0 || !(ms > 0f)) return DT_MAX;
        cx /= ms; cy /= ms; cz /= ms; cvx /= ms; cvy /= ms; cvz /= ms;
        float rEst = Sys.rcolEstrella(M[0]);      // lo que pase más cerca será absorbido: no hace falta resolverlo
        float tauMin = Float.MAX_VALUE;
        if (ns >= 2) {
            tauMin = tauKepler(X[1] - X[0], Y[1] - Y[0], Z[1] - Z[0], VX[1] - VX[0], VY[1] - VY[0], VZ[1] - VZ[0],
                    G * (M[0] + M[1]), rEst);
        }
        // El escombro menor es casi partícula de prueba y casi siempre acaba absorbido: se resuelve con un paso más holgado y
        // se ignoran los 2 más extremos (un solo fragmento en caída casi radial dejaba todo el sistema a paso mínimo).
        float e1 = Float.MAX_VALUE, e2 = Float.MAX_VALUE, e3 = Float.MAX_VALUE;
        for (int i = ns; i < n; i++) {
            float t = tauKepler(X[i] - cx, Y[i] - cy, Z[i] - cz, VX[i] - cvx, VY[i] - cvy, VZ[i] - cvz, G * ms, rEst);
            if (M[i] >= M_GRANDE) { if (t < tauMin) tauMin = t; }
            else if (t < e3) {
                if (t < e1) { e3 = e2; e2 = e1; e1 = t; }
                else if (t < e2) { e3 = e2; e2 = t; }
                else e3 = t;
            }
        }
        float dt = ETA_DT * tauMin;
        if (ETA_ESC * e3 < dt) dt = ETA_ESC * e3;
        if (!(dt < DT_MAX)) dt = DT_MAX;          // también atrapa NaN
        if (dt < DT_MIN) dt = DT_MIN;
        return Math.max(dt * guardian.factor(), DT_MIN * Guardian.FACTOR_MIN);
    }

    /** Tiempo dinámico sqrt(q³/μ) del pericentro q de la órbita relativa (o de la distancia actual si no está ligada). */
    private static float tauKepler(float rx, float ry, float rz, float vx, float vy, float vz, float mu, float rMin) {
        double r = Math.sqrt((double) rx * rx + (double) ry * ry + (double) rz * rz + EPS);
        double v2 = (double) vx * vx + (double) vy * vy + (double) vz * vz;
        double hx = (double) ry * vz - (double) rz * vy, hy = (double) rz * vx - (double) rx * vz, hz = (double) rx * vy - (double) ry * vx;
        double h2 = hx * hx + hy * hy + hz * hz;
        double eps = 0.5 * v2 - mu / r;
        double q = r;
        if (eps < 0.0) {
            double a = -mu / (2.0 * eps);
            double e2 = 1.0 + 2.0 * eps * h2 / ((double) mu * mu);
            double e = e2 > 0.0 ? Math.sqrt(e2) : 0.0;
            q = a * (1.0 - e);
        }
        if (q > r) q = r;
        if (!(q > rMin)) q = rMin;                // también atrapa NaN
        return (float) Math.sqrt(q * q * q / mu);
    }

    private void compactar() {
        int w = 0;
        for (int i = 0; i < n; i++) {
            if (dead[i]) continue;
            if (w != i) {
                X[w] = X[i]; Y[w] = Y[i]; Z[w] = Z[i]; VX[w] = VX[i]; VY[w] = VY[i]; VZ[w] = VZ[i];
                M[w] = M[i]; GS[w] = GS[i]; R[w] = R[i]; B[w] = B[i];
            }
            dead[w] = false; w++;
        }
        n = w;
    }

    /** Aceleraciones gravitatorias (todos los vivos; el arreglo está compactado). Reparte las filas entre hilos. */
    /** Las lunas giran sobre rieles: posición y velocidad salen de su anfitrión y de su órbita kepleriana. */
    private void actualizarLunas(ArrayList<Body> nl, ArrayList<Body> lunas, float years) {
        if (lunas.isEmpty()) return;
        java.util.HashMap<Integer, Body> mp = new java.util.HashMap<>();
        for (Body b : nl) mp.put(b.id, b);
        ArrayList<Body> pend = new ArrayList<>(lunas);
        // se resuelven por niveles: primero las lunas de planetas, luego las lunas de esas lunas, etc.
        for (int pasada = 0; pasada < 8 && !pend.isEmpty(); pasada++) {
            ArrayList<Body> sig = new ArrayList<>();
            for (Body m : pend) {
                Body h = mp.get(m.host);
                if (h == null) {
                    boolean espera = false;
                    for (Body q : pend) if (q.id == m.host) { espera = true; break; }
                    if (espera) { sig.add(m); continue; }
                    m.host = -1; nl.add(m); mp.put(m.id, m); continue;       // anfitrión perdido: se libera con su última velocidad
                }
                if (h.star || m.lunaA <= 0f) { m.host = -1; nl.add(m); mp.put(m.id, m); continue; }
                float w = (float) Math.sqrt(G * (h.m + m.m) / (m.lunaA * m.lunaA * m.lunaA));
                m.lunaFase = (float) ((m.lunaFase + (double) w * years) % (2.0 * Math.PI));
                float c = (float) Math.cos(m.lunaFase), sn = (float) Math.sin(m.lunaFase);
                float ci = (float) Math.cos(m.lunaIncl), si = (float) Math.sin(m.lunaIncl);
                m.x = h.x + m.lunaA * c; m.z = h.z + m.lunaA * sn * ci; m.y = h.y + m.lunaA * sn * si;   // el plano orbital es el eclíptico (x-z), inclinado
                float v = m.lunaA * w;
                m.vx = h.vx - v * sn; m.vz = h.vz + v * c * ci; m.vy = h.vy + v * c * si;
                nl.add(m); mp.put(m.id, m);
            }
            pend = sig;
        }
        for (Body m : pend) { m.host = -1; nl.add(m); }                          // ciclos o cadenas rotas
    }

    /** Radio de Hill (UA) de un cuerpo: respecto a las estrellas si es planeta, respecto a su anfitrión si es luna. */
    public float hillDe(Sys s, Body h) {
        if (h.host < 0) {
            float[] cm = s.cm();
            float dx = h.x - cm[0], dy = h.y - cm[1], dz = h.z - cm[2];
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            return d * (float) Math.cbrt(h.m / (3f * Math.max(1e-6f, s.masaEstelar())));
        }
        Body p = cuerpo(s, h.host);
        if (p == null || p.m <= 0f) return 0f;
        return h.lunaA * (float) Math.cbrt(h.m / (3f * p.m));
    }

    /** Un planeta captura a un cuerpo menor como luna. Devuelve false si no es posible. */
    public boolean capturar(Sys s, Body host, Body obj) {
        if (s == null || host == null || obj == null || host == obj || host.star || obj.star) return false;
        if (obj.host >= 0) return false;                                   // ya es luna de otro cuerpo
        if (obj.m > 0.5f * host.m) return false;                           // solo cuerpos claramente menores
        int prof = 0;
        for (Body c = host; c != null && c.host >= 0; c = cuerpo(s, c.host)) {
            if (c.host == obj.id) return false;                            // un cuerpo no puede ser luna de su propia luna
            if (++prof >= 3) return false;                                 // planeta > luna > luna > luna
        }
        int k = 0;
        for (Body b : s.cuerpos) if (b.host == host.id) k++;
        if (k >= 4) return false;
        float hill = hillDe(s, host);
        if (hill <= 0f) return false;
        obj.host = host.id;
        obj.lunaA = Math.max(1.0e-5f, (0.18f + 0.09f * k) * hill);
        obj.lunaFase = rnd.nextFloat() * 6.2832f;
        obj.lunaIncl = (rnd.nextFloat() - 0.5f) * 0.35f;
        evento++;
        return true;
    }

    /**
     * Crea un cuerpo a mano. hostId < 0: orbita el baricentro estelar a 'dist' UA (circular, con inclinación incl en rad).
     * hostId >= 0: es luna de ese cuerpo (que puede ser a su vez una luna) y 'dist' es la fracción de su esfera de Hill (0,03-0,5).
     */
    public Body crearCuerpo(Sys s, float masaTierras, float gasFrac, float dist, float incl, String nombre, int hostId) {
        if (s == null || s.cuerpos.isEmpty()) return null;
        Body h = hostId >= 0 ? cuerpo(s, hostId) : null;
        if (hostId >= 0 && (h == null || h.star)) return null;
        int prof = 0;
        for (Body c = h; c != null && c.host >= 0; c = cuerpo(s, c.host)) if (++prof >= 3) return null;   // máximo 3 niveles
        Body b = new Body();
        b.id = nextBodyId++;
        b.m = Math.max(1.0e-9f, masaTierras * ME);
        if (h != null) b.m = Math.min(b.m, 0.5f * h.m);
        b.gas = clamp(gasFrac, 0f, 0.98f) * b.m;
        float fase = rnd.nextFloat() * 6.2832f;
        float ci = (float) Math.cos(incl), si = (float) Math.sin(incl);
        float c = (float) Math.cos(fase), sn = (float) Math.sin(fase);
        if (h == null) {
            float[] cm = s.cm();
            float a = clamp(dist, 0.02f, 150f);
            float v = (float) Math.sqrt(G * Math.max(1.0e-3f, s.masaEstelar()) / a);
            b.x = cm[0] + a * c; b.z = cm[2] + a * sn * ci; b.y = cm[1] + a * sn * si;
            b.vx = cm[3] - v * sn; b.vz = cm[4] + v * c * ci; b.vy = v * c * si;
        } else {
            float hill = hillDe(s, h);
            if (hill <= 0f) return null;
            b.host = h.id;
            b.lunaA = Math.max(1.0e-5f, clamp(dist, 0.03f, 0.5f) * hill);
            b.lunaFase = fase; b.lunaIncl = incl;
            b.x = h.x; b.y = h.y; b.z = h.z; b.vx = h.vx; b.vy = h.vy; b.vz = h.vz;   // actualizarLunas la coloca en el siguiente paso
        }
        nombrar(s, b);
        if (nombre != null && !nombre.trim().isEmpty()) b.name = nombre.trim();
        s.cuerpos.add(b);
        evento++;
        return b;
    }

    private void acc() {
        final int nn = n;
        if (nn < PAR_MIN) { accSerial(); return; }
        final int T = Hilos.PAR;
        Hilos.paralelo(T, t -> {
            float[] ax = PX[t], ay = PY[t], az = PZ[t];
            java.util.Arrays.fill(ax, 0, nn, 0f); java.util.Arrays.fill(ay, 0, nn, 0f); java.util.Arrays.fill(az, 0, nn, 0f);
            for (int i = t; i < nn; i += T) {
                float xi = X[i], yi = Y[i], zi = Z[i], mi = M[i];
                float sx = 0, sy = 0, sz = 0;
                for (int j = i + 1; j < nn; j++) {
                    float dx = X[j] - xi, dy = Y[j] - yi, dz = Z[j] - zi;
                    float r2 = dx * dx + dy * dy + dz * dz + EPS;
                    float inv = G / (r2 * (float) Math.sqrt(r2));
                    float fj = inv * M[j], fi = inv * mi;
                    sx += dx * fj; sy += dy * fj; sz += dz * fj;
                    ax[j] -= dx * fi; ay[j] -= dy * fi; az[j] -= dz * fi;
                }
                ax[i] += sx; ay[i] += sy; az[i] += sz;
            }
        });
        for (int i = 0; i < nn; i++) {
            float sx = 0, sy = 0, sz = 0;
            for (int t = 0; t < T; t++) { sx += PX[t][i]; sy += PY[t][i]; sz += PZ[t][i]; }
            AX[i] = sx; AY[i] = sy; AZ[i] = sz;
        }
    }

    private void accSerial() {
        for (int i = 0; i < n; i++) { AX[i] = 0; AY[i] = 0; AZ[i] = 0; }
        for (int i = 0; i < n; i++) {
            float xi = X[i], yi = Y[i], zi = Z[i], mi = M[i];
            float ax = 0, ay = 0, az = 0;
            for (int j = i + 1; j < n; j++) {
                float dx = X[j] - xi, dy = Y[j] - yi, dz = Z[j] - zi;
                float r2 = dx * dx + dy * dy + dz * dz + EPS;
                float inv = G / (r2 * (float) Math.sqrt(r2));
                float fj = inv * M[j], fi = inv * mi;
                ax += dx * fj; ay += dy * fj; az += dz * fj;
                AX[j] -= dx * fi; AY[j] -= dy * fi; AZ[j] -= dz * fi;
            }
            AX[i] += ax; AY[i] += ay; AZ[i] += az;
        }
    }

    /** Colisiones: los hilos buscan pares que se solapan; las fusiones se aplican después, en orden. */
    private boolean colisiones() {
        final int nn = n;
        if (nn < PAR_MIN) return colisionesSerial();
        final int T = Hilos.PAR;
        Hilos.paralelo(T, t -> {
            int[] c = cand[t]; int k = 0;
            for (int i = t; i < nn; i += T) {
                float xi = X[i], yi = Y[i], zi = Z[i], ri = R[i];
                for (int j = i + 1; j < nn; j++) {
                    float dx = X[j] - xi, dy = Y[j] - yi, dz = Z[j] - zi;
                    float rr = ri + R[j];
                    if (dx * dx + dy * dy + dz * dz < rr * rr) {
                        if (k + 2 > c.length) c = cand[t] = java.util.Arrays.copyOf(c, c.length * 2);
                        c[k++] = i; c[k++] = j;
                    }
                }
            }
            nCand[t] = k;
        });
        boolean cambio = false;
        for (int t = 0; t < T; t++) {
            int[] c = cand[t];
            for (int k = 0; k < nCand[t]; k += 2) {
                int i = c[k], j = c[k + 1];
                if (dead[i] || dead[j]) continue;
                float dx = X[j] - X[i], dy = Y[j] - Y[i], dz = Z[j] - Z[i], rr = R[i] + R[j];
                if (dx * dx + dy * dy + dz * dz < rr * rr) { fusion(i, j); cambio = true; }
            }
        }
        return cambio;
    }

    private boolean colisionesSerial() {
        boolean cambio = false;
        for (int i = 0; i < n; i++) {
            if (dead[i]) continue;
            float xi = X[i], yi = Y[i], zi = Z[i], ri = R[i];
            for (int j = i + 1; j < n; j++) {
                if (dead[j]) continue;
                float dx = X[j] - xi, dy = Y[j] - yi, dz = Z[j] - zi;
                float rr = ri + R[j];
                if (dx * dx + dy * dy + dz * dz < rr * rr) {
                    fusion(i, j);
                    cambio = true;
                    if (dead[i]) break;
                    xi = X[i]; yi = Y[i]; zi = Z[i]; ri = R[i];
                }
            }
        }
        return cambio;
    }

    /** Encuentro lento: el cuerpo o queda en órbita lunar de s (si s no tiene ya demasiadas lunas). */
    private boolean capturaAuto(int s, int o) {
        Body bs = B[s], bo = B[o];
        if (bs.name.isEmpty()) return false;
        for (int q = 0; q < n; q++) if (B[q].host == bo.id) return false;
        float dx = X[s] - X[0], dy = Y[s] - Y[0], dz = Z[s] - Z[0];
        float mt = 0f; for (int q = 0; q < n && B[q].star; q++) mt += M[q];
        if (mt <= 0f) return false;
        float hill = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * (float) Math.cbrt(M[s] / (3f * mt));
        bo.host = bs.id;
        bo.lunaA = Math.max(1.0e-3f, 0.25f * hill);
        bo.lunaFase = rnd.nextFloat() * 6.2832f;
        bo.lunaIncl = (rnd.nextFloat() - 0.5f) * 0.35f;
        bo.m = M[o]; bo.gas = Math.min(GS[o], M[o]);
        bo.x = X[o]; bo.y = Y[o]; bo.z = Z[o]; bo.vx = VX[o]; bo.vy = VY[o]; bo.vz = VZ[o];
        capt.add(bo);
        dead[o] = true; M[o] = 0; GS[o] = 0;     // sale del cálculo gravitatorio; bo.dead sigue en false
        return true;
    }

    private void fusion(int i, int j) {
        int s, o;
        if (B[i].star && !B[j].star) { s = i; o = j; }
        else if (B[j].star && !B[i].star) { s = j; o = i; }
        else if (M[i] >= M[j]) { s = i; o = j; }
        else { s = j; o = i; }
        Body bs = B[s], bo = B[o];
        if (!bs.star && !bo.star && bs.host < 0 && bo.host < 0 && M[o] < 0.25f * M[s]) {
            float rvx = VX[s] - VX[o], rvy = VY[s] - VY[o], rvz = VZ[s] - VZ[o];
            float vesc2 = 2f * G * M[s] / Math.max(R[s], 1e-4f);
            if (rvx * rvx + rvy * rvy + rvz * rvz < 1.44f * vesc2 && capturaAuto(s, o)) return;   // encuentro lento: queda como luna
        }
        float mt = M[s] + M[o];
        if (!bs.star) {
            if (bs.name.isEmpty() && !bo.name.isEmpty()) {
                // el cuerpo mayor hereda la identidad del planeta absorbido
                bs.name = bo.name; bs.water = bo.water; bs.atm = bo.atm; bs.seed = bo.seed;
                bs.craters = bo.craters; bs.hgt = bo.hgt; bs.hs = bo.hs; bs.crat = bo.crat; bs.life = bo.life;
            } else if (!bs.name.isEmpty() && !bo.name.isEmpty()) {
                bs.water = (bs.water * M[s] + bo.water * M[o]) / mt;
                bs.life = null;                                   // choque planetario: esteriliza
            } else if (!bs.name.isEmpty() && bs.life != null) {
                float frac = M[o] / M[s];
                if (frac > 0.002f) bs.life.golpe(frac, rnd);       // escombro grande sobre un mundo vivo
            }
        }
        X[s] = (X[s] * M[s] + X[o] * M[o]) / mt;
        Y[s] = (Y[s] * M[s] + Y[o] * M[o]) / mt;
        Z[s] = (Z[s] * M[s] + Z[o] * M[o]) / mt;
        VX[s] = (VX[s] * M[s] + VX[o] * M[o]) / mt;
        VY[s] = (VY[s] * M[s] + VY[o] * M[o]) / mt;
        VZ[s] = (VZ[s] * M[s] + VZ[o] * M[o]) / mt;
        GS[s] += GS[o]; M[s] = mt;
        R[s] = bs.star ? Sys.rcolEstrella(mt) : rAcrecion(mt, X[s], Y[s], Z[s]);
        dead[o] = true; bo.dead = true; M[o] = 0; GS[o] = 0;
    }

    /**
     * Un cuerpo de ≥0,4 M⊕ pasa a ser planeta. Sus volátiles dependen de dónde se formó, no de un dado: más allá de la
     * línea de hielo se acretaron hielos (mundos acuáticos); dentro, roca seca que recibe el agua por impactos tardíos
     * (azarosos). La atmósfera sale de la desgasificación, que crece con la masa.
     */
    private void nombrar(Sys s, Body b) {
        int k = s.contador++;
        b.name = s.nombre + " " + (k < 25 ? String.valueOf((char) ('b' + k)) : "p" + k);
        b.seed = 1f + rnd.nextFloat() * 1000f;
        if (b.gasFrac() < 0.25f) {
            float[] cm = s.cm();
            float dx = b.x - cm[0], dy = b.y - cm[1], dz = b.z - cm[2];
            float a = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float frost = 2.7f * (float) Math.sqrt(Math.max(s.lum(), 0.01f));
            float hielo = sstep((a - 0.6f * frost) / frost);              // 0 = roca seca, 1 = rica en hielo
            float tardio = rnd.nextFloat() * rnd.nextFloat();             // agua entregada por cometas y asteroides
            b.water = clamp(0.03f + 0.55f * tardio + 0.40f * hielo * (0.5f + 0.5f * rnd.nextFloat()), 0f, 0.95f);
            float desg = (float) Math.pow(Math.max(b.me(), 0.05f), 0.5);   // desgasificación ∝ √masa
            float azar = (float) Math.exp(0.5 * rnd.nextGaussian());
            b.atm = clamp((0.2f + 0.6f * hielo) * desg * azar, 0.02f, 3.0f);
        }
    }

    // (la propagación de sistemas inactivos es ahora perezosa: ver ponerAlDia)


    // ------------------------------------------------------------------ tiempo perezoso, evolución estelar y galaxias
    public ArrayList<String> resumen = new ArrayList<>();
    public double resumenAnios;
    public int resumenSis = -1, resumenSeq;
    /** Solo las galaxias "abiertas": las cercanas a la cámara, las visitadas y las colocadas a mano. El resto vive en el Cosmos como datos mínimos. */
    public final ArrayList<Galaxia> galaxias = new ArrayList<>();
    public static final long SEMILLA_DEF = 0xADE05L;
    public Cosmos cosmos = new Cosmos(SEMILLA_DEF);
    public boolean cosmosFijado;                 // la semilla ya se eligió (o vino de una partida guardada)
    private double tGal = -1;
    private int nextGalId = 1;

    static String fmtAnios(double a) {
        if (a < 1000) return String.format(java.util.Locale.US, "%.0f años", a);
        if (a < 1.0e6) return String.format(java.util.Locale.US, "%.1f mil años", a / 1.0e3);
        if (a < 1.0e9) return String.format(java.util.Locale.US, "%.2f millones de años", a / 1.0e6);
        return String.format(java.util.Locale.US, "%.2f mil millones de años", a / 1.0e9);
    }

    static String fmtNum(double n) {
        if (n < 1000) return String.format(java.util.Locale.US, "%.0f", n);
        if (n < 1.0e6) return String.format(java.util.Locale.US, "%.1f mil", n / 1.0e3);
        return String.format(java.util.Locale.US, "%.1f millones", n / 1.0e6);
    }

    /** Cambia el sistema activo. Al entrar en uno se le pone al día todo el tiempo que estuvo sin mirar. */
    public void activarSistema(Sys nuevo) {
        if (activo != null) { activo.tSync = t; activo.tVida = t; activo.tVisita = t; }
        activo = nuevo;
        if (nuevo == null) { sincronizarTodos(); return; }
        boolean virgen = !nuevo.tocado;
        nuevo.tocado = true;
        if (virgen && nuevo.gal >= 0) {            // sistema de galaxia que nació sin planetas ni disco (partidas anteriores): se le da un disco
            Random rr = new Random(nuevo.id * 0x9E3779B97F4A7C15L ^ 0x5DEECE66DL);
            agregarDisco(nuevo, 10 + rr.nextInt(50), rr.nextInt(6), 30f + 40f * rr.nextFloat(), rr.nextLong());
        }
        acumularVida(nuevo);                      // todo el tiempo desde que saliste pasa a ser vida pendiente de simular
        deudaIni = deudaDe(nuevo);
        Galaxia gv = galaxia(nuevo.gal);
        if (gv != null) gv.tocada = true;
        ArrayList<String> res = new ArrayList<>();
        // lo que pasó desde que SALISTE (la sincronización perezosa de fondo va refrescando tSync, no sirve para esto)
        double dt = nuevo.tVisita >= 0 ? Math.max(0, t - nuevo.tVisita) : (nuevo.tSync < 0 ? 0 : Math.max(0, t - nuevo.tSync));
        dtMsg = dt;
        ponerAlDia(nuevo, res, true);
        dtMsg = -1;
        if (dt > 0.5) res.add(0, "Han pasado " + fmtAnios(dt) + " desde tu última visita.");
        resumen = res; resumenAnios = dt; resumenSis = nuevo.id; resumenSeq++;
    }

    /** En el visor del universo: pone al día lo barato (estrellas, órbitas) de todos los sistemas y hace girar las galaxias. */
    private int sincIdx = 0;

    public boolean sincronizarTodos() {
        boolean cambio = false;
        int n = sistemas.size();
        int lote = Math.min(n, Math.max(48, n / 6));
        for (int k = 0; k < lote; k++) {
            if (sincIdx >= n) sincIdx = 0;
            Sys s = sistemas.get(sincIdx++);
            if (s != activo && (s.tSync < 0 || t - s.tSync >= 2.0)) cambio |= ponerAlDia(s, null, false);
        }
        cambio |= rotarGalaxias();
        return cambio;
    }

    private boolean discoVivo(Sys s) {
        if (s.polvo == null) return false;
        float tot = 0f;
        for (int q = 2; q < s.polvo.length; q++) tot += s.polvo[q];
        return tot > 1.0e-6f;
    }

    private int nombrados(Sys s) {
        int n = 0;
        for (Body b : s.cuerpos) if (!b.star && !b.name.isEmpty()) n++;
        return n;
    }

    /**
     * Cálculo aproximado de lo que pasó en un sistema mientras no se miraba: vueltas de cada planeta, evolución y muerte de
     * sus estrellas, planetas formados a partir de un disco joven y avance de la vida. No es exacto, pero es coherente.
     */
    public boolean ponerAlDia(Sys s, ArrayList<String> res, boolean conSim) {
        if (s.tSync < 0) { s.tSync = t; return false; }
        double dt = t - s.tSync;
        if (dt <= 0) return false;
        boolean disco = discoVivo(s);
        if (disco && !conSim) return false;                  // un disco joven se resuelve de verdad al entrar
        s.tSync = t;
        int antes = nombrados(s);
        double resto = dt;
        if (conSim && disco) {
            long t0 = System.nanoTime();
            while (resto > 1.0e-6 && System.nanoTime() - t0 < 180_000_000L) {
                float ch = (float) Math.min(resto, 0.5);
                simular(s, ch);
                resto -= ch;
            }
        }
        propagarAnalitico(s, resto, res);
        evolucionarEstrellas(s, dt, res);
        if (conSim) vidaAlDia(s, dt, res);
        ambiente(s, (float) Math.min(dt, 1.0e7));
        if (vidaAutonoma) brotesPend.add(new Object[]{s, dt});
        if (!s.cuerpos.isEmpty() && s.cuerpos.get(0).star) s.temp = s.cuerpos.get(0).temp;
        int despues = nombrados(s);
        if (res != null && despues > antes) res.add("Se formaron " + (despues - antes) + (despues - antes == 1 ? " planeta nuevo." : " planetas nuevos."));
        evento++;
        return true;
    }

    private double dtMsg = -1;      // al entrar a un sistema: años desde la última visita, solo para los textos del resumen

    private void propagarAnalitico(Sys s, double years, ArrayList<String> res) {
        float mt = s.masaEstelar();
        double yrMsg = dtMsg > 0 ? dtMsg : years;
        if (mt <= 0f || years <= 0.0) return;
        float[] cm = s.cm();
        int listados = 0;
        for (Body b : s.cuerpos) {
            if (b.star) continue;
            if (b.host >= 0) {
                Body h = cuerpo(s, b.host);
                if (h != null && b.lunaA > 0f) {
                    double w = Math.sqrt((double) G * (h.m + b.m) / ((double) b.lunaA * b.lunaA * b.lunaA));
                    b.lunaFase = (float) ((b.lunaFase + w * years) % (2.0 * Math.PI));
                }
                continue;
            }
            float dx = b.x - cm[0], dz = b.z - cm[2];
            float r = (float) Math.sqrt(dx * dx + dz * dz);
            if (r < 0.05f) continue;
            double w = Math.sqrt((double) G * mt / ((double) r * r * r));
            double a = (w * years) % (2.0 * Math.PI);
            float c = (float) Math.cos(a), sn = (float) Math.sin(a);
            b.x = cm[0] + dx * c - dz * sn; b.z = cm[2] + dx * sn + dz * c;
            float vx = b.vx, vz = b.vz;
            b.vx = vx * c - vz * sn; b.vz = vx * sn + vz * c;
            if (res != null && !b.name.isEmpty() && listados < 3) {
                double vueltas = w * yrMsg / (2.0 * Math.PI);
                if (vueltas >= 1.0) { res.add(b.name + " dio " + fmtNum(vueltas) + " vueltas a su estrella."); listados++; }
            }
        }
    }

    /** Tope de vida pendiente por cuerpo (Myr): más allá, el ecosistema ya llegó a un régimen estable y no compensa seguir simulando. */
    static final double DEUDA_MAX = 1.0e6;
    /** Deuda (Myr) que se simula de verdad; lo que exceda se resuelve con Life.salto (evolución en forma cerrada). */
    static final double DEUDA_REAL = 0.5;
    public double deudaIni;          // vida pendiente al entrar al sistema activo (la pantalla de carga mide el avance contra esto)

    double deudaDe(Sys s) {
        double d = 0.0;
        for (Body b : s.cuerpos) if (!b.star && b.life != null && b.deuda > 0.0) d += Math.min(b.deuda, DEUDA_MAX);
        return d;
    }

    public double deudaActiva() { return activo == null ? 0.0 : deudaDe(activo); }

    /** Árbol de linajes del salto evolutivo en curso (o recién terminado) en el sistema activo, o null. */
    public Life.ArbolV arbolActivo() {
        if (activo == null) return null;
        for (Body b : activo.cuerpos) {
            if (b.star || b.life == null || !b.life.arbolVisible()) continue;
            Life.ArbolV a = b.life.arbolV;
            if (a != null) a.nombre = b.name;
            return a;
        }
        return null;
    }

    /** Convierte el tiempo transcurrido desde el último ajuste en Myr de vida PENDIENTES (deuda), sin simular nada todavía. */
    void acumularVida(Sys s) {
        if (s.tVida < 0) s.tVida = t;
        double dt = Math.max(0.0, t - s.tVida);
        s.tVida = t;
        for (Body b : s.cuerpos) {
            if (b.star || b.name.isEmpty() || b.life == null) continue;
            double d = dt;
            if (b.vidaDesde >= 0) { d = Math.max(d, t - b.vidaDesde); b.vidaDesde = -1; }
            if (d > 0) b.deudaSuma(d * BIO);
        }
    }

    private void vidaAlDia(Sys s, double dt, ArrayList<String> res) {
        acumularVida(s);      // solo anota la deuda: la vida se simula en segundo plano (procesarDeudaActiva), nunca al entrar
    }

    public void resolverDeuda(Sys s, Body b) {
        if (b.star || b.name.isEmpty() || b.life == null) { b.deudaTomar(); return; }
        double d = Math.min(b.deudaTomar(), DEUDA_MAX);
        if (d <= 1.0e-4) return;
        asegurarTerreno(b);
        Life.Env e = entorno(s, b);
        b.life.saltoIniciar((float) d, e);
        if (b.life.extinta()) b.life.nivel = 0;
    }

    public float zRelDe(Sys s) {
        if (s == null) return 1f;
        if (s.zMet <= 0f) {
            Galaxia g = s.gal >= 0 ? galaxia(s.gal) : null;
            s.zMet = g == null ? 1f : g.metal((float) Math.hypot(s.ux - g.cx, s.uy - g.cy));
        }
        return s.zMet;
    }

    public float zAbsDe(Sys s) { return Estelar.ZSOL * zRelDe(s); }

    public float zhgDe(Sys s) {
        if (s == null) return 1f;
        if (s.zhg <= 0f) {
            Galaxia g = s.gal >= 0 ? galaxia(s.gal) : null;
            s.zhg = g == null ? 1f : g.zonaHabitable((float) Math.hypot(s.ux - g.cx, s.uy - g.cy));
        }
        return s.zhg;
    }

    // ---- evolución estelar
    private void evolucionarEstrellas(Sys s, double dt, ArrayList<String> res) {
        for (int k = 0; k < s.cuerpos.size(); k++) {
            Body st = s.cuerpos.get(k);
            if (!st.star) break;
            st.edad += dt * ESTELAR;           // edad estelar en años reales
            if (st.tipoEst == 0) evolucionMS(s, st, res);
            else if (st.tipoEst == 1) st.temp = Estelar.tempBlanca(st.edad, st.m);
        }
    }

    private void evolucionMS(Sys s, Body st, ArrayList<String> res) {
        float m = st.m;
        if (m < 0.08f) return;
        float z = zAbsDe(s);
        if (st.temp0 <= 0f) st.temp0 = st.gig == 1f ? (st.temp > 0f ? st.temp : Sys.tempMS(m)) : Sys.tempMS(m);
        float[] o = new float[3], ref = new float[3];
        int fase = Estelar.estado(m, z, st.edad, o);
        if (fase == Estelar.FIN) { morir(s, st, res); return; }
        float base = Sys.radioEstrella(m);
        if (fase == Estelar.MS) {
            Estelar.razonRef(m, z, st.edad, o, ref);
            st.gig = Math.max(0.3f, o[0] / ref[0]);
            st.temp = st.temp0 * (o[1] / ref[1]);
            return;
        }
        float gigAnt = st.gig;
        st.gig = Math.max(1f, o[0] / base);
        st.temp = o[1];
        if (gigAnt < 5f && st.gig >= 5f && res != null) res.add("La estrella de " + s.nombre + " agotó su hidrógeno y se hinchó como gigante roja.");
        if (st.gig > 2f) engullir(s, st, 0.00465f * base * st.gig, 1.15f, "fue engullido por su estrella", res);
    }

    private void morir(Sys s, Body st, ArrayList<String> res) {
        float m0 = st.m, mn;
        String quien = "La estrella de " + s.nombre;
        float zs = zAbsDe(s);
        float umbral = Estelar.umbralAgujero(zs);
        if (m0 < 8f) {
            mn = Estelar.masaBlanca(m0);
            st.tipoEst = 1; st.temp = 30000f;
            if (res != null) res.add(quien + " expulsó sus capas y quedó como una enana blanca.");
        } else if (m0 < umbral) {
            mn = 1.4f + 0.02f * (m0 - 8f);
            st.tipoEst = 2; st.temp = 600000f;
            if (res != null) res.add(quien + " explotó como supernova y dejó un púlsar.");
        } else {
            mn = Estelar.masaAgujero(m0, zs);
            st.tipoEst = 3; st.temp = 1800f;
            if (res != null) res.add(quien + " explotó como supernova y colapsó en un agujero negro.");
        }
        st.gig = 1f; st.edad = 0; st.m = mn;
        if (s.nEstrellas() == 1) {
            if (m0 >= 8f) engullir(s, st, 3f, 1f, "fue arrasado por la supernova", res);
            float k = m0 / mn, vk = mn / m0;                    // al perder masa, las órbitas se ensanchan
            for (Body b : s.cuerpos) {
                if (b.star || b.host >= 0) continue;
                b.x = st.x + (b.x - st.x) * k; b.y = st.y + (b.y - st.y) * k; b.z = st.z + (b.z - st.z) * k;
                b.vx = st.vx + (b.vx - st.vx) * vk; b.vy = st.vy + (b.vy - st.vy) * vk; b.vz = st.vz + (b.vz - st.vz) * vk;
            }
        }
        s.temp = st.temp;
        evento++;
    }

    private void engullir(Sys s, Body st, float radio, float margen, String causa, ArrayList<String> res) {
        ArrayList<Body> victimas = new ArrayList<>();
        for (Body b : s.cuerpos) {
            if (b.star || b.host >= 0) continue;
            float dx = b.x - st.x, dy = b.y - st.y, dz = b.z - st.z;
            if (Math.sqrt(dx * dx + dy * dy + dz * dz) < radio * margen) victimas.add(b);
        }
        for (Body b : victimas) {
            if (res != null && !b.name.isEmpty()) res.add(b.name + " " + causa + ".");
            ArrayList<Body> fuera = new ArrayList<>();
            fuera.add(b);
            for (int i = 0; i < fuera.size(); i++)
                for (Body q : s.cuerpos) if (q.host == fuera.get(i).id && !fuera.contains(q)) fuera.add(q);
            s.cuerpos.removeAll(fuera);
        }
    }

    // ---- galaxias
    public Galaxia galaxia(int id) {
        if (id < 0) return null;
        for (Galaxia g : galaxias) if (g.id == id) return g;
        return null;
    }

    /** Galaxia colocada a mano: id pequeño, forma aleatoria a partir de la semilla, siempre se guarda. */
    public Galaxia nuevaGalaxia(String nombre, float cx, float cy, float cz, int seed) {
        Galaxia g = Galaxia.deSemilla(seed, cx, cy, cz);
        g.id = nextGalId++; g.nombre = nombre; g.tocada = true;
        galaxias.add(g);
        return g;
    }

    /** Abre una galaxia del cosmos (sus sistemas los crea Sim). */
    public void abrirGalaxia(Galaxia g) { galaxias.add(g); }

    public boolean descargarSistema(Sys s) {
        if (s == null || s == activo) return false;
        return sistemas.remove(s);
    }

    public boolean hayVida(Galaxia g) {
        for (Sys s : sistemas) {
            if (s.gal != g.id) continue;
            for (Body b : s.cuerpos) if (!b.star && b.life != null && !b.life.extinta()) return true;
        }
        return false;
    }

    /** Cierra una galaxia: borra sus sistemas de memoria. Se regeneran idénticos si el jugador vuelve. */
    public void cerrarGalaxia(Galaxia g) {
        for (int i = sistemas.size() - 1; i >= 0; i--) {
            Sys s = sistemas.get(i);
            if (s.gal == g.id && s != activo) sistemas.remove(i);
        }
        galaxias.remove(g);
    }

    /** Un sistema colocado cerca del centro de una galaxia pasa a girar con ella. */
    public void asignarGalaxia(Sys s) {
        Galaxia mejor = null; float bd = 150f;
        for (Galaxia g0 : galaxias) bd = Math.max(bd, g0.radio * 1.2f);
        for (Galaxia g : galaxias) {
            float dx = s.ux - g.cx, dy = s.uy - g.cy, dz = s.uz - g.cz;
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < bd) { bd = d; mejor = g; }
        }
        s.gal = mejor == null ? -1 : mejor.id;
        if (mejor != null) mejor.tocada = true;
    }

    /** Órbita galáctica aproximada: curva de rotación plana alrededor del centro; las galaxias que se orbitan arrastran sus sistemas. */
    private boolean rotarGalaxias() {
        if (tGal < 0) { tGal = t; return false; }
        double dt = t - tGal;
        tGal = t;
        if (dt <= 0 || galaxias.isEmpty()) return false;
        boolean movio = false;
        int ng = galaxias.size();
        float[] ddx = new float[ng], ddy = new float[ng];
        for (int i = 0; i < ng; i++) {
            Galaxia g = galaxias.get(i);
            if (g.orbR <= 0f) continue;
            float ox = g.cx, oy = g.cy;
            g.actualizar(t);
            ddx[i] = g.cx - ox; ddy[i] = g.cy - oy;
        }
        for (Sys s : sistemas) {
            int gi = -1;
            for (int i = 0; i < ng; i++) if (galaxias.get(i).id == s.gal) { gi = i; break; }
            if (gi < 0) continue;
            Galaxia g = galaxias.get(gi);
            s.ux += ddx[gi]; s.uy += ddy[gi];
            float dx = s.ux - g.cx, dy = s.uy - g.cy;
            float r = (float) Math.sqrt(dx * dx + dy * dy);
            if (r < 1.0e-3f) continue;
            double a = ((double) g.vc / Math.max(r, 20f) * dt) % (2.0 * Math.PI);
            float c = (float) Math.cos(a), sn = (float) Math.sin(a);
            s.ux = g.cx + dx * c - dy * sn; s.uy = g.cy + dx * sn + dy * c;
            movio = true;
        }
        return movio;
    }

    // -------------------------------------------------------- clima
    public float flux(Sys s, Body b) {
        float f = 0;
        for (Body st : s.cuerpos) {
            if (!st.star) break;
            float dx = b.x - st.x, dy = b.y - st.y, dz = b.z - st.z;
            float d2 = Math.max(0.0025f, dx * dx + dy * dy + dz * dz);
            f += Sys.lumDe(st) / d2;
        }
        return f;
    }

    public float teq(Sys s, Body b) { return 255f * (float) Math.pow(flux(s, b), 0.25); }

    /** Atmósfera efectiva (Tierra ≈ 1): inventario × retención (masa y calor) + envoltura de gas. */
    public float atmEf(Body b, float teq) {
        float q = (float) Math.pow(Math.max(b.me(), 0.001f), 0.73) / Math.max(0.3f, teq / 255f);
        float ret = sstep((q - 0.22f) / 0.7f);
        float gf = b.gasFrac();
        return Math.min(6f, ret * b.atm + (gf >= 0.15f ? gf * 4f : 0f));
    }

    /** Temperatura de equilibrio (K) de un planeta sin albedo a 1 UA del Sol: (1361 / 4σ)^¼. */
    static final float TE_CERO = 278.6f;
    /** Profundidad óptica infrarroja de la atmósfera terrestre (atm = 1): con albedo 0,30 da 288 K. */
    static final float TAU_TIERRA = 0.84f;

    /**
     * Temperatura de superficie (K). Los gigantes gaseosos usan la de insolación. Los rocosos: equilibrio radiativo
     * con albedo propio (nubes, hielo) × invernadero no lineal Ts = Te·(1 + ¾τ)^¼, con τ ∝ atm² (ensanchamiento de
     * líneas por presión) y modulado por el CO2 de la biosfera. teq() sigue siendo la temperatura de insolación
     * (albedo terrestre fijo): es la que gobierna la retención de atmósfera y la pérdida de gas.
     */
    public float temp(Sys s, Body b) {
        float teq = teq(s, b);
        if (b.gasFrac() >= 0.25f) return teq;
        return tempClima(s, b, atmEf(b, teq));
    }

    private float oblDe(Sys s, Body b) {
        if (b.obl < 0f) {
            Random r = new Random((long) (b.seed * 1000f) + 77L);
            b.obl = 0.04f + 0.55f * r.nextFloat();
        }
        boolean luna = false;
        for (Body q : s.cuerpos) if (q.host == b.id) { luna = true; break; }
        float amp = luna ? 0.023f : 0.17f;
        double fase = (b.seed * 1.37) % 6.283185307179586;
        double w = 2.0 * Math.PI * t;
        double o = b.obl + amp * Math.sin(w / 41000.0 + fase) + 0.4 * amp * Math.sin(w / 29000.0 + 2.0 * fase);
        return (float) Math.max(0.0, Math.min(1.45, o));
    }

    public float excentricidad(Sys s, Body b) {
        float ms = 0f, cx = 0f, cy = 0f, cz = 0f, vx = 0f, vy = 0f, vz = 0f;
        for (Body st : s.cuerpos) {
            if (!st.star) break;
            ms += st.m; cx += st.x * st.m; cy += st.y * st.m; cz += st.z * st.m;
            vx += st.vx * st.m; vy += st.vy * st.m; vz += st.vz * st.m;
        }
        if (!(ms > 0f)) return 0f;
        double rx = b.x - cx / ms, ry = b.y - cy / ms, rz = b.z - cz / ms;
        double wx = b.vx - vx / ms, wy = b.vy - vy / ms, wz = b.vz - vz / ms;
        double mu = G * (ms + b.m);
        double r = Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (!(r > 1.0e-9)) return 0f;
        double hx = ry * wz - rz * wy, hy = rz * wx - rx * wz, hz = rx * wy - ry * wx;
        double h2 = hx * hx + hy * hy + hz * hz;
        double en = 0.5 * (wx * wx + wy * wy + wz * wz) - mu / r;
        double e2 = 1.0 + 2.0 * en * h2 / (mu * mu);
        return (float) Math.sqrt(Math.max(0.0, Math.min(0.95, e2)));
    }

    public float fluxMedio(Sys s, Body b) {
        float f = flux(s, b);
        if (s.nEstrellas() != 1) return f;
        float e = excentricidad(s, b);
        if (e <= 0.001f) return f;
        Body st = s.cuerpos.get(0);
        double rx = b.x - st.x, ry = b.y - st.y, rz = b.z - st.z;
        double wx = b.vx - st.vx, wy = b.vy - st.vy, wz = b.vz - st.vz;
        double mu = G * (st.m + b.m);
        double r = Math.sqrt(rx * rx + ry * ry + rz * rz);
        double en = 0.5 * (wx * wx + wy * wy + wz * wz) - mu / r;
        if (!(en < 0.0) || !(r > 1.0e-9)) return f;
        double a = -mu / (2.0 * en);
        float lum = Sys.lumDe(st);
        return (float) (lum / (a * a * Math.sqrt(1.0 - e * e)));
    }

    private float tempClima(Sys s, Body b, float atm) {
        float f = fluxMedio(s, b);
        float tau = TAU_TIERRA * atm * atm * factorCO2(b, atm);
        float obl = oblDe(s, b);
        long k = Clima.clave(f, atm, b.water, tau, obl);
        if (b.clT == null) b.clT = new float[Clima.NB];
        if (k != b.clKey) {
            b.clMedia = Clima.resolver(f, atm, b.water, tau, obl, b.clT);
            b.clHielo = Clima.hielo(b.clT, b.water);
            b.clKey = k;
        }
        return b.clMedia;
    }

    /** Albedo de Bond estimado. Tierra (atm 1, sin hielo) = 0,30; roca desnuda = 0,12; capas densas tipo Venus hasta ~0,6. */
    public static float albedo(float atm, float agua, float T) {
        if (atm < 0.08f) return 0.12f;
        float hielo = sstep((268f - T) / 30f) * clamp(agua / 0.15f, 0f, 1f);   // sin agua no hay hielo ni nieve
        float sup = 0.12f + 0.50f * hielo;                                      // roca y océano 0,12 → hielo y nieve 0,62
        float nub = atm / (atm + 1f);                                           // cobertura de nubes
        float an = 0.48f + 0.27f * sstep((atm - 1f) / 2f);                      // nubes finas → capas densas
        return sup * (1f - nub) + an * nub;
    }

    /** CO2 de la biosfera frente al valor con el que nació: la vida lo consume y enfría (o, con calor, la meteorización lo retira). */
    private static float factorCO2(Body b, float atm) {
        Life l = b.life;
        if (l == null || l.co2 < 0f) return 1f;
        float ref = clamp(0.25f + 0.3f * atm, 0.2f, 0.8f);
        return clamp(1f + 0.35f * (float) Math.log(Math.max(l.co2, 0.02f) / ref), 0.4f, 1.6f);
    }

    private float tempSuperficie(float f, Body b, float atm) {
        float tau = TAU_TIERRA * atm * atm * factorCO2(b, atm);
        float gh = (float) Math.pow(1.0 + 0.75 * tau, 0.25);
        // realimentación hielo-albedo: iteración amortiguada partiendo de la rama sin hielo
        float A = albedo(atm, b.water, 300f);
        for (int k = 0; k < 6; k++) {
            float T = TE_CERO * (float) Math.pow(f * (1f - A), 0.25) * gh;
            A = 0.5f * A + 0.5f * albedo(atm, b.water, T);
        }
        return TE_CERO * (float) Math.pow(f * (1f - A), 0.25) * gh;
    }

    public String clase(Sys s, Body b) {
        if (b.star) return "Estrella";
        float me = b.me(), gf = b.gasFrac();
        if (me < 0.1f) return "Escombro";
        if (me < 0.4f) return "Planetoide";
        if (gf >= 0.6f) return me >= 10f ? "Gigante gaseoso" : "Mini-neptuno";
        if (gf >= 0.25f) return "Mundo de envoltura gruesa";
        float teq = teq(s, b), T = temp(s, b), a = atmEf(b, teq);
        if (T < 150f) return "Mundo helado";
        if (a < 0.08f) return "Roca sin atmósfera";
        if (T > 650f) return "Mundo infernal";
        return "Planeta rocoso";
    }

    public int tipo(Sys s, Body b) {
        float gf = b.gasFrac();
        if (gf >= 0.6f) return TIPO_GAS;
        if (gf >= 0.25f) return TIPO_ENVOLTURA;
        float teq = teq(s, b), T = temp(s, b), a = atmEf(b, teq);
        if (T > 650f && a >= 0.08f) return a > 1.8f ? TIPO_VENUS : TIPO_LAVA;
        if ((T < 200f || b.clHielo > 0.9f) && b.water > 0.15f) return TIPO_HELADO;
        if (a < 0.08f) return TIPO_SIN_ATM;
        if (a > 1.8f) return TIPO_VENUS;
        return TIPO_ROCA;
    }

    /** Estimación de qué tan propicio es el mundo para que la vida arraigue (0..1). No es vida. */
    public float hab(Sys s, Body b) {
        float teq = teq(s, b), me = b.me(), gf = b.gasFrac(), f = flux(s, b);
        if (gf >= 0.25f) {
            float z = (teq * 1.55f - 295f) / 70f;
            float ft = (float) Math.exp(-z * z);
            float lf = Math.min(1f, f / (f + 0.15f) * 1.2f);
            float mf = me < 30f ? 1f : Math.max(0.05f, (30f / me) * (30f / me));
            return clamp((gf >= 0.6f ? 0.25f : 0.35f) * ft * lf * mf * zhgDe(s), 0f, 1f);
        }
        float T = temp(s, b), a = atmEf(b, teq);
        float z = (T - 288f) / 45f;
        float ft = (float) Math.exp(-z * z);
        float pf = a < 0.08f ? 0f : a < 0.3f ? a / 0.3f : a <= 1.5f ? 1f : Math.max(0.08f, 2.25f / (a * a));
        float wf = clamp(b.water / 0.15f, 0f, 1f);
        float lm = (float) Math.log(Math.max(me, 0.01f) / 1.5f) / 1.4f;
        return clamp(ft * pf * wf * (float) Math.exp(-lm * lm) * zhgDe(s), 0f, 1f);
    }

    public Life.Env entorno(Sys s, Body b) {
        Life.Env e = new Life.Env();
        float teq = teq(s, b), f = flux(s, b);
        e.teq = teq; e.me = b.me();
        e.gas = b.gasFrac() >= 0.25f;
        e.T = temp(s, b);
        e.perfil = e.gas || b.clT == null ? null : b.clT.clone();
        float a = e.gas ? 1f : atmEf(b, teq);
        e.atm = a;
        e.light = f / (f + 0.15f) / (1f + 0.35f * Math.max(0f, a - 1f));
        e.hgt = b.hgt;
        if (!e.gas && b.hs != null && b.water > 0.02f && a >= 0.08f && e.T < 400f)
            e.level = b.hs[(int) (Math.min(1f, b.water) * (Terreno.N - 1))];
        return e;
    }

    public void asegurarTerreno(Body b) {
        if (b.gasFrac() < 0.25f && b.hgt == null && b.seed != 0f) {
            synchronized (b) { if (b.hgt == null) Terreno.generar(b); }
        }
    }

    // -------------------------------------------------------- vida
    /** Pérdida de gas y de agua por calor: física del planeta. La vida corre aparte (VidaSim). */
    private void ambiente(Sys s, float years) {
        for (Body b : s.cuerpos) {
            if (b.star || b.name.isEmpty()) continue;
            float teq = 0;
            if (b.gas > 0f || b.water > 0f || b.life != null) teq = teq(s, b);
            if (b.gas > 0f && teq > 450f && b.me() < 15f) {      // el calor se lleva el gas de mundos livianos
                float k = 1f - (float) Math.exp(-0.02f * (teq / 450f - 1f) * years);
                float lost = b.gas * k;
                b.gas -= lost; b.m -= lost;
            }
            if (b.gasFrac() < 0.25f && b.water > 0f && temp(s, b) > 373f) b.water = Math.max(0f, b.water - 0.02f * years);
        }
    }

    // ---- modo visitante: vida autónoma y sistemas con planetas ya formados
    /** Si es true, los mundos con condiciones adecuadas pueden desarrollar vida por sí solos (modo visitante). */
    public boolean vidaAutonoma = false;
    /** Probabilidad por año de juego de que brote vida en un mundo con habitabilidad 1 (escala con hab²). */
    public static final float ABIO_TASA = 6.0e-5f;
    /** Habitabilidad mínima para que la vida pueda brotar sola. */
    public static final float ABIO_HAB_MIN = 0.12f;

    int brotarVida(Sys s, double years, ArrayList<String> res) {
        if (s == null || years <= 0.0) return 0;
        int nuevos = 0;
        for (Body b : s.cuerpos) {
            if (b.star || b.dead || b.name.isEmpty()) continue;
            if (b.life != null && !b.life.extinta()) continue;
            if (b.gasFrac() >= 0.25f) continue;
            float h = hab(s, b);
            if (h < ABIO_HAB_MIN) continue;
            double lambda = ABIO_TASA * h * h;
            double p = 1.0 - Math.exp(-lambda * years);
            if (rnd.nextDouble() < p) {
                sembrar(s, b);
                if (s != activo) b.vidaDesde = t;
                nuevos++;
                if (res != null) res.add("¡Ha surgido vida en " + b.name + "!");
            }
        }
        return nuevos;
    }

    public void poblar(Sys s, Random r) {
        if (s == null || s.cuerpos.isEmpty()) return;
        Body st = s.cuerpos.get(0);
        if (!st.star) return;
        // agujero negro con una estrella compañera: la estrella envejece sola y los planetas orbitan el par (circumbinarios)
        boolean conAgujero = st.tipoEst == 3 && s.nEstrellas() == 2 && s.cuerpos.get(1).tipoEst == 0;
        if (st.tipoEst != 0 && !conAgujero) return;
        Body ref = conAgujero ? s.cuerpos.get(1) : st;
        double tau = Estelar.tMS(ref.m, zAbsDe(s));
        ref.edad = r.nextDouble() * 0.6 * tau;
        if (!conAgujero && (s.nEstrellas() > 1 || st.m > 2.6f || st.m < 0.12f)) return;
        if (conAgujero && (ref.m > 2.6f || ref.m < 0.12f)) return;
        float lum = s.lum();
        float sl = (float) Math.sqrt(Math.max(lum, 0.01f));
        float[] hz = Sys.zonaHabitable(lum, s.tefEstelar());
        float frost = 2.7f * sl;
        float aMin = 0f;                                              // órbita más interna estable
        if (conAgujero) {
            float ddx = ref.x - st.x, ddy = ref.y - st.y, ddz = ref.z - st.z;
            aMin = 2.6f * (float) Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz) + 0.3f;
        }
        ArrayList<Float> orb = new ArrayList<>();
        float a = Math.max(Math.max(0.09f, 0.18f * sl), aMin * 1.05f) * (0.8f + 0.9f * r.nextFloat());
        if (conAgujero) a = Math.max(a, aMin * 1.05f);
        int n = 2 + r.nextInt(6);
        for (int i = 0; i < n && a < 45f; i++) { orb.add(a); a *= 1.5f + 0.9f * r.nextFloat(); }
        float aH = -1f;
        if (r.nextFloat() < 0.6f && hz[1] > Math.max(aMin * 1.1f, 0.05f)) {
            float lo = Math.max(hz[0], aMin * 1.1f);
            aH = lo + (hz[1] - lo) * (0.1f + 0.8f * r.nextFloat());
            for (int i = orb.size() - 1; i >= 0; i--) { float q = orb.get(i) / aH; if (q > 0.7f && q < 1.4f) orb.remove(i); }
            orb.add(aH);
            java.util.Collections.sort(orb);
        }
        for (int i = 0; i < orb.size(); i++) {
            float ao = orb.get(i);
            boolean esHz = aH > 0f && ao == aH;
            float me, gf = 0f;
            if (esHz) me = 0.4f + 3.2f * r.nextFloat();
            else if (ao > 0.8f * frost && r.nextFloat() < Math.min(0.95f, 0.6f * Galaxia.factorGigantes(zRelDe(s)))) { me = 12f + 300f * r.nextFloat() * r.nextFloat(); gf = 0.85f + 0.1f * r.nextFloat(); }
            else me = (float) Math.exp(Math.log(0.15) + r.nextFloat() * Math.log(40.0));
            Body p = crearCuerpo(s, me, gf, ao, (r.nextFloat() - 0.5f) * 0.08f, "", -1);
            if (p == null) continue;
            if (esHz && r.nextFloat() < 0.7f) { p.water = 0.18f + 0.6f * r.nextFloat(); p.atm = 0.6f + 1.0f * r.nextFloat(); }
            if (gf >= 0.25f) {
                int nm = r.nextInt(3);
                for (int k = 0; k < nm; k++) crearCuerpo(s, 0.02f + 0.4f * r.nextFloat(), 0f, 0.08f + 0.3f * r.nextFloat(), 0f, "", p.id);
            } else if (me > 0.5f && r.nextFloat() < 0.3f) {
                crearCuerpo(s, 0.01f + 0.1f * r.nextFloat(), 0f, 0.1f + 0.25f * r.nextFloat(), 0f, "", p.id);
            }
        }
    }

    /**
     * Si un sistema de galaxia quedó sin ningún planeta (poblar() lo descartó: binaria, estrella masiva, enana muy chica, etc.),
     * le da un disco de escombros y polvo para que los planetas puedan formarse por acreción con el tiempo. Devuelve true si lo puso.
     */
    public boolean agregarDisco(Sys s, int nRock, int nGas, float rOut, long seed) {
        if (s == null || s.cuerpos.isEmpty()) return false;
        Body st = s.cuerpos.get(0);
        if (!st.star) return false;
        boolean conAgujero = st.tipoEst == 3 && s.nEstrellas() == 2 && s.cuerpos.get(1).tipoEst == 0;
        if (st.tipoEst != 0 && !conAgujero) return false;
        for (Body b : s.cuerpos) if (!b.star) return false;            // ya tiene planetas o escombros
        if (discoVivo(s)) return false;
        zDisco = zRelDe(s);
        float mTot = s.masaEstelar(), lum = s.lum(), sep = 0f;
        if (s.nEstrellas() > 1) {
            Body b1 = s.cuerpos.get(1);
            float dx = b1.x - st.x, dy = b1.y - st.y, dz = b1.z - st.z;
            sep = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        ArrayList<Body> d = disco(mTot, lum, sep, nRock, nGas, rOut, seed);
        if (d.isEmpty()) { zDisco = 1f; return false; }
        for (Body b : d) b.id = nextBodyId++;
        s.cuerpos.addAll(d);
        s.polvo = polvoInicial(mTot, lum, sep, nRock, nGas, rOut, seed);
        zDisco = 1f;
        s.tSync = t;
        evento++;
        return true;
    }

    public void sembrar(Sys s, Body b) {
        if (b.name.isEmpty() || s == null) return;
        asegurarTerreno(b);
        boolean gas = b.gasFrac() >= 0.25f;
        if (b.life == null) b.life = new Life(b.seed, gas, rnd);
        b.life.nivel = 1;
        b.life.sembrar(entorno(s, b), rnd);
    }

    public void sembrarCriatura(Sys s, Body b, float[] rasgos, float u, float v) {
        if (b.name.isEmpty() || s == null) return;
        asegurarTerreno(b);
        boolean gas = b.gasFrac() >= 0.25f;
        if (b.life == null) b.life = new Life(b.seed, gas, rnd);
        if (b.life.nivel < 1) b.life.nivel = 1;
        b.life.sembrarCriatura(entorno(s, b), rasgos, u, v);
    }

    public void impacto(Body b, float u, float v, float size, boolean cometa) {
        if (b.gasFrac() >= 0.25f || b.name.isEmpty()) return;
        asegurarTerreno(b);
        b.craters.add(new float[]{u, v, size});
        if (b.craters.size() > 300) b.craters.remove(0);
        Terreno.impacto(b, u, v, size);
        if (cometa) { b.water = Math.min(1f, b.water + 0.035f); b.atm = Math.min(3f, b.atm + 0.012f); }
        if (b.life != null) b.life.impactoLocal(u, v, size);
    }

    /** Edición del sistema: reubica un planeta en una órbita circular de radio r (UA) alrededor del baricentro. */
    public void moverOrbita(Sys s, Body b, float r) {
        if (s == null || b.star || b.host >= 0) return;
        evento++;
        float[] cm = s.cm();
        float mt = s.masaEstelar();
        float dx = b.x - cm[0], dz = b.z - cm[2];
        float r0 = (float) Math.sqrt(dx * dx + dz * dz);
        float ang = r0 > 1e-4f ? (float) Math.atan2(dz, dx) : 0f;
        float lz = dx * (b.vz - cm[4]) - dz * (b.vx - cm[3]);
        float sgn = lz >= 0f ? 1f : -1f;
        r = clamp(r, 0.05f, 150f);
        float k = r0 > 1e-4f ? r / r0 : 1f;
        b.y = r0 > 1e-4f ? b.y * k : 0f;
        float c = (float) Math.cos(ang), sn = (float) Math.sin(ang);
        b.x = cm[0] + r * c; b.z = cm[2] + r * sn;
        float vc = (float) Math.sqrt(G * mt / r);
        b.vx = cm[3] - sgn * sn * vc; b.vz = cm[4] + sgn * c * vc; b.vy = 0f;
    }

    // ------------------------------------------------------------ guardado
    static String clean(String s) { return s.replace('|', ' ').replace('\n', ' '); }

    public String serializar() { return serializar(java.util.Collections.<Integer>emptySet()); }

    /** Un solo sistema (cabecera mínima + sus líneas): es el formato de los bloques por demanda de GalaxiaIO. */
    public String serializarSistema(Sys s) {
        StringBuilder sb = new StringBuilder(2048);
        sb.append("ADEUS2\n");
        sb.append("T|").append(t).append('|').append(nextBodyId).append('|').append(nextSysId).append('\n');
        escribirSistema(sb, s);
        return sb.toString();
    }

    private void escribirSistema(StringBuilder sb, Sys s) {
        sb.append("S|").append(s.id).append('|').append(clean(s.nombre)).append('|').append(s.ux).append('|').append(s.uy)
          .append('|').append(s.temp).append('|').append(s.spin).append('|').append(s.contador).append('|').append(s.uz).append('|').append(s.tSync).append('|').append(s.gal).append('\n');
        sb.append("W|").append(s.tVida).append('|').append(s.tocado ? 1 : 0).append('|').append(s.tVisita).append('\n');
        if (s.polvo != null) {
            sb.append("P");
            for (float v : s.polvo) sb.append('|').append(v);
            sb.append('\n');
        }
        for (Body b : s.cuerpos) {
            sb.append("B|").append(b.id).append('|').append(b.star ? 1 : 0).append('|').append(b.x).append('|').append(b.y)
              .append('|').append(b.z).append('|').append(b.vx).append('|').append(b.vy).append('|').append(b.vz)
              .append('|').append(b.m).append('|').append(b.gas).append('|').append(b.temp).append('|').append(b.water)
              .append('|').append(b.atm).append('|').append(b.seed).append('|').append(clean(b.name)).append('|');
            for (float[] c : b.craters) sb.append(c[0]).append(',').append(c[1]).append(',').append(c[2]).append(';');
            sb.append('\n');
            if (b.star && (b.tipoEst != 0 || b.edad > 0 || b.gig != 1f))
                sb.append("K|").append((int) b.tipoEst).append('|').append(b.edad).append('|').append(b.gig).append('|').append(b.temp0).append('\n');
            if (b.host >= 0) sb.append("M|").append(b.host).append('|').append(b.lunaA).append('|').append(b.lunaFase).append('|').append(b.lunaIncl).append('\n');
            if (b.life != null) b.life.escribir(sb);
            if (b.vidaDesde >= 0) sb.append("V|").append(b.vidaDesde).append('\n');
            if (b.deuda > 0.0) sb.append("D|").append(b.deuda).append('\n');
        }
    }

    /**
     * Guardado general. Las galaxias del cosmos que ya están en su archivo propio (enArchivo) o que nadie tocó se omiten:
     * sus sistemas viven en GalaxiaIO, no aquí.
     */
    public String serializar(java.util.Set<Integer> enArchivo) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("ADEUS2\n");
        sb.append("T|").append(t).append('|').append(nextBodyId).append('|').append(nextSysId).append('\n');
        sb.append("C|").append(cosmos.semilla).append('\n');
        java.util.HashSet<Integer> omitidas = new java.util.HashSet<>();
        for (Galaxia g : galaxias) {
            if (Galaxia.esProcedural(g.id) && (!g.tocada || enArchivo.contains(g.id))) { omitidas.add(g.id); continue; }
            sb.append("G|").append(g.id).append('|').append(clean(g.nombre)).append('|').append(g.cx).append('|').append(g.cy)
              .append('|').append(g.cz).append('|').append(g.vc).append('|').append(g.radio)
              .append('|').append(g.seed).append('|').append(g.tocada ? 1 : 0).append('\n');
        }
        for (Sys s : sistemas) {
            if (omitidas.contains(s.gal)) continue;
            escribirSistema(sb, s);
        }
        return sb.toString();
    }

    public boolean cargar(String txt) { return cargar(txt, false, null); }

    /** Carga el texto de UN sistema (bloque de GalaxiaIO) y lo AÑADE al universo, sin tocar tiempo, galaxias ni cosmos. */
    public boolean cargarParcial(String txt, ArrayList<Sys> salida) { return cargar(txt, true, salida); }

    private boolean cargar(String txt, boolean parcial, ArrayList<Sys> salida) {
        try {
            String[] lines = txt.split("\n");
            if (lines.length == 0) return false;
            boolean v2 = lines[0].startsWith("ADEUS2");
            if (!v2 && !lines[0].startsWith("ADEUS1")) return false;
            ArrayList<Sys> tmp = new ArrayList<>();
            ArrayList<Galaxia> gtmp = new ArrayList<>();
            Cosmos ctmp = null;
            double tt = 0; int nb = 1, ns = 1;
            Sys cur = null; Body last = null;
            for (int i = 1; i < lines.length; i++) {
                String[] p = lines[i].split("\\|", -1);
                if (p[0].equals("C") && p.length >= 2) {
                    ctmp = new Cosmos(Long.parseLong(p[1]));
                } else if (p[0].equals("G") && p.length >= 7) {
                    int gid = Integer.parseInt(p[1]);
                    Galaxia g = null;
                    if (Galaxia.esProcedural(gid) && ctmp != null) g = ctmp.porId(gid, tt);
                    if (g == null) {
                        g = new Galaxia();
                        g.id = gid;
                        if (p.length >= 9) g.forma(Integer.parseInt(p[8])); else { g.forma(gid * 0x9E3779B1); g.legado(); }
                        g.nombre = p[2];
                        g.cx = Float.parseFloat(p[3]); g.cy = Float.parseFloat(p[4]); g.cz = Float.parseFloat(p[5]); g.vc = Float.parseFloat(p[6]);
                        g.radio = p.length >= 8 ? Float.parseFloat(p[7]) : 80f;   // partidas antiguas: galaxias chicas
                    }
                    g.tocada = p.length < 10 || p[9].equals("1");
                    gtmp.add(g);
                } else if (p[0].equals("T")) {
                    tt = Double.parseDouble(p[1]);
                    if (v2) { nb = Integer.parseInt(p[2]); ns = Integer.parseInt(p[3]); }
                } else if (p[0].equals("W") && cur != null && p.length >= 3) {
                    cur.tVida = Double.parseDouble(p[1]); cur.tocado = p[2].equals("1");
                    if (p.length >= 4) cur.tVisita = Double.parseDouble(p[3]);
                } else if (p[0].equals("S")) {
                    cur = new Sys();
                    if (v2) {
                        cur.id = Integer.parseInt(p[1]); cur.nombre = p[2];
                        cur.ux = Float.parseFloat(p[3]); cur.uy = Float.parseFloat(p[4]);
                        cur.temp = Float.parseFloat(p[5]); cur.spin = Float.parseFloat(p[6]);
                        cur.contador = Integer.parseInt(p[7]);
                        if (p.length > 8) cur.uz = Float.parseFloat(p[8]);
                        if (p.length > 10) { cur.tSync = Double.parseDouble(p[9]); cur.gal = Integer.parseInt(p[10]); }
                    } else {
                        cur.id = ns++; cur.nombre = p[1];
                        cur.ux = Float.parseFloat(p[2]); cur.uy = Float.parseFloat(p[3]);
                        cur.temp = Float.parseFloat(p[4]); cur.spin = Float.parseFloat(p[5]);
                        cur.contador = Integer.parseInt(p[6]);
                    }
                    tmp.add(cur); last = null;
                } else if (p[0].equals("P") && cur != null) {
                    if (p.length == 3 + 2 * NB) {
                        cur.polvo = new float[2 + 2 * NB];
                        for (int q = 0; q < cur.polvo.length; q++) cur.polvo[q] = Float.parseFloat(p[q + 1]);
                    }
                } else if (p[0].equals("B") && cur != null) {
                    Body b = new Body();
                    String crat;
                    if (v2) {
                        b.id = Integer.parseInt(p[1]); b.star = p[2].equals("1");
                        b.x = Float.parseFloat(p[3]); b.y = Float.parseFloat(p[4]); b.z = Float.parseFloat(p[5]);
                        b.vx = Float.parseFloat(p[6]); b.vy = Float.parseFloat(p[7]); b.vz = Float.parseFloat(p[8]);
                        b.m = Float.parseFloat(p[9]); b.gas = Float.parseFloat(p[10]); b.temp = Float.parseFloat(p[11]);
                        b.water = Float.parseFloat(p[12]); b.atm = Float.parseFloat(p[13]); b.seed = Float.parseFloat(p[14]);
                        b.name = p[15]; crat = p.length > 16 ? p[16] : "";
                    } else {
                        b.id = nb++; b.star = p[1].equals("1");
                        b.x = Float.parseFloat(p[2]); b.y = Float.parseFloat(p[3]); b.z = Float.parseFloat(p[4]);
                        b.vx = Float.parseFloat(p[5]); b.vy = Float.parseFloat(p[6]); b.vz = Float.parseFloat(p[7]);
                        b.m = Float.parseFloat(p[8]); b.gas = Float.parseFloat(p[9]);
                        b.water = Float.parseFloat(p[10]); b.atm = Float.parseFloat(p[11]);
                        b.seed = Float.parseFloat(p[16]); b.name = p[17]; crat = p.length > 18 ? p[18] : "";
                        if (b.star) b.temp = cur.temp;
                        else if (!b.name.isEmpty()) b.atm = 0.1f + b.atm * 4f;   // el inventario de volátiles ahora es otra escala
                    }
                    if (!crat.isEmpty()) {
                        for (String cs : crat.split(";")) {
                            if (cs.isEmpty()) continue;
                            String[] q = cs.split(",");
                            b.craters.add(new float[]{Float.parseFloat(q[0]), Float.parseFloat(q[1]), Float.parseFloat(q[2])});
                        }
                    }
                    cur.cuerpos.add(b); last = b;
                } else if (p[0].equals("L") && last != null) {
                    last.life = Life.leerL(p, rnd);
                } else if (p[0].equals("E") && last != null && last.life != null) {
                    last.life.leerE(p);
                } else if (p[0].equals("K") && last != null && p.length >= 2) {
                    last.tipoEst = (byte) Integer.parseInt(p[1]);
                    if (p.length >= 4) { last.edad = Double.parseDouble(p[2]); last.gig = Float.parseFloat(p[3]); }
                    if (p.length >= 5) last.temp0 = Float.parseFloat(p[4]);
                } else if (p[0].equals("M") && last != null && p.length >= 5) {
                    last.host = Integer.parseInt(p[1]); last.lunaA = Float.parseFloat(p[2]);
                    last.lunaFase = Float.parseFloat(p[3]); last.lunaIncl = Float.parseFloat(p[4]);
                } else if (p[0].equals("V") && last != null && p.length >= 2) {
                    last.vidaDesde = Double.parseDouble(p[1]);
                } else if (p[0].equals("D") && last != null && p.length >= 2) {
                    last.deuda = Double.parseDouble(p[1]);
                } else if (p[0].equals("U") && last != null && last.life != null) {
                    last.life.leerU(p);
                } else if (p[0].equals("Z") && last != null && last.life != null && p.length >= 4) {
                    last.life.leerZ(p);
                } else if (p[0].equals("Y") && last != null && last.life != null) {
                    last.life.leerY(p);
                }
            }
            for (Sys s : tmp) if (s.cuerpos.isEmpty() || !s.cuerpos.get(0).star) return false;
            int maxB = 0;
            for (Sys s : tmp) for (Body b : s.cuerpos) {
                maxB = Math.max(maxB, b.id);
                if (b.life != null) asegurarTerreno(b);
            }
            if (parcial) {
                for (Sys q : tmp) { if (q.tSync < 0) q.tSync = t; sistemas.add(q); if (salida != null) salida.add(q); }
                nextBodyId = Math.max(nextBodyId, maxB + 1);
                int mS = 0; for (Sys q : tmp) mS = Math.max(mS, q.id);
                nextSysId = Math.max(nextSysId, mS + 1);
                evento++;
                return true;
            }
            sistemas.clear(); sistemas.addAll(tmp);
            t = tt; activo = null; tGal = -1;
            galaxias.clear(); galaxias.addAll(gtmp);
            if (ctmp != null) { cosmos = ctmp; cosmosFijado = true; }
            else if (!tmp.isEmpty()) cosmosFijado = true;      // partida antigua: se queda con la semilla por defecto
            int maxG = 0; for (Galaxia g : gtmp) if (!Galaxia.esProcedural(g.id)) maxG = Math.max(maxG, g.id);
            nextGalId = maxG + 1;
            for (Sys s : tmp) if (s.tSync < 0) s.tSync = t;
            nextBodyId = Math.max(nb, maxB + 1);
            int maxS = 0; for (Sys s : tmp) maxS = Math.max(maxS, s.id);
            nextSysId = Math.max(ns, maxS + 1);
            evento++;
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
