import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideLumberjack } from '@ngworker/lumberjack';
import { provideLumberjackConsoleDriver } from '@ngworker/lumberjack/console-driver';
import { firstValueFrom } from 'rxjs';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { IDENTITY_PROVIDERS_PATH } from '@/app/constants/app.constants';
import { AppError } from '@/app.exceptions';
import { environment } from '@/environments/environment';
import { AuthService, IdentityProvider } from './auth.service';

describe('AuthService', () => {
  let service: AuthService;
  let httpTesting: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideLumberjack(),
        provideLumberjackConsoleDriver(),
        AuthService,
      ],
    });

    service = TestBed.inject(AuthService);
    httpTesting = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpTesting.verify();
  });

  it('gets the identity providers for the selected organisation', async () => {
    // Given
    const providers: IdentityProvider[] = [
      { id: '11111111-1111-4111-8111-111111111111', name: 'Microsoft', default: true, highlighted: false },
      { id: '22222222-2222-4222-8222-222222222222', name: 'Contoso', default: false, highlighted: true },
    ];

    // When
    const result = firstValueFrom(service.getIdentityProviders());
    const request = httpTesting.expectOne(`${environment.apiBase}${IDENTITY_PROVIDERS_PATH}`);
    request.flush(providers);

    // Then
    await expect(result).resolves.toEqual(providers);
  });

  it('maps a failed call to an application error', async () => {
    // Given
    const result = firstValueFrom(service.getIdentityProviders());

    // When
    const request = httpTesting.expectOne(`${environment.apiBase}${IDENTITY_PROVIDERS_PATH}`);
    request.flush(
      { title: 'No providers', detail: 'No identity provider is available.', status: 500 },
      { status: 500, statusText: 'Internal Server Error' },
    );

    // Then
    await expect(result).rejects.toBeInstanceOf(AppError);
  });
});
