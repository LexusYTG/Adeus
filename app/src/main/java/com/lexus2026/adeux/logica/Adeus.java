package com.lexus2026.adeux.logica;

import static com.lexus2026.adeux.logica.Util.*;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Align;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Adeus: SOLO dibujo e interfaz (hilo de render). Toda la física, el clima, la vida y el guardado
 * ocurren en el hilo de simulación (Sim). Aquí se lee la última foto (Snap/PlanetV) y se mandan órdenes.
 */
public class Adeus extends ApplicationAdapter {
    enum Vista { COSMOS, SISTEMA, EDITOR, PLANETA, BESTIARIO, GENETICA, CAPAS }
    enum ModoVer { NORMAL, HABITABLE }
    /** Vistas dentro del planeta. El orden importa: 1..4 coinciden con Escena.MODO_*. */
    enum SubVista { PLANETARIA, COSTA, TIERRA, SUBMARINA, AEREA, ESPECIES, ASENTAMIENTOS }
    static final String[] NOMBRE_SUB = {"Planeta", "Costa", "Playa", "Submarina", "Aérea", "Especies", "Asentamientos"};
    /** Columna izquierda = marino, derecha = terrestre. Poner false para invertirlo. */
    static final boolean IZQ_MARINO = true;
    static final int MW = Terreno.W, MH = Terreno.H;

    static class Hit { String id; float x, y, w, h; boolean sc; }
    static class Zona { String id; float x, y, w, h, max; }
    static class Lbl { String s; float x, y, sc, r, g, b, a; int al; float[] clip; }

    /** Modo visitante: intro, sin edición (solo paso del tiempo), vida autónoma y lupa para buscarla. */
    final boolean visitante;
    Intro intro;
    float fadeIn, pistaT;
    int pendPlaneta = -1;                         // al llegar a un sistema, acercarse a este planeta
    boolean vidaPanel, vidaInit;
    int vidaCuenta;
    final HashSet<Integer> vidaConocida = new HashSet<>();
    static final String[] NIV = {"", "Microbios", "Mares verdosos", "Algas y fondos vivos", "Vegetación", "Fauna marina", "Fauna terrestre", "Vida inteligente", "Civilización"};

    public Adeus() { this(false); }
    public Adeus(boolean visitante) { this.visitante = visitante; }
    public boolean depurarAlInicio, depurarHab;

    Vista vista = Vista.COSMOS, vistaPrev = Vista.COSMOS;
    ModoVer modoVer = ModoVer.NORMAL;
    SubVista sub = SubVista.PLANETARIA;
    Escena esc;
    Planeta pl;
    Lab lab;
    PanelDepur dep;
    Genes.Bestiario best;
    final float[] scrollEsp = new float[4];
    final float[] pnx = new float[4], pny = new float[4], pnw = new float[4], pnh = new float[4];
    boolean editar;
    Sim sim;
    Snap snap;
    PlanetV pv;

    ShapeRenderer sr; SpriteBatch sb; BitmapFont font; PerspectiveCamera cam;
    final Matrix4 ortho = new Matrix4();
    final Vector3 tmp = new Vector3(), foco = new Vector3();
    final Esferas esf = new Esferas();
    PerspectiveCamera camR;                       // cámara relativa al foco (precisión con radios reales)
    boolean focoInit, capturando;
    float distObj = -1f;                          // distancia a la que la cámara se acerca suavemente (-1: ninguna)
    float avisoT; String avisoSis = "";
    static final float DREF = 6f;                 // a menos de esta distancia (UA) los símbolos empiezan a encogerse hacia su tamaño real
    float[] rv = new float[0], dxw = new float[0], dyw = new float[0], dzw = new float[0];
    int[] hk = new int[0];
    final Random rnd = new Random();
    final ArrayList<Hit> hits = new ArrayList<>();
    final ArrayList<Lbl> labels = new ArrayList<>();
    // zonas con scroll: se rehacen en cada fotograma; el desplazamiento persiste por id
    final ArrayList<Zona> zonas = new ArrayList<>();
    final HashMap<String, Float> scrollOff = new HashMap<>();
    Zona zonaAct;
    final String[] pend = new String[2];
    final ArrayList<float[]> flashes = new ArrayList<>();
    final HashMap<String, float[]> sg = new HashMap<>();   // geometría de sliders (x, ancho)

    float W, H, U, reloj;
    ShapeType curType; boolean curWorld;

