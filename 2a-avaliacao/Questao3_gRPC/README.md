# Questão 3 — Exemplo de gRPC em Java

O texto de pesquisa (até 2 páginas) está em [PESQUISA_gRPC.pdf](PESQUISA_gRPC.pdf).

## Estrutura

```text
Questao3_gRPC/
├── pom.xml                                   # grpc-java 1.68.1 + protobuf 3.25.5 + plugin protoc
├── src/main/proto/calculo.proto              # contrato do serviço (IDL)
└── src/main/java/jcrpgpd/grpc/
    ├── ServidorCalculo.java                  # implementação do serviço + servidor na porta 50051
    └── ClienteCalculo.java                   # cliente: unário, streaming, assíncrono, deadline, erro
```

As classes `Intervalo`, `Resultado`, `Progresso` e `CalculoServiceGrpc` **não estão no código-fonte**: elas são geradas pelo `protoc` a partir do `calculo.proto` durante o `mvn package` (pasta `target/generated-sources`).

## Como compilar e executar

Pré-requisitos: JDK 17+ e Maven 3.8+.

```bash
mvn clean package
# terminal 1
java -cp target/exemplo-grpc.jar jcrpgpd.grpc.ServidorCalculo 50051
# terminal 2
java -cp target/exemplo-grpc.jar jcrpgpd.grpc.ClienteCalculo localhost 50051
```

> **Windows com acento no caminho** (ex.: `C:\Users\Usuário\...`): o `protoc` não aceita caracteres não ASCII no caminho. Compile a partir de um caminho sem acento ou crie um drive temporário com `subst P: "C:\caminho\do\projeto"` e rode o `mvn` em `P:\`.

## Saída obtida

```text
1) RPC unário — SomarQuadrados [1, 1.000.000]
   soma = 333333833333500000 (6 ms, servidor:50051)

2) RPC unário — ContarPrimos [1, 1.000.000]
   primos = 78498 (44 ms)

3) Streaming do servidor — ContarPrimosComProgresso [1, 5.000.000]
    10,0%  até 500.000  -> 41.538 primos
    ...
   100,0%  até 5.000.000  -> 348.513 primos  (concluído)

4) Chamadas assíncronas em paralelo (FutureStub) — [1, 10.000.000] em 8 blocos
   pi(10^7) = 664579 (esperado 664579) em 198 ms

5) Deadline de 50 ms numa chamada longa — [1, 10^9]
   status recebido: DEADLINE_EXCEEDED

6) Erro de validação — intervalo [10, 1]
   status recebido: INVALID_ARGUMENT - intervalo inválido: [10, 1]
```

No log do servidor, o cancelamento por deadline aparece assim: `Chamada cancelada pelo cliente em i=1310720; interrompendo.` Ou seja, o servidor percebe que o cliente desistiu e para de calcular.

## Pontos do exemplo

| Conceito | Onde |
|---|---|
| Contrato/IDL e geração de código | `calculo.proto` + `protobuf-maven-plugin` |
| Implementação do serviço | `CalculoServiceImpl extends CalculoServiceGrpc.CalculoServiceImplBase` |
| RPC unário | `somarQuadrados`, `contarPrimos` |
| Streaming do servidor | `contarPrimosComProgresso` (várias chamadas `onNext`) |
| Stub bloqueante | `CalculoServiceGrpc.newBlockingStub(canal)` |
| Stub assíncrono e paralelismo | `newFutureStub` + 8 `ListenableFuture` somados (divisão e redução) |
| Deadline e cancelamento | `withDeadlineAfter(50, ms)` no cliente, `Context.isCancelled()` no servidor |
| Erros padronizados | `Status.INVALID_ARGUMENT` / `DEADLINE_EXCEEDED` |
