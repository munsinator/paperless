package at.technikum.api.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import java.util.List;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String title;

    private String fileUrl;

    @Enumerated(EnumType.STRING)
    private FileType fileType;

    private LocalDate createdAt;

    @ElementCollection
    @CollectionTable(name = "document_tags", joinColumns = @JoinColumn(name = "document_id"))
    @Column(name = "tag")
    private List<String> tags;
   
    @ManyToOne
    @JoinColumn(name = "document_type")
    private DocumentType type;

    // Altdaten ohne gespeicherten Typ sind PDFs
    public FileType effectiveFileType() {
        return fileType != null ? fileType : FileType.PDF;
    }
}