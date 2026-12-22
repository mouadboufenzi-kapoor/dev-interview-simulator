package com.interview.simulator.assistant.rag;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.FileSystemResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnowledgeCorpusLoaderTest {

    private static final String VALID_DOCUMENT = """
            ---
            id: exemple
            titre: Fiche d'exemple
            questions:
              - Première question ?
              - Deuxième question ?
            ---

            ## Section une

            Texte de la première section.

            ## Section deux

            Texte de la deuxième section.
            """;

    @TempDir
    Path tempDir;

    @Test
    void parsesHeaderSectionsAndEmbeddedText() throws IOException {
        Path file = write("exemple.md", VALID_DOCUMENT);
        KnowledgeCorpusLoader loader = new KnowledgeCorpusLoader(new FileSystemResource(file));

        List<KnowledgeChunk> chunks = loader.load();

        assertEquals(2, chunks.size());
        KnowledgeChunk first = chunks.get(0);
        assertEquals("exemple", first.docId());
        assertEquals("Fiche d'exemple", first.title());
        assertEquals("Section une", first.section());
        assertEquals("Fiche : Fiche d'exemple\n"
                + "Section : Section une\n"
                + "Questions : Première question ? ; Deuxième question ?\n\n"
                + "Texte de la première section.", first.embeddedText());
        KnowledgeChunk second = chunks.get(1);
        assertEquals("Section deux", second.section());
        assertTrue(second.embeddedText().endsWith("Texte de la deuxième section."));
    }

    @Test
    void sortsFilesByName() throws IOException {
        Path second = write("b-fiche.md", VALID_DOCUMENT.replace("id: exemple", "id: b"));
        Path first = write("a-fiche.md", VALID_DOCUMENT.replace("id: exemple", "id: a"));
        KnowledgeCorpusLoader loader = new KnowledgeCorpusLoader(
                new FileSystemResource(second), new FileSystemResource(first));

        List<KnowledgeChunk> chunks = loader.load();

        assertEquals("a", chunks.get(0).docId());
        assertEquals("b", chunks.get(2).docId());
    }

    @Test
    void invalidHeaderFailsWithFilename() throws IOException {
        Path file = write("invalide.md", "Ce fichier n'a pas d'en-tête YAML.");
        KnowledgeCorpusLoader loader = new KnowledgeCorpusLoader(new FileSystemResource(file));

        IllegalStateException exception = assertThrows(IllegalStateException.class, loader::load);

        assertTrue(exception.getMessage().contains("invalide.md"));
    }

    @Test
    void missingQuestionsFailsWithFilename() throws IOException {
        Path file = write("sans-questions.md", """
                ---
                id: sans-questions
                titre: Sans questions
                ---

                ## Section

                Texte.
                """);
        KnowledgeCorpusLoader loader = new KnowledgeCorpusLoader(new FileSystemResource(file));

        IllegalStateException exception = assertThrows(IllegalStateException.class, loader::load);

        assertTrue(exception.getMessage().contains("sans-questions.md"));
    }

    private Path write(String filename, String content) throws IOException {
        Path file = tempDir.resolve(filename);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }
}
