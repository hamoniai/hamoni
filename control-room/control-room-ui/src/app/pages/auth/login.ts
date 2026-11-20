import { AsyncPipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output } from '@angular/core';
import { Router } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';
import { Apple } from '@primeicons/angular/apple';
import { Google } from '@primeicons/angular/google';
import { Microsoft } from '@primeicons/angular/microsoft';
import { Shield } from '@primeicons/angular/shield';
import { ButtonModule } from 'primeng/button';
import { catchError, defer, map, tap, EMPTY, Observable } from 'rxjs';
import { validate as isUuid } from 'uuid';
import { LOGIN_PATH } from '@/app/constants/app.constants';
import { CardPageHeader } from '@/app/layout/component/card-page.header';
import type { CardPageLayoutContentReady } from '@/app/layout/component/card-page.layout';
import { AppStateService } from '@/app/services/app-state.service';
import { AuthService, IdentityProvider } from '@/app/services/auth.service';
import { createBackendNotReadyProblemDetails } from '@/app/services/logging.service';
import { localReturnUrl } from '@/app.util';
import { environment } from '@/environments/environment';

/**
 * The sign-in methods grouped into the two sections the page renders.
 */
interface IdentityProviderSections {
  orgIdps: IdentityProvider[];
  defaultIdps: IdentityProvider[];
  showDivider: boolean;
}

/**
 * The sign-in page.
 *
 * This is the public page for a visit without an organisation, and the
 * organisation page when `organisation` is supplied in the query string. The
 * page shows the sign-in methods the backend offers for the organisation in
 * context, with the methods the organisation configures itself above the
 * methods it inherits from the default organisation.
 *
 * The card page layout supplies the page shell, the width and the legal footer;
 * the card page header supplies the identity and the heading.
 */
