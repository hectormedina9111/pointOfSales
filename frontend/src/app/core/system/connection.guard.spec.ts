import { signal, provideZonelessChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';

import { connectionGuard } from './connection.guard';
import { StoreConnectionService } from './store-connection.service';

describe('connectionGuard', () => {
  let allowsAccess: ReturnType<typeof signal<boolean>>;

  beforeEach(() => {
    allowsAccess = signal(true);

    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: StoreConnectionService, useValue: { allowsAccess } },
      ],
    });
  });

  function runGuard(): boolean | UrlTree {
    const child = {} as ActivatedRouteSnapshot;
    const state = {} as RouterStateSnapshot;
    return TestBed.runInInjectionContext(() => connectionGuard(child, state)) as boolean | UrlTree;
  }

  it('allows access when the connection service allows it', () => {
    expect(runGuard()).toBe(true);
  });

  it('redirects to the connection page when the store is not approved yet', () => {
    allowsAccess.set(false);

    const result = runGuard();

    expect(result).toBeInstanceOf(UrlTree);
    expect(TestBed.inject(Router).serializeUrl(result as UrlTree)).toBe('/connection');
  });

  it('re-evaluates when the approval state changes', () => {
    allowsAccess.set(false);
    expect(runGuard()).toBeInstanceOf(UrlTree);

    allowsAccess.set(true);
    expect(runGuard()).toBe(true);
  });
});
