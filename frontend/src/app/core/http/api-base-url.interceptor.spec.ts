import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideZonelessChangeDetection, signal } from '@angular/core';

import { AppConfigService } from '../config/app-config.service';
import { apiBaseUrlInterceptor } from './api-base-url.interceptor';

const BACKEND = 'http://192.168.56.10:8080';

describe('apiBaseUrlInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let baseUrl: ReturnType<typeof signal<string>>;

  beforeEach(() => {
    baseUrl = signal(BACKEND);
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideHttpClient(withInterceptors([apiBaseUrlInterceptor])),
        provideHttpClientTesting(),
        { provide: AppConfigService, useValue: { apiBaseUrl: baseUrl.asReadonly() } },
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    backend.verify();
  });

  it('prefixes relative /api/ URLs with the configured backend address', () => {
    http.get('/api/v1/products').subscribe();

    backend.expectOne(`${BACKEND}/api/v1/products`).flush({});
  });

  it('keeps the query string and HTTP method of /api/ requests', () => {
    http.post('/api/v1/products?page=2', {}).subscribe();

    const request = backend.expectOne(`${BACKEND}/api/v1/products?page=2`);
    expect(request.request.method).toBe('POST');
    request.flush({});
  });

  it('leaves absolute URLs untouched', () => {
    http.get('https://example.test/api/v1/products').subscribe();

    backend.expectOne('https://example.test/api/v1/products').flush({});
  });

  it('leaves non-/api/ relative URLs such as translation files untouched', () => {
    http.get('/i18n/es.json').subscribe();

    backend.expectOne('/i18n/es.json').flush({});
  });

  it('leaves the runtime config request untouched', () => {
    http.get('/config.json').subscribe();

    backend.expectOne('/config.json').flush({});
  });

  it('keeps /api/ URLs relative when the backend address is empty (same origin)', () => {
    baseUrl.set('');

    http.get('/api/v1/products').subscribe();

    backend.expectOne('/api/v1/products').flush({});
  });

  it('reads the base address at request time, not when the interceptor is created', () => {
    baseUrl.set('http://192.168.56.11:8080');

    http.get('/api/v1/products').subscribe();

    backend.expectOne('http://192.168.56.11:8080/api/v1/products').flush({});
  });
});
