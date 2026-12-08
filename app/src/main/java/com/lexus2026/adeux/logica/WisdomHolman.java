package com.lexus2026.adeux.logica;

final class WisdomHolman {
    static final double G = Universo.G, EPS = Universo.EPS;
    static final int BLOQUE = 4;

    private double[] qx = new double[0], qy = new double[0], qz = new double[0];
    private double[] ux = new double[0], uy = new double[0], uz = new double[0];
    private double[] m = new double[0], rh = new double[0];
    private int[] mas = new int[0], pru = new int[0];
    private int nm, nt, n, nk;
    private double m0, mTot, cmx, cmy, cmz, cvx, cvy, cvz, tPend;
    private double c2, c3;
    private final double mPrueba;
    boolean cercano;

    WisdomHolman(double mPrueba) { this.mPrueba = mPrueba; }

    private void ensure(int c) {
        if (m.length >= c) return;
        int k = c + 64;
        qx = new double[k]; qy = new double[k]; qz = new double[k];
        ux = new double[k]; uy = new double[k]; uz = new double[k];
        m = new double[k]; rh = new double[k];
        mas = new int[k]; pru = new int[k];
    }

    int masivos() { return nm; }

    int pruebas() { return nt; }

    void cargar(int cnt, float[] X, float[] Y, float[] Z, float[] VX, float[] VY, float[] VZ, float[] M) {
        n = cnt; ensure(n);
        nm = 0; nt = 0; nk = 0; tPend = 0.0; cercano = false;
        m0 = M[0]; m[0] = m0;
        double sm = m0, sx = m0 * X[0], sy = m0 * Y[0], sz = m0 * Z[0], svx = m0 * VX[0], svy = m0 * VY[0], svz = m0 * VZ[0];
        for (int i = 1; i < n; i++) {
            m[i] = M[i];
            if (M[i] >= mPrueba) {
                mas[nm++] = i;
                double mi = M[i];
                sm += mi; sx += mi * X[i]; sy += mi * Y[i]; sz += mi * Z[i];
                svx += mi * VX[i]; svy += mi * VY[i]; svz += mi * VZ[i];
            } else pru[nt++] = i;
        }
        mTot = sm;
        cmx = sx / sm; cmy = sy / sm; cmz = sz / sm; cvx = svx / sm; cvy = svy / sm; cvz = svz / sm;
        for (int i = 1; i < n; i++) {
            qx[i] = (double) X[i] - X[0]; qy[i] = (double) Y[i] - Y[0]; qz[i] = (double) Z[i] - Z[0];
            ux[i] = VX[i] - cvx; uy[i] = VY[i] - cvy; uz[i] = VZ[i] - cvz;
        }
    }

    void descargar(float[] X, float[] Y, float[] Z, float[] VX, float[] VY, float[] VZ) {
        double sqx = 0, sqy = 0, sqz = 0, spx = 0, spy = 0, spz = 0;
        for (int a = 0; a < nm; a++) {
            int j = mas[a];
            double mj = m[j];
            sqx += mj * qx[j]; sqy += mj * qy[j]; sqz += mj * qz[j];
            spx += mj * ux[j]; spy += mj * uy[j]; spz += mj * uz[j];
        }
        double x0 = cmx - sqx / mTot, y0 = cmy - sqy / mTot, z0 = cmz - sqz / mTot;
        double v0x = cvx - spx / m0, v0y = cvy - spy / m0, v0z = cvz - spz / m0;
        X[0] = (float) x0; Y[0] = (float) y0; Z[0] = (float) z0;
        VX[0] = (float) v0x; VY[0] = (float) v0y; VZ[0] = (float) v0z;
        for (int i = 1; i < n; i++) {
            X[i] = (float) (x0 + qx[i]); Y[i] = (float) (y0 + qy[i]); Z[i] = (float) (z0 + qz[i]);
            VX[i] = (float) (cvx + ux[i]); VY[i] = (float) (cvy + uy[i]); VZ[i] = (float) (cvz + uz[i]);
        }
    }

    void cerrar() {
        if (tPend > 0.0 && nt > 0) { kickPrueba(tPend); }
        tPend = 0.0;
    }

    void paso(double dt) {
        double h = dt * 0.5;
        kicks(h);
        salto(h);
        double mu = G * m0;
        for (int a = 0; a < nm; a++) kepler(mu, dt, mas[a]);
        for (int a = 0; a < nt; a++) kepler(mu, dt, pru[a]);
        salto(h);
        kicks(h);
        cmx += cvx * dt; cmy += cvy * dt; cmz += cvz * dt;
    }

    private void kicks(double w) {
        cercano = false;
        kickMasivos(w);
        if (nt == 0) return;
        tPend += w;
        if (++nk % BLOQUE == 0) { kickPrueba(tPend); tPend = 0.0; }
    }

    private void kickMasivos(double w) {
        if (nm < 2) return;
        double k0 = Math.cbrt(1.0 / (3.0 * m0));
        for (int a = 0; a < nm; a++) {
            int i = mas[a];
            rh[i] = Math.sqrt(qx[i] * qx[i] + qy[i] * qy[i] + qz[i] * qz[i]) * Math.cbrt(m[i]) * k0;
        }
        for (int a = 0; a < nm; a++) {
            int i = mas[a];
            double ax = 0, ay = 0, az = 0;
            double xi = qx[i], yi = qy[i], zi = qz[i];
            for (int b = 0; b < nm; b++) {
                if (b == a) continue;
                int j = mas[b];
                double dx = qx[j] - xi, dy = qy[j] - yi, dz = qz[j] - zi;
                double r2 = dx * dx + dy * dy + dz * dz + EPS;
                double f = G * m[j] / (r2 * Math.sqrt(r2));
                ax += dx * f; ay += dy * f; az += dz * f;
                if (b > a) {
                    double lim = 1.75 * (rh[i] + rh[j]);
                    if (r2 < lim * lim) cercano = true;
                }
            }
            ux[i] += w * ax; uy[i] += w * ay; uz[i] += w * az;
        }
    }

