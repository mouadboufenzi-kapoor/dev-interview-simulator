package com.interview.simulator.assistant.rag;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class KnowledgeRetrieverTest {

    private VectorStore vectorStore;
    private RagProperties properties;
    private KnowledgeRetriever retriever;

    @BeforeEach
    void setUp() {
        vectorStore = mock(VectorStore.class);
        properties = new RagProperties();
        given(vectorStore.similaritySearch(any(SearchRequest.class))).willReturn(List.of());
        retriever = new KnowledgeRetriever(vectorStore, properties);
    }

    @Test
    void shortMessageWithPreviousMessageUsesBoth() {
        retriever.retrieve("Et pour la cybersécurité ?", "Quels sont les profils ?");

        SearchRequest request = capturedRequest();
        assertEquals("Quels sont les profils ? Et pour la cybersécurité ?", request.getQuery());
        assertEquals(3, request.getTopK());
        assertEquals(0.55, request.getSimilarityThreshold());
    }

    @Test
    void shortMessageWithoutPreviousMessageUsesMessageOnly() {
        retriever.retrieve("Et pour la cybersécurité ?", null);

        assertEquals("Et pour la cybersécurité ?", capturedRequest().getQuery());
    }

    @Test
    void shortMessageWithBlankPreviousMessageUsesMessageOnly() {
        retriever.retrieve("Et pour la cybersécurité ?", "   ");

        assertEquals("Et pour la cybersécurité ?", capturedRequest().getQuery());
    }

    @Test
    void longMessageIgnoresPreviousMessage() {
        String message = "Peux-tu me dire comment fonctionne le test de niveau sur la plateforme ?";

        retriever.retrieve(message, "Quels sont les profils ?");

        assertEquals(message, capturedRequest().getQuery());
    }

    @Test
    void mapsDocumentsToHitsAndAppliesConfiguredSearch() {
        properties.setTopK(2);
        properties.setSimilarityThreshold(0.7);
        given(vectorStore.similaritySearch(any(SearchRequest.class)))
                .willReturn(List.of(new Document("doc-1", "Texte du morceau",
                        Map.of("docId", "niveaux", "section", "Les niveaux"))));

        List<KnowledgeHit> hits = retriever.retrieve("Quels sont les niveaux ?", null);

        SearchRequest request = capturedRequest();
        assertEquals(2, request.getTopK());
        assertEquals(0.7, request.getSimilarityThreshold());
        assertEquals(List.of(new KnowledgeHit("niveaux", "Les niveaux", "Texte du morceau")), hits);
    }

    @Test
    void disabledRetrieverReturnsEmptyWithoutSearch() {
        properties.setEnabled(false);

        List<KnowledgeHit> hits = retriever.retrieve("Quels sont les niveaux ?", null);

        assertEquals(List.of(), hits);
        verifyNoInteractions(vectorStore);
    }

    private SearchRequest capturedRequest() {
        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        return captor.getValue();
    }
}
