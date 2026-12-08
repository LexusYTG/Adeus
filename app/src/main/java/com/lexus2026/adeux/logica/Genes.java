package com.lexus2026.adeux.logica;

import static com.lexus2026.adeux.logica.Util.*;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;

/**
 * Genética del jugador. Un genoma son SLOTS posiciones; cada una guarda una proteína del catálogo (o -1).
 * Las proteínas suman efectos sobre los rasgos reales que usa la simulación (Life.Sp): temperatura óptima,
 * tolerancia, fotosíntesis, crecimiento, movilidad, complejidad y tolerancia a la tierra.
 * Cada proteína cuesta energía: un genoma cargado crece más despacio. Repetir una proteína rinde cada vez menos.
 * No depende de libgdx.
 */
public final class Genes {
    public static final int SLOTS = 48;

    // rasgos visuales (para dibujar la criatura)
    public static final int V_OJOS = 1, V_PATAS = 2, V_ALETAS = 4, V_FLAGELO = 8, V_CAPARAZON = 16,
            V_CUERNOS = 32, V_HOJAS = 64, V_RAICES = 128, V_CEREBRO = 256;

    public static final String[] CATEG = {"Metabolismo", "Movimiento", "Estructura", "Térmica", "Hábitat", "Reprod."};
    public static final float[][] CATCOL = {
            {0.35f, 0.90f, 0.45f}, {0.40f, 0.70f, 1.00f}, {1.00f, 0.70f, 0.35f},
            {1.00f, 0.45f, 0.40f}, {0.95f, 0.90f, 0.40f}, {0.95f, 0.55f, 0.90f}};

    public static final class Prot {
        public final int cat, vis;
        public final String nombre, desc;
        public final float hue;                 // -1 = no es un pigmento
        public final boolean hetero, ancla;
        public final float dT, dTol, dPhoto, dR, dMov, dC, dTierra, coste;

        Prot(int cat, String nombre, String desc, int vis, float hue, int flags,
             float dT, float dTol, float dPhoto, float dR, float dMov, float dC, float dTierra, float coste) {
            this.cat = cat; this.nombre = nombre; this.desc = desc; this.vis = vis; this.hue = hue;
            this.hetero = (flags & 1) != 0; this.ancla = (flags & 2) != 0;
            this.dT = dT; this.dTol = dTol; this.dPhoto = dPhoto; this.dR = dR; this.dMov = dMov;
            this.dC = dC; this.dTierra = dTierra; this.coste = coste;
        }

