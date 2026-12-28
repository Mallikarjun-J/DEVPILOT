package devPilot.backend.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import tools.jackson.databind.json.JsonMapper;

import devPilot.backend.dto.CitationDto;
import devPilot.backend.entity.ChatMessage;
import devPilot.backend.entity.ChatSession;
import devPilot.backend.entity.IndexStatus;
import devPilot.backend.entity.MessageRole;
import devPilot.backend.entity.Repository;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.repository.ChatMessageRepository;
import devPilot.backend.repository.ChatSessionRepository;
import devPilot.backend.services.ai.ChatPromptBuilder;
import devPilot.backend.services.ai.ChatStreamHandler;
import devPilot.backend.services.ai.CitationMapper;
import devPilot.backend.services.ai.CodeContextRetriever;
import devPilot.backend.services.ai.RagSettings;
import devPilot.backend.services.ai.RetrievedContext;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    private ChatSessionRepository chatSessionRepository;

    @Mock
    private ChatMessageRepository chatMessageRepository;

    @Mock
    private RepoService repoService;

    @Mock
    private CodeContextRetriever codeContextRetriever;

    @Mock
    private ChatStreamHandler chatStreamHandler;

    private ChatService chatService;

    @BeforeEach
    void setUp() {
        CitationMapper citationMapper = new CitationMapper(JsonMapper.builder().build());
        ChatPromptBuilder promptBuilder = new ChatPromptBuilder();
        chatService = new ChatService(
                chatSessionRepository,
                chatMessageRepository,
                repoService,
                codeContextRetriever,
                promptBuilder,
                chatStreamHandler,
                citationMapper);
    }

    @Test
    void derivesCleanBoundedSessionTitles() {
        assertEquals("New chat", ChatService.deriveTitle(null));
        assertEquals("New chat", ChatService.deriveTitle("  \n\t "));
        assertEquals("How does cancelIndexing work?", ChatService.deriveTitle("  How does\n   cancelIndexing   work? "));

        String longPrompt = "Explain in detail how the hybrid pgvector and PostgreSQL full text search ranker works across files";
        String derived = ChatService.deriveTitle(longPrompt);
        assertTrue(derived.length() <= RagSettings.MAX_SESSION_TITLE_LENGTH);
        assertTrue(derived.endsWith("…"));
    }

    @Test
    void trimsHistoryFromNewestBackwardsAndReversesToChronologicalOrder() {
        ChatMessage newest = msg(MessageRole.ASSISTANT, "12345");
        ChatMessage middle = msg(MessageRole.USER, "12345");
        ChatMessage oldest = msg(MessageRole.USER, "12345");

        List<ChatMessage> trimmed = ChatService.trimHistoryToBudget(List.of(newest, middle, oldest), 10);

        assertEquals(List.of(middle, newest), trimmed);
    }

    @Test
    void buildsFollowUpRetrievalQueryOnlyForShortReferentialPrompts() {
        List<ChatMessage> history = List.of(
                msg(MessageRole.USER, "Where is cancelIndexing implemented?"),
                msg(MessageRole.ASSISTANT, "In IndexingService.java."));

        assertEquals("Where is cancelIndexing implemented?\nWhat race condition does it have?",
                ChatService.buildRetrievalQuery(history, "What race condition does it have?"));
        assertEquals("Explain SecurityConfig session cookies",
                ChatService.buildRetrievalQuery(history, "Explain SecurityConfig session cookies"));
        assertEquals("How does it work?",
                ChatService.buildRetrievalQuery(List.of(), "How does it work?"));
    }

    @Test
    void deletesMessagesBeforeOwnedSessionAndRejectsForeignSession() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        ChatSession session = ChatSession.builder()
                .id(sessionId)
                .userId(userId)
                .repositoryId(UUID.randomUUID())
                .title("Demo")
                .build();

        when(chatSessionRepository.findByIdAndUserId(sessionId, userId)).thenReturn(Optional.of(session));

        chatService.deleteSession(userId, sessionId);

        InOrder order = inOrder(chatMessageRepository, chatSessionRepository);
        order.verify(chatMessageRepository).deleteBySessionId(sessionId);
        order.verify(chatSessionRepository).delete(session);

        UUID otherUser = UUID.randomUUID();
        when(chatSessionRepository.findByIdAndUserId(sessionId, otherUser)).thenReturn(Optional.empty());
        assertThrows(NotFoundException.class, () -> chatService.deleteSession(otherUser, sessionId));
    }

    @Test
    void autoTitlesPlaceholderSessionOnFirstTurnAndPassesHistoryOnFollowUp() {
        UUID userId = UUID.randomUUID();
        UUID repoId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        ChatSession session = ChatSession.builder()
                .id(sessionId)
                .userId(userId)
                .repositoryId(repoId)
                .title("New chat")
                .createdAt(Instant.now())
                .build();
        Repository repo = Repository.builder()
                .id(repoId)
                .fullName("acme/devpilot")
                .indexStatus(IndexStatus.READY)
                .build();

        when(chatSessionRepository.findByIdAndUserId(sessionId, userId)).thenReturn(Optional.of(session));
        when(repoService.requireOwned(repoId, userId)).thenReturn(repo);
        when(chatMessageRepository.findBySessionIdOrderByCreatedAtDesc(eq(sessionId), any(Pageable.class)))
                .thenReturn(List.of());
        when(chatMessageRepository.save(any(ChatMessage.class))).thenAnswer(inv -> {
            ChatMessage m = inv.getArgument(0);
            m.setId(UUID.randomUUID());
            m.setCreatedAt(Instant.now());
            return m;
        });
        when(codeContextRetriever.retrieve(eq(repoId), any(String.class)))
                .thenReturn(new RetrievedContext(List.of(new CitationDto("src/A.java", 1, 5, "java")), "code"));
        when(chatStreamHandler.stream(eq(sessionId), any(), any(), any(), any()))
                .thenReturn(new SseEmitter());

        chatService.streamReply(userId, sessionId, "Where is token encryption configured?");

        assertEquals("Where is token encryption configured?", session.getTitle());
        verify(chatSessionRepository).save(session);

        // Follow-up turn must include prior history and NOT overwrite the session title.
        ChatMessage prevUser = msg(MessageRole.USER, "Where is token encryption configured?");
        when(chatMessageRepository.findBySessionIdOrderByCreatedAtDesc(eq(sessionId), any(Pageable.class)))
                .thenReturn(List.of(prevUser));

        chatService.streamReply(userId, sessionId, "Which cipher does it use?");

        ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatStreamHandler, org.mockito.Mockito.times(2))
                .stream(eq(sessionId), any(), any(), any(), userPromptCaptor.capture());
        assertTrue(userPromptCaptor.getAllValues().get(1).contains("<conversation_history>"));
        assertTrue(userPromptCaptor.getAllValues().get(1).contains("User: Where is token encryption configured?"));
        verify(chatSessionRepository).save(session);
        verify(chatMessageRepository, never()).deleteBySessionId(any());
    }

    private static ChatMessage msg(MessageRole role, String content) {
        return ChatMessage.builder()
                .id(UUID.randomUUID())
                .role(role)
                .content(content)
                .createdAt(Instant.now())
                .build();
    }
}
