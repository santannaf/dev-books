# Perguntas de teste — Chat RAG (frontend)

10 perguntas para validar o chat com **streaming** no frontend (`POST /chat/stream`).
Cole cada uma no campo de pergunta da UI. Elas exercitam, de propósito, partes
diferentes do pipeline: tradução EN→PT, livros PT nativos, desambiguação entre
livros parecidos, fidelidade de código, síntese cross-book, truncamento, o
guardrail anti-alucinação e a memória multi-turno.

## Antes de testar

- Stack no ar: **Java** (`:8080`), **Python/embeddings** (`:8000`), **Postgres** (`:5433`).
- Precisa de **crédito Anthropic** (geração da resposta) **+ OpenAI** (rerank da busca).
  Se *toda* pergunta falhar na recuperação, é o rerank: recarregue a OpenAI **ou**
  desligue com `devbooks.search.rerank-enabled=false`.
- **`AI Engineering` NÃO está indexado** (está reprocessando) — não use nas perguntas.
- Enquanto o `AI Engineering` estiver **extraindo**, o chat fica mais lento (o embedding
  da pergunta disputa a GPU com o Marker); quando ele terminar, normaliza.

## O que observar no streaming

- Tokens aparecendo **palavra a palavra** (não de uma vez só).
- **Painel de citações** (livro + página) preenchido ao final; marcadores `[n]` clicáveis.
- Estado **"não sei"** (insufficient) no teste negativo (#9).
- Nota **"Resposta truncada"** se a resposta bater no teto de tokens (#8).

---

## As 10 perguntas

### 1. Pipeline EN→PT + streaming básico
> O que é um módulo profundo (deep module) e por que ele é melhor que um módulo raso?

- **Alvo:** *A Philosophy of Software Design* (livro em inglês).
- **Verifica:** tokens em streaming; citação aponta para `A_PHILOSOPHY_OF_SOFTWARE_DESIGN`.

### 2. Livro PT recém-reindexado
> Qual a diferença entre subdomínio core, supporting e generic no DDD?

- **Alvo:** *Learning Domain-Driven Design*.
- **Verifica:** citação → `Learning_Domain_Driven_Design`.

### 3. Desambiguação entre os dois TDD
> No livro de TDD com .NET, qual framework de testes é usado nos exemplos?

- **Alvo:** *Test Driven Development ... com DotNet*.
- **Verifica:** a citação é do livro de **.NET**, não do TDD Java (JUnit).

### 4. Fidelidade de código através da tradução
> Mostre um exemplo de código com Streams e lambdas do Java 8 usando groupingBy e explique.

- **Alvo:** *Java 8 Prático — Lambdas, Streams*.
- **Verifica:** bloco de código **íntegro** (```` ```java ````), identificadores em inglês, texto em PT.

### 5. Síntese cross-book
> Como reduzir o acoplamento entre módulos? Compare o que diferentes livros recomendam.

- **Alvo:** SOLID + A Philosophy + Fundamentals + Hard Parts.
- **Verifica:** painel de citações com **≥2 livros distintos**.

### 6. Arquitetura (livro em inglês)
> Como decidir os limites e o tamanho de um microsserviço?

- **Alvo:** *Software Architecture: The Hard Parts*.
- **Verifica:** EN→PT + citação ao livro de arquitetura.

### 7. Infraestrutura
> Como o Kafka garante a ordem das mensagens dentro de uma partição?

- **Alvo:** *Kafka: The Definitive Guide*.
- **Verifica:** citação → `confluent-kafka-definitive-guide-complete`.

### 8. Resposta longa → testar o TRUNCAMENTO
> Faça um resumo detalhado, capítulo a capítulo, de tudo que o livro de Kubernetes cobre.

- **Alvo:** livros de Kubernetes.
- **Verifica:** se a resposta bater no teto de 4096 tokens, deve aparecer a nota **"Resposta truncada"**.
- **Pra forçar:** suba o Java com `DEVBOOKS_ANTHROPIC_MAXTOKENS=64` e qualquer resposta longa trunca.

### 9. Guarda anti-alucinação (teste negativo)
> Como funciona o ownership e o borrow checker da linguagem Rust?

- **Alvo:** nenhum (não há livro de Rust no acervo).
- **Verifica:** responde **"não sei…"** sem citações (estado *insufficient*). **Falhou** se inventar uma explicação de Rust.

### 10. Multi-turno (revela a lacuna conhecida)
No **mesmo chat**, logo após a pergunta #2, envie:
> Me dá um exemplo prático disso.

- **Alvo:** continuação da #2 (DDD).
- **Esperado HOJE:** ele **não vai lembrar** que "disso" = DDD — o backend ainda ignora o
  `conversationId` para histórico. Serve para confirmar ao vivo que a **memória multi-turno**
  ainda não está plugada.
