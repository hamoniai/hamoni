import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { IDENTITY_PROVIDERS_PATH, ORGANISATION_ID_HEADER } from '@/app/constants/app.constants';
import { AppStateService } from '@/app/services/app-state.service';
import { organisationHeaderInterceptor } from './organisation-header.interceptor';

describe('organisationHeaderInterceptor', () => {
  const organisationId = '11111111-1111-4111-8111-111111111111';
  const selectedOrganisation = signal<string | null>(null);

  let http: HttpClient;
  let httpTesting: HttpTestingController;

  beforeEach(() => {
    selectedOrganisation.set(null);

    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([organisationHeaderInterceptor])),
        provideHttpClientTesting(),
        // Only the selected organisation is needed, so the rest of the application
        // state is not constructed for these tests.
        {
          provide: AppStateService,
          useValue: { appStateSelectedOrganisation: selectedOrganisation.asReadonly() },
        },
      ],
    });

    http = TestBed.inject(HttpClient);
    httpTesting = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpTesting.verify();
  });

  /**
   * Issue a GET through the interceptor and return the request it produced.
   */
  function get(path: string) {
    http.get(path).subscribe();
    return httpTesting.expectOne(path).request;
  }

  it('adds the selected organisation to a business request', () => {
    // Given
    selectedOrganisation.set(organisationId);

    // When
    const request = get('/api/teams');

    // Then
    expect(request.headers.get(ORGANISATION_ID_HEADER)).toBe(organisationId);
  });

  it('adds the selected organisation to the sign-in methods request', () => {
    // Given
    selectedOrganisation.set(organisationId);

    // When
    const request = get(`/api${IDENTITY_PROVIDERS_PATH}`);

    // Then
    expect(request.headers.get(ORGANISATION_ID_HEADER)).toBe(organisationId);
  });

  it('does not add the organisation when none is selected', () => {
    // Given - no organisation is selected

    // When
    const request = get('/api/teams');

    // Then
    expect(request.headers.has(ORGANISATION_ID_HEADER)).toBe(false);
  });

  it('does not add the organisation to other authentication requests', () => {
    // Given
    selectedOrganisation.set(organisationId);

    // When
    const request = get('/api/auth/profile');

    // Then
    expect(request.headers.has(ORGANISATION_ID_HEADER)).toBe(false);
  });

  it('does not add the organisation to requests outside the API', () => {
    // Given
    selectedOrganisation.set(organisationId);

    // When
    const request = get('/i18n/en-GB.json');

    // Then
    expect(request.headers.has(ORGANISATION_ID_HEADER)).toBe(false);
  });
});
