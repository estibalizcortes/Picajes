import { Injectable, signal } from '@angular/core';

export type ThemeChoice = 'auto' | 'light' | 'dark';
const KEY = 'jornada.theme';

/** Tema claro/oscuro/automatico. La preferencia solo se guarda en este navegador. */
@Injectable({ providedIn: 'root' })
export class Theme {
  readonly choice = signal<ThemeChoice>('auto');

  constructor() {
    try {
      const v = localStorage.getItem(KEY);
      if (v === 'light' || v === 'dark' || v === 'auto') this.choice.set(v);
    } catch { /* sin almacenamiento */ }
    this.apply();
  }

  set(choice: ThemeChoice): void {
    this.choice.set(choice);
    try { localStorage.setItem(KEY, choice); } catch { /* sin almacenamiento */ }
    this.apply();
  }

  cycle(): void {
    const next: Record<ThemeChoice, ThemeChoice> = { auto: 'light', light: 'dark', dark: 'auto' };
    this.set(next[this.choice()]);
  }

  private apply(): void {
    const root = document.documentElement;
    if (this.choice() === 'auto') root.removeAttribute('data-theme');
    else root.setAttribute('data-theme', this.choice());
  }
}
