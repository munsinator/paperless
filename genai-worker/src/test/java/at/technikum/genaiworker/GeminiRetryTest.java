package at.technikum.genaiworker;

import at.technikum.genaiworker.config.*;
import at.technikum.genaiworker.exceptions.GenAiException;
import at.technikum.genaiworker.messaging.*;
import at.technikum.genaiworker.services.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GeminiRetryTest {
    @Test
    void rateLimitThenSuccessRespectsRetryAfter() throws Exception {
        runScenario(429, true, "1", 2, true, 1000);
    }

    @Test
    void rateLimitWithoutHeaderUsesConfiguredBackoff() throws Exception {
        runScenario(429, true, null, 2, true, 50);
    }

    @Test
    void serverErrorGivesUpAfterThreeAttempts() throws Exception {
        runScenario(500, false, null, 3, false, 50);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 403})
    void clientErrorIsNotRetried(int status) throws Exception {
        runScenario(status, false, null, 1, false, 0);
    }

    @Test
    void parsesHttpDateAndIgnoresInvalidOrPastHeaders() {
        Clock clock = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC);
        assertEquals(5000, GeminiRetry.parseRetryAfter("Sun, 29 Nov 2026 12:00:05 GMT", clock));
        assertEquals(0, GeminiRetry.parseRetryAfter("invalid", clock));
        assertEquals(0, GeminiRetry.parseRetryAfter("-2", clock));
        assertEquals(0, GeminiRetry.parseRetryAfter("Sun, 29 Nov 2026 11:00:00 GMT", clock));
    }

    private void runScenario(int status, boolean thenSuccess, String retryAfter,
                             int expectedAttempts, boolean success, long minimumDelay) throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        List<Long> received = new CopyOnWriteArrayList<>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            received.add(System.nanoTime());
            int current = attempts.incrementAndGet();
            boolean ok = thenSuccess && current > 1;
            String body = ok
                    ? "{\"modelVersion\":\"gemini-3.5-flash\",\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":\"Summary\"}]},\"finishReason\":\"STOP\"}]}"
                    : "{\"error\":{\"code\":" + status + ",\"message\":\"sensitive vendor body\",\"status\":\"ERROR\"}}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (!ok && retryAfter != null) exchange.getResponseHeaders().add("Retry-After", retryAfter);
            exchange.sendResponseHeaders(ok ? 200 : status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        var config = new AiConfig();
        var options = config.geminiHttpOptions(new GeminiProperties(Duration.ofSeconds(5)))
                .toBuilder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
        var retry = new GeminiRetry(new GeminiProperties.Retry(3, Duration.ofMillis(50), 2, Duration.ofMillis(100)));
        try (var client = config.googleGenAiClient("fake-key", options, retry)) {
            var model = GoogleGenAiChatModel.builder().genAiClient(client)
                    .options(GoogleGenAiChatOptions.builder().model("gemini-3.5-flash").build())
                    .retryTemplate(config.retryTemplate()).build();
            var publisher = mock(DocumentSummarizedPublisher.class);
            var service = new GenAiSummaryService(ChatClient.create(model), publisher, retry);
            var event = new DocumentOcrCompletedEvent("retry-test", "Test", "Test prompt");
            if (success) {
                service.processDocument(event);
                verify(publisher).publish(argThat(result -> "Summary".equals(result.getSummary())));
            } else {
                var failure = assertThrows(GenAiException.class, () -> service.processDocument(event));
                assertEquals("HTTP " + status, failure.safeReason());
                verifyNoInteractions(publisher);
            }
            assertEquals(expectedAttempts, attempts.get());
            if (expectedAttempts > 1) {
                assertTrue(Duration.ofNanos(received.get(1) - received.get(0)).toMillis() >= minimumDelay);
            }
            if (expectedAttempts == 3) {
                assertTrue(Duration.ofNanos(received.get(2) - received.get(1)).toMillis() >= 100);
            }
        } finally {
            server.stop(0);
        }
    }
}
