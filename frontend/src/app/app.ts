import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { Overlays } from './ui/overlays';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, Overlays],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<router-outlet /><app-overlays />`,
})
export class App {}
