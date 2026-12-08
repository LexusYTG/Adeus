package com.lexus2026.adeux.logica;

import java.util.Random;

final class VidaSim implements Runnable {
    static final double MAX_VUELTA = 1.0;
    static final double UMBRAL_DEUDA = 2.0;
    static final int HZ = 5;
    static final long PERIODO_NS = 1_000_000_000L / HZ;
    private long ultimaAct = 0;

    private final Universo uni;
    private final Calculo calc;
    private final Object lock = new Object();
    private Body cuerpo;
    private Life.Env entorno;
    private double pend;
    private double aniosPend;
    private PlanetV baseP;
    private Life baseL;
    private Life.Env baseE;
    private boolean baseNueva;
    private volatile PlanetV plan;
    private volatile boolean corre = true;
    private final Random rnd = new Random();
    private Thread hilo;

    VidaSim(Universo uni, Calculo calc) { this.uni = uni; this.calc = calc; }

    void iniciar() {
        hilo = new Thread(this, "adeus-vida");
        hilo.setDaemon(true);
        hilo.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        hilo.start();
    }

    void detener() {
        corre = false;
        Thread h = hilo;
        if (h != null) h.interrupt();
    }

    PlanetV plan() { return plan; }

    void alimentar(Body b, Life.Env e, float myr) {
        synchronized (lock) {
            if (cuerpo != b) pend = 0.0;
            cuerpo = b; entorno = e; pend += myr;
        }
    }

    void tiempo(float anios) {
        synchronized (lock) { aniosPend += anios; }
    }

    void limpiar() {
        synchronized (lock) { baseP = null; baseL = null; baseE = null; baseNueva = false; plan = null; cuerpo = null; entorno = null; pend = 0.0; }
    }

    void base(PlanetV p, Life l, Life.Env e) {
        synchronized (lock) {
            baseP = p; baseL = l; baseE = e;
            baseNueva = l != null;
            if (l == null) plan = p;
        }
    }

    void refrescar(Body b) {
        synchronized (lock) {
            if (baseL != null && baseL == b.life) baseNueva = true;
        }
    }

    @Override public void run() {
        while (corre) {
            try {
                long dv = Depur.ini(Depur.VIDA_VUELTA);
                boolean hizo = false;
                Body cb = null; Life.Env ce = null; double dt = 0.0, anios = 0.0;
                long ahora = System.nanoTime();
                if (ahora - ultimaAct >= PERIODO_NS) {
                    synchronized (lock) {
                        cb = cuerpo; ce = entorno;
                        if (cb != null && !cb.calculando()) { dt = pend; pend = 0.0; }
                        anios = aniosPend; aniosPend = 0.0;
                    }
                    ultimaAct = ahora;
                }
                if (anios > 0.0) {
                    uni.procesarBrotes();
                    uni.eventosVida((float) anios);
                    hizo = true;
                } else if (!uni.brotesPend.isEmpty()) {
                    uni.procesarBrotes();
                    hizo = true;
                }
                PlanetV b = null; Life l = null; Life.Env e = null;
                synchronized (lock) {
                    if (baseNueva) { b = baseP; l = baseL; e = baseE; baseNueva = false; }
                }
                if (b != null && l != null) {
                    long tpl = Depur.ini(Depur.VIDA_PLANETA);
                    PlanetV p = completar(b, l, e);
                    Depur.fin(Depur.VIDA_PLANETA, tpl);
                    synchronized (lock) { if (baseP != null && baseP.id == b.id) plan = p; }
                    hizo = true;
                }
                if (cb != null && cb.life != null && dt > 0.0) {
                    double d = Math.min(dt, MAX_VUELTA);
                    if (dt > d) {
                        cb.deudaSuma(dt - d);
                        if (cb.deuda > UMBRAL_DEUDA) calc.pedir(cb);
                    }
                    Depur.vidasN = 1; Depur.vidaPaso = (float) d;
                    Life vi = cb.life;
                    long tl = Depur.ini(Depur.VIDA_LIFE);
                    vi.avanzar((float) d, ce, new Random(rnd.nextLong()));
                    Depur.fin(Depur.VIDA_LIFE, tl);
                    Depur.vidaLife(0, vi.edad, vi.nivel, vi.sp.size(), System.nanoTime() - tl);
                    if (vi.extinta()) vi.nivel = 0;
                    hizo = true;
                    synchronized (lock) { if (baseL != null) baseNueva = true; }
                } else if (cb == null) {
                    Depur.vidasN = 0;
                }
                Depur.vidaPend = cb != null ? (float) cb.deuda : 0f;
                Depur.fin(Depur.VIDA_VUELTA, dv);
                Thread.sleep(hizo ? 1 : 6);
            } catch (InterruptedException ie) {
                return;
            } catch (Throwable t) {
                Depur.limpiarGrupo(Depur.G_VIDA);
                System.err.println("adeus-vida: " + t);
                t.printStackTrace();
                try { Thread.sleep(50); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private static PlanetV completar(PlanetV b, Life l, Life.Env e) {
        PlanetV p = b.copia();
        p.hayVida = !l.extinta(); p.edadVida = l.edad; p.vidaNivel = l.extinta() ? 0 : l.nivel;
        if (p.hayVida) {
            Life.Capas c = new Life.Capas();
            l.capas(c, e);
            p.plank = c.plank; p.bent = c.bent; p.flora = c.flora; p.fauna = c.fauna; p.micro = c.micro; p.hue = c.hue;
            p.sess = c.sess; p.lin = c.lin;
            p.esp = l.especies(e);
            p.civ = l.civLineas();
            p.asent = l.asentamientos(e);
        }
        p.o2 = l.o2;
        float[] rs = l.reservas();
        p.co2 = rs[0]; p.nutMar = rs[1]; p.nutTierra = rs[2]; p.detritos = rs[3];
        p.vidaTxt = Sim.textoVida(l, p.gaseoso);
        return p;
    }
}
