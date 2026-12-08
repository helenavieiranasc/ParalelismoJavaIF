package jcrpgpd.q2;

import java.util.Arrays;

/**
 * Questão 2 — Contagem de primos em [inicio, fim] com Crivo de Eratóstenes SEGMENTADO.
 *
 * Por que não divisão por tentativa? Testar cada número de 1 a 10^13 dividindo até sqrt(n)
 * custaria da ordem de 10^19 divisões — inviável mesmo com centenas de máquinas. O crivo
 * segmentado identifica, para cada número do bloco, se ele é primo (marca os compostos como
 * múltiplos dos primos-base <= sqrt(fim)) com custo ~ O(n log log n) e memória constante:
 *
 *   1. Primos-base: crivo simples até sqrt(fim) (≈ 3,16·10^6 para N = 10^13), calculado uma vez
 *      por processo e compartilhado (somente leitura) entre as threads.
 *   2. O bloco é percorrido em segmentos de {@link #SEGMENTO} números ímpares (cabem na cache L2);
 *      em cada segmento marcam-se os múltiplos ímpares de cada primo-base.
 *   3. contagem_parcial += números não marcados no segmento.
 *
 * Os pares são ignorados (exceto o 2), o que reduz memória e trabalho pela metade.
 */
public final class ContagemPrimos {

    /** Quantidade de ímpares por segmento (128 KiB de byte[]). */
    static final int SEGMENTO = 1 << 17;

    /** Primos ímpares em ordem crescente até {@link #limiteBase}. */
    private static volatile int[] primosBase = new int[0];
    private static volatile long limiteBase = 0;

    private ContagemPrimos() {
    }

    /** Conta os primos em [inicio, fim] (intervalo fechado). */
    public static long contar(long inicio, long fim) {
        if (fim < 2 || inicio > fim) return 0;
        long contagemParcial = 0;
        if (inicio <= 2) contagemParcial++;                 // o único primo par

        long lo = Math.max(inicio, 3);
        if ((lo & 1) == 0) lo++;                             // primeiro ímpar >= max(inicio, 3)
        long hi = ((fim & 1) == 0) ? fim - 1 : fim;          // último ímpar <= fim
        if (lo > hi) return contagemParcial;

        int raiz = (int) raizInteira(hi);
        int[] base = primosBaseAte(raiz);
        int np = quantidadeAte(base, raiz);

        // próximo múltiplo ímpar de cada primo-base dentro do bloco (começando em p^2)
        long[] proximo = new long[np];
        for (int k = 0; k < np; k++) {
            long p = base[k];
            long m = Math.max(p * p, ((lo + p - 1) / p) * p);
            if ((m & 1) == 0) m += p;
            proximo[k] = m;
        }

        byte[] seg = new byte[SEGMENTO];
        for (long segLo = lo; segLo <= hi; segLo += 2L * SEGMENTO) {
            long segHi = Math.min(hi, segLo + 2L * (SEGMENTO - 1));
            int len = (int) ((segHi - segLo) >>> 1) + 1;
            Arrays.fill(seg, 0, len, (byte) 0);

            for (int k = 0; k < np; k++) {
                long m = proximo[k];
                if (m > segHi) continue;
                int p = base[k];
                int j = (int) ((m - segLo) >>> 1);           // índice do ímpar m no segmento
                for (; j < len; j += p) seg[j] = 1;          // múltiplos ímpares distam 2p => índice +p
                proximo[k] = segLo + 2L * j;
            }

            int compostos = 0;
            for (int j = 0; j < len; j++) compostos += seg[j];
            contagemParcial += len - compostos;
        }
        return contagemParcial;
    }

    /** Primos ímpares até {@code limite}, com cache compartilhado entre threads. */
    static int[] primosBaseAte(int limite) {
        if (limite <= limiteBase) return primosBase;
        synchronized (ContagemPrimos.class) {
            if (limite <= limiteBase) return primosBase;
            int lim = Math.max(limite, 1 << 16);
            boolean[] composto = new boolean[lim + 1];
            int[] tmp = new int[lim / 2 + 1];
            int n = 0;
            for (int i = 3; i <= lim; i += 2) {
                if (!composto[i]) {
                    tmp[n++] = i;
                    for (long j = (long) i * i; j <= lim; j += 2L * i) composto[(int) j] = true;
                }
            }
            primosBase = Arrays.copyOf(tmp, n);
            limiteBase = lim;
            return primosBase;
        }
    }

    private static int quantidadeAte(int[] base, int limite) {
        int idx = Arrays.binarySearch(base, limite);
        return idx >= 0 ? idx + 1 : -idx - 1;
    }

    static long raizInteira(long x) {
        long r = (long) Math.sqrt((double) x);
        while (r * r > x) r--;
        while ((r + 1) * (r + 1) <= x) r++;
        return r;
    }

    /** Valores conhecidos de pi(10^k), usados somente para conferência. */
    public static long piConhecido(long n) {
        switch (String.valueOf(n)) {
            case "10": return 4L;
            case "100": return 25L;
            case "1000": return 168L;
            case "1000000": return 78_498L;
            case "100000000": return 5_761_455L;
            case "1000000000": return 50_847_534L;
            case "10000000000": return 455_052_511L;
            case "100000000000": return 4_118_054_813L;
            case "1000000000000": return 37_607_912_018L;
            case "10000000000000": return 346_065_536_839L;
            default: return -1L;
        }
    }
}
