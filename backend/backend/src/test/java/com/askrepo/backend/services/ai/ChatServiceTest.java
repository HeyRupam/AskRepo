package com.askrepo.backend.services.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;

import com.askrepo.backend.entity.ChatMessage;
import com.askrepo.backend.entity.ChatSession;
import com.askrepo.backend.entity.IndexStatus;
import com.askrepo.backend.entity.Repository;
import com.askrepo.backend.exceptions.BadRequestException;
import com.askrepo.backend.exceptions.ConflictException;
import com.askrepo.backend.services.RepoService;

import reactor.core.publisher.Flux;

class ChatServiceTest {

    private final UUID userId = UUID.randomUUID();
    private final UUID repoId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private RepoService repoService;
    private ChatHistoryService historyService;
    private RetrievalService retrievalService;
    private PromptBuilder promptBuilder;
    private ChatClient chatClient;
    private ChatService chatService;

    @BeforeEach
    void setUp() {
        repoService = mock(RepoService.class);
        historyService = mock(ChatHistoryService.class);
        retrievalService = mock(RetrievalService.class);
        promptBuilder = mock(PromptBuilder.class);
        chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        chatService = new ChatService(repoService, historyService, retrievalService, promptBuilder, chatClient,
                Runnable::run);
    }

    private Repository repoWithStatus(IndexStatus status) {
        return Repository.builder().id(repoId).fullName("octo/demo").indexStatus(status).build();
    }

    @Test
    void stream_blankQuestion_throwsBadRequestBeforeTouchingAnyDependency() {
        assertThatThrownBy(() -> chatService.stream(userId, repoId, null, "   "))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Question must not be empty");

        verifyNoInteractions(repoService, historyService, retrievalService, promptBuilder, chatClient);
    }

    @Test
    void stream_repositoryNotIndexed_throwsConflictAndStartsNoChatTurn() {
        when(repoService.requiredOwned(repoId, userId)).thenReturn(repoWithStatus(IndexStatus.INDEXING));

        assertThatThrownBy(() -> chatService.stream(userId, repoId, null, "How does auth work?"))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Repository octo/demo is not indexed yet");

        verifyNoInteractions(historyService, retrievalService, chatClient);
    }

    @Test
    void stream_modelFailsMidAnswer_savesPartialAnswerMarkedAsInterrupted() {
        when(repoService.requiredOwned(repoId, userId)).thenReturn(repoWithStatus(IndexStatus.READY));
        ChatSession session = ChatSession.builder().id(sessionId).title("How does auth work?").build();
        ChatMessage userMessage = ChatMessage.builder().id(UUID.randomUUID()).build();
        when(historyService.startTurn(userId, repoId, null, "How does auth work?"))
                .thenReturn(new TurnStart(session, userMessage, List.of()));
        when(retrievalService.retrieve(eq(repoId), anyString())).thenReturn(List.of());
        when(promptBuilder.build(any(), anyList(), anyList(), anyString()))
                .thenReturn(new BuiltPrompt(List.of(), List.of(), 0, 0));
        when(chatClient.prompt(any(Prompt.class)).stream().content())
                .thenReturn(Flux.concat(Flux.just("Auth uses ", "GitHub OAuth"),
                        Flux.error(new IllegalStateException("provider down"))));

        chatService.stream(userId, repoId, null, "How does auth work?");

        ArgumentCaptor<String> saved = ArgumentCaptor.forClass(String.class);
        verify(historyService).saveAssistantMessage(eq(sessionId), saved.capture(), anyList());
        assertThat(saved.getValue()).startsWith("Auth uses GitHub OAuth").endsWith("_(response interrupted)_");
    }
}
