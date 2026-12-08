package com.lexus2026.adeux.logica;

import static com.lexus2026.adeux.logica.Util.*;

import java.util.ArrayList;

/**
 * Composición del aire y del suelo de un planeta. No es un estado guardado: se deriva del tipo de mundo,
 * su temperatura, su agua, su semilla y, para los gases, del estado real del ecosistema (O2 y CO2).
 */
final class Composicion {
    private Composicion() {}

    static final class Mezcla {
        final ArrayList<String> nom = new ArrayList<>();
        final ArrayList<Float> val = new ArrayList<>();

        void add(String n, float v) { if (v > 0f) { nom.add(n); val.add(v); } }

        /** Normaliza a 1, ordena de mayor a menor y agrupa lo que no llega al 1% en "Trazas". */
        void cerrar() {
            float tot = 0f;
            for (int i = 0; i < val.size(); i++) tot += val.get(i);
            if (tot <= 0f) return;
            for (int i = 0; i < nom.size(); i++) {
                int mx = i;
                for (int j = i + 1; j < nom.size(); j++) if (val.get(j) > val.get(mx)) mx = j;
                String tn = nom.get(i); nom.set(i, nom.get(mx)); nom.set(mx, tn);
                Float tv = val.get(i); val.set(i, val.get(mx)); val.set(mx, tv);
            }
            float trazas = 0f;
            for (int i = nom.size() - 1; i >= 0; i--) {
                if (nom.size() > 1 && val.get(i) / tot < 0.01f) { trazas += val.get(i); nom.remove(i); val.remove(i); }
            }
            if (trazas > 0f) { nom.add("Trazas"); val.add(trazas); }
            for (int i = 0; i < val.size(); i++) val.set(i, val.get(i) / tot);
        }

