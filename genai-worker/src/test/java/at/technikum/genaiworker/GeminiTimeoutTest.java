package at.technikum.genaiworker;

import at.technikum.genaiworker.config.AiConfig;
import at.technikum.genaiworker.config.GeminiProperties;
import at.technikum.genaiworker.config.GeminiRetry;
import at.technikum.genaiworker.exceptions.GenAiException;
import at.technikum.genaiworker.messaging.DocumentOcrCompletedEvent;
import at.technikum.genaiworker.messaging.DocumentSummarizedPublisher;
import at.technikum.genaiworker.services.GenAiSummaryService;
import com.google.genai.types.HttpRetryOptions;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GeminiTimeoutTest {
    @Test
    void bindsConfiguredTimeoutAndConvertsToSdkMilliseconds() {
        var binder = new Binder(new MapConfigurationPropertySource(Map.of("app.genai.timeout", "2s")));
        var properties = binder.bind("app.genai", Bindable.of(GeminiProperties.class)).get();
        assertEquals(2000, new AiConfig().geminiHttpOptions(properties).timeout().orElseThrow());
        assertEquals(3, properties.retry().maxAttempts());
        assertThrows(IllegalArgumentException.class, () -> new GeminiProperties(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new GeminiProperties(Duration.ofDays(30)));
    }

    @Test
    void delayedHttpResponseTimesOutAndDoesNotPublishSummary() throws Exception {
        var releaseResponse = new CountDownLatch(1);
        var requestReceived = new CountDownLatch(1);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requestReceived.countDown();
            try {
                releaseResponse.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        var options = new AiConfig().geminiHttpOptions(new GeminiProperties(Duration.ofMillis(500)))
                .toBuilder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                // Isolate one HTTP attempt; retry policy is tested separately.
                .retryOptions(HttpRetryOptions.builder().attempts(1).build()).build();
        var retry = new GeminiRetry(new GeminiProperties.Retry(3, Duration.ofMillis(1), 2, Duration.ofMillis(10)));
        try (var client = new AiConfig().googleGenAiClient("test-key", options, retry)) {
            var model = GoogleGenAiChatModel.builder().genAiClient(client)
                    .options(GoogleGenAiChatOptions.builder().model("gemini-3.5-flash").build())
                    .retryTemplate(new RetryTemplate(RetryPolicy.withMaxRetries(0))).build();
            var publisher = mock(DocumentSummarizedPublisher.class);
            var service = new GenAiSummaryService(ChatClient.create(model), publisher, retry);

            var failure = assertTimeout(Duration.ofSeconds(5), () ->
                    assertThrows(GenAiException.class, () -> service.processDocument(
                            new DocumentOcrCompletedEvent("timeout-test", "Test", "Test text"))));

            assertEquals(0, requestReceived.getCount());
            Throwable cause = failure;
            boolean timeoutFound = false;
            while (cause != null) {
                // OkHttp's call timeout may wrap a SocketException caused by closing the socket.
                if (cause instanceof java.io.InterruptedIOException) {
                    timeoutFound = true;
                }
                cause = cause.getCause();
            }
            assertTrue(timeoutFound, "Expected a timeout in the vendor exception chain");
            verifyNoInteractions(publisher);
        } finally {
            releaseResponse.countDown();
            server.stop(0);
        }
    }
}
