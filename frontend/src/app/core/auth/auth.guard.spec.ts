import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { provideZonelessChangeDetection } from '@angular/core';

import { AuthService } from './auth.service';
import { authGuard } from './auth.guard';

interface AuthFake {
  isAuthenticated: ReturnType<typeof signal<boolean>>;
  mustChangePassword: ReturnType<typeof signal<boolean>>;
}

function routeWith(data: Record<string, unknown> = {}): ActivatedRouteSnapshot {
  return { data } as unknown as ActivatedRouteSnapshot;
}

const state = {} as RouterStateSnapshot;

describe('authGuard', () => {
  let auth: AuthFake;

  beforeEach(() => {
    auth = {
      isAuthenticated: signal(false),
      mustChangePassword: signal(false),
    };

    TestBed.configureTestingModule({
      providers: [
        provideZonelessChangeDetection(),
        provideRouter([]),
        { provide: AuthService, useValue: auth },
      ],
    });
  });

  function runGuard(route: ActivatedRouteSnapshot = routeWith()): boolean | UrlTree {
    return TestBed.runInInjectionContext(() => authGuard(route, state)) as boolean | UrlTree;
  }

  function serialize(result: boolean | UrlTree): string {
    expect(result).toBeInstanceOf(UrlTree);
    return TestBed.inject(Router).serializeUrl(result as UrlTree);
  }

  it('redirects to the login route when there is no session', () => {
    expect(serialize(runGuard())).toBe('/login');
  });

  it('redirects to the login route without a returnUrl query parameter', () => {
    const tree = runGuard() as UrlTree;

    expect(tree.queryParams).toEqual({});
  });

  it('redirects to login even when the route allows a pending password', () => {
    expect(serialize(runGuard(routeWith({ allowPendingPassword: true })))).toBe('/login');
  });

  it('redirects to the change-password route when the password change is pending', () => {
    auth.isAuthenticated.set(true);
    auth.mustChangePassword.set(true);

    expect(serialize(runGuard())).toBe('/change-password');
  });

  it('allows a route marked allowPendingPassword while the password change is pending', () => {
    auth.isAuthenticated.set(true);
    auth.mustChangePassword.set(true);

    expect(runGuard(routeWith({ allowPendingPassword: true }))).toBe(true);
  });

  it('does not treat a truthy but non-true allowPendingPassword as permission', () => {
    auth.isAuthenticated.set(true);
    auth.mustChangePassword.set(true);

    expect(serialize(runGuard(routeWith({ allowPendingPassword: 'yes' })))).toBe('/change-password');
  });

  it('allows the route when there is a valid session and no pending password change', () => {
    auth.isAuthenticated.set(true);

    expect(runGuard()).toBe(true);
  });

  it('allows the route with a valid session even if allowPendingPassword is set', () => {
    auth.isAuthenticated.set(true);

    expect(runGuard(routeWith({ allowPendingPassword: true }))).toBe(true);
  });

  it('re-evaluates when the session state changes', () => {
    expect(serialize(runGuard())).toBe('/login');

    auth.isAuthenticated.set(true);
    expect(runGuard()).toBe(true);
  });
});
