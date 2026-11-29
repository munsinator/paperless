package at.technikum.genaiworker.messaging;

import at.technikum.genaiworker.services.GenAiSummaryService;
import at.technikum.genaiworker.exceptions.GenAiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;


@Component
@Slf4j
@RequiredArgsConstructor
public class DocumentOcrCompletedListener extends EventListener<DocumentOcrCompletedEvent>{
    private final GenAiSummaryService geminiSummaryService;

    @RabbitListener(queues = "genai.ocr.events")
    @Override
    public void consume(DocumentOcrCompletedEvent event) {
        log.info("Received Summarizing job: documentId={}, documentName={}",
                event.getDocumentId(), event.getDocumentName());

        try {
            geminiSummaryService.processDocument(event);
        } catch (GenAiException exception) {
            // Returning normally acknowledges the message. Never log the vendor cause/body.
            log.warn("No summary for documentId={}, reason={}", event.getDocumentId(), exception.safeReason());
        }
    }
}
