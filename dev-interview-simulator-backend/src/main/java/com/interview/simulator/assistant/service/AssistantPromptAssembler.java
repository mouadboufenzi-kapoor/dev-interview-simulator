package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.rag.KnowledgeHit;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

@Component
public class AssistantPromptAssembler {

    static final String EMPTY_CONTEXT = "(aucune documentation trouvée)";

    public String assemble(String systemPrompt, List<KnowledgeHit> hits) {
        StringBuilder prompt = new StringBuilder(systemPrompt.stripTrailing());
        prompt.append("\n\n<contexte>\n");
        if (hits.isEmpty()) {
            prompt.append(EMPTY_CONTEXT);
        } else {
            prompt.append(formatHits(hits));
        }
        prompt.append("\n</contexte>");
        return prompt.toString();
    }

    private String formatHits(List<KnowledgeHit> hits) {
        return hits.stream()
                .map(hit -> "[" + hit.docId() + " › " + hit.section() + "]\n" + hit.text())
                .collect(Collectors.joining("\n\n"));
    }
}
