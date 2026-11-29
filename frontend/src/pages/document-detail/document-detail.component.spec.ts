import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { defer, Observable, of, throwError } from 'rxjs';
import { DocumentService } from '../../services/document.service';
import { NotificationService } from '../../services/notification.service';
import { DocumentDetailComponent } from './document-detail.component';

describe('DocumentDetailComponent download', () => {
    const documentService = {
        getDocumentById: vi.fn(),
        downloadDocument: vi.fn()
    };
    const notifications = { httpError: vi.fn() };
    const savedFilenames: string[] = [];

    const pdf = new Blob(['%PDF-1.7'], { type: 'application/pdf' });

    // preview$: Antwort, die die Seite beim Öffnen für die Vorschau bekommt (Standard: die PDF ist da)
    async function createComponent(preview$: Observable<Blob> = of(pdf), document: object = { title: 'Rechnung' }) {
        TestBed.configureTestingModule({ // Testumgebung: providers bestimmen, welche Objekte Angular der Komponente zur Verfügung stellt
            providers: [
                provideRouter([]), // Angular Router
                { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: 'abc-123' })) } }, // simuliert /documents/abc-123
                { provide: DocumentService, useValue: documentService }, // "verwende stattdessen unser selbst erstelltes Mock-Objekt"
                { provide: NotificationService, useValue: notifications } // "verwende stattdessen unser selbst erstelltes Mock-Objekt"
            ]
        });
        documentService.getDocumentById.mockReturnValue(of({ id: 'abc-123', createdAt: '', tags: [], ...document }));
        // die Seite lädt die PDF schon beim Öffnen für die Vorschau
        documentService.downloadDocument.mockReturnValue(preview$);
        const fixture = TestBed.createComponent(DocumentDetailComponent); // Instanz deiner DocumentDetailComponent
        fixture.detectChanges(); // Lifecycle-Methoden wie ngOnInit()
        await fixture.whenStable(); // warten, bis die asynchronen Vorgänge der Komponente abgeschlossen sind: z.B. bis das Observable mit den simulierten Dokumentinformationen verarbeitet wurde
        return fixture;
    }

    beforeEach(() => {
        vi.clearAllMocks();
        savedFilenames.length = 0;
        // aus dem Blob eine URL erstellen; 'about:blank', weil jsdom das <iframe> der Vorschau wirklich laden würde
        // (bei einer erfundenen 'blob:...'-URL kommt ein SecurityError wegen localStorage)
        URL.createObjectURL = vi.fn(() => 'about:blank');
        // gibt eine zuvor erstellte temporäre Blob-URL wieder frei (Die Blob-URL hält eine Verbindung zu den PDF-Daten im Speicher des Browsers)
        URL.revokeObjectURL = vi.fn();
        // Klick auf Download-Link simulieren
        vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
            savedFilenames.push(this.download);
        });
    });

    it('downloads the pdf and saves it as "<title>.pdf"', async () => {
        const component = (await createComponent()).componentInstance;
        documentService.downloadDocument.mockReturnValue(of(pdf));

        component.onDownload();

        expect(documentService.downloadDocument).toHaveBeenCalledWith('abc-123');
        expect(savedFilenames).toEqual(['Rechnung.pdf']);
        expect(URL.revokeObjectURL).toHaveBeenCalledWith('about:blank');
        expect(component.isDownloading()).toBe(false);
    });

    it('saves an image with the file extension of the document', async () => {
        const component = (await createComponent(of(pdf), { title: 'Scan', fileExtension: 'png' })).componentInstance;
        documentService.downloadDocument.mockReturnValue(of(new Blob(['x'], { type: 'image/png' })));

        component.onDownload();

        expect(savedFilenames).toEqual(['Scan.png']);
    });

    it('shows an error notification when the download fails', async () => {
        const component = (await createComponent()).componentInstance;
        const error = new HttpErrorResponse({ status: 503 });
        documentService.downloadDocument.mockReturnValue(throwError(() => error));

        component.onDownload();

        expect(notifications.httpError).toHaveBeenCalledWith(error, 'download');
        expect(savedFilenames).toEqual([]);
        expect(component.isDownloading()).toBe(false);
    });

    it('shows an image as <img> and a pdf in an iframe', async () => {
        const image = await createComponent(of(new Blob(['x'], { type: 'image/png' })));
        expect(image.nativeElement.querySelector('img')).not.toBeNull();
        expect(image.nativeElement.querySelector('iframe')).toBeNull();
        TestBed.resetTestingModule();

        const pdfFixture = await createComponent();
        expect(pdfFixture.nativeElement.querySelector('iframe')).not.toBeNull();
        expect(pdfFixture.nativeElement.querySelector('img')).toBeNull();
    });

    it('creates a preview url from the loaded pdf', async () => {
        const component = (await createComponent()).componentInstance;

        expect(URL.createObjectURL).toHaveBeenCalledWith(pdf);
        expect(component.safeFileUrl()).not.toBeNull();
    });

    it('has no preview when the pdf cannot be loaded', async () => {
        const component = (await createComponent(throwError(() => new HttpErrorResponse({ status: 404 })))).componentInstance;

        expect(component.safeFileUrl()).toBeNull();
        expect(URL.createObjectURL).not.toHaveBeenCalled();
    });

    it('releases the preview url when the page is left', async () => {
        const fixture = await createComponent();

        fixture.destroy();

        expect(URL.revokeObjectURL).toHaveBeenCalledWith('about:blank');
    });
});

