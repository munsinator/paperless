import { AllowedFileType } from '../models/file-type.model';

// Die erlaubten Dateitypen gibt es nur im Backend (FileType.java, GET /document/file-types).

// so viele Bytes muss man von einer Datei lesen, damit jede Signatur Platz hat (Hex-Text: 2 Zeichen pro Byte)
export function headerLength(types: AllowedFileType[]): number {
    return Math.max(...types.flatMap(type => type.signatures.map(signature => signature.length / 2)));
}

// erkennt den Typ am Dateikopf, nicht am Namen; null bei einem nicht erlaubten Typ
export function detectFileType(header: Uint8Array, types: AllowedFileType[]): AllowedFileType | null {
    const hex = Array.from(header, byte => byte.toString(16).padStart(2, '0')).join('').toUpperCase();
    return types.find(type => type.signatures.some(signature => hex.startsWith(signature.toUpperCase()))) ?? null;
}

// Wert für das accept-Attribut des Dateidialogs, z. B. ".pdf,application/pdf,.png,image/png"
export function acceptAttribute(types: AllowedFileType[]): string {
    return types.flatMap(type => [`.${type.extension}`, type.mimeType]).join(',');
}

// z. B. "PDF, PNG, JPEG oder TIFF"
export function formatTypeNames(types: AllowedFileType[]): string {
    return new Intl.ListFormat('de', { type: 'disjunction' }).format(types.map(type => type.name));
}
