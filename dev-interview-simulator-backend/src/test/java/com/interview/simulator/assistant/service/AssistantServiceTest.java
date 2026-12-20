package com.interview.simulator.assistant.service;

import com.interview.simulator.assistant.dto.AssistantChatResponse;
import com.interview.simulator.exception.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class AssistantServiceTest {

    private static final Resource SYSTEM_PROMPT = new ClassPathResource("prompts/assistant-system.st");
    private static final int MAX_MESSAGE_LENGTH = 500;
    private static final int WINDOW_SIZE = 10;

    private ChatModel chatModel;
    private InMemoryChatMemoryRepository repository;
    private ChatMemory memory;
    private AssistantService service;
    private AssistantService disabledService;

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        repository = new InMemoryChatMemoryRepository();
        memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(WINDOW_SIZE)
                .build();
        AssistantReplyGuard replyGuard = new AssistantReplyGuard();
        AssistantConversationResolver resolver = new AssistantConversationResolver(memory);
        service = new AssistantService(
                ChatClient.builder(chatModel), replyGuard, resolver, memory,
                SYSTEM_PROMPT, true, MAX_MESSAGE_LENGTH);
        disabledService = new AssistantService(
                ChatClient.builder(chatModel), replyGuard, resolver, memory,
                SYSTEM_PROMPT, false, MAX_MESSAGE_LENGTH);
    }

    @Test
    void firstMessageWithoutConversationIdGeneratesIdAndStoresExchange() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response(" \u003cthink\u003e réflexion interne\u003c/think\u003e\n  Voici une réponse courte.  "));

        AssistantChatResponse reply = service.reply("Bonjour", null);

        assertNotNull(reply.conversationId());
        assertEquals(reply.conversationId(), UUID.fromString(reply.conversationId()).toString());
        assertEquals("Voici une réponse courte.", reply.reply());
        List<Message> stored = memory.get(reply.conversationId());
        assertEquals(2, stored.size());
        assertEquals(MessageType.USER, stored.get(0).getMessageType());
        assertEquals("Bonjour", stored.get(0).getText());
        assertEquals(MessageType.ASSISTANT, stored.get(1).getMessageType());
        assertEquals("Voici une réponse courte.", stored.get(1).getText());
    }

    @Test
    void secondMessageWithSameConversationIdSendsHistoryToModel() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response("Première réponse"), response("Deuxième réponse"));

        AssistantChatResponse first = service.reply("Quel profil pour le cloud ?", null);
        AssistantChatResponse second = service.reply("Et pour la sécurité ?", first.conversationId());

        assertEquals(first.conversationId(), second.conversationId());
        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(2)).call(captor.capture());
        List<Message> instructions = captor.getAllValues().get(1).getInstructions();
        assertEquals(4, instructions.size());
        assertEquals(MessageType.SYSTEM, instructions.get(0).getMessageType());
        assertEquals(MessageType.USER, instructions.get(1).getMessageType());
        assertEquals("Quel profil pour le cloud ?", instructions.get(1).getText());
        assertEquals(MessageType.ASSISTANT, instructions.get(2).getMessageType());
        assertEquals("Première réponse", instructions.get(2).getText());
        assertEquals(MessageType.USER, instructions.get(3).getMessageType());
        assertEquals("Et pour la sécurité ?", instructions.get(3).getText());
        assertEquals(4, memory.get(first.conversationId()).size());
    }

    @Test
    void unknownUuidGeneratesNewConversationId() {
        String unknownId = "11111111-1111-1111-1111-111111111111";
        given(chatModel.call(any(Prompt.class))).willReturn(response("Réponse"));

        AssistantChatResponse reply = service.reply("Bonjour", unknownId);

        assertNotEquals(unknownId, reply.conversationId());
        assertEquals(reply.conversationId(), UUID.fromString(reply.conversationId()).toString());
        assertTrue(memory.get(unknownId).isEmpty());
        assertEquals(2, memory.get(reply.conversationId()).size());
    }

    @Test
    void malformedConversationIdReturnsBadRequestWithoutModelCall() {
        ApiException exception = assertThrows(ApiException.class, () -> service.reply("Bonjour", "pas-un-uuid"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        assertEquals(AssistantConversationResolver.INVALID_CONVERSATION_ID_MESSAGE, exception.getMessage());
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void modelErrorStoresNothing() {
        given(chatModel.call(any(Prompt.class)))
                .willThrow(new IllegalStateException("Ollama injoignable"));

        ApiException exception = assertThrows(ApiException.class, () -> service.reply("Bonjour", null));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
        assertTrue(repository.findConversationIds().isEmpty());
    }

    @Test
    void guardReplacedReplyIsStoredCleaned() {
        given(chatModel.call(any(Prompt.class)))
                .willReturn(response("Voici du code :\n```python\nprint('bonjour')\n```"));

        AssistantChatResponse reply = service.reply("Écris-moi une fonction Python.", null);

        assertEquals(AssistantReplyGuard.CODE_BLOCK_REFUSAL, reply.reply());
        List<Message> stored = memory.get(reply.conversationId());
        assertEquals(AssistantReplyGuard.CODE_BLOCK_REFUSAL, stored.get(1).getText());
    }

    @Test
    void windowDropsOldestMessagesBeyondTen() {
        given(chatModel.call(any(Prompt.class))).willReturn(
                response("r1"), response("r2"), response("r3"), response("r4"),
                response("r5"), response("r6"), response("r7"));

        String conversationId = service.reply("q1", null).conversationId();
        for (int index = 2; index <= 6; index++) {
            conversationId = service.reply("q" + index, conversationId).conversationId();
        }
        assertEquals(10, memory.get(conversationId).size());
        service.reply("q7", conversationId);

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(7)).call(captor.capture());
        List<Message> instructions = captor.getAllValues().get(6).getInstructions();
        assertEquals(12, instructions.size());
        assertEquals(MessageType.SYSTEM, instructions.get(0).getMessageType());
        assertEquals("q2", instructions.get(1).getText());
        assertEquals("r6", instructions.get(10).getText());
        assertEquals("q7", instructions.get(11).getText());
        assertTrue(instructions.stream().noneMatch(message -> "q1".equals(message.getText())));
    }

    @Test
    void emptyReplyReturnsServiceUnavailableAndStoresNothing() {
        given(chatModel.call(any(Prompt.class))).willReturn(response("    \u003cthink\u003eblanc\u003c/think\u003e   "));

        ApiException exception = assertThrows(ApiException.class, () -> service.reply("Bonjour", null));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
        assertTrue(repository.findConversationIds().isEmpty());
    }

    @Test
    void disabledAssistantReturnsServiceUnavailableWithoutModelCall() {
        ApiException exception = assertThrows(ApiException.class, () -> disabledService.reply("Bonjour", null));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatus());
        assertEquals("L'assistant est momentanément indisponible.", exception.getMessage());
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void tooLongMessageReturnsBadRequestWithoutModelCall() {
        String longMessage = "a".repeat(MAX_MESSAGE_LENGTH + 1);

        ApiException exception = assertThrows(ApiException.class, () -> service.reply(longMessage, null));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(chatModel, never()).call(any(Prompt.class));
    }

    private static ChatResponse response(String content) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(content))));
    }
}
