package com.lexus2026.adeux.logica;

import java.util.function.IntConsumer;

public final class Hilos {
    public static final int N = 0;
    public static final int PAR = 1;

    private Hilos() {}

    public static void paralelo(int tareas, IntConsumer f) {
        f.accept(0);
    }

    static int activos() { return 0; }

    static int cola() { return 0; }

    static long completadas() { return 0L; }
}
