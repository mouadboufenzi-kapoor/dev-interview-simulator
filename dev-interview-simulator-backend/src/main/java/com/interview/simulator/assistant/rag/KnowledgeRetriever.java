package com.interview.simulator.assistant.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class KnowledgeRetriever {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeRetriever.class);
    private static final int SHORT_MESSAGE_WORD_LIMIT = 6;

    private final VectorStore vectorStore;
    private final RagProperties properties;

    public KnowledgeRetriever(VectorStore vectorStore, RagProperties properties) {
        this.vectorStore = vectorStore;
        this.properties = properties;
    }

    public List<KnowledgeHit> retrieve(String message, String previousUserMessage) {
        if (!properties.isEnabled()) {
            return List.of();
        }
        String query = buildQuery(message, previousUserMessage);
        List<Document> documents = vectorStore.similaritySearch(SearchRequest.builder()
                .query(query)
                .topK(properties.getTopK())
                .similarityThreshold(properties.getSimilarityThreshold())
                .build());
        log.debug("Morceaux retenus : {}", documents.stream()
                .map(document -> document.getId() + " (" + document.getScore() + ")")
                .toList());
        return documents.stream().map(this::toHit).toList();
    }

    String buildQuery(String message, String previousUserMessage) {
        boolean hasPrevious = previousUserMessage != null && !previousUserMessage.isBlank();
        if (hasPrevious && wordCount(message) < SHORT_MESSAGE_WORD_LIMIT) {
            return previousUserMessage + " " + message;
        }
        return message;
    }

    private int wordCount(String text) {
        String trimmed = text.trim();
        return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
    }

    private KnowledgeHit toHit(Document document) {
        return new KnowledgeHit(
                String.valueOf(document.getMetadata().get("docId")),
                String.valueOf(document.getMetadata().get("section")),
                document.getText());
    }
}
