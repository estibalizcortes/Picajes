import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { ACTION_LABEL, dayLabel, duration, timeIn } from '../core/format';
import { HistoryView } from '../core/models';

/** Dias de un historial: sesiones por fecha local de inicio y eventos originales con su zona. */
@Component({
  selector: 'app-history-days',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (view(); as v) {
      <div class="card" style="margin-bottom:1rem">
        <div class="row between">
          <div class="kpi"><span class="value mono">{{ dur(v.totalSeconds) }}</span>
            <span class="label">Tiempo trabajado en el periodo</span></div>
          @if (v.provisional) { <span class="badge warn">Hay una jornada abierta: total provisional</span> }
        </div>
        @for (w of v.warnings; track w) {
          <div class="alert warn" role="alert" style="margin-top:.75rem">Se ha detectado una secuencia de fichajes incoherente.</div>
        }
      </div>
      <div class="stack">
        @for (d of v.days; track d.date) {
          <section class="card" [attr.aria-label]="label(d.date)">
            <div class="row between"><h2 style="margin:0;text-transform:capitalize">{{ label(d.date) }}</h2>
              <strong class="mono">{{ dur(d.workedSeconds) }}</strong></div>
            @for (s of d.sessions; track s.start) {
              <p class="small" style="margin:.5rem 0 0">
                Sesión {{ t(s.start, s.tz) }} – @if (s.end) { {{ t(s.end, s.tz) }} } @else { <span class="badge warn">abierta</span> }
                · {{ s.centerName }} · <span class="mono">{{ dur(s.workedSeconds) }}</span>
                @if (s.unpaidBreakSeconds > 0) { <span class="muted"> (pausa no remunerada {{ dur(s.unpaidBreakSeconds) }})</span> }
              </p>
            }
            <ul class="small" style="margin:.6rem 0 0;padding-left:1.1rem">
              @for (e of d.events; track e.id) {
                <li><strong class="mono">{{ t(e.at, e.tz, true) }}</strong> · {{ actions[e.action] }} · {{ e.centerName }}
                  <span class="muted">({{ e.source === 'QUIOSCO' ? 'quiosco' : 'web' }})</span></li>
              }
            </ul>
          </section>
        }
      </div>
    }`,
})
export class HistoryDays {
  readonly view = input.required<HistoryView | null>();
  readonly actions = ACTION_LABEL;
  readonly t = timeIn;
  readonly dur = (s: number) => duration(s);
  readonly label = dayLabel;
}
