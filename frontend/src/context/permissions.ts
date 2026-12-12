import type { UserRole } from '../types/auth';
const permissions: Record<string, UserRole[]> = {
  '/users': ['admin'],
  '/receive': ['operator'],
  '/locations': ['operator', 'manager', 'planner'],
  '/violations': ['manager'],
  '/movements': ['operator', 'manager', 'planner'],
  '/import': ['planner'],
  '/products': ['planner'],
  '/classification': ['planner'],
  '/compare': ['planner', 'manager', 'business_manager'],
};
export const canAccess = (role: UserRole, path: string) =>
  path === '/' || (permissions[path]?.includes(role) ?? false);
