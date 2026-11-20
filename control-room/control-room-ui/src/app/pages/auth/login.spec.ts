import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { Observable, Subject, of, throwError } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { provideTranslocoTesting } from '@/app/testing/transloco-testing';
import { AppError } from '@/app.exceptions';
import { AppStateService } from '@/app/services/app-state.service';
import { AuthService, IdentityProvider } from '@/app/services/auth.service';
import { environment } from '@/environments/environment';
import { LoginComponent } from './login';

describe('LoginComponent', () => {
  const organisationProvider: IdentityProvider = {
    id: '11111111-1111-4111-8111-111111111111',
    name: 'Contoso',
    default: false,
  };
  const microsoftProvider: IdentityProvider = {
    id: '22222222-2222-4222-8222-222222222222',
    name: 'Microsoft',
    default: true,
  };

  /**
   * Create the page with the given inputs and identity providers, and return the
   * collaborators the test asserts against.
   */
  function render(
    options: {
      inputs?: Record<string, string>;
      providers?: IdentityProvider[];
      source?: Observable<IdentityProvider[]>;
      fail?: boolean;
      setOrganisation?: ReturnType<typeof vi.fn>;
    } = {},
  ) {
    const setOrganisation = options.setOrganisation ?? vi.fn();
    const navigateByUrl = vi.fn().mockResolvedValue(true);
    const getIdentityProviders = vi.fn();

    if (options.fail) {
      getIdentityProviders.mockReturnValue(throwError(() => new AppError('Failed to get identity providers')));
    } else {
      getIdentityProviders.mockReturnValue(options.source ?? of(options.providers ?? []));
    }

    TestBed.configureTestingModule({
      imports: [LoginComponent, provideTranslocoTesting()],
      providers: [
        { provide: AppStateService, useValue: { setOrganisation } },
        { provide: AuthService, useValue: { getIdentityProviders } },
        { provide: Router, useValue: { navigateByUrl } },
      ],
    });

    const fixture = TestBed.createComponent(LoginComponent);
    const contentReady: boolean[] = [];
    fixture.componentInstance.contentReady.subscribe((ready) => contentReady.push(ready));
    for (const [name, value] of Object.entries(options.inputs ?? {})) {
      fixture.componentRef.setInput(name, value);
    }
    fixture.detectChanges();
    return { fixture, setOrganisation, navigateByUrl, contentReady };
  }

  /** Return the rendered provider links in document order. */
  function providerLinks(fixture: ReturnType<typeof render>['fixture']): HTMLAnchorElement[] {
    const host = fixture.nativeElement as HTMLElement;
    return Array.from(host.querySelectorAll<HTMLAnchorElement>('a[data-provider]'));
  }

  it('selects the organisation supplied as an input', () => {
    // Given
    const organisation = '11111111-1111-4111-8111-111111111111';

    // When
    const { setOrganisation } = render({ inputs: { organisation } });

    // Then
    expect(setOrganisation).toHaveBeenCalledExactlyOnceWith(organisation);
  });

  it('selects the organisation before subscribing to the providers', () => {
    // Given
    const order: string[] = [];
    const setOrganisation = vi.fn(() => order.push('organisation'));
    const source = new Observable<IdentityProvider[]>((subscriber) => {
      order.push('subscribe');
      subscriber.next([microsoftProvider]);
      subscriber.complete();
    });

    // When
    render({
      inputs: { organisation: '11111111-1111-4111-8111-111111111111' },
      source,
      setOrganisation,
    });

    // Then
    expect(order).toEqual(['organisation', 'subscribe']);
  });

  it('ignores an organisation input that is not a UUID', () => {
    // Given / When
    const { setOrganisation } = render({ inputs: { organisation: 'not-a-uuid' } });

    // Then
    expect(setOrganisation).not.toHaveBeenCalled();
  });

  it('leaves the stored organisation alone when no organisation input is supplied', () => {
    // Given / When
    const { setOrganisation } = render();

    // Then
    expect(setOrganisation).not.toHaveBeenCalled();
  });

  it('renders providers only once they arrive', () => {
    // Given
    const providers$ = new Subject<IdentityProvider[]>();

    // When
    const { fixture, contentReady } = render({ source: providers$.asObservable() });

    // Then - the async pipe has not received a value yet
    expect(providerLinks(fixture)).toHaveLength(0);
    expect(contentReady).toEqual([false]);

    // When - the response arrives
    providers$.next([microsoftProvider]);
    providers$.complete();
    fixture.detectChanges();

    // Then
    expect(providerLinks(fixture)).toHaveLength(1);
    expect(contentReady).toEqual([false, true]);
  });

  it('renders the organisation methods above the public methods', () => {
    // Given / When
    const { fixture } = render({ providers: [organisationProvider, microsoftProvider] });

    // Then
    const links = providerLinks(fixture);
    expect(links).toHaveLength(2);
    expect(links[0].classList).toContain('p-button');
    expect(links[0].textContent).toContain('Continue with Contoso');
    expect(links[0].querySelector('i')?.className).toContain('pi-shield');
    expect(links[1].classList).toContain('p-button-secondary');
    expect(links[1].classList).toContain('p-button-outlined');
    expect(links[1].textContent).toContain('Continue with Microsoft');
    expect(links[1].querySelector('i')?.className).toContain('pi-microsoft');
    expect(fixture.nativeElement.textContent).toContain('or continue with');
  });

  it('omits the divider when there is only one section', () => {
    // Given / When
    const { fixture } = render({ providers: [microsoftProvider] });

    // Then
    expect(providerLinks(fixture)).toHaveLength(1);
    expect(fixture.nativeElement.textContent).not.toContain('or continue with');
  });

  it('links a provider to the sign-in endpoint with the default return path', () => {
    // Given / When
    const { fixture } = render({ providers: [microsoftProvider] });

    // Then
    const url = new URL(providerLinks(fixture)[0].getAttribute('href') ?? '', 'http://localhost');
    expect(url.pathname).toBe('/api/auth/login');
    expect(url.searchParams.get('provider')).toBe(microsoftProvider.id);
    expect(url.searchParams.get('returnUrl')).toBe('/');
  });

  it('uses the return path supplied as an input', () => {
    // Given / When
    const { fixture } = render({
      inputs: { returnUrl: '/projects/42?tab=1' },
      providers: [microsoftProvider],
    });

    // Then
    const url = new URL(providerLinks(fixture)[0].getAttribute('href') ?? '', 'http://localhost');
    expect(url.searchParams.get('returnUrl')).toBe('/projects/42?tab=1');
  });

  it('ignores a return path that would leave the application', () => {
    // Given / When
    const { fixture } = render({
      inputs: { returnUrl: '//another.example/path' },
      providers: [microsoftProvider],
    });

    // Then
    const url = new URL(providerLinks(fixture)[0].getAttribute('href') ?? '', 'http://localhost');
    expect(url.searchParams.get('returnUrl')).toBe('/');
  });

  it('forwards to the error page when the providers cannot be loaded', () => {
    // Given / When
    const { navigateByUrl } = render({ fail: true });

    // Then
    expect(navigateByUrl).toHaveBeenCalledWith(
      environment.errorPage,
      expect.objectContaining({
        state: expect.objectContaining({ title: 'Application not ready' }),
      }),
    );
  });
});
