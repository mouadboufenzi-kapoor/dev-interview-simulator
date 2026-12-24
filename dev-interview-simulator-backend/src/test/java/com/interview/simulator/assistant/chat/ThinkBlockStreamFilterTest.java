package com.interview.simulator.assistant.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ThinkBlockStreamFilterTest {

    @Test
    void textWithoutThinkingIsKept() {
        ThinkBlockStreamFilter filter = new ThinkBlockStreamFilter();

        assertEquals("Bonjour ", filter.accept("Bonjour "));
        assertEquals("à toi", filter.accept("à toi"));
    }

    @Test
    void thinkingBlockInsideOneChunkIsRemoved() {
        ThinkBlockStreamFilter filter = new ThinkBlockStreamFilter();

        assertEquals("Avant après", filter.accept("Avant \u003cthink\u003ecaché\u003c/think\u003eaprès"));
    }

    @Test
    void tagsSplitAcrossChunksAreRemoved() {
        ThinkBlockStreamFilter filter = new ThinkBlockStreamFilter();

        assertEquals("Salut ", filter.accept("Salut \u003cthi"));
        assertEquals("", filter.accept("nk\u003eréflexion \u003c/th"));
        assertEquals("", filter.accept("ink"));
        assertEquals("toi", filter.accept("\u003etoi"));
    }

    @Test
    void lessThanSignThatIsNotATagIsKept() {
        ThinkBlockStreamFilter filter = new ThinkBlockStreamFilter();

        assertEquals("a ", filter.accept("a \u003c"));
        assertEquals("\u003c b", filter.accept(" b"));
    }
}
