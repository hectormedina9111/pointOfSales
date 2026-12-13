import { Component } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { TranslationService } from '../../core/i18n/translation.service';
import { TranslatePipe } from './translate.pipe';

const SPANISH = {
  'test.hello': 'Hola',
  'test.store': 'Tienda {number} de {total}',
};

const ENGLISH = {
  'test.hello': 'Hello',
  'test.store': 'Store {number} of {total}',
};

@Component({
  imports: [TranslatePipe],
  template: `
    <p data-testid="hello">{{ 'test.hello' | translate }}</p>
    <p data-testid="store">{{ 'test.store' | translate: { number: 2, total: 5 } }}</p>
    <p data-testid="missing">{{ 'test.missing' | translate }}</p>
  `,
})
class HostComponent {}

describe('TranslatePipe', () => {
  let fixture: ComponentFixture<HostComponent>;
  let translation: TranslationService;
  let http: HttpTestingController;

  const text = (testId: string): string =>
    (fixture.nativeElement as HTMLElement).querySelector(`[data-testid="${testId}"]`)?.textContent ?? '';

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideZonelessChangeDetection(), provideHttpClient(), provideHttpClientTesting()],
    });
    translation = TestBed.inject(TranslationService);
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(HostComponent);
  });

  afterEach(() => {
    localStorage.clear();
  });

  it('shows the key until the dictionary is loaded, then the translated text', async () => {
    fixture.detectChanges();
    expect(text('hello')).toBe('test.hello');

    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;
    fixture.detectChanges();

    expect(text('hello')).toBe('Hola');
  });

  it('interpolates the parameters passed to the pipe', async () => {
    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    fixture.detectChanges();

    expect(text('store')).toBe('Tienda 2 de 5');
  });

  it('shows the key when the dictionary has no such entry', async () => {
    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;

    fixture.detectChanges();

    expect(text('missing')).toBe('test.missing');
  });

  it('updates the rendered text when the language changes', async () => {
    const loading = translation.load();
    http.expectOne('/i18n/es.json').flush(SPANISH);
    await loading;
    fixture.detectChanges();
    expect(text('hello')).toBe('Hola');

    const switching = translation.setLanguage('en');
    http.expectOne('/i18n/en.json').flush(ENGLISH);
    await switching;
    fixture.detectChanges();

    expect(text('hello')).toBe('Hello');
    expect(text('store')).toBe('Store 2 of 5');
  });
});
