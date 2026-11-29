package at.technikum.genaiworker;

import at.technikum.genaiworker.exceptions.GenAiException;
import at.technikum.genaiworker.messaging.DocumentOcrCompletedEvent;
import at.technikum.genaiworker.messaging.DocumentSummarizedEvent;
import at.technikum.genaiworker.messaging.DocumentSummarizedPublisher;
import at.technikum.genaiworker.services.GenAiSummaryService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GenAiSummaryServiceTest {
    private final ChatClient chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
    private final DocumentSummarizedPublisher publisher = mock(DocumentSummarizedPublisher.class);
    private final GenAiSummaryService service = new GenAiSummaryService(chatClient, publisher,
            new at.technikum.genaiworker.config.GeminiRetry(
                    new at.technikum.genaiworker.config.GeminiProperties.Retry(3,
                            java.time.Duration.ofMillis(1), 2, java.time.Duration.ofMillis(10))));
    private final DocumentOcrCompletedEvent event = new DocumentOcrCompletedEvent("doc-1", "Test", "OCR text");

    @Test
    void wrapsProviderFailureWithoutPublishingSummary() {
        RuntimeException vendorFailure = new RuntimeException("sensitive vendor response");
        when(chatClient.prompt().system(anyString()).user(anyString()).call().content())
                .thenThrow(vendorFailure);

        GenAiException failure = assertThrows(GenAiException.class, () -> service.processDocument(event));

        assertSame(vendorFailure, failure.getCause());
        assertEquals("AI summary generation failed", failure.getMessage());
        verifyNoInteractions(publisher);
    }

    @Test
    void publishesSuccessfulSummary() {
        when(chatClient.prompt().system(anyString()).user(anyString()).call().content()).thenReturn("Summary");

        service.processDocument(event);

        verify(publisher).publish(argThat(result ->
                result.getDocumentId().equals("doc-1") && result.getSummary().equals("Summary")));
    }

    @Test
    void doesNotMisclassifyPublishingFailureAsProviderFailure() {
        when(chatClient.prompt().system(anyString()).user(anyString()).call().content()).thenReturn("Summary");
        RuntimeException publishingFailure = new RuntimeException("broker unavailable");
        doThrow(publishingFailure).when(publisher).publish(any(DocumentSummarizedEvent.class));

        assertSame(publishingFailure, assertThrows(RuntimeException.class, () -> service.processDocument(event)));
    }
}
