package at.technikum.api.entity;

import lombok.Getter;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Dateitypen, die hochgeladen werden dürfen (PDF und die Bildformate, die Tesseract lesen kann).
 * Erkannt wird der Typ am Dateikopf (Magic Bytes) und nicht am Dateinamen, weil der Name beliebig sein kann.
 */
@Getter
public enum FileType {

    PDF("application/pdf", "pdf", "255044462D"), // "%PDF-"
    PNG("image/png", "png", "89504E470D0A1A0A"),
    JPEG("image/jpeg", "jpg", "FFD8FF"),
    TIFF("image/tiff", "tiff", "49492A00", "4D4D002A"); // zwei Byte-Reihenfolgen: "II*" und "MM*"

    // längste benötigte Signatur in diesem Code 8 Bytes lang (PNG und TIFF).
    private static final int HEADER_LENGTH = 8; // so viele Bytes reichen für alle Signaturen

    private final String mimeType;
    private final String extension;
    private final String[] signatures; // Dateikopf als Hex-Text

    FileType(String mimeType, String extension, String... signatures) {
        this.mimeType = mimeType;
        this.extension = extension;
        this.signatures = signatures;
    }

    /** Liefert den Typ, dessen Dateikopf zum Inhalt passt, oder leer bei einem nicht erlaubten Typ. */
    public static Optional<FileType> detect(byte[] content) {
        // 25 50 44 46 2D 31 2E 37 -> 255044462D31372E37
        String header = HexFormat.of().withUpperCase()
                .formatHex(content, 0, Math.min(content.length, HEADER_LENGTH));
        return Arrays.stream(values())
                .filter(type -> Arrays.stream(type.signatures).anyMatch(header::startsWith))
                .findFirst();
    }
}
