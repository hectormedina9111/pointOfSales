import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideZonelessChangeDetection } from '@angular/core';

import { LanguageService } from '../i18n/language.service';
import { languageInterceptor } from './language.interceptor';

const STORAGE_KEY = 'pos.language';

describe('languageInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideHttpClient(withInterceptors([languageInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    backend.verify();
    localStorage.clear();
  });

  it('sends Spanish in Accept-Language when nothing is stored (default language)', () => {
    http.get('/api/v1/products').subscribe();

    const request = backend.expectOne('/api/v1/products');
    expect(request.request.headers.get('Accept-Language')).toBe('es');
    request.flush({});
  });

  it('sends the language stored in localStorage', () => {
    localStorage.setItem(STORAGE_KEY, 'en');

    http.get('/api/v1/products').subscribe();

    const request = backend.expectOne('/api/v1/products');
    expect(request.request.headers.get('Accept-Language')).toBe('en');
    request.flush({});
  });

  it('falls back to Spanish when the stored language is not supported', () => {
    localStorage.setItem(STORAGE_KEY, 'fr');

    http.get('/api/v1/products').subscribe();

    const request = backend.expectOne('/api/v1/products');
    expect(request.request.headers.get('Accept-Language')).toBe('es');
    request.flush({});
  });

  it('sends the new language on requests made after the language changes', () => {
    const language = TestBed.inject(LanguageService);
    http.get('/api/v1/products').subscribe();
    backend.expectOne('/api/v1/products').flush({});

    language.set('en');
    http.get('/api/v1/products').subscribe();

    const request = backend.expectOne('/api/v1/products');
    expect(request.request.headers.get('Accept-Language')).toBe('en');
    request.flush({});
  });

  it('adds Accept-Language to every request, including non-API URLs', () => {
    http.get('/i18n/en.json').subscribe();

    const request = backend.expectOne('/i18n/en.json');
    expect(request.request.headers.get('Accept-Language')).toBe('es');
    request.flush({});
  });
});
