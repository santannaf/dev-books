-- Busca lexical (hybrid-search-rerank): índice GIN de full-text PT-BR sobre o conteúdo do chunk.
-- O corpus é traduzido para PT-BR (chapter-translated-extraction), daí a config 'portuguese'.

CREATE INDEX chunk_content_fts ON chunk USING gin (to_tsvector('portuguese', content));
