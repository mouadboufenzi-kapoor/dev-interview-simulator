package com.interview.simulator.assistant.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class AssistantReplyGuard {

    static final String CODE_BLOCK_REFUSAL = "Je réponds uniquement aux questions sur InterviewLab : je ne peux pas écrire de code pour toi. Tu peux t'entraîner en lançant une simulation.";
    static final String FRENCH_ONLY_REFUSAL = "Je réponds uniquement en français, et seulement aux questions sur InterviewLab. Pose-moi ta question en français !";

    private static final Logger log = LoggerFactory.getLogger(AssistantReplyGuard.class);
    private static final Pattern THINK_BLOCK = Pattern.compile("\u003cthink\u003e.*?\u003c/think\u003e", Pattern.DOTALL);
    private static final Pattern BOLD_ASTERISKS = Pattern.compile("\\*\\*(.+?)\\*\\*", Pattern.DOTALL);
    private static final Pattern BOLD_UNDERSCORES = Pattern.compile("__(.+?)__", Pattern.DOTALL);
    private static final Pattern INLINE_CODE = Pattern.compile("`([^`\\s]+)`");
    private static final Pattern HEADING = Pattern.compile("(?m)^#{1,6}\\s+");
    private static final Pattern BULLET = Pattern.compile("(?m)^[-*]\\s+");
    private static final Pattern WORD = Pattern.compile("[\\p{L}]+");
    private static final int MIN_ENGLISH_WORDS = 3;

    private static final Set<String> ENGLISH_STOP_WORDS = Set.of(
            "the", "is", "are", "was", "were", "be", "been", "have", "has", "had",
            "do", "does", "did", "will", "would", "can", "could", "should", "may", "might",
            "must", "this", "that", "these", "those", "you", "your", "yours", "it", "its",
            "we", "our", "they", "them", "their", "not", "no", "yes", "and", "or",
            "but", "for", "with", "from", "about", "what", "which", "who", "whom", "how",
            "why", "when", "where", "please", "try", "again", "hello", "thanks", "thank", "sorry",
            "here", "there", "my", "his", "her", "him", "she", "he", "am", "so",
            "if", "then", "than", "also", "just", "only", "all", "any", "some", "more",
            "most", "very", "into", "over", "after", "before", "because", "while", "need", "help",
            "want", "know", "let", "make", "get", "use", "using", "sure", "okay", "ok");

    private static final Set<String> FRENCH_STOP_WORDS = Set.of(
            "le", "la", "les", "un", "une", "des", "de", "du", "et", "est",
            "sont", "es", "suis", "ai", "avons", "avez", "ont", "je", "tu", "il",
            "elle", "nous", "vous", "ils", "elles", "ce", "cette", "ces", "que", "qui",
            "quoi", "pourquoi", "quand", "ou", "pour", "avec", "sans", "sur", "dans", "par",
            "pas", "ne", "plus", "mais", "oui", "non", "bonjour", "merci", "peux", "peut",
            "pouvez", "peuvent", "réponds", "reponds", "réponse", "reponse", "aider", "ta", "tes", "mon",
            "ma", "mes", "sa", "ses", "entre", "aussi", "très", "tres", "tout", "tous",
            "faire", "fait", "être", "etre", "avoir", "aux", "se", "leur", "leurs", "lui",
            "moi", "toi", "ici", "ceci", "cela", "celui", "celle", "donc", "alors", "bien");

    public GuardedReply clean(String rawReply) {
        if (rawReply == null) {
            return new GuardedReply("", GuardStatus.PASSED);
        }
        String reply = THINK_BLOCK.matcher(rawReply).replaceAll("");
        if (reply.contains("```")) {
            log.info("Assistant reply replaced by guard: code block");
            return new GuardedReply(CODE_BLOCK_REFUSAL, GuardStatus.CODE);
        }
        reply = BOLD_ASTERISKS.matcher(reply).replaceAll("$1");
        reply = BOLD_UNDERSCORES.matcher(reply).replaceAll("$1");
        reply = INLINE_CODE.matcher(reply).replaceAll("$1");
        reply = HEADING.matcher(reply).replaceAll("");
        reply = BULLET.matcher(reply).replaceAll("");
        return enforceFrench(reply.strip());
    }

    private GuardedReply enforceFrench(String reply) {
        int englishWords = countStopWords(reply, ENGLISH_STOP_WORDS);
        int frenchWords = countStopWords(reply, FRENCH_STOP_WORDS);
        if (englishWords >= MIN_ENGLISH_WORDS && englishWords > frenchWords) {
            log.info("Assistant reply replaced by guard: english language");
            return new GuardedReply(FRENCH_ONLY_REFUSAL, GuardStatus.LANGUAGE);
        }
        return new GuardedReply(reply, GuardStatus.PASSED);
    }

    public enum GuardStatus {
        PASSED,
        CODE,
        LANGUAGE
    }

    public record GuardedReply(String text, GuardStatus status) {
    }

    private int countStopWords(String text, Set<String> stopWords) {
        Matcher matcher = WORD.matcher(text.toLowerCase(Locale.ROOT));
        int count = 0;
        while (matcher.find()) {
            if (stopWords.contains(matcher.group())) {
                count++;
            }
        }
        return count;
    }
}