@Component({
  selector: 'app-login',
  standalone: true,
  imports: [Apple, AsyncPipe, ButtonModule, CardPageHeader, Google, Microsoft, Shield, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <section
      class="w-full rounded-lg border border-border bg-surface p-8 max-[560px]:rounded-md max-[560px]:p-6"
      aria-labelledby="card-page-title"
      *transloco="let t"
    >
      <card-page-header>
        <span card-page-title>{{ t('pages.login.title') }}</span>
      </card-page-header>

      <p class="mt-3 max-w-[54ch] text-body leading-[1.65] text-muted text-pretty break-words">
        {{ t('pages.login.description') }}
      </p>

      @if (identityProviders$ | async; as sections) {
        <div class="mt-7">

          @if (sections.orgIdps.length > 0) {
            <div class="flex flex-col gap-[10px]">
              @for (provider of sections.orgIdps; track provider.id) {
                <button
                  pButton
                  type="button"
                  class="relative flex h-touch w-full items-center justify-center rounded-md border border-accent bg-accent text-body font-semibold text-bg hover:border-accent-hover hover:bg-accent-hover"
                  [attr.data-provider]="provider.id"
                  (click)="startLogin(provider)"
                >
                  @switch (providerIconName(provider)) {
                    @case ('microsoft') {
                      <svg data-p-icon="microsoft" class="absolute left-4 h-4 w-4" aria-hidden="true"></svg>
                    }
                    @case ('google') {
                      <svg data-p-icon="google" class="absolute left-4 h-4 w-4" aria-hidden="true"></svg>
                    }
                    @case ('apple') {
                      <svg data-p-icon="apple" class="absolute left-4 h-4 w-4" aria-hidden="true"></svg>
                    }
                    @default {
                      <svg data-p-icon="shield" class="absolute left-4 h-4 w-4" aria-hidden="true"></svg>
                    }
                  }
                  {{ t('pages.login.components.providers.continueWith', { name: provider.name }) }}
                </button>
              }
            </div>
          }

          @if (sections.showDivider) {
            <div class="my-[18px] flex items-center gap-3">
              <span class="h-px flex-1 bg-border"></span>
              <span class="text-cap uppercase tracking-[0.07em] text-muted">{{
                t('pages.login.components.providers.divider')
              }}</span>
              <span class="h-px flex-1 bg-border"></span>
            </div>
          }

          @if (sections.defaultIdps.length > 0) {
            <div class="flex flex-col gap-[10px]">
              @for (provider of sections.defaultIdps; track provider.id) {
                <button
                  pButton
                  type="button"
                  class="relative flex h-touch w-full items-center justify-center rounded-md border border-border bg-bg text-body font-medium text-fg hover:border-muted hover:bg-raise"
                  [attr.data-provider]="provider.id"
                  (click)="startLogin(provider)"
                >
                  @switch (providerIconName(provider)) {
                    @case ('microsoft') {
                      <svg data-p-icon="microsoft" class="absolute left-4 h-4 w-4" aria-hidden="true"></svg>
                    }
                    @case ('google') {
                      <svg data-p-icon="google" class="absolute left-4 h-4 w-4" aria-hidden="true"></svg>
                    }
                    @case ('apple') {
                      <svg data-p-icon="apple" class="absolute left-4 h-4 w-4" aria-hidden="true"></svg>
                    }
                    @default {
                      <svg data-p-icon="shield" class="absolute left-4 h-4 w-4" aria-hidden="true"></svg>
                    }
                  }
                  {{ t('pages.login.components.providers.continueWith', { name: provider.name }) }}
                </button>
              }
            </div>
          }
        </div>
      }
    </section>
  `,
})
export class LoginComponent implements CardPageLayoutContentReady {
  readonly #appState = inject(AppStateService);
  readonly #auth = inject(AuthService);
  readonly #router = inject(Router);

  /** The organisation to sign in to, when the link supplies one. */
  readonly organisation = input<string>();

  /** The local path to return to after a successful sign-in. */
  readonly returnUrl = input<string>();

  /** Whether the sign-in content is ready to render. */
  readonly contentReady = output<boolean>();

  /** The sanitised local path to return to. */
  readonly #localReturnUrl = computed(() => localReturnUrl(this.returnUrl()));

  /**
   * The sign-in methods, grouped for the two sections the page renders. The
   * async pipe owns the subscription; the response is never copied into a
   * signal.
   */
  readonly identityProviders$: Observable<IdentityProviderSections> = defer(() => {
    this.contentReady.emit(false);
    return this.#auth.getIdentityProviders();
  }).pipe(
    map((providers) => {
      const orgIdps = providers.filter((provider) => !provider.default);
      const defaultIdps = providers.filter((provider) => provider.default);

      return {
        orgIdps,
        defaultIdps,
        showDivider: orgIdps.length > 0 && defaultIdps.length > 0,
      };
    }),
    tap(() => this.contentReady.emit(true)),
    catchError(() => {
      // The service has already logged the failure. Sign-in cannot continue, so
      // show the shared error page with the general backend problem.
      void this.#router.navigateByUrl(environment.errorPage, {
        state: createBackendNotReadyProblemDetails(),
      });

      return EMPTY;
    }),
  );

  constructor() {
    // A client can link straight to an organisation's sign-in page. An absent or
    // invalid identifier is ignored, so the currently stored organisation (if
    // any) is left untouched.
    effect(() => {
      const organisation = this.organisation();
      if (organisation && isUuid(organisation)) {
        this.#appState.setOrganisation(organisation);
      }
    });
  }

  /**
   * Build the browser URL that starts the sign-in flow for a provider.
   * @param provider The provider to sign in with.
   * @returns The login URL, including the provider and the return path.
   */
  loginUrl(provider: IdentityProvider): string {
    const parameters = new URLSearchParams();
    parameters.set('provider', provider.id);
    parameters.set('returnUrl', this.#localReturnUrl());
    return `${environment.apiBase}${LOGIN_PATH}?${parameters.toString()}`;
  }

  /**
   * The PrimeIcon name for a provider.
   *
   * The organisation's own methods all share the shield, because the response
   * carries no provider type to choose a logo from. The public methods use the
   * registered vendor glyphs where the name is one we recognise.
   * @param provider The provider to show.
   * @returns The name of the icon to render.
   */
  providerIconName(provider: IdentityProvider): 'microsoft' | 'google' | 'apple' | 'shield' {
    switch (provider.name.trim().toLowerCase()) {
      case 'microsoft':
        return 'microsoft';
      case 'google':
        return 'google';
      case 'apple':
        return 'apple';
      default:
        return 'shield';
    }
  }

  /**
   * Start the sign-in flow for a provider.
   *
   * The backend starts the OIDC authorization-code flow, so this is a whole
   * browser navigation rather than a request this page can make.
   * @param provider The provider the person chose.
   */
  startLogin(provider: IdentityProvider): void {
    window.location.assign(this.loginUrl(provider));
  }
}
