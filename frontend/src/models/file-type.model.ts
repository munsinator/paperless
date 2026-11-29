// Ein erlaubter Dateityp, so wie ihn das Backend liefert (GET /document/file-types).
// signatures: Dateikopf als Hex-Text, mehrere Einträge bei verschiedenen Byte-Reihenfolgen (z. B. TIFF).
export interface AllowedFileType {
    name: string;
    mimeType: string;
    extension: string;
    signatures: string[];
}
