package com.lexus2026.adeux.logica;

import java.util.Random;

/** Generador de nombres pronunciables para galaxias, estrellas y agujeros negros. */
public final class Nombres {
    private Nombres() {}

    static final String[] ONS = "b c d f g k l m n p r s t v x z".split(" ");
    static final String[] NUC = "a e i o u ae ai ar el en ia io or ou ul yn".split(" ");
    static final String[] SIL = new String[256];
    static {
        for (int i = 0; i < ONS.length; i++) for (int j = 0; j < NUC.length; j++) SIL[i * NUC.length + j] = ONS[i] + NUC[j];
    }
    static final String[] FIN = {"", "n", "r", "s", "x", "th", "m", "l"};
    static final String[] GRIEGAS = {"Alfa", "Beta", "Gamma", "Delta", "Épsilon", "Zeta", "Eta", "Theta", "Iota", "Kappa", "Lambda", "Sigma", "Omega"};
    static final String[] CONST = {"Cygni", "Draconis", "Lyrae", "Orionis", "Aquilae", "Pavonis", "Tauri", "Ceti", "Eridani", "Carinae",
            "Vulpeculae", "Hydrae", "Centauri", "Serpentis", "Lupi", "Corvi", "Fornacis", "Velorum"};
    public static String palabra(Random r) {
        int m = 2 + r.nextInt(3);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < m; i++) sb.append(SIL[r.nextInt(SIL.length)]);
        sb.append(FIN[r.nextInt(FIN.length)]);
        String t = sb.toString();
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** Nombre de estrella: "Kelvora", "Tauren Prime", "Sigma Lyrae" o "Marduk-417". */
    public static String estrella(Random r) {
        int k = r.nextInt(10);
        if (k < 5) return palabra(r);
        if (k < 7) return GRIEGAS[r.nextInt(GRIEGAS.length)] + " " + CONST[r.nextInt(CONST.length)];
        if (k < 9) return palabra(r) + " " + (r.nextBoolean() ? "Prime" : "Menor");
        return palabra(r) + "-" + (100 + r.nextInt(900));
    }

    // ------------------------------------------------------------------ galaxias: designaciones de catálogo
    // Se arman como las reales: catálogo + número (NGC 4594, UGC 2885, PGC 3084612), campo y número (ESO 137-021, MCG +05-30-021),
    // o por coordenadas ecuatoriales (2MASX J12345678+1234567, SDSS J123456.78+123456.7). Los pares que se orbitan llevan
    // número de Arp y componentes A/B; los grupos compactos, número de Hickson (HCG) y letras.

    /** Designación para una galaxia suelta, sin sitio ni vecinas (galaxias colocadas a mano). */
    public static String galaxia(int indice, Random r) {
        return galaxia(r, r.nextInt(5), 0, 0, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, (r.nextFloat() - 0.5f) * 0.3f);
    }

    /**
     * Nombre de una galaxia. tipo: 0 espiral, 1 barrada, 2 elíptica, 3 lenticular, 4 irregular. sitio: 0 aislada, 1 par, 2 grupo.
     * idx: posición dentro del sitio (A, B, C…). (x, y, z): centro del sitio, para las designaciones por coordenadas.
     */
    public static String galaxia(Random r, int tipo, int sitio, int idx, float x, float y, float z) {
        String base;
        if (sitio == 0 && r.nextInt(100) < 30) base = palabra(r);
        else if (sitio == 2) base = "HCG " + (1 + r.nextInt(100));
        else if (sitio == 1 && r.nextBoolean()) base = "Arp " + (1 + r.nextInt(338));
        else base = catalogo(r, tipo, x, y, z);
        return sitio == 0 ? base : base + " " + (char) ('A' + idx);
    }

