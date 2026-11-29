package at.technikum.api.service;

import java.io.InputStream;
import java.util.UUID;

public interface StorageService {

    // contentType (MIME-Typ) wird am gespeicherten Objekt abgelegt, z. B. "application/pdf" oder "image/png"
    void store(UUID documentId, byte[] content, String contentType);

    InputStream load(UUID documentId);

    void delete(UUID documentId);
}
