package com.interview.simulator.assistant.rag;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class KnowledgeCorpusLoader {

    private static final String CORPUS_PATTERN = "classpath*:knowledge/*.md";
    private static final Pattern FRONT_MATTER =
            Pattern.compile("\\A---\\s*\\R(.*?)\\R---\\s*\\R?(.*)\\z", Pattern.DOTALL);
    private static final String SECTION_PREFIX = "## ";
    private static final String TITLE_KEY = "titre";
    private static final String ALTERNATE_TITLE_KEY = "title";

    private final Resource[] resources;

    @Autowired
    public KnowledgeCorpusLoader(ResourceLoader resourceLoader) {
        this(resolveResources(resourceLoader));
    }

    KnowledgeCorpusLoader(Resource... resources) {
        this.resources = resources;
    }

    public List<KnowledgeChunk> load() {
        return Arrays.stream(resources)
                .sorted(Comparator.comparing(this::filename))
                .flatMap(resource -> loadResource(resource).stream())
                .toList();
    }

    private static Resource[] resolveResources(ResourceLoader resourceLoader) {
        try {
            return new org.springframework.core.io.support.PathMatchingResourcePatternResolver(resourceLoader)
                    .getResources(CORPUS_PATTERN);
        } catch (IOException exception) {
            throw new IllegalStateException("Impossible de lire la documentation de l'assistant.", exception);
        }
    }

    private List<KnowledgeChunk> loadResource(Resource resource) {
        String filename = filename(resource);
        String raw = read(resource, filename);
        ParsedDocument document = parse(raw, filename);
        return splitSections(document.body()).stream()
                .map(section -> new KnowledgeChunk(
                        document.id(),
                        document.title(),
                        section.title(),
                        embeddedText(document, section)))
                .toList();
    }

    private String filename(Resource resource) {
        String filename = resource.getFilename();
        return filename == null ? resource.getDescription() : filename;
    }

    private String read(Resource resource, String filename) {
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Impossible de lire la fiche " + filename + ".", exception);
        }
    }

    private ParsedDocument parse(String raw, String filename) {
        Matcher matcher = FRONT_MATTER.matcher(raw);
        if (!matcher.matches()) {
            throw invalidHeader(filename, "en-tête YAML absent");
        }
        Map<String, Object> header = parseHeader(matcher.group(1), filename);
        return new ParsedDocument(
                requiredString(header, "id", filename),
                title(header, filename),
                questions(header, filename),
                matcher.group(2).strip());
    }

    private Map<String, Object> parseHeader(String yaml, String filename) {
        try {
            Object loaded = new Yaml().load(yaml);
            if (loaded instanceof Map<?, ?> map) {
                return castMap(map);
            }
            throw invalidHeader(filename, "en-tête YAML illisible");
        } catch (YAMLException exception) {
            throw new IllegalStateException("En-tête YAML invalide dans la fiche " + filename + ".", exception);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> castMap(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }

    private String requiredString(Map<String, Object> header, String key, String filename) {
        Object value = header.get(key);
        if (value instanceof String text && !text.isBlank()) {
            return text.strip();
        }
        throw invalidHeader(filename, "champ " + key + " absent");
    }

    private String title(Map<String, Object> header, String filename) {
        if (header.get(TITLE_KEY) != null) {
            return requiredString(header, TITLE_KEY, filename);
        }
        return requiredString(header, ALTERNATE_TITLE_KEY, filename);
    }

    private List<String> questions(Map<String, Object> header, String filename) {
        Object value = header.get("questions");
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            throw invalidHeader(filename, "champ questions absent");
        }
        List<String> questions = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof String question) || question.isBlank()) {
                throw invalidHeader(filename, "question invalide");
            }
            questions.add(question.strip());
        }
        return List.copyOf(questions);
    }

    private IllegalStateException invalidHeader(String filename, String reason) {
        return new IllegalStateException("En-tête YAML invalide dans la fiche " + filename + " : " + reason + ".");
    }

    private List<Section> splitSections(String body) {
        List<Section> sections = new ArrayList<>();
        String currentTitle = null;
        StringBuilder currentText = new StringBuilder();
        for (String line : body.split("\\R", -1)) {
            if (line.startsWith(SECTION_PREFIX)) {
                addSection(sections, currentTitle, currentText.toString());
                currentTitle = line.substring(SECTION_PREFIX.length()).strip();
                currentText.setLength(0);
            } else if (currentTitle != null) {
                currentText.append(line).append('\n');
            }
        }
        addSection(sections, currentTitle, currentText.toString());
        return sections;
    }

    private void addSection(List<Section> sections, String title, String text) {
        if (title == null || text.isBlank()) {
            return;
        }
        sections.add(new Section(title, text.strip()));
    }

    private String embeddedText(ParsedDocument document, Section section) {
        return "Fiche : " + document.title()
                + "\nSection : " + section.title()
                + "\nQuestions : " + String.join(" ; ", document.questions())
                + "\n\n" + section.text();
    }

    private record ParsedDocument(String id, String title, List<String> questions, String body) {
    }

    private record Section(String title, String text) {
    }
}