    // cosmos / cámara orbital
    float ccx, ccy, cscale;
    /** Origen flotante de la nave: la cámara va en (0,0,0) y todo se resta de este punto en doble precisión (x, altura, z). Fuera de la nave vale 0. */
    double orgX, orgY, orgZ;
    // cosmos 3D: (ccx, ccz, ccy) es el foco (x, altura, z del mundo); cscale se recalcula cada fotograma a partir de cdist
    float ccz, cyaw = 0.6f, cpitch = 0.75f, cdist = 78f, entrarCool;
    // colocación de un sistema nuevo: posición del fantasma (gx, gy en el plano; gz = altura)
    boolean colocando;
    float gx, gy, gz, gcx, gcy, gL, gzLx, gzLy, colPx, colPy, colPs, colHalf;
    final float[] gtx = new float[3], gty = new float[3];
    float pmx, pmy; boolean pinchM;
    // llegada a un sistema: pantalla de carga mientras se pone al día y resumen de lo que pasó
    boolean cargando, recibido, colGal;
    float cargaT, tListo = -1f, resT;
    int resSeqVisto; String[] resLineas; double resAnios;
    String galNombre = "Galaxia";
    // vista libre (cámara que vuela por el sistema) y vista de capas (gigantes gaseosos y estrellas)
    boolean libre, turbo;
    float fyaw, fpitch, libreNear = 1f;
    final Vector3 fpos = new Vector3(), fdir = new Vector3();
    final Capas capas = new Capas();
    int capId = -1;
    boolean capSup;
    /** Polvo estelar de las galaxias cercanas: LRU limitada por memoria (no por cantidad). */
    final java.util.LinkedHashMap<Long, float[]> polvoCache = new java.util.LinkedHashMap<>(32, 0.75f, true);
    int polvoFloats = 0;
    static final int POLVO_MAX_FLOATS = 600000;
    /** Campo cósmico (se regenera desde la semilla: no se guarda nada) y objetos de las galaxias que están cerca. */
    float galKeep = 1f;
    volatile float[] nubeR;
    /** Interior de galaxia: al entrar en una, el resto del cosmos pasa a ser un cielo de fondo y se dibuja su campo estelar. */
    Galaxia galDentro, galCand; float galCandRel = Float.MAX_VALUE;
    static final float G_ENTRA = 1.6f, G_SALE = 2.3f;       // en radios de galaxia (con histéresis)
    final java.util.LinkedHashMap<Integer, CampoEstelar> camposEst = new java.util.LinkedHashMap<Integer, CampoEstelar>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, CampoEstelar> e) { return size() > 3; }
    };
    float estK = 1f; int estDib;                              // densidad adaptativa y estrellas dibujadas en el cuadro
    CampoEstelar cfE; float cfX, cfY, cfZ, cfPxu, cfDotA;     // estado del recorrido del campo estelar en este cuadro
    final float[] nodoV = new float[3];
    float[] skyStar, skyGal, skyNeb; long skySeed = Long.MIN_VALUE;
    boolean viajeFondo;
    // Estrellas del campo estelar dibujadas en este cuadro (posición en pantalla y local de la galaxia): sirven para tocarlas
    static final int EPK_MAX = 62000;
    final float[] epX = new float[EPK_MAX], epY = new float[EPK_MAX], epLx = new float[EPK_MAX], epLy = new float[EPK_MAX], epLz = new float[EPK_MAX];
    final byte[] epL = new byte[EPK_MAX];
    final long[] epId = new long[EPK_MAX];
    int epN;
    int estFase, estGal = -1; long estSd; float estLx, estLy, estLz, estT;     // viaje a una estrella tocada: 1 = viajando, 2 = esperando su sistema
    boolean nave, nAsist = true;
    static final float NAV_VMAX = 4.0e6f;
    float nYaw, nPitch, nVel, nReal, navT, navDG = Float.MAX_VALUE, navRG, navDS = Float.MAX_VALUE, navDSsis = Float.MAX_VALUE;
    int navIdx = -1, navObj = -1, navCuerpo = -1;
    static final float S_VMAX = 50f;
    float sVel, sReal;
    final Cabina3D cab = new Cabina3D();
    final AgujeroNegro agj = new AgujeroNegro();
    /** Orientación suavizada de la nave (la proa sigue al mando con inercia) y balanceo al virar. */
    float shYaw, shPitch, shBank, shYV, shPV; boolean shInit;
    double nx, ny, nz;
    final ArrayList<Galaxia> navLista = new ArrayList<>();
    Cosmos cosmosR; final float[] posG = new float[2];
    // galaxias visibles este fotograma (para poder tocarlas) y viaje de cámara hacia la tocada
    static final int PICK_MAX = 3000;
    int pickN;
    final float[] pickX = new float[PICK_MAX], pickY = new float[PICK_MAX], pickR = new float[PICK_MAX];
    final float[] pickUx = new float[PICK_MAX], pickUy = new float[PICK_MAX], pickUz = new float[PICK_MAX], pickRad = new float[PICK_MAX];
    final int[] pickId = new int[PICK_MAX];
    boolean camAnim; float camTx, camTy, camTz, camTd;
    final java.util.LinkedHashMap<Integer, Galaxia> galObj = new java.util.LinkedHashMap<Integer, Galaxia>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, Galaxia> e) { return size() > 256; }
    };
    static final float CD_MAX = Cosmos.RADIO_UNIVERSO * 2.4f;       // zoom máximo: se ve todo el universo
    static final float[][] COL_TIPO = {{0.75f, 0.85f, 1f}, {0.75f, 0.85f, 1f}, {1f, 0.85f, 0.6f}, {1f, 0.92f, 0.8f}, {0.7f, 0.8f, 1f}};
    static final float[] FNUC_TIPO = {0.09f, 0.09f, 0.22f, 0.17f, 0.05f};
    float yaw = 0.7f, pitch = 0.6f, dist = 14f;
    int sysTarget = -1, selId = -1, planetaId = -1;
    float barra = 0f, barAntes = 0.2f, barMid, barHalf;
    boolean busqueda;
    float mmx, mmy, mms, bcx, bcy, bhalf;

    // proyección por cuadro (sistema)
    float[] sx = new float[0], sy = new float[0], sd = new float[0], sp = new float[0];
    boolean[] sv = new boolean[0];
    int[] orden = new int[0];
    Integer[] ordObj = new Integer[0];
    float editR = 1f;

    // editor
    String dNombre = "";
    float dMasa = 0.4789f, dTemp = 0.3653f, dSpin = 0.3f;
    byte dTipo = 0;     // 0 estrella, 1 enana blanca, 2 púlsar, 3 agujero negro
    static final String[] NOM_TIPO = {"Estrella", "Enana blanca", "Púlsar (estrella de neutrones)", "Agujero negro"};
    float dRock = 0.5f, dGasD = 0f, dSpread = 0.5f, dQ = 0.5f, dSepV = 0.55f;
    boolean dBinaria = false;
    long dSeed;
    ArrayList<Body> dPart = new ArrayList<>();

    // pozos gravitatorios de la rejilla
    final float[] wx = new float[16], wz = new float[16], wm = new float[16];
    int nW;

    // mapa planetario
    Pixmap pmap; Texture ptex; Mapa mapa; Mapa.Res resSubido;

    // ------------------------------------------------------------------ ciclo
    @Override public void create() {
        sr = new ShapeRenderer();
        sb = new SpriteBatch();
        font = new BitmapFont();
        font.getRegion().getTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        cam = new PerspectiveCamera(60f, 10f, 10f);
        camR = new PerspectiveCamera(60f, 10f, 10f);
        resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        sim = new Sim(Gdx.files.local(visitante ? "visitante.sav" : "universe.sav").file(), visitante);
        sim.iniciar();
        mapa = new Mapa();
        mapa.iniciar();
        esc = new Escena();
        best = new Genes.Bestiario(Gdx.files.local("bestiario.txt").file());
        pl = new Planeta(this);
        lab = new Lab(this);
        dep = new PanelDepur(this);
        // el panel arranca cerrado
        Gdx.input.setCatchKey(Input.Keys.BACK, true);
        Gdx.input.setInputProcessor(input);
        if (visitante) { intro = new Intro(this); setBarra(0f); }
    }

    /** Fin de la intro: cámara libre sobre el universo recién nacido, con solo el control del tiempo. */
    void comenzarVisita() {
        vista = Vista.COSMOS; colocando = false; selId = -1; sysTarget = -1;
        ccx = 0f; ccy = 0f; ccz = 0f; cdist = 16000f; cyaw = 0.6f; cpitch = 0.75f;
        Snap sn0 = snap;                                 // empieza mirando la galaxia más cercana al origen
        Galaxia g0 = new Cosmos(sn0 != null ? sn0.cosmosSeed : Universo.SEMILLA_DEF).masCercana(0f, 0f, 0f, sn0 != null ? sn0.t : 0.0);
        if (g0 != null) { ccx = g0.cx; ccy = g0.cy; ccz = g0.cz; cdist = Math.max(3000f, g0.radio * 3.2f); }
        fadeIn = 1f; pistaT = 10f;
        setBarra(0.55f);
    }

    /** Avisa cuando brota vida nueva y cuenta los mundos vivos. */
    void vigilarVida(Snap s) {
        if (s.sVida == null) return;
        int cnt = 0;
        for (int i = 0; i < s.ns; i++) {
            if (s.sVida[i] <= 0) continue;
            cnt++;
            if (vidaConocida.add(s.sId[i]) && vidaInit) {
                avisoSis = "¡Ha surgido vida en " + s.sVidaNom[i] + "!"; avisoT = 6f;
            }
        }
        vidaCuenta = cnt;
        if (s.ns > 0) vidaInit = true;
    }

    @Override public void resize(int w, int h) {
        W = w; H = h; U = H / 360f;
        if (cscale == 0) cscale = 4f * U;
        cam.viewportWidth = W; cam.viewportHeight = H;
        ortho.setToOrtho2D(0, 0, W, H);
    }

    @Override public void render() {
        long tCuadro = Depur.cuadroIni();
        renderBase();
        if (intro == null && dep != null && depurarHab) {
            long tPanel = System.nanoTime();
            dep.cLabels = labels.size(); dep.cHits = hits.size();
            labels.clear();
            dep.dibujar();
            endShape();
            flushLabels();
            Depur.REND_PANEL.add(System.nanoTime() - tPanel);
        }
        Depur.cuadroFin(tCuadro);
    }

    void renderBase() {
        float dr = Math.min(Gdx.graphics.getDeltaTime(), 0.05f);
        reloj += dr;
        Snap s = sim.snap();
        if (s != null) snap = s;
        Gdx.gl.glClearColor(0.015f, 0.02f, 0.035f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        hits.clear(); labels.clear(); zonas.clear(); zonaAct = null;
        if (intro != null) {                       // intro del modo visitante: nada más se dibuja ni se toca
            intro.dibujar(dr);
            endShape();
            flushLabels();
            if (intro.fin) { intro = null; comenzarVisita(); }
            return;
        }
        if (vista != Vista.PLANETA) mapa.fuente(null);
        if (snap == null) {
            // sin pantalla de carga: el fondo oscuro se ve hasta que el hilo de simulación publica la primera foto
        } else {
            switch (vista) {
                case COSMOS: dibujaCosmos(); if (nave && vista == Vista.COSMOS) uiNave(); else uiGeneral(); break;
                case SISTEMA: dibujaSistema(); if (vista == Vista.SISTEMA) { if (nave) { if (libre) cabinaSistema(snap); uiNave(); } else uiGeneral(); } break;
                case EDITOR: dibujaEditor(); break;
                case PLANETA: dibujaPlaneta(dr); break;
                case BESTIARIO: lab.dibujaBestiario(dr); break;
                case GENETICA: lab.dibujaEditor(dr); break;
                case CAPAS: dibujaCapas(dr); break;
            }
            if (visitante) vigilarVida(snap);
        }
        if (visitante) {
            if (fadeIn > 0f) {
                shape(false, ShapeType.Filled);
                sr.setColor(0f, 0f, 0f, Math.min(1f, fadeIn));
                sr.rect(0, 0, W, H);
                fadeIn -= dr / 1.6f;
            }
            if (pistaT > 0f && vista == Vista.COSMOS) {
                pistaT -= dr;
                txt("Arrastra: girar  ·  dos dedos: desplazar  ·  pellizca: acercar  ·  toca una estrella para entrar", W / 2, 22 * U, Align.center, 0.72f, 0.8f, 0.9f, 1f, Math.min(1f, pistaT / 2f) * 0.9f);
            }
        }
        endShape();
        flushLabels();
    }

    @Override public void pause() {
        if (best != null) best.guardar();
        if (sim != null) sim.guardarSync();
    }

    @Override public void dispose() {
        Depur.activar(false);
        if (sim != null) sim.detener();
        if (mapa != null) mapa.detener();
        if (esc != null) esc.dispose();
        capas.dispose();
        sr.dispose(); sb.dispose(); font.dispose();
        if (ptex != null) ptex.dispose();
        if (pmap != null) pmap.dispose();
    }

    // ------------------------------------------------------------------ tiempo
    float rateOf(float b) {
        float a = Math.abs(b);
        if (a < 0.02f) return 0f;
        if (vista == Vista.COSMOS) return (float) Math.pow(500.0, a);   // en el universo: de ~1 a 500 años por segundo (la vida y las estrellas van a la misma escala)
        return 0.1f * (float) Math.pow(100.0, a);       // en un sistema: hasta 10 años por segundo
    }

    void setBarra(float v) {
        barra = v < 0.02f ? 0f : v;
        sim.setRate(rateOf(barra));
    }

    // ------------------------------------------------------------------ helpers de dibujo
    void shape(boolean world, ShapeType t) {
        if (curType == t && curWorld == world) return;
        if (curType != null) sr.end();
        sr.setProjectionMatrix(world ? cam.combined : ortho);
        sr.begin(t);
        curType = t; curWorld = world;
    }

    void endShape() { if (curType != null) { sr.end(); curType = null; } }

    void txt(String s, float x, float y, int al) { txt(s, x, y, al, 1f, 0.85f, 0.93f, 1f, 0.95f); }

    void txt(String s, float x, float y, int al, float sc, float r, float g, float b, float a) {
        Lbl l = new Lbl();
        l.s = s; l.x = x; l.y = y; l.al = al; l.sc = sc; l.r = r; l.g = g; l.b = b; l.a = a;
        if (zonaAct != null) l.clip = new float[]{zonaAct.x, zonaAct.y, zonaAct.w, zonaAct.h};
        labels.add(l);
    }

    void flushLabels() {
        if (labels.isEmpty()) return;
        sb.setProjectionMatrix(ortho);
        sb.begin();
        float w = 400f * U;
        boolean rec = false;
        for (Lbl l : labels) {
            if (l.clip != null) {
                sb.flush();
                Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
                Gdx.gl.glScissor((int) l.clip[0], (int) l.clip[1], (int) Math.ceil(l.clip[2]), (int) Math.ceil(l.clip[3]));
                rec = true;
            } else if (rec) {
                sb.flush();
                Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
                rec = false;
            }
            font.getData().setScale(l.sc * U * 0.85f);
            font.setColor(l.r, l.g, l.b, l.a);
            float x = l.x;
            if (l.al == Align.center) x -= w / 2; else if (l.al == Align.right) x -= w;
            font.draw(sb, l.s, x, l.y + font.getCapHeight() * 0.5f, w, l.al, false);
        }
        sb.end();
        if (rec) Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
    }

    void hit(String id, float x, float y, float w, float h) {
        Hit t = new Hit(); t.id = id; t.x = x; t.y = y; t.w = w; t.h = h;
        if (zonaAct != null) {                       // dentro de un scroll: solo cuenta la parte visible
            Zona z = zonaAct;
            float x0 = Math.max(x, z.x), y0 = Math.max(y, z.y);
            float x1 = Math.min(x + w, z.x + z.w), y1 = Math.min(y + h, z.y + z.h);
            if (x1 <= x0 || y1 <= y0) return;
            t.x = x0; t.y = y0; t.w = x1 - x0; t.h = y1 - y0; t.sc = true;
        }
        hits.add(t);
    }

    /** Abre una zona con scroll. Devuelve el desplazamiento: los elementos se colocan en (y + h + off - fila*alto). */
    float scrollBegin(String id, float x, float y, float w, float h, float contentH) {
        Zona z = new Zona(); z.id = id; z.x = x; z.y = y; z.w = w; z.h = h; z.max = Math.max(0f, contentH - h);
        zonas.add(z);
        Float o = scrollOff.get(id);
        float off = Math.max(0f, Math.min(z.max, o == null ? 0f : o));
        scrollOff.put(id, off);
        hit("zona:" + id, x, y, w, h);               // traga los toques para que no lleguen al mapa
        hits.get(hits.size() - 1).sc = true;
        endShape();
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glScissor((int) x, (int) y, (int) Math.ceil(w), (int) Math.ceil(h));
        zonaAct = z;
        return off;
    }

    void scrollEnd() {
        Zona z = zonaAct;
        if (z == null) return;
        endShape();
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
        zonaAct = null;
        if (z.max > 0f) {                            // barra indicadora
            Float o = scrollOff.get(z.id);
            float off = o == null ? 0f : o;
            float th = Math.max(16 * U, z.h * z.h / (z.h + z.max));
            float ty = z.y + z.h - th - (off / z.max) * (z.h - th);
            rrect(z.x + z.w - 4 * U, ty, 2.5f * U, th, 1.2f * U, 0.6f, 0.9f, 1f, 0.55f);
        }
    }

    boolean scrollZona(float dy) {
        for (int i = zonas.size() - 1; i >= 0; i--) {
            Zona z = zonas.get(i);
            if (ox[0] >= z.x && ox[0] <= z.x + z.w && oy[0] >= z.y && oy[0] <= z.y + z.h) {
                Float o = scrollOff.get(z.id);
                scrollOff.put(z.id, Math.max(0f, Math.min(z.max, (o == null ? 0f : o) + dy)));
                return true;
            }
        }
        return false;
    }

    void btn(String id, String text, float x, float y, float w, float h) { btn(id, text, x, y, w, h, false); }

    // ---- estilo de la interfaz (todo pasa por aquí para que las pantallas sean coherentes)
    static final float RAD = 7f;   // radio de esquina, en U

    /** Rectángulo redondeado relleno (sin solapes, para que el alfa no se doble). */
    void rrect(float x, float y, float w, float h, float rad, float r, float g, float b, float a) {
        shape(false, ShapeType.Filled);
        sr.setColor(r, g, b, a);
        rad = Math.min(rad, Math.min(w, h) / 2f);
        sr.rect(x + rad, y, w - 2 * rad, h);
        sr.rect(x, y + rad, rad, h - 2 * rad);
        sr.rect(x + w - rad, y + rad, rad, h - 2 * rad);
        sr.arc(x + rad, y + rad, rad, 180f, 90f, 8);
        sr.arc(x + w - rad, y + rad, rad, 270f, 90f, 8);
        sr.arc(x + w - rad, y + h - rad, rad, 0f, 90f, 8);
        sr.arc(x + rad, y + h - rad, rad, 90f, 90f, 8);
    }

    /** Borde redondeado. */
    void rline(float x, float y, float w, float h, float rad, float r, float g, float b, float a) {
        shape(false, ShapeType.Line);
        sr.setColor(r, g, b, a);
        rad = Math.min(rad, Math.min(w, h) / 2f);
        sr.line(x + rad, y, x + w - rad, y);
        sr.line(x + rad, y + h, x + w - rad, y + h);
        sr.line(x, y + rad, x, y + h - rad);
        sr.line(x + w, y + rad, x + w, y + h - rad);
        esquina(x + rad, y + rad, rad, 180f);
        esquina(x + w - rad, y + rad, rad, 270f);
        esquina(x + w - rad, y + h - rad, rad, 0f);
        esquina(x + rad, y + h - rad, rad, 90f);
    }

    private void esquina(float cx, float cy, float rad, float a0) {
        float px = cx + rad * MathUtils.cosDeg(a0), py = cy + rad * MathUtils.sinDeg(a0);
        for (int i = 1; i <= 6; i++) {
            float an = a0 + 15f * i;
            float qx = cx + rad * MathUtils.cosDeg(an), qy = cy + rad * MathUtils.sinDeg(an);
            sr.line(px, py, qx, qy);
            px = qx; py = qy;
        }
    }

    /** Panel estándar: fondo oscuro translúcido, borde cian suave y un hilo de luz arriba. */
    void panel(float x, float y, float w, float h, float alfa) {
        float rad = RAD * U;
        rrect(x, y, w, h, rad, 0.025f, 0.05f, 0.095f, alfa);
        rline(x, y, w, h, rad, 0.4f, 0.8f, 1f, 0.38f);
        sr.setColor(0.7f, 0.92f, 1f, 0.16f);
        sr.line(x + rad, y + h - 1.5f * U, x + w - rad, y + h - 1.5f * U);
    }

    void panel(float x, float y, float w, float h) { panel(x, y, w, h, 0.82f); }

    // ---- rejilla común de pantalla (en todas las vistas): barra superior, riel izquierdo (tiempo) y acciones abajo
    float barY() { return H - 38 * U; }                 // base de los botones de la barra superior
    float barH() { return 32 * U; }                     // alto táctil de esos botones
    float barCy() { return barY() + barH() / 2; }

    void topStrip() {
        shape(false, ShapeType.Filled);
        sr.setColor(0.02f, 0.04f, 0.08f, 0.86f);
        sr.rect(0, H - 44 * U, W, 44 * U);
        shape(false, ShapeType.Line);
        sr.setColor(0.4f, 0.8f, 1f, 0.35f);
        sr.line(0, H - 44 * U, W, H - 44 * U);
    }

    void topBar(String titulo) {
        topStrip();
        if (titulo != null) txt(titulo, W / 2, barCy(), Align.center, 0.95f, 0.88f, 0.95f, 1f, 1f);
    }

    /** Fila de acciones centrada abajo: mismo alto, ancho y separación en todas las pantallas. */
    void accionesAbajo(String[] ids, String[] textos, boolean[] activos) {
        float gp = 8 * U, bh = 38 * U;
        float bw = Math.min(108 * U, (W - 2 * 128 * U - (ids.length - 1) * gp) / ids.length);
        float x0 = (W - (ids.length * bw + (ids.length - 1) * gp)) / 2f;
        for (int i = 0; i < ids.length; i++)
            btn(ids[i], textos[i], x0 + i * (bw + gp), 6 * U, bw, bh, activos != null && activos[i]);
    }

    void btn(String id, String text, float x, float y, float w, float h, boolean activo) {
        hit(id, x, y, w, h);
        float rad = Math.min(RAD * U, h * 0.32f);
        if (activo) {
            rrect(x, y, w, h, rad, 0.10f, 0.30f, 0.37f, 0.95f);
            rline(x, y, w, h, rad, 1f, 0.82f, 0.38f, 0.95f);
        } else {
            rrect(x, y, w, h, rad, 0.045f, 0.10f, 0.17f, 0.88f);
            rline(x, y, w, h, rad, 0.4f, 0.8f, 1f, 0.55f);
        }
        sr.setColor(1f, 1f, 1f, 0.10f);
        sr.line(x + rad, y + h - 1.5f * U, x + w - rad, y + h - 1.5f * U);
        txt(text, x + w / 2, y + h / 2, Align.center, 0.9f, 0.93f, 0.97f, 1f, 1f);
    }

    void slider(String id, String label, String val, float v, float x, float y, float w) {
        sg.put(id, new float[]{x, w});
        hit(id, x - 10 * U, y - 16 * U, w + 20 * U, 32 * U);
        txt(label, x, y + 20 * U, Align.left, 0.8f, 0.7f, 0.85f, 1f, 0.9f);
        txt(val, x + w, y + 20 * U, Align.right, 0.8f, 0.92f, 0.97f, 1f, 1f);
        float th = 3f * U, fx = x + cl(v) * w;
        rrect(x, y - th / 2, w, th, th / 2, 0.2f, 0.32f, 0.45f, 0.9f);
        rrect(x, y - th / 2, Math.max(th, fx - x), th, th / 2, 0.4f, 0.8f, 1f, 0.95f);
        shape(false, ShapeType.Filled);
        sr.setColor(0.4f, 0.8f, 1f, 0.22f); sr.circle(fx, y, 11 * U, 20);
        sr.setColor(0.85f, 0.97f, 1f, 1f); sr.circle(fx, y, 7 * U, 20);
    }

    void estrella(float x, float y, float r, float tempK) {
        float[] c = bb(tempK);
        r = Math.max(r, 4 * U);
        sr.setColor(c[0], c[1], c[2], 0.07f); sr.circle(x, y, r * 4.5f, 32);
        sr.setColor(c[0], c[1], c[2], 0.12f); sr.circle(x, y, r * 2.8f, 32);
        sr.setColor(c[0], c[1], c[2], 0.22f); sr.circle(x, y, r * 1.7f, 32);
        sr.setColor(c[0], c[1], c[2], 1f); sr.circle(x, y, r, 32);
        sr.setColor(cl(c[0] + 0.35f), cl(c[1] + 0.35f), cl(c[2] + 0.35f), 0.9f); sr.circle(x, y, r * 0.7f, 24);
        sr.setColor(1f, 1f, 1f, 0.6f); sr.circle(x, y, r * 0.3f, 16);
    }

    /** Estrella según su tipo: 0 normal, 1 enana blanca, 2 púlsar, 3 agujero negro. */
    void estrellaTipo(float x, float y, float r, float tempK, int tipo) {
        shape(false, ShapeType.Filled);
        if (tipo == 0) { estrella(x, y, r, tempK); return; }
        if (tipo == 3) { agujero(x, y, r); return; }
        float[] c = bb(Math.min(tempK, 40000f));
        r = Math.max(r * 0.6f, 3 * U);
        sr.setColor(c[0], c[1], c[2], 0.10f); sr.circle(x, y, r * 5f, 32);
        sr.setColor(c[0], c[1], c[2], 0.22f); sr.circle(x, y, r * 2.6f, 32);
        sr.setColor(c[0], c[1], c[2], 1f); sr.circle(x, y, r, 24);
        sr.setColor(1f, 1f, 1f, 0.9f); sr.circle(x, y, r * 0.5f, 16);
        if (tipo == 2) haces(x, y, r);
    }

    /** Dos haces opuestos que giran: el faro de un púlsar. */
    void haces(float x, float y, float r) {
        float L = Math.max(r * 9f, 26 * U), an = reloj * 5f;
        float cx = (float) Math.cos(an), ss = (float) Math.sin(an);
        sr.setColor(0.6f, 0.85f, 1f, 0.55f);
        sr.rectLine(x - cx * L, y - ss * L, x + cx * L, y + ss * L, Math.max(1.5f * U, r * 0.45f));
    }

    /** Agujero negro: sombra negra rodeada del anillo luminoso del disco de acreción. */
    void agujero(float x, float y, float r) {
        shape(false, ShapeType.Filled);
        r = Math.max(r, 4 * U);
        sr.setColor(0.5f, 0.6f, 1f, 0.07f); sr.circle(x, y, r * 4.2f, 32);
        sr.setColor(1f, 0.55f, 0.2f, 0.25f); sr.circle(x, y, r * 2.4f, 32);
        sr.setColor(1f, 0.85f, 0.55f, 0.95f); sr.circle(x, y, r * 1.9f, 32);
        sr.setColor(0f, 0f, 0f, 1f); sr.circle(x, y, r * 1.25f, 32);
    }

    /** Agujero negro del intro, en cualquier escala: el disco tiene inclinación fija por sistema y se ve en perspectiva real. */
    void agujeroVista(float x, float y, float rpx, float dist, float rWorld, int seed) {
        float ph = ((seed * 0.6180339f) % 1f) * 6.2831855f, ti = 0.30f + 0.55f * ((seed * 0.3819660f) % 1f);
        tmp.set((float) (Math.sin(ti) * Math.cos(ph)), (float) Math.cos(ti), (float) (Math.sin(ti) * Math.sin(ph))).rot(cam.view);
        float dn = rWorld > 1e-12f ? dist / (rWorld / AgujeroNegro.R_SOMBRA) : 1.0e6f;
        agj.dibujar(this, x, y, Math.max(rpx, 4 * U), dn, tmp.x, tmp.y, tmp.z, reloj, 1f);
    }

    // ------------------------------------------------------------------ cámara 3D
    void orbitCam() {
        float cp = (float) Math.cos(pitch);
        cam.position.set(foco.x + dist * cp * (float) Math.sin(yaw), foco.y + dist * (float) Math.sin(pitch),
                foco.z + dist * cp * (float) Math.cos(yaw));
        cam.up.set(-(float) Math.sin(pitch) * (float) Math.sin(yaw), cp, -(float) Math.sin(pitch) * (float) Math.cos(yaw));
        cam.lookAt(foco.x, foco.y, foco.z);
        cam.near = Math.max(dist * 0.01f, 1e-6f);
        cam.far = 1.0e5f;                         // sin LOD: se ve todo el sistema; la precisión de profundidad se resuelve por esfera (ver dibujaSistema)
        cam.update();
    }

    float pozo(float x, float z) {
        float y = -0.3f;
        for (int i = 0; i < nW; i++) {
            float dx = x - wx[i], dz = z - wz[i];
            y -= 1.2f * (float) Math.sqrt(wm[i]) / (float) Math.sqrt(1f + (dx * dx + dz * dz) / 0.49f);
        }
        return y;
    }

    float pasoRejilla() { return dist > 120f ? 16f : dist > 60f ? 8f : dist > 30f ? 4f : dist > 14f ? 2f : 1f; }

    void rejilla(float step, float cx, float cz) {
        shape(true, ShapeType.Line);
        sr.setColor(0.22f, 0.55f, 0.9f, 0.30f);
        int n = 10, seg = 36;
        float half = n * step;
        for (int i = -n; i <= n; i++) {
            float a = i * step;
            for (int k = 0; k < seg; k++) {
                float u1 = -half + 2 * half * k / seg, u2 = -half + 2 * half * (k + 1) / seg;
                sr.line(cx + a, pozo(cx + a, cz + u1), cz + u1, cx + a, pozo(cx + a, cz + u2), cz + u2);
                sr.line(cx + u1, pozo(cx + u1, cz + a), cz + a, cx + u2, pozo(cx + u2, cz + a), cz + a);
            }
        }
    }

    /** Proyecta un círculo del plano orbital a pantalla. */
    void anillo(float cx, float cy, float cz, float r, int seg, float[] ox, float[] oy, boolean[] ok) {
        for (int k = 0; k <= seg; k++) {
            float a = 6.2831855f * k / seg;
            tmp.set(cx + r * (float) Math.cos(a), cy, cz + r * (float) Math.sin(a));
            cam.project(tmp);
            ox[k] = tmp.x; oy[k] = tmp.y; ok[k] = tmp.z >= 0 && tmp.z <= 1;
        }
    }

    final float[] r1x = new float[130], r1y = new float[130], r2x = new float[130], r2y = new float[130];
    final boolean[] r1ok = new boolean[130], r2ok = new boolean[130];

    // Zona habitable: niebla verde sin bordes. Se desvanece al acercarse (si no, tapa lo que estás mirando).
    final com.badlogic.gdx.graphics.Color hzC0 = new com.badlogic.gdx.graphics.Color(),
            hzC1 = new com.badlogic.gdx.graphics.Color(), hzC2 = new com.badlogic.gdx.graphics.Color(),
            hzC3 = new com.badlogic.gdx.graphics.Color();

    static float hzSuave(float v) { v = v < 0f ? 0f : v > 1f ? 1f : v; return v * v * (3f - 2f * v); }

    /** Intensidad de la niebla según el zoom: 0 cuando la cámara está cerca respecto a la zona, 1 cuando se ve entera. */
    float hzVisible(Snap s) { return hzSuave((dist / Math.max(s.hzOut, 1.0e-3f) - 0.6f) / 1.2f); }

    /** Perfil radial de la niebla: sube y baja suavemente, sin borde (t = 0..1 de afuera adentro de la banda ampliada). */
    static float hzPerfil(float t) { return hzSuave(t / 0.5f) * hzSuave((1f - t) / 0.5f); }

    void bandaHabitable(Snap s) {
        float vis = hzVisible(s);
        if (vis <= 0.01f) return;
        final int seg = 96, anillos = 16;
        float w = s.hzOut - s.hzIn;
        float rA = Math.max(0f, s.hzIn - 0.6f * w), rB = s.hzOut + 0.6f * w;
        shape(false, ShapeType.Filled);
        float[] px = r1x, py = r1y; boolean[] pok = r1ok;           // anillo interior de cada franja
        anillo(s.cmx, s.cmy, s.cmz, rA, seg, px, py, pok);
        float aPrev = 0f;
        for (int j = 1; j <= anillos; j++) {
            float t = (float) j / anillos;
            float r = rA + (rB - rA) * t;
            float[] qx = (px == r1x) ? r2x : r1x, qy = (px == r1x) ? r2y : r1y; boolean[] qok = (px == r1x) ? r2ok : r1ok;
            anillo(s.cmx, s.cmy, s.cmz, r, seg, qx, qy, qok);
            float aCur = 0.20f * vis * hzPerfil(t);
            hzC0.set(0.25f, 0.9f, 0.4f, aPrev); hzC1.set(0.25f, 0.9f, 0.4f, aCur);
            for (int k = 0; k < seg; k++) {
                if (!(pok[k] && pok[k + 1] && qok[k] && qok[k + 1])) continue;
                sr.triangle(px[k], py[k], qx[k], qy[k], qx[k + 1], qy[k + 1], hzC0, hzC1, hzC1);
                sr.triangle(px[k], py[k], qx[k + 1], qy[k + 1], px[k + 1], py[k + 1], hzC0, hzC1, hzC0);
            }
            px = qx; py = qy; pok = qok; aPrev = aCur;
        }
        // línea de hielo (punteada, tenue)
        shape(false, ShapeType.Line);
        anillo(s.cmx, s.cmy, s.cmz, s.frost, seg, r1x, r1y, r1ok);
        sr.setColor(0.6f, 0.85f, 1f, 0.35f * vis);
        for (int k = 0; k < seg; k += 2) if (r1ok[k] && r1ok[k + 1]) sr.line(r1x[k], r1y[k], r1x[k + 1], r1y[k + 1]);
    }

    void anilloOrbita(Snap s, float r) {
        int seg = 120;
        anillo(s.cmx, s.cmy, s.cmz, r, seg, r1x, r1y, r1ok);
        shape(false, ShapeType.Line);
        sr.setColor(1f, 0.85f, 0.4f, 0.9f);
        for (int k = 0; k < seg; k++) if (r1ok[k] && r1ok[k + 1]) sr.line(r1x[k], r1y[k], r1x[k + 1], r1y[k + 1]);
    }

    // ------------------------------------------------------------------ COSMOS
    void camCosmos() {
        orgX = 0.0; orgY = 0.0; orgZ = 0.0;
        if (nave) {
            float cpn = (float) Math.cos(shPitch);
            orgX = nx; orgY = nz; orgZ = ny;                      // sin esto la posición en float vibra lejos del centro
            cam.position.set(0f, 0f, 0f);
            cam.direction.set(cpn * (float) Math.sin(shYaw), (float) Math.sin(shPitch), cpn * (float) Math.cos(shYaw)).nor();
            float spn = (float) Math.sin(shPitch);
            cam.up.set(-spn * (float) Math.sin(shYaw), cpn, -spn * (float) Math.cos(shYaw));
            cam.up.rotate(cam.direction, -shBank * 57.29578f);
            cam.near = Math.max(0.02f, nReal * 0.01f);
            cam.far = 1.0e7f;
            cam.update();
            return;
        }
        float cp = (float) Math.cos(cpitch);
        cam.position.set(ccx + cdist * cp * (float) Math.sin(cyaw), ccz + cdist * (float) Math.sin(cpitch),
                ccy + cdist * cp * (float) Math.cos(cyaw));
        cam.up.set(-(float) Math.sin(cpitch) * (float) Math.sin(cyaw), cp, -(float) Math.sin(cpitch) * (float) Math.cos(cyaw));
        cam.lookAt(ccx, ccz, ccy);
        cam.near = Math.max(cdist * 0.01f, 0.01f);
        cam.far = Math.max(3000f, cdist * 8f);
        cam.update();
    }

    static final float PROC_CD = 6f;
    final float[] procOut = new float[3]; final long[] procSd = new long[1];
    final java.util.HashSet<Long> procHecha = new java.util.HashSet<>();
    float escalaJug = 1f;
    int procGal = -1; float procEspera, procT; boolean procOk;
    boolean procAct;                                         // este cuadro el foco se desliza a una estrella del campo
    float tgtX, tgtY, tgtZ, tgtT;                            // estrella del campo a la que te acercas (locales de la galaxia) y cuánto ha crecido (0..1)

    static float suav(float t) { t = t < 0f ? 0f : t > 1f ? 1f : t; return t * t * (3f - 2f * t); }
    // estrella del campo más cercana a la nave (dentro de una galaxia)
    final float[] navOut = new float[3]; final long[] navSd = new long[1];
    float navCampoD = Float.MAX_VALUE; long navCampoSd; boolean navCampoOk;

    void procReinicia(Galaxia g) {
        if (g.id == procGal) return;
        procGal = g.id; procHecha.clear(); procEspera = 0f; procT = 0f; procOk = false; navCampoOk = false;
    }

    /** Dentro de una galaxia: al acercarse a una estrella del campo estelar, el foco se desliza a ella y se convierte en sistema (la orden va a Sim); la zambullida normal la toma ya como sistema. */
    boolean zambullidaProc(Snap s, float dt) {
        Galaxia g = galDentro;
        if (g == null) return false;
        procReinicia(g);
        if (cdist > PROC_CD) return false;
        if (procEspera > 0f) { procEspera -= dt; return false; }
        CampoEstelar c = camposEst.get(g.id);
        if (c == null || !c.listo) return false;
        procT -= dt;
        if (procT <= 0f) {                          // la búsqueda recorre muchas celdas: se repite unas 8 veces por segundo, no en cada cuadro
            procT = 0.12f;
            procOk = c.masCercana(ccx - g.cx, ccy - g.cy, ccz - g.cz, procOut, procSd, procHecha) >= 0f;
        }
        if (!procOk) return false;
        float ex = g.cx + procOut[0] - ccx, ey = g.cy + procOut[1] - ccy, ez = g.cz + procOut[2] - ccz;
        float d = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
        if (d > Math.max(1.5f, cdist * 1.6f)) return false;
        float kk = 1f - (float) Math.exp(-3.5f * dt);
        ccx += ex * kk; ccy += ey * kk; ccz += ez * kk;
        if (cdist < 1.6f && d < 1.6f && entrarCool <= 0f) {
            sim.abrirEstrella(g.id, procSd[0], procOut[0], procOut[1], procOut[2]);
            procHecha.add(procSd[0]); procEspera = 0.8f; procT = 0f; procOk = false;
        }
        procAct = true; tgtZ = procOut[2];
        return true;
    }

    /** Al acercarse mucho, el foco se desliza al sistema más cercano; si se sigue acercando, se entra en él. */
    boolean zambullida(Snap s, float dt) {
        if (cdist > (galDentro != null ? PROC_CD : 40f)) return false;
        if (s.ns == 0) return false;
        int best = -1; float bd = Float.MAX_VALUE;
        for (int i = 0; i < s.ns; i++) {
            float dx = s.sUx[i] - ccx, dy = s.sUz[i] - ccz, dz = s.sUy[i] - ccy;
            float d = dx * dx + dy * dy + dz * dz;
            if (d < bd) { bd = d; best = i; }
        }
        if (best < 0) return false;
        float d = (float) Math.sqrt(bd);
        if (d > Math.max(6f, cdist * 1.6f)) return false;
        float kk = 1f - (float) Math.exp(-3.5f * dt);
        ccx += (s.sUx[best] - ccx) * kk; ccy += (s.sUy[best] - ccy) * kk; ccz += (s.sUz[best] - ccz) * kk;
        if (cdist < 2.2f && d < 2.5f && entrarCool <= 0f) entrarSistema(s.sId[best]);
        return true;
    }

    /** Polvo estelar de una galaxia (las estrellas que no son sistemas jugables), con su forma. Las primeras n son una muestra válida de las N. */
    float[] polvoDe(Galaxia g, int N) {
        long key = (long) g.id * 8192L + N;
        float[] d = polvoCache.get(key);
        if (d != null && d[0] == g.radio) return d;
        if (d != null) { polvoFloats -= d.length; polvoCache.remove(key); }
        d = new float[1 + N * 5];
        d[0] = g.radio;
        Random r = new Random(g.seed * 7919L + 13L);
        float[] o = new float[5];
        for (int i = 0; i < N; i++) {
            int k = 1 + i * 5;
            g.punto(r, o, r.nextFloat() < g.fBulbo);
            d[k] = o[0]; d[k + 1] = o[1]; d[k + 2] = o[2]; d[k + 3] = o[3]; d[k + 4] = 0.35f + 0.65f * r.nextFloat() + (o[4] > 0.5f ? 2f : 0f);
        }
        polvoCache.put(key, d); polvoFloats += d.length;
        while (polvoFloats > POLVO_MAX_FLOATS && polvoCache.size() > 1) {
            java.util.Iterator<Map.Entry<Long, float[]>> it = polvoCache.entrySet().iterator();
            Map.Entry<Long, float[]> e = it.next();
            polvoFloats -= e.getValue().length; it.remove();
        }
        return d;
    }

    // ------------------------------------------------------------------ INTERIOR DE GALAXIA
    /** Dentro de una galaxia: cielo de fondo en lugar del resto del cosmos + su campo estelar completo. */
    void dibujaDentroGalaxia(Snap s, Galaxia g) {
        float tanf = (float) Math.tan(Math.toRadians(cam.fieldOfView) * 0.5);
        pickN = 0;                                    // las demás galaxias son decoración: no se tocan
        dibujaCielo(s.cosmosSeed);
        dibujaEstrellasGalaxia(g, tanf);
        dibujaGalaxia(g, s.t, tanf);                  // núcleo y nombre (el polvo viejo se salta: lo reemplaza el campo estelar)
    }

    CampoEstelar campoDe(Galaxia g) {
        CampoEstelar c = camposEst.get(g.id);
        if (c != null && c.seed == g.seed && c.R == g.radio) return c;
        c = new CampoEstelar(g);                  // barato: solo normaliza la densidad; los nodos se calculan al mirarlos
        camposEst.put(g.id, c);
        return c;
    }

    void dibujaEstrellasGalaxia(Galaxia g, float tanf) {
        CampoEstelar c = campoDe(g);
        if (!c.listo) return;
        cfE = c;
        cfX = (float) (g.cx - orgX); cfY = (float) (g.cz - orgY); cfZ = (float) (g.cy - orgZ);
        cfPxu = H / (2f * tanf);
        cfDotA = (2.4f * U) * (2.4f * U);
        estDib = 0; epN = 0;
        int n = CampoEstelar.N0 >> (CampoEstelar.NIV - 1);
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) nodoEst(CampoEstelar.NIV - 1, i, j);
        if (estDib > 36000) estK = Math.max(0.05f, estK * 0.85f); else if (estDib < 22000) estK = Math.min(1f, estK * 1.08f + 0.002f);
        estrellaMeta();
    }

    /** La estrella del campo a la que te acercas: un punto que crece (y su halo) mientras el resto se apaga. */
    void estrellaMeta() {
        if (tgtT <= 0.01f) return;
        float[] m = cam.combined.val;
        float wx = cfX + tgtX, wy = cfY + tgtZ, wz = cfZ + tgtY;
        float cw = m[3] * wx + m[7] * wy + m[11] * wz + m[15];
        if (cw <= 0.01f) return;
        float px = (m[0] * wx + m[4] * wy + m[8] * wz + m[12]) / cw, py = (m[1] * wx + m[5] * wy + m[9] * wz + m[13]) / cw;
        float qx = (px * 0.5f + 0.5f) * W, qy = (py * 0.5f + 0.5f) * H;
        float rc = (0.65f + 18f * tgtT) * U;
        sr.setColor(1f, 0.95f, 0.85f, 0.10f * tgtT); sr.circle(qx, qy, rc * 4f, 24);
        sr.setColor(1f, 0.95f, 0.85f, 0.25f * tgtT); sr.circle(qx, qy, rc * 2f, 20);
        sr.setColor(1f, 0.97f, 0.9f, 1f); sr.circle(qx, qy, rc, 16);
    }

    /** Un nodo de la pirámide: si se ve grande se abre en sus 4 hijas; si no, se dibuja como unas pocas estrellas que representan a todas. */
    void nodoEst(int L, int i, int j) {
        CampoEstelar c = cfE;
        int n = CampoEstelar.N0 >> L;
        if (estDib > 60000 || !c.nodo(L, i, j, nodoV)) return;
        float cn = nodoV[0], zsd = nodoV[1], cmed = nodoV[2], zmed = 0f;
        float S = 2f * c.R / n;
        float wx = cfX + (-c.R + (i + 0.5f) * S), wy = cfY + zmed, wz = cfZ + (-c.R + (j + 0.5f) * S);
        float dx = wx - cam.position.x, dy = wy - cam.position.y, dz = wz - cam.position.z;
        float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float half = S * 0.75f + zsd * 2f;
        float[] m = cam.combined.val;
        float sizePx = S * cfPxu / Math.max(d, 1e-3f);
        boolean cerca = d < S * 1.5f;
        if (d >= half * 1.5f) {
            float cw0 = m[3] * wx + m[7] * wy + m[11] * wz + m[15];
            if (cw0 <= 0.01f) return;
            float rp = half * cfPxu / Math.max(d, 1e-3f);
            float qx = ((m[0] * wx + m[4] * wy + m[8] * wz + m[12]) / cw0 * 0.5f + 0.5f) * W;
            float qy = ((m[1] * wx + m[5] * wy + m[9] * wz + m[13]) / cw0 * 0.5f + 0.5f) * H;
            if (qx < -rp || qx > W + rp || qy < -rp || qy > H + rp) return;
        }
        if (L > 0 && (cerca || sizePx > 12f * U)) {
            int i2 = i * 2, j2 = j * 2;
            nodoEst(L - 1, i2, j2); nodoEst(L - 1, i2 + 1, j2); nodoEst(L - 1, i2, j2 + 1); nodoEst(L - 1, i2 + 1, j2 + 1);
            return;
        }
        int nd = (int) Math.min(Math.min(cn, 1500f), Math.max(1f, sizePx * sizePx / cfDotA * estK));
        if (nd < 1) nd = 1;
        float wgt = cn / nd;
        float lg = (float) Math.log10(Math.max(wgt, 1f));
        float base = clamp(0.10f + 0.20f * lg, 0.10f, 0.9f);
        float szb = (0.45f + 0.12f * lg) * U;
        float R0 = -c.R;
        int hb = c.seed * 0x9E3779B1 ^ (L * 0x85EBCA6B) ^ (i * 73856093) ^ (j * 19349663);
        for (int q = 0; q < nd; q++) {
            int h0 = CampoEstelar.mix(hb + q * 0x2545F491);
            int h1 = CampoEstelar.mix(h0 + 0x68E31DA4), h2 = CampoEstelar.mix(h1 + 0x1B873593), h3 = CampoEstelar.mix(h2 + 0x2C1B3C6D), h4 = CampoEstelar.mix(h3 + 0x297A2D39);
            float lx = R0 + (i + CampoEstelar.u01(h0)) * S, ly = R0 + (j + CampoEstelar.u01(h1)) * S;
            float lz = zmed + (CampoEstelar.u01(h2) + CampoEstelar.u01(h3) - 1f) * zsd * 2.4f;
            float px0 = cfX + lx, py0 = cfY + lz, pz0 = cfZ + ly;
            float cw = m[3] * px0 + m[7] * py0 + m[11] * pz0 + m[15];
            if (cw <= 0.01f) continue;
            float px = (m[0] * px0 + m[4] * py0 + m[8] * pz0 + m[12]) / cw, py = (m[1] * px0 + m[5] * py0 + m[9] * pz0 + m[13]) / cw;
            if (px < -1.05f || px > 1.05f || py < -1.05f || py > 1.05f) continue;
            float u4 = CampoEstelar.u01(h4), lum = u4 * u4 * u4;
            float cc = clamp(cmed + (CampoEstelar.u01(h4 * 31 + 7) - 0.5f) * 0.35f, 0f, 1f);
            sr.setColor(0.55f + 0.45f * cc, 0.62f + 0.18f * cc, 1f - 0.45f * cc, Math.min(1f, base * (0.55f + 0.45f * u4) + lum * 0.4f) * (1f - 0.6f * tgtT));
            float sz = szb * (0.8f + 0.9f * lum) * (1f - 0.3f * tgtT);
            sr.rect((px * 0.5f + 0.5f) * W - sz / 2, (py * 0.5f + 0.5f) * H - sz / 2, sz, sz);
            estDib++;
            if (epN < EPK_MAX) {
                epX[epN] = (px * 0.5f + 0.5f) * W; epY[epN] = (py * 0.5f + 0.5f) * H;
                epLx[epN] = lx; epLy[epN] = ly; epLz[epN] = lz; epL[epN] = (byte) L;
                epId[epN] = L == 0 ? (((long) h0 << 32) ^ (h1 & 0xFFFFFFFFL) ^ ((long) c.seed * 0x9E3779B97F4A7C15L)) : 0L;
                epN++;
            }
        }
    }

    /** Cielo de fondo (infinitamente lejos): estrellas con una banda tipo Vía Láctea, galaxias lejanas y nebulosas tenues. Depende solo de la semilla del universo. */
    void construirCielo(long seed) {
        Random r = new Random(seed * 0x9E3779B97F4A7C15L + 0xC1E10L);
        int NS = 2600; skyStar = new float[NS * 7];
        for (int i = 0; i < NS; i++) {
            float x, y, z;
            if (r.nextFloat() < 0.4f) {                                   // banda densa
                float ph = r.nextFloat() * 6.2831855f, zb = (float) r.nextGaussian() * 0.16f;
                zb = clamp(zb, -0.95f, 0.95f);
                float q = (float) Math.sqrt(1f - zb * zb), bx = q * (float) Math.cos(ph), by = zb, bz = q * (float) Math.sin(ph);
                float ct = 0.88f, st = 0.48f;                              // inclinación de la banda
                x = bx; y = by * ct - bz * st; z = by * st + bz * ct;
            } else {
                z = 2f * r.nextFloat() - 1f; float ph = r.nextFloat() * 6.2831855f, q = (float) Math.sqrt(1f - z * z);
                x = q * (float) Math.cos(ph); y = z; z = q * (float) Math.sin(ph);
            }
            float b = r.nextFloat(); b = b * b * b;
            int o = i * 7;
            skyStar[o] = x; skyStar[o + 1] = y; skyStar[o + 2] = z;
            skyStar[o + 3] = 0.5f + 1.0f * b; skyStar[o + 4] = 0.22f + 0.7f * b; skyStar[o + 5] = r.nextFloat(); skyStar[o + 6] = r.nextFloat() * 6.2831855f;
        }
        int NG = 36; skyGal = new float[NG * 7];
        for (int i = 0; i < NG; i++) {
            float z = 2f * r.nextFloat() - 1f, ph = r.nextFloat() * 6.2831855f, q = (float) Math.sqrt(1f - z * z);
            int o = i * 7; float f = r.nextFloat();
            skyGal[o] = q * (float) Math.cos(ph); skyGal[o + 1] = z; skyGal[o + 2] = q * (float) Math.sin(ph);
            skyGal[o + 3] = 1.5f + 5f * f * f; skyGal[o + 4] = r.nextInt(5); skyGal[o + 5] = r.nextFloat() * 3.14159f; skyGal[o + 6] = 0.35f + 0.5f * r.nextFloat();
        }
        int NB = 6; skyNeb = new float[NB * 7];
        for (int i = 0; i < NB; i++) {
            float z = 2f * r.nextFloat() - 1f, ph = r.nextFloat() * 6.2831855f, q = (float) Math.sqrt(1f - z * z);
            int o = i * 7;
            skyNeb[o] = q * (float) Math.cos(ph); skyNeb[o + 1] = z; skyNeb[o + 2] = q * (float) Math.sin(ph);
            skyNeb[o + 3] = 0.15f + 0.25f * r.nextFloat();
            skyNeb[o + 4] = 0.3f + 0.4f * r.nextFloat(); skyNeb[o + 5] = 0.25f + 0.3f * r.nextFloat(); skyNeb[o + 6] = 0.5f + 0.5f * r.nextFloat();
        }
    }

    void dibujaCielo(long seed) {
        if (skyStar == null || skySeed != seed) { construirCielo(seed); skySeed = seed; }
        float[] m = cam.combined.val;
        for (int o = 0; o < skyNeb.length; o += 7) {
            float dx = skyNeb[o], dy = skyNeb[o + 1], dz = skyNeb[o + 2];
            float cw = m[3] * dx + m[7] * dy + m[11] * dz;
            if (cw <= 0.001f) continue;
            float x = ((m[0] * dx + m[4] * dy + m[8] * dz) / cw * 0.5f + 0.5f) * W, y = ((m[1] * dx + m[5] * dy + m[9] * dz) / cw * 0.5f + 0.5f) * H;
            float rr = skyNeb[o + 3] * H;
            sr.setColor(skyNeb[o + 4], skyNeb[o + 5], skyNeb[o + 6], 0.03f); sr.circle(x, y, rr, 24);
            sr.setColor(skyNeb[o + 4], skyNeb[o + 5], skyNeb[o + 6], 0.035f); sr.circle(x, y, rr * 0.55f, 20);
        }
        for (int o = 0; o < skyStar.length; o += 7) {
            float dx = skyStar[o], dy = skyStar[o + 1], dz = skyStar[o + 2];
            float cw = m[3] * dx + m[7] * dy + m[11] * dz;
            if (cw <= 0.001f) continue;
            float px = (m[0] * dx + m[4] * dy + m[8] * dz) / cw, py = (m[1] * dx + m[5] * dy + m[9] * dz) / cw;
            if (px < -1.02f || px > 1.02f || py < -1.02f || py > 1.02f) continue;
            float cc = skyStar[o + 5], tw = 0.82f + 0.18f * (float) Math.sin(reloj * 1.4f + skyStar[o + 6]);
            sr.setColor(0.7f + 0.3f * cc, 0.8f + 0.1f * cc, 1f - 0.3f * cc, skyStar[o + 4] * tw);
            float sz = skyStar[o + 3] * U;
            sr.rect((px * 0.5f + 0.5f) * W - sz / 2, (py * 0.5f + 0.5f) * H - sz / 2, sz, sz);
        }
        for (int o = 0; o < skyGal.length; o += 7) {
            float dx = skyGal[o], dy = skyGal[o + 1], dz = skyGal[o + 2];
            float cw = m[3] * dx + m[7] * dy + m[11] * dz;
            if (cw <= 0.001f) continue;
            float px = (m[0] * dx + m[4] * dy + m[8] * dz) / cw, py = (m[1] * dx + m[5] * dy + m[9] * dz) / cw;
            if (px < -1.05f || px > 1.05f || py < -1.05f || py > 1.05f) continue;
            float x = (px * 0.5f + 0.5f) * W, y = (py * 0.5f + 0.5f) * H, rr = skyGal[o + 3] * U, al = skyGal[o + 6];
            float[] ct = COL_TIPO[(int) skyGal[o + 4]];
            float ca = (float) Math.cos(skyGal[o + 5]), sa = (float) Math.sin(skyGal[o + 5]);
            sr.setColor(ct[0], ct[1], ct[2], 0.05f * al); sr.circle(x, y, rr, 14);
            sr.setColor(ct[0], ct[1], ct[2], 0.07f * al);
            sr.circle(x + ca * rr * 0.45f, y + sa * rr * 0.45f, rr * 0.6f, 12); sr.circle(x - ca * rr * 0.45f, y - sa * rr * 0.45f, rr * 0.6f, 12);
            sr.setColor(1f, 0.93f, 0.78f, 0.5f * al); sr.circle(x, y, Math.max(rr * 0.18f, 0.8f * U), 8);
        }
    }

    /** Dibuja una galaxia cercana con todo detalle: polvo con su forma, núcleo con tamaño real y nombre. */
    void dibujaGalaxia(Galaxia g, double t, float tanf) {
        float R = g.radio, Rn = g.radioNucleo();
        float cx = (float) (g.cx - orgX), cy = (float) (g.cy - orgZ), cz = (float) (g.cz - orgY);   // relativas al origen flotante
        float[] m = cam.combined.val;
        tmp.set(cx, cz, cy);
        float dc = cam.position.dst(tmp);
        float pxPorU = H / (2f * tanf * Math.max(dc, 1e-3f));
        float rpx = R * pxPorU;
        float dust = clamp(1.4f - rpx / (H * 1.2f), 0f, 1f);       // si estás dentro, el polvo se pierde entre los sistemas
        if (dust > 0.02f && rpx >= 40f && g != galDentro) {
            float[] d = null;
            int N = Math.max(400, Math.min(4200, (int) (rpx * 10f)));
            N = N <= 700 ? 700 : N <= 1500 ? 1500 : N <= 3000 ? 3000 : 4200;
            d = polvoDe(g, N);
            float comp = Math.min(2.2f, (float) Math.sqrt(4200f / N));
            for (int i = 0; i < N; i++) {
                int o = 1 + i * 5;
                float rad = d[o];
                boolean brz = d[o + 4] > 1.5f;
                float a = d[o + 1] + (brz ? (float) ((g.velocidadPatron() * t) % 6.283185307179586) : g.giro(rad, t));
                float wx = cx + rad * (float) Math.cos(a), wy = cz + d[o + 2], wz = cy + rad * (float) Math.sin(a);
                float cw = m[3] * wx + m[7] * wy + m[11] * wz + m[15];
                if (cw <= 0.01f) continue;
                float px = (m[0] * wx + m[4] * wy + m[8] * wz + m[12]) / cw, py = (m[1] * wx + m[5] * wy + m[9] * wz + m[13]) / cw;
                if (px < -1.1f || px > 1.1f || py < -1.1f || py > 1.1f) continue;
                float c = d[o + 3], br = brz ? d[o + 4] - 2f : d[o + 4];
                sr.setColor(0.55f + 0.45f * c, 0.62f + 0.18f * c, 1f - 0.45f * c, Math.min(1f, (0.20f + 0.45f * br) * dust * comp));
                float sz = (1.1f + 1.2f * br) * U;
                sr.rect((px * 0.5f + 0.5f) * W - sz / 2, (py * 0.5f + 0.5f) * H - sz / 2, sz, sz);
            }
        }
        tmp.set(cx, cz, cy);
        cam.project(tmp);
        if (tmp.z < 0f || tmp.z > 1f) return;
        float rn = Rn * pxPorU;                                           // el núcleo tiene tamaño real: es una región, no un punto
        float fade = clamp(1.6f - rn / (H * 1.4f), 0f, 1f);
        if (fade > 0.01f) {
            float[] cc = {1f, 0.80f, 0.50f};
            if (rpx < 40f) {                                              // lejos: el disco entero como un halo tenue
                float[] ct = COL_TIPO[g.tipo];
                sr.setColor(ct[0], ct[1], ct[2], 0.07f * fade); sr.circle(tmp.x, tmp.y, Math.max(rpx, 3f * U), 24);
                sr.setColor(ct[0], ct[1], ct[2], 0.10f * fade); sr.circle(tmp.x, tmp.y, Math.max(rpx * 0.55f, 2.5f * U), 24);
            }
            for (int k = 0; k < 6; k++) {
                float f = 1.5f - 0.22f * k;
                sr.setColor(cc[0], cc[1] - 0.04f * k, cc[2] + 0.05f * k, (0.035f + 0.02f * k) * fade);
                sr.circle(tmp.x, tmp.y, Math.max(rn * f, 2.5f * U), 40);
            }
            sr.setColor(1f, 0.97f, 0.88f, 0.55f * fade); sr.circle(tmp.x, tmp.y, Math.max(rn * 0.16f, 2f * U), 20);
        }
        if (rpx >= 14f && rn < 0.9f * H) txt(g.nombre, tmp.x, tmp.y - Math.max(rn * 1.7f, 18 * U), Align.center, 0.95f, 0.9f, 0.95f, 1f, 0.9f * clamp(1.4f - rn / (0.9f * H), 0f, 1f) * clamp((rpx - 14f) / 20f, 0f, 1f));
    }

    /**
     * Todo el campo de galaxias. Lejos (la gran mayoría) cada una es un punto o un brillo calculado desde sus pocos floats; solo las
     * que se ven grandes se convierten en objeto, con polvo y nombre. Las galaxias colocadas a mano vienen en la foto de la simulación.
     */
    void dibujaCampoGalactico(Snap s) {
        if (cosmosR == null || cosmosR.semilla != s.cosmosSeed) {
            final Cosmos cc = new Cosmos(s.cosmosSeed);
            cosmosR = cc; galObj.clear(); nubeR = null; galDentro = null; camposEst.clear();
            Thread th = new Thread(() -> { long tn = System.nanoTime(); float[] nb = cc.nube(); Depur.NUBE.add(System.nanoTime() - tn); if (cosmosR == cc) nubeR = nb; }, "adeus-nube");
            th.setDaemon(true); th.start();
        }
        if (galDentro != null) {
            Galaxia gd = galDentro;
            if (!Galaxia.esProcedural(gd.id) && s.gCopia != null)          // las colocadas a mano vienen en cada foto: se toma la copia vigente
                for (int q = 0; q < s.ng; q++) if (s.gCopia[q] != null && s.gCopia[q].id == gd.id) { gd = s.gCopia[q]; galDentro = gd; break; }
            gd.actualizar(s.t);
            float ddx = (float) (gd.cx - orgX) - cam.position.x, ddy = (float) (gd.cz - orgY) - cam.position.y, ddz = (float) (gd.cy - orgZ) - cam.position.z;
            if (Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz) <= gd.radio * G_SALE) { dibujaDentroGalaxia(s, gd); return; }
            galDentro = null;
        }
        galCand = null; galCandRel = Float.MAX_VALUE;
        float tanf = (float) Math.tan(Math.toRadians(cam.fieldOfView) * 0.5);
        float[] m = cam.combined.val;
        float campx = cam.position.x, campy = cam.position.y, campz = cam.position.z;
        pickN = 0; epN = 0;
        final float[] fw = {cam.direction.x, cam.direction.y, cam.direction.z}, up = {cam.up.x, cam.up.y, cam.up.z};
        float rgx = fw[1] * up[2] - fw[2] * up[1], rgy = fw[2] * up[0] - fw[0] * up[2], rgz = fw[0] * up[1] - fw[1] * up[0];
        float tanx = tanf * W / H, rc = Cosmos.CELDA * 0.85f;
        int puntos = 0;
        final int RL = Cosmos.RLOC, ic = Cosmos.celdaDe(ccx), jc = Cosmos.celdaDe(ccy), kc = Cosmos.celdaDe(ccz);
        for (int k = Math.max(-Cosmos.RZ, kc - RL); k <= Math.min(Cosmos.RZ, kc + RL); k++) for (int j = Math.max(-Cosmos.RXY, jc - RL); j <= Math.min(Cosmos.RXY, jc + RL); j++) for (int i = Math.max(-Cosmos.RXY, ic - RL); i <= Math.min(Cosmos.RXY, ic + RL); i++) {
            if (!Cosmos.dentro(i, j, k)) continue;
            float ex = (float) (i * (double) Cosmos.CELDA - orgX - campx), ey = (float) (k * (double) Cosmos.CELDA - orgY - campy), ez = (float) (j * (double) Cosmos.CELDA - orgZ - campz);
            float vz = ex * fw[0] + ey * fw[1] + ez * fw[2];
            if (vz < -rc) continue;
            float vx = ex * rgx + ey * rgy + ez * rgz, vy = ex * up[0] + ey * up[1] + ez * up[2];
            float vzp = Math.max(vz, 0f);
            if (Math.abs(vx) > vzp * tanx + rc * 1.5f || Math.abs(vy) > vzp * tanf + rc * 1.5f) continue;
            float[] d = cosmosR.celda(i, j, k);
            for (int o = 0, n = 0; o < d.length; o += Cosmos.STR, n++) {
                Cosmos.posicion(d, o, s.t, posG);
                float wx = (float) (posG[0] - orgX), wy = (float) (d[o + 2] - orgY), wz = (float) (posG[1] - orgZ), R = d[o + 3];
                float dx = wx - campx, dy = wy - campy, dz = wz - campz;
                float dc = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                float rpx = R * H / (2f * tanf * Math.max(dc, 1e-3f));
                float cw0 = m[3] * wx + m[7] * wy + m[11] * wz + m[15];
                if (cw0 > 0.01f && pickN < PICK_MAX) {                    // candidata a ser tocada
                    float qx = ((m[0] * wx + m[4] * wy + m[8] * wz + m[12]) / cw0 * 0.5f + 0.5f) * W;
                    float qy = ((m[1] * wx + m[5] * wy + m[9] * wz + m[13]) / cw0 * 0.5f + 0.5f) * H;
                    if (qx > -0.2f * W && qx < 1.2f * W && qy > -0.2f * H && qy < 1.2f * H) {
                        pickX[pickN] = qx; pickY[pickN] = qy; pickR[pickN] = rpx; pickId[pickN] = Cosmos.idDe(i, j, k, n);
                        pickUx[pickN] = posG[0]; pickUy[pickN] = posG[1]; pickUz[pickN] = d[o + 2]; pickRad[pickN] = R;
                        pickN++;
                    }
                }
                if (rpx >= 14f) {
                    int id = Cosmos.idDe(i, j, k, n);
                    Galaxia g = galObj.get(id);
                    if (g == null) { g = cosmosR.aGalaxia(i, j, k, n, d, o, s.t); galObj.put(id, g); }
                    g.actualizar(s.t);
                    if (dc < g.radio * G_ENTRA && dc / g.radio < galCandRel) { galCandRel = dc / g.radio; galCand = g; }
                    dibujaGalaxia(g, s.t, tanf);
                    continue;
                }
                float cw = m[3] * wx + m[7] * wy + m[11] * wz + m[15];
                if (cw <= 0.01f) continue;
                float px = (m[0] * wx + m[4] * wy + m[8] * wz + m[12]) / cw, py = (m[1] * wx + m[5] * wy + m[9] * wz + m[13]) / cw;
                if (px < -1.05f || px > 1.05f || py < -1.05f || py > 1.05f) continue;
                float sx = (px * 0.5f + 0.5f) * W, sy = (py * 0.5f + 0.5f) * H;
                float[] ct = COL_TIPO[(int) d[o + 4]];
                if (rpx < 3f) {
                    if (rpx < 1f) {
                        int hh = (i * 73856093) ^ (j * 19349663) ^ (k * 83492791) ^ (n * 2654435);
                        hh ^= hh >>> 13; hh *= 0x5bd1e995; hh ^= hh >>> 15;
                        if ((hh & 1023) >= (int) (galKeep * 1024f)) continue;
                    }
                    puntos++;                                           // un punto
                    float sz = (1.6f + 0.5f * rpx) * U;
                    sr.setColor(ct[0], ct[1], ct[2], 0.45f + 0.15f * rpx);
                    sr.rect(sx - sz / 2, sy - sz / 2, sz, sz);
                } else {                                                  // un brillo: halo del disco y núcleo
                    sr.setColor(ct[0], ct[1], ct[2], 0.09f); sr.circle(sx, sy, rpx, 16);
                    sr.setColor(ct[0], ct[1], ct[2] * 0.9f, 0.14f); sr.circle(sx, sy, rpx * 0.55f, 16);
                    sr.setColor(1f, 0.92f, 0.75f, 0.45f); sr.circle(sx, sy, Math.max(rpx * FNUC_TIPO[(int) d[o + 4]] * 2f, 1.6f * U), 12);
                }
            }
        }
        float[] nb = nubeR;
        if (nb != null) {
            for (int q = 0; q < nb.length; q += 4) {
                float ax = nb[q], ay = nb[q + 2], az = nb[q + 1];
                if (Math.abs(Cosmos.celdaDe(ax) - ic) <= RL && Math.abs(Cosmos.celdaDe(az) - jc) <= RL && Math.abs(Cosmos.celdaDe(ay) - kc) <= RL) continue;
                float wx = (float) (ax - orgX), wy = (float) (ay - orgY), wz = (float) (az - orgZ);
                float cw = m[3] * wx + m[7] * wy + m[11] * wz + m[15];
                if (cw <= 0.01f) continue;
                float px = (m[0] * wx + m[4] * wy + m[8] * wz + m[12]) / cw, py = (m[1] * wx + m[5] * wy + m[9] * wz + m[13]) / cw;
                if (px < -1.05f || px > 1.05f || py < -1.05f || py > 1.05f) continue;
                float sz = 1.7f * U;
                sr.setColor(0.8f, 0.86f, 1f, 0.3f + 0.4f * nb[q + 3]);
                sr.rect((px * 0.5f + 0.5f) * W - sz / 2, (py * 0.5f + 0.5f) * H - sz / 2, sz, sz);
            }
        }
        if (s.gCopia != null) for (int q = 0; q < s.ng; q++) {           // galaxias colocadas a mano: también se puede entrar en ellas
            Galaxia gc = s.gCopia[q];
            if (gc == null || gc.radio <= 0f) continue;
            float ex = (float) (gc.cx - orgX) - campx, ey = (float) (gc.cz - orgY) - campy, ez = (float) (gc.cy - orgZ) - campz;
            float dcg = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
            if (dcg < gc.radio * G_ENTRA && dcg / gc.radio < galCandRel) { galCandRel = dcg / gc.radio; galCand = gc; }
        }
        galDentro = galCand;
        if (puntos > 30000) galKeep = Math.max(0.01f, galKeep * 0.85f); else if (puntos < 18000) galKeep = Math.min(1f, galKeep * 1.1f + 0.002f);
        if (s.gCopia != null) for (int q = 0; q < s.ng; q++) if (s.gCopia[q] != null) dibujaGalaxia(s.gCopia[q], s.t, tanf);
    }

    void dibujaCosmos() {
        Snap s = snap;
        float dt = Math.min(0.1f, Gdx.graphics.getDeltaTime());
        if (entrarCool > 0f) entrarCool -= dt;
        cdist = Math.max(0.4f, Math.min(CD_MAX, cdist));
        if (camAnim) {                                          // viaje hacia la galaxia tocada (zoom en escala logarítmica)
            float k = 1f - (float) Math.exp(-3f * dt);
            ccx += (camTx - ccx) * k; ccy += (camTy - ccy) * k; ccz += (camTz - ccz) * k;
            cdist = (float) (cdist * Math.pow(camTd / cdist, k));
            if (Math.abs(camTd / cdist - 1f) < 0.01f && Math.abs(camTx - ccx) + Math.abs(camTy - ccy) + Math.abs(camTz - ccz) < camTd * 0.01f) camAnim = false;
        }
        if (nave) navActualizar(s, dt);
        sim.enfoque(ccx, ccy, ccz, cdist);
        if (viajeFondo && !camAnim) { viajeFondo = false; tocarGalaxia(W / 2f, H / 2f); }
        if (estFase > 0) estViaje(s, dt);
        procAct = false;
        if (!colocando && !nave) { if (!zambullida(s, dt) && galDentro != null) zambullidaProc(s, dt); }
        tgtT = 0f;                                          // acercamiento visual: las estrellas son puntos diminutos; la que tienes delante crece y el resto se apaga
        if (galDentro != null) {
            Galaxia gt = galDentro;
            if (nave) {
                if (navCampoOk && navCampoD < navDSsis) {
                    float ex = gt.cx + navOut[0] - (float) nx, ey = gt.cy + navOut[1] - (float) ny, ez = gt.cz + navOut[2] - (float) nz;
                    tgtX = navOut[0]; tgtY = navOut[1]; tgtZ = navOut[2];
                    tgtT = suav(1f - (float) Math.sqrt(ex * ex + ey * ey + ez * ez) / 8f);
                }
            } else if (procAct) {
                tgtX = procOut[0]; tgtY = procOut[1]; tgtZ = procOut[2];
                tgtT = suav(1f - cdist / 8f);
            }
        }
        if (vista != Vista.COSMOS) return;                       // acabamos de entrar en un sistema
        camCosmos();
        cscale = H / (2f * (float) Math.tan(Math.toRadians(cam.fieldOfView) * 0.5) * cdist);
        prepararArreglos(s.ns + 1);

        // plano de referencia y líneas de caída: dan la sensación de altura
        float step = (float) Math.pow(10.0, Math.floor(Math.log10(Math.max(cdist, 1f) / 3f)));
        float g0x = Math.round(ccx / step) * step, g0z = Math.round(ccy / step) * step;
        int N = 12;
        shape(true, ShapeType.Line);
        sr.setColor(0.25f, 0.5f, 0.7f, 0.13f);
        for (int k = -N; k <= N && !nave; k++) {
            sr.line(g0x + k * step, 0f, g0z - N * step, g0x + k * step, 0f, g0z + N * step);
            sr.line(g0x - N * step, 0f, g0z + k * step, g0x + N * step, 0f, g0z + k * step);
        }
        for (int i = 0; i < s.ns && cdist <= 4000f && !nave; i++) {
            if (Math.abs(s.sUz[i]) < 0.05f) continue;
            float[] c = bb(s.sTemp[i]);
            sr.setColor(c[0], c[1], c[2], 0.35f);
            sr.line(s.sUx[i], 0f, s.sUy[i], s.sUx[i], s.sUz[i], s.sUy[i]);
        }
        if (colocando) lineasFantasma();

        for (int i = 0; i < s.ns; i++) {
            sv[i] = false;
            tmp.set((float) (s.sUx[i] - orgX), (float) (s.sUz[i] - orgY), (float) (s.sUy[i] - orgZ));
            float d = cam.position.dst(tmp);
            cam.project(tmp);
            if (tmp.z < 0f || tmp.z > 1f || tmp.x < -80 || tmp.x > W + 80 || tmp.y < -80 || tmp.y > H + 80) continue;
            sv[i] = true; sx[i] = tmp.x; sy[i] = tmp.y; sd[i] = d;
        }
        shape(false, ShapeType.Filled);
        dibujaCampoGalactico(s);
        for (int i = 0; i < s.ns; i++) {
            if (!sv[i]) continue;
            boolean enGal = galDentro != null;
            float tt = 0f;
            if (enGal) {
                if (nave) tt = suav(1f - sd[i] / 8f);
                else {
                    float dfx = (float) (s.sUx[i] - ccx), dfy = (float) (s.sUy[i] - ccy), dfz = (float) (s.sUz[i] - ccz);
                    tt = suav(1f - (float) Math.sqrt(dfx * dfx + dfy * dfy + dfz * dfz) / 1.5f) * suav(1f - cdist / 8f);
                }
            }
            float k = enGal ? 0.3f + 1.6f * tt : clamp(78f / sd[i], 0.45f, 2.6f);
            float x = sx[i], y = sy[i];
            float[] c = bb(s.sTemp[i]);
            boolean conVida = visitante && s.sVida != null && s.sVida[i] > 0;
            if (conVida) {                                      // mundo con vida: halo verde que late
                sr.setColor(0.3f, 1f, 0.5f, 0.16f + 0.10f * (float) Math.sin(reloj * 3f + i));
                sr.circle(x, y, 24 * U * k, 28);
                sr.setColor(0.4f, 1f, 0.6f, 0.38f);
                sr.circle(x, y, 11 * U * k, 24);
            }
            if (s.sTipo[i] == 3) agujeroVista(x, y, enGal ? (1.2f + 12f * tt) * U : 3.2f * U * (nave ? clamp(78f / sd[i], 0.45f, 14f) : k), 1.0e6f, 1f, s.sId[i]);
            else if (enGal) {                                   // dentro de una galaxia: punto diminuto, crece solo al acercarte
                float rc = (0.65f + 18f * tt) * U;
                if (tt > 0.01f) {
                    sr.setColor(c[0], c[1], c[2], 0.10f * tt); sr.circle(x, y, rc * 4f, 24);
                    sr.setColor(c[0], c[1], c[2], 0.25f * tt); sr.circle(x, y, rc * 2f, 20);
                }
                sr.setColor(cl(c[0] + 0.4f), cl(c[1] + 0.4f), cl(c[2] + 0.4f), 1f);
                if (rc < 1.6f * U) { float q2 = Math.max(rc, 0.8f * U); sr.rect(x - q2, y - q2, 2f * q2, 2f * q2); }
                else sr.circle(x, y, rc, 16);
                if (s.sTipo[i] == 2 && tt > 0.1f) haces(x, y, rc);
            } else if (sd[i] > 450f) {
                sr.setColor(c[0], c[1], c[2], 0.85f);
                float q = 1.6f * U;
                sr.rect(x - q, y - q, 2f * q, 2f * q);
            } else if (sd[i] > 150f) {
                sr.setColor(c[0], c[1], c[2], 0.22f); sr.circle(x, y, 8 * U * k, 12);
                sr.setColor(cl(c[0] + 0.4f), cl(c[1] + 0.4f), cl(c[2] + 0.4f), 1f); sr.circle(x, y, 2.6f * U * k, 8);
                if (s.sTipo[i] == 2) haces(x, y, 2.6f * U * k);
            } else {
                sr.setColor(c[0], c[1], c[2], 0.10f); sr.circle(x, y, 16 * U * k, 24);
                sr.setColor(c[0], c[1], c[2], 0.25f); sr.circle(x, y, 8 * U * k, 20);
                sr.setColor(cl(c[0] + 0.4f), cl(c[1] + 0.4f), cl(c[2] + 0.4f), 1f); sr.circle(x, y, 2.6f * U * k, 12);
                if (s.sTipo[i] == 2) haces(x, y, 2.6f * U * k);
            }
            if ((sd[i] < Math.max(60f, cdist * 0.35f) && k > 0.55f) || conVida) txt(s.sNombre[i], x, y - 14 * U * k, Align.center, 0.8f, conVida ? 0.6f : 0.8f, conVida ? 1f : 0.9f, conVida ? 0.7f : 1f, 0.8f);
        }
        if (colocando) estrellaFantasma();
        if (nave) cabina(s);
    }

    // ---- colocación de un sistema nuevo en el visor 3D
    void limitarFantasma() {
        gx = clamp(gx, -5000f, 5000f); gy = clamp(gy, -5000f, 5000f); gz = clamp(gz, -1000f, 1000f);
    }

    /** Líneas 3D del fantasma: caída al plano y los tres ejes. */
    void lineasFantasma() {
        shape(true, ShapeType.Line);
        sr.setColor(1f, 1f, 1f, 0.45f);
        sr.line(gx, 0f, gy, gx, gz, gy);
        gL = Math.max(cdist * 0.12f, 0.5f);
        sr.setColor(1f, 0.35f, 0.3f, 0.95f); sr.line(gx, gz, gy, gx + gL, gz, gy);
        sr.setColor(0.4f, 1f, 0.4f, 0.95f);  sr.line(gx, gz, gy, gx, gz + gL, gy);
        sr.setColor(0.4f, 0.6f, 1f, 0.95f);  sr.line(gx, gz, gy, gx, gz, gy + gL);
        tmp.set(gx, gz, gy); cam.project(tmp); gcx = tmp.x; gcy = tmp.y;
        tmp.set(gx + gL, gz, gy); cam.project(tmp); gtx[0] = tmp.x; gty[0] = tmp.y;
        tmp.set(gx, gz + gL, gy); cam.project(tmp); gtx[1] = tmp.x; gty[1] = tmp.y;
        tmp.set(gx, gz, gy + gL); cam.project(tmp); gtx[2] = tmp.x; gty[2] = tmp.y;
    }

    void estrellaFantasma() {
        shape(false, ShapeType.Filled);
        float[][] col = {{1f, 0.35f, 0.3f}, {0.4f, 1f, 0.4f}, {0.4f, 0.6f, 1f}};
        String[] nm = {"X", "Alt", "Z"};
        for (int a = 0; a < 3; a++) {
            sr.setColor(col[a][0], col[a][1], col[a][2], 1f);
            sr.circle(gtx[a], gty[a], 9 * U, 16);
            hit("gz:" + a, gtx[a] - 22 * U, gty[a] - 22 * U, 44 * U, 44 * U);
            txt(nm[a], gtx[a] + 14 * U, gty[a] + 10 * U, Align.center, 0.7f, col[a][0], col[a][1], col[a][2], 1f);
        }
        float pr = 15 * U * (1f + 0.15f * (float) Math.sin(reloj * 4f));
        sr.setColor(1f, 1f, 1f, 0.15f); sr.circle(gcx, gcy, pr * 1.6f, 24);
        if (colGal) {
            float pxu = H / (2f * (float) Math.tan(Math.toRadians(cam.fieldOfView) * 0.5) * Math.max(cdist, 1f));
            sr.setColor(0.7f, 0.8f, 1f, 0.06f); sr.circle(gcx, gcy, Galaxia.RADIO * pxu, 48);
            sr.setColor(1f, 0.9f, 0.7f, 0.25f); sr.circle(gcx, gcy, Math.max(Galaxia.RADIO * Galaxia.F_NUCLEO * pxu, 6 * U), 32);
            sr.setColor(1f, 1f, 1f, 0.95f); sr.circle(gcx, gcy, 4 * U, 12);
        } else estrellaTipo(gcx, gcy, 5 * U, dTempK(), dTipo);
    }

    /** Raya de pantalla -> plano horizontal a la altura del fantasma. */
    void fantasmaEn(float x, float y) {
        tmp.set(x, H - y, 0f); cam.unproject(tmp);
        float ox = tmp.x, oy = tmp.y, oz = tmp.z;
        tmp.set(x, H - y, 1f); cam.unproject(tmp);
        float dx = tmp.x - ox, dy = tmp.y - oy, dz = tmp.z - oz;
        if (Math.abs(dy) < 1e-6f) return;
        float t = (gz - oy) / dy;
        if (t <= 0f) return;
        gx = ox + t * dx; gy = oz + t * dz;
        limitarFantasma();
    }

    void uiColocar(Snap s) {
        topBar(colGal ? "Colocar galaxia: " + galNombre : "Colocar: " + dNombre);
        btn("col_cancel", "Cancelar", 8 * U, barY(), 84 * U, barH());
        // plano 2D visto desde arriba: tocar o arrastrar fija X y Z
        float ps = 140 * U, px0 = W - ps - 56 * U, py0 = 58 * U;
        colPx = px0; colPy = py0; colPs = ps;
        colHalf = Math.max(cdist * 0.9f, 20f);
        panel(px0 - 4 * U, py0 - 4 * U, ps + 8 * U, ps + 8 * U, 0.85f);
        hit("col_plano", px0, py0, ps, ps);
        shape(false, ShapeType.Filled);
        for (int i = 0; i < s.ns; i++) {
            float ex = px0 + ps / 2 + (s.sUx[i] - ccx) / colHalf * ps / 2, ey = py0 + ps / 2 + (s.sUy[i] - ccy) / colHalf * ps / 2;
            if (ex < px0 || ex > px0 + ps || ey < py0 || ey > py0 + ps) continue;
            float[] c = bb(s.sTemp[i]);
            sr.setColor(c[0], c[1], c[2], 1f); sr.circle(ex, ey, 2.2f * U, 8);
        }
        float fx = clamp(px0 + ps / 2 + (gx - ccx) / colHalf * ps / 2, px0, px0 + ps);
        float fy = clamp(py0 + ps / 2 + (gy - ccy) / colHalf * ps / 2, py0, py0 + ps);
        shape(false, ShapeType.Line);
        sr.setColor(1f, 0.85f, 0.4f, 1f); sr.circle(fx, fy, 5 * U, 16);
        sr.line(fx - 9 * U, fy, fx + 9 * U, fy); sr.line(fx, fy - 9 * U, fx, fy + 9 * U);
        // barra de altura
        float bx = W - 30 * U, R = 100f;
        hit("col_alt", bx - 18 * U, py0 - 8 * U, 36 * U, ps + 16 * U);
        rrect(bx - 1.5f * U, py0, 3 * U, ps, 1.5f * U, 0.2f, 0.32f, 0.45f, 0.9f);
        shape(false, ShapeType.Filled);
        sr.setColor(0.7f, 0.9f, 1f, 0.5f); sr.rect(bx - 8 * U, py0 + ps / 2 - 0.5f * U, 16 * U, 1f * U);
        float ty = py0 + clamp((gz + R) / (2 * R), 0f, 1f) * ps;
        sr.setColor(0.4f, 1f, 0.4f, 0.25f); sr.circle(bx, ty, 11 * U, 20);
        sr.setColor(0.85f, 1f, 0.85f, 1f); sr.circle(bx, ty, 7 * U, 20);
        txt("Altura", bx, py0 + ps + 14 * U, Align.center, 0.7f, 0.7f, 1f, 0.7f, 0.95f);
        txt(String.format(Locale.US, "X %.1f   Z %.1f   Alt %.1f", gx, gy, gz), px0 + ps / 2, py0 + ps + 14 * U, Align.center, 0.66f, 0.85f, 0.93f, 1f, 1f);
        txt("Toca el suelo 3D o el plano para fijar X y Z", W / 2, 70 * U, Align.center, 0.72f, 0.75f, 0.85f, 1f, 0.9f);
        txt("Flechas de color: mover por eje  ·  barra: altura", W / 2, 58 * U, Align.center, 0.72f, 0.75f, 0.85f, 1f, 0.9f);
        accionesAbajo(new String[]{"col_ok"}, new String[]{colGal ? "Crear galaxia (150 + núcleo)" : "Colocar aquí"}, null);
    }

    void cancelarColocar() {
        boolean eraGal = colGal;
        colocando = false; colGal = false;
        if (!eraGal && barAntes > 0f) setBarra(barAntes);
    }

    void colocarGalaxia() {
        sim.crearGalaxia(galNombre, gx, gy, gz, 150, rnd.nextLong());
        colocando = false; colGal = false;
        avisoSis = "Galaxia creada"; avisoT = 3f;
    }

    /** Pantalla de carga al entrar en un sistema y tarjeta con lo que cambió mientras no se miraba. */
    void uiCarga() {
        Snap s = snap;
        float dt = Math.min(0.1f, Gdx.graphics.getDeltaTime());
        if (cargando && vista == Vista.SISTEMA) {
            // Ya no hay pantalla de carga: se entra al sistema al instante y la vida se pone al día en segundo plano.
            // Solo se espera (sin tapar nada) a que llegue el resumen de lo ocurrido para mostrarlo en la tarjeta.
            cargaT += dt;
            if (!recibido && s != null && s.activoId == sysTarget && s.resumenId == sysTarget && s.resumenSeq != resSeqVisto) {
                recibido = true; resLineas = s.resumen; resAnios = s.resumenAnios;
            }
            if (recibido || cargaT > 2f) {
                cargando = false;
                resT = (resLineas != null && resLineas.length > 0) ? 9f : 0f;
            }
        }
        if (resT > 0f && resLineas != null && resLineas.length > 0) {
            resT -= dt;
            int n = Math.min(resLineas.length, 6);
            float pw = 380 * U, ph = (n * 14 + 28) * U, px = W / 2 - pw / 2, py = H - 52 * U - ph;
            panel(px, py, pw, ph, 0.9f);
            hit("resumen", px, py, pw, ph);
            txt("Mientras no mirabas", px + pw / 2, py + ph - 12 * U, Align.center, 0.72f, 1f, 0.85f, 0.4f, 1f);
            for (int i = 0; i < n; i++)
                txt(resLineas[i], px + 12 * U, py + ph - (26 + i * 14) * U, Align.left, 0.66f, 0.85f, 0.93f, 1f, 1f);
        }
    }

    void colocarSistema() {
        int id = sim.reservarId();
        sim.crear(id, dNombre, dMass(), dTempK(), dSpin, dNRock(), dNGas(), dROut(), gx, gy, dSeed, dBinaria, dQv(), dSep(), dTipo, gz);
        colocando = false;
        entrarSistema(id);
        setBarra(0.2f);
    }

    /** Desplazamiento del foco con dos dedos (dx, dy en píxeles). */
    void panCosmos(float dx, float dy) {
        float k = 2f * (float) Math.tan(Math.toRadians(cam.fieldOfView) * 0.5) * cdist / H;
        float c = (float) Math.cos(cyaw), sn = (float) Math.sin(cyaw);
        ccx += (-c * dx + sn * dy) * k;
        ccy += (sn * dx + c * dy) * k;
    }

    void entrarSistema(int id) {
        sysTarget = id; sim.activar(id); vista = Vista.SISTEMA; vidaPanel = false;
        dist = 60f; yaw = 0.7f; pitch = 0.6f; selId = -1; busqueda = false;
        modoVer = ModoVer.NORMAL; editar = false;
        focoInit = false; capturando = false; distObj = 14f; libre = false; shInit = false;       // acercamiento al entrar
        setBarra(barra > 0f ? 0.2f : 0f);
        cargando = true; cargaT = 0f; tListo = -1f; recibido = false; resLineas = null; resT = 0f;
        resSeqVisto = snap != null ? snap.resumenSeq : 0;
    }

    void salirACosmos() {
        if (snap != null) for (int i = 0; i < snap.ns; i++) if (snap.sId[i] == sysTarget) { ccx = snap.sUx[i]; ccy = snap.sUy[i]; ccz = snap.sUz[i]; }
        cdist = 8f; entrarCool = 1.5f;
        if (nave) { nx = ccx; ny = ccy; nz = ccz; nVel = 0f; nReal = 0f; }
        shInit = false;
        sim.activar(-1); sysTarget = -1; selId = -1; editar = false; vista = Vista.COSMOS;
        capturando = false; distObj = -1f; libre = false;
        cargando = false; resT = 0f;
        setBarra(barra > 0f ? 0.2f : 0f);
    }

    // ------------------------------------------------------------------ SISTEMA
    void prepararArreglos(int n) {
        if (sx.length >= n) return;
        int c = n + 64;
        sx = new float[c]; sy = new float[c]; sd = new float[c]; sp = new float[c]; sv = new boolean[c];
        orden = new int[c];
        rv = new float[c]; dxw = new float[c]; dyw = new float[c]; dzw = new float[c]; hk = new int[c];
    }

    final Comparator<Integer> porProf = (a, b) -> Float.compare(sd[b], sd[a]);

    void dibujaSistema() {
        Snap s = snap;
        if (s.activoId != sysTarget) {
            return;                                  // el hilo de simulación aún está cambiando de sistema: un cuadro vacío, sin cartel
        }
        if (!libre && dist > 220f) { salirACosmos(); return; }
        if (nave && !libre && !cargando) alternarLibre();
        if (pendPlaneta >= 0 && !cargando) {               // llegada desde la lupa de vida: seleccionar el planeta y acercarse
            int kp = s.indiceDe(pendPlaneta);
            if (kp >= 0) {
                if (libre) alternarLibre();
                selId = pendPlaneta; capturando = false;
                distObj = Math.max(1e-5f, 6f * radioReal(s, kp));
            }
            pendPlaneta = -1;
        }
        // el foco sigue al cuerpo seleccionado (acercar acerca a ese cuerpo) o al centro de masas
        float tx = s.cmx, ty = s.cmy, tz = s.cmz;
        int ksel = selId >= 0 ? s.indiceDe(selId) : -1;
        if (ksel >= 0) { tx = s.x[ksel]; ty = s.y[ksel]; tz = s.z[ksel]; }
        float dtf = Math.min(0.1f, Gdx.graphics.getDeltaTime());
        if (libre) camLibre(s, dtf);
        else {
            if (!focoInit) { foco.set(tx, ty, tz); focoInit = true; }
            else {
                float kk = 1f - (float) Math.exp(-8f * dtf);
                foco.x += (tx - foco.x) * kk; foco.y += (ty - foco.y) * kk; foco.z += (tz - foco.z) * kk;
            }
            if (distObj > 0f) {
                float kk = 1f - (float) Math.exp(-3.5f * dtf);
                double ld0 = Math.log(dist);
                dist = (float) Math.exp(ld0 + (Math.log(distObj) - ld0) * kk);
                if (Math.abs(Math.log(distObj / dist)) < 0.02) { dist = distObj; distObj = -1f; }
            }
            if (ksel < 0 && dist < 0.8f) dist = 0.8f;
            orbitCam();
        }
        camR.fieldOfView = cam.fieldOfView; camR.viewportWidth = cam.viewportWidth; camR.viewportHeight = cam.viewportHeight;
        camR.position.set(cam.position).sub(foco);
        camR.up.set(libre ? cam.up : tmp.set(0f, 1f, 0f));
        if (libre) camR.direction.set(cam.direction); else camR.lookAt(0f, 0f, 0f);
        camR.near = cam.near; camR.far = cam.far;
        camR.update();
        nW = 0;
        for (int i = 0; i < s.n && nW < wx.length; i++) {
            if (s.star[i] || s.m[i] > 1e-4f) { wx[nW] = s.x[i]; wz[nW] = s.z[i]; wm[nW] = s.m[i]; nW++; }
        }
        float step = pasoRejilla();
        rejilla(step, Math.round(s.cmx / step) * step, Math.round(s.cmz / step) * step);

        if (modoVer == ModoVer.HABITABLE) bandaHabitable(s);
        if (editar && selId >= 0) {
            int k = s.indiceDe(selId);
            if (k >= 0) anilloOrbita(s, editR);
        }

        float kf = (H * 0.5f) / 0.57735f;
        prepararArreglos(s.n);
        // radio de vista: símbolo grande de lejos, se encoge al acercarse hasta su tamaño real y desde ahí crece
        for (int i = 0; i < s.n; i++) {
            dxw[i] = s.x[i]; dyw[i] = s.y[i]; dzw[i] = s.z[i];
            hk[i] = s.host[i] >= 0 ? s.indiceDe(s.host[i]) : -1;
            if (hk[i] >= 0) continue;
            tmp.set(s.x[i], s.y[i], s.z[i]);
            rv[i] = radioVista(radioReal(s, i), radioApp(s, i), cam.position.dst(tmp));
        }
        for (int i = 0; i < s.n; i++) {      // lunas: de lejos se separan del planeta; de cerca van a su órbita real
            int h = hk[i];
            if (h < 0) continue;
            tmp.set(s.x[i], s.y[i], s.z[i]);
            rv[i] = radioVista(radioReal(s, i), radioApp(s, i), cam.position.dst(tmp));
            float ox = s.x[i] - s.x[h], oy = s.y[i] - s.y[h], oz = s.z[i] - s.z[h];
            float ol = (float) Math.sqrt(ox * ox + oy * oy + oz * oz);
            float want = Math.max(ol, 1.9f * rv[h] + 1.6f * rv[i]);
            if (ol > 1e-9f) {
                float f = want / ol;
                dxw[i] = s.x[h] + ox * f; dyw[i] = s.y[h] + oy * f; dzw[i] = s.z[h] + oz * f;
            }
        }
        int cnt = 0;
        for (int i = 0; i < s.n; i++) {
            tmp.set(dxw[i], dyw[i], dzw[i]);
            float d = cam.position.dst(tmp);
            float fw = (dxw[i] - cam.position.x) * cam.direction.x + (dyw[i] - cam.position.y) * cam.direction.y + (dzw[i] - cam.position.z) * cam.direction.z;
            cam.project(tmp);
            float mg = Math.max(40f, rv[i] * kf / Math.max(d, 1e-9f));
            boolean vis = fw > 0f && tmp.x > -mg && tmp.x < W + mg && tmp.y > -mg && tmp.y < H + mg;
            sv[i] = vis;
            if (!vis) continue;
            sx[i] = tmp.x; sy[i] = tmp.y; sd[i] = d; sp[i] = kf / d;
            if (s.star[i] || !s.name[i].isEmpty() || s.id[i] == selId) orden[cnt++] = i;
        }
        // ---- bloque 3D: esferas reales y nube de escombros
        endShape();
        boolean ok3 = esf.listo();
        if (ok3) {
            esf.inicio(camR);
            // nube de escombros primero (sin prueba de profundidad: así no se recorta nada lejano)
            for (int i = 0; i < s.n; i++) {
                if (!sv[i] || s.star[i] || !s.name[i].isEmpty() || hk[i] >= 0 || s.id[i] == selId && rv[i] * sp[i] >= 2.4f * U) continue;
                esf.punto(dxw[i] - foco.x, dyw[i] - foco.y, dzw[i] - foco.z, rv[i], (s.id[i] * 0.173f) % 1f, s.gasF[i]);
            }
            {
                float lx = 0f, ly = 0.4f, lz = 1f;
                for (int q = 0; q < s.nEstrellas; q++) if (s.tipoEst[q] != 3) { lx = s.x[q] - foco.x; ly = s.y[q] - foco.y; lz = s.z[q] - foco.z; break; }
                tmp.set(lx, ly, lz).nor().rot(camR.view);
                esf.puntosDibujar(kf, tmp.x, tmp.y, tmp.z, Math.max(2f, 1.6f * U), 16f * U);
            }
            // esferas de atrás hacia adelante; cada una con su propio rango near/far y su propio búfer de profundidad
            for (int a = 1; a < cnt; a++) {
                int v = orden[a], b = a - 1;
                while (b >= 0 && sd[orden[b]] < sd[v]) { orden[b + 1] = orden[b]; b--; }
                orden[b + 1] = v;
            }
            for (int k = 0; k < cnt; k++) {
                int i = orden[k];
                if (rv[i] * sp[i] < 2.4f * U) continue;          // demasiado pequeño: se muestra como marca
                if (s.star[i] && s.tipoEst[i] == 3) continue;    // el agujero negro se dibuja aparte (AgujeroNegro)
                esf.cx = dxw[i] - foco.x; esf.cy = dyw[i] - foco.y; esf.cz = dzw[i] - foco.z;
                esf.rad = rv[i];
                {
                    float ex = esf.cx - camR.position.x, ey = esf.cy - camR.position.y, ez = esf.cz - camR.position.z;
                    float dd = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
                    camR.near = Math.max(dd - 1.6f * rv[i], dd * 1.0e-3f);
                    camR.far = dd + 1.6f * rv[i] + dd * 1.0e-3f;
                    camR.update();
                    esf.limpiarProfundidad();
                }
                esf.seed = (s.id[i] * 0.173f) % 1f;
                esf.rot = reloj * 0.12f + s.id[i] * 1.7f;
                if (s.star[i]) {
                    float tk = s.sTempK[i] > 0 ? s.sTempK[i] : 5772f;
                    float[] c = bb(tk);
                    esf.kind = 2; esf.c1[0] = c[0]; esf.c1[1] = c[1]; esf.c1[2] = c[2];
                    esf.c2[0] = c[0] * 0.55f; esf.c2[1] = c[1] * 0.45f; esf.c2[2] = c[2] * 0.40f;
                } else if (s.name[i].isEmpty()) {
                    luzHacia(s, i);
                    esf.kind = 3;
                    float tone = 0.35f + 0.3f * ((s.id[i] * 0.37f) % 1f);
                    esf.c1[0] = tone * 0.95f; esf.c1[1] = tone * 0.88f; esf.c1[2] = tone * 0.80f;
                    esf.c2[0] = tone * 1.35f; esf.c2[1] = tone * 1.25f; esf.c2[2] = tone * 1.15f;
                    esf.water = 0f; esf.ice = 0f; esf.heat = 0f; esf.life = 0f; esf.atm = 0f;
                } else {
                    luzHacia(s, i);
                    ponerMaterial(s, i);
                }
                esf.esfera();
            }
            esf.fin();
        }
        // ---- marcas 2D: halos de estrellas y símbolos de lo que es demasiado pequeño para verse como esfera
        shape(false, ShapeType.Filled);
        for (int k = 0; k < cnt; k++) {
            int i = orden[k];
            float rpx = rv[i] * sp[i];
            if (s.star[i]) {
                float tk = s.sTempK[i] > 0 ? s.sTempK[i] : 5772f;
                if (s.tipoEst[i] == 3) agujeroVista(sx[i], sy[i], rpx, sd[i], rv[i], s.id[i]);
                else {
                    estrellaHalo(sx[i], sy[i], rpx, tk, rpx < 4f * U || !ok3);
                    if (s.tipoEst[i] == 2) haces(sx[i], sy[i], rpx);
                }
                continue;
            }
            if (rpx >= 2.4f * U && ok3) continue;
            float[] c = colorPlaneta(s, i);
            sr.setColor(c[0], c[1], c[2], 1f);
            sr.circle(sx[i], sy[i], Math.max(rpx, 2.4f * U), 16);
        }
        if (!ok3) {                                  // sin shaders: nube de puntos como antes
            for (int i = 0; i < s.n; i++) {
                if (!sv[i] || s.star[i] || !s.name[i].isEmpty()) continue;
                float gf = s.gasF[i];
                sr.setColor(0.6f - 0.05f * gf, 0.57f + 0.08f * gf, 0.52f + 0.28f * gf, 0.85f);
                sr.circle(sx[i], sy[i], Math.max(rv[i] * sp[i], 1.1f * U), 8);
            }
        }
        // etiquetas y marcas de modo
        for (int k = 0; k < cnt; k++) {
            int i = orden[k];
            if (s.star[i]) continue;
            float rr = Math.max(rv[i] * sp[i], 2.4f * U);
            txt(s.name[i].isEmpty() ? nombreMenor(s, i) : s.name[i], sx[i], sy[i] - rr - 9 * U, Align.center, 0.7f, 0.8f, 0.9f, 1f, 0.75f);
        }
        if (modoVer == ModoVer.HABITABLE) {
            shape(false, ShapeType.Line);
            for (int k = 0; k < cnt; k++) {
                int i = orden[k];
                if (s.star[i] || s.hab[i] < 0.02f) continue;
                float rr = Math.max(rv[i] * sp[i], 2.4f * U);
                float h = s.hab[i];
                sr.setColor(1f - h, 0.4f + 0.6f * h, 0.25f, 0.95f);
                sr.circle(sx[i], sy[i], rr + 5 * U, 24);
                txt(String.format(Locale.US, "Hab. %d%%", Math.round(h * 100)), sx[i], sy[i] + rr + 12 * U, Align.center,
                        0.65f, 0.5f, 1f, 0.6f, 1f);
            }
        }
        if (selId >= 0 && s.indiceDe(selId) < 0) selId = -1;
    }

    /** Etiqueta de un cuerpo menor sin nombre, según su masa. */
    String nombreMenor(Snap s, int i) {
        float me = s.m[i] / Universo.ME;
        return me < 0.004f ? "Meteorito" : me < 0.05f ? "Asteroide" : "Planetoide";
    }

    /** Altitud mínima (UA) sobre la superficie del cuerpo más cercano a la cámara libre. */
    void camLibre(Snap s, float dt) {
        prepararArreglos(s.n);
        if (!focoInit) {                                        // primera vez: parte desde donde estaba la cámara orbital
            fpos.set(cam.position);
            tmp.set(foco).sub(fpos);
            if (tmp.len() < 1e-9f) tmp.set(0f, 0f, 1f);
            tmp.nor();
            fyaw = (float) Math.atan2(tmp.x, tmp.z); fpitch = (float) Math.asin(clamp(tmp.y, -1f, 1f));
            focoInit = true;
        }
        float near = Float.MAX_VALUE; int nb = -1;
        for (int i = 0; i < s.n; i++) {
            float dx = s.x[i] - fpos.x, dy = s.y[i] - fpos.y, dz = s.z[i] - fpos.z;
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float r = Math.max(i < rv.length ? rv[i] : 0f, radioReal(s, i));
            if (d - r < near) { near = d - r; nb = i; }
        }
        if (nb >= 0 && near < 1e-9f) near = 1e-9f;
        libreNear = Math.max(near, 1e-8f);
        // mantener fuera de los cuerpos
        if (nb >= 0) {
            float r = Math.max(nb < rv.length ? rv[nb] : 0f, radioReal(s, nb)) * 1.03f;
            tmp.set(fpos.x - s.x[nb], fpos.y - s.y[nb], fpos.z - s.z[nb]);
            float l = tmp.len();
            if (l < r && l > 1e-12f) { tmp.scl(r / l); fpos.set(s.x[nb] + tmp.x, s.y[nb] + tmp.y, s.z[nb] + tmp.z); }
        }
        if (nave) navInercia(fyaw, fpitch, dt);
        float yawU = nave ? shYaw : fyaw, pitU = nave ? shPitch : fpitch;
        float cp = (float) Math.cos(pitU);
        fdir.set(cp * (float) Math.sin(yawU), (float) Math.sin(pitU), cp * (float) Math.cos(yawU));
        float fwd = 0f, up = 0f;
        for (int p = 0; p < 2; p++) {
            if (!pd[p] || cap[p] == null) continue;
            switch (cap[p]) {
                case "lib_f": fwd += 1f; break;
                case "lib_b": fwd -= 1f; break;
                case "lib_u": up += 1f; break;
                case "lib_d": up -= 1f; break;
            }
        }
        if (nave) {
            float capS = sVel;
            if (nAsist) capS = Math.min(capS, Math.max(1e-9f, libreNear * 2f));
            sReal += (capS - sReal) * (1f - (float) Math.exp(-3f * dt));
            fpos.mulAdd(fdir, sReal * dt);
        } else {
            float sp = libreNear * 1.1f * (turbo ? 12f : 1f) * dt;
            if (fwd != 0f) fpos.mulAdd(fdir, fwd * sp);
            if (up != 0f) fpos.y += up * sp;
        }
        cam.position.set(fpos);
        cam.direction.set(fdir);
        float spn = (float) Math.sin(pitU);
        cam.up.set(-spn * (float) Math.sin(yawU), cp, -spn * (float) Math.cos(yawU));
        if (nave) cam.up.rotate(cam.direction, -shBank * 57.29578f);
        cam.near = Math.max(libreNear * 0.05f, 1e-9f);
        cam.far = 1.0e5f;
        cam.update();
        foco.set(fpos);
        dist = Math.max(libreNear, 1e-6f);
    }

    void alternarLibre() {
        if (!libre) {
            libre = true; distObj = -1f; focoInit = false; turbo = false; shInit = false;
            fpos.set(cam.position);
            return;
        }
        libre = false;
        int k = selId >= 0 && snap != null ? snap.indiceDe(selId) : -1;
        float tx = snap.cmx, ty = snap.cmy, tz = snap.cmz;
        if (k >= 0) { tx = snap.x[k]; ty = snap.y[k]; tz = snap.z[k]; }
        tmp.set(fpos.x - tx, fpos.y - ty, fpos.z - tz);
        float l = Math.max(tmp.len(), 1e-6f);
        dist = Math.min(l, 200f);
        yaw = (float) Math.atan2(tmp.x, tmp.z);
        pitch = clamp((float) Math.asin(clamp(tmp.y / l, -1f, 1f)), 0.08f, 1.5f);
        focoInit = false;
    }

    /** Radio real aproximado en UA. */
    float radioReal(Snap s, int i) {
        if (s.star[i]) return Sys.radioUA(s.tipoEst[i], s.m[i]) * (s.tipoEst[i] == 0 ? s.gig[i] : 1f);
        float me = Math.max(s.m[i] / Universo.ME, 1e-6f);
        return 4.26e-5f * (float) Math.cbrt(me) * (1f + 0.5f * s.gasF[i]);
    }

    /** Tamaño del símbolo cuando se ve el sistema entero (el que había hasta ahora). */
    float radioApp(Snap s, int i) {
        if (s.star[i]) return Sys.radioApp(s.tipoEst[i], s.m[i]) * (s.tipoEst[i] == 0 ? Math.min(s.gig[i], 6f) : 1f);
        return Universo.rc(s.m[i]);
    }

    /** De lejos, el símbolo; al acercarse se encoge (más rápido que la perspectiva) hasta el tamaño real, y desde ahí crece. */
    float radioVista(float real, float app, float d) {
        float t = d / DREF;
        return Math.max(real, t >= 1f ? app : app * t * t);
    }

    /** Dirección unitaria desde el cuerpo i hacia la estrella más cercana. */
    void luzHacia(Snap s, int i) {
        int best = -1; float bd = Float.MAX_VALUE;
        for (int k = 0; k < s.nEstrellas; k++) {
            if (s.tipoEst[k] == 3) continue;                    // un agujero negro no ilumina
            float dx = s.x[k] - s.x[i], dy = s.y[k] - s.y[i], dz = s.z[k] - s.z[i];
            float d = dx * dx + dy * dy + dz * dz;
            if (d < bd) { bd = d; best = k; }
        }
        if (best < 0) { esf.ld[0] = 0f; esf.ld[1] = 0.3f; esf.ld[2] = 1f; return; }
        float dx = s.x[best] - s.x[i], dy = s.y[best] - s.y[i], dz = s.z[best] - s.z[i];
        float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-9f) l = 1f;
        esf.ld[0] = dx / l; esf.ld[1] = dy / l; esf.ld[2] = dz / l;
    }

    /** Material de la esfera según la clase, temperatura, agua, atmósfera y vida del cuerpo. */
    void ponerMaterial(Snap s, int i) {
        float gf = s.gasF[i], T = s.T[i];
        boolean named = !s.name[i].isEmpty();
        if (gf >= 0.25f) {
            float[] c = colorPlaneta(s, i);
            esf.kind = 1;
            esf.c1[0] = c[0]; esf.c1[1] = c[1]; esf.c1[2] = c[2];
            esf.c2[0] = c[0] * 0.70f + 0.10f; esf.c2[1] = c[1] * 0.70f; esf.c2[2] = c[2] * 0.80f + 0.05f;
            esf.water = 0f; esf.ice = 0f; esf.heat = 0f; esf.life = 0f; esf.atm = 0.55f;
            esf.ac[0] = 0.55f; esf.ac[1] = 0.75f; esf.ac[2] = 1f;
            return;
        }
        esf.kind = 0;
        float r = 0.6f, g = 0.5f, bl = 0.4f;
        float atm = named ? s.atm[i] : 0f;
        if (atm < 0.08f) { r = 0.55f; g = 0.53f; bl = 0.5f; }
        else if (T > 650f) { r = 0.85f; g = 0.5f; bl = 0.25f; }
        else if (T > 373f) { r = 0.8f; g = 0.35f; bl = 0.25f; }
        else if (T < 250f) { r = 0.88f; g = 0.92f; bl = 0.97f; }
        esf.c1[0] = r; esf.c1[1] = g; esf.c1[2] = bl;
        esf.c2[0] = lerp(r, 0.40f, 0.5f); esf.c2[1] = lerp(g, 0.36f, 0.5f); esf.c2[2] = lerp(bl, 0.30f, 0.5f);
        boolean liquida = named && atm >= 0.08f && T > 255f && T < 373f;
        esf.water = liquida ? cl(s.water[i]) : 0f;
        esf.ice = named ? cl((280f - T) / 40f) : 0f;
        esf.heat = named ? cl((T - 600f) / 300f) : 0f;
        int v = named ? s.vida[i] : 0;
        esf.life = v >= 3 ? 0.7f : v == 2 ? 0.25f : 0f;
        esf.atm = atm < 0.08f ? 0f : Math.max(0.15f, Math.min(1f, atm / 2f));
        if (T > 650f) { esf.ac[0] = 1f; esf.ac[1] = 0.65f; esf.ac[2] = 0.35f; }
        else { esf.ac[0] = 0.45f; esf.ac[1] = 0.70f; esf.ac[2] = 1f; }
    }

    void estrellaHalo(float x, float y, float r, float tempK, boolean disco) {
        float[] c = bb(tempK);
        r = Math.max(r, 4 * U);
        sr.setColor(c[0], c[1], c[2], 0.07f); sr.circle(x, y, r * 4.5f, 32);
        sr.setColor(c[0], c[1], c[2], 0.12f); sr.circle(x, y, r * 2.8f, 32);
        sr.setColor(c[0], c[1], c[2], 0.20f); sr.circle(x, y, r * 1.5f, 32);
        if (disco) {
            sr.setColor(c[0], c[1], c[2], 1f); sr.circle(x, y, r, 32);
            sr.setColor(cl(c[0] + 0.35f), cl(c[1] + 0.35f), cl(c[2] + 0.35f), 0.9f); sr.circle(x, y, r * 0.7f, 24);
        }
    }

    float[] colorPlaneta(Snap s, int i) {
        float gf = s.gasF[i], T = s.T[i];
        if (gf >= 0.6f) return T < 130f ? new float[]{0.55f, 0.72f, 0.9f} : new float[]{0.85f, 0.68f, 0.45f};
        if (gf >= 0.25f) return new float[]{0.80f, 0.76f, 0.62f};
        float r = 0.6f, g = 0.5f, bl = 0.4f;
        if (s.atm[i] < 0.08f) { r = 0.55f; g = 0.53f; bl = 0.5f; }
        else if (T > 650f) { r = 0.85f; g = 0.5f; bl = 0.25f; }
        else if (T > 373f) { r = 0.8f; g = 0.35f; bl = 0.25f; }
        else if (T < 250f) { r = 0.88f; g = 0.92f; bl = 0.97f; }
        else {
            float w = cl(s.water[i]) * 0.8f;
            r += (0.25f - r) * w; g += (0.45f - g) * w; bl += (0.8f - bl) * w;
        }
        int v = s.vida[i];
        if (v == 2) { r = lerp(r, 0.2f, 0.35f); g = lerp(g, 0.55f, 0.35f); bl = lerp(bl, 0.45f, 0.3f); }
        else if (v >= 3) { r = lerp(r, 0.2f, 0.6f); g = lerp(g, 0.6f, 0.6f); bl = lerp(bl, 0.25f, 0.6f); }
        return new float[]{r, g, bl};
    }

    // ------------------------------------------------------------------ EDITOR
    float dMass() {
        switch (dTipo) {
            case 1: return 0.17f * (float) Math.pow(8.2, dMasa);        // 0,17 - 1,4 soles
            case 2: return 1.1f * (float) Math.pow(2.1, dMasa);         // 1,1 - 2,3
            case 3: return 3f * (float) Math.pow(33.0, dMasa);          // 3 - 100
            default: return 0.01f * (float) Math.pow(15000.0, dMasa);   // 0,01 - 150 (de enana marrón a hipergigante)
        }
    }
    float dTempK() {
        switch (dTipo) {
            case 1: return 6000f * (float) Math.pow(8.0, dTemp);        // 6 000 - 48 000 K
            case 2: return 600000f;
            case 3: return 1800f;                                       // solo el color del disco de acreción
            default: return 1500f * (float) Math.pow(40.0, dTemp);      // 1 500 - 60 000 K
        }
    }
    float dTemp2(float m2, float q) { return dTipo == 0 ? Universo.tempSecundaria(dTempK(), q) : Sys.tempMS(m2); }
    String fmtMasa(float m) { return String.format(Locale.US, m < 0.1f ? "%.3f soles" : m < 10f ? "%.2f soles" : "%.1f soles", m); }
    float dQv() { return 0.25f + 0.75f * dQ; }
    float dSep() { return 0.2f * (float) Math.pow(40.0, dSepV); }
    int dNRock() { return Math.round(dRock * 400f); }
    int dNGas() { return Math.round(dGasD * 300f); }
    float dROut() { return 2f * (float) Math.pow(40.0, dSpread); }

    void regen() {
        float m1 = dMass(), q = dQv();
        float l1 = Sys.lumTipo(dTipo, m1, dTempK());
        float mt = m1, lt = l1;
        if (dBinaria) {
            float m2 = m1 * q, t2 = dTemp2(m2, q);
            mt += m2; lt += (float) (Math.pow(m2, 1.6) * Math.pow(t2 / 5772f, 4));
        }
        dPart = Universo.disco(mt, lt, dBinaria ? dSep() : 0f, dNRock(), dNGas(), dROut(), dSeed);
    }

    void pedirNombre() {
        Gdx.input.getTextInput(new Input.TextInputListener() {
            @Override public void input(String text) {
                final String n = text == null ? "" : text.trim();
                Gdx.app.postRunnable(() -> { if (!n.isEmpty()) abrirEditor(n.length() > 24 ? n.substring(0, 24) : n); });
            }
            @Override public void canceled() {}
        }, "Nombre del sistema", "", "");
    }

    void abrirEditor(String nombre) {
        dNombre = nombre; dMasa = 0.4789f; dTemp = 0.3653f; dSpin = 0.3f; dTipo = 0;
        dRock = 0.5f; dGasD = 0f; dSpread = 0.5f; dQ = 0.5f; dSepV = 0.55f; dBinaria = false;
        dSeed = rnd.nextLong();
        regen();
        vistaPrev = vista; vista = Vista.EDITOR;
        barAntes = barra; setBarra(0f);
        yaw = 0.7f; pitch = 0.55f; dist = Math.max(6f, dROut() * 1.15f); busqueda = false;
    }

    void dibujaEditor() {
        foco.set(0, 0, 0);
        orbitCam();
        float m1 = dMass(), q = dQv(), sep = dSep();
        float m2 = m1 * q, mt = m1 + m2;
        float fa = reloj * 0.6f, ca = (float) Math.cos(fa), sa = (float) Math.sin(fa);
        float p1x = 0, p1z = 0, p2x = 0, p2z = 0;
        if (dBinaria) {
            p1x = -sep * (m2 / mt) * ca; p1z = -sep * (m2 / mt) * sa;
            p2x = sep * (m1 / mt) * ca; p2z = sep * (m1 / mt) * sa;
            nW = 2; wx[0] = p1x; wz[0] = p1z; wm[0] = m1; wx[1] = p2x; wz[1] = p2z; wm[1] = m2;
        } else { nW = 1; wx[0] = 0; wz[0] = 0; wm[0] = m1; }
        rejilla(pasoRejilla(), 0f, 0f);
        float k = (H * 0.5f) / 0.57735f;
        shape(false, ShapeType.Filled);
        for (Body b : dPart) {
            tmp.set(b.x, b.y, b.z);
            float d = cam.position.dst(tmp);
            cam.project(tmp);
            if (tmp.z < 0 || tmp.z > 1) continue;
            float rr = Math.max(Universo.rc(b.m) * k / d, 1.3f * U);
            if (b.gas > 0) sr.setColor(0.55f, 0.7f, 0.9f, 0.6f); else sr.setColor(0.65f, 0.6f, 0.52f, 0.85f);
            sr.circle(tmp.x, tmp.y, rr, 8);
        }
        estrellaEditor(p1x, p1z, m1, dTempK(), k, dTipo);
        if (dBinaria) estrellaEditor(p2x, p2z, m2, dTemp2(m2, q), k, 0);

        // panel de dos columnas
        float colW = 150 * U, gap = 12 * U, pw = 2 * colW + 3 * gap, px0 = W - pw;
        float c1 = px0 + gap, c2 = px0 + 2 * gap + colW;
        panel(px0 - 4 * U, 6 * U, pw + 4 * U - 6 * U, H - 12 * U, 0.86f);
        txt(dNombre, px0 + pw / 2, H - 14 * U, Align.center, 1.05f, 0.6f, 0.9f, 1f, 1f);
        btn("tipo", "Tipo: " + NOM_TIPO[dTipo], c1, H - 56 * U, 2 * colW + gap, 28 * U, dTipo != 0);
        slider("masa", "Masa", fmtMasa(m1), dMasa, c1, H - 98 * U, colW);
        if (dTipo < 2) slider("temp", dTipo == 1 ? "Temperatura (fría = vieja)" : "Temperatura", String.format(Locale.US, "%d K", (int) dTempK()), dTemp, c1, H - 136 * U, colW);
        slider("spin", "Rotación", String.format(Locale.US, "%.2f", dSpin), dSpin, c1, H - 174 * U, colW);
        btn("binaria", "Binaria: " + (dBinaria ? "SÍ" : "NO"), c1, H - 222 * U, colW, 28 * U, dBinaria);
        if (dBinaria) {
            slider("ratio", "Masa 2ª estrella", String.format(Locale.US, "%.2f soles", m2), dQ, c1, H - 258 * U, colW);
            slider("sep", "Separación", String.format(Locale.US, "%.2f UA", sep), dSepV, c1, H - 296 * U, colW);
        }
        slider("rock", "Escombros", String.valueOf(dNRock()), dRock, c2, H - 98 * U, colW);
        slider("gasd", "Polvo y gas", String.valueOf(dNGas()), dGasD, c2, H - 136 * U, colW);
        slider("spread", "Dispersión", String.format(Locale.US, "hasta %.1f UA", dROut()), dSpread, c2, H - 174 * U, colW);
        txt("Total: " + (dNRock() + dNGas()) + " cuerpos", c2, H - 208 * U, Align.left, 0.8f, 0.7f, 0.85f, 1f, 0.9f);
        btn("seed", "Otra semilla", c2, H - 242 * U, colW, 28 * U);
        btn("ok", "Aceptar", c1, 16 * U, colW, 34 * U);
        btn("cancel", "Cancelar", c2, 16 * U, colW, 34 * U);
    }

    void estrellaEditor(float x, float z, float m, float tempK, float k, int tipo) {
        tmp.set(x, 0, z);
        float d = cam.position.dst(tmp);
        cam.project(tmp);
        if (tmp.z < 0 || tmp.z > 1) return;
        estrellaTipo(tmp.x, tmp.y, Sys.radioApp(tipo, m) * k / d, tempK, tipo);
    }

    void aceptarEditor() {
        // el sistema se coloca a mano en el visor 3D
        if (vistaPrev == Vista.SISTEMA) salirACosmos(); else vista = Vista.COSMOS;
        colocando = true; busqueda = false;
        gx = ccx; gy = ccy; gz = 0f;
        cdist = Math.max(cdist, 40f);
    }

    // ------------------------------------------------------------------ construcción manual de cuerpos
    boolean construir, cGas;
    float cMasa = 0.4545f, cDist = 0.45f, cIncl = 0.5f;

    float cMasaT() { return 0.001f * (float) Math.pow(4.0e6, cMasa); }     // 0,001 - 4 000 masas terrestres

    /** Radio de Hill (UA) del cuerpo k, calculado con la foto publicada. */
    float hillUI(Snap s, int k) {
        if (k < 0 || s.star[k]) return 0f;
        if (s.host[k] >= 0) {
            int p = s.indiceDe(s.host[k]);
            return p < 0 ? 0f : s.lunaA[k] * (float) Math.cbrt(s.m[k] / (3f * s.m[p]));
        }
        float dx = s.x[k] - s.cmx, dy = s.y[k] - s.cmy, dz = s.z[k] - s.cmz;
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz) * (float) Math.cbrt(s.m[k] / (3f * Math.max(0.01f, s.mEstelar)));
    }

    void panelConstruir(Snap s, int k) {
        float pw = 224 * U, px = W - pw - 8 * U, top = H - 50 * U, bot = 52 * U;
        panel(px, bot, pw, top - bot, 0.9f);
        hit("cm:panel", px, bot, pw, top - bot);
        float x = px + 14 * U, w = pw - 28 * U;
        boolean luna = k >= 0 && !s.star[k];
        txt("Nuevo cuerpo", px + pw / 2, top - 14 * U, Align.center, 1f, 0.6f, 0.9f, 1f, 1f);
        float mT = cMasaT();
        slider("cm_masa", "Masa", String.format(Locale.US, mT < 1f ? "%.3f Tierras" : mT < 100f ? "%.1f Tierras" : "%.0f Tierras", mT), cMasa, x, top - 52 * U, w);
        if (luna) {
            float f = 0.03f + 0.47f * cDist;
            slider("cm_dist", "Distancia", String.format(Locale.US, "%d%% Hill · %.4f UA", (int) (f * 100), f * hillUI(s, k)), cDist, x, top - 90 * U, w);
        } else {
            slider("cm_dist", "Órbita", String.format(Locale.US, "%.2f UA", 0.02f * (float) Math.pow(7500.0, cDist)), cDist, x, top - 90 * U, w);
        }
        slider("cm_incl", "Inclinación", String.format(Locale.US, "%d°", Math.round((cIncl - 0.5f) * 57.3f)), cIncl, x, top - 128 * U, w);
        btn("cm_tipo", cGas ? "Tipo: gaseoso" : "Tipo: rocoso", x, bot + 66 * U, w, 32 * U, cGas);
        String host = luna ? "Luna de " + (s.name[k].isEmpty() ? "este cuerpo" : s.name[k]) : "Orbita a la estrella (toca un cuerpo para hacerle una luna)";
        txt(host, px + pw / 2, bot + 112 * U, Align.center, 0.62f, 0.7f, 0.85f, 0.95f, 0.95f);
        btn("cm_crear", luna ? "Crear luna" : "Crear planeta", x, bot + 14 * U, w, 40 * U);
    }

    // ------------------------------------------------------------------ PLANETA
    /** Sube los bytes ya pintados (por el hilo de mapa) a una textura que se reutiliza. */
    void subir(Mapa.Res r) {
        if (pmap != null && (pmap.getWidth() != r.w || pmap.getHeight() != r.h)) {
            pmap.dispose(); pmap = null;
            if (ptex != null) { ptex.dispose(); ptex = null; }
        }
        if (pmap == null) pmap = new Pixmap(r.w, r.h, Pixmap.Format.RGBA8888);
        java.nio.ByteBuffer bb = pmap.getPixels();
        bb.position(0); bb.put(r.px); bb.position(0);
        if (ptex == null) {
            ptex = new Texture(pmap);
            ptex.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        } else ptex.draw(pmap, 0, 0);
        resSubido = r;
    }

    void dibujaPlaneta(float dr) {
        PlanetV p = sim.plan();
        if (p != null && p.id != planetaId) p = null;
        pv = p;
        if (sub != SubVista.PLANETARIA) {
            mapa.fuente(null);
            dibujaSub(p, dr);
            return;
        }
        pl.dibujar(p, dr);
        if (p != null && ptex != null && resSubido != null && resSubido.id == planetaId) uiTiempo();
    }

    // ------------------------------------------------------------------ CAPAS (gigantes gaseosos y estrellas)
    void abrirCapas(int k) {
        Snap s = snap;
        capId = s.id[k]; vista = Vista.CAPAS;
        boolean st = s.star[k];
        capas.estrella = st;
        capSup = false; capas.superficie = false;
        capas.alt = st ? 0.6f : 0.35f; capas.lon = 0.3f; capas.lat = 0.15f; capas.tilt = 0.35f;
        capas.yaw = 0.4f; capas.pitch = 0.2f;
        capas.seed = (s.id[k] * 0.173f) % 1f;
        float[] c = st ? bb(s.sTempK[k] > 0 ? s.sTempK[k] : 5772f) : colorPlaneta(s, k);
        capas.c1[0] = c[0]; capas.c1[1] = c[1]; capas.c1[2] = c[2];
        if (st) {
            capas.c2[0] = c[0] * 0.55f; capas.c2[1] = c[1] * 0.45f; capas.c2[2] = c[2] * 0.40f;
            for (int i = 0; i < 3; i++) capas.c3[i] = lerp(c[i], 1f, 0.6f);
        } else {
            capas.c2[0] = c[0] * 0.55f + 0.05f; capas.c2[1] = c[1] * 0.55f + 0.02f; capas.c2[2] = c[2] * 0.60f;
            capas.c3[0] = lerp(c[0], 1f, 0.55f); capas.c3[1] = lerp(c[1], 0.97f, 0.55f); capas.c3[2] = lerp(c[2], 0.9f, 0.55f);
        }
    }

    void dibujaCapas(float dr) {
        Snap s = snap;
        int k = s.indiceDe(capId);
        if (k < 0 || s.activoId != sysTarget) { vista = Vista.SISTEMA; capId = -1; return; }
        endShape();
        capas.tiempo = reloj;
        if (!capas.listo()) {
            txt("Este dispositivo no pudo compilar el shader de capas", W / 2, H / 2, Align.center, 0.9f, 1f, 0.6f, 0.4f, 1f);
        } else capas.dibujar(W, H, 60f);
        boolean st = s.star[k];
        float Rkm = radioReal(s, k) * 1.496e8f;
        float T = st ? (s.sTempK[k] > 0 ? s.sTempK[k] : 5772f) : s.T[k];
        float me = st ? s.m[k] * 333000f : s.m[k] / Universo.ME;
        float gSup = 9.81f * me / Math.max((Rkm / 6371f) * (Rkm / 6371f), 1e-6f);
        float mu = st ? 0.6f : 2.3f;
        float Hkm = (float) (1.380649e-23 * T / (mu * 1.6726e-27 * Math.max(gSup, 0.01f)) / 1000.0);   // altura de escala
        float unidadKm = st ? 400f : Math.max(Hkm * 0.25f, 1f);
        float altKm = capSup ? capas.alt * unidadKm : capas.alt * Rkm;
        float presion = (float) Math.exp(-Math.min(altKm / Math.max(Hkm, 1f), 60f));
        String[] inf = new String[5];
        inf[0] = (capSup ? "Superficie relativa: " : "Vista aérea: ") + (st ? "fotosfera" : "techo de nubes (~1 bar)");
        inf[1] = String.format(Locale.US, "Altitud: %s sobre %s", fmtDist(altKm / 1.496e8f), st ? "la fotosfera" : "las nubes");
        inf[2] = String.format(Locale.US, "Temperatura de la capa: %d K   ·   gravedad: %.0f m/s2", (int) T, gSup);
        inf[3] = st ? String.format(Locale.US, "Radio: %s   ·   masa: %.2f soles", fmtDist(radioReal(s, k)), s.m[k])
                : String.format(Locale.US, "Presión aprox.: %s   ·   radio: %s", capSup ? "1 bar y subiendo hacia abajo" : (presion < 1e-4f ? "<0,0001 bar" : String.format(Locale.US, "%.4f bar", presion)), fmtDist(radioReal(s, k)));
        inf[4] = capSup ? "Arrastra para mirar alrededor  ·  pellizca para subir o bajar" : "Arrastra para recorrer el cuerpo  ·  pellizca o usa la barra para acercarte";
        for (int i = 0; i < inf.length; i++)
            txt(inf[i], 10 * U, H - 58 * U - i * 13 * U, Align.left, 0.68f, 0.9f, 0.95f, 1f, 0.95f);
        // controles
        float sw = 230 * U, sx0 = W / 2 - sw / 2;
        float v = capSup ? (float) (Math.log(capas.alt / 0.02f) / Math.log(600.0)) : (float) (Math.log(capas.alt / 0.001f) / Math.log(4000.0));
        slider("cv_alt", "Altitud", fmtDist(altKm / 1.496e8f), v, sx0, 64 * U, sw);
        if (!capSup) slider("cv_tilt", "Inclinación de la vista", capas.tilt < 0.2f ? "hacia abajo" : capas.tilt > 1.4f ? "al horizonte" : "oblicua", capas.tilt / 2.1f, sx0, 104 * U, sw);
        if (!st && !s.name[k].isEmpty()) accionesAbajo(new String[]{"cv_aer", "cv_sup", "cv_datos"}, new String[]{"Aérea", "Superficie", "Datos"}, new boolean[]{!capSup, capSup, false});
        else accionesAbajo(new String[]{"cv_aer", "cv_sup"}, new String[]{"Aérea", "Superficie"}, new boolean[]{!capSup, capSup});
        topBar(s.name[k] + "  ·  " + (capSup ? "Superficie" : "Capas"));
        btn("cv_volver", "< Volver", 8 * U, barY(), 84 * U, barH());
        uiTiempo();
    }

    // ------------------------------------------------------------------ SUB-VISTAS DEL PLANETA
    void salirPlaneta() {
        vista = Vista.SISTEMA; sim.mirar(-1); planetaId = -1;
        sub = SubVista.PLANETARIA; esc.reset(); pl.idPlaneta = -1;
    }

    void cambiarSub(SubVista nueva) {
        int o = nueva.ordinal();
        boolean escena = o >= 1 && o <= 4;
        if (!escena) esc.reset();
        if (nueva == SubVista.ESPECIES || nueva == SubVista.ASENTAMIENTOS) Arrays.fill(scrollEsp, 0f);
        sub = nueva;
    }

    void avanzarSub() {
        SubVista[] v = SubVista.values();
        cambiarSub(v[(sub.ordinal() + 1) % v.length]);
    }

    /** Botón arriba a la derecha: pasa a la siguiente vista. */
    void flechaSig(float w) {
        String sig = NOMBRE_SUB[(sub.ordinal() + 1) % NOMBRE_SUB.length];
        btn("sig", sig + " >", W - 8 * U - w, barY(), w, barH());
    }

    void botonesSub(boolean otro) {
        if (otro && esc != null && (sub == SubVista.TIERRA || sub == SubVista.COSTA))
            accionesAbajo(new String[]{"mapa", "otro", "explorar", "avatar"},
                    new String[]{"Mapa", "Otro sitio", esc.explorando() ? "Detener" : "Explorar", esc.avatarNombre()},
                    new boolean[]{false, false, esc.explorando(), false});
        else if (otro) accionesAbajo(new String[]{"mapa", "otro"}, new String[]{"Mapa", "Otro sitio"}, null);
        else accionesAbajo(new String[]{"mapa"}, new String[]{"Mapa"}, null);
    }

    /** Palanca virtual del explorador (abajo a la derecha): se lee por sondeo mientras el dedo la mantiene. */
    void joystick() {
        float r = 46 * U, cx = W - 86 * U, cy = 130 * U;
        hit("joy", cx - r * 1.5f, cy - r * 1.5f, r * 3f, r * 3f);
        float jx = 0f, jy = 0f;
        for (int i = 0; i < 2; i++) {
            if (pd[i] && "joy".equals(cap[i])) {
                jx = Math.max(-1f, Math.min(1f, (px[i] - cx) / r));
                jy = Math.max(-1f, Math.min(1f, (py[i] - cy) / r));
            }
        }
        esc.caminar(jy, jx, Math.min(0.05f, com.badlogic.gdx.Gdx.graphics.getDeltaTime()));
        shape(false, ShapeType.Filled);
        sr.setColor(0.1f, 0.2f, 0.3f, 0.45f); sr.circle(cx, cy, r, 40);
        sr.setColor(0.5f, 0.85f, 1f, 0.75f); sr.circle(cx + jx * r * 0.6f, cy + jy * r * 0.6f, r * 0.38f, 32);
    }

    void dibujaSub(PlanetV p, float dr) {
        endShape();
        if (sub == SubVista.ESPECIES) {
            dibujaEspecies(p);
            botonesSub(false);
        } else if (sub == SubVista.ASENTAMIENTOS) {
            dibujaAsentamientos(p);
            botonesSub(false);
        } else {
            int m = sub.ordinal();
            String est = esc.estado(p, m);
            if (est != null) {
                txt(est, W / 2, H / 2 + 12 * U, Align.center, 0.95f, 1f, 0.85f, 0.5f, 1f);
                txt("Usa el botón de arriba a la derecha para cambiar de vista", W / 2, H / 2 - 12 * U, Align.center, 0.75f, 0.7f, 0.85f, 1f, 0.9f);
            } else {
                esc.dibujar(p, m, reloj, W, H, U, ortho, sr, cam);
                String[] inf = esc.info(p, reloj);
                for (int i = 0; i < inf.length; i++)
                    txt(inf[i], 10 * U, H - 58 * U - i * 13 * U, Align.left, 0.68f, 0.9f, 0.95f, 1f, 0.95f);
                if ((sub == SubVista.TIERRA || sub == SubVista.COSTA) && esc.explorando()) joystick();
                if (sub == SubVista.SUBMARINA) {
                    float lx = W - 70 * U, ly = 118 * U;
                    esc.lupa(p, reloj, lx, ly, 46 * U, U, ortho, sr);
                    txt(esc.lupaTxt, lx - 10 * U, ly - 62 * U, Align.center, 0.65f, 0.8f, 0.95f, 1f, 0.95f);
                }
            }
            uiTiempo();
            botonesSub(true);
        }
        topBar(p.name + "  ·  " + NOMBRE_SUB[sub.ordinal()]);
        btn("volver", "< Volver", 8 * U, barY(), 84 * U, barH());
        flechaSig(112 * U);
    }

    // ---- especies: 4 scroll views (arriba plantas, abajo animales; izquierda marino, derecha terrestre)
    void dibujaEspecies(PlanetV p) {
        float top = H - 52 * U, bot = 54 * U, gap = 8 * U, mx = 10 * U;
        float pw = (W - 2 * mx - gap) / 2f, ph = (top - bot - gap) / 2f;
        for (int k = 0; k < 4; k++) {
            boolean der = (k & 1) == 1, abajo = k >= 2;
            float x = mx + (der ? pw + gap : 0f), y = abajo ? bot : bot + ph + gap;
            pnx[k] = x; pny[k] = y; pnw[k] = pw; pnh[k] = ph;
            panelEspecies(p, k, x, y, pw, ph);
        }
    }

    void panelEspecies(PlanetV p, int k, float x, float y, float pw, float ph) {
        boolean planta = k < 2;
        boolean izq = (k & 1) == 0;
        boolean marino = izq == IZQ_MARINO;
        ArrayList<PlanetV.Esp> lista = new ArrayList<>();
        for (PlanetV.Esp e : p.esp) {
            if (e.planta != planta) continue;
            if (marino ? e.marino : e.terrestre) lista.add(e);
        }
        String ambito = p.gaseoso ? "en suspensión" : marino ? (planta ? "marinas" : "marinos") : (planta ? "terrestres" : "terrestres");
        String titulo = (planta ? "Plantas " : "Animales ") + ambito + " (" + lista.size() + ")";
        float hdr = 22 * U, rowH = 44 * U, sh = ph - hdr;

        panel(x, y, pw, ph, 0.80f);
        txt(titulo, x + 8 * U, y + ph - hdr / 2, Align.left, 0.78f, 0.7f, 0.95f, 1f, 1f);

        float contenido = lista.size() * rowH;
        float maxS = Math.max(0f, contenido - sh);
        if (scrollEsp[k] > maxS) scrollEsp[k] = maxS;
        if (scrollEsp[k] < 0f) scrollEsp[k] = 0f;
        float sc = scrollEsp[k];

        if (lista.isEmpty()) {
            txt(p.hayVida ? "Ninguna" : "Sin vida", x + pw / 2, y + sh / 2, Align.center, 0.8f, 0.5f, 0.6f, 0.7f, 0.9f);
            return;
        }
        endShape();
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glScissor((int) x, (int) y, (int) pw, (int) sh);
        shape(false, ShapeType.Filled);
        float maxBio = 0.0001f;
        for (PlanetV.Esp e : lista) maxBio = Math.max(maxBio, e.bioMar + e.bioTierra);
        for (int i = 0; i < lista.size(); i++) {
            PlanetV.Esp e = lista.get(i);
            float yt = y + sh + sc - i * rowH, yb = yt - rowH;
            if (yb > y + sh || yt < y) continue;
            if ((i & 1) == 0) { sr.setColor(0.08f, 0.14f, 0.22f, 0.55f); sr.rect(x + 2 * U, yb, pw - 4 * U, rowH - 2 * U); }
            float[] c = hsv(e.hue, 0.7f, 0.75f);
            sr.setColor(c[0], c[1], c[2], 1f);
            sr.rect(x + 8 * U, yb + 8 * U, 12 * U, rowH - 18 * U);
            float frac = (e.bioMar + e.bioTierra) / maxBio;
            sr.setColor(0.4f, 0.85f, 0.6f, 0.9f);
            sr.rect(x + 28 * U, yb + 5 * U, (pw - 40 * U) * frac, 3 * U);
        }
        endShape();
        sb.setProjectionMatrix(ortho);
        sb.begin();
        for (int i = 0; i < lista.size(); i++) {
            PlanetV.Esp e = lista.get(i);
            float yt = y + sh + sc - i * rowH;
            if (yt - rowH > y + sh || yt < y) continue;
            font.getData().setScale(0.78f * U * 0.85f);
            font.setColor(0.93f, 0.97f, 1f, 1f);
            font.draw(sb, e.nombre, x + 28 * U, yt - 7 * U, 0, e.nombre.length(), pw - 36 * U, Align.left, false, "..");
            font.getData().setScale(0.56f * U * 0.85f);
            font.setColor(0.6f, 0.72f, 0.82f, 0.95f);
            font.draw(sb, e.detalle, x + 28 * U, yt - 24 * U, 0, e.detalle.length(), pw - 36 * U, Align.left, false, "..");
        }
        sb.end();
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
    }

    void dibujaAsentamientos(PlanetV p) {
        float top = H - 52 * U, bot = 54 * U, mx = 10 * U, gap = 8 * U;
        float mw = W - 2 * mx, mh = Math.min(mw / 2f, (top - bot) * 0.45f);
        float my = top - mh;
        panel(mx, my, mw, mh, 0.80f);
        PlanetV.Asent[] as = p.asent == null ? new PlanetV.Asent[0] : p.asent;
        shape(false, ShapeType.Filled);
        sr.setColor(0.25f, 0.4f, 0.55f, 0.35f);
        for (int i = 1; i < 4; i++) sr.rect(mx + mw * i / 4f, my, 1f, mh);
        for (int i = 1; i < 2; i++) sr.rect(mx, my + mh * i / 2f, mw, 1f);
        for (PlanetV.Asent a : as) {
            float rad = (float) Math.max(2.0, Math.min(7.0, 1.5 + Math.log10(Math.max(10.0, a.pob)))) * U;
            boolean col = "Colonia".equals(a.tipo);
            sr.setColor(col ? 0.5f : 1f, col ? 0.9f : 0.8f, col ? 1f : 0.3f, 0.95f);
            sr.circle(mx + a.u * mw, my + (1f - a.v) * mh, rad, 12);
        }
        endShape();
        float ly = my - gap, hdr = 22 * U, rowH = 36 * U, sh = ly - bot - hdr;
        panel(mx, bot, mw, ly - bot, 0.80f);
        String tit = as.length == 0 ? "Sin asentamientos" : "Asentamientos (" + as.length + ")";
        txt(tit, mx + 8 * U, ly - hdr / 2, Align.left, 0.78f, 0.7f, 0.95f, 1f, 1f);
        float maxS = Math.max(0f, as.length * rowH - sh);
        if (scrollEsp[0] > maxS) scrollEsp[0] = maxS;
        float sc = scrollEsp[0];
        endShape();
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
        Gdx.gl.glScissor((int) mx, (int) bot, (int) mw, (int) Math.max(1f, sh));
        sb.setProjectionMatrix(ortho);
        sb.begin();
        for (int i = 0; i < as.length; i++) {
            float yt = bot + sh + sc - i * rowH;
            if (yt - rowH > bot + sh || yt < bot) continue;
            PlanetV.Asent a = as[i];
            font.getData().setScale(0.78f * U * 0.85f);
            font.setColor(0.93f, 0.97f, 1f, 1f);
            String t1 = a.tipo + " " + a.nombre;
            font.draw(sb, t1, mx + 10 * U, yt - 7 * U, 0, t1.length(), mw - 20 * U, Align.left, false, "..");
            font.getData().setScale(0.56f * U * 0.85f);
            font.setColor(0.6f, 0.72f, 0.82f, 0.95f);
            String t2 = "Población: " + Civ.fmtPob(a.pob) + String.format(Locale.US, "  ·  lon %d°  lat %d°", (int) (a.u * 360f - 180f), (int) (90f - a.v * 180f));
            font.draw(sb, t2, mx + 10 * U, yt - 22 * U, 0, t2.length(), mw - 20 * U, Align.left, false, "..");
        }
        sb.end();
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST);
    }

    void scrollEspecies(float x, float y, float dy) {
        for (int k = 0; k < 4; k++) {
            if (x >= pnx[k] && x <= pnx[k] + pnw[k] && y >= pny[k] && y <= pny[k] + pnh[k]) {
                scrollEsp[k] = Math.max(0f, scrollEsp[k] + dy);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ HUD planetario
    static String atmTxt(float a, boolean gas, int tipo) {
        if (gas) return "Envoltura gaseosa";
        if (a < 0.08f) return "Sin atmósfera";
        if (a < 0.3f) return "Muy tenue";
        if (a < 0.8f) return "Tenue";
        if (a < 1.5f) return "Moderada";
        if (a < 3f) return "Densa";
        return "Aplastante";
    }

    void medidor(String etq, String val, float frac, float x, float y, float w, float r, float g, float b) {
        txt(etq, x, y + 17 * U, Align.left, 0.72f, 0.65f, 0.8f, 0.95f, 0.95f);
        txt(val, x + w, y + 17 * U, Align.right, 0.72f, 0.92f, 0.96f, 1f, 1f);
        float th = 6 * U;
        rrect(x, y, w, th, th / 2, 0.15f, 0.22f, 0.32f, 0.9f);
        rrect(x, y, Math.max(th, w * cl(frac)), th, th / 2, r, g, b, 0.95f);
    }

    // ------------------------------------------------------------------ UI general
    void uiTiempo() {
        float bx = 32 * U, by = 62 * U;
        barMid = 146 * U; barHalf = 44 * U;
        float top = barMid + barHalf, bot = barMid - barHalf;
        panel(4 * U, 6 * U, 56 * U, top + 12 * U - 6 * U, 0.6f);
        hit("tpause", bx - 22 * U, by - 22 * U, 44 * U, 44 * U);
        shape(false, ShapeType.Line);
        sr.setColor(0.4f, 0.8f, 1f, 0.9f); sr.circle(bx, by, 18 * U, 24);
        shape(false, ShapeType.Filled);
        sr.setColor(0.7f, 0.92f, 1f, 1f);
        if (barra == 0) sr.triangle(bx - 5 * U, by - 8 * U, bx - 5 * U, by + 8 * U, bx + 9 * U, by);
        else { sr.rect(bx - 8 * U, by - 8 * U, 5 * U, 16 * U); sr.rect(bx + 3 * U, by - 8 * U, 5 * U, 16 * U); }

        hit("barra", bx - 22 * U, bot - 12 * U, 44 * U, top - bot + 24 * U);
        rrect(bx - 1.5f * U, bot, 3 * U, top - bot, 1.5f * U, 0.2f, 0.32f, 0.45f, 0.9f);
        float ty = barMid + barra * barHalf;
        rrect(bx - 1.5f * U, Math.min(ty, barMid), 3 * U, Math.abs(ty - barMid), 1.5f * U, 0.4f, 0.8f, 1f, 0.95f);
        shape(false, ShapeType.Filled);
        sr.setColor(0.4f, 0.8f, 1f, 0.22f); sr.circle(bx, ty, 12 * U, 20);
        sr.setColor(0.85f, 0.97f, 1f, 1f); sr.circle(bx, ty, 7 * U, 20);

        float rate = rateOf(barra);
        if (rate != 0) {
            txt(rate >= 1000f ? String.format(Locale.US, "%.1e años/s", rate) : String.format(Locale.US, "%.2f años/s", rate), bx + 18 * U, ty, Align.left, 0.7f, 0.8f, 0.95f, 1f, 0.9f);
            if (snap != null && snap.limitado)
                txt(String.format(Locale.US, "CPU: %.1f años/s", snap.rateReal), bx + 18 * U, ty - 12 * U, Align.left, 0.6f, 1f, 0.7f, 0.4f, 0.95f);
        }
        if (snap != null && snap.ns > 0)
            txt(String.format(Locale.US, "Año %.1f", snap.t), bx, 24 * U, Align.center, 0.62f, 0.8f, 0.95f, 1f, 0.85f);
    }

    /** Título del visor del cosmos. Dentro de una galaxia cuenta sus estrellas reales (el campo estelar), no solo los sistemas ya abiertos. */
    String tituloCosmos(Snap s) {
        Galaxia g = galDentro;
        if (g == null) return "Cosmos  ·  " + s.ns + (s.ns == 1 ? " sistema" : " sistemas");
        CampoEstelar c = campoDe(g);
        String nm = g.nombre == null || g.nombre.isEmpty() ? "Galaxia" : g.nombre;
        return nm + "  ·  " + fmtEstrellas(c.total) + " estrellas";
    }

    String fmtEstrellas(float n) {
        if (n >= 1e9f) return String.format(Locale.US, "%.2f mil millones de", n / 1e9f);
        if (n >= 1e6f) return String.format(Locale.US, "%.0f millones de", n / 1e6f);
        if (n >= 1e3f) return String.format(Locale.US, "%.0f mil", n / 1e3f);
        return String.format(Locale.US, "%.0f", n);
    }

    void uiGeneral() {
        if (vista != Vista.SISTEMA) construir = false;
        uiTiempo();
        Snap s = snap;
        if (s == null) return;
        if (colocando && vista == Vista.COSMOS) { uiColocar(s); return; }
        int k = (vista == Vista.SISTEMA && selId >= 0) ? s.indiceDe(selId) : -1;
        String titulo = vista == Vista.COSMOS ? tituloCosmos(s)
                : k >= 0 ? tituloCuerpo(s, k) : (libre ? "Sistema  ·  vista libre" : "Sistema");
        topBar(titulo);

        // barra superior: izquierda = buscar; derecha = acciones de la vista
        float by = barY(), bh = barH(), gp = 6 * U;
        float x;
        if (visitante) {
            float lw = 40 * U;
            x = W - 8 * U - lw;
            botonLupaVida(x, by, lw, bh);
            if (vista == Vista.SISTEMA) {
                btn("vis_cosmos", "< Cosmos", 8 * U, by, 84 * U, bh);
                x -= gp + 112 * U;
                btn("ver", modoVer == ModoVer.NORMAL ? "Ver: Normal" : "Ver: Habitable", x, by, 112 * U, bh, modoVer == ModoVer.HABITABLE);
                x -= gp + 70 * U;
                if (!nave) btn("libre", "Libre", x, by, 70 * U, bh, libre);
            }
            if (vista == Vista.COSMOS) btn("nave", "Nave", x - gp - 70 * U, by, 70 * U, bh, nave);
        } else {
            btn("lupa", "Buscar", 8 * U, by, 76 * U, bh, busqueda);
            x = W - 8 * U - 92 * U;
            btn("nuevo", "+ Sistema", x, by, 92 * U, bh);
            if (vista == Vista.COSMOS) btn("gal_nueva", "+ Galaxia", x - gp - 92 * U, by, 92 * U, bh);
            if (vista == Vista.COSMOS) btn("nave", "Nave", x - 2 * gp - 92 * U - 70 * U, by, 70 * U, bh, nave);
            if (vista == Vista.SISTEMA) {
                x -= gp + 112 * U;
                btn("ver", modoVer == ModoVer.NORMAL ? "Ver: Normal" : "Ver: Habitable", x, by, 112 * U, bh, modoVer == ModoVer.HABITABLE);
                x -= gp + 100 * U;
                btn("editar", editar ? "Salir edición" : "Editar", x, by, 100 * U, bh, editar);
                x -= gp + 70 * U;
                if (!nave) btn("libre", "Libre", x, by, 70 * U, bh, libre);
            }
        }

        minimapa();
        panelArbol(s);

        if (visitante) panelVida(s);

        // lista de búsqueda: cuelga justo debajo del botón Buscar; con scroll si hay muchos sistemas
        if (!visitante && busqueda) {
            int n = s.ns;
            float px = 70 * U, rowH = 32 * U, pw = 176 * U, top = H - 48 * U;
            if (n == 0) {
                panel(px, top - rowH, pw, rowH, 0.88f);
                txt("Sin señales", px + pw / 2, top - rowH / 2, Align.center, 0.9f, 0.6f, 0.7f, 0.8f, 0.9f);
            } else {
                float zh = Math.min(n * rowH, top - 52 * U);
                panel(px - 4 * U, top - zh - 4 * U, pw + 8 * U, zh + 8 * U, 0.88f);
                float off = scrollBegin("busq", px, top - zh, pw, zh, n * rowH);
                float bw = n * rowH > zh ? pw - 8 * U : pw;
                for (int i = 0; i < n; i++) {
                    float yb = top + off - (i + 1) * rowH;
                    if (yb > top || yb + rowH < top - zh) continue;
                    btn("sys:" + s.sId[i], s.sNombre[i], px, yb, bw, rowH - 3 * U);
                }
                scrollEnd();
            }
        } else scrollOff.remove("busq");

        if (vista == Vista.SISTEMA) {
            if (editar) {
                if (k < 0) {
                    txt("Edición: toca un planeta para cambiar su órbita", W / 2, 30 * U, Align.center, 0.9f, 1f, 0.85f, 0.4f, 1f);
                } else {
                    float cm = (float) Math.hypot(s.x[k] - s.cmx, s.z[k] - s.cmz);
                    float sw = 240 * U, sx0 = W / 2 - sw / 2;
                    float v = (float) (Math.log(editR / 0.05f) / Math.log(2000.0));
                    slider("orbita", String.format(Locale.US, "Órbita: %.2f UA", editR), String.format(Locale.US, "actual %.2f", cm), v, sx0, 34 * U, sw);
                }
            } else {
                boolean puede = k >= 0 && !s.star[k] && !s.name[k].isEmpty();
                java.util.ArrayList<String> ids = new java.util.ArrayList<>(), tx = new java.util.ArrayList<>();
                java.util.ArrayList<Boolean> ac = new java.util.ArrayList<>();
                if (k >= 0) {
                    ids.add("acercar"); tx.add("Acercar"); ac.add(false);
                    if (puedeEntrar(s, k)) { ids.add("entrar"); tx.add("Entrar"); ac.add(false); }
                    if (puede && !visitante) { ids.add("capturar"); tx.add(capturando ? "Cancelar" : "Capturar luna"); ac.add(capturando); }
                }
                if (!visitante) { ids.add("cm_abrir"); tx.add("+ Cuerpo"); ac.add(construir); }
                boolean[] act = new boolean[ac.size()];
                for (int i = 0; i < act.length; i++) act[i] = ac.get(i);
                if (!ids.isEmpty()) accionesAbajo(ids.toArray(new String[0]), tx.toArray(new String[0]), act);
                if (capturando) txt("Toca el cuerpo que será su luna", W / 2, 62 * U, Align.center, 0.9f, 1f, 0.85f, 0.4f, 1f);
                if (construir && !visitante) panelConstruir(s, k);
            }
            if (libre && !nave) {
                float bw = 78 * U, bh2 = 32 * U, x0 = 8 * U;
                btn("lib_f", "Adelante", x0, 100 * U, bw, bh2, false);
                btn("lib_b", "Atrás", x0, 62 * U, bw, bh2, false);
                btn("lib_u", "Subir", x0 + bw + 6 * U, 100 * U, bw * 0.8f, bh2, false);
                btn("lib_d", "Bajar", x0 + bw + 6 * U, 62 * U, bw * 0.8f, bh2, false);
                btn("lib_t", "Turbo", x0, 138 * U, bw, bh2, turbo);
                txt(String.format(Locale.US, "Altitud: %s", fmtDist(libreNear)), x0, 184 * U, Align.left, 0.7f, 0.8f, 0.95f, 1f, 0.95f);
            }
            if (avisoT > 0f) {
                avisoT -= Gdx.graphics.getDeltaTime();
                txt(avisoSis, W / 2, 84 * U, Align.center, 0.85f, 0.9f, 1f, 0.8f, 1f);
            }
        } else if (avisoT > 0f) {
            avisoT -= Gdx.graphics.getDeltaTime();
            txt(avisoSis, W / 2, 84 * U, Align.center, 0.85f, 0.9f, 1f, 0.8f, 1f);
        }
        uiCarga();
    }

    /** Botón de la lupa (arriba a la derecha, sin texto): busca los mundos donde ha surgido vida. */
    void botonLupaVida(float x, float y, float w, float h) {
        btn("vida", "", x, y, w, h, vidaPanel);
        float cx = x + w / 2f, cy = y + h / 2f, r = 7 * U;
        shape(false, ShapeType.Line);
        sr.setColor(0.85f, 0.97f, 1f, 1f);
        for (int k = 0; k < 3; k++) sr.circle(cx - 2 * U, cy + 2 * U, r - k * 0.7f * U, 24);
        shape(false, ShapeType.Filled);
        sr.setColor(0.85f, 0.97f, 1f, 1f);
        sr.rectLine(cx + 3 * U, cy - 3 * U, cx + 10 * U, cy - 10 * U, 2.4f * U);
        if (vidaCuenta > 0) {
            sr.setColor(0.3f, 1f, 0.5f, 1f);
            sr.circle(x + w - 3 * U, y + h - 3 * U, 7 * U, 16);
            txt(String.valueOf(Math.min(vidaCuenta, 99)), x + w - 3 * U, y + h - 3 * U, Align.center, 0.6f, 0.02f, 0.15f, 0.05f, 1f);
        }
    }

    /** Lista de mundos con vida (cuelga bajo la lupa). Tocar uno viaja a su sistema y se acerca al planeta. */
    float arbolT;

    /** Cuadro centro-derecha: el árbol de linajes del salto evolutivo, en tiempo real mientras la vida se pone al día. */
    void panelArbol(Snap s) {
        Life.ArbolV a = s == null ? null : s.arbol;
        if (a == null || vista != Vista.SISTEMA || cargando) { arbolT = 0f; return; }
        if (a.activo) arbolT = 0f;
        else { arbolT += com.badlogic.gdx.Gdx.graphics.getDeltaTime(); if (arbolT > 5f) return; }
        float pw = 156 * U, ph = 132 * U, px = W - 8 * U - pw, py = H / 2f - ph / 2f;
        panel(px, py, pw, ph, 0.9f);
        float x0 = px + 10 * U, x1 = px + pw - 10 * U, y0 = py + 20 * U, y1 = py + ph - 40 * U;
        int n = a.id.length;
        float span = Math.max(1e-3f, a.e1 - a.e0);
        float tNow = a.e0 + span * (a.total > 0 ? a.hechos / (float) a.total : 1f);
        float xNow = x0 + (Math.min(1f, Math.max(0f, (tNow - a.e0) / span))) * (x1 - x0);
        float rowH = (y1 - y0) / Math.max(4, n);
        shape(false, ShapeType.Filled);
        int[] fila = new int[n];
        for (int i = 0; i < n; i++) fila[i] = i;
        for (int i = 0; i < n; i++) {
            float xb = x0 + (Math.min(1f, Math.max(0f, (a.nac[i] - a.e0) / span))) * (x1 - x0);
            float yi = y1 - (i + 0.5f) * rowH;
            int pi = -1;
            for (int k = 0; k < n; k++) if (a.id[k] == a.par[i]) { pi = k; break; }
            float hue = i / (float) Math.max(1, n);
            float cr = 0.35f + 0.5f * hue, cg = 0.95f - 0.35f * hue, cb = 0.65f + 0.3f * hue;
            if (pi >= 0) {
                float yp = y1 - (pi + 0.5f) * rowH;
                sr.setColor(0.55f, 0.75f, 0.9f, 0.9f);
                sr.rect(xb - 0.5f * U, Math.min(yp, yi), 1f * U, Math.abs(yp - yi));
            }
            sr.setColor(cr, cg, cb, 0.95f);
            sr.rect(xb, yi - 0.75f * U, Math.max(2f * U, xNow - xb), 1.5f * U);
            sr.circle(xb, yi, 2.2f * U, 10);
        }
        float bw = pw - 20 * U;
        rrect(px + 10 * U, py + ph - 26 * U, bw, 5 * U, 2.5f * U, 0.2f, 0.32f, 0.45f, 1f);
        rrect(px + 10 * U, py + ph - 26 * U, Math.max(5 * U, bw * a.prog), 5 * U, 2.5f * U, 0.4f, 0.8f, 1f, 1f);
        txt("Árbol de linajes" + (a.nombre.isEmpty() ? "" : " · " + a.nombre), px + pw / 2, py + ph - 8 * U, Align.center, 0.62f, 0.85f, 0.95f, 1f, 1f);
        txt(a.activo ? a.hechos + "/" + a.total + " ramas · " + a.vivos + " vivos" : "Listo · " + a.vivos + " linajes", px + pw / 2, py + 8 * U, Align.center, 0.58f, 0.7f, 0.85f, 0.95f, 1f);
    }

    void panelVida(Snap s) {
        if (!vidaPanel || s.sVida == null) { scrollOff.remove("vida"); return; }
        int n = 0;
        for (int i = 0; i < s.ns; i++) if (s.sVida[i] > 0) n++;
        float pw = 236 * U, rowH = 36 * U, top = H - 48 * U, px = W - 8 * U - pw;
        if (n == 0) {
            float ph = 44 * U;
            panel(px, top - ph, pw, ph, 0.9f);
            hit("vida_panel", px, top - ph, pw, ph);
            txt("Aún no se detecta vida", px + pw / 2, top - 16 * U, Align.center, 0.85f, 0.75f, 0.88f, 1f, 1f);
            txt("Acelera el tiempo y espera", px + pw / 2, top - 32 * U, Align.center, 0.65f, 0.6f, 0.75f, 0.9f, 0.95f);
            return;
        }
        float zh = Math.min(n * rowH, top - 52 * U);
        panel(px - 4 * U, top - zh - 4 * U, pw + 8 * U, zh + 8 * U, 0.9f);
        float off = scrollBegin("vida", px, top - zh, pw, zh, n * rowH);
        float bw = n * rowH > zh ? pw - 8 * U : pw;
        int row = 0;
        for (int i = 0; i < s.ns; i++) {
            if (s.sVida[i] <= 0) continue;
            float yb = top + off - (row + 1) * rowH;
            row++;
            if (yb > top || yb + rowH < top - zh) continue;
            btn("vida:" + s.sId[i] + ":" + s.sVidaId[i], "", px, yb, bw, rowH - 3 * U);
            txt(s.sVidaNom[i], px + 10 * U, yb + (rowH - 3 * U) * 0.68f, Align.left, 0.76f, 0.9f, 1f, 0.92f, 1f);
            txt(NIV[Math.min(8, s.sVida[i])] + "  ·  " + s.sNombre[i], px + 10 * U, yb + (rowH - 3 * U) * 0.3f, Align.left, 0.58f, 0.6f, 0.8f, 0.95f, 1f);
        }
        scrollEnd();
    }

    /** Viaja al sistema del mundo con vida y, al llegar, se acerca a ese planeta. */
    void visitarVida(int sid, int bid) {
        vidaPanel = false;
        if (!(vista == Vista.SISTEMA && sysTarget == sid)) entrarSistema(sid);
        pendPlaneta = bid;
    }

    boolean puedeEntrar(Snap s, int k) {
        if (s.star[k]) return s.tipoEst[k] != 3;
        return !s.name[k].isEmpty();
    }

    boolean tieneCapas(Snap s, int k) {
        if (s.star[k]) return s.tipoEst[k] != 3;
        return !s.name[k].isEmpty() && s.gasF[k] >= 0.25f;
    }

    String tituloCuerpo(Snap s, int k) {
        if (s.star[k]) return s.name[k] + "  ·  " + NOM_TIPO[s.tipoEst[k] & 3] + (s.tipoEst[k] == 3 ? "" : "  ·  " + (int) (s.sTempK[k] > 0 ? s.sTempK[k] : 5772f) + " K");
        if (s.name[k].isEmpty()) return nombreMenor(s, k) + "  ·  " + fmtDist(radioReal(s, k)) + " de radio";
        return s.name[k] + "  ·  " + s.clase[k] + "  ·  " + (int) s.T[k] + " K";
    }

    /** UA -> texto legible (km, millones de km o UA). */
    static String fmtDist(float ua) {
        double km = ua * 1.496e8;
        if (km < 1.0) return String.format(Locale.US, "%.0f m", km * 1000.0);
        if (km < 100000.0) return String.format(Locale.US, "%.1f km", km);
        if (ua < 0.5f) return String.format(Locale.US, "%.0f mil km", km / 1000.0);
        return String.format(Locale.US, "%.2f UA", ua);
    }

    void minimapa() {
        Snap s = snap;
        mms = 110 * U; mmx = W - mms - 12 * U; mmy = 12 * U;
        hit("mini", mmx, mmy, mms, mms);
        float cx = 0, cy = 0, half = 150f;
        if (s.ns > 0) {
            for (int i = 0; i < s.ns; i++) { cx += s.sUx[i]; cy += s.sUy[i]; }
            cx /= s.ns; cy /= s.ns;
            float md = 0;
            for (int i = 0; i < s.ns; i++) md = Math.max(md, Math.max(Math.abs(s.sUx[i] - cx), Math.abs(s.sUy[i] - cy)));
            half = Math.max(150f, md * 1.3f);
        }
        bcx = cx; bcy = cy; bhalf = half;
        panel(mmx, mmy, mms, mms, 0.78f);
        shape(false, ShapeType.Filled);
        for (int i = 0; i < s.ns; i++) {
            float[] c = bb(s.sTemp[i]);
            sr.setColor(c[0], c[1], c[2], 1f);
            sr.circle(mmx + mms / 2 + (s.sUx[i] - bcx) / bhalf * mms / 2, mmy + mms / 2 + (s.sUy[i] - bcy) / bhalf * mms / 2, 2.2f * U, 8);
        }
        shape(false, ShapeType.Line);
        if (vista == Vista.SISTEMA) {
            for (int i = 0; i < s.ns; i++) if (s.sId[i] == sysTarget) {
                sr.setColor(1f, 1f, 1f, 0.9f);
                sr.circle(mmx + mms / 2 + (s.sUx[i] - bcx) / bhalf * mms / 2, mmy + mms / 2 + (s.sUy[i] - bcy) / bhalf * mms / 2, 4.5f * U, 16);
            }
        } else {
            float mx = mmx + mms / 2 + (ccx - bcx) / bhalf * mms / 2, my = mmy + mms / 2 + (ccy - bcy) / bhalf * mms / 2;
            float hw = Math.max(3f, (W / 2) / cscale / bhalf * mms / 2), hh = Math.max(3f, (H / 2) / cscale / bhalf * mms / 2);
            sr.setColor(1f, 1f, 1f, 0.5f);
            sr.rect(Math.max(mmx, mx - hw), Math.max(mmy, my - hh),
                    Math.min(mmx + mms, mx + hw) - Math.max(mmx, mx - hw), Math.min(mmy + mms, my + hh) - Math.max(mmy, my - hh));
        }
    }

    // ------------------------------------------------------------------ input
    /** En modo visitante no existen las herramientas de creación y edición. */
    static boolean bloqueadoVisitante(String id) {
        switch (id) {
            case "nuevo": case "gal_nueva": case "cm_abrir": case "cm_tipo": case "cm_crear": case "capturar": case "editar":
            case "lupa": case "col_ok": case "col_cancel": case "tipo": case "binaria": case "seed": case "ok":
                return true;
            default: return false;
        }
    }

    void onHit(String id, float x, float y, boolean down) {
        if (id.startsWith("dbg:")) { dep.onHit(id, x, y, down); return; }
        if (id.equals("intro_saltar")) { if (down && intro != null) intro.saltar(); return; }
        if (visitante && bloqueadoVisitante(id)) return;
        if (id.startsWith("pl:")) { pl.onHit(id, x, y, down); return; }
        if (id.startsWith("lab:")) { lab.onHit(id, x, y, down); return; }
        float[] g = sg.get(id);
        if (g != null) {
            float v = cl((x - g[0]) / g[1]);
            switch (id) {
                case "masa": {
                    dMasa = v;
                    if (dTipo == 0) dTemp = cl((float) (Math.log(Sys.tempMS(dMass()) / 1500f) / Math.log(40.0)));
                    regen();
                    break;
                }
                case "temp": dTemp = v; regen(); break;
                case "spin": dSpin = v; break;
                case "cm_masa": cMasa = v; break;
                case "cm_dist": cDist = v; break;
                case "cm_incl": cIncl = v; break;
                case "ratio": dQ = v; regen(); break;
                case "sep": dSepV = v; regen(); break;
                case "rock": dRock = v; regen(); break;
                case "gasd": dGasD = v; regen(); break;
                case "spread": dSpread = v; regen(); dist = Math.max(6f, Math.min(160f, dROut() * 1.15f)); break;
                case "cv_alt": {
                    if (capSup) capas.alt = 0.02f * (float) Math.pow(600.0, v); else capas.alt = 0.001f * (float) Math.pow(4000.0, v);
                    break;
                }
                case "cv_tilt": capas.tilt = v * 2.1f; break;
                case "orbita": {
                    editR = 0.05f * (float) Math.pow(2000.0, v);
                    if (selId >= 0) sim.moverOrbita(selId, editR);
                    break;
                }
            }
            return;
        }
        if (id.startsWith("gz:")) {
            int a = id.charAt(3) - '0';
            if (down) { gzLx = x; gzLy = y; return; }
            float ax = gtx[a] - gcx, ay = gty[a] - gcy, len2 = ax * ax + ay * ay;
            if (len2 > 16f) {
                float t = ((x - gzLx) * ax + (y - gzLy) * ay) / len2 * gL;
                if (a == 0) gx += t; else if (a == 1) gz += t; else gy += t;
            }
            gzLx = x; gzLy = y;
            limitarFantasma();
            return;
        }
        if (id.equals("col_plano")) {
            gx = ccx + (x - (colPx + colPs / 2)) / (colPs / 2) * colHalf;
            gy = ccy + (y - (colPy + colPs / 2)) / (colPs / 2) * colHalf;
            limitarFantasma();
            return;
        }
        if (id.equals("col_alt")) { gz = (cl((y - colPy) / colPs) - 0.5f) * 200f; return; }
        if (id.equals("barra")) { setBarra(cl((y - barMid) / barHalf)); return; }
        if (!down) return;
        if (id.startsWith("sys:")) { entrarSistema(Integer.parseInt(id.substring(4))); return; }
        if (id.startsWith("vida:")) {
            String[] q = id.split(":");
            if (q.length >= 3) visitarVida(Integer.parseInt(q[1]), Integer.parseInt(q[2]));
            return;
        }
        switch (id) {
            case "vida": vidaPanel = !vidaPanel; break;
            case "vida_panel": break;
            case "joy": break;
            case "explorar": if (esc != null) esc.explorar(!esc.explorando()); break;
            case "avatar": if (esc != null) esc.cambiarAvatar(); break;
            case "vis_cosmos": salirACosmos(); break;
            case "tpause": setBarra(barra != 0f ? 0f : 0.2f); break;
            case "tipo": {
                dTipo = (byte) ((dTipo + 1) % 4);
                dMasa = dTipo == 0 ? 0.4789f : dTipo == 1 ? 0.6f : dTipo == 2 ? 0.35f : 0.3f;
                dTemp = dTipo == 0 ? 0.3653f : 0.35f;
                regen();
                break;
            }
            case "col_ok": if (colGal) colocarGalaxia(); else colocarSistema(); break;
            case "col_cancel": cancelarColocar(); break;
            case "gal_nueva": {
                galNombre = Nombres.galaxia(snap != null ? snap.ng : 0, rnd);
                colGal = true; colocando = true; busqueda = false;
                gx = ccx; gy = ccy; gz = 0f; cdist = Math.max(cdist, 1600f);
                break;
            }
            case "cm_abrir": construir = !construir; busqueda = false; capturando = false; break;
            case "cm_tipo": cGas = !cGas; break;
            case "cm_crear": {
                if (snap == null) break;
                int k = selId >= 0 ? snap.indiceDe(selId) : -1;
                boolean luna = k >= 0 && !snap.star[k];
                float dist = luna ? 0.03f + 0.47f * cDist : 0.02f * (float) Math.pow(7500.0, cDist);
                sim.crearCuerpo(cMasaT(), cGas ? 0.85f : 0f, dist, cIncl - 0.5f, "", luna ? selId : -1);
                avisoSis = luna ? "Luna creada" : "Planeta creado"; avisoT = 2.5f;
                break;
            }
            case "lupa": busqueda = !busqueda; break;
            case "nuevo": pedirNombre(); break;
            case "mini": {
                ccx = bcx + (x - (mmx + mms / 2)) / (mms / 2) * bhalf;
                ccy = bcy + (y - (mmy + mms / 2)) / (mms / 2) * bhalf;
                if (vista == Vista.SISTEMA) salirACosmos();
                break;
            }
            case "acercar":
                if (selId >= 0 && snap != null) {
                    int k = snap.indiceDe(selId);
                    if (k >= 0 && libre) {
                        tmp.set(fpos.x - snap.x[k], fpos.y - snap.y[k], fpos.z - snap.z[k]);
                        float l = Math.max(tmp.len(), 1e-12f);
                        float want = 6f * radioReal(snap, k);
                        fpos.set(snap.x[k] + tmp.x / l * want, snap.y[k] + tmp.y / l * want, snap.z[k] + tmp.z / l * want);
                        fyaw = (float) Math.atan2(-tmp.x, -tmp.z); fpitch = clamp((float) Math.asin(-tmp.y / l), -1.5f, 1.5f);
                    } else if (k >= 0) distObj = dist <= 20f * radioReal(snap, k) ? 14f : Math.max(1e-5f, 6f * radioReal(snap, k));
                }
                break;
            case "capturar":
                capturando = !capturando;
                break;
            case "nave": alternarNave(); break;
            case "nave_cosmos": salirACosmos(); break;
            case "nave_mas": navVel(0); break;
            case "nave_menos": navVel(1); break;
            case "nave_stop": navVel(2); break;
            case "nave_max": navVel(3); break;
            case "nave_asist": nAsist = !nAsist; break;
            case "nave_entrar": if (snap != null && navObj >= 0 && navObj < snap.ns) { int sid = snap.sId[navObj]; nVel = 0f; nReal = 0f; sVel = 0f; sReal = 0f; entrarSistema(sid); } break;
            case "nave_ir":
                if (snap != null && libre && navCuerpo >= 0 && navCuerpo < snap.n) {
                    int k = navCuerpo;
                    selId = snap.id[k];
                    tmp.set(fpos.x - snap.x[k], fpos.y - snap.y[k], fpos.z - snap.z[k]);
                    float l = Math.max(tmp.len(), 1e-12f);
                    float want = 6f * radioReal(snap, k);
                    fpos.set(snap.x[k] + tmp.x / l * want, snap.y[k] + tmp.y / l * want, snap.z[k] + tmp.z / l * want);
                    fyaw = (float) Math.atan2(-tmp.x, -tmp.z); fpitch = clamp((float) Math.asin(-tmp.y / l), -1.5f, 1.5f);
                }
                break;
            case "libre": alternarLibre(); break;
            case "lib_t": turbo = !turbo; break;
            case "cv_aer": capSup = false; capas.superficie = false; capas.alt = Math.max(0.01f, Math.min(capas.alt, 4f)); break;
            case "cv_sup": capSup = true; capas.superficie = true; capas.alt = Math.max(0.02f, Math.min(capas.alt * 8f, 12f)); break;
            case "cv_volver": vista = Vista.SISTEMA; capId = -1; break;
            case "cv_datos": {
                planetaId = capId; vista = Vista.PLANETA; flashes.clear(); pv = null; resSubido = null;
                sub = SubVista.PLANETARIA; esc.reset(); pl.idPlaneta = -1;
                sim.mirar(planetaId);
                break;
            }
            case "entrar":
                if (selId >= 0 && snap != null && snap.indiceDe(selId) >= 0 && tieneCapas(snap, snap.indiceDe(selId))) {
                    abrirCapas(snap.indiceDe(selId));
                } else if (selId >= 0) {
                    planetaId = selId; vista = Vista.PLANETA; flashes.clear(); pv = null; resSubido = null;
                    sub = SubVista.PLANETARIA; esc.reset(); pl.idPlaneta = -1;
                    sim.mirar(planetaId);
                }
                break;
            case "editar":
                editar = !editar;
                if (editar) { barAntes = barra > 0 ? barra : barAntes; setBarra(0f); iniciarEditR(); }
                else if (barra == 0f && barAntes > 0f) setBarra(barAntes);
                break;
            case "ver": modoVer = modoVer == ModoVer.NORMAL ? ModoVer.HABITABLE : ModoVer.NORMAL; break;
            case "binaria": dBinaria = !dBinaria; regen(); break;
            case "seed": dSeed = rnd.nextLong(); regen(); break;
            case "ok": aceptarEditor(); break;
            case "cancel": vista = vistaPrev; if (barAntes > 0f) setBarra(barAntes); break;
            case "volver": salirPlaneta(); break;
            case "sig": avanzarSub(); break;
            case "mapa": cambiarSub(SubVista.PLANETARIA); break;
            case "otro": esc.nuevoSitio(); break;
        }
    }

    void iniciarEditR() {
        if (snap == null || selId < 0) return;
        int k = snap.indiceDe(selId);
        if (k >= 0) editR = Math.max(0.05f, (float) Math.hypot(snap.x[k] - snap.cmx, snap.z[k] - snap.cmz));
    }

    static String fmtU(float v) {
        if (v < 10f) return String.format(Locale.US, "%.2f", v);
        if (v < 1000f) return String.format(Locale.US, "%.0f", v);
        if (v < 1.0e6f) return String.format(Locale.US, "%.1f mil", v / 1000f);
        return String.format(Locale.US, "%.2f M", v / 1.0e6f);
    }

    void uiNave() {
        Snap s = snap;
        if (s == null) return;
        uiTiempo();
        topBar(vista == Vista.COSMOS ? "Nave  ·  cosmos" : "Nave  ·  sistema");
        float by = barY(), bh = barH();
        btn("nave", "Salir de la nave", W - 8 * U - 124 * U, by, 124 * U, bh, true);
        if (vista == Vista.SISTEMA) {
            btn("nave_cosmos", "< Cosmos", 8 * U, by, 84 * U, bh);
            if (selId >= 0 && s.indiceDe(selId) >= 0) btn("entrar", "Ver de cerca", W / 2 - 80 * U, 102 * U, 160 * U, 38 * U);
        }
    }

    void navVel(int op) {
        if (vista == Vista.SISTEMA) {
            if (op == 0) sVel = Math.min(S_VMAX, Math.max(sVel * 4f, libreNear * 0.5f));
            else if (op == 1) { sVel = sVel / 4f; if (sVel < 1e-7f) sVel = 0f; }
            else if (op == 2) sVel = 0f;
            else sVel = S_VMAX;
        } else {
            if (op == 0) nVel = Math.min(NAV_VMAX, Math.max(0.05f, nVel) * 4f);
            else if (op == 1) nVel = nVel / 4f < 0.05f ? 0f : nVel / 4f;
            else if (op == 2) nVel = 0f;
            else nVel = NAV_VMAX;
        }
    }

    void alternarNave() {
        if (!nave) {
            nave = true;
            nx = cam.position.x; ny = cam.position.z; nz = cam.position.y;
            tmp.set(ccx, ccz, ccy).sub(cam.position);
            float l = tmp.len();
            if (l > 1e-6f) { tmp.scl(1f / l); nYaw = (float) Math.atan2(tmp.x, tmp.z); nPitch = clamp((float) Math.asin(clamp(tmp.y, -1f, 1f)), -1.5f, 1.5f); }
            nVel = 0f; nReal = 0f; navT = 1f; navDG = Float.MAX_VALUE; navDS = Float.MAX_VALUE; navIdx = -1; shInit = false;
            camAnim = false; viajeFondo = false;
            ccx = (float) nx; ccy = (float) ny; ccz = (float) nz;
        } else {
            if (vista == Vista.SISTEMA && libre) alternarLibre();
            nave = false;
            ccx = (float) nx; ccy = (float) ny; ccz = (float) nz;
            cdist = Math.max(40f, Math.min(CD_MAX, Float.isFinite(navDG) && navDG < 1e9f ? navDG : 200f));
        }
    }

    static float envPi(float a) { while (a > 3.1415927f) a -= 6.2831855f; while (a < -3.1415927f) a += 6.2831855f; return a; }

    /** Inercia de la nave: la proa persigue el rumbo pedido con retraso, y la nave se inclina hacia donde vira. */
    void navInercia(float yawObj, float pitchObj, float dt) {
        if (!shInit) { shYaw = yawObj; shPitch = pitchObj; shYV = 0f; shPV = 0f; shBank = 0f; shInit = true; return; }
        float dy = yawObj - shYaw;
        while (dy > 3.1415927f) dy -= 6.2831855f;
        while (dy < -3.1415927f) dy += 6.2831855f;
        float dp = envPi(pitchObj - shPitch);
        float k = 1f - (float) Math.exp(-5f * dt);
        float sy = dy * k, sp2 = dp * k;
        shYaw += sy; shPitch = envPi(shPitch + sp2);
        float vy = dt > 1e-5f ? sy / dt : 0f, vp = dt > 1e-5f ? sp2 / dt : 0f;
        float kv = 1f - (float) Math.exp(-10f * dt);
        shYV += (vy - shYV) * kv; shPV += (vp - shPV) * kv;
        shBank += (clamp(shYV * 0.30f, -0.45f, 0.45f) - shBank) * (1f - (float) Math.exp(-6f * dt));
    }

    void navActualizar(Snap s, float dt) {
        camAnim = false; viajeFondo = false;
        navInercia(nYaw, nPitch, dt);
        float cp = (float) Math.cos(shPitch);
        float dx = cp * (float) Math.sin(shYaw), dy = (float) Math.sin(shPitch), dz = cp * (float) Math.cos(shYaw);
        float bd = Float.MAX_VALUE; int bi = -1;
        for (int i = 0; i < s.ns; i++) {
            float ex = (float) (s.sUx[i] - nx), ey = (float) (s.sUz[i] - nz), ez = (float) (s.sUy[i] - ny);
            float d = ex * ex + ey * ey + ez * ez;
            if (d < bd) { bd = d; bi = i; }
        }
        navDS = bi >= 0 ? (float) Math.sqrt(bd) : Float.MAX_VALUE;
        navIdx = bi;
        navDSsis = navDS;
        navT += dt;
        if (navT > 0.2f && cosmosR != null) {
            navT = 0f;
            navLista.clear();
            cosmosR.cercanas((float) nx, (float) ny, (float) nz, 3f, s.t, navLista);
            navDG = Float.MAX_VALUE; navRG = 0f;
            for (Galaxia g : navLista) {
                float ex = (float) (g.cx - nx), ey = (float) (g.cy - ny), ez = (float) (g.cz - nz);
                float d = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
                if (d < navDG) { navDG = d; navRG = g.radio; }
            }
            navCampoD = Float.MAX_VALUE; navCampoOk = false;
            Galaxia gi = galDentro;
            if (gi != null) {                                       // dentro de una galaxia: las estrellas del campo también cuentan (no solo los sistemas ya abiertos)
                procReinicia(gi);
                CampoEstelar ce = campoDe(gi);
                float d2 = ce.masCercana((float) (nx - gi.cx), (float) (ny - gi.cy), (float) (nz - gi.cz), navOut, navSd, procHecha);
                if (d2 >= 0f) {
                    navCampoD = (float) Math.sqrt(d2); navCampoSd = navSd[0]; navCampoOk = true;
                    if (navCampoD < 1.5f && entrarCool <= 0f) {          // al llegar a una estrella se convierte en sistema real: ya se puede entrar con el botón
                        sim.abrirEstrella(gi.id, navSd[0], navOut[0], navOut[1], navOut[2]);
                        procHecha.add(navSd[0]); navT = 0.15f;
                    }
                }
            }
        }
        if (galDentro == null) { navCampoD = Float.MAX_VALUE; navCampoOk = false; }
        if (navCampoOk && navCampoD < navDS) navDS = navCampoD;
        float cap = nVel;
        if (nAsist) {
            if (navDS < 1e9f) cap = Math.min(cap, Math.max(0.02f, navDS * 1.5f));
            else if (navDG < 1e9f && galDentro == null) cap = Math.min(cap, Math.max(40f, Math.max(0f, navDG - navRG) * 0.8f));
        }
        float escJ = navCampoOk ? Math.max(0.08f, Math.min(1f, navCampoD / 20f)) : 1f;
        escalaJug += (escJ - escalaJug) * (1f - (float) Math.exp(-4f * dt));
        cap *= escalaJug;
        nReal += (cap - nReal) * (1f - (float) Math.exp(-3f * dt));
        nx += dx * (double) nReal * dt; nz += dy * (double) nReal * dt; ny += dz * (double) nReal * dt;
        double lim = Cosmos.RADIO_UNIVERSO * 0.98, rEsf = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (rEsf > lim) { double kEsf = lim / rEsf; nx *= kEsf; ny *= kEsf; nz *= kEsf; }
        ccx = (float) nx; ccy = (float) ny; ccz = (float) nz;
        cdist = navDG < 1e9f ? Math.max(0.5f, Math.min(CD_MAX, navDG * 0.5f)) : CD_MAX * 0.5f;
    }

    void corchetes(float x, float y, float r) {
        shape(false, ShapeType.Line);
        sr.setColor(0.4f, 1f, 0.6f, 0.95f);
        float q = r * 0.45f;
        sr.line(x - r, y + r, x - r + q, y + r); sr.line(x - r, y + r, x - r, y + r - q);
        sr.line(x + r, y + r, x + r - q, y + r); sr.line(x + r, y + r, x + r, y + r - q);
        sr.line(x - r, y - r, x - r + q, y - r); sr.line(x - r, y - r, x - r, y - r + q);
        sr.line(x + r, y - r, x + r - q, y - r); sr.line(x + r, y - r, x + r, y - r + q);
        shape(false, ShapeType.Filled);
    }

    /** Colores del radar de la cabina: estrellas por su temperatura, agujeros negros en violeta, planetas por su clase. */
    void radarColores(Snap s, boolean sistema) {
        for (int k = 0; k < cab.rdN; k++) {
            int i = cab.rdTag[k];
            float[] c;
            if (!sistema) c = s.sTipo[i] == 3 ? new float[]{0.75f, 0.45f, 1f} : bb(s.sTemp[i]);
            else if (s.star[i]) c = s.tipoEst[i] == 3 ? new float[]{0.75f, 0.45f, 1f} : bb(s.sTempK[i] > 0 ? s.sTempK[i] : 5772f);
            else c = colorPlaneta(s, i);
            cab.rdC[k * 3] = c[0]; cab.rdC[k * 3 + 1] = c[1]; cab.rdC[k * 3 + 2] = c[2];
        }
    }

    void textoCabina(String arriba, String abajo) {
        txt(arriba, cab.cenX, cab.cenY + 11 * U, Align.center, 0.62f, 0.6f, 0.9f, 1f, 1f);
        txt(abajo, cab.cenX, cab.cenY - 3 * U, Align.center, 0.55f, 0.8f, 0.9f, 1f, 0.95f);
        if (cab.rdN > 0) txt("Radar  " + (sysRadar ? fmtDist(cab.rdD[cab.rdN - 1] * 1.1f) : fmtU(cab.rdD[cab.rdN - 1] * 1.1f)), cab.radX, cab.radY - H * 0.115f, Align.center, 0.5f, 0.5f, 0.9f, 1f, 0.85f);
    }
    boolean sysRadar;

    void botonesNave(float yEntrar, String idEntrar, String txtEntrar, boolean hay) {
        float bx = W - 88 * U, bw = 80 * U, bh = 34 * U, gp = 6 * U, y0 = H * 0.5f + 40 * U;
        btn("nave_mas", "Vel +", bx, y0, bw, bh);
        btn("nave_menos", "Vel -", bx, y0 - (bh + gp), bw, bh);
        btn("nave_stop", "Parar", bx, y0 - 2 * (bh + gp), bw, bh);
        btn("nave_max", "Máx", bx, y0 - 3 * (bh + gp), bw, bh);
        btn("nave_asist", nAsist ? "Asist: sí" : "Asist: no", bx, y0 - 4 * (bh + gp), bw, bh, nAsist);
        if (hay) btn(idEntrar, txtEntrar, W / 2 - 80 * U, yEntrar, 160 * U, 38 * U, true);
    }

    void cabina(Snap s) {
        float cx = W / 2f, cy = H / 2f;
        float f = clamp((float) Math.log10(1f + nReal) / 5f, 0f, 1f);
        float fo = clamp((float) Math.log10(1f + nVel) / 5f, 0f, 1f);
        cab.radarInicio(cam);
        for (int i = 0; i < s.ns; i++) cab.radarOfrecer((float) (s.sUx[i] - nx), (float) (s.sUz[i] - nz), (float) (s.sUy[i] - ny), i, 1f);
        radarColores(s, false);
        sysRadar = false;
        cab.dibujar(this, f, fo, nAsist, shYV, shPV, reloj);                 // cabina 3D con profundidad propia
        navObj = -1;
        float bdt = 34 * U;
        for (int i = 0; i < s.ns && i < sv.length; i++) {
            if (!sv[i]) continue;
            float d = (float) Math.hypot(sx[i] - cx, sy[i] - cy);
            if (d < bdt) { bdt = d; navObj = i; }
        }
        if (navObj >= 0) {
            corchetes(sx[navObj], sy[navObj], 16 * U);
            txt(s.sNombre[navObj] + "  ·  " + fmtU(sd[navObj]) + " u", sx[navObj], sy[navObj] - 26 * U, Align.center, 0.75f, 0.6f, 1f, 0.75f, 1f);
        }
        String cerca = navDS < 1e9f ? "Estrella más cercana: " + fmtU(navDS) + " u" + (navIdx >= 0 && navDSsis <= navDS ? "  ·  " + s.sNombre[navIdx] : "")
                : navDG < 1e9f ? "Galaxia más cercana: " + fmtU(navDG) + " u" : "Espacio intergaláctico";
        textoCabina("Velocidad: " + fmtU(nReal) + " u/s   (objetivo " + fmtU(nVel) + ")", cerca);
        botonesNave(H * 0.27f, "nave_entrar", "Entrar al sistema", navObj >= 0);
    }

    void cabinaSistema(Snap s) {
        float cx = W / 2f, cy = H / 2f;
        float f = clamp((float) Math.log10(1f + sReal * 100f) / 4f, 0f, 1f);
        float fo = clamp((float) Math.log10(1f + sVel * 100f) / 4f, 0f, 1f);
        cab.radarInicio(cam);
        for (int i = 0; i < s.n; i++) cab.radarOfrecer(s.x[i] - fpos.x, s.y[i] - fpos.y, s.z[i] - fpos.z, i, 1f);
        radarColores(s, true);
        sysRadar = true;
        cab.dibujar(this, f, fo, nAsist, shYV, shPV, reloj);
        navCuerpo = -1;
        float bdt = 34 * U;
        for (int i = 0; i < s.n && i < sv.length; i++) {
            if (!sv[i]) continue;
            float d = (float) Math.hypot(sx[i] - cx, sy[i] - cy);
            if (d < bdt) { bdt = d; navCuerpo = i; }
        }
        String nm = "";
        if (navCuerpo >= 0) {
            int k = navCuerpo;
            corchetes(sx[k], sy[k], 16 * U);
            nm = s.name[k] == null || s.name[k].isEmpty() ? "Cuerpo" : s.name[k];
            txt(nm + "  ·  " + fmtDist(sd[k]), sx[k], sy[k] - 26 * U, Align.center, 0.75f, 0.6f, 1f, 0.75f, 1f);
        }
        textoCabina("Velocidad: " + fmtDist(sReal) + "/s   (objetivo " + fmtDist(sVel) + "/s)", "Altitud: " + fmtDist(libreNear));
        botonesNave(H * 0.27f, "nave_ir", "Acercar a " + nm, navCuerpo >= 0);
    }

    void zoom(float f) {
        if (vista == Vista.COSMOS && nave) { nVel = clamp(Math.max(nVel, 0.05f) / f, 0.05f, NAV_VMAX); return; }
        if (vista == Vista.COSMOS) cdist = Math.max(0.4f, Math.min(CD_MAX, cdist * f));
        else if (vista == Vista.CAPAS) {
            if (capSup) capas.alt = clamp(capas.alt * f, 0.02f, 12f); else capas.alt = clamp(capas.alt * f, 0.001f, 4f);
        }
        else if (vista == Vista.SISTEMA && libre && nave) sVel = clamp(Math.max(sVel, libreNear * 0.5f) / f, 0f, S_VMAX);
        else if (vista == Vista.SISTEMA && libre) {
            float stp = (1f - f) * libreNear * 2f;
            fpos.mulAdd(fdir, stp);
        }
        else if (vista == Vista.SISTEMA) {
            float dmin = 0.8f;
            if (selId >= 0 && snap != null) {
                int k = snap.indiceDe(selId);
                if (k >= 0) dmin = Math.max(1e-5f, 1.6f * radioReal(snap, k));
            }
            distObj = -1f;
            dist = Math.max(dmin, Math.min(400f, dist * f));
        }
        else if (vista == Vista.EDITOR) dist = Math.max(2f, Math.min(200f, dist * f));
        else if (vista == Vista.PLANETA) { if (sub == SubVista.PLANETARIA) pl.zoom(f); else if (esc != null) esc.zoom(f); }
    }

    void mover(float dx, float dy) {
        if (scrollZona(dy)) return;
        if (vista == Vista.COSMOS && nave) { nYaw += dx * 0.004f * (Math.cos(nPitch) < 0.0 ? -1f : 1f); nPitch = envPi(nPitch - dy * 0.004f); }
        else if (vista == Vista.COSMOS) { cyaw -= dx * 0.006f * (Math.cos(cpitch) < 0.0 ? -1f : 1f); cpitch = envPi(cpitch + dy * 0.006f); }
        else if (vista == Vista.CAPAS) {
            if (capSup) { capas.yaw += dx * 0.005f; capas.pitch = clamp(capas.pitch - dy * 0.005f, -1.2f, 1.55f); }
            else {
                float sp = (0.12f + capas.alt) * 0.004f;
                capas.lon -= dx * sp / Math.max(0.15f, (float) Math.cos(capas.lat));
                capas.lat = clamp(capas.lat - dy * sp, -1.45f, 1.45f);
            }
        }
        else if (vista == Vista.SISTEMA && libre) {
            fyaw += dx * 0.005f * (Math.cos(fpitch) < 0.0 ? -1f : 1f); fpitch = envPi(fpitch - dy * 0.005f);
        }
        else if (vista == Vista.SISTEMA || vista == Vista.EDITOR) {
            yaw -= dx * 0.006f * (Math.cos(pitch) < 0.0 ? -1f : 1f);
            pitch = envPi(pitch + dy * 0.006f);
        } else if (vista == Vista.PLANETA) {
            if (sub == SubVista.PLANETARIA) pl.mover(dx, dy);
            else if (sub == SubVista.ESPECIES) scrollEspecies(px[0], py[0], dy);
            else if (sub == SubVista.ASENTAMIENTOS) scrollEsp[0] = Math.max(0f, scrollEsp[0] + dy);
            else esc.arrastrar(dx, dy);
        } else if (vista == Vista.BESTIARIO || vista == Vista.GENETICA) {
            lab.mover(px[0], py[0], dy);
        }
    }

    /** Tocar una galaxia: la cámara viaja a ella y la simulación la carga entera (desde su archivo si ya existe). */
    boolean tocarGalaxia(float x, float y) {
        int b = -1; float bd = Float.MAX_VALUE;
        for (int i = 0; i < pickN; i++) {
            float d = (float) Math.hypot(pickX[i] - x, pickY[i] - y);
            float lim = Math.max(26 * U, Math.min(pickR[i], 0.5f * H) * 0.9f);
            if (d <= lim && d < bd) { bd = d; b = i; }
        }
        if (b < 0) return false;
        camTx = pickUx[b]; camTy = pickUy[b]; camTz = pickUz[b];
        camTd = Math.max(pickRad[b] * 2.6f, 1200f);
        camAnim = true;
        sim.cargarGalaxia(pickId[b]);
        return true;
    }

    /** Tocar una estrella dibujada dentro de una galaxia: la cámara viaja a ella. Si es una estrella real (nivel 0) se convierte en sistema y se entra; si es un punto que representa a muchas, solo se acerca. */
    boolean tocarEstrellaCampo(float x, float y) {
        Galaxia g = galDentro;
        if (g == null) return false;
        int b = -1; float bd = 30 * U;
        for (int i = 0; i < epN; i++) {
            float d = (float) Math.hypot(epX[i] - x, epY[i] - y);
            if (epL[i] == 0) d -= 8 * U;
            if (d < bd) { bd = d; b = i; }
        }
        if (b < 0) return false;
        camTx = g.cx + epLx[b]; camTy = g.cy + epLy[b]; camTz = g.cz + epLz[b];
        camAnim = true; viajeFondo = false;
        if (epL[b] == 0) {
            camTd = 0.6f;
            estGal = g.id; estSd = epId[b]; estLx = epLx[b]; estLy = epLy[b]; estLz = epLz[b]; estFase = 1; estT = 0f;
        } else {
            camTd = Math.max(0.6f, cdist * 0.25f);
            estFase = 0;
        }
        return true;
    }

    /** Viaje a una estrella real tocada: al llegar se pide a Sim que la convierta en sistema y, cuando aparece, se entra en él. */
    void estViaje(Snap s, float dt) {
        Galaxia g = galDentro;
        if (g == null || g.id != estGal || vista != Vista.COSMOS || nave) { estFase = 0; return; }
        estT += dt;
        if (estFase == 1) {
            if (!camAnim || estT > 6f) {
                sim.abrirEstrella(g.id, estSd, estLx, estLy, estLz);
                estFase = 2; estT = 0f;
            }
            return;
        }
        float tx = g.cx + estLx, ty = g.cy + estLy, tz = g.cz + estLz;
        int best = -1; float bd = 2.25f;
        for (int i = 0; i < s.ns; i++) {
            float dx = s.sUx[i] - tx, dy = s.sUy[i] - ty, dz = s.sUz[i] - tz;
            float d = dx * dx + dy * dy + dz * dz;
            if (d < bd) { bd = d; best = i; }
        }
        if (best >= 0) { estFase = 0; entrarSistema(s.sId[best]); return; }
        if (estT > 4f) estFase = 0;
    }

    void tocarFondo(float x, float y) {
        if (galDentro != null) return;     // dentro de una galaxia el fondo es decoración: tocar fuera no viaja a otra galaxia
        float[] nb = nubeR;
        if (nb == null) return;
        float[] m = cam.combined.val;
        int bq = -1; float bd = 26 * U;
        for (int q = 0; q < nb.length; q += 4) {
            float wx = nb[q], wy = nb[q + 2], wz = nb[q + 1];
            float cw = m[3] * wx + m[7] * wy + m[11] * wz + m[15];
            if (cw <= 0.01f) continue;
            float sx0 = ((m[0] * wx + m[4] * wy + m[8] * wz + m[12]) / cw * 0.5f + 0.5f) * W, sy0 = ((m[1] * wx + m[5] * wy + m[9] * wz + m[13]) / cw * 0.5f + 0.5f) * H;
            float d = (float) Math.hypot(sx0 - x, sy0 - y);
            if (d < bd) { bd = d; bq = q; }
        }
        if (bq < 0) return;
        camTx = nb[bq]; camTy = nb[bq + 1]; camTz = nb[bq + 2];
        camTd = 3000f;
        camAnim = true; viajeFondo = true;
    }

    void tap(float x, float y) {
        if (snap == null) return;
        if (vista == Vista.COSMOS) {
            if (colocando) { fantasmaEn(x, y); return; }
            if (nave) return;
            int best = -1; float bd = 28 * U;
            for (int i = 0; i < snap.ns && i < sx.length; i++) {
                if (!sv[i]) continue;
                float d = (float) Math.hypot(sx[i] - x, sy[i] - y);
                if (d < bd) { bd = d; best = i; }
            }
            if (best >= 0) entrarSistema(snap.sId[best]);
            else if (galDentro != null) tocarEstrellaCampo(x, y);
            else if (!tocarGalaxia(x, y)) tocarFondo(x, y);
            busqueda = false; vidaPanel = false;
        } else if (vista == Vista.SISTEMA && snap.activoId == sysTarget) {
            int best = -1; float bd = capturando ? 30 * U : 24 * U;
            for (int i = 0; i < snap.n && i < sx.length; i++) {
                if (!sv[i]) continue;
                if (capturando && (snap.id[i] == selId || snap.star[i])) continue;
                float d = (float) Math.hypot(sx[i] - x, sy[i] - y);
                if (snap.name[i].isEmpty() && !snap.star[i] && !capturando) d += 8 * U;     // el escombro pesa menos que un planeta cercano
                if (d < bd) { bd = d; best = i; }
            }
            if (capturando) {
                capturando = false;
                if (best >= 0 && selId >= 0) {
                    sim.capturar(selId, snap.id[best]);
                    avisoSis = "Captura ordenada: solo funciona con cuerpos menores que el planeta";
                } else avisoSis = "No hay ningún cuerpo ahí";
                avisoT = 3f;
                return;
            }
            selId = best >= 0 ? snap.id[best] : -1;
            busqueda = false; vidaPanel = false;
            if (editar) iniciarEditR();
        } else if (vista == Vista.PLANETA && sub == SubVista.PLANETARIA) {
            pl.tap(x, y);
        } else if (vista == Vista.BESTIARIO || vista == Vista.GENETICA) {
            lab.tap(x, y);
        }
    }

    final float[] px = new float[2], py = new float[2], ox = new float[2], oy = new float[2], pt = new float[2];
    final boolean[] pd = new boolean[2], pm = new boolean[2];
    final String[] cap = new String[2];
    float pinchD;

    final InputAdapter input = new InputAdapter() {
        @Override public boolean touchDown(int sx, int sy, int p, int btn) {
            if (p > 1) return true;
            float x = sx, y = H - sy;
            camAnim = false; estFase = 0;
            px[p] = ox[p] = x; py[p] = oy[p] = y; pt[p] = reloj; pd[p] = true; pm[p] = false; cap[p] = null; pend[p] = null; pinchM = false;
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (x >= h.x && x <= h.x + h.w && y >= h.y && y <= h.y + h.h) {
                    if (h.sc) { pend[p] = h.id; return true; }   // dentro de un scroll: se decide al soltar
                    cap[p] = h.id; onHit(h.id, x, y, true); return true;
                }
            }
            pinchD = (pd[0] && pd[1]) ? (float) Math.hypot(px[0] - px[1], py[0] - py[1]) : 0f;
            return true;
        }

        @Override public boolean touchDragged(int sx, int sy, int p) {
            if (p > 1) return true;
            float x = sx, y = H - sy, dx = x - px[p], dy = y - py[p];
            camAnim = false;
            px[p] = x; py[p] = y;
            if (Math.hypot(x - ox[p], y - oy[p]) > 12 * U) pm[p] = true;
            if (cap[p] != null) { onHit(cap[p], x, y, false); return true; }
            if (pd[0] && pd[1] && cap[0] == null && cap[1] == null) {
                float d = (float) Math.hypot(px[0] - px[1], py[0] - py[1]);
                if (pinchD > 0 && d > 1f) zoom(pinchD / d);
                pinchD = d; pm[0] = pm[1] = true;
                float mx = (px[0] + px[1]) / 2f, my = (py[0] + py[1]) / 2f;
                if (pinchM && vista == Vista.COSMOS) panCosmos(mx - pmx, my - pmy);
                pmx = mx; pmy = my; pinchM = true;
                return true;
            }
            mover(dx, dy);
            return true;
        }

        @Override public boolean touchUp(int sx, int sy, int p, int btn) {
            if (p > 1) return true;
            if (pend[p] != null) {
                if (!pm[p] && !pend[p].startsWith("zona:")) onHit(pend[p], sx, H - sy, true);
                pend[p] = null;
            } else if (cap[p] == null && !pm[p] && reloj - pt[p] < 0.4f) tap(sx, H - sy);
            pd[p] = false; cap[p] = null; pinchD = 0f; pinchM = false;
            return true;
        }

        @Override public boolean keyDown(int k) {
            if (k != Input.Keys.BACK) return false;
            if (intro != null) { intro.saltar(); return true; }
            if (dep != null && dep.abierto) { dep.cerrar(); return true; }
            if (vista == Vista.COSMOS && colocando) { cancelarColocar(); return true; }
            switch (vista) {
                case EDITOR: vista = vistaPrev; if (barAntes > 0f) setBarra(barAntes); break;
                case PLANETA:
                    if (sub != SubVista.PLANETARIA) cambiarSub(SubVista.PLANETARIA);
                    else if (!pl.cerrarMenus()) salirPlaneta();
                    break;
                case BESTIARIO: case GENETICA: lab.atras(); break;
                case CAPAS: vista = Vista.SISTEMA; capId = -1; break;
                case SISTEMA:
                    if (editar) { editar = false; if (barra == 0f && barAntes > 0f) setBarra(barAntes); }
                    else if (libre && !nave) alternarLibre();
                    else salirACosmos();
                    break;
                default: sim.guardarSync(); Gdx.app.exit();
            }
            return true;
        }
    };
}
