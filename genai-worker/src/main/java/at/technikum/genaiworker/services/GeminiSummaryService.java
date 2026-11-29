package at.technikum.genaiworker.services;

import at.technikum.genaiworker.messaging.DocumentOcrCompletedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class GeminiSummaryService implements SummaryService {

    @Override
    public void processDocument(DocumentOcrCompletedEvent event){

    }
}
