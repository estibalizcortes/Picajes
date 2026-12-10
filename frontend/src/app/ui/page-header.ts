import { ChangeDetectionStrategy, Component, input } from '@angular/core';

@Component({
  selector: 'app-page-header',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: [':host { display:block; margin-bottom: 1.25rem; } .head { display:flex; gap:1rem; align-items:flex-start; justify-content:space-between; flex-wrap:wrap; }'],
  template: `<div class="head"><div><h1>{{ title() }}</h1>@if (subtitle()) { <p class="muted">{{ subtitle() }}</p> }</div>
    <div class="row"><ng-content /></div></div>`,
})
export class PageHeader {
  readonly title = input.required<string>();
  readonly subtitle = input('');
}
