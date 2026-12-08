package com.lexus2026.adeux.logica;

import java.util.Random;

/**
 * Una galaxia. Es PROCEDURAL: toda su forma (tipo, brazos, barra, elipticidad, radio, núcleo, rotación) sale de una
 * única semilla int, así que no hace falta guardar nada más que esa semilla y la posición. Los sistemas estelares de
 * su interior solo existen mientras te acercas a ella (ver Sim.gestionarGalaxias).
 * Las galaxias del campo cósmico (ver Cosmos) pueden orbitarse entre sí: su centro se calcula con actualizar(t).
 */
public class Galaxia {
    public static final byte ESPIRAL = 0, BARRADA = 1, ELIPTICA = 2, LENTICULAR = 3, IRREGULAR = 4;
    public static final float RADIO = 700f;
    public static final float F_NUCLEO = 0.09f;        // radio del bulbo / radio del disco (valor por defecto)
    /** Las galaxias del campo cósmico tienen id >= BASE_PROC; las colocadas a mano, ids pequeños. */
    public static final int BASE_PROC = 1 << 30;
    static final float TAU = 6.2831855f;

    public int id;
    public String nombre = "";
    public float cx, cy, cz;       // centro actual en el universo (plano x-y, altura z)
    public float vc = 2.5e-6f;     // velocidad circular (unidades de universo por año): curva de rotación plana
    public float radio = RADIO;    // radio del disco (unidades de universo)

    // forma (todo derivado de la semilla)
    public int seed;
    public byte tipo = ESPIRAL;
    public float fNuc = F_NUCLEO;  // radio del bulbo / radio del disco
    public float fBulbo = 0.34f;   // fracción de estrellas del bulbo
    public byte brazos = 2;
    public float pitch = 5.4f;     // cuánto se enrollan los brazos
    public float fase, barra, orient, ecc;

    // órbita alrededor de un baricentro (pares y grupos). orbR = 0: quieta.
    public float ox, oy, orbR, orbFase, orbW;
    public byte grupo;             // 0 aislada, 1 par que se orbita, 2 grupo compacto
    public GalaxiaIO.Estr[] est;   // estrellas de esta galaxia abierta (parámetros de regeneración)
    public double tCrea;           // año del universo en que se generó por primera vez
    public final java.util.HashSet<Long> proc = new java.util.HashSet<>();   // semillas de las estrellas del campo estelar ya convertidas en sistema
    public boolean tocada;         // el jugador la visitó o tiene vida: se guarda en la partida

    private float[] cl;            // cúmulos de una irregular (x, y, sigma) × n

    public float radioNucleo() { return radio * fNuc; }

    public static boolean esProcedural(int id) { return id >= BASE_PROC; }

    public static Galaxia deSemilla(int seed, float cx, float cy, float cz) {
        Galaxia g = new Galaxia();
        g.forma(seed);
        g.cx = cx; g.cy = cy; g.cz = cz;
        return g;
    }

    /** Fija tipo y parámetros a partir de la semilla (determinista). */
    public void forma(int sd) {
        seed = sd; cl = null;
        Random r = new Random((sd * 0x9E3779B97F4A7C15L) ^ 0xA5F00DL);
        float u = r.nextFloat(), t1 = r.nextFloat();
        tipo = u < 0.38f ? ESPIRAL : u < 0.60f ? BARRADA : u < 0.77f ? ELIPTICA : u < 0.90f ? LENTICULAR : IRREGULAR;
        fase = r.nextFloat() * TAU; barra = r.nextFloat() * TAU; orient = r.nextFloat() * 3.14159f;
        ecc = 0f; brazos = 2;
        switch (tipo) {
            case ESPIRAL:
                radio = 500f + 650f * t1; brazos = (byte) (2 + (int) (r.nextFloat() * 2.99f)); pitch = 3.6f + 3f * r.nextFloat();
                fNuc = 0.06f + 0.07f * r.nextFloat(); fBulbo = 0.30f; vc = (2.0f + 1.0f * r.nextFloat()) * 1e-6f; break;
            case BARRADA:
                radio = 550f + 650f * t1; brazos = 2; pitch = 3.2f + 2.6f * r.nextFloat();
                fNuc = 0.07f + 0.05f * r.nextFloat(); fBulbo = 0.30f; vc = (2.0f + 0.8f * r.nextFloat()) * 1e-6f; break;
            case ELIPTICA:
                radio = 350f + 950f * t1 * t1; ecc = 0.7f * r.nextFloat();
                fNuc = 0.15f + 0.15f * r.nextFloat(); fBulbo = 0.80f; vc = (0.1f + 0.3f * r.nextFloat()) * 1e-6f; break;
            case LENTICULAR:
                radio = 450f + 600f * t1; fNuc = 0.12f + 0.10f * r.nextFloat(); fBulbo = 0.50f; vc = (1.5f + 0.8f * r.nextFloat()) * 1e-6f; break;
            default:
                radio = 250f + 300f * t1; fNuc = 0.05f; fBulbo = 0.10f; vc = (0.8f + 0.4f * r.nextFloat()) * 1e-6f; break;
        }
    }

