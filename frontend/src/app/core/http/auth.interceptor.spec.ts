import { HttpClient, HttpErrorResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Observable, of, throwError } from 'rxjs';

import { AuthService } from '../auth/auth.service';
import { authInterceptor } from './auth.interceptor';

const OLD_TOKEN = 'access-old';
const NEW_TOKEN = 'access-new';

/** Solo lo que usa el interceptor: el token actual y la renovación tras un 401. */
class FakeAuthService {
  token: string | null = OLD_TOKEN;
  readonly accessToken = vi.fn((): string | null => this.token);
  readonly refreshAfterUnauthorized = vi.fn((_failedToken: string): Observable<void> => of(undefined));
}

describe('authInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let auth: FakeAuthService;

  beforeEach(() => {
    auth = new FakeAuthService();
    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: auth },
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    backend.verify();
  });

  describe('Authorization header', () => {
    it('adds a Bearer header to /api/ requests when there is a token', () => {
      http.get('/api/v1/products').subscribe();

      const request = backend.expectOne('/api/v1/products');
      expect(request.request.headers.get('Authorization')).toBe(`Bearer ${OLD_TOKEN}`);
      request.flush({});
    });

    it('sends no Authorization header when there is no token', () => {
      auth.token = null;

      http.get('/api/v1/products').subscribe();

      const request = backend.expectOne('/api/v1/products');
      expect(request.request.headers.has('Authorization')).toBe(false);
      request.flush({});
    });

    it('does not send the token to /api/v1/auth/ endpoints', () => {
      http.post('/api/v1/auth/login', {}).subscribe();

      const request = backend.expectOne('/api/v1/auth/login');
      expect(request.request.headers.has('Authorization')).toBe(false);
      request.flush({});
    });

    it('does not add the token to requests outside /api/', () => {
      http.get('/i18n/es.json').subscribe();

      const request = backend.expectOne('/i18n/es.json');
      expect(request.request.headers.has('Authorization')).toBe(false);
      request.flush({});
    });
  });

  describe('401 responses', () => {
    it('refreshes the session once and retries the request with the new token', () => {
      auth.refreshAfterUnauthorized.mockImplementation(() => {
        auth.token = NEW_TOKEN;
        return of(undefined);
      });
      let body: unknown;
      http.get('/api/v1/products').subscribe((response) => (body = response));

      backend.expectOne('/api/v1/products').flush({}, { status: 401, statusText: 'Unauthorized' });

      expect(auth.refreshAfterUnauthorized).toHaveBeenCalledTimes(1);
      expect(auth.refreshAfterUnauthorized).toHaveBeenCalledWith(OLD_TOKEN);
      const retry = backend.expectOne('/api/v1/products');
      expect(retry.request.headers.get('Authorization')).toBe(`Bearer ${NEW_TOKEN}`);
      retry.flush({ items: [] });
      expect(body).toEqual({ items: [] });
    });

    it('propagates the refresh error and does not retry when the refresh fails', () => {
      const refreshError = new HttpErrorResponse({ status: 401, url: '/api/v1/auth/refresh' });
      auth.refreshAfterUnauthorized.mockImplementation(() => throwError(() => refreshError));
      let received: unknown;
      http.get('/api/v1/products').subscribe({ error: (error: unknown) => (received = error) });

      backend.expectOne('/api/v1/products').flush({}, { status: 401, statusText: 'Unauthorized' });

      expect(received).toBe(refreshError);
      expect(auth.refreshAfterUnauthorized).toHaveBeenCalledTimes(1);
      backend.expectNone(() => true);
    });

    it('does not try to refresh when the failed request carried no token', () => {
      auth.token = null;
      let received: unknown;
      http.get('/api/v1/products').subscribe({ error: (error: unknown) => (received = error) });

      backend.expectOne('/api/v1/products').flush({}, { status: 401, statusText: 'Unauthorized' });

      expect(auth.refreshAfterUnauthorized).not.toHaveBeenCalled();
      expect(received).toBeInstanceOf(HttpErrorResponse);
    });

    it('does not refresh on errors other than 401', () => {
      let received: unknown;
      http.get('/api/v1/products').subscribe({ error: (error: unknown) => (received = error) });

      backend.expectOne('/api/v1/products').flush({}, { status: 500, statusText: 'Server Error' });

      expect(auth.refreshAfterUnauthorized).not.toHaveBeenCalled();
      expect(received).toBeInstanceOf(HttpErrorResponse);
    });

    it('passes a second 401 from the retried request to the caller without refreshing again', () => {
      auth.refreshAfterUnauthorized.mockImplementation(() => {
        auth.token = NEW_TOKEN;
        return of(undefined);
      });
      let received: unknown;
      http.get('/api/v1/products').subscribe({ error: (error: unknown) => (received = error) });

      backend.expectOne('/api/v1/products').flush({}, { status: 401, statusText: 'Unauthorized' });
      backend.expectOne('/api/v1/products').flush({}, { status: 401, statusText: 'Unauthorized' });

      expect(auth.refreshAfterUnauthorized).toHaveBeenCalledTimes(1);
      expect(received).toBeInstanceOf(HttpErrorResponse);
      expect((received as HttpErrorResponse).status).toBe(401);
    });
  });
});
