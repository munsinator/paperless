package at.technikum.api.controller;

import at.technikum.api.dto.request.RequestDocumentDTO;
import at.technikum.api.dto.response.ResponseDocumentDTO;
import at.technikum.api.dto.response.ResponseFileTypeDTO;
import at.technikum.api.dto.response.ResponseSummaryDTO;
import at.technikum.api.dto.response.ResponseTextDTO;
import at.technikum.api.mapper.DocumentMapper;
import at.technikum.api.service.DocumentService;
import at.technikum.api.service.DocumentServiceImpl;
import at.technikum.api.entity.Document;
import at.technikum.api.entity.FileType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;


import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/document")
//@CrossOrigin(origins = "http://localhost:4200")
@Slf4j
public class DocumentController {

    public final DocumentService documentService;
    public final DocumentMapper mapper;

    DocumentController(DocumentService documentService, DocumentMapper mapper) {
        this.documentService = documentService;
        this.mapper = mapper;
    }

    @PostMapping
    public ResponseEntity<ResponseDocumentDTO> create(@Valid @RequestBody RequestDocumentDTO requestDocumentDTO) {
        log.debug("Create document request: title={}", requestDocumentDTO.getTitle());
        Document entityToSave = mapper.dtoToEntity(requestDocumentDTO);
        Document savedEntity = documentService.save(entityToSave, requestDocumentDTO.getType());
        return createdResponse(savedEntity);
    }

    // Upload mit der eigentlichen Datei (PDF, PNG, JPEG oder TIFF): multipart/form-data mit file, title, type und tags.
    // Der Dateityp wird am Inhalt erkannt, die Datei wird im Storage abgelegt.
    // consumes = welches Datenformat die Methode entgegennehmen kann
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ResponseDocumentDTO> upload(
        // "nimm den teil im multipart/form-data wo file steht" (append)
            @RequestPart("file") MultipartFile file,
            // @ModelAttribute: "nimm die übermittelten Formulardaten und mappe sie auf das DTO"
            @Valid @ModelAttribute RequestDocumentDTO requestDocumentDTO
    ) {
        log.debug("Upload document request: title={}, file={} ({} bytes)",
                requestDocumentDTO.getTitle(), file.getOriginalFilename(), file.getSize());
        Document entityToSave = mapper.dtoToEntity(requestDocumentDTO);
        Document savedEntity = documentService.saveWithFile(entityToSave, requestDocumentDTO.getType(), file);
        return createdResponse(savedEntity);
    }

    private ResponseEntity<ResponseDocumentDTO> createdResponse(Document document) {
        var location = org.springframework.web.servlet.support.ServletUriComponentsBuilder
                .fromCurrentRequest().path("/{id}").buildAndExpand(document.getId()).toUri();
        return ResponseEntity.created(location).body(mapper.entityToDto(document));
    }

    @PutMapping("/{documentId}")
    public ResponseEntity<ResponseDocumentDTO> update(
            @PathVariable UUID documentId,
            @Valid @RequestBody RequestDocumentDTO requestDocumentDTO
    ) {
        log.debug("Update document request: id={}", documentId);
        Document entityToUpdate = mapper.dtoToEntity(requestDocumentDTO);
        Document updatedEntity = documentService.update(
                documentId,
                entityToUpdate,
                requestDocumentDTO.getType()
        );
        return ResponseEntity.ok(mapper.entityToDto(updatedEntity));
    }

    // Validierung der Suchanfrage: @Size(max = 200) lehnt zu lange Begriffe mit 400 ab (das Suchfeld im Frontend hat dieselbe Grenze).
    // Eine leere oder fehlende Query ist bewusst gültig und liefert alle Dokumente (Designentscheidung):
    // so zeigt das Dashboard ohne Suchbegriff die komplette Liste und ein geleertes Suchfeld setzt die Ansicht zurück.
    @GetMapping
    public ResponseEntity<List<ResponseDocumentDTO>> findAll(@RequestParam(required = false) @Size(max = 200) String query) {
        log.debug("List documents request (search: {})", query != null && !query.isBlank());
        List<ResponseDocumentDTO> documents = documentService.findAllDocuments(query).stream()
                .map(mapper::entityToDto)
                .toList();

        return documents.isEmpty() ? ResponseEntity.noContent().build() : ResponseEntity.ok(documents);
    }

    // Die erlaubten Dateitypen gibt es nur im Backend (FileType); Clients holen sich die Liste hier, statt sie zu kopieren.
    @GetMapping("/file-types")
    public ResponseEntity<List<ResponseFileTypeDTO>> findFileTypes() {
        return ResponseEntity.ok(Arrays.stream(FileType.values()).map(mapper::fileTypeToDto).toList());
    }

    @GetMapping("/{documentId}")
    public ResponseEntity<ResponseDocumentDTO> findById(@PathVariable UUID documentId) {
        log.debug("Get document request: id={}", documentId);
        Document document = documentService.findDocumentById(documentId);
        return ResponseEntity.ok(mapper.entityToDto(document));
    }

    // 404: Dokument unbekannt; 204: Summary wird noch erzeugt; 503: Suchindex nicht erreichbar
    @GetMapping("/{documentId}/summary")
    public ResponseEntity<ResponseSummaryDTO> findSummaryById(@PathVariable UUID documentId) {
        log.debug("Get document summary request: id={}", documentId);
        documentService.findDocumentById(documentId); // wirft DocumentNotFoundException für unbekannte IDs
        return documentService.findSummary(documentId)
        // Mapping weil Backend nicht Optinal an Client zurückgeben kann
                .map(summary -> ResponseEntity.ok(new ResponseSummaryDTO(summary)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    // 404: Dokument unbekannt; 204: OCR noch nicht fertig; 503: Suchindex nicht erreichbar
    @GetMapping("/{documentId}/text")
    public ResponseEntity<ResponseTextDTO> findTextById(@PathVariable UUID documentId) {
        log.debug("Get document text request: id={}", documentId);
        documentService.findDocumentById(documentId); // wirft DocumentNotFoundException für unbekannte IDs
        return documentService.findText(documentId)
                .map(text -> ResponseEntity.ok(new ResponseTextDTO(text)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/{documentId}")
    public ResponseEntity<Void> delete(@PathVariable UUID documentId) {
        log.debug("Delete document request: id={}", documentId);
        documentService.delete(documentId);
        return ResponseEntity.noContent().build(); // TODO check if HTTP 204 No Content needed, or data from the document is displayed after deleting
    }

    @GetMapping("/{documentId}/data")
    public ResponseEntity<InputStreamResource> findDataById(@PathVariable UUID documentId) {
        log.debug("Get document data request: id={}", documentId);
        Document document = documentService.findDocumentById(documentId);
        FileType fileType = document.effectiveFileType();
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(document.getTitle() + "." + fileType.getExtension(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(fileType.getMimeType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(new InputStreamResource(documentService.loadFile(documentId)));
    }

    @DeleteMapping("/{documentId}/data")
    public ResponseEntity<String> deleteData(@PathVariable UUID documentId) {
        log.warn("Delete document data request not implemented: id={}", documentId);
        //TODO: Create minIO service to delete data
        return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED).build();
    }
}
