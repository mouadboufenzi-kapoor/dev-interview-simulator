DROP INDEX IF EXISTS assistant_knowledge_chunks_embedding_idx;

ALTER TABLE assistant_knowledge_chunks
    ALTER COLUMN embedding TYPE vector USING embedding::vector;