    /** Aspecto de las partidas antiguas: todas eran espirales de dos brazos. */
    public void legado() {
        tipo = ESPIRAL; brazos = 2; pitch = 5.4f; fNuc = F_NUCLEO; fBulbo = 0.34f; ecc = 0f; cl = null;
    }

    /** Centro en el instante t (años): órbita circular alrededor del baricentro si la tiene. */
    public void actualizar(double t) {
        if (orbR <= 0f) return;
        double a = (orbFase + (double) orbW * t) % 6.283185307179586;
        cx = ox + orbR * (float) Math.cos(a); cy = oy + orbR * (float) Math.sin(a);
    }

    /** Giro diferencial acumulado a esa distancia del centro en el instante t. */
    public float giro(float rad, double t) {
        return (float) ((vc / Math.max(rad, 20f) * t) % 6.283185307179586);
    }

    public float velocidadPatron() { return vc / Math.max(0.55f * radio, 20f); }

    public float giro(float rad, double t, float[] o) {
        if (o != null && o.length > 4 && o[4] > 0.5f) return (float) ((velocidadPatron() * t) % 6.283185307179586);
        return giro(rad, t);
    }

    public float metal(float rad) {
        float x = Math.min(1.5f, rad / Math.max(radio, 1f));
        float feh;
        switch (tipo) {
            case ELIPTICA: feh = 0.15f - 0.55f * x; break;
            case LENTICULAR: feh = 0.20f - 0.60f * x; break;
            case IRREGULAR: feh = -0.55f - 0.15f * x; break;
            default: feh = 0.35f - 0.85f * x; break;
        }
        return (float) Math.pow(10.0, feh);
    }

    public float zonaHabitable(float rad) {
        float x = rad / Math.max(radio, 1f);
        float z = metal(rad);
        float centro = tipo == ELIPTICA ? 0.45f : 0.55f;
        float anillo = (float) Math.exp(-((x - centro) * (x - centro)) / (2f * 0.22f * 0.22f));
        float nucleo = Math.min(1f, x / (2.2f * Math.max(fNuc, 0.05f)));
        float metales = Math.min(1f, z / 0.5f);
        float exceso = z > 2.5f ? 2.5f / z : 1f;
        float irr = tipo == IRREGULAR ? 0.6f : 1f;
        return Math.max(0.05f, Math.min(1f, (0.15f + 0.85f * anillo) * nucleo * metales * exceso * irr));
    }

    public static float factorGigantes(float zRel) {
        return Math.max(0.05f, Math.min(2.5f, zRel * zRel));
    }

    public static float masaKroupa(float u, float mMin, float mMax) {
        final float[] lim = {0.01f, 0.08f, 0.5f, 1000f};
        final float[] al = {0.3f, 1.3f, 2.3f};
        float[] w = new float[3];
        float k = 1f;
        for (int i = 0; i < 3; i++) {
            if (i > 0) k *= (float) Math.pow(lim[i], al[i] - al[i - 1]);
            w[i] = k;
        }
        float[] a = new float[3], b = new float[3], mass = new float[3];
        float tot = 0f;
        for (int i = 0; i < 3; i++) {
            a[i] = Math.max(lim[i], mMin); b[i] = Math.min(lim[i + 1], mMax);
            if (b[i] <= a[i]) { mass[i] = 0f; continue; }
            float e = 1f - al[i];
            mass[i] = w[i] * ((float) Math.pow(b[i], e) - (float) Math.pow(a[i], e)) / e;
            tot += mass[i];
        }
        if (tot <= 0f) return Math.max(mMin, Math.min(mMax, 0.5f));
        float x = u * tot, acc = 0f;
        for (int i = 0; i < 3; i++) {
            if (mass[i] <= 0f) continue;
            if (x <= acc + mass[i] || i == 2) {
                float e = 1f - al[i];
                float f = Math.max(0f, Math.min(1f, (x - acc) / mass[i]));
                float pa = (float) Math.pow(a[i], e), pb = (float) Math.pow(b[i], e);
                return (float) Math.pow(pa + f * (pb - pa), 1.0 / e);
            }
            acc += mass[i];
        }
        return mMin;
    }

    public static void estrella(Random r, boolean vieja, boolean nucleo, float[] out) {
        float u = r.nextFloat();
        float pWd = nucleo ? 0.20f : (vieja ? 0.12f : 0.03f), pBh = nucleo ? 0.05f : 0.015f;
        if (u < pBh) { out[0] = 3f; out[1] = 6f + 24f * r.nextFloat(); out[2] = 1800f; return; }
        if (u < pBh + pWd) { out[0] = 1f; out[1] = 0.5f + 0.5f * r.nextFloat(); out[2] = 9000f + 8000f * r.nextFloat(); return; }
        float m = masaKroupa(r.nextFloat(), 0.1f, vieja ? 1.0f : 60f);
        out[0] = 0f; out[1] = m; out[2] = Sys.tempMS(m);
    }

