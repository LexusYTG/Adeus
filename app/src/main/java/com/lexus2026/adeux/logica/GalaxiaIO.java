package com.lexus2026.adeux.logica;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;

/**
 * Guardado en disco POR GALAXIA y CARGA POR NIVELES. Un archivo binario por galaxia (g<id>.gal):
 *
 *   CABECERA (52 B fijos)  magic, versión, id, semilla, t del guardado, t de creación, nº estrellas, nº bloques, offsets
 *   FORMA                  tipo, brazos, radio, vc, núcleo, bulbo, pitch, fase, barra, orient, ecc
 *   ESTRELLAS              por estrella: id de sistema, posición polar (radio, ángulo, altura) al guardar, tipo, masa,
 *                          temperatura y los parámetros para regenerarla de forma determinista
 *   ÍNDICE DE BLOQUES      qué sistemas tienen bloque propio (vida / visitados): id, offset, largo, t de la vida, ¿vida?
 *   BLOQUES                el estado completo de cada uno de esos sistemas (mismo texto que el guardado general)
 *
 * Niveles de carga (cada uno lee solo lo que necesita, nada más):
 *   0 y 1: leerCabecera()  -> forma + estrellas (un par de KB). Con eso se calcula la rotación de TODAS las estrellas.
 *   2:     leerIndice() + leerBlob() -> solo los sistemas con vida o visitados.
 *   3:     (lo hace Universo) vueltas de la estrella y evolución de la vida, solo al acercarse / entrar.
 */
public final class GalaxiaIO {
    static final int MAGIC = 0x474C5831, VERSION = 1, HDR = 52;

    /** Una estrella de la galaxia: posición en polares (relativa al centro) + parámetros de generación. */
    public static final class Estr {
        public int sysId;
        public float rad, ang, z;
        public byte tipo;                       // 0 estrella, 1 enana blanca, 2 púlsar, 3 agujero negro
        public float masa, temp, spin, rOut, q = 0.5f, sep = 1f;
        public long seed;
        public boolean binaria, disco, soloBlob, conBlob;
        public String nombre = "";
    }

    /** Entrada del índice de bloques. */
    public static final class Idx {
        public int sysId, off, len;
        public double tVida;
        public boolean vida;
    }

    /** Lo que se lee primero: cabecera + forma + estrellas. */
    public static final class Cab {
        File f;
        public int galId, seed, nEst, nBlob, offEst, offVida, offBlobs;
        public double t, tCrea;
        byte tipo, brazos;
        float radio, vc, fNuc, fBulbo, pitch, fase, barra, orient, ecc;
        public Estr[] est = new Estr[0];

        public void aplicarForma(Galaxia g) {
            g.tipo = tipo; g.brazos = brazos; g.radio = radio; g.vc = vc; g.fNuc = fNuc; g.fBulbo = fBulbo;
            g.pitch = pitch; g.fase = fase; g.barra = barra; g.orient = orient; g.ecc = ecc;
        }
    }

    public static File archivo(File dir, int galId) { return new File(dir, "g" + galId + ".gal"); }

