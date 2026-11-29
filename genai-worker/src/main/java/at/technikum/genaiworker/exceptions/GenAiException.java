package at.technikum.genaiworker.exceptions;

/** A failure at the AI provider boundary. Never log the vendor cause or its message. */
public class GenAiException extends RuntimeException {
    public GenAiException(Throwable cause) {
        super("AI summary generation failed", cause);
    }

    public String safeReason() {
        for (Throwable cause = getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof com.google.genai.errors.ApiException api) {
                return "HTTP " + api.code();
            }
            if (cause instanceof java.io.InterruptedIOException) {
                return "request timeout";
            }
        }
        return "AI request failed";
    }
}
