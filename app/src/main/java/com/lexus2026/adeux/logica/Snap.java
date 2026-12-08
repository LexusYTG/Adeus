package com.lexus2026.adeux.logica;

/**
 * Foto inmutable del universo que el hilo de simulación publica para el render.
 * El render solo lee esto; nunca toca Universo/Body/Sys.
 */
public final class Snap {
    public double t;
    public float rate, rateReal;      // años/s pedidos y logrados
    public boolean limitado;          // la CPU no alcanza para la velocidad pedida

    // todos los sistemas
    public int ns;
    public int[] sId;
    public String[] sNombre;
    public float[] sUx, sUy, sUz, sTemp;
    public int idLibre;
    public byte[] sVida;              // por sistema: mayor nivel de biosfera viva (0 = sin vida)
    public int[] sVidaId;             // por sistema: id del cuerpo con esa vida (-1 si no hay)
    public String[] sVidaNom;         // por sistema: nombre de ese cuerpo

    // sistema activo (activoId = -1: ninguno)
    public int activoId = -1;
    public int n, nEstrellas;
    public int[] id;
    public boolean[] star;
    public float[] x, y, z, m, gasF, T, hab, water, atm, sTempK;
    public String[] name, clase;
    public byte[] tipoEst;
    public float[] gig;               // solo estrellas: factor de radio de gigante
    public byte[] sTipo;              // por sistema: tipo de su estrella principal
    public int ng;                    // galaxias
    public int[] gId;
    public String[] gNombre;
    public float[] gRadio;
    public float[] gX, gY, gZ;
    public long cosmosSeed;           // semilla del campo de galaxias (el render lo regenera por su cuenta)
    public Galaxia[] gCopia;          // copia de las galaxias colocadas a mano (null en las del cosmos)
    public String[] resumen;          // qué cambió al poner al día el último sistema activado
    public double resumenAnios;
    public Life.ArbolV arbol;         // árbol de linajes del salto evolutivo en curso (o null)
    public float vidaPend, vidaPend0; // Myr de vida del sistema activo aún sin simular / los que había al entrar (para la pantalla de carga)
    public int resumenId, resumenSeq;            // solo estrellas: 0 normal, 1 enana blanca, 2 púlsar, 3 agujero negro
    public byte[] vida;               // 0 = sin vida; 1..6 = nivel de biosfera
    public int[] host;                // id del cuerpo anfitrión si es una luna, o -1
    public float[] lunaA;             // semieje de la órbita lunar (UA)
    public float lum, hzIn, hzOut, frost, cmx, cmy, cmz, spin, mEstelar;

    public int indiceDe(int bodyId) {
        for (int i = 0; i < n; i++) if (id[i] == bodyId) return i;
        return -1;
    }
}
