package jcrpgpd.distribuido;

/**
 * Protocolo textual (uma mensagem por linha, UTF-8) entre coordenador e trabalhadores via TCP.
 *
 * <pre>
 * Trabalhador -> Coordenador : OLA &lt;nome&gt; &lt;modo&gt; &lt;threads&gt;
 * Coordenador -> Trabalhador : TAREFA &lt;id&gt; &lt;PROBLEMA&gt; &lt;inicio&gt; &lt;fim&gt;
 * Trabalhador -> Coordenador : RESULTADO &lt;id&gt; &lt;valorParcial&gt; &lt;tempoMs&gt;
 * Coordenador -> Trabalhador : FIM
 * </pre>
 *
 * Tráfego mínimo, como pede o enunciado: o trabalhador recebe só dois números (inicio e fim) e
 * devolve um único número (a soma parcial / a contagem parcial).
 */
public final class Protocolo {

    public static final String OLA = "OLA";
    public static final String TAREFA = "TAREFA";
    public static final String RESULTADO = "RESULTADO";
    public static final String FIM = "FIM";

    public static final int PORTA_PADRAO = 5050;

    private Protocolo() {
    }
}