    private static String catalogo(Random r, int tipo, float x, float y, float z) {
        int k = r.nextInt(100);
        switch (tipo) {
            case 2:   // elíptica
                if (k < 30) return "NGC " + (1 + r.nextInt(7840));
                if (k < 45) return "IC " + (1 + r.nextInt(5386));
                if (k < 60) return pgc(r);
                if (k < 78) return coord2mass(r, x, y, z);
                return coordSdss(r, x, y, z);
            case 3:   // lenticular
                if (k < 35) return "NGC " + (1 + r.nextInt(7840));
                if (k < 50) return "IC " + (1 + r.nextInt(5386));
                if (k < 60) return "UGC " + (1 + r.nextInt(12939));
                if (k < 75) return pgc(r);
                if (k < 90) return coord2mass(r, x, y, z);
                return eso(r);
            case 4:   // irregular / enana
                if (k < 28) return "DDO " + (1 + r.nextInt(240));
                if (k < 52) return "UGCA " + (1 + r.nextInt(450));
                if (k < 70) return "KK " + (1 + r.nextInt(250));
                if (k < 88) return pgc(r);
                return coord2mass(r, x, y, z);
            default:  // espiral y barrada
                if (k < 25) return "NGC " + (1 + r.nextInt(7840));
                if (k < 40) return "UGC " + (1 + r.nextInt(12939));
                if (k < 52) return eso(r);
                if (k < 62) return mcg(r);
                if (k < 72) return "IC " + (1 + r.nextInt(5386));
                if (k < 82) return pgc(r);
                if (k < 92) return coord2mass(r, x, y, z);
                return coordSdss(r, x, y, z);
        }
    }

    private static String pgc(Random r) { return "PGC " + (1000 + r.nextInt(70000000)); }

    private static String eso(Random r) { return "ESO " + (1 + r.nextInt(605)) + "-" + String.format(java.util.Locale.US, "%03d", 1 + r.nextInt(999)); }

    private static String mcg(Random r) {
        return String.format(java.util.Locale.US, "MCG %s%02d-%02d-%03d", r.nextBoolean() ? "+" : "-", 1 + r.nextInt(12), 1 + r.nextInt(60), 1 + r.nextInt(999));
    }

    /** {horas, min, seg, signo, grados, min, seg} de la ascensión recta y declinación de una dirección. */
    private static double[] radec(float x, float y, float z) {
        double ra = Math.atan2(y, x); if (ra < 0) ra += 2 * Math.PI;
        double dec = Math.atan2(z, Math.sqrt((double) x * x + (double) y * y) + 1e-9);
        double h = ra * 12.0 / Math.PI;
        int hh = (int) h; double mm = (h - hh) * 60; int mi = (int) mm; double ss = (mm - mi) * 60;
        double d = Math.abs(Math.toDegrees(dec));
        int dd = (int) d; double dm = (d - dd) * 60; int dmi = (int) dm; double ds = (dm - dmi) * 60;
        return new double[]{hh, mi, ss, dec < 0 ? -1 : 1, dd, dmi, ds};
    }

    private static String coord2mass(Random r, float x, float y, float z) {
        double[] c = radec(x + 1e-3f * r.nextFloat(), y + 1e-3f * r.nextFloat(), z);
        return String.format(java.util.Locale.US, "2MASX J%02d%02d%04d%s%02d%02d%03d", (int) c[0], (int) c[1], Math.min(9999, (int) (c[2] * 100)),
                c[3] < 0 ? "-" : "+", (int) c[4], (int) c[5], Math.min(999, (int) (c[6] * 10)));
    }

    private static String coordSdss(Random r, float x, float y, float z) {
        double[] c = radec(x + 1e-3f * r.nextFloat(), y + 1e-3f * r.nextFloat(), z);
        return String.format(java.util.Locale.US, "SDSS J%02d%02d%05.2f%s%02d%02d%04.1f", (int) c[0], (int) c[1], Math.min(59.99, c[2]),
                c[3] < 0 ? "-" : "+", (int) c[4], (int) c[5], Math.min(59.9, c[6]));
    }

    public static String agujeroNegro(Random r) { return palabra(r) + " (agujero negro)"; }
}
