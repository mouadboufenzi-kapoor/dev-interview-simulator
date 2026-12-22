package com.interview.simulator.assistant.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

@Component
public class KnowledgeIndexer {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeIndexer.class);
    private static final String DELETE_CHUNKS_SQL = "DELETE FROM assistant_knowledge_chunks";
    private static final int INDEXING_BATCH_SIZE = 10;
    private static final String SELECT_FINGERPRINT_SQL =
            "SELECT corpus_fingerprint FROM assistant_knowledge_index_state WHERE id = 1";
    private static final String UPSERT_STATE_SQL =
            "INSERT INTO assistant_knowledge_index_state (id, corpus_fingerprint, embedding_model, indexed_at)"
                    + " VALUES (1, ?, ?, CURRENT_TIMESTAMP)"
                    + " ON CONFLICT (id) DO UPDATE SET corpus_fingerprint = EXCLUDED.corpus_fingerprint,"
                    + " embedding_model = EXCLUDED.embedding_model, indexed_at = EXCLUDED.indexed_at";

    private final RagProperties properties;
    private final KnowledgeCorpusLoader loader;
    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final EmbeddingDescriptor embedding;

    public KnowledgeIndexer(
            RagProperties properties,
            KnowledgeCorpusLoader loader,
            VectorStore vectorStore,
            JdbcTemplate jdbcTemplate,
            EmbeddingDescriptor embedding) {
        this.properties = properties;
        this.loader = loader;
        this.vectorStore = vectorStore;
        this.jdbcTemplate = jdbcTemplate;
        this.embedding = embedding;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void indexOnStartup() {
        if (!properties.isEnabled()) {
            return;
        }
        List<KnowledgeChunk> chunks = loader.load();
        String fingerprint = fingerprint(chunks);
        try {
            indexIfNeeded(chunks, fingerprint);
        } catch (RuntimeException exception) {
            log.warn("Indexation de la documentation de l'assistant impossible ({})."
                    + " Nouvel essai au prochain démarrage.", exception.getClass().getSimpleName());
        }
    }

    void indexIfNeeded(List<KnowledgeChunk> chunks, String fingerprint) {
        if (fingerprint.equals(readStoredFingerprint())) {
            log.debug("Documentation de l'assistant déjà à jour ({} morceaux)", chunks.size());
            return;
        }
        long startNanos = System.nanoTime();
        jdbcTemplate.update(DELETE_CHUNKS_SQL);
        List<Document> documents = toDocuments(chunks);
        for (int start = 0; start < documents.size(); start += INDEXING_BATCH_SIZE) {
            int end = Math.min(start + INDEXING_BATCH_SIZE, documents.size());
            vectorStore.add(documents.subList(start, end));
        }
        jdbcTemplate.update(UPSERT_STATE_SQL, fingerprint, embedding.label());
        log.info("Documentation de l'assistant indexée : {} morceaux en {} ms",
                chunks.size(), elapsedMillis(startNanos));
    }

    String fingerprint(List<KnowledgeChunk> chunks) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateDigest(digest, embedding.provider());
            updateDigest(digest, embedding.model());
            for (KnowledgeChunk chunk : chunks) {
                updateDigest(digest, chunk.docId());
                updateDigest(digest, chunk.section());
                updateDigest(digest, chunk.embeddedText());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Algorithme SHA-256 indisponible.", exception);
        }
    }

    private void updateDigest(MessageDigest digest, String value) {
        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
    }

    private String readStoredFingerprint() {
        List<String> values = jdbcTemplate.queryForList(SELECT_FINGERPRINT_SQL, String.class);
        return values.isEmpty() ? null : values.get(0);
    }

    private List<Document> toDocuments(List<KnowledgeChunk> chunks) {
        return chunks.stream()
                .map(chunk -> new Document(chunk.embeddedText(), Map.of(
                        "docId", chunk.docId(),
                        "title", chunk.title(),
                        "section", chunk.section())))
                .toList();
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }
}
