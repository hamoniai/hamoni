import { Component, OnInit, output } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { describe, expect, it } from 'vitest';
import { provideTranslocoTesting } from '@/app/testing/transloco-testing';
import { CardPageLayout, CardPageLayoutContentReady } from './card-page.layout';

/** A routed page used to prove that the layout renders its child through the outlet. */
@Component({
  selector: 'app-test-card-page-child',
  standalone: true,
  template: `<section data-testid="routed-card">Card content</section>`,
})
class CardPageTestChild implements OnInit, CardPageLayoutContentReady {
  readonly contentReady = output<boolean>();

  ngOnInit(): void {
    this.contentReady.emit(true);
  }
}

/** A routed page that becomes ready only when the test says so. */
@Component({
  selector: 'app-test-card-page-pending-child',
  standalone: true,
  template: `<section data-testid="pending-card">Card content</section>`,
})
class CardPagePendingChild implements CardPageLayoutContentReady {
  readonly contentReady = output<boolean>();
}

/** A routed page with no readiness contract; the layout shows it immediately. */
@Component({
  selector: 'app-test-card-page-immediate-child',
  standalone: true,
  template: `<section data-testid="immediate-card">Card content</section>`,
})
class CardPageImmediateChild {}

/** Render the layout with only the router it needs to compile the outlet. */
function renderLayout(wide?: boolean) {
  TestBed.configureTestingModule({
    imports: [provideTranslocoTesting()],
    providers: [provideRouter([])],
  });
  const fixture = TestBed.createComponent(CardPageLayout);
  if (wide !== undefined) {
    fixture.componentRef.setInput('wide', wide);
  }
  fixture.detectChanges();
  return fixture;
}

/** Return the width-constrained content column of a rendered layout. */
function getColumn(element: HTMLElement): HTMLElement | null {
  return element.querySelector<HTMLElement>('[data-testid="card-page-column"]');
}

/** Return the shell that is hidden until the routed page is ready. */
function getShell(element: HTMLElement): HTMLElement | null {
  return element.querySelector<HTMLElement>('[data-testid="card-page-shell"]');
}

describe('CardPageLayout', () => {
  it('limits the content column to 440px by default', () => {
    // Given / When
    const fixture = renderLayout();

    // Then
    expect(getColumn(fixture.nativeElement)?.style.maxWidth).toBe('440px');
  });

  it('widens the content column to 560px when wide', () => {
    // Given / When
    const fixture = renderLayout(true);

    // Then
    expect(getColumn(fixture.nativeElement)?.style.maxWidth).toBe('560px');
  });

  it('renders the routed page inside the content column', async () => {
    // Given
    TestBed.configureTestingModule({
      imports: [provideTranslocoTesting()],
      providers: [
        provideRouter([
          {
            path: 'page',
            component: CardPageLayout,
            children: [{ path: '', component: CardPageTestChild }],
          },
        ]),
      ],
    });
    const harness = await RouterTestingHarness.create();

    // When
    await harness.navigateByUrl('/page');

    // Then
    const column = getColumn(harness.fixture.nativeElement);
    expect(column?.querySelector('[data-testid="routed-card"]')).not.toBeNull();
    expect(getShell(harness.fixture.nativeElement)?.classList.contains('invisible')).toBe(false);
  });

  it('hides the shell until the activated page is ready', async () => {
    // Given
    TestBed.configureTestingModule({
      imports: [provideTranslocoTesting()],
      providers: [
        provideRouter([
          {
            path: 'page',
            component: CardPageLayout,
            children: [{ path: '', component: CardPagePendingChild }],
          },
        ]),
      ],
    });
    const harness = await RouterTestingHarness.create();

    // When
    await harness.navigateByUrl('/page');
    harness.detectChanges();

    // Then
    const host = harness.routeNativeElement;
    if (!host) {
      throw new Error('The page route did not render the card page layout.');
    }
    const shell = getShell(host);
    expect(shell?.classList.contains('invisible')).toBe(true);

    // When
    const child = harness.fixture.debugElement.query(By.directive(CardPagePendingChild))
      ?.componentInstance as CardPagePendingChild | undefined;
    child?.contentReady.emit(true);
    harness.detectChanges();

    // Then
    expect(shell?.classList.contains('invisible')).toBe(false);
  });

  it('shows a page that does not implement the readiness contract', async () => {
    // Given
    TestBed.configureTestingModule({
      imports: [provideTranslocoTesting()],
      providers: [
        provideRouter([
          {
            path: 'page',
            component: CardPageLayout,
            children: [{ path: '', component: CardPageImmediateChild }],
          },
        ]),
      ],
    });
    const harness = await RouterTestingHarness.create();

    // When
    await harness.navigateByUrl('/page');
    harness.detectChanges();

    // Then
    const host = harness.routeNativeElement;
    if (!host) {
      throw new Error('The page route did not render the card page layout.');
    }
    expect(getShell(host)?.classList.contains('invisible')).toBe(false);
  });

  it('reads the wide flag from the route data', async () => {
    // Given
    TestBed.configureTestingModule({
      imports: [provideTranslocoTesting()],
      providers: [
        provideRouter([{ path: 'page', component: CardPageLayout, data: { wide: true } }], withComponentInputBinding()),
      ],
    });

    // When
    const harness = await RouterTestingHarness.create('/page');

    // Then
    const host = harness.routeNativeElement;
    if (!host) {
      throw new Error('The page route did not render the card page layout.');
    }
    expect(getColumn(host)?.style.maxWidth).toBe('560px');
  });
});
