package at.technikum.api;

import at.technikum.api.entity.FileType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FileTypeTest {

    @ParameterizedTest
    @CsvSource({
            "255044462D312E37, PDF",          // %PDF-1.7
            "89504E470D0A1A0A0000, PNG",
            "FFD8FFE000104A46, JPEG",
            "49492A0008000000, TIFF",         // little endian
            "4D4D002A00000008, TIFF"          // big endian
    })
    void detects_the_type_from_the_file_header(String headerHex, FileType expected) {
        byte[] content = HexFormat.of().parseHex(headerHex);

        assertEquals(Optional.of(expected), FileType.detect(content));
    }

    @Test
    void rejects_a_text_file_even_if_it_is_named_like_an_image() {
        byte[] content = "just some text".getBytes(StandardCharsets.US_ASCII);

        assertEquals(Optional.empty(), FileType.detect(content));
    }

    @Test
    void rejects_empty_content() {
        assertEquals(Optional.empty(), FileType.detect(new byte[0]));
    }

    @Test
    void rejects_content_that_is_shorter_than_the_signature() {
        byte[] truncatedPdfHeader = HexFormat.of().parseHex("25504446"); // "%PDF" without the "-"

        assertEquals(Optional.empty(), FileType.detect(truncatedPdfHeader));
    }

    @Test
    void exposes_mime_type_and_extension_of_the_detected_type() {
        assertEquals("image/jpeg", FileType.JPEG.getMimeType());
        assertEquals("jpg", FileType.JPEG.getExtension());
    }
}
