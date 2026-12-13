import { Component, provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { TranslationService } from '../../../core/i18n/translation.service';
import { FieldLabelComponent } from './field-label';

@Component({
  selector: 'app-field-label-host',
  imports: [FieldLabelComponent],
  template: `
    <app-field-label targetId="user-name" [required]="required">{{ 'user.name' }}</app-field-label>
  `,
})
class FieldLabelHostComponent {
  required = false;
}

describe('FieldLabelComponent', () => {
  let fixture: ComponentFixture<FieldLabelHostComponent>;
  let host: FieldLabelHostComponent;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [FieldLabelHostComponent],
      providers: [
        provideZonelessChangeDetection(),
        // The translate pipe only needs the key back, so a stub avoids loading a dictionary over HTTP.
        { provide: TranslationService, useValue: { translate: (key: string) => key } },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(FieldLabelHostComponent);
    host = fixture.componentInstance;
  });

  function labelElement(): HTMLLabelElement {
    return fixture.nativeElement.querySelector('label');
  }

  async function render(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('renders the label text as projected content', async () => {
    await render();

    expect(labelElement().textContent).toContain('user.name');
  });

  it('points the label at the target control through the for attribute', async () => {
    await render();

    expect(labelElement().getAttribute('for')).toBe('user-name');
  });

  it('does not show the required marker when required is false', async () => {
    host.required = false;
    await render();

    expect(fixture.nativeElement.querySelector('.text-danger')).toBeNull();
    expect(fixture.nativeElement.querySelector('.visually-hidden')).toBeNull();
  });

  it('shows a red asterisk hidden from screen readers when required is true', async () => {
    host.required = true;
    await render();

    const marker = fixture.nativeElement.querySelector('span.text-danger') as HTMLElement;
    expect(marker).not.toBeNull();
    expect(marker.textContent?.trim()).toBe('*');
    expect(marker.getAttribute('aria-hidden')).toBe('true');
  });

  it('adds the screen-reader required text when required is true', async () => {
    host.required = true;
    await render();

    const hint = fixture.nativeElement.querySelector('span.visually-hidden') as HTMLElement;
    expect(hint).not.toBeNull();
    expect(hint.textContent).toContain('form.requiredHint');
  });
});
