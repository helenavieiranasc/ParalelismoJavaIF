# Questão 3 — Pesquisa: o que é gRPC e onde é utilizado

## 1. Definição

**gRPC** (*gRPC Remote Procedure Calls*) é um framework de código aberto para **chamada de procedimento remoto (RPC)**, criado pelo Google a partir do sistema interno *Stubby* e liberado em 2015. Hoje é um projeto da *Cloud Native Computing Foundation* (CNCF). A ideia central do RPC é permitir que um programa chame uma função que está em outro processo ou em outra máquina **como se fosse um método local**: o programador chama `stub.contarPrimos(intervalo)`, e o framework se encarrega de serializar os parâmetros, enviá-los pela rede, executar o método no servidor e devolver o resultado. Nos termos do modelo clássico de RPC (Aula 40), o gRPC gera automaticamente o **stub do cliente** e o **stub do servidor**, faz o **marshalling/unmarshalling** dos parâmetros com Protocol Buffers e oferece **transparência de localização**.

O gRPC se apoia em três pilares:

1. **Contrato definido por IDL (Protocol Buffers).** O serviço e as mensagens são descritos num arquivo `.proto`. O compilador `protoc` gera, a partir desse contrato, o código do cliente (*stub*) e a base do servidor em mais de dez linguagens (Java, C++, Go, Python, C#, Kotlin, Node.js etc.). Isso garante que cliente e servidor escritos em linguagens diferentes "falem" exatamente o mesmo formato.
2. **Serialização binária Protobuf.** As mensagens são codificadas num formato binário compacto (campos numerados, inteiros de tamanho variável). Comparado a JSON, o resultado é menor e mais rápido de serializar e desserializar. Também permite evoluir o contrato com compatibilidade, adicionando campos novos sem quebrar clientes antigos.
3. **Transporte HTTP/2.** Uma única conexão TCP transporta várias chamadas simultâneas (*multiplexação*), com cabeçalhos comprimidos (HPACK), controle de fluxo e comunicação bidirecional. Isso elimina o custo de abrir uma conexão por requisição e viabiliza o *streaming*.

## 2. Tipos de chamada

| Tipo | Assinatura no `.proto` | Uso típico |
|---|---|---|
| Unária | `rpc F(Req) returns (Resp)` | Requisição/resposta comum (equivale a um REST) |
| Streaming do servidor | `rpc F(Req) returns (stream Resp)` | Progresso de uma tarefa longa, *feeds*, download em partes |
| Streaming do cliente | `rpc F(stream Req) returns (Resp)` | Envio de telemetria ou de um arquivo em pedaços |
| Bidirecional | `rpc F(stream Req) returns (stream Resp)` | Chat, jogos, coordenação contínua entre serviços |

## 3. Recursos importantes

- **Deadlines/timeouts:** o cliente informa até quando aceita esperar. O prazo é propagado ao servidor, que pode abandonar o trabalho quando a chamada é cancelada (o exemplo em Java faz isso com `Context.isCancelled()`).
- **Códigos de status padronizados:** `OK`, `INVALID_ARGUMENT`, `DEADLINE_EXCEEDED`, `UNAVAILABLE`, `UNAUTHENTICATED` etc., independentes da linguagem.
- **Stubs síncronos e assíncronos:** em Java há o *BlockingStub*, o *FutureStub* (devolve `ListenableFuture`) e o *Stub* assíncrono com `StreamObserver`.
- **Segurança e infraestrutura:** TLS/mTLS, autenticação por *tokens*, interceptadores (logs, métricas, *tracing*), balanceamento de carga no cliente, *retries* e verificação de saúde (*health checking*).

## 4. Comparação com as alternativas

| Critério | Sockets TCP (Questões 1 e 2) | REST + JSON | gRPC |
|---|---|---|---|
| Contrato | Protocolo textual próprio, combinado "à mão" | OpenAPI (opcional) | `.proto` obrigatório, código gerado |
| Formato | Livre (texto no nosso caso) | Texto (JSON) | Binário (Protobuf) |
| Transporte | TCP puro | HTTP/1.1 (geralmente) | HTTP/2 |
| Streaming | Manual | Limitado (SSE/WebSocket) | Nativo nos quatro modos |
| Uso em navegador | Não | Sim, nativo | Só via gRPC-Web/proxy |
| Legibilidade/depuração | Média | Alta (texto) | Menor (binário; exige ferramentas como `grpcurl`) |

Nas Questões 1 e 2 tivemos de definir o protocolo (`OLA`, `TAREFA`, `RESULTADO`, `FIM`), converter números para texto, tratar quebras de linha, erros e reconexões. Com gRPC, tudo isso viria do contrato `.proto`: o coordenador poderia expor `rpc ProximoBloco(...)` e os trabalhadores receberiam um stub tipado, com deadlines e códigos de erro prontos.

## 5. Onde o gRPC é utilizado

- **Comunicação entre microsserviços:** é o principal uso. Empresas como Google, Netflix, Square, Cisco, Spotify e Dropbox o adotam para chamadas internas de baixa latência entre centenas de serviços escritos em linguagens diferentes.
- **Infraestrutura em nuvem e *cloud native*:** o Kubernetes usa gRPC nas interfaces de *runtime* de contêiner (CRI), armazenamento (CSI) e redes. O etcd, o Envoy/Istio (*xDS*) e as APIs do Google Cloud (Pub/Sub, Spanner, Bigtable) também expõem gRPC.
- **Sistemas distribuídos e computação de alto desempenho:** distribuição de tarefas entre nós, como o coordenador/trabalhadores deste trabalho, e frameworks de aprendizado de máquina. O TensorFlow Serving e treinamentos distribuídos usam gRPC para trocar tensores e parâmetros entre máquinas.
- **Aplicativos móveis e IoT:** mensagens pequenas e conexões persistentes economizam banda e bateria, e o streaming bidirecional serve para telemetria em tempo real.
- **Bancos de dados e ferramentas:** CockroachDB, TiDB e o etcd usam gRPC na comunicação entre nós. Ferramentas de observabilidade, como o OpenTelemetry (OTLP), também o usam.

**Limitações:** o suporte direto em navegadores é limitado (exige gRPC-Web), o formato binário dificulta a inspeção manual e o acoplamento ao contrato exige disciplina no versionamento dos `.proto`. Por isso o REST continua comum em APIs públicas, e o gRPC predomina na comunicação interna entre serviços.

## 6. Exemplo em Java (resumo)

O projeto `Questao3_gRPC` implementa o serviço `CalculoService`, que reaproveita os problemas das Questões 1 e 2:

- `calculo.proto` define `SomarQuadrados` e `ContarPrimos` (unários) e `ContarPrimosComProgresso` (streaming do servidor).
- `ServidorCalculo` estende a classe gerada `CalculoServiceImplBase` e publica o serviço com `ServerBuilder.forPort(50051)`.
- `ClienteCalculo` cria um `ManagedChannel` e demonstra: chamada unária bloqueante; streaming de progresso; **8 chamadas assíncronas simultâneas** (`FutureStub`) dividindo [1, 10⁷] em blocos e somando as respostas, no mesmo padrão de divisão e redução das questões anteriores; **deadline** de 50 ms (`DEADLINE_EXCEEDED`); e erro de validação (`INVALID_ARGUMENT`).

## Referências

- gRPC Authors. *Introduction to gRPC* e *Core concepts, architecture and lifecycle*. Disponível em: https://grpc.io/docs/what-is-grpc/
- gRPC Authors. *Java Quick Start* e *Basics tutorial (Java)*. https://grpc.io/docs/languages/java/
- Google. *Protocol Buffers Documentation (proto3)*. https://protobuf.dev/
- BELSHE, M.; PEON, R.; THOMSON, M. *RFC 7540 — Hypertext Transfer Protocol Version 2 (HTTP/2)*. IETF, 2015.
- CNCF. *gRPC project page*. https://www.cncf.io/projects/grpc/
- MIALARET, Lineu. *Notas de Aula de JCRPGPD — Aulas 34, 38 e 40 (Comunicação, Sockets e RPC)*. IFSP Jacareí, 2026.
