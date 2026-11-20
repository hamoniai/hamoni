import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { AUTH_PATH, IDENTITY_PROVIDERS_PATH, ORGANISATION_ID_HEADER } from '@/app/constants/app.constants';
import { AppStateService } from '@/app/services/app-state.service';
import { environment } from '@/environments/environment';

/**
 * Adds the selected organisation to outbound requests (ADR-0064).
 *
 * Business requests (groups B and C) always carry the header. Authentication and
 * account requests (group A) are outside any organisation, with one exception:
 * the sign-in methods call optionally accepts the header, so the sign-in page can
 * show the configuration of the organisation being visited. Requests outside the
 * API, such as translations, never carry it.
 *
 * The value is read on every request, so switching organisation applies from the
 * next call without re-registering the interceptor.
 */
export const organisationHeaderInterceptor: HttpInterceptorFn = (request, next) => {
  const organisationId = inject(AppStateService).appStateSelectedOrganisation();

  if (!organisationId) {
    return next(request);
  }

  // Compare paths rather than the raw URLs so relative and absolute request URLs
  // are handled the same way.
  const apiPath = new URL(environment.apiBase, window.location.origin).pathname.replace(/\/$/, '');
  const requestPath = new URL(request.url, window.location.origin).pathname;
  const isApiRequest = requestPath.startsWith(`${apiPath}/`);
  const isAuthRequest = requestPath.startsWith(`${apiPath}${AUTH_PATH}/`);
  const isIdentityProvidersRequest = requestPath === `${apiPath}${IDENTITY_PROVIDERS_PATH}`;

  if (!isApiRequest || (isAuthRequest && !isIdentityProvidersRequest)) {
    return next(request);
  }

  return next(
    request.clone({
      setHeaders: { [ORGANISATION_ID_HEADER]: organisationId },
    }),
  );
};
