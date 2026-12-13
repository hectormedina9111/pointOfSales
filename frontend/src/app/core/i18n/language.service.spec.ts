import { TestBed } from '@angular/core/testing';
import { provideZonelessChangeDetection } from '@angular/core';

import { LANGUAGES, LanguageService } from './language.service';

const STORAGE_KEY = 'pos.language';

function createService(): LanguageService {
  TestBed.configureTestingModule({ providers: [provideZonelessChangeDetection()] });
  return TestBed.inject(LanguageService);
}

describe('LanguageService', () => {
  beforeEach(() => {
    localStorage.clear();
    document.documentElement.lang = '';
  });

  afterEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it('lists Spanish and English as the supported languages', () => {
    expect(LANGUAGES).toEqual(['es', 'en']);
  });

  it('defaults to Spanish when nothing is stored', () => {
    const service = createService();

    expect(service.current()).toBe('es');
    expect(document.documentElement.lang).toBe('es');
  });

  it('reads the language stored in localStorage', () => {
    localStorage.setItem(STORAGE_KEY, 'en');

    const service = createService();

    expect(service.current()).toBe('en');
    expect(document.documentElement.lang).toBe('en');
  });

  it('falls back to Spanish when the stored value is not a supported language', () => {
    localStorage.setItem(STORAGE_KEY, 'fr');

    const service = createService();

    expect(service.current()).toBe('es');
  });

  it('saves the new language to localStorage and updates the document language', () => {
    const service = createService();

    service.set('en');

    expect(service.current()).toBe('en');
    expect(localStorage.getItem(STORAGE_KEY)).toBe('en');
    expect(document.documentElement.lang).toBe('en');
  });

  it('defaults to Spanish when reading localStorage throws', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('Access denied', 'SecurityError');
    });

    let service: LanguageService | undefined;
    expect(() => (service = createService())).not.toThrow();

    expect(service?.current()).toBe('es');
  });

  it('still switches the language when writing to localStorage throws', () => {
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new DOMException('Quota exceeded', 'QuotaExceededError');
    });
    const service = createService();

    expect(() => service.set('en')).not.toThrow();

    expect(service.current()).toBe('en');
    expect(document.documentElement.lang).toBe('en');
  });
});
