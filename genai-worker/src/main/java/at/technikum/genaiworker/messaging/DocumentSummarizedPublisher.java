package at.technikum.genaiworker.messaging;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RabbitPublication(exchange = "genai.events")
public class DocumentSummarizedPublisher extends EventPublisher<DocumentSummerizedEvent>{
    protected DocumentSummarizedPublisher(RabbitTemplate rabbitTemplate) {
        super(rabbitTemplate);
    }

    @Override
    public void publish(DocumentSummerizedEvent event) {
        log.info("Publishing document summarized event: {}", event.getDocumentId());
        super.publish(event);
    }
}
