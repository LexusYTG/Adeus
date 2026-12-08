package com.lexus2026.adeux.logica;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;

/**
 * Guardián de la física. Corre en su propio hilo (prioridad mínima) y nunca frena al hilo de simulación:
 * éste le ofrece una foto del estado cada CADA_PASOS pasos y, si el guardián sigue ocupado con la anterior, la salta.
 * <p>
 * Recalcula en doble precisión, desde la foto y sin tocar el estado vivo:
 * 1) Estados imposibles (NaN, infinitos, masa nula, velocidades absurdas): pide retirar el cuerpo (invalidos).
 * 2) Calidad de la integración: la energía específica de cada órbita (respecto al baricentro estelar, con el mismo
 *    suavizado que las fuerzas) casi no cambia en 5 pasos si el paso resuelve la órbita. Si cambia más de TOL_ALTA
 *    de la profundidad del pozo en el pericentro, el paso es demasiado largo y se pide un factor menor (factor());
 *    tras un tiempo en calma el factor vuelve a subir, con más paciencia cada vez que hubo que bajarlo.
 * Las comparaciones solo se hacen entre fotos consecutivas del mismo conjunto de cuerpos (sin fusiones ni ediciones).
 */
public final class Guardian implements Runnable {
    /** Cada cuántos pasos de integración se ofrece una foto. */
    public static final int CADA_PASOS = 5;
    /** Reducción máxima del paso que puede pedir el guardián (1 = sin reducción). */
    public static final float FACTOR_MIN = 0.5f;

    // Calibrado con leapfrog: con ETA_DT = 0,3 el peor caso sano (e = 0,9) da ~0,011; con el paso 3× largo, ~0,13.
    static final double TOL_ALTA = 0.03, TOL_BAJA = 0.015;
    static final double V2_MAX = 1.0e6;                  // (1000 UA/año)²: más allá, el estado es absurdo
    static final float M_VIGILADA = 0.4f * Universo.ME;     // el escombro menor no se vigila: su paso es holgado a propósito
    static final int CALMA_BASE = 60, CALMA_MAX = 960;   // fotos en calma antes de subir el factor
    static final double G = Universo.G, EPS = Universo.EPS;

    /** Ids de cuerpos con estado imposible: el hilo de simulación los retira antes del siguiente cálculo. */
    final ConcurrentLinkedQueue<Integer> invalidos = new ConcurrentLinkedQueue<>();
    private volatile float factor = 1f;
    private volatile boolean listo;
    private volatile Thread hilo;
    /** Peor cambio relativo de energía orbital visto en la última comparación (para depurar). */
    public volatile float error;

    // foto (la escribe el hilo de simulación solo cuando listo == false; la lee el guardián solo cuando listo == true)
    private int n, ne, evento;
    private long seq, seqSim;
    private int[] id = new int[0];
    private float[] x = new float[0], y = new float[0], z = new float[0];
    private float[] vx = new float[0], vy = new float[0], vz = new float[0], m = new float[0];

    // memoria del guardián (solo su hilo)
    private int prevN = 0, prevEvento = -1, calma = 0, espera = CALMA_BASE;
    private long prevSeq = -1;
    private int[] pId = new int[0];
    private double[] eA = new double[0], qA = new double[0], eB = new double[0], qB = new double[0];
    private double oEps, oQ;

    /** Factor (FACTOR_MIN..1) por el que el hilo de simulación debe multiplicar su paso máximo. */
    public float factor() { return factor; }

    public synchronized void iniciar() {
        if (hilo != null && hilo.isAlive()) return;
        listo = false; prevN = 0;
        Thread t = new Thread(this, "adeus-guardian");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        hilo = t;
        t.start();
    }

    public synchronized void detener() {
        Thread t = hilo;
        hilo = null;
        if (t != null) LockSupport.unpark(t);
    }

    /** Hilo de simulación: copia el estado si el guardián está libre (cuesta O(n)); si no, lo salta. */
    void ofrecer(int n, int ne, Body[] B, float[] X, float[] Y, float[] Z,
                 float[] VX, float[] VY, float[] VZ, float[] M, int evento) {
        seqSim++;
        Thread t = hilo;
        if (listo || t == null) return;
        if (id.length < n) {
            int c = n + 64;
            id = new int[c]; x = new float[c]; y = new float[c]; z = new float[c];
            vx = new float[c]; vy = new float[c]; vz = new float[c]; m = new float[c];
        }
        for (int i = 0; i < n; i++) {
            id[i] = B[i].id;
            x[i] = X[i]; y[i] = Y[i]; z[i] = Z[i];
            vx[i] = VX[i]; vy[i] = VY[i]; vz[i] = VZ[i]; m[i] = M[i];
        }
        this.n = n; this.ne = ne; this.evento = evento; this.seq = seqSim;
        listo = true;
        LockSupport.unpark(t);
    }

    @Override public void run() {
        while (hilo == Thread.currentThread()) {
            if (!listo) { LockSupport.park(this); continue; }
            try {
                long tg = System.nanoTime();
                revisar();
                Depur.GUARDIAN.add(System.nanoTime() - tg);
            } catch (Throwable t) {
                System.err.println("adeus-guardian: " + t);
                prevN = 0;
            }
            listo = false;
        }
    }

    private static boolean ok(double v) { return v - v == 0.0; }          // falso para NaN e infinitos