        String leyenda(int max) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < nom.size() && i < max; i++) {
                if (i > 0) sb.append("  ·  ");
                int pc = Math.round(val.get(i) * 100f);
                sb.append(nom.get(i)).append(' ').append(pc < 1 ? "<1" : String.valueOf(pc)).append('%');
            }
            return sb.toString();
        }
    }

    static float rnd(float seed, int k) {
        double x = Math.sin(seed * 12.9898 + k * 78.233) * 43758.5453;
        return (float) (x - Math.floor(x));
    }


    /** Mezcla de gases, o null si el mundo no tiene atmósfera. */
    static Mezcla atmosfera(PlanetV p) {
        int t = p.tipo;
        if (t == Universo.TIPO_SIN_ATM || (!p.gaseoso && p.atm < 0.08f && t != Universo.TIPO_GAS && t != Universo.TIPO_ENVOLTURA)) return null;
        float s1 = rnd(p.seed, 1), s2 = rnd(p.seed, 2);
        float co2 = p.co2 > 0f ? p.co2 : cl(0.25f + 0.3f * p.atm, 0.2f, 0.8f);
        Mezcla m = new Mezcla();
        if (t == Universo.TIPO_GAS) {
            m.add("H2", 0.83f); m.add("He", 0.15f + 0.02f * s1); m.add("CH4", 0.005f + 0.01f * s2); m.add("NH3", 0.001f + 0.003f * s1);
        } else if (t == Universo.TIPO_ENVOLTURA) {
            m.add("H2", 0.55f + 0.15f * s1); m.add("He", 0.12f); m.add("H2O", 0.08f + 0.08f * s2);
            m.add("CH4", 0.04f); m.add("N2", 0.05f + 0.05f * s2); m.add("CO2", 0.03f);
        } else if (t == Universo.TIPO_VENUS || t == Universo.TIPO_LAVA) {
            m.add("CO2", 0.90f + 0.05f * s1); m.add("N2", 0.03f + 0.03f * s2); m.add("SO2", 0.005f + 0.02f * s1);
            m.add("Ar", 0.002f); m.add("O2", p.o2 * 0.10f);
        } else if (t == Universo.TIPO_HELADO) {
            m.add("N2", 0.60f + 0.20f * s1); m.add("CH4", 0.05f + 0.15f * s2); m.add("CO2", 0.01f + 0.08f * co2);
            m.add("Ar", 0.01f); m.add("O2", p.o2 * 0.35f);
        } else {
            float o2 = 0.35f * p.o2;
            float c2 = 0.002f + 0.12f * co2 * co2;
            float h2o = cl((p.T - 255f) / 100f, 0f, 1f) * 0.03f * Math.min(1f, p.water * 2f);
            float ar = 0.004f + 0.01f * s1;
            float ch4 = p.o2 < 0.05f ? 0.002f + 0.01f * s2 : 0.0002f;
            float n2 = Math.max(0.05f, 1f - o2 - c2 - h2o - ar - ch4);
            m.add("N2", n2); m.add("O2", o2); m.add("CO2", c2); m.add("H2O", h2o); m.add("Ar", ar); m.add("CH4", ch4);
        }
        m.cerrar();
        return m;
    }

    /** Mezcla de materiales de la superficie, o null si no hay superficie sólida. */
    static Mezcla suelo(PlanetV p) {
        int t = p.tipo;
        if (t == Universo.TIPO_GAS || t == Universo.TIPO_ENVOLTURA) return null;
        float s1 = rnd(p.seed, 3), s2 = rnd(p.seed, 4);
        Mezcla m = new Mezcla();
        if (t == Universo.TIPO_HELADO) {
            m.add("Hielo de agua", 0.55f + 0.15f * s1); m.add("Silicatos", 0.30f); m.add("Hielos volátiles", 0.08f);
            m.add("Hierro", 0.03f + 0.03f * s2);
        } else if (t == Universo.TIPO_LAVA) {
            m.add("Silicatos fundidos", 0.50f); m.add("Magnesio y hierro", 0.30f);
            m.add("Azufre", 0.05f + 0.10f * s1); m.add("Óxidos de hierro", 0.05f);
        } else if (t == Universo.TIPO_VENUS) {
            m.add("Basalto", 0.55f); m.add("Sulfatos", 0.15f); m.add("Óxidos de hierro", 0.15f); m.add("Silicatos", 0.15f);
        } else if (t == Universo.TIPO_SIN_ATM) {
            m.add("Regolito silicato", 0.55f); m.add("Hierro y titanio", 0.20f + 0.10f * s1);
            m.add("Óxidos de hierro", 0.10f); m.add("Hielo atrapado", p.water * 0.20f);
        } else {
            m.add("Silicatos", 0.45f + 0.10f * s1); m.add("Basalto y magnesio", 0.25f);
            m.add("Óxidos de hierro", 0.08f + 0.10f * s2);
            m.add("Carbonatos", 0.03f + 0.10f * Math.max(0f, p.co2));
            m.add("Agua y hielo", p.water * 0.08f);
            m.add("Suelo orgánico", Math.max(0f, p.detritos) * 0.40f);
        }
        m.cerrar();
        return m;
    }

    /** Nutrientes medios del suelo (0..1), o -1 si no hay tierra firme que medir. Sin ecosistema es el nivel potencial. */
    static float nutrientes(PlanetV p) {
        if (p.tipo == Universo.TIPO_GAS || p.tipo == Universo.TIPO_ENVOLTURA) return -1f;
        if (p.nutTierra >= 0f) return p.nutTierra;
        return p.hayVida ? -1f : 0.5f;
    }

    static boolean potencial(PlanetV p) { return p.nutTierra < 0f; }

    static float[] color(String n) {
        switch (n) {
            case "N2": return new float[]{0.45f, 0.60f, 0.95f};
            case "O2": return new float[]{0.40f, 0.90f, 0.60f};
            case "CO2": return new float[]{0.90f, 0.55f, 0.35f};
            case "H2O": return new float[]{0.50f, 0.85f, 0.95f};
            case "CH4": return new float[]{0.75f, 0.60f, 0.90f};
            case "Ar": return new float[]{0.70f, 0.70f, 0.75f};
            case "H2": return new float[]{0.95f, 0.85f, 0.60f};
            case "He": return new float[]{0.95f, 0.70f, 0.80f};
            case "SO2": return new float[]{0.95f, 0.90f, 0.30f};
            case "NH3": return new float[]{0.60f, 0.90f, 0.80f};
            case "Silicatos": case "Silicatos fundidos": case "Regolito silicato": return new float[]{0.72f, 0.62f, 0.50f};
            case "Basalto": case "Basalto y magnesio": case "Magnesio y hierro": return new float[]{0.36f, 0.40f, 0.46f};
            case "Óxidos de hierro": return new float[]{0.76f, 0.35f, 0.25f};
            case "Hierro": case "Hierro y titanio": return new float[]{0.60f, 0.46f, 0.42f};
            case "Carbonatos": case "Sulfatos": return new float[]{0.86f, 0.82f, 0.70f};
            case "Hielo de agua": case "Agua y hielo": case "Hielo atrapado": return new float[]{0.80f, 0.92f, 1.00f};
            case "Hielos volátiles": return new float[]{0.65f, 0.80f, 0.95f};
            case "Azufre": return new float[]{0.95f, 0.88f, 0.30f};
            case "Suelo orgánico": return new float[]{0.40f, 0.60f, 0.25f};
            default: return new float[]{0.50f, 0.50f, 0.55f};
        }
    }
}
