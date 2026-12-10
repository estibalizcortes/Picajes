import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

type Params = Record<string, string | number | boolean | null | undefined>;

/** Cliente de la API. Los permisos NUNCA se deciden aqui: los aplica el servidor en cada llamada. */
@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);

  private toParams(p?: Params): HttpParams {
    let out = new HttpParams();
    for (const [k, v] of Object.entries(p ?? {})) {
      if (v !== null && v !== undefined && v !== '') out = out.set(k, String(v));
    }
    return out;
  }

  get<T>(path: string, params?: Params): Promise<T> {
    return firstValueFrom(this.http.get<T>(`/api${path}`, { params: this.toParams(params) }));
  }
  post<T>(path: string, body?: unknown): Promise<T> {
    return firstValueFrom(this.http.post<T>(`/api${path}`, body ?? {}));
  }
  put<T>(path: string, body: unknown): Promise<T> {
    return firstValueFrom(this.http.put<T>(`/api${path}`, body));
  }
  delete(path: string): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`/api${path}`));
  }
  postCsv<T>(path: string, csv: string): Promise<T> {
    return firstValueFrom(this.http.post<T>(`/api${path}`, csv, { headers: { 'Content-Type': 'text/csv' } }));
  }
}
