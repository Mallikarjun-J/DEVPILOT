package devPilot.backend.services.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import tools.jackson.databind.json.JsonMapper;

import devPilot.backend.dto.ChatMessageResponse;
import devPilot.backend.dto.CitationDto;
import devPilot.backend.entity.ChatMessage;
import devPilot.backend.entity.MessageRole;
import devPilot.backend.repository.ChatMessageRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

@ExtendWith(MockitoExtension.class)
class ChatStreamHandlerTest {

    @Mock
    private ChatModel chatModel;

    @Mock
    private ChatMessageRepository chatMessageRepository;

    private SimpleMeterRegistry meterRegistry;
    private ChatStreamHandler handler;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        CitationMapper citationMapper = new CitationMapper(JsonMapper.builder().build());
        handler = new ChatStreamHandler(chatModel, chatMessageRepository, citationMapper, meterRegistry);
    }

    @Test
    void persistsFullAssistantMessageAndCompletesOnNormalStream() {
        UUID sessionId = UUID.randomUUID();
        ChatMessage saved = ChatMessage.builder()
                .id(UUID.randomUUID())
                .sessionId(sessionId)
                .role(MessageRole.ASSISTANT)
                .content("Hello world")
                .citations("[]")
                .createdAt(Instant.now())
                .build();
        when(chatMessageRepository.save(any(ChatMessage.class))).thenReturn(saved);

        CapturingSseEmitter emitter = new CapturingSseEmitter();
        List<CitationDto> citations = List.of(new CitationDto("src/App.java", 1, 10, "java"));

        handler.streamTokens(
                sessionId,
                userMessageResponse("Hi"),
                citations,
                Flux.just("Hello ", "world"),
                emitter);

        verify(chatMessageRepository).save(any(ChatMessage.class));
        assertEquals(1, emitter.completeCalls.get());
        // user_message + 2 tokens + assistant_message + done
        assertEquals(5, emitter.sendCalls.get());
        assertEquals(1L, meterRegistry.get(RagMetrics.CHAT_TTFT).timer().count());
        assertEquals(1.0, meterRegistry.get(RagMetrics.CHAT_STREAM_OUTCOMES)
                .tag(RagMetrics.TAG_OUTCOME, "completed").counter().count(), 1e-9);
    }

    @Test
    void cancelsUpstreamSubscriptionAndSkipsSaveWhenClientClosesMidStream() {
        UUID sessionId = UUID.randomUUID();
        CapturingSseEmitter emitter = new CapturingSseEmitter();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        Sinks.Many<String> sink = Sinks.many().unicast().onBackpressureBuffer();

        Flux<String> stream = sink.asFlux().doOnCancel(() -> cancelled.set(true));

        handler.streamTokens(sessionId, userMessageResponse("Explain auth"), List.of(), stream, emitter);
        sink.tryEmitNext("Partial ");

        assertNotNull(emitter.onCompletionCallback.get());
        emitter.onCompletionCallback.get().run();

        assertTrue(cancelled.get(), "Expected upstream Reactor subscription to be disposed on emitter completion");

        sink.tryEmitNext("ignored");
        sink.tryEmitComplete();

        verify(chatMessageRepository, never()).save(any(ChatMessage.class));
    }

    @Test
    void cancelsUpstreamSubscriptionOnTimeout() {
        UUID sessionId = UUID.randomUUID();
        CapturingSseEmitter emitter = new CapturingSseEmitter();
        AtomicBoolean cancelled = new AtomicBoolean(false);
        Sinks.Many<String> sink = Sinks.many().unicast().onBackpressureBuffer();

        handler.streamTokens(
                sessionId,
                userMessageResponse("Long query"),
                List.of(),
                sink.asFlux().doOnCancel(() -> cancelled.set(true)),
                emitter);

        assertNotNull(emitter.onTimeoutCallback.get());
        emitter.onTimeoutCallback.get().run();

        assertTrue(cancelled.get());
        assertEquals(1, emitter.completeCalls.get());
        verify(chatMessageRepository, never()).save(any(ChatMessage.class));
    }

    @Test
    void cancelsUpstreamSubscriptionWhenSendThrowsBrokenPipe() {
        UUID sessionId = UUID.randomUUID();
        CapturingSseEmitter emitter = new CapturingSseEmitter();
        emitter.failAfterSends = 1; // let user_message through, fail on first token
        AtomicBoolean cancelled = new AtomicBoolean(false);
        Sinks.Many<String> sink = Sinks.many().unicast().onBackpressureBuffer();

        handler.streamTokens(
                sessionId,
                userMessageResponse("Hi"),
                List.of(),
                sink.asFlux().doOnCancel(() -> cancelled.set(true)),
                emitter);

        sink.tryEmitNext("first token");
        sink.tryEmitComplete();

        assertTrue(cancelled.get());
        assertEquals(1, emitter.completeCalls.get());
        verify(chatMessageRepository, never()).save(any(ChatMessage.class));
    }

    private static ChatMessageResponse userMessageResponse(String content) {
        return new ChatMessageResponse(
                UUID.randomUUID(),
                MessageRole.USER,
                content,
                List.of(),
                Instant.now());
    }

    private static final class CapturingSseEmitter extends SseEmitter {
        final AtomicInteger sendCalls = new AtomicInteger();
        final AtomicInteger completeCalls = new AtomicInteger();
        final AtomicReference<Runnable> onCompletionCallback = new AtomicReference<>();
        final AtomicReference<Runnable> onTimeoutCallback = new AtomicReference<>();
        final AtomicReference<Consumer<Throwable>> onErrorCallback = new AtomicReference<>();
        int failAfterSends = Integer.MAX_VALUE;

        CapturingSseEmitter() {
            super(RagSettings.STREAM_TIMEOUT_MS);
        }

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            int count = sendCalls.incrementAndGet();
            if (count > failAfterSends) {
                throw new IOException("Broken pipe");
            }
        }

        @Override
        public void complete() {
            completeCalls.incrementAndGet();
        }

        @Override
        public void onCompletion(Runnable callback) {
            onCompletionCallback.set(callback);
        }

        @Override
        public void onTimeout(Runnable callback) {
            onTimeoutCallback.set(callback);
        }

        @Override
        public void onError(Consumer<Throwable> callback) {
            onErrorCallback.set(callback);
        }
    }
}
