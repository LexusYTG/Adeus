package com.lexus2026.adeux.logica;

import java.util.Locale;

/**
 * Una civilización: datos y textos. La lógica (nacimiento, progreso, crisis, caída) vive en Life.civPaso, con el mismo
 * bloqueo que el ecosistema, porque una civilización es un fenómeno de UN linaje de ese ecosistema.
 * El tiempo de una civilización se mide en años de juego (1 año de juego = Universo.BIO Myr de vida).
 * No depende de libgdx.
 */
public final class Civ {
    /** Las diez eras de una civilización terrestre. tec = era + progreso dentro de ella (0..9.99). */
    public static final String[] ERA = {
            "Bandas de cazadores-recolectores", "Agricultura y aldeas", "Ciudades-estado", "Imperios y metalurgia",
            "Revolución científica", "Era industrial", "Era atómica y digital", "Civilización planetaria",
            "Expansión por el sistema", "Civilización interestelar"};
    /** Una especie que solo vive en el agua no domina el fuego: su cultura se detiene antes de la metalurgia. */
    public static final String[] ERA_AC = {"Bancos de cazadores-recolectores", "Corrales y cultivos marinos", "Ciudades sumergidas"};
    public static final float TEC_MAX_AC = 2.99f, TEC_MAX = 9.99f;
    /** Años de juego que cuesta pasar de la era i a la siguiente a ritmo normal. */
    static final float[] DUR = {1000f, 800f, 700f, 700f, 450f, 300f, 250f, 400f, 600f};
    /** Población máxima por celda de tierra habitable (por 60), según la era. */
    static final double[] PMULT = {1.0, 10.0, 60.0, 200.0, 500.0, 3000.0, 20000.0, 80000.0, 150000.0, 500000.0};

    public int esp;                          // id del linaje que la formó
    public String nombre = "";               // nombre del pueblo
    public float tec;                        // era + progreso
    public float estab = 0.5f;               // 0..1: cuánto se cuida a sí misma (menos guerras, menos riesgo de autodestrucción)
    public float anios;                      // años de juego desde que nació
    public double pob;                       // población
    public int colapsos;                     // crisis superadas
    public boolean viva = true, acuatica;
    public String causa = "";                // cómo terminó (si ya no está viva)
    public String ultimo = "";               // último suceso notable
    public double xc, xe, nat = 100.0, riq, pico, cap0;
    public boolean ini, crisisAct;
    public String causaCrisis = "";

    public int era() { return Math.min(ERA.length - 1, Math.max(0, (int) tec)); }

    public String eraTxt() {
        int e = era();
        if (acuatica) return ERA_AC[Math.min(e, ERA_AC.length - 1)];
        return ERA[e];
    }

    /** Cómo se llama el pueblo según lo grande que se haya vuelto. */
    public String nombreTxt() {
        int e = era();
        String pre;
        if (e <= 1) pre = "Tribus de ";
        else if (e == 2) pre = "Ciudades de ";
        else if (e <= 4) pre = "Imperio de ";
        else if (e <= 6) pre = "Naciones de ";
        else if (e == 7) pre = "Federación de ";
        else pre = "Unión estelar de ";
        return pre + nombre;
    }

    public String estabTxt() { return estab > 0.66f ? "alta" : estab > 0.4f ? "media" : "baja"; }

    static String fmtPob(double p) {
        if (p < 1000.0) return String.format(Locale.US, "%d", (long) p);
        if (p < 1.0e6) return String.format(Locale.US, "%.1f mil", p / 1.0e3);
        if (p < 1.0e9) return String.format(Locale.US, "%.1f millones", p / 1.0e6);
        if (p < 1.0e12) return String.format(Locale.US, "%.1f mil millones", p / 1.0e9);
        return String.format(Locale.US, "%.1f billones", p / 1.0e12);
    }

    /** Texto sin barras ni saltos de línea (se guarda en el archivo de la partida). */
    static String limpio(String s) { return s == null ? "" : s.replace('|', ' ').replace('\n', ' '); }
}
