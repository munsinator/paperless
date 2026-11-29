package at.technikum.api.dto.response;

import java.util.List;

/**
 * Ein erlaubter Dateityp. Die Signaturen sind der Dateikopf als Hex-Text, damit Clients (z. B. das Frontend)
 * Dateien schon vor dem Upload prüfen können, ohne die Liste der Typen selbst zu pflegen.
 */
public record ResponseFileTypeDTO(String name, String mimeType, String extension, List<String> signatures) {
}
