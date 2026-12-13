import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { LanguageService } from './language.service';
import { TranslationService } from './translation.service';

const SPANISH = {
  'test.hello': 'Hola',
  'test.store': 'Tienda {number}',
  'test.repeat': '{name} y {name}',
  'test.two': 'Del {min} al {max}',
  'test.partial': 'Hola {name}, falta {missing}',
};

const ENGLISH = {
  'test.hello': 'Hello',
  'test.store': 'Store {number}',
  'test.repeat': '{name} and {name}',
  'test.two': 'From {min} to {max}',
  'test.partial': 'Hi {name}, missing {missing}',
};

function setup() {
  TestBed.configureTestingModule({
    providers: [provideZonelessChangeDetection(), provideHttpClient(), provideHttpClientTesting()],
  });
  return {
    translation: TestBed.inject(TranslationService),
    language: TestBed.inject(LanguageService),
    http: TestBed.inject(HttpTestingController),
  };
}

describe('TranslationService', () => {
  beforeEach(() => {
    localStorage.clear();
    document.documentElement.lang = '';
  });

  afterEach(() => {
    vi.restoreAllMocks();
    localStorage.clear();
  });

  it('loads the Spanish dictionary by default', async () => {
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    expect(translation.translate('test.hello')).toBe('Hola');
    expect(translation.has('test.hello')).toBe(true);
    http.verify();
  });

  it('loads the dictionary of the language saved in localStorage', async () => {
    localStorage.setItem('pos.language', 'en');
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/en.json').flush(ENGLISH);
    await loading;

    expect(translation.translate('test.hello')).toBe('Hello');
    http.verify();
  });

  it('returns the key itself when the key is missing from the dictionary', async () => {
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    expect(translation.translate('test.unknown.key')).toBe('test.unknown.key');
    expect(translation.has('test.unknown.key')).toBe(false);
  });

  it('returns the key before any dictionary has been loaded', () => {
    const { translation } = setup();

    expect(translation.translate('test.hello')).toBe('test.hello');
    expect(translation.has('test.hello')).toBe(false);
  });

  it('does not report inherited object properties as translated keys', async () => {
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    expect(translation.has('toString')).toBe(false);
  });

  it('returns the text unchanged when no parameters are given', async () => {
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    expect(translation.translate('test.store')).toBe('Tienda {number}');
  });

  it('replaces each {name} marker with the matching parameter, numbers included', async () => {
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    expect(translation.translate('test.store', { number: 3 })).toBe('Tienda 3');
    expect(translation.translate('test.two', { min: 1, max: 9 })).toBe('Del 1 al 9');
  });

  it('replaces every occurrence of a repeated marker', async () => {
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    expect(translation.translate('test.repeat', { name: 'Ana' })).toBe('Ana y Ana');
  });

  it('keeps markers that have no matching parameter', async () => {
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    expect(translation.translate('test.partial', { name: 'Ana' })).toBe('Hola Ana, falta {missing}');
  });

  it('switches language, saves it and loads /i18n/en.json', async () => {
    const { translation, language, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    const switching = translation.setLanguage('en');
    http.expectOne('/i18n/en.json').flush(ENGLISH);
    await switching;

    expect(language.current()).toBe('en');
    expect(localStorage.getItem('pos.language')).toBe('en');
    expect(translation.translate('test.hello')).toBe('Hello');
    expect(translation.translate('test.store', { number: 2 })).toBe('Store 2');
    http.verify();
  });

  it('keeps showing the previous language until the new dictionary arrives', async () => {
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    const switching = translation.setLanguage('en');
    expect(translation.translate('test.hello')).toBe('Hola');

    http.expectOne('/i18n/en.json').flush(ENGLISH);
    await switching;
    expect(translation.translate('test.hello')).toBe('Hello');
  });

  it('ignores a dictionary that arrives after the language was changed again', async () => {
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    const toEnglish = translation.setLanguage('en');
    const backToSpanish = translation.setLanguage('es');

    http.expectOne('/i18n/es.json').flush(SPANISH);
    await backToSpanish;
    http.expectOne('/i18n/en.json').flush(ENGLISH);
    await toEnglish;

    expect(translation.translate('test.hello')).toBe('Hola');
  });

  it('resolves without throwing and shows keys when the dictionary request fails', async () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush('Not found', { status: 404, statusText: 'Not Found' });

    await expect(loading).resolves.toBeUndefined();
    expect(translation.translate('test.hello')).toBe('test.hello');
    expect(warn).toHaveBeenCalledWith(expect.stringContaining('"es"'));
  });

  it('keeps the previous dictionary when switching to a language that fails to load', async () => {
    vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    const { translation, http } = setup();

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    const switching = translation.setLanguage('en');
    http.expectOne('/i18n/en.json').flush('Server error', { status: 500, statusText: 'Server Error' });
    await switching;

    expect(translation.translate('test.hello')).toBe('Hola');
  });
});
