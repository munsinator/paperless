package at.technikum.api.mapper;

import at.technikum.api.dto.request.RequestDocumentDTO;
import at.technikum.api.dto.response.ResponseDocumentDTO;
import at.technikum.api.dto.response.ResponseFileTypeDTO;
import at.technikum.api.entity.Document;
import at.technikum.api.entity.FileType;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface DocumentMapper {

    // The service resolves documentType to the persisted DocumentType entity.
    @Mapping(target = "type", ignore = true)
    @Mapping(target = "fileType", ignore = true) // wird vom Service aus dem Dateiinhalt bestimmt
    Document dtoToEntity(RequestDocumentDTO dto);

    // Outgoing: Entity from DB -> ResponseDto for Client
    @Mapping(target = "documentType", source = "type.type")
    @Mapping(target = "fileExtension", expression = "java(entity.effectiveFileType().getExtension())")
    ResponseDocumentDTO entityToDto(Document entity);

    @Mapping(target = "name", expression = "java(type.name())")
    ResponseFileTypeDTO fileTypeToDto(FileType type);

}
