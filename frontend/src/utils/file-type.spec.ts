import { AllowedFileType } from '../models/file-type.model';
import { acceptAttribute, detectFileType, formatTypeNames, headerLength } from './file-type';

// so liefert das Backend die Liste (GET /document/file-types)
const TYPES: AllowedFileType[] = [
    { name: 'PDF', mimeType: 'application/pdf', extension: 'pdf', signatures: ['255044462D'] },
    { name: 'PNG', mimeType: 'image/png', extension: 'png', signatures: ['89504E470D0A1A0A'] },
    { name: 'JPEG', mimeType: 'image/jpeg', extension: 'jpg', signatures: ['FFD8FF'] },
    { name: 'TIFF', mimeType: 'image/tiff', extension: 'tiff', signatures: ['49492A00', '4D4D002A'] }
];

const bytes = (...values: number[]) => Uint8Array.from(values);

describe('file-type', () => {
    describe('detectFileType', () => {
        it.each([
            ['PDF', bytes(0x25, 0x50, 0x44, 0x46, 0x2d, 0x31, 0x2e, 0x37)],
            ['PNG', bytes(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)],
            ['JPEG', bytes(0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10, 0x4a, 0x46)],
            ['TIFF', bytes(0x49, 0x49, 0x2a, 0x00, 0x08, 0x00, 0x00, 0x00)], // little endian
            ['TIFF', bytes(0x4d, 0x4d, 0x00, 0x2a, 0x00, 0x00, 0x00, 0x08)] // big endian
        ])('detects %s from the file header', (name, header) => {
            expect(detectFileType(header, TYPES)?.name).toBe(name);
        });

        it('rejects a text file', () => {
            expect(detectFileType(new TextEncoder().encode('just text'), TYPES)).toBeNull();
        });

        it('rejects empty and too short headers', () => {
            expect(detectFileType(new Uint8Array(0), TYPES)).toBeNull();
            expect(detectFileType(bytes(0x25, 0x50, 0x44, 0x46), TYPES)).toBeNull(); // "%PDF" ohne "-"
        });

        it('only knows the types it is given', () => {
            const onlyPdf = TYPES.filter(type => type.name === 'PDF');

            expect(detectFileType(bytes(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a), onlyPdf)).toBeNull();
        });
    });

    it('reads as many bytes as the longest signature needs', () => {
        expect(headerLength(TYPES)).toBe(8);
    });

    it('builds the accept attribute from extensions and mime types', () => {
        expect(acceptAttribute(TYPES)).toBe(
            '.pdf,application/pdf,.png,image/png,.jpg,image/jpeg,.tiff,image/tiff');
    });

    it('lists the type names for messages', () => {
        expect(formatTypeNames(TYPES)).toBe('PDF, PNG, JPEG oder TIFF');
    });
});
