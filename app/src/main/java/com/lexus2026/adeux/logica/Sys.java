package com.lexus2026.adeux.logica;

import java.util.ArrayList;

/** Sistema solar: una o dos estrellas (siempre al principio de la lista) y sus cuerpos. */
public class Sys {
    public int id;
    public String nombre = "";
    public float ux, uy;       // posición en el universo (plano x-y)
    public float uz;           // altura sobre el plano del universo (3D)
    public double vidaClave = -2;
    public byte vidaMejor;
    public int vidaMid = -1;
    public String vidaMnom = "";
    public double tVida = -1;  // año hasta el que la vida de este sistema está al día (-1 = sin fijar)
    public double tVisita = -1; // año en que el jugador salió por última vez de este sistema (-1 = nunca)
    public boolean tocado;     // visitado o editado: su estado completo se guarda en disco
    public double tSync = -1;  // año del universo hasta el que este sistema está al día (-1 = sin fijar)
    public int gal = -1;       // id de la galaxia a la que pertenece (-1 = ninguna)
    public float temp = 5772f; // temperatura de la estrella principal (K), para el color
    public float zMet = -1f, zhg = -1f;
    public float spin = 0.3f;
    public int contador;       // para nombrar planetas (b, c, d...)
    public ArrayList<Body> cuerpos = new ArrayList<>();
    /** Reserva de polvo y gas del disco por anillos: {rIn, ro, sólidos[NB], gas[NB]} (null en partidas antiguas). */
    public float[] polvo;

    public int nEstrellas() {
        int n = 0;
        for (Body b : cuerpos) if (b.star) n++; else break;
        return n;
    }

    public Body estrella() { return cuerpos.get(0); }

    public static float lumDe(Body st) {
        float l = lumTipo(st.tipoEst, st.m, st.temp > 0 ? st.temp : 5772f);
        return st.tipoEst == 0 ? l * st.gig * st.gig : l;      // una gigante brilla por su tamaño
    }

    /** Luminosidad (soles) según el tipo de objeto: 0 estrella, 1 enana blanca, 2 púlsar, 3 agujero negro. */
    public static float lumTipo(int tipo, float m, float t) {
        switch (tipo) {
            case 1: return 1.3e-3f * (float) Math.pow(Math.max(t, 3000f) / 10000f, 4) * (float) Math.pow(Math.max(m, 0.17f), -0.67);
            case 2: return 1.0e-5f;
            case 3: return 0f;
            default: return (float) (Math.pow(m, 1.6) * Math.pow(t / 5772f, 4));
        }
    }

    /** Temperatura típica de una estrella de secuencia principal de masa m (K). */
    public static float tempMS(float m) {
        return Math.max(2000f, Math.min(60000f, 5772f * (float) Math.pow(Math.max(m, 0.01f), 0.505)));
    }

    /** Radio real aproximado (UA). */
    public static float radioUA(int tipo, float m) {
        switch (tipo) {
            case 1: return 4.2e-5f * (float) Math.cbrt(1f / Math.max(m, 0.17f));   // como la Tierra
            case 2: return 6.7e-8f;                                                 // ~10 km
            case 3: return 1.97e-8f * m;                                            // radio de Schwarzschild
            default: return 0.00465f * radioEstrella(m);
        }
    }

    /** Tamaño del símbolo cuando se ve el sistema entero (UA, solo visual). */
    public static float radioApp(int tipo, float m) {
        switch (tipo) {
            case 1: return 0.05f;
            case 2: return 0.04f;
            case 3: return 0.05f + 0.012f * (float) Math.cbrt(m);
            default: return 0.07f + 0.045f * Math.min(radioEstrella(m), 8f);
        }
    }

    /** Luminosidad total en soles. */
    public float lum() {
        float total = 0;
        for (Body b : cuerpos) { if (!b.star) break; total += lumDe(b); }
        return total;
    }

    /** Temperatura efectiva media de las estrellas, ponderada por luminosidad (K). */
    public float tefEstelar() {
        float lt = 0, acc = 0;
        for (Body b : cuerpos) {
            if (!b.star) break;
            float l = lumDe(b), t = b.temp > 0 ? b.temp : 5772f;
            lt += l; acc += l * t;
        }
        return lt > 0 ? acc / lt : 5772f;
    }

    /**
     * Zona habitable conservadora (Kopparapu et al. 2013): {borde interno, borde externo} en UA.
     * Interno = invernadero descontrolado; externo = invernadero máximo. Válida para 2600-7200 K.
     */
    public static float[] zonaHabitable(float lum, float teffK) {
        double t = Math.max(2600.0, Math.min(7200.0, teffK)) - 5780.0;
        double sIn  = 1.107 + t * (1.332e-4 + t * (1.580e-8 + t * (-8.308e-12 + t * -1.931e-15)));
        double sOut = 0.356 + t * (6.171e-5 + t * (1.698e-9 + t * (-3.198e-12 + t * -5.575e-16)));
        return new float[]{(float) Math.sqrt(lum / sIn), (float) Math.sqrt(lum / sOut)};
    }

    /** Masa total de las estrellas. */
    public float masaEstelar() {
        float m = 0;
        for (Body b : cuerpos) { if (!b.star) break; m += b.m; }
        return m;
    }

    /** Baricentro de las estrellas: {x, y, z, vx, vz}. */
    public float[] cm() {
        float mt = 0, x = 0, y = 0, z = 0, vx = 0, vz = 0;
        for (Body b : cuerpos) {
            if (!b.star) break;
            mt += b.m; x += b.x * b.m; y += b.y * b.m; z += b.z * b.m; vx += b.vx * b.m; vz += b.vz * b.m;
        }
        if (mt <= 0) return new float[5];
        return new float[]{x / mt, y / mt, z / mt, vx / mt, vz / mt};
    }

    public static float radioEstrella(float m) { return (float) Math.pow(m, 0.8); }
    /**
     * Radio de absorción NUMÉRICO de una estrella (UA): lo más cerca que una órbita todavía se integra bien con el paso
     * mínimo (~0,02 años de período ≈ 21 pasos de DT_MIN ≈ 0,074·∛M UA). No es el radio físico (el del Sol es 0,0047 UA):
     * escala con la masa para que las enanas rojas no se traguen planetas en su zona habitable.
     */
    public static float rcolEstrella(float m) { return 0.0737f * (float) Math.cbrt(Math.max(m, 0.01f)); }
}
