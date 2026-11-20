/**
 * Constants shared across the application.
 */

/**
 * The request header that carries the selected organisation (ADR-0064). Its
 * value is the organisation identifier held by `AppStateService`.
 */
export const ORGANISATION_ID_HEADER = 'X-Organisation-Id';

/**
 * The authentication and account path, relative to the API base. These group A
 * calls address the global schema and normally carry no organisation header.
 */
export const AUTH_PATH = '/auth';

/**
 * The sign-in methods call. It is the one group A call that accepts the
 * organisation header, which selects the organisation's sign-in configuration.
 */
export const IDENTITY_PROVIDERS_PATH = `${AUTH_PATH}/identityProviders`;

/**
 * The sign-in entry point. The whole browser navigates here to start the
 * provider flow; it is never called through the HTTP client.
 */
export const LOGIN_PATH = `${AUTH_PATH}/login`;
