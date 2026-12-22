CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS assistant_knowledge_chunks (
    id UUID PRIMARY KEY,
    content TEXT,
    metadata JSON,
    embedding vector(1024)
);

CREATE INDEX IF NOT EXISTS assistant_knowledge_chunks_embedding_idx
ON assistant_knowledge_chunks USING hnsw (embedding vector_cosine_ops);

CREATE TABLE IF NOT EXISTS assistant_knowledge_index_state (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    corpus_fingerprint VARCHAR(64) NOT NULL,
    embedding_model VARCHAR(255) NOT NULL,
    indexed_at TIMESTAMPTZ NOT NULL
);
