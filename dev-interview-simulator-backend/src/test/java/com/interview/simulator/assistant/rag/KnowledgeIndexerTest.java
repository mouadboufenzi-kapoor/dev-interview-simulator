package com.interview.simulator.assistant.rag;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class KnowledgeIndexerTest {

    private static final String PROVIDER = "ollama";
    private static final String MODEL = "bge-m3";
    private static final List<KnowledgeChunk> CHUNKS = List.of(
            new KnowledgeChunk("niveaux", "Les niveaux", "Section une", "Texte un"),
            new KnowledgeChunk("niveaux", "Les niveaux", "Section deux", "Texte deux"));

    private RagProperties properties;
    private KnowledgeCorpusLoader loader;
    private VectorStore vectorStore;
    private JdbcTemplate jdbcTemplate;
    private KnowledgeIndexer indexer;

    @BeforeEach
    void setUp() {
        properties = new RagProperties();
        loader = mock(KnowledgeCorpusLoader.class);
        vectorStore = mock(VectorStore.class);
        jdbcTemplate = mock(JdbcTemplate.class);
        given(loader.load()).willReturn(CHUNKS);
        indexer = new KnowledgeIndexer(
                properties, loader, vectorStore, jdbcTemplate, new EmbeddingDescriptor(PROVIDER, MODEL));
    }

    @Test
    void sameFingerprintDoesNothing() {
        given(jdbcTemplate.queryForList(anyString(), eq(String.class)))
                .willReturn(List.of(indexer.fingerprint(CHUNKS)));

        indexer.indexOnStartup();

        verifyNoInteractions(vectorStore);
        verify(jdbcTemplate, never()).update(anyString());
        verify(jdbcTemplate, never()).update(anyString(), org.mockito.ArgumentMatchers.any(Object[].class));
    }

    @Test
    void differentFingerprintReindexesInOrder() {
        given(jdbcTemplate.queryForList(anyString(), eq(String.class)))
                .willReturn(List.of("ancienne-empreinte"));

        indexer.indexOnStartup();

        ArgumentCaptor<List<Document>> documents = ArgumentCaptor.forClass(List.class);
        InOrder order = inOrder(jdbcTemplate, vectorStore);
        order.verify(jdbcTemplate).update("DELETE FROM assistant_knowledge_chunks");
        order.verify(vectorStore).add(documents.capture());
        order.verify(jdbcTemplate).update(
                org.mockito.ArgumentMatchers.startsWith("INSERT INTO assistant_knowledge_index_state"),
                org.mockito.ArgumentMatchers.eq(indexer.fingerprint(CHUNKS)),
                org.mockito.ArgumentMatchers.eq(PROVIDER + ":" + MODEL));
        List<Document> added = documents.getValue();
        assertEquals(2, added.size());
        assertEquals("niveaux", added.get(0).getMetadata().get("docId"));
        assertEquals("Les niveaux", added.get(0).getMetadata().get("title"));
        assertEquals("Section une", added.get(0).getMetadata().get("section"));
        assertEquals("Texte un", added.get(0).getText());
    }

    @Test
    void emptyStateTriggersIndexing() {
        given(jdbcTemplate.queryForList(anyString(), eq(String.class))).willReturn(List.of());

        indexer.indexOnStartup();

        verify(vectorStore).add(anyList());
        verify(jdbcTemplate).update(
                org.mockito.ArgumentMatchers.startsWith("INSERT INTO assistant_knowledge_index_state"),
                org.mockito.ArgumentMatchers.eq(indexer.fingerprint(CHUNKS)),
                org.mockito.ArgumentMatchers.eq(PROVIDER + ":" + MODEL));
    }

    @Test
    void ollamaFailureDoesNotThrowAndKeepsStateUnchanged() {
        given(jdbcTemplate.queryForList(anyString(), eq(String.class))).willReturn(List.of());
        org.mockito.Mockito.doThrow(new IllegalStateException("Ollama injoignable"))
                .when(vectorStore).add(anyList());

        assertDoesNotThrow(indexer::indexOnStartup);

        verify(jdbcTemplate, never()).update(
                org.mockito.ArgumentMatchers.startsWith("INSERT INTO assistant_knowledge_index_state"),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void addsChunksInBatches() {
        List<KnowledgeChunk> chunks = new java.util.ArrayList<>();
        for (int index = 0; index < 25; index++) {
            chunks.add(new KnowledgeChunk("niveaux", "Les niveaux", "Section " + index, "Texte " + index));
        }
        given(loader.load()).willReturn(chunks);
        given(jdbcTemplate.queryForList(anyString(), eq(String.class))).willReturn(List.of());
        ArgumentCaptor<List<Document>> batches = ArgumentCaptor.forClass(List.class);

        indexer.indexOnStartup();

        verify(vectorStore, org.mockito.Mockito.times(3)).add(batches.capture());
        assertEquals(List.of(10, 10, 5), batches.getAllValues().stream().map(List::size).toList());
    }

    @Test
    void disabledIndexerDoesNothing() {
        properties.setEnabled(false);

        indexer.indexOnStartup();

        verifyNoInteractions(loader, vectorStore, jdbcTemplate);
    }

    @Test
    void fingerprintChangesWithModelAndContent() {
        String fingerprint = indexer.fingerprint(CHUNKS);
        KnowledgeIndexer otherModel = new KnowledgeIndexer(
                properties, loader, vectorStore, jdbcTemplate, new EmbeddingDescriptor(PROVIDER, "autre-modele"));
        List<KnowledgeChunk> changedChunks = List.of(
                new KnowledgeChunk("niveaux", "Les niveaux", "Section une", "Texte modifié"));

        assertNotEquals(fingerprint, otherModel.fingerprint(CHUNKS));
        assertNotEquals(fingerprint, indexer.fingerprint(changedChunks));
        assertEquals(64, fingerprint.length());
    }

    @Test
    void fingerprintChangesWithEmbeddingProvider() {
        KnowledgeIndexer otherProvider = new KnowledgeIndexer(
                properties, loader, vectorStore, jdbcTemplate, new EmbeddingDescriptor("gemini", MODEL));

        assertNotEquals(indexer.fingerprint(CHUNKS), otherProvider.fingerprint(CHUNKS));
    }
}
