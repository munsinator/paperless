import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Observable, of, throwError } from 'rxjs';
import { AllowedFileType } from '../../models/file-type.model';
import { DocumentService } from '../../services/document.service';
import { UploadComponent } from './upload.component';

// so liefert das Backend die Liste (GET /document/file-types)
const TYPES: AllowedFileType[] = [
    { name: 'PDF', mimeType: 'application/pdf', extension: 'pdf', signatures: ['255044462D'] },
    { name: 'PNG', mimeType: 'image/png', extension: 'png', signatures: ['89504E470D0A1A0A'] }
];

const PNG_HEADER = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a];

describe('UploadComponent file validation', () => {
    const documentService = { getFileTypes: vi.fn(), uploadDocument: vi.fn() };

    async function createComponent(fileTypes$: Observable<AllowedFileType[]> = of(TYPES)) {
        TestBed.configureTestingModule({
            providers: [provideRouter([]), { provide: DocumentService, useValue: documentService }]
        });
        documentService.getFileTypes.mockReturnValue(fileTypes$);
        const fixture = TestBed.createComponent(UploadComponent);
        fixture.detectChanges();
        await fixture.whenStable();
        return fixture.componentInstance;
    }

    // wählt eine Datei wie beim Drag & Drop aus und wartet, bis die (asynchrone) Prüfung fertig ist
    async function drop(component: UploadComponent, file: File) {
        component.onDrop({ preventDefault: () => undefined, dataTransfer: { files: [file] } } as unknown as DragEvent);
        await vi.waitFor(() => expect(component.isValidatingFile()).toBe(false));
    }

    beforeEach(() => vi.clearAllMocks());

    it('accepts an image by its content, whatever its name is, and fills the title', async () => {
        const component = await createComponent();
        const file = new File([new Uint8Array(PNG_HEADER)], 'scan.txt', { type: 'text/plain' });

        await drop(component, file);

        expect(component.selectedFile()).toBe(file);
        expect(component.selectedTypeName()).toBe('PNG');
        expect(component.uploadForm.controls.title.value).toBe('scan');
        expect(component.errorMessage()).toBe('');
    });

    it('rejects a file whose content is not an allowed type and names the allowed ones', async () => {
        const component = await createComponent();

        await drop(component, new File(['just text'], 'rechnung.pdf', { type: 'application/pdf' }));

        expect(component.selectedFile()).toBeNull();
        expect(component.errorMessage()).toBe('Dieser Dateityp ist nicht erlaubt. Erlaubt sind: PDF oder PNG.');
    });

    it('rejects an empty file', async () => {
        const component = await createComponent();

        await drop(component, new File([], 'leer.pdf', { type: 'application/pdf' }));

        expect(component.selectedFile()).toBeNull();
        expect(component.errorMessage()).toBe('Die ausgewählte Datei ist leer.');
    });

    it('rejects a file larger than 15 MB', async () => {
        const component = await createComponent();
        const tooBig = new File([new Uint8Array(15 * 1024 * 1024 + 1)], 'gross.pdf', { type: 'application/pdf' });

        await drop(component, tooBig);

        expect(component.selectedFile()).toBeNull();
        expect(component.errorMessage()).toBe('Die Datei darf höchstens 15 MB groß sein.');
    });

    it('builds the file dialog filter from the types of the backend', async () => {
        const component = await createComponent();

        expect(component.acceptedTypes()).toBe('.pdf,application/pdf,.png,image/png');
    });

    it('does not accept any file when the allowed types could not be loaded', async () => {
        const component = await createComponent(throwError(() => new Error('backend down')));

        await drop(component, new File([new Uint8Array(PNG_HEADER)], 'scan.png', { type: 'image/png' }));

        expect(component.selectedFile()).toBeNull();
        expect(component.errorMessage()).toBe(
            'Die erlaubten Dateitypen konnten nicht geladen werden. Bitte laden Sie die Seite neu.');
    });
});
