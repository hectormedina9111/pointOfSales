import { Component, provideZonelessChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';

import { TranslationService } from '../../../core/i18n/translation.service';
import { StepComponent, StepperComponent } from './stepper';

@Component({
  selector: 'app-stepper-host',
  imports: [ReactiveFormsModule, StepperComponent, StepComponent],
  template: `
    <app-stepper (finish)="finishCount = finishCount + 1">
      <app-step labelKey="test.step.name" [controls]="nameControls">
        <input id="name" [formControl]="name" [class.is-invalid]="name.touched && name.invalid" />
      </app-step>
      <app-step labelKey="test.step.email" [controls]="emailControls">
        <input id="email" [formControl]="email" [class.is-invalid]="email.touched && email.invalid" />
      </app-step>
      <app-step labelKey="test.step.quantity" [controls]="quantityControls">
        <input id="quantity" [formControl]="quantity" [class.is-invalid]="quantity.touched && quantity.invalid" />
      </app-step>
    </app-stepper>
  `,
})
class StepperHostComponent {
  readonly name = new FormControl('', { nonNullable: true, validators: Validators.required });
  readonly email = new FormControl('', { nonNullable: true, validators: Validators.required });
  readonly quantity = new FormControl('', { nonNullable: true, validators: Validators.required });

  readonly nameControls = [this.name];
  readonly emailControls = [this.email];
  readonly quantityControls = [this.quantity];

  finishCount = 0;
}

describe('StepperComponent', () => {
  let fixture: ComponentFixture<StepperHostComponent>;
  let host: StepperHostComponent;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [StepperHostComponent],
      providers: [
        provideZonelessChangeDetection(),
        // The translate pipe only needs the key back, so a stub avoids loading a dictionary over HTTP.
        { provide: TranslationService, useValue: { translate: (key: string) => key } },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(StepperHostComponent);
    host = fixture.componentInstance;
    await settle();
  });

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
  }

  function inputElement(id: string): HTMLInputElement | null {
    return fixture.nativeElement.querySelector(`#${id}`);
  }

  function buttonWithText(text: string): HTMLButtonElement | undefined {
    const buttons = Array.from<HTMLButtonElement>(fixture.nativeElement.querySelectorAll('button'));
    return buttons.find((button) => button.textContent?.trim() === text);
  }

  async function clickButton(text: string): Promise<void> {
    buttonWithText(text)?.click();
    await settle();
  }

  it('shows only the first step initially', () => {
    expect(inputElement('name')).not.toBeNull();
    expect(inputElement('email')).toBeNull();
    expect(inputElement('quantity')).toBeNull();
  });

  it('renders every step label through its translation key', () => {
    const labels = fixture.nativeElement.querySelector('ol')?.textContent ?? '';

    expect(labels).toContain('test.step.name');
    expect(labels).toContain('test.step.email');
    expect(labels).toContain('test.step.quantity');
  });

  it('does not advance while the current step has invalid controls', async () => {
    await clickButton('stepper.next');

    expect(inputElement('name')).not.toBeNull();
    expect(inputElement('email')).toBeNull();
  });

  it('marks the invalid controls as touched and shows the warning when next is blocked', async () => {
    await clickButton('stepper.next');

    expect(host.name.touched).toBe(true);
    expect(inputElement('name')?.classList).toContain('is-invalid');
    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain('stepper.invalid');
  });

  it('moves the focus to the first invalid control when next is blocked', async () => {
    await clickButton('stepper.next');

    expect(document.activeElement).toBe(inputElement('name'));
  });

  it('advances to the next step when the current step is valid', async () => {
    host.name.setValue('Ana');
    await clickButton('stepper.next');

    expect(inputElement('name')).toBeNull();
    expect(inputElement('email')).not.toBeNull();
  });

  it('shows no back button on the first step', () => {
    expect(buttonWithText('stepper.back')).toBeUndefined();
  });

  it('goes back to the previous step and keeps its value', async () => {
    host.name.setValue('Ana');
    await clickButton('stepper.next');
    await clickButton('stepper.back');

    expect(inputElement('name')?.value).toBe('Ana');
    expect(inputElement('email')).toBeNull();
  });

  it('emits finish only when the save button is pressed and every step is valid', async () => {
    host.name.setValue('Ana');
    await clickButton('stepper.next');
    host.email.setValue('ana@example.com');
    await clickButton('stepper.next');
    host.quantity.setValue('2');
    await settle();

    await clickButton('common.save');

    expect(host.finishCount).toBe(1);
  });

  it('does not emit finish and returns to the invalid step when an earlier step became invalid', async () => {
    host.name.setValue('Ana');
    await clickButton('stepper.next');
    host.email.setValue('ana@example.com');
    await clickButton('stepper.next');
    host.quantity.setValue('2');
    await settle();

    // Invalidate an earlier step while the summary step is still shown.
    host.name.setValue('');
    await clickButton('common.save');

    expect(host.finishCount).toBe(0);
    expect(inputElement('name')).not.toBeNull();
    expect(host.name.touched).toBe(true);
  });
});
