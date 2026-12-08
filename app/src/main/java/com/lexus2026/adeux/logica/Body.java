package com.lexus2026.adeux.logica;

import java.util.ArrayList;

/**
 * Cuerpo del universo: estrella, planeta, escombro o gas. Unidades: masa solar, UA, años.
 * Esta clase pertenece al hilo de simulación: el render nunca la toca (usa Snap/PlanetV).
 */
public class Body {
    public int id;
    public boolean star, dead;
    /** Solo estrellas: 0 secuencia principal, 1 enana blanca, 2 estrella de neutrones (púlsar), 3 agujero negro. */
    public byte tipoEst;
    /** Solo estrellas: años desde su formación (o desde que se volvió remanente) y factor de radio de gigante (1 = secuencia principal). */
    public double edad;
    public float gig = 1f;
    public float temp0;
    public float obl = -1f, clMedia, clHielo;
    public float[] clT;
    public long clKey = Long.MIN_VALUE;
    public float x, y, z, vx, vy, vz;
    public float m, gas;                 // masa total y masa de gas
    public float temp;                   // solo estrellas (K)
    public String name = "";             // vacío = aún no es planeta
    public float water;                  // 0..1 fracción de superficie cubierta
    public float atm;                    // inventario de volátiles (Tierra ~ 1)
    public float seed;
    public ArrayList<float[]> craters = new ArrayList<>(); // u, v, tamaño (impactos del jugador)

    // terreno (se regenera de la semilla, no se guarda)
    public float[] hgt, hs, crat;

    // La vida NO es un número: es un ecosistema simulado (null = estéril)
    public Life life;
    public double vidaDesde = -1;
    /** Myr de vida que ya transcurrieron pero todavía no se simularon (se van consumiendo en segundo plano). */
    public volatile double deuda;
    private boolean enCalculo;

    public synchronized void deudaSuma(double d) { if (d > 0.0) deuda += d; }

    public synchronized double deudaTomar() { double d = deuda; deuda = 0.0; return d; }

    public synchronized boolean reservarCalculo() {
        if (enCalculo) return false;
        enCalculo = true;
        return true;
    }

    public synchronized void liberarCalculo() { enCalculo = false; }

    public synchronized boolean calculando() { return enCalculo; }

    // luna: gira sobre rieles (kepleriana) alrededor de su anfitrión; host = id del anfitrión o -1
    public int host = -1;
    public float lunaA, lunaFase, lunaIncl;   // semieje (UA), fase (rad), inclinación (rad)

    public float me() { return m / Universo.ME; }
    public float gasFrac() { return m > 0 ? gas / m : 0; }
}
