package com.interview.simulator.assistant.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

@Component
public class AssistantReplyGuard {

    static final String CODE_BLOCK_REFUSAL = "Je réponds uniquement aux questions sur InterviewLab : je ne peux pas écrire de code pour toi. Tu peux t'entraîner en lançant une simulation.";

    private static final Logger log = LoggerFactory.getLogger(AssistantReplyGuard.class);
    private static final Pattern THINK_BLOCK = Pattern.compile("<think>.*?</think>", Pattern.DOTALL);
    private static final Pattern BOLD_ASTERISKS = Pattern.compile("\\*\\*(.+?)\\*\\*", Pattern.DOTALL);
    private static final Pattern BOLD_UNDERSCORES = Pattern.compile("__(.+?)__", Pattern.DOTALL);
    private static final Pattern INLINE_CODE = Pattern.compile("`([^`\\s]+)`");
    private static final Pattern HEADING = Pattern.compile("(?m)^#{1,6}\\s+");
    private static final Pattern BULLET = Pattern.compile("(?m)^[-*]\\s+");

    public String clean(String rawReply) {
        if (rawReply == null) {
            return "";
        }
        String reply = THINK_BLOCK.matcher(rawReply).replaceAll("");
        if (reply.contains("```")) {
            log.info("Assistant reply replaced by guard: code block");
            return CODE_BLOCK_REFUSAL;
        }
        reply = BOLD_ASTERISKS.matcher(reply).replaceAll("$1");
        reply = BOLD_UNDERSCORES.matcher(reply).replaceAll("$1");
        reply = INLINE_CODE.matcher(reply).replaceAll("$1");
        reply = HEADING.matcher(reply).replaceAll("");
        reply = BULLET.matcher(reply).replaceAll("");
        return reply.strip();
    }
}
