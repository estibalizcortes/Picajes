import { Routes } from '@angular/router';
import { authGuard, employeeGuard, rolesGuard } from './core/guards';
import { Shell } from './layout/shell';

export const routes: Routes = [
  { path: '', pathMatch: 'full', loadComponent: () => import('./features/home').then(m => m.Home) },
  { path: 'mfa', loadComponent: () => import('./features/auth-pages').then(m => m.MfaRequired) },
  { path: 'sin-acceso', loadComponent: () => import('./features/auth-pages').then(m => m.NoAccess) },
  { path: 'seleccionar-empresa', loadComponent: () => import('./features/auth-pages').then(m => m.TenantSelect) },
  {
    path: '', component: Shell, canActivate: [authGuard],
    children: [
      { path: 'jornada', canActivate: [employeeGuard], loadComponent: () => import('./features/worker/home').then(m => m.WorkerHome) },
      { path: 'historial', canActivate: [employeeGuard], loadComponent: () => import('./features/worker/history').then(m => m.WorkerHistory) },
      { path: 'panel', canActivate: [rolesGuard('EMPRESA_ADMIN', 'RRHH', 'RESPONSABLE_CENTRO', 'SUPERVISOR', 'DIRECCION_LECTURA')],
        loadComponent: () => import('./features/admin/dashboard').then(m => m.AdminDashboard) },
      { path: 'personal', loadComponent: () => import('./features/admin/employees').then(m => m.Employees) },
      { path: 'personal/nuevo', loadComponent: () => import('./features/admin/employee-new').then(m => m.EmployeeNew) },
      { path: 'personal/importar', loadComponent: () => import('./features/admin/employee-import').then(m => m.EmployeeImport) },
      { path: 'personal/:id', loadComponent: () => import('./features/admin/employee-detail').then(m => m.EmployeeDetailPage) },
      { path: 'fichajes', loadComponent: () => import('./features/admin/attendance').then(m => m.AttendanceList) },
      { path: 'centros', canActivate: [rolesGuard('EMPRESA_ADMIN')], loadComponent: () => import('./features/admin/centers').then(m => m.Centers) },
      { path: 'usuarios', canActivate: [rolesGuard('EMPRESA_ADMIN', 'RRHH')], loadComponent: () => import('./features/admin/users').then(m => m.Users) },
      { path: 'suscripcion', canActivate: [rolesGuard('EMPRESA_ADMIN')], loadComponent: () => import('./features/admin/subscription').then(m => m.SubscriptionPage) },
    ],
  },
  { path: '**', loadComponent: () => import('./features/auth-pages').then(m => m.NotFound) },
];
