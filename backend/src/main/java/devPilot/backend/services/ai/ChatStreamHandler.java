package devPilot.backend.services.ai;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import devPilot.backend.dto.ChatMessageResponse;
import devPilot.backend.dto.CitationDto;
import devPilot.backend.entity.ChatMessage;
import devPilot.backend.entity.MessageRole;
import devPilot.backend.repository.ChatMessageRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

/**
 * Generation step: call Gemini via Spring AI and stream tokens to the browser over SSE.
 *
 * <p>Binds the Reactor {@link Disposable} to the {@link SseEmitter} lifecycle so client
 * disconnects, Stop clicks, errors, or timeouts immediately cancel the upstream token stream
 * and avoid persisting truncated assistant messages.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatStreamHandler {

    private final ChatModel chatModel;
    private final ChatMessageRepository chatMessageRepository;
    private final CitationMapper citationMapper;
    private final MeterRegistry meterRegistry;

    public SseEmitter stream(
            UUID sessionId,
            ChatMessageResponse savedUserMessage,
            List<CitationDto> citations,
            String systemPrompt,
            String userPrompt) {

        Flux<String> tokenStream = ChatClient.builder(chatModel)
                .build()
                .prompt()
                .system(systemPrompt)
                .user(userPrompt)
                .stream()
                .content();

        return streamTokens(sessionId, savedUserMessage, citations, tokenStream);
    }

    SseEmitter streamTokens(
            UUID sessionId,
            ChatMessageResponse savedUserMessage,
            List<CitationDto> citations,
            Flux<String> tokenStream) {
        return streamTokens(
                sessionId,
                savedUserMessage,
                citations,
                tokenStream,
                new SseEmitter(RagSettings.STREAM_TIMEOUT_MS));
    }

    SseEmitter streamTokens(
            UUID sessionId,
            ChatMessageResponse savedUserMessage,
            List<CitationDto> citations,
            Flux<String> tokenStream,
            SseEmitter emitter) {

        StringBuilder fullReply = new StringBuilder();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicBoolean terminated = new AtomicBoolean(false);
        AtomicBoolean firstTokenSeen = new AtomicBoolean(false);
        AtomicBoolean outcomeRecorded = new AtomicBoolean(false);
        AtomicReference<Disposable> subscriptionRef = new AtomicReference<>();
        Timer.Sample ttftSample = Timer.start(meterRegistry);

        emitter.onCompletion(() -> {
            if (cancelled.compareAndSet(false, true)) {
                recordOutcome(outcomeRecorded, "cancelled");
            }
            terminated.set(true);
            dispose(subscriptionRef);
        });
        emitter.onTimeout(() -> handleTimeout(emitter, sessionId, cancelled, terminated, outcomeRecorded, subscriptionRef));
        emitter.onError(err -> {
            log.debug("SSE emitter error for session {}: {}", sessionId, err.getMessage());
            cancelled.set(true);
            terminated.set(true);
            recordOutcome(outcomeRecorded, "error");
            dispose(subscriptionRef);
        });

        try {
            emitter.send(SseEmitter.event()
                    .name("user_message")
                    .data(savedUserMessage));

            if (cancelled.get()) {
                return emitter;
            }

            Disposable disposable = tokenStream.subscribe(
                    token -> appendToken(
                            emitter, sessionId, fullReply, token,
                            cancelled, terminated, firstTokenSeen, outcomeRecorded, ttftSample, subscriptionRef),
                    err -> handleStreamError(emitter, sessionId, err, cancelled, terminated, outcomeRecorded, subscriptionRef),
                    () -> completeStream(emitter, sessionId, fullReply, citations, cancelled, terminated, outcomeRecorded));

            if (!subscriptionRef.compareAndSet(null, disposable) || cancelled.get()) {
                disposable.dispose();
            }
        } catch (Exception ex) {
            cancelled.set(true);
            dispose(subscriptionRef);
            recordOutcome(outcomeRecorded, "error");
            if (terminated.compareAndSet(false, true)) {
                emitter.completeWithError(ex);
            }
        }

        return emitter;
    }

    private void appendToken(
            SseEmitter emitter,
            UUID sessionId,
            StringBuilder fullReply,
            String token,
            AtomicBoolean cancelled,
            AtomicBoolean terminated,
            AtomicBoolean firstTokenSeen,
            AtomicBoolean outcomeRecorded,
            Timer.Sample ttftSample,
            AtomicReference<Disposable> subscriptionRef) {
        if (cancelled.get() || terminated.get() || token == null || token.isEmpty()) {
            return;
        }
        if (firstTokenSeen.compareAndSet(false, true)) {
            ttftSample.stop(Timer.builder(RagMetrics.CHAT_TTFT).register(meterRegistry));
        }
        try {
            synchronized (fullReply) {
                fullReply.append(token);
            }
            emitter.send(SseEmitter.event()
                    .name("token")
                    .data(token, MediaType.APPLICATION_JSON));
        } catch (Exception ex) {
            log.debug("Client disconnected during chat stream for session {}: {}", sessionId, ex.getMessage());
            cancelled.set(true);
            recordOutcome(outcomeRecorded, "cancelled");
            dispose(subscriptionRef);
            if (terminated.compareAndSet(false, true)) {
                emitter.complete();
            }
        }
    }

    private void handleStreamError(
            SseEmitter emitter,
            UUID sessionId,
            Throwable err,
            AtomicBoolean cancelled,
            AtomicBoolean terminated,
            AtomicBoolean outcomeRecorded,
            AtomicReference<Disposable> subscriptionRef) {
        dispose(subscriptionRef);
        if (cancelled.get() || !terminated.compareAndSet(false, true)) {
            log.debug("Ignoring stream error after cancellation for session {}: {}", sessionId, err.getMessage());
            return;
        }
        log.error("Chat stream error for session {}", sessionId, err);
        cancelled.set(true);
        recordOutcome(outcomeRecorded, "error");
        emitter.completeWithError(err);
    }

    private void handleTimeout(
            SseEmitter emitter,
            UUID sessionId,
            AtomicBoolean cancelled,
            AtomicBoolean terminated,
            AtomicBoolean outcomeRecorded,
            AtomicReference<Disposable> subscriptionRef) {
        cancelled.set(true);
        dispose(subscriptionRef);
        if (terminated.compareAndSet(false, true)) {
            recordOutcome(outcomeRecorded, "timeout");
            log.warn("Chat stream timed out for session {}; upstream subscription cancelled", sessionId);
            emitter.complete();
        }
    }

    private void completeStream(
            SseEmitter emitter,
            UUID sessionId,
            StringBuilder fullReply,
            List<CitationDto> citations,
            AtomicBoolean cancelled,
            AtomicBoolean terminated,
            AtomicBoolean outcomeRecorded) {
        if (cancelled.get() || !terminated.compareAndSet(false, true)) {
            log.debug("Skipping assistant message save because stream for session {} was cancelled", sessionId);
            return;
        }

        String finalContent;
        synchronized (fullReply) {
            finalContent = fullReply.toString();
        }

        try {
            ChatMessage assistant = chatMessageRepository.save(ChatMessage.builder()
                    .sessionId(sessionId)
                    .role(MessageRole.ASSISTANT)
                    .content(finalContent)
                    .citations(citationMapper.toJson(citations))
                    .build());

            emitter.send(SseEmitter.event()
                    .name("assistant_message")
                    .data(toMessageResponse(assistant)));
            emitter.send(SseEmitter.event().name("done").data("[DONE]"));
            recordOutcome(outcomeRecorded, "completed");
            emitter.complete();
        } catch (Exception ex) {
            recordOutcome(outcomeRecorded, "error");
            log.debug("Failed to finalize chat stream for session {}: {}", sessionId, ex.getMessage());
            emitter.completeWithError(ex);
        }
    }

    private void recordOutcome(AtomicBoolean outcomeRecorded, String outcome) {
        if (outcomeRecorded.compareAndSet(false, true)) {
            meterRegistry.counter(RagMetrics.CHAT_STREAM_OUTCOMES, RagMetrics.TAG_OUTCOME, outcome).increment();
        }
    }

    private static void dispose(AtomicReference<Disposable> subscriptionRef) {
        Disposable current = subscriptionRef.getAndSet(null);
        if (current != null && !current.isDisposed()) {
            current.dispose();
        }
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
