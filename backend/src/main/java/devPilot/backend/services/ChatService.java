package devPilot.backend.services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import devPilot.backend.dto.ChatMessageResponse;
import devPilot.backend.dto.ChatSessionResponse;
import devPilot.backend.dto.CreateChatSessionRequest;
import devPilot.backend.entity.ChatMessage;
import devPilot.backend.entity.ChatSession;
import devPilot.backend.entity.IndexStatus;
import devPilot.backend.entity.MessageRole;
import devPilot.backend.entity.Repository;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.repository.ChatMessageRepository;
import devPilot.backend.repository.ChatSessionRepository;
import devPilot.backend.services.ai.ChatPromptBuilder;
import devPilot.backend.services.ai.ChatStreamHandler;
import devPilot.backend.services.ai.CitationMapper;
import devPilot.backend.services.ai.CodeContextRetriever;
import devPilot.backend.services.ai.RagSettings;
import lombok.RequiredArgsConstructor;

/**
 * Chat sessions and the RAG chat pipeline entry point.
 *
 * <p>{@link #streamReply} orchestrates the full flow:
 * validate -> load bounded history -> save user message (and auto-title first turn)
 * -> retrieve code context -> build delimited prompts -> stream Gemini reply.
 */
@Service
@RequiredArgsConstructor
public class ChatService {

