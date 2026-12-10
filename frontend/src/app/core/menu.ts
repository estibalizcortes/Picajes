import { Role } from './models';
import { IconName } from '../ui/icon';

export interface MenuItem { label: string; path: string; icon: IconName; roles?: Role[]; needsEmployee?: boolean; }

const MANAGERS: Role[] = ['EMPRESA_ADMIN', 'RRHH', 'RESPONSABLE_CENTRO', 'SUPERVISOR'];

/**
 * Menu por perfil (spec §4). Solo lista funciones IMPLEMENTADAS: lo pendiente no aparece
 * (spec §14: sin botones decorativos). Es una comodidad visual; cada endpoint comprueba
 * los permisos por su cuenta, asi que extraer este fichero no concede nada.
 */
export const MENU: MenuItem[] = [
  { label: 'Panel', path: '/panel', icon: 'chart', roles: [...MANAGERS, 'DIRECCION_LECTURA'] },
  { label: 'Mi jornada', path: '/jornada', icon: 'clock', needsEmployee: true },
  { label: 'Mi historial', path: '/historial', icon: 'list', needsEmployee: true },
  { label: 'Personal', path: '/personal', icon: 'users', roles: [...MANAGERS, 'PLANIFICADOR'] },
  { label: 'Fichajes', path: '/fichajes', icon: 'inbox',
    roles: [...MANAGERS, 'ASESORIA_EXTERNA', 'RLT', 'AUDITOR_INSPECCION'] },
  { label: 'Centros y equipos', path: '/centros', icon: 'building', roles: ['EMPRESA_ADMIN'] },
  { label: 'Usuarios y roles', path: '/usuarios', icon: 'key', roles: ['EMPRESA_ADMIN', 'RRHH'] },
  { label: 'Suscripción', path: '/suscripcion', icon: 'card', roles: ['EMPRESA_ADMIN'] },
];

/** Pagina de inicio segun el perfil: quien gestiona va al panel; quien solo ficha, a su jornada. */
export function homeFor(roles: Role[], employeeLinked: boolean): string {
  if (roles.some(r => r !== 'TRABAJADOR' && r !== 'PERSONALIZADO'
      && !['ASESORIA_EXTERNA', 'RLT', 'AUDITOR_INSPECCION', 'PLANIFICADOR'].includes(r))) return '/panel';
  if (employeeLinked) return '/jornada';
  if (roles.some(r => ['ASESORIA_EXTERNA', 'RLT', 'AUDITOR_INSPECCION'].includes(r))) return '/fichajes';
  if (roles.includes('PLANIFICADOR')) return '/personal';
  return '/panel';
}
