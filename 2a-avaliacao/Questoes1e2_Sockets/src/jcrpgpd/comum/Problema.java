package jcrpgpd.comum;

import java.math.BigInteger;

import jcrpgpd.q1.SomaQuadrados;
import jcrpgpd.q2.ContagemPrimos;

/**
 * Problemas suportados pela mesma arquitetura distribuída (1 coordenador + N trabalhadores).
 *
 * A Questão 2 reaproveita integralmente a infraestrutura da Questão 1: só o "núcleo de cálculo"
 * de um intervalo [inicio, fim] muda. Tanto a soma dos quadrados quanto a contagem de primos
 * são decomponíveis: resultado([a,c]) = resultado([a,b]) + resultado([b+1,c]).
 */
public enum Problema {

    /** Questão 1: soma de i^2 para i em [inicio, fim] (somente laços, sem fórmula fechada). */
    SOMA_QUADRADOS {
        @Override
        public BigInteger calcular(long inicio, long fim) {
            return SomaQuadrados.somar(inicio, fim);
        }
    },

    /** Questão 2: quantidade de números primos em [inicio, fim]. */
    PRIMOS {
        @Override
        public BigInteger calcular(long inicio, long fim) {
            return BigInteger.valueOf(ContagemPrimos.contar(inicio, fim));
        }
    };

    /** Calcula o resultado parcial de um intervalo fechado [inicio, fim]. */
    public abstract BigInteger calcular(long inicio, long fim);
}