    private static final String DEFAULT_TITLE = "New chat";
    private static final int MAX_FOLLOW_UP_WORDS = 12;
    private static final int MAX_PREV_QUERY_CHARS = 240;
    private static final Pattern FOLLOW_UP_REFERENCE = Pattern.compile(
            "\\b(it|its|that|this|those|these|they|them|their|same|above|previous|more|there)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTROL_OR_WHITESPACE = Pattern.compile("[\\p{Cntrl}\\s]+");

    private final ChatSessionRepository chatSessionRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final RepoService repoService;
    private final CodeContextRetriever codeContextRetriever;
    private final ChatPromptBuilder chatPromptBuilder;
    private final ChatStreamHandler chatStreamHandler;
    private final CitationMapper citationMapper;

    @Transactional
    public ChatSessionResponse createSession(UUID userId, CreateChatSessionRequest request) {
        Repository repo = repoService.requireOwned(request.repositoryId(), userId);
        if (repo.getIndexStatus() != IndexStatus.READY) {
            throw new BadRequestException("Repository must be indexed before chatting");
        }

        String title = request.title() != null && !request.title().isBlank()
                ? request.title().trim()
                : defaultRepoTitle(repo);

        ChatSession session = ChatSession.builder()
                .userId(userId)
                .repositoryId(repo.getId())
                .title(title)
                .build();
        session = chatSessionRepository.save(session);
        return toSessionResponse(session);
    }

    @Transactional(readOnly = true)
    public List<ChatSessionResponse> listSessions(UUID userId, UUID repositoryId) {
        repoService.requireOwned(repositoryId, userId);
        return chatSessionRepository
                .findByUserIdAndRepositoryIdOrderByCreatedAtDesc(userId, repositoryId)
                .stream()
                .map(this::toSessionResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ChatMessageResponse> getMessages(UUID userId, UUID sessionId) {
        ChatSession session = requireSession(userId, sessionId);
        return chatMessageRepository.findBySessionIdOrderByCreatedAtAsc(session.getId()).stream()
                .map(this::toMessageResponse)
                .toList();
    }

    @Transactional
    public void deleteSession(UUID userId, UUID sessionId) {
        ChatSession session = requireSession(userId, sessionId);
        chatMessageRepository.deleteBySessionId(session.getId());
        chatSessionRepository.delete(session);
    }

    @Transactional(readOnly = true)
    public ChatSession requireSession(UUID userId, UUID sessionId) {
        return chatSessionRepository.findByIdAndUserId(sessionId, userId)
                .orElseThrow(() -> new NotFoundException("Chat session not found"));
    }

    public SseEmitter streamReply(UUID userId, UUID sessionId, String userContent) {
        // 1. Ensure the session exists and the repo is indexed
        ChatSession session = requireSession(userId, sessionId);
        Repository repo = repoService.requireOwned(session.getRepositoryId(), userId);
        if (repo.getIndexStatus() != IndexStatus.READY) {
            throw new BadRequestException("Repository is not ready for chat");
        }

        // 2. Load bounded prior conversation history before persisting the current message
        List<ChatMessage> recentHistory = loadRecentHistory(session.getId());

        // 3. Persist the user's message
        ChatMessage userMessage = chatMessageRepository.save(ChatMessage.builder()
                .sessionId(session.getId())
                .role(MessageRole.USER)
                .content(userContent)
                .build());

        // 4. Auto-title placeholder sessions on the first user turn
        if (recentHistory.isEmpty() && isPlaceholderTitle(session.getTitle(), repo)) {
            String generatedTitle = deriveTitle(userContent);
            if (!generatedTitle.equals(session.getTitle())) {
                session.setTitle(generatedTitle);
                chatSessionRepository.save(session);
            }
        }

        // 5. Hybrid RAG retrieval (with lightweight follow-up query grounding when referential)
        String retrievalQuery = buildRetrievalQuery(recentHistory, userContent);
        var retrievedContext = codeContextRetriever.retrieve(repo.getId(), retrievalQuery);

        // 6. Build delimited prompts with bounded history + untrusted code framing
        String systemPrompt = chatPromptBuilder.systemPrompt(repo.getFullName());
        String userPrompt = chatPromptBuilder.userPrompt(
                retrievedContext.contextText(),
                recentHistory,
                userContent);

        // 7. Stream Gemini response to the client (SSE, bound to Reactor Disposable)
        return chatStreamHandler.stream(
                session.getId(),
                toMessageResponse(userMessage),
                retrievedContext.citations(),
                systemPrompt,
                userPrompt);
    }

    List<ChatMessage> loadRecentHistory(UUID sessionId) {
        List<ChatMessage> newestFirst = chatMessageRepository.findBySessionIdOrderByCreatedAtDesc(
                sessionId,
                PageRequest.of(0, RagSettings.HISTORY_MAX_MESSAGES));
        return trimHistoryToBudget(newestFirst, RagSettings.HISTORY_MAX_CHARS);
    }

    static List<ChatMessage> trimHistoryToBudget(List<ChatMessage> newestFirst, int maxChars) {
        if (newestFirst == null || newestFirst.isEmpty() || maxChars <= 0) {
            return List.of();
        }

        List<ChatMessage> selected = new ArrayList<>();
        int usedChars = 0;

        for (ChatMessage message : newestFirst) {
            if (message == null || message.getContent() == null || message.getContent().isBlank()) {
                continue;
            }
            int len = message.getContent().length();
            if (usedChars + len > maxChars) {
                break;
            }
            selected.add(message);
            usedChars += len;
        }

        Collections.reverse(selected);
        return selected;
    }

    static String buildRetrievalQuery(List<ChatMessage> history, String currentQuestion) {
        if (currentQuestion == null || currentQuestion.isBlank() || history == null || history.isEmpty()) {
            return currentQuestion;
        }
        String trimmed = currentQuestion.trim();
        int wordCount = trimmed.split("\\s+").length;
        if (wordCount > MAX_FOLLOW_UP_WORDS || !FOLLOW_UP_REFERENCE.matcher(trimmed).find()) {
            return trimmed;
        }

        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage message = history.get(i);
            if (message != null && message.getRole() == MessageRole.USER
                    && message.getContent() != null && !message.getContent().isBlank()) {
                String prev = message.getContent().trim();
                if (prev.length() > MAX_PREV_QUERY_CHARS) {
                    prev = prev.substring(0, MAX_PREV_QUERY_CHARS);
                }
                return prev + "\n" + trimmed;
            }
        }
        return trimmed;
    }

    static String deriveTitle(String userContent) {
        if (userContent == null) {
            return DEFAULT_TITLE;
        }
        String normalized = CONTROL_OR_WHITESPACE.matcher(userContent).replaceAll(" ").trim();
        if (normalized.isEmpty()) {
            return DEFAULT_TITLE;
        }
        if (normalized.length() <= RagSettings.MAX_SESSION_TITLE_LENGTH) {
            return normalized;
        }
        int cutLimit = RagSettings.MAX_SESSION_TITLE_LENGTH - 1;
        int lastSpace = normalized.lastIndexOf(' ', cutLimit);
        int cut = lastSpace >= cutLimit / 2 ? lastSpace : cutLimit;
        return normalized.substring(0, cut).trim() + "…";
    }

    private static boolean isPlaceholderTitle(String title, Repository repo) {
        if (title == null || title.isBlank()) {
            return true;
        }
        String trimmed = title.trim();
        return DEFAULT_TITLE.equalsIgnoreCase(trimmed)
                || defaultRepoTitle(repo).equalsIgnoreCase(trimmed);
    }

    private static String defaultRepoTitle(Repository repo) {
        return "Chat with " + repo.getFullName();
    }

    private ChatSessionResponse toSessionResponse(ChatSession session) {
        return new ChatSessionResponse(
                session.getId(),
                session.getRepositoryId(),
                session.getTitle(),
                session.getCreatedAt());
    }

    private ChatMessageResponse toMessageResponse(ChatMessage message) {
        return new ChatMessageResponse(
                message.getId(),
                message.getRole(),
                message.getContent(),
                citationMapper.fromJson(message.getCitations()),
                message.getCreatedAt());
    }
}
