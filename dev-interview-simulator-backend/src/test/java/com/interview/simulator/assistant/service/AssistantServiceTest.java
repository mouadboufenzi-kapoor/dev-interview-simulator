package com.interview.simulator.assistant.service;

import com.interview.simulator.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AssistantServiceTest {

    private static final Resource SYSTEM_PROMPT = new ClassPathResource("prompts/assistant-system.st");
    private static final int MAX_MESSAGE_LENGTH = 500;

    private ChatModel chatModel;
    private AssistantService service;
    private AssistantService disabledService;

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        AssistantReplyGuard replyGuard = new AssistantReplyGuard();
        service = new AssistantService(
                ChatClient.builder(chatModel), replyGuard, SYSTEM_PROMPT, true, MAX_MESSAGE_LENGTH);
        disabledService = new AssistantService(
                ChatClient.builder(chatModel), replyGuard, SYSTEM_PROMPT, false, MAX_MESSAGE_LENGTH);
    }

    @Test
    void returnsCleanedReply() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response(" \u003cthink\u003e réflexion interne\u003c/think\u003e\n  Voici une réponse courte.  "));

        String reply = service.reply("A quoi sert InterviewLab ?");

        assertEquals("Voici une réponse courte.", reply);
    }

    @Test
    void codeBlockReplyIsReplacedByStandardRefusal() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response("Voici du code :\n```python\nprint('bonjour')\n```"));

        String reply = service.reply("Écris-moi une fonction Python.");

        assertEquals(AssistantReplyGuard.CODE_BLOCK_REFUSAL, reply);
    }

    @Test
    void modelErrorReturnsServiceUnavailable() {
        given(chatModel.call(any(Prompt.class)))
                .willThrow(new IllegalStateException("Ollama injoignable"));

        ApiException exception = assertThrows(ApiException.class, () -> service.reply("Bonjour"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
    }

    @Test
    void emptyReplyReturnsServiceUnavailable() {
        given(chatModel.call(any(Prompt.class))).willReturn(response("    \u003cthink\u003eblanc\u003c/think\u003e   "));

        ApiException exception = assertThrows(ApiException.class, () -> service.reply("Bonjour"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
    }

    @Test
    void disabledAssistantReturnsServiceUnavailableWithoutModelCall() {
        ApiException exception = assertThrows(ApiException.class, () -> disabledService.reply("Bonjour"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void tooLongMessageReturnsBadRequestWithoutModelCall() {
        String longMessage = "a".repeat(MAX_MESSAGE_LENGTH + 1);

        ApiException exception = assertThrows(ApiException.class, () -> service.reply(longMessage));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(chatModel, never()).call(any(Prompt.class));
    }

    private static ChatResponse response(String content) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(content))));
    }
}
