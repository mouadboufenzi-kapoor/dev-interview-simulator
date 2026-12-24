package com.interview.simulator.assistant.chat;

public final class ThinkBlockStreamFilter {

    private static final String OPENING_TAG = "\u003cthink\u003e";
    private static final String CLOSING_TAG = "\u003c/think\u003e";

    private final StringBuilder pending = new StringBuilder();
    private boolean insideThinking;

    public String accept(String chunk) {
        pending.append(chunk);
        StringBuilder visible = new StringBuilder();
        String tag = currentTag();
        int index = pending.indexOf(tag);
        while (index >= 0) {
            keepVisible(visible, index);
            pending.delete(0, index + tag.length());
            insideThinking = !insideThinking;
            tag = currentTag();
            index = pending.indexOf(tag);
        }
        int consumed = pending.length() - partialTagLength(tag);
        keepVisible(visible, consumed);
        pending.delete(0, consumed);
        return visible.toString();
    }

    private String currentTag() {
        return insideThinking ? CLOSING_TAG : OPENING_TAG;
    }

    private void keepVisible(StringBuilder visible, int end) {
        if (!insideThinking) {
            visible.append(pending, 0, end);
        }
    }

    private int partialTagLength(String tag) {
        int longest = Math.min(tag.length() - 1, pending.length());
        for (int length = longest; length > 0; length--) {
            if (tag.startsWith(pending.substring(pending.length() - length))) {
                return length;
            }
        }
        return 0;
    }
}