    private void kickPrueba(double w) {
        if (nm == 0) return;
        for (int a = 0; a < nt; a++) {
            int i = pru[a];
            double ax = 0, ay = 0, az = 0;
            double xi = qx[i], yi = qy[i], zi = qz[i];
            for (int b = 0; b < nm; b++) {
                int j = mas[b];
                double dx = qx[j] - xi, dy = qy[j] - yi, dz = qz[j] - zi;
                double r2 = dx * dx + dy * dy + dz * dz + EPS;
                double f = G * m[j] / (r2 * Math.sqrt(r2));
                ax += dx * f; ay += dy * f; az += dz * f;
            }
            ux[i] += w * ax; uy[i] += w * ay; uz[i] += w * az;
        }
    }

    private void salto(double w) {
        double px = 0, py = 0, pz = 0;
        for (int a = 0; a < nm; a++) {
            int j = mas[a];
            px += m[j] * ux[j]; py += m[j] * uy[j]; pz += m[j] * uz[j];
        }
        double d = w / m0;
        double sx = d * px, sy = d * py, sz = d * pz;
        for (int a = 0; a < nm; a++) { int i = mas[a]; qx[i] += sx; qy[i] += sy; qz[i] += sz; }
        for (int a = 0; a < nt; a++) { int i = pru[a]; qx[i] += sx; qy[i] += sy; qz[i] += sz; }
    }

    private void stumpff(double z) {
        if (Math.abs(z) < 1.0e-4) {
            c2 = 0.5 - z / 24.0 + z * z / 720.0;
            c3 = 1.0 / 6.0 - z / 120.0 + z * z / 5040.0;
        } else if (z > 0.0) {
            double s = Math.sqrt(z);
            c2 = (1.0 - Math.cos(s)) / z;
            c3 = (s - Math.sin(s)) / (s * z);
        } else {
            double s = Math.sqrt(-z);
            c2 = (Math.cosh(s) - 1.0) / (-z);
            c3 = (Math.sinh(s) - s) / (s * (-z));
        }
    }

    private double fk(double chi, double alpha, double rv, double r0, double smdt) {
        double psi = alpha * chi * chi;
        stumpff(psi);
        return rv * chi * chi * c2 + (1.0 - alpha * r0) * chi * chi * chi * c3 + r0 * chi - smdt;
    }

    private void kepler(double mu, double dt, int i) {
        double x = qx[i], y = qy[i], z = qz[i], vx = ux[i], vy = uy[i], vz = uz[i];
        double r0 = Math.sqrt(x * x + y * y + z * z);
        if (!(r0 > 1.0e-12) || !(mu > 0.0)) return;
        double v2 = vx * vx + vy * vy + vz * vz;
        double sm = Math.sqrt(mu);
        double alpha = 2.0 / r0 - v2 / mu;
        double rv = (x * vx + y * vy + z * vz) / sm;
        double dtt = dt;
        if (alpha > 1.0e-12) {
            double per = 2.0 * Math.PI / (sm * Math.pow(alpha, 1.5));
            dtt = dt % per;
        }
        if (dtt == 0.0) return;
        double smdt = sm * dtt;
        double chi = smdt / r0;
        double f0 = fk(chi, alpha, rv, r0, smdt);
        double lo, hi;
        double paso = Math.max(Math.abs(chi), 1.0e-6);
        if (f0 < 0.0) {
            lo = chi; hi = chi + paso;
            for (int k = 0; k < 80 && fk(hi, alpha, rv, r0, smdt) < 0.0; k++) { lo = hi; paso *= 2.0; hi = lo + paso; }
        } else {
            hi = chi; lo = chi - paso;
            for (int k = 0; k < 80 && fk(lo, alpha, rv, r0, smdt) > 0.0; k++) { hi = lo; paso *= 2.0; lo = hi - paso; }
        }
        chi = 0.5 * (lo + hi);
        double r = r0;
        for (int it = 0; it < 80; it++) {
            double f = fk(chi, alpha, rv, r0, smdt);
            double psi = alpha * chi * chi;
            r = chi * chi * c2 + rv * chi * (1.0 - psi * c3) + r0 * (1.0 - psi * c2);
            if (f > 0.0) hi = chi; else lo = chi;
            double nx = chi - f / r;
            if (!(nx > lo && nx < hi)) nx = 0.5 * (lo + hi);
            if (Math.abs(nx - chi) <= 1.0e-14 * Math.max(1.0, Math.abs(chi))) { chi = nx; break; }
            chi = nx;
        }
        double psi = alpha * chi * chi;
        stumpff(psi);
        r = chi * chi * c2 + rv * chi * (1.0 - psi * c3) + r0 * (1.0 - psi * c2);
        if (!(r > 0.0)) return;
        double fF = 1.0 - chi * chi * c2 / r0;
        double gF = dtt - chi * chi * chi * c3 / sm;
        double fd = sm / (r * r0) * chi * (psi * c3 - 1.0);
        double gd = 1.0 - chi * chi * c2 / r;
        double nxp = fF * x + gF * vx, nyp = fF * y + gF * vy, nzp = fF * z + gF * vz;
        double nvx = fd * x + gd * vx, nvy = fd * y + gd * vy, nvz = fd * z + gd * vz;
        if (Double.isNaN(nxp + nyp + nzp + nvx + nvy + nvz)) return;
        qx[i] = nxp; qy[i] = nyp; qz[i] = nzp; ux[i] = nvx; uy[i] = nvy; uz[i] = nvz;
    }
}
