package at.technikum.genaiworker.services;

import at.technikum.genaiworker.exceptions.GenAiException;
import at.technikum.genaiworker.config.GeminiRetry;
import at.technikum.genaiworker.messaging.DocumentOcrCompletedEvent;
import at.technikum.genaiworker.messaging.DocumentSummarizedEvent;
import at.technikum.genaiworker.messaging.DocumentSummarizedPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
@Slf4j
@RequiredArgsConstructor
public class GenAiSummaryService  {
    private final ChatClient chatClient;
    private final DocumentSummarizedPublisher publisher;
    private final GeminiRetry retry;

    // We use Googles Gemini-3.5-flash model per default.
    // Read more: https://docs.spring.io/spring-ai/reference/2.0/api/chat/google-genai-chat.html
    public void processDocument(DocumentOcrCompletedEvent event) {
        String summary;
        try {
            summary = retry.execute(() -> chatClient.prompt()
                .system("Summarize the following text in at most 2 concise sentences in German.")
                .user(event.getContent())
                .call()
                .content());
        } catch (RuntimeException exception) {
            throw new GenAiException(exception);
        }

        publisher.publish(new DocumentSummarizedEvent(event.getDocumentId(), summary));
        log.info("Summary provided by GenAI for documentId={}", event.getDocumentId());
    }
}
