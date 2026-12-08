package com.lexus2026.adeux.logica;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

final class Calculo implements Runnable {
    private final Universo uni;
    private final LinkedBlockingQueue<Body> cola = new LinkedBlockingQueue<>();
    private volatile VidaSim vida;
    private volatile boolean corre = true;
    private Thread hilo;

    Calculo(Universo uni) { this.uni = uni; }

    void enlazar(VidaSim v) { vida = v; }

    void iniciar() {
        hilo = new Thread(this, "adeus-calc");
        hilo.setDaemon(true);
        hilo.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        hilo.start();
    }

    void detener() {
        corre = false;
        Thread h = hilo;
        if (h != null) h.interrupt();
    }

    void pedir(Body b) {
        if (b == null || b.star || b.life == null) return;
        if (b.reservarCalculo()) cola.add(b);
    }

    @Override public void run() {
        while (corre) {
            Body b = null;
            try {
                long dv = Depur.ini(Depur.CALC_VUELTA);
                b = cola.poll(100, TimeUnit.MILLISECONDS);
                if (b != null) {
                    long td = Depur.ini(Depur.CALC_DEUDA);
                    try {
                        Sys s = uni.activo;
                        if (s != null && s.cuerpos.contains(b)) uni.resolverDeuda(s, b);
                        else b.deudaTomar();
                    } finally {
                        b.liberarCalculo();
                        Depur.fin(Depur.CALC_DEUDA, td);
                    }
                    VidaSim v = vida;
                    if (v != null) v.refrescar(b);
                }
                Depur.fin(Depur.CALC_VUELTA, dv);
            } catch (InterruptedException ie) {
                return;
            } catch (Throwable t) {
                if (b != null) b.liberarCalculo();
                Depur.limpiarGrupo(Depur.G_CALC);
                System.err.println("adeus-calc: " + t);
                t.printStackTrace();
                try { Thread.sleep(50); } catch (InterruptedException ie) { return; }
            }
        }
    }
}