    public Galaxia copia() {
        Galaxia g = new Galaxia();
        g.id = id; g.nombre = nombre; g.cx = cx; g.cy = cy; g.cz = cz; g.vc = vc; g.radio = radio;
        g.seed = seed; g.tipo = tipo; g.fNuc = fNuc; g.fBulbo = fBulbo; g.brazos = brazos; g.pitch = pitch;
        g.fase = fase; g.barra = barra; g.orient = orient; g.ecc = ecc;
        g.ox = ox; g.oy = oy; g.orbR = orbR; g.orbFase = orbFase; g.orbW = orbW; g.grupo = grupo; g.tocada = tocada;
        return g;
    }

    /**
     * Una estrella al azar con la forma de esta galaxia. o = {radio, ángulo, altura, color (0 azul … 1 cálido)}.
     * nucleo = true: bulbo; si no, disco (espirales y lenticulares), halo (elípticas) o grumos (irregulares).
     */
    public void punto(Random r, float[] o, boolean nucleo) {
        if (o.length > 4) o[4] = 0f;
        float R = radio, Rn = radioNucleo();
        if (nucleo) {
            float rad = Rn * 1.5f * Math.abs((float) r.nextGaussian()) * 0.75f;
            o[0] = rad; o[1] = r.nextFloat() * TAU;
            o[2] = (float) r.nextGaussian() * Rn * 0.45f * (1f - 0.3f * Math.min(rad / Rn, 1.5f));
            o[3] = 0.85f + 0.15f * r.nextFloat();
            return;
        }
        if (tipo == ELIPTICA) {
            float x = (float) r.nextGaussian() * R * 0.30f, y = (float) r.nextGaussian() * R * 0.30f * (1f - ecc);
            float c = (float) Math.cos(orient), s = (float) Math.sin(orient);
            float wx = x * c - y * s, wy = x * s + y * c;
            float rad = (float) Math.sqrt(wx * wx + wy * wy);
            if (rad > R) { float k = R * (0.6f + 0.4f * r.nextFloat()) / rad; wx *= k; wy *= k; rad = (float) Math.sqrt(wx * wx + wy * wy); }
            o[0] = rad; o[1] = (float) Math.atan2(wy, wx);
            o[2] = (float) r.nextGaussian() * R * 0.10f * (1f - 0.5f * ecc);
            o[3] = 0.65f + 0.30f * r.nextFloat();
            return;
        }
        if (tipo == IRREGULAR) {
            if (cl == null) {
                Random q = new Random(seed ^ 0x5DEECE66DL);
                int n = 3 + q.nextInt(4);
                cl = new float[n * 3];
                for (int i = 0; i < n; i++) {
                    float d = R * 0.55f * (float) Math.sqrt(q.nextFloat()), a = q.nextFloat() * TAU;
                    cl[i * 3] = d * (float) Math.cos(a); cl[i * 3 + 1] = d * (float) Math.sin(a); cl[i * 3 + 2] = R * (0.12f + 0.12f * q.nextFloat());
                }
            }
            int j = r.nextInt(cl.length / 3);
            float wx = cl[j * 3] + (float) r.nextGaussian() * cl[j * 3 + 2], wy = cl[j * 3 + 1] + (float) r.nextGaussian() * cl[j * 3 + 2];
            float rad = (float) Math.sqrt(wx * wx + wy * wy);
            if (rad > R) { float k = R * r.nextFloat() / rad; wx *= k; wy *= k; rad = (float) Math.sqrt(wx * wx + wy * wy); }
            o[0] = rad; o[1] = (float) Math.atan2(wy, wx);
            o[2] = (float) r.nextGaussian() * R * 0.04f;
            o[3] = 0.05f + 0.45f * r.nextFloat();
            return;
        }
        // disco: espiral, barrada o lenticular
        float f = r.nextFloat();
        float rad = Rn * 0.8f + (R - Rn * 0.8f) * (float) Math.sqrt(f);
        float z = (float) r.nextGaussian() * 6f * (1f - 0.7f * rad / R);
        float ang, col = 0.15f + 0.4f * r.nextFloat();
        float bl = R * 0.26f;
        if (tipo == BARRADA && r.nextFloat() < 0.35f) {                      // la barra central
            rad = bl * (0.15f + 0.85f * r.nextFloat());
            ang = barra + (r.nextBoolean() ? 0f : 3.14159f) + (float) r.nextGaussian() * 0.07f;
            col = 0.55f + 0.30f * r.nextFloat(); z *= 0.5f;
            if (o.length > 4) o[4] = 1f;
        } else if (tipo != LENTICULAR && r.nextFloat() < 0.72f) {            // 72 % de las del disco están en los brazos
            int k = r.nextInt(brazos);
            float base = tipo == BARRADA ? barra : fase;
            ang = base + (float) Math.log(1f + 2.2f * rad / R) * pitch + k * TAU / brazos + (float) r.nextGaussian() * 0.26f;
            if (o.length > 4) o[4] = 1f;
        } else {
            ang = r.nextFloat() * TAU;
            if (tipo == LENTICULAR) col = 0.55f + 0.25f * r.nextFloat();
        }
        o[0] = rad; o[1] = ang; o[2] = z; o[3] = col;
    }
}