        /** Resumen corto de los efectos (los tres primeros). */
        public String resumen() {
            ArrayList<String> l = new ArrayList<>();
            if (hetero) l.add("Heterótrofo");
            if (ancla) l.add("Anclado");
            if (dPhoto != 0f) l.add(String.format(java.util.Locale.US, "Luz %+d%%", Math.round(dPhoto * 100f)));
            if (dT != 0f) l.add(String.format(java.util.Locale.US, "Temp %+d K", Math.round(dT)));
            if (dTol != 0f) l.add(String.format(java.util.Locale.US, "Tol %+d K", Math.round(dTol)));
            if (dR != 0f) l.add(String.format(java.util.Locale.US, "Crec %+d%%", Math.round(dR * 100f)));
            if (dMov != 0f) l.add(String.format(java.util.Locale.US, "Mov %+d%%", Math.round(dMov * 100f)));
            if (dC != 0f) l.add(String.format(java.util.Locale.US, "Compl %+d%%", Math.round(dC * 100f)));
            if (dTierra != 0f) l.add(String.format(java.util.Locale.US, "Tierra %+d%%", Math.round(dTierra * 100f)));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < l.size() && i < 3; i++) { if (i > 0) sb.append("  "); sb.append(l.get(i)); }
            return sb.toString();
        }
    }

    // flags: 1 = heterótrofo, 2 = ancla
    public static final Prot[] PROT = {
            /* 0 */ new Prot(0, "Clorofila", "Convierte la luz en energía. Pigmento verde.", 0, 0.33f, 0, 0, 0, 0.55f, 0.02f, 0, 0, 0, 0.010f),
            /* 1 */ new Prot(0, "Ficocianina", "Pigmento azul: aprovecha la luz tenue del fondo.", 0, 0.55f, 0, 0, 0, 0.30f, 0.01f, 0, 0, 0, 0.010f),
            /* 2 */ new Prot(0, "Caroteno", "Pigmento rojo-naranja. Protege del ultravioleta.", 0, 0.05f, 0, 0, 0, 0.25f, 0, 0, 0, 0.05f, 0.010f),
            /* 3 */ new Prot(0, "Bacterioclorofila", "Pigmento púrpura de las bacterias fotosintéticas.", 0, 0.78f, 0, 0, 0, 0.30f, 0, 0, 0, 0, 0.010f),
            /* 4 */ new Prot(0, "Xantofila", "Pigmento amarillo: luz y protección.", 0, 0.14f, 0, 0, 0, 0.20f, 0, 0, 0, 0, 0.010f),
            /* 5 */ new Prot(0, "Quimiosíntesis", "Vive de la energía de la roca, sin necesitar luz.", 0, -1f, 0, 0, 0, -0.55f, 0.01f, 0, 0, 0, 0.000f),
            /* 6 */ new Prot(0, "Enzimas digestivas", "Se alimenta de otros seres: es depredador.", 0, -1f, 1, 0, 0, -0.90f, 0, 0.06f, 0.04f, 0, 0.020f),
            /* 7 */ new Prot(0, "Mitocondria eficiente", "Más energía: crece más rápido.", 0, -1f, 0, 0, 0, 0, 0.07f, 0, 0, 0, 0.025f),

            /* 8 */ new Prot(1, "Flagelo", "Cola que ondula para nadar.", Genes.V_FLAGELO, -1f, 0, 0, 0, 0, 0, 0.14f, 0, 0, 0.010f),
            /* 9 */ new Prot(1, "Aletas", "Aletas para nadar con soltura.", Genes.V_ALETAS, -1f, 0, 0, 0, 0, 0, 0.12f, 0.04f, 0, 0.015f),
            /* 10 */ new Prot(1, "Patas", "Extremidades para caminar sobre tierra.", Genes.V_PATAS, -1f, 0, 0, 0, 0, 0, 0.10f, 0.05f, 0.12f, 0.015f),
            /* 11 */ new Prot(1, "Raíces", "Se ancla al suelo o al fondo. Pierde movilidad.", Genes.V_RAICES, -1f, 2, 0, 0, 0, 0, -0.10f, 0, 0.10f, 0.000f),

            /* 12 */ new Prot(2, "Hojas", "Superficie extra para captar luz.", Genes.V_HOJAS, -1f, 0, 0, 0, 0.15f, 0, 0, 0.06f, 0.08f, 0.015f),
            /* 13 */ new Prot(2, "Caparazón", "Coraza protectora. Más pesado y lento.", Genes.V_CAPARAZON, -1f, 0, 0, 0, 0, 0, -0.03f, 0.06f, 0, 0.020f),
            /* 14 */ new Prot(2, "Esqueleto interno", "Soporta cuerpos grandes.", 0, -1f, 0, 0, 0, 0, 0, 0, 0.10f, 0, 0.030f),
            /* 15 */ new Prot(2, "Cerebro", "Sistema nervioso complejo. Muy costoso.", Genes.V_CEREBRO, -1f, 0, 0, 0, 0, 0, 0, 0.14f, 0, 0.050f),
            /* 16 */ new Prot(2, "Ojos", "Ven la luz y el movimiento.", Genes.V_OJOS, -1f, 0, 0, 0, 0, 0, 0, 0.04f, 0, 0.010f),
            /* 17 */ new Prot(2, "Cuernos y espinas", "Defensa contra depredadores.", Genes.V_CUERNOS, -1f, 0, 0, 0, 0, 0, 0, 0.03f, 0, 0.010f),

            /* 18 */ new Prot(3, "Anticongelante", "Vive en frío: baja la temperatura óptima 28 K.", 0, -1f, 0, -28, 6, 0, 0, 0, 0, 0, 0.010f),
            /* 19 */ new Prot(3, "Proteína termoestable", "Vive en calor: sube la temperatura óptima 32 K.", 0, -1f, 0, 32, 6, 0, 0, 0, 0, 0, 0.010f),
            /* 20 */ new Prot(3, "Termorregulación", "Tolera un rango de temperatura mucho mayor.", 0, -1f, 0, 0, 14, 0, 0, 0, 0, 0, 0.030f),

            /* 21 */ new Prot(4, "Cutícula impermeable", "Evita secarse: permite vivir fuera del agua.", 0, -1f, 0, 0, 0, 0, 0, 0, 0, 0.35f, 0.010f),
            /* 22 */ new Prot(4, "Pulmones y estomas", "Respirar aire: permite colonizar la tierra.", 0, -1f, 0, 0, 0, 0, 0, 0, 0.03f, 0.30f, 0.015f),
            /* 23 */ new Prot(4, "Filtro ultravioleta", "Sobrevive a la radiación de la superficie.", 0, -1f, 0, 0, 0, 0, 0, 0, 0, 0.15f, 0.005f),

            /* 24 */ new Prot(5, "Esporas", "Se dispersa con facilidad.", 0, -1f, 0, 0, 0, 0, 0.02f, 0.07f, 0, 0, 0.010f),
            /* 25 */ new Prot(5, "Reproducción rápida", "Se multiplica deprisa, a costa de energía.", 0, -1f, 0, 0, 0, 0, 0.08f, 0, 0, 0, 0.030f),
            /* 26 */ new Prot(0, "Fijación de nitrógeno", "Toma nitrógeno del aire: necesita menos nutrientes del suelo.", 0, -1f, 0, 0, 0, 0, 0, 0, 0, 0, 0.020f),
            /* 27 */ new Prot(0, "Respiración aerobia", "Usa oxígeno para sacar más energía. Necesita O2 en el planeta.", 0, -1f, 0, 0, 0, 0, 0, 0, 0, 0, 0.015f),
            /* 28 */ new Prot(0, "Fermentación anaerobia", "Vive sin oxígeno; el oxígeno libre la envenena.", 0, -1f, 0, 0, 0, 0, 0, 0, 0, 0, 0.005f),
            /* 29 */ new Prot(0, "Digestión de materia muerta", "Come restos orgánicos y recicla los nutrientes.", 0, -1f, 1, 0, 0, -0.90f, 0, 0.05f, 0, 0, 0.020f),
            /* 30 */ new Prot(2, "Dientes herbívoros", "Dieta de plantas: aprovecha mejor la vegetación.", 0, -1f, 0, 0, 0, 0, 0, 0, 0, 0, 0.010f),
            /* 31 */ new Prot(2, "Garras y colmillos", "Dieta de carne: aprovecha mejor a otros animales.", 0, -1f, 0, 0, 0, 0, 0, 0.02f, 0.03f, 0, 0.015f),
            /* 32 */ new Prot(2, "Almacén de nutrientes", "Reserva nutrientes: necesita menos del entorno.", 0, -1f, 0, 0, 0, 0, 0, 0, 0, 0, 0.015f),
    };

    /** Efectos metabólicos por proteína: {aerobiosis, necesidad de nutrientes, fijación de N, protección UV, eficiencia, dieta plantas, dieta animales, dieta materia muerta}. */
    static final float[][] EX = new float[PROT.length][8];
    private static void ex(int id, float aer, float need, float fix, float uv, float eff, float dA, float dH, float dD) {
        EX[id] = new float[]{aer, need, fix, uv, eff, dA, dH, dD};
    }
    static {
        ex(2, 0, 0, 0, 0.25f, 0, 0, 0, 0);       // caroteno protege del UV
        ex(6, 0.2f, 0, 0, 0, 0, 0.1f, 0.1f, 0);   // enzimas digestivas: omnívoro
        ex(7, 0.3f, 0, 0, 0, 0.25f, 0, 0, 0);     // mitocondria eficiente
        ex(11, 0, -0.10f, 0, 0, 0, 0, 0, 0);      // raíces absorben mejor
        ex(22, 0.3f, 0, 0, 0, 0, 0, 0, 0);        // pulmones
        ex(23, 0, 0, 0, 0.6f, 0, 0, 0, 0);        // filtro ultravioleta
        ex(26, 0, 0, 0.7f, 0, 0, 0, 0, 0);
        ex(27, 0.5f, 0, 0, 0, 0.15f, 0, 0, 0);
        ex(28, -0.3f, 0, 0, 0, 0, 0, 0, 0);
        ex(29, 0.2f, 0, 0, 0, 0, -0.4f, -0.4f, 1.5f);
        ex(30, 0, 0, 0, 0, 0, 0.8f, -0.4f, 0);
        ex(31, 0, 0, 0, 0, 0, -0.4f, 0.8f, 0);
        ex(32, 0, -0.25f, 0, 0, 0, 0, 0, 0);
    }

    /** Tipos de célula que aporta cada proteína: {fotosintética, digestiva, móvil, sensorial, estructural}. */
    static final float[][] CEL = new float[PROT.length][5];
    private static void cel(int id, float f, float d, float m, float s, float e) {
        CEL[id] = new float[]{f, d, m, s, e};
    }
    static {
        for (int i : new int[]{0, 1, 3, 4, 5, 12}) cel(i, 1f, 0, 0, 0, 0);   // pigmentos, quimiosíntesis y hojas: fotosintéticas
        cel(2, 0.5f, 0, 0, 0, 0);
        cel(6, 0, 1f, 0, 0, 0);                                              // enzimas digestivas
        cel(29, 0, 1f, 0, 0, 0);
        cel(30, 0, 0.6f, 0, 0, 0);
        cel(32, 0, 0.5f, 0, 0, 0);
        cel(22, 0, 0.4f, 0, 0, 0);                                           // pulmones
        cel(8, 0, 0, 1f, 0, 0);                                              // flagelo, aletas, patas: móviles
        cel(9, 0, 0, 1f, 0, 0);
        cel(10, 0, 0, 1f, 0, 0);
        cel(31, 0, 0, 0.5f, 0, 0);                                           // garras y colmillos
        cel(15, 0, 0, 0, 1.2f, 0);                                           // cerebro y ojos: sensoriales
        cel(16, 0, 0, 0, 0.6f, 0);
        cel(11, 0, 0, 0, 0, 1f);                                             // raíces, caparazón, esqueleto, espinas, cutícula: estructurales
        cel(13, 0, 0, 0, 0, 1f);
        cel(14, 0, 0, 0, 0, 1.5f);
        cel(17, 0, 0, 0, 0, 0.6f);
        cel(21, 0, 0, 0, 0, 0.5f);
    }


    /** Convierte un genoma en los rasgos reales de un linaje. */
    public static Life.Sp toSp(int[] g) {
        float dT = 0, dTol = 0, dPh = 0, dR = 0, dMov = 0, dC = 0, dTi = 0, cost = 0;
        boolean het = false, anc = false;
        int[] cnt = new int[PROT.length];
        float hx = 0f, hy = 0f; int nh = 0;
        float xAer = 0, xNeed = 0, xFix = 0, xUv = 0, xEff = 0, xA = 0, xH = 0, xD = 0;
        float wF = 0, wD = 0, wM = 0, wS = 0, wE = 0;
        for (int k = 0; k < g.length; k++) {
            int id = g[k];
            if (id < 0 || id >= PROT.length) continue;
            Prot p = PROT[id];
            float m = cnt[id] == 0 ? 1f : cnt[id] == 1 ? 0.5f : 0.25f;
            cnt[id]++;
            dT += p.dT * m; dTol += p.dTol * m; dPh += p.dPhoto * m; dR += p.dR * m;
            dMov += p.dMov * m; dC += p.dC * m; dTi += p.dTierra * m;
            cost += p.coste * m + 0.004f;
            float[] x = EX[id];
            xAer += x[0] * m; xNeed += x[1] * m; xFix += x[2] * m; xUv += x[3] * m; xEff += x[4] * m;
            xA += x[5] * m; xH += x[6] * m; xD += x[7] * m;
            float[] cl = CEL[id];
            if (cl != null && cl.length == 5) { wF += cl[0] * m; wD += cl[1] * m; wM += cl[2] * m; wS += cl[3] * m; wE += cl[4] * m; }
            if (p.hetero) het = true;
            if (p.ancla) anc = true;
            if (p.hue >= 0f) { hx += (float) Math.cos(p.hue * 6.2831855) * m; hy += (float) Math.sin(p.hue * 6.2831855) * m; nh++; }
        }
        Life.Sp s = new Life.Sp();
        s.tOpt = clamp(288f + dT, 150f, 600f);
        s.tTol = clamp(22f + dTol, 8f, 70f);
        s.hetero = het; s.anchored = anc;
        s.photo = het ? 0f : clamp(0.2f + dPh, 0f, 1f);
        s.r = clamp(0.12f + dR - cost, 0.04f, 0.45f);
        s.mov = clamp(0.08f + dMov, 0.02f, 0.8f);
        s.tierra = clamp(dTi, 0f, 1f);
        if (nh > 0) {
            float h = (float) (Math.atan2(hy, hx) / 6.2831855);
            s.hue = h - (float) Math.floor(h);
        } else s.hue = het ? 0.08f : 0.33f;
        s.aer = clamp((het ? 0.7f : 0.2f) + xAer, 0f, 1f);
        s.needN = clamp(0.5f + xNeed, 0.15f, 1.2f);
        s.fix = clamp(xFix, 0f, 1f);
        s.uvT = clamp(xUv, 0f, 1f);
        s.eff = clamp(1f + xEff, 0.6f, 1.6f);
        if (het) {
            float wa = Math.max(0.02f, 0.5f + xA), wh = Math.max(0.02f, 0.5f + xH), wd = Math.max(0f, xD);
            float tot = wa + wh + wd;
            s.dA = wa / tot; s.dH = wh / tot; s.dD = wd / tot;
        }
        // plan corporal: las proteínas fijan qué tipos de célula tiene y su complejidad fija cuántas células son
        float tw = wF + wD + wM + wS + wE;
        if (tw > 1e-3f) { s.cF = wF / tw; s.cD = wD / tw; s.cM = wM / tw; s.cS = wS / tw; s.cE = wE / tw; }
        s.desdeC(clamp(0.01f + dC, 0.02f, 1f));
        // forma: las proteínas empujan los genes morfológicos (sin azar: el mismo genoma se ve siempre igual; la deriva llega al sembrarlo)
        float[] mo = s.morf;
        mo[Life.M_ALETA] += 0.20f * Math.min(2, cuenta(g, V_ALETAS));
        mo[Life.M_COLA] += 0.20f * Math.min(2, cuenta(g, V_FLAGELO + V_ALETAS));
        mo[Life.M_PATAS] += 0.15f * Math.min(2, cuenta(g, V_PATAS));
        mo[Life.M_OJOS] += 0.12f * Math.min(3, cuenta(g, V_OJOS));
        mo[Life.M_ORNATO] += 0.25f * Math.min(2, cuenta(g, V_CUERNOS));
        mo[Life.M_ALTO] += 0.15f * Math.min(2, cuenta(g, V_CAPARAZON));
        mo[Life.M_FROND] += 0.20f * Math.min(2, cuenta(g, V_HOJAS));
        mo[Life.M_CABEZA] += 0.15f * Math.min(2, cuenta(g, V_CEREBRO));
        mo[Life.M_LARGO] += 0.10f * Math.min(2, cuenta(g, V_ALETAS + V_FLAGELO));
        for (int i = 0; i < mo.length; i++) mo[i] = clamp(mo[i], 0f, 1f);
        return s;
    }

    /** Rasgos en el formato que recibe la simulación. */
    public static float[] rasgos(int[] g) {
        Life.Sp s = toSp(g);
        float[] r = new float[]{s.tOpt, s.tTol, s.photo, s.r, s.mov, s.c, s.tierra, s.hue, s.hetero ? 1f : 0f, s.anchored ? 1f : 0f,
                s.aer, s.needN, s.fix, s.uvT, s.eff, s.dA, s.dH, s.dD,
                s.lc, s.cF, s.cD, s.cM, s.cS, s.cE};
        float[] out = new float[r.length + Life.MN];
        System.arraycopy(r, 0, out, 0, r.length);
        System.arraycopy(s.morf, 0, out, r.length, Life.MN);
        return out;
    }

    /** Cuántas proteínas del genoma aportan alguno de los rasgos visuales de la máscara. */
    public static int cuenta(int[] g, int mascara) {
        int n = 0;
        for (int id : g) if (id >= 0 && id < PROT.length && (PROT[id].vis & mascara) != 0) n++;
        return n;
    }

    public static int usadas(int[] g) {
        int n = 0;
        for (int id : g) if (id >= 0) n++;
        return n;
    }

    public static String clase(Life.Sp s) { return Life.tipoEsp(s, s.tierra < 0.3f, false); }

    public static ArrayList<String> avisos(int[] g, Life.Sp s) {
        ArrayList<String> l = new ArrayList<>();
        if (usadas(g) == 0) { l.add("Genoma vacío: elige una proteína y colócala en la hélice."); return l; }
        if (s.hetero && s.c > 0.12f) l.add("Animal complejo: necesita oxígeno en el planeta para crecer.");
        if (s.tierra < 0.15f && cuenta(g, V_PATAS) > 0) l.add("Tiene patas pero no tolera la tierra: añade cutícula o pulmones.");
        if (!s.hetero && s.photo < 0.1f) l.add("No usa la luz: vive de la roca (quimiosíntesis).");
        if (s.r <= 0.05f) l.add("Crecimiento muy lento: demasiada carga genética.");
        if (s.lc >= 8f && s.cE < 0.05f) l.add("Cuerpo grande sin soporte estructural: crecerá lento (añade esqueleto, caparazón o raíces).");
        if (s.aer < 0.2f) l.add("Anaerobio: el oxígeno libre del planeta lo envenena.");
        else if (s.hetero && s.aer >= 0.5f) l.add("Aerobio: rinde menos donde casi no hay oxígeno.");
        if (!s.hetero && s.needN > 0.6f && s.fix < 0.3f) l.add("Exigente en nutrientes: en suelos pobres no crecerá.");
        if (s.hetero && s.dD >= 0.5f) l.add("Descomponedor: vive de materia muerta; necesita que otros mueran.");
        if (usadas(g) >= SLOTS) l.add("Genoma completo: quita algo para añadir otra proteína.");
        return l;
    }

    // ------------------------------------------------------------------ bestiario
    public static final class Ent {
        public String nombre;
        public int[] g = new int[SLOTS];
        public boolean base;
        public Ent() { java.util.Arrays.fill(g, -1); }
        public Ent copia() {
            Ent e = new Ent();
            e.nombre = nombre; e.g = g.clone(); e.base = false;
            return e;
        }
    }

    public static final class Bestiario {
        public final ArrayList<Ent> base = new ArrayList<>(), mias = new ArrayList<>();
        private final File archivo;

        public Bestiario(File archivo) {
            this.archivo = archivo;
            crearBase();
            cargar();
        }

        private void b(String nombre, int... ids) {
            Ent e = new Ent();
            e.nombre = nombre; e.base = true;
            for (int i = 0; i < ids.length && i < SLOTS; i++) e.g[i] = ids[i];
            base.add(e);
        }

        private void crearBase() {
            b("Cianobacteria", 0, 7);
            b("Fitoplancton púrpura", 3, 8);
            b("Bacteria depredadora", 6, 8);
            b("Extremófilo termal", 5, 19, 7);
            b("Alga de hielo", 0, 18, 18);
            b("Musgo", 0, 11, 21);
            b("Helecho", 0, 11, 12, 21, 22);
            b("Esponja marina", 6, 11, 14, 13);
            b("Pez primitivo", 6, 9, 16, 14, 15);
            b("Artrópodo terrestre", 6, 10, 13, 21, 22, 16, 15);
            b("Gran depredador", 6, 10, 10, 14, 15, 16, 17, 21, 22, 20);
        }

        public void guardar() {
            try (FileWriter w = new FileWriter(archivo)) {
                for (Ent e : mias) {
                    StringBuilder sb = new StringBuilder();
                    sb.append(e.nombre.replace('|', ' ').replace('\n', ' ')).append('|');
                    for (int i = 0; i < SLOTS; i++) { if (i > 0) sb.append(','); sb.append(e.g[i]); }
                    w.write(sb.append('\n').toString());
                }
            } catch (Exception ex) { System.err.println("bestiario: " + ex); }
        }

        private void cargar() {
            if (archivo == null || !archivo.exists()) return;
            try (BufferedReader r = new BufferedReader(new FileReader(archivo))) {
                String ln;
                while ((ln = r.readLine()) != null) {
                    int k = ln.lastIndexOf('|');
                    if (k <= 0) continue;
                    Ent e = new Ent();
                    e.nombre = ln.substring(0, k);
                    String[] p = ln.substring(k + 1).split(",");
                    for (int i = 0; i < SLOTS && i < p.length; i++) {
                        int v = Integer.parseInt(p[i].trim());
                        e.g[i] = v >= 0 && v < PROT.length ? v : -1;
                    }
                    mias.add(e);
                }
            } catch (Exception ex) { System.err.println("bestiario: " + ex); }
        }

        /** Todas las criaturas disponibles para sembrar: primero las del jugador, luego las base. */
        public ArrayList<Ent> sembrables() {
            ArrayList<Ent> l = new ArrayList<>(mias);
            l.addAll(base);
            return l;
        }
    }
}