describe('DocumentDetailComponent summary', () => {
    const documentService = {
        getDocumentById: vi.fn(),
        downloadDocument: vi.fn(),
        getSummary: vi.fn(),
        getText: vi.fn()
    };

    // der KI-Tab wird erst geöffnet, wenn der Test es braucht: nur dann wird die Summary geladen
    async function createComponent(summary$: Observable<string | null>, text$: Observable<string | null> = of(null)) {
        TestBed.configureTestingModule({
            providers: [
                provideRouter([]),
                { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: 'abc-123' })) } },
                { provide: DocumentService, useValue: documentService },
                { provide: NotificationService, useValue: { httpError: vi.fn() } }
            ]
        });
        documentService.getDocumentById.mockReturnValue(of({ id: 'abc-123', title: 'Rechnung', createdAt: '', tags: [] }));
        documentService.downloadDocument.mockReturnValue(of(new Blob(['%PDF-1.7'])));
        documentService.getSummary.mockReturnValue(summary$);
        documentService.getText.mockReturnValue(text$);
        const fixture = TestBed.createComponent(DocumentDetailComponent);
        fixture.detectChanges();
        await fixture.whenStable();
        return fixture;
    }

    async function openAiTab(fixture: Awaited<ReturnType<typeof createComponent>>) {
        fixture.componentInstance.activeTab.set('ai');
        fixture.detectChanges();
        await fixture.whenStable();
        fixture.detectChanges();
    }

    beforeEach(() => {
        vi.clearAllMocks();
        URL.createObjectURL = vi.fn(() => 'about:blank');
        URL.revokeObjectURL = vi.fn();
    });

    afterEach(() => vi.useRealTimers());

    it('does not load the summary while the ai tab is closed', async () => {
        await createComponent(of('Text'));

        expect(documentService.getSummary).not.toHaveBeenCalled();
    });

    it('shows the summary as soon as it exists', async () => {
        const fixture = await createComponent(of('Kurze Zusammenfassung'));

        await openAiTab(fixture);

        expect(documentService.getSummary).toHaveBeenCalledWith('abc-123');
        expect(fixture.componentInstance.summaryState()).toEqual({ status: 'ready', text: 'Kurze Zusammenfassung' });
        expect(fixture.nativeElement.textContent).toContain('Kurze Zusammenfassung');
    });

    it('shows the OCR text in the ai tab', async () => {
        const fixture = await createComponent(of(null), of('Hello World'));

        await openAiTab(fixture);

        expect(documentService.getText).toHaveBeenCalledWith('abc-123');
        expect(fixture.nativeElement.querySelector('#ocr-text').value).toBe('Hello World');
    });

    it('does not load the OCR text while the ai tab is closed', async () => {
        await createComponent(of(null), of('Hello World'));

        expect(documentService.getText).not.toHaveBeenCalled();
    });

    it('shows a hint without an error when there is no OCR text yet', async () => {
        const fixture = await createComponent(of(null), of(null));

        await openAiTab(fixture);

        expect(fixture.nativeElement.querySelector('#ocr-text').value).toBe('Noch kein OCR Text verfügbar.');
        expect(fixture.componentInstance.textErrorMessage()).toBeNull();
    });

    it('shows an error message when the OCR text cannot be loaded', async () => {
        const fixture = await createComponent(of(null), throwError(() => new HttpErrorResponse({ status: 503 })));

        await openAiTab(fixture);

        expect(fixture.componentInstance.textErrorMessage())
            .toBe('Das Laden des OCR-Texts ist derzeit nicht verfügbar. Bitte versuche es später erneut.');
    });

    it('shows a waiting state while the backend has no summary yet', async () => {
        const fixture = await createComponent(of(null));

        await openAiTab(fixture);

        expect(fixture.componentInstance.summaryState().status).toBe('pending');
        expect(fixture.nativeElement.textContent).toContain('wird erstellt');
    });

    it('shows an error message when the summary cannot be loaded', async () => {
        const fixture = await createComponent(throwError(() => new HttpErrorResponse({ status: 503 })));

        await openAiTab(fixture);

        expect(fixture.componentInstance.summaryErrorMessage())
            .toBe('Das Laden der Zusammenfassung ist derzeit nicht verfügbar. Bitte versuche es später erneut.');
        expect(fixture.nativeElement.textContent).toContain('nicht verfügbar');
    });

    it('stops waiting after the maximum number of polls and offers to check again', async () => {
        const request = vi.fn(() => of(null)); // wird bei jedem (Wieder-)Abonnieren aufgerufen = eine HTTP-Anfrage
        const fixture = await createComponent(defer(request));
        vi.useFakeTimers(); // erst jetzt: whenStable() kommt mit Fake-Timern nicht zurück

        fixture.componentInstance.activeTab.set('ai');
        fixture.detectChanges();
        await vi.advanceTimersByTimeAsync(3000 * 25);
        fixture.detectChanges();

        expect(fixture.componentInstance.summaryState().status).toBe('timeout');
        expect(request).toHaveBeenCalledTimes(20);
        expect(fixture.nativeElement.textContent).toContain('Erneut prüfen');
    });

    it('keeps polling until the summary appears and then stops', async () => {
        const answers: (string | null)[] = [null, null, 'Fertig'];
        let call = 0;
        const request = vi.fn(() => of(answers[call++] ?? null));
        const fixture = await createComponent(defer(request));
        vi.useFakeTimers();

        fixture.componentInstance.activeTab.set('ai');
        fixture.detectChanges();
        await vi.advanceTimersByTimeAsync(3000 * 10);
        fixture.detectChanges();

        expect(fixture.componentInstance.summaryState()).toEqual({ status: 'ready', text: 'Fertig' });
        expect(request).toHaveBeenCalledTimes(3); // danach keine weiteren Anfragen
    });

    it('stops polling when the user leaves the ai tab', async () => {
        const request = vi.fn(() => of(null));
        const fixture = await createComponent(defer(request));
        vi.useFakeTimers();

        fixture.componentInstance.activeTab.set('ai');
        fixture.detectChanges();
        await vi.advanceTimersByTimeAsync(3000 * 2);
        fixture.componentInstance.activeTab.set('metadata');
        fixture.detectChanges();
        const callsAtLeave = request.mock.calls.length;
        await vi.advanceTimersByTimeAsync(3000 * 10);

        expect(request.mock.calls.length).toBeLessThanOrEqual(callsAtLeave + 1); // höchstens noch die Antwort im Flug
    });

    it('checks again on request after the timeout and shows the summary that arrived meanwhile', async () => {
        let summary: string | null = null;
        const request = vi.fn(() => of(summary));
        const fixture = await createComponent(defer(request));
        vi.useFakeTimers();

        fixture.componentInstance.activeTab.set('ai');
        fixture.detectChanges();
        await vi.advanceTimersByTimeAsync(3000 * 25);
        expect(fixture.componentInstance.summaryState().status).toBe('timeout');

        summary = 'Jetzt da';
        fixture.componentInstance.summaryResource.reload();
        await vi.advanceTimersByTimeAsync(10);
        fixture.detectChanges();

        expect(fixture.componentInstance.summaryState()).toEqual({ status: 'ready', text: 'Jetzt da' });
    });

    it('shows summary text containing html as plain text', async () => {
        const fixture = await createComponent(of('<img src=x onerror=alert(1)> <b>fett</b>'));

        await openAiTab(fixture);

        expect(fixture.nativeElement.querySelector('img')).toBeNull();
        expect(fixture.nativeElement.textContent).toContain('<b>fett</b>');
    });

    it('shows a not-found message when the document was deleted meanwhile', async () => {
        const fixture = await createComponent(throwError(() => new HttpErrorResponse({ status: 404 })));

        await openAiTab(fixture);

        expect(fixture.componentInstance.summaryErrorMessage()).toContain('nicht gefunden');
    });
});
