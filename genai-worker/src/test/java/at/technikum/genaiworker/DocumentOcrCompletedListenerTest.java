package at.technikum.genaiworker;

import at.technikum.genaiworker.exceptions.GenAiException;
import at.technikum.genaiworker.messaging.*;
import at.technikum.genaiworker.services.GenAiSummaryService;
import com.google.genai.errors.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class DocumentOcrCompletedListenerTest {
    @Test
    void acknowledgesFinalAiFailureAndLogsOnlySafeReason(CapturedOutput output) {
        var service = mock(GenAiSummaryService.class);
        var event = new DocumentOcrCompletedEvent("doc-403", "Test", "secret-prompt");
        doThrow(new GenAiException(new ApiException(403, "PERMISSION_DENIED", "secret-key raw-body")))
                .when(service).processDocument(event);

        assertDoesNotThrow(() -> new DocumentOcrCompletedListener(service).consume(event));

        assertTrue(output.getAll().contains("documentId=doc-403, reason=HTTP 403"));
        assertFalse(output.getAll().contains("secret-key"));
        assertFalse(output.getAll().contains("raw-body"));
        assertFalse(output.getAll().contains("secret-prompt"));
    }
}
