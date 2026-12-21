import { apiClient } from './client';
import type { AssistantChatRequest, AssistantChatResponse } from '../types';

const ASSISTANT_TIMEOUT_MS = 65000;

export const sendAssistantMessage = async (
  message: string,
  conversationId?: string
): Promise<AssistantChatResponse> => {
  const request: AssistantChatRequest = conversationId
    ? { message, conversationId }
    : { message };
  const { data } = await apiClient.post<AssistantChatResponse>('/assistant/chat', request, {
    timeout: ASSISTANT_TIMEOUT_MS,
  });
  return data;
};
