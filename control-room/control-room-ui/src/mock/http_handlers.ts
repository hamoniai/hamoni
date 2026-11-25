import { http, HttpResponse } from 'msw';
import { passthrough } from 'msw/utils/passthrough';
import { AUTH_PATH, IDENTITY_PROVIDERS_PATH, ORGANISATION_ID_HEADER } from '@/app/constants/app.constants';
import { User, UserOrganisation } from '@/app/services/auth.service';

/**
 * Create an API url
 * @param path The service path
 * @returns The full URI.
 */
function api(path: string) {
  return new URL('/api' + path, window.location.href).href;
}

/**
 * Perform type erasure on an object
 * @param obj The object to erase
 * @returns A basic object with the same properties, sanitised and ready for wire sending.
 */
function toObject(obj: unknown) {
  const serialised = JSON.stringify(obj, (key, value) => {
    if (value instanceof Date) {
      return value.toISOString();
    }
    return value;
  });
  return JSON.parse(serialised);
}

// Objects for auth services
const defaultUserUUID = window.crypto.randomUUID();

const authUser: User = {
  id: defaultUserUUID,
  name: 'Bob Smith',
  initials: 'BS',
  email: 'bob.smith@example.com',
  issuer: 'https://accounts.google.com',
  issuerSubject: '107654321098765432109',
};

/**
 * The identifier of the default organisation. It is random so that nothing can
 * depend on a hard-coded value, and it is referenced by the mock responses that
 * select the configuration of the organisation being visited. After a reload a
 * previously selected identifier no longer matches, just as the real backend
 * rejects an organisation it does not know.
 */
const defaultOrganisationId = window.crypto.randomUUID();

const authUserOrganisations: UserOrganisation[] = [
  {
    id: defaultOrganisationId,
    name: 'ABC Limited',
  },
  {
    id: window.crypto.randomUUID(),
    name: 'XYZ Limited',
  },
];

/**
 * The public identity providers offered on the sign-in page. The order follows
 * the design: Microsoft, Google, then Apple. The identifiers are random so
 * nothing can depend on a hard-coded value.
 */
const defaultIdentityProviders = [
  { id: window.crypto.randomUUID(), name: 'Microsoft', default: true, highlighted: false },
  { id: window.crypto.randomUUID(), name: 'Google', default: true, highlighted: false },
  { id: window.crypto.randomUUID(), name: 'Apple', default: true, highlighted: false },
];

/**
 * The identity provider configured by the default organisation, in addition to
 * the public providers.
 */
const organisationIdentityProvider = {
  id: window.crypto.randomUUID(),
  name: 'ABC Limited',
  default: false,
  highlighted: true,
};

export const success_handlers = [
  // Auth services
  http.get(api(IDENTITY_PROVIDERS_PATH), ({ request }) => {
    // A request without an organisation, or with an unknown one, sees only the
    // public providers. The default organisation adds the provider it configures,
    // which the backend returns before the public providers.
    const organisationId = request.headers.get(ORGANISATION_ID_HEADER);
    const identityProviders =
      organisationId === defaultOrganisationId
        ? [organisationIdentityProvider, ...defaultIdentityProviders]
        : defaultIdentityProviders;

    return HttpResponse.json(toObject(identityProviders), { status: 200 });
  }),
  http.get(api(`${AUTH_PATH}/profile`), ({ request }) => {
    const url = new URL(request.url);
    const hydrate = url.searchParams.get('hydrate')?.split(' ') || [];

    if (hydrate.includes('organisations')) {
      return HttpResponse.json(toObject({ ...authUser, organisations: authUserOrganisations }));
    } else {
      return HttpResponse.json(toObject(authUser));
    }
  }),
  http.get(api(`${AUTH_PATH}/profile/organisations`), () => {
    return HttpResponse.json(toObject(authUserOrganisations), { status: 200 });
  }),
  http.get(api(`${AUTH_PATH}/logout`), () => {
    return HttpResponse.json(toObject(true), { status: 200 });
  }),

  // http.get<{ id: string }>(api(`/teams/:id`), ({ params }) => {
  //   const { id } = params;
  //   if (id == defaultClientUUID || id === 'default') {
  //     return HttpResponse.json(toObject(csClient));
  //   } else {
  //     return HttpResponse.json(null, { status: 404 });
  //   }
  // }),
  // http.post(api(`/teams/:id`), () => {
  //   return new HttpResponse(null, { status: 204 });
  // }),

  // Catch-all handler for everything else not matching /api
  http.all('*', ({ request }) => {
    const url = new URL(request.url);

    if (!url.pathname.startsWith('/api')) {
      return passthrough();
    } else {
      return new HttpResponse(null, { status: 500 });
    }
  }),
];
