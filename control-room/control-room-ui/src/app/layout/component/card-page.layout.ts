import {
  ChangeDetectionStrategy,
  Component,
  OutputRef,
  OutputRefSubscription,
  input,
  signal,
} from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { CardPageFooter } from './card-page.footer';

/**
 * A routed card page that reports when its content is ready to show.
 *
 * A page that does not implement this contract is treated as ready immediately.
 */
export interface CardPageLayoutContentReady {
  readonly contentReady: OutputRef<boolean>;
}

/** Whether an activated page implements the content-ready contract. */
function isCardPageLayoutContentReady(value: unknown): value is CardPageLayoutContentReady {
  if (typeof value !== 'object' || value === null || !('contentReady' in value)) {
    return false;
  }

  const contentReady = (value as CardPageLayoutContentReady).contentReady;
  return typeof contentReady === 'object' && contentReady !== null && typeof contentReady.subscribe === 'function';
}

/**
 * The routed shell shared by the sign-in and error surfaces.
 *
 * It mirrors the standalone-card page in the screen design: a full-height page
 * with one width-constrained column, in which the routed page renders its
 * single card, and the shared legal footer pinned below it.
 *
 * The card's top is pinned at a consistent offset rather than centred, so the
 * title does not move when the page body changes length. The column is fluid,
 * so the page stays usable on a narrow viewport.
 */
@Component({
  // The selector mirrors the class name; the card page components do not carry
  // the project-wide `app` prefix.
  // eslint-disable-next-line @angular-eslint/component-selector
  selector: 'card-page-layout',
  standalone: true,
  imports: [RouterOutlet, CardPageFooter],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <!--
      The outlet stays mounted so the routed page can load and report its
      readiness. The shell is hidden rather than deferred: deferring this
      container would prevent the page inside the outlet from ever running.
    -->
    <div
      data-testid="card-page-shell"
      class="flex min-h-screen flex-col bg-bg"
      [class.invisible]="!contentReady()"
    >
      <main
        class="flex flex-1 flex-col items-center px-6 pt-[clamp(48px,16vh,160px)] pb-14 max-[560px]:px-4 max-[560px]:pt-8 max-[560px]:pb-10"
      >
        <div data-testid="card-page-column" class="w-full" [style.max-width.px]="wide() ? 560 : 440">
          <router-outlet (activate)="onActivate($event)" (deactivate)="onDeactivate()"></router-outlet>
        </div>
      </main>
      <card-page-footer></card-page-footer>
    </div>
  `,
})
export class CardPageLayout {
  /**
   * Whether the page needs the wider column.
   *
   * `true` allows the column to grow to 560px; `false` limits it to 440px.
   * A narrow viewport still shrinks the column below either value.
   */
  readonly wide = input(false);

  readonly contentReady = signal(false);
  #contentReadySubscription: OutputRefSubscription | null = null;

  /**
   * Follow the readiness of the page the outlet just activated.
   * @param page The activated page instance.
   */
  onActivate(page: unknown): void {
    this.onDeactivate();

    if (!isCardPageLayoutContentReady(page)) {
      // A page without the contract has no preparation step, so it is ready.
      this.contentReady.set(true);
      return;
    }

    this.#contentReadySubscription = page.contentReady.subscribe((ready) => this.contentReady.set(ready));
  }

  /** Hide the shell again while the next page is being prepared. */
  onDeactivate(): void {
    this.#contentReadySubscription?.unsubscribe();
    this.#contentReadySubscription = null;
    this.contentReady.set(false);
  }
}
