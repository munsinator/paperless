package at.technikum.api.service;

import at.technikum.api.config.MinioProperties;
import at.technikum.api.exceptions.StorageException;
import at.technikum.api.exceptions.StoredFileNotFoundException;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.errors.MinioException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
// bei StorageException wird erneut versucht
@Retryable(includes = StorageException.class, maxRetries = 2, delay = 500)
public class MinioStorageService implements StorageService {

    private static final String NO_SUCH_KEY = "NoSuchKey";

    private final MinioClient minioClient;
    private final MinioProperties properties;

    @Override
    public void store(UUID documentId, byte[] content, String contentType) {
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(documentId.toString())
                    .data(content, content.length)
                    .contentType(contentType)
                    .build());
            log.info("Stored file for documentId={} ({}, {} bytes)", documentId, contentType, content.length);
        } catch (MinioException | IllegalStateException ex) { // MinIO-Client wirft bei Verbindungsfehlern eine IllegalStateException
            log.warn("Storing file failed for documentId={}: {}", documentId, ex.getMessage());
            throw new StorageException("Could not store file for document " + documentId, ex);
        }
    }

    @Override
    public InputStream load(UUID documentId) {
        try {
            return minioClient.getObject(GetObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(documentId.toString())
                    .build());
        } catch (ErrorResponseException ex) {
            if (NO_SUCH_KEY.equals(ex.errorResponse().code())) {
                log.debug("No stored file for documentId={}", documentId);
                throw new StoredFileNotFoundException(documentId);
            }
            log.warn("Loading file failed for documentId={}: {}", documentId, ex.getMessage());
            throw new StorageException("Could not load file for document " + documentId, ex);
        } catch (MinioException | IllegalStateException ex) {
            log.warn("Loading file failed for documentId={}: {}", documentId, ex.getMessage());
            throw new StorageException("Could not load file for document " + documentId, ex);
        }
    }

    @Override
    public void delete(UUID documentId) {
        try {
            minioClient.removeObject(RemoveObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(documentId.toString())
                    .build());
            log.info("Deleted file for documentId={}", documentId);
        } catch (MinioException | IllegalStateException ex) {
            log.warn("Deleting file failed for documentId={}: {}", documentId, ex.getMessage());
            throw new StorageException("Could not delete file for document " + documentId, ex);
        }
    }
}
