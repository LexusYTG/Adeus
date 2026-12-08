package com.lexus2026.adeux.logica;

/** Vista inmutable de un planeta para la pantalla planetaria (la publica el hilo de simulación). */
public final class PlanetV {
    public int id, tipo, vidaNivel;
    public long ver;
    public String name, clase, vidaTxt;
    public float T, teq, water, atm, gasF, me, g, hab, level, seed, edadVida;
    public boolean gaseoso, hayVida, liquido;
    public float[] hgt, crat;
    // capas de vida (0..255) o null
    public byte[] plank, bent, flora, fauna, micro, hue;
    /** Heterótrofos anclados al fondo marino (esponjas, corales) 0..255, o null. */
    public byte[] sess;
    /** Linaje dominante de cada celda (id & 0xff), para dibujar su forma real en 3D; o null. */
    public byte[] lin;

    // contexto para las vistas locales (todo sale de la simulación)
    public float starT = 5772f;     // temperatura de la estrella principal (K): color de la luz
    public float light = 1f;        // luz que llega al suelo (0..1), ya atenuada por la atmósfera
    public float dayH = 24f;        // duración del día en horas (derivada de la semilla del planeta)
    public float co2, nutMar = -1f, nutTierra = -1f, detritos;   // reservas del ecosistema (0..1; -1 sin dato)
    public float o2;                // oxígeno acumulado por la fotosíntesis (0..1)
    public Esp[] esp = new Esp[0];  // linajes vivos, ordenados por biomasa
    public String[] civ = new String[0];   // líneas de texto de la civilización (o de la vida inteligente), para el panel
    public Asent[] asent = new Asent[0];
    public Cielo[] cielo = new Cielo[0];   // lunas de este mundo y, si es luna, su planeta anfitrión (se ven en el cielo)

    /** Copia superficial (los arreglos se comparten; nadie los modifica después de publicarlos). */
    public PlanetV copia() {
        PlanetV p = new PlanetV();
        p.id = id; p.tipo = tipo; p.vidaNivel = vidaNivel; p.ver = ver;
        p.name = name; p.clase = clase; p.vidaTxt = vidaTxt;
        p.T = T; p.teq = teq; p.water = water; p.atm = atm; p.gasF = gasF; p.me = me; p.g = g; p.hab = hab;
        p.level = level; p.seed = seed; p.edadVida = edadVida;
        p.gaseoso = gaseoso; p.hayVida = hayVida; p.liquido = liquido;
        p.hgt = hgt; p.crat = crat;
        p.plank = plank; p.bent = bent; p.flora = flora; p.fauna = fauna; p.micro = micro; p.hue = hue; p.sess = sess; p.lin = lin;
        p.starT = starT; p.light = light; p.dayH = dayH;
        p.co2 = co2; p.nutMar = nutMar; p.nutTierra = nutTierra; p.detritos = detritos; p.o2 = o2;
        p.esp = esp;
        p.civ = civ;
        p.asent = asent;
        p.cielo = cielo;
        return p;
    }

    public static final class Asent {
        public String nombre = "", tipo = "";
        public double pob;
        public float u, v;
    }

    /** Un cuerpo que se ve en el cielo: tamaño angular, fase respecto a la estrella y color. */
    public static final class Cielo {
        public String nombre = "";
        public float radAng;        // radio angular (rad)
        public float fase0;         // fase inicial 0..1 (0 = nueva: el cuerpo está del lado de la estrella)
        public float ciclosDia;     // ciclos de fase por día del planeta (derivado de las órbitas reales)
        public float az;            // azimut de su arco en el cielo
        public float r, g, b;       // color
        public boolean fijo;        // anfitrión de una luna con rotación sincrónica: no se mueve en el cielo
    }

    /** Un linaje vivo, resumido para la interfaz y para dibujar el paisaje. */
    public static final class Esp {
        public int id;
        public String nombre, detalle;
        public boolean planta, hetero, anclada;
        public boolean marino, terrestre;   // dónde vive de forma significativa
        public float c, hue, edad, bioMar, bioTierra, tOpt;
        /** Plan corporal (log2 de células y fracciones de tipos de célula) y genes de forma del linaje (Life.M_*). */
        public float lc, cF, cD, cM, cS, cE;
        public float[] morf;
    }
}
