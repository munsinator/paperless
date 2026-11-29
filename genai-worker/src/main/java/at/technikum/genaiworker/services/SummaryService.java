package at.technikum.genaiworker.services;

import at.technikum.genaiworker.messaging.DocumentOcrCompletedEvent;

public interface SummaryService {
    void processDocument(DocumentOcrCompletedEvent content);
}
