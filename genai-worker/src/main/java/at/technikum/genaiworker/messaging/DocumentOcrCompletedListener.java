package at.technikum.genaiworker.messaging;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.ExchangeTypes;
import org.springframework.amqp.rabbit.annotation.Exchange;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.QueueBinding;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import at.technikum.genaiworker.services.SummaryService;


@Component
@Slf4j
@RequiredArgsConstructor
public class DocumentOcrCompletedListener extends EventListener<DocumentOcrCompletedEvent>{
    private final SummaryService geminiSummaryService;

    @RabbitListener(queues = "genai.ocr.events")
    @Override
    public void consume(DocumentOcrCompletedEvent event) {
        log.info("Received Summarizing job: documentId={}, documentName={}",
                event.getDocumentId(), event.getDocumentName());

        geminiSummaryService.processDocument(event);
    }
}
