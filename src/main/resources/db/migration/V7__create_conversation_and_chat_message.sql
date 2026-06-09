-- Persistência de conversas (persist-chat-conversations): conversa + mensagens duráveis no Postgres.
-- O chat deixa de ser stateless: cada turno de /chat e /chat/stream grava pergunta + resposta + citações.
-- id = conversationId cunhado no cliente (UUID, ecoado no protocolo). Citações em JSONB (mesmo shape
-- já trafegado em /chat e nos frames SSE) para fidelidade sem uma tabela de citação separada por ora.

CREATE TABLE conversation (
    id         UUID        PRIMARY KEY,
    title      TEXT,                              -- derivado da 1ª pergunta (truncado); usado na listagem
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now() -- tocado a cada novo turno → conversas ativas sobem na lista
);

CREATE TABLE chat_message (
    id                   UUID        PRIMARY KEY,
    conversation_id      UUID        NOT NULL REFERENCES conversation(id) ON DELETE CASCADE,
    role                 TEXT        NOT NULL CHECK (role IN ('user', 'assistant')),
    content              TEXT        NOT NULL,
    citations            JSONB,                       -- nulo na mensagem do usuário; array de citações na resposta
    insufficient_context BOOLEAN     NOT NULL DEFAULT false,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Keyset (seek) — conversas: lista mais-recentes-primeiro paginada por (updated_at, id) sem OFFSET.
CREATE INDEX conversation_updated_at_id_idx ON conversation (updated_at DESC, id DESC);
-- Keyset — mensagens em ordem cronológica dentro de uma conversa (carregar histórico).
CREATE INDEX chat_message_conversation_created_idx ON chat_message (conversation_id, created_at, id);