    // ------------------------------------------------------------------ lectura
    /** Niveles 0 y 1: forma y estrellas. null si no existe, está corrupto o es de otra versión. */
    public static Cab leerCabecera(File f) {
        if (f == null || !f.exists()) return null;
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] h = new byte[HDR];
            r.readFully(h);
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(h));
            if (in.readInt() != MAGIC || in.readInt() != VERSION) return null;
            Cab c = new Cab();
            c.f = f;
            c.galId = in.readInt(); c.seed = in.readInt(); c.t = in.readDouble(); c.tCrea = in.readDouble();
            c.nEst = in.readInt(); c.nBlob = in.readInt();
            c.offEst = in.readInt(); c.offVida = in.readInt(); c.offBlobs = in.readInt();
            byte[] b = new byte[c.offVida - HDR];
            r.readFully(b);
            DataInputStream d = new DataInputStream(new ByteArrayInputStream(b));
            c.tipo = d.readByte(); c.brazos = d.readByte();
            c.radio = d.readFloat(); c.vc = d.readFloat(); c.fNuc = d.readFloat(); c.fBulbo = d.readFloat();
            c.pitch = d.readFloat(); c.fase = d.readFloat(); c.barra = d.readFloat(); c.orient = d.readFloat(); c.ecc = d.readFloat();
            c.est = new Estr[c.nEst];
            for (int i = 0; i < c.nEst; i++) {
                Estr e = new Estr();
                e.sysId = d.readInt(); e.rad = d.readFloat(); e.ang = d.readFloat(); e.z = d.readFloat(); e.tipo = d.readByte();
                e.masa = d.readFloat(); e.temp = d.readFloat(); e.spin = d.readFloat(); e.rOut = d.readFloat();
                e.q = d.readFloat(); e.sep = d.readFloat(); e.seed = d.readLong();
                int fl = d.readByte();
                e.binaria = (fl & 1) != 0; e.disco = (fl & 2) != 0; e.soloBlob = (fl & 4) != 0; e.conBlob = (fl & 8) != 0;
                e.nombre = d.readUTF();
                c.est[i] = e;
            }
            return c;
        } catch (Exception e) {
            System.err.println("GalaxiaIO: cabecera ilegible " + f + ": " + e);
            return null;
        }
    }

    /** Nivel 2: qué sistemas tienen bloque propio (y cuáles tienen vida), sin leer los bloques. */
    public static Idx[] leerIndice(Cab c) {
        try (RandomAccessFile r = new RandomAccessFile(c.f, "r")) {
            r.seek(c.offVida);
            byte[] b = new byte[c.offBlobs - c.offVida];
            r.readFully(b);
            DataInputStream d = new DataInputStream(new ByteArrayInputStream(b));
            Idx[] out = new Idx[c.nBlob];
            for (int i = 0; i < c.nBlob; i++) {
                Idx x = new Idx();
                x.sysId = d.readInt(); x.off = d.readInt(); x.len = d.readInt(); x.tVida = d.readDouble(); x.vida = d.readByte() != 0;
                out[i] = x;
            }
            return out;
        } catch (Exception e) {
            System.err.println("GalaxiaIO: índice ilegible: " + e);
            return new Idx[0];
        }
    }

    /** Nivel 2: el estado completo de un sistema (texto en el formato de Universo). */
    public static String leerBlob(Cab c, Idx i) {
        try (RandomAccessFile r = new RandomAccessFile(c.f, "r")) {
            r.seek((long) c.offBlobs + i.off);
            byte[] b = new byte[i.len];
            r.readFully(b);
            return new String(b, StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.err.println("GalaxiaIO: bloque ilegible: " + e);
            return null;
        }
    }

    // ------------------------------------------------------------------ escritura
    public static boolean tieneVida(Sys s) {
        for (Body b : s.cuerpos) if (!b.star && b.life != null && !b.life.extinta()) return true;
        return false;
    }

    /**
     * Guarda una galaxia abierta: forma, estrellas (con su posición actual) y el bloque completo de los sistemas con vida,
     * visitados o creados a mano. El resto de sistemas se regenera de sus parámetros (determinista) al volver.
     * Escribe a un temporal y renombra, así que un corte a mitad no deja un archivo roto.
     */
    public static boolean guardar(File dir, Galaxia g, ArrayList<Sys> ss, Universo uni) {
        try {
            if (!dir.isDirectory() && !dir.mkdirs()) return false;
            HashMap<Integer, Sys> porId = new HashMap<>();
            for (Sys s : ss) porId.put(s.id, s);
            ArrayList<Estr> lista = new ArrayList<>();
            HashSet<Integer> conocidos = new HashSet<>();
            if (g.est != null) for (Estr e : g.est) if (porId.containsKey(e.sysId)) { lista.add(e); conocidos.add(e.sysId); }
            for (Sys s : ss) if (!conocidos.contains(s.id)) {              // creado a mano o de una partida antigua: va entero en bloque
                Estr e = new Estr();
                e.sysId = s.id; e.nombre = s.nombre; e.soloBlob = true;
                lista.add(e);
            }

            ByteArrayOutputStream bEst = new ByteArrayOutputStream(), bIdx = new ByteArrayOutputStream(), bBlob = new ByteArrayOutputStream();
            DataOutputStream dEst = new DataOutputStream(bEst), dIdx = new DataOutputStream(bIdx);
            int nBlob = 0;
            for (Estr e : lista) {
                Sys s = porId.get(e.sysId);
                float dx = s.ux - g.cx, dy = s.uy - g.cy;
                e.rad = (float) Math.sqrt(dx * dx + dy * dy);
                e.ang = (float) Math.atan2(dy, dx);
                e.z = s.uz - g.cz;
                boolean vida = tieneVida(s);
                e.conBlob = e.soloBlob || s.tocado || vida;
                if (e.conBlob) {
                    byte[] tx = uni.serializarSistema(s).getBytes(StandardCharsets.UTF_8);
                    dIdx.writeInt(e.sysId); dIdx.writeInt(bBlob.size()); dIdx.writeInt(tx.length);
                    dIdx.writeDouble(s.tVida); dIdx.writeByte(vida ? 1 : 0);
                    bBlob.write(tx);
                    nBlob++;
                }
                dEst.writeInt(e.sysId); dEst.writeFloat(e.rad); dEst.writeFloat(e.ang); dEst.writeFloat(e.z); dEst.writeByte(e.tipo);
                dEst.writeFloat(e.masa); dEst.writeFloat(e.temp); dEst.writeFloat(e.spin); dEst.writeFloat(e.rOut);
                dEst.writeFloat(e.q); dEst.writeFloat(e.sep); dEst.writeLong(e.seed);
                dEst.writeByte((e.binaria ? 1 : 0) | (e.disco ? 2 : 0) | (e.soloBlob ? 4 : 0) | (e.conBlob ? 8 : 0));
                dEst.writeUTF(e.nombre == null ? "" : e.nombre);
            }

            ByteArrayOutputStream bForma = new ByteArrayOutputStream();
            DataOutputStream dF = new DataOutputStream(bForma);
            dF.writeByte(g.tipo); dF.writeByte(g.brazos);
            dF.writeFloat(g.radio); dF.writeFloat(g.vc); dF.writeFloat(g.fNuc); dF.writeFloat(g.fBulbo);
            dF.writeFloat(g.pitch); dF.writeFloat(g.fase); dF.writeFloat(g.barra); dF.writeFloat(g.orient); dF.writeFloat(g.ecc);

            int offEst = HDR + bForma.size(), offVida = offEst + bEst.size(), offBlobs = offVida + bIdx.size();
            ByteArrayOutputStream bH = new ByteArrayOutputStream(HDR);
            DataOutputStream dH = new DataOutputStream(bH);
            dH.writeInt(MAGIC); dH.writeInt(VERSION); dH.writeInt(g.id); dH.writeInt(g.seed);
            dH.writeDouble(uni.t); dH.writeDouble(g.tCrea);
            dH.writeInt(lista.size()); dH.writeInt(nBlob);
            dH.writeInt(offEst); dH.writeInt(offVida); dH.writeInt(offBlobs);

            File f = archivo(dir, g.id), tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(bH.toByteArray()); o.write(bForma.toByteArray()); o.write(bEst.toByteArray());
                o.write(bIdx.toByteArray()); o.write(bBlob.toByteArray());
                o.getFD().sync();
            }
            if (!tmp.renameTo(f)) {
                f.delete();
                if (!tmp.renameTo(f)) return false;
            }
            return true;
        } catch (Throwable t) {
            System.err.println("GalaxiaIO: guardado de galaxia falló: " + t);
            return false;
        }
    }
}
