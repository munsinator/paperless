package at.technikum.api.dto.response;

import at.technikum.api.entity.DocumentTypeEnum;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResponseDocumentDTO {

    private UUID id;
    private String title;
    private LocalDate createdAt;
    private List<String> tags;
    private String fileUrl;
    private String fileExtension; // Endung der gespeicherten Datei, z. B. "pdf" oder "png"
  private DocumentTypeEnum documentType;

}
