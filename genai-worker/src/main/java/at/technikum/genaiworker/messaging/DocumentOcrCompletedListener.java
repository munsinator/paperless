package at.technikum.genaiworker.messaging;

import at.technikum.genaiworker.services.GenAiSummaryService;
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

        //geminiSummaryService.processDocument(event);
    }
}