    /** Energía específica (con el suavizado de las fuerzas) y pericentro q ≥ rMin de la órbita relativa. */
    private void orbita(double rx, double ry, double rz, double wx, double wy, double wz, double mu, double rMin) {
        double r = Math.sqrt(rx * rx + ry * ry + rz * rz + EPS);
        double v2 = wx * wx + wy * wy + wz * wz;
        double hx = ry * wz - rz * wy, hy = rz * wx - rx * wz, hz = rx * wy - ry * wx;
        double h2 = hx * hx + hy * hy + hz * hz;
        double en = 0.5 * v2 - mu / r;
        double q = r;
        if (en < 0.0) {
            double a = -mu / (2.0 * en);
            double e2 = 1.0 + 2.0 * en * h2 / (mu * mu);
            double e = e2 > 0.0 ? Math.sqrt(e2) : 0.0;
            q = Math.min(r, a * (1.0 - e));
        }
        if (!(q > rMin)) q = rMin;
        oEps = en; oQ = q;
    }

    private static double escala(double mu, double q) { return mu / Math.sqrt(q * q + EPS); }

    private void revisar() {
        final int n = this.n, ne = this.ne;
        double ms = 0, cx = 0, cy = 0, cz = 0, cvx = 0, cvy = 0, cvz = 0;
        for (int i = 0; i < ne; i++) {
            double mm = m[i];
            ms += mm; cx += x[i] * mm; cy += y[i] * mm; cz += z[i] * mm;
            cvx += vx[i] * mm; cvy += vy[i] * mm; cvz += vz[i] * mm;
        }
        if (!(ms > 0.0) || !ok(cx + cy + cz + cvx + cvy + cvz)) { prevN = 0; return; }
        cx /= ms; cy /= ms; cz /= ms; cvx /= ms; cvy /= ms; cvz /= ms;

        // 1) estados imposibles
        boolean hubo = false;
        for (int i = ne; i < n; i++) {
            double dvx = vx[i] - cvx, dvy = vy[i] - cvy, dvz = vz[i] - cvz;
            double v2 = dvx * dvx + dvy * dvy + dvz * dvz;
            if (!(m[i] > 0f) || !ok(x[i] + y[i] + z[i] + v2) || v2 > V2_MAX) { invalidos.offer(id[i]); hubo = true; }
        }
        if (hubo) { prevN = 0; return; }

        // 2) calidad de la integración
        if (eA.length < n) {
            int c = n + 64;
            eA = new double[c]; qA = new double[c]; eB = new double[c]; qB = new double[c];
        }
        boolean comparable = prevN == n && prevSeq + 1 == seq && prevEvento == evento;
        if (comparable) for (int i = 0; i < n; i++) if (pId[i] != id[i]) { comparable = false; break; }

        double ext = 0.0;                                  // 2 × distancia máxima de una estrella al baricentro
        for (int i = 0; i < ne; i++) {
            double dx = x[i] - cx, dy = y[i] - cy, dz = z[i] - cz;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > ext) ext = d;
        }
        ext *= 2.0;
        final double rMin = Sys.rcolEstrella(m[0]);
        final double mu = G * ms;
        double peor = 0.0;

        eB[0] = Double.NaN;
        if (ne >= 2) {
            double muP = G * ((double) m[0] + m[1]);
            orbita(x[1] - x[0], y[1] - y[0], z[1] - z[0], vx[1] - vx[0], vy[1] - vy[0], vz[1] - vz[0], muP, rMin);
            eB[0] = oEps; qB[0] = oQ;
            if (comparable && ok(eA[0]) && ok(oEps)) {
                double d = Math.abs(oEps - eA[0]) / escala(muP, Math.min(oQ, qA[0]));
                if (d > peor) peor = d;
            }
        }
        for (int i = ne; i < n; i++) {
            double rx = x[i] - cx, ry = y[i] - cy, rz = z[i] - cz;
            orbita(rx, ry, rz, vx[i] - cvx, vy[i] - cvy, vz[i] - cvz, mu, rMin);
            if (m[i] < M_VIGILADA || (ext > 0.0 && rx * rx + ry * ry + rz * rz < 25.0 * ext * ext)) { eB[i] = Double.NaN; continue; }   // junto a una binaria la energía osculadora oscila de verdad
            eB[i] = oEps; qB[i] = oQ;
            if (comparable && ok(eA[i]) && ok(oEps)) {
                double d = Math.abs(oEps - eA[i]) / escala(mu, Math.min(oQ, qA[i]));
                if (d > peor) peor = d;
            }
        }

        if (comparable) {
            error = (float) peor;
            float f = factor;
            if (!(peor <= TOL_ALTA)) {                                   // también si es NaN
                f = Math.max(FACTOR_MIN, f * (peor > 10.0 * TOL_ALTA ? 0.4f : 0.7f));
                calma = 0;
                espera = Math.min(CALMA_MAX, espera * 2);
            } else if (peor < TOL_BAJA) {
                if (f < 1f && ++calma >= espera) {
                    f = Math.min(1f, f * 1.15f);
                    calma = 0;
                    if (f >= 1f) espera = CALMA_BASE;
                }
            } else {
                calma = 0;
            }
            factor = f;
        }

        // memoria para la próxima foto
        if (pId.length < n) pId = new int[n + 64];
        System.arraycopy(id, 0, pId, 0, n);
        prevN = n; prevSeq = seq; prevEvento = evento;
        double[] t1 = eA; eA = eB; eB = t1;
        double[] t2 = qA; qA = qB; qB = t2;
    }
}
