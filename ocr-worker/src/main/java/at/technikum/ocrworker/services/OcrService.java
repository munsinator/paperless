package at.technikum.ocrworker.services;

import at.technikum.ocrworker.messaging.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Service;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OcrService {
    private final DocumentOcrCompletedPublisher publisher;
    private final MinioStorageService storageService;

    public static String extractText(File file) throws IOException {
        Tesseract tesseract = new Tesseract();
        String dataPath = System.getenv("TESSDATA_PREFIX");
        if (dataPath != null) tesseract.setDatapath(dataPath);
        tesseract.setLanguage("eng+deu");
        try {
            // PDFs werden Seite für Seite zu Bildern gerendert, alle anderen Dateien sind Bilder (PNG, JPEG, TIFF)
            String text = isPdf(file) ? ocrPdf(file, tesseract) : ocrImage(file, tesseract);
            return text.trim();
        } catch (TesseractException exception) {
            throw new IOException("Tess4J could not extract text", exception);
        }
    }

    private static boolean isPdf(File file) throws IOException {
        try (var input = new FileInputStream(file)) {
            return "%PDF-".equals(new String(input.readNBytes(5), StandardCharsets.US_ASCII));
        }
    }

    private static String ocrPdf(File file, Tesseract tesseract) throws IOException, TesseractException {
        StringBuilder text = new StringBuilder();
        try (var pdf = Loader.loadPDF(file)) {
            PDFRenderer renderer = new PDFRenderer(pdf);
            for (int page = 0; page < pdf.getNumberOfPages(); page++) {
                var image = renderer.renderImageWithDPI(page, 200);
                try { text.append(tesseract.doOCR(image)).append("\n"); }
                finally { image.flush(); }
            }
        }
        return text.toString();
    }

    // ImageIO erkennt das Format am Inhalt (Tess4J würde die Dateiendung nehmen) und liest bei TIFF alle Seiten
    private static String ocrImage(File file, Tesseract tesseract) throws IOException, TesseractException {
        try (var input = ImageIO.createImageInputStream(file)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                // kein passender Reader gefunden
                throw new IOException("Unsupported file type: not a PDF and not a readable image");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                StringBuilder text = new StringBuilder();
                for (int page = 0; page < reader.getNumImages(true); page++) {
                    var image = reader.read(page);
                    try { text.append(tesseract.doOCR(image)).append("\n"); }
                    finally { image.flush(); }
                }
                return text.toString();
            } finally {
                // Ressourcen freigeben
                reader.dispose();
            }
        }
    }

    public void processDocument(DocumentSavedEvent event) throws IOException {
        UUID id = UUID.fromString(event.documentId());
        String text;
        var temporaryFile = Files.createTempFile("ocr-" + id + "-", ".tmp");
        try {
            try (var input = storageService.load(id)) {
                Files.copy(input, temporaryFile, StandardCopyOption.REPLACE_EXISTING);
            }
            text = extractText(temporaryFile.toFile());
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
        publisher.publish(new DocumentOcrCompletedEvent(id.toString(), event.documentName(), text));
        log.info("OCR completed for documentId={}", id);
    }
}
