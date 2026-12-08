import { expect, it } from 'vitest';
import { canAccess } from '../context/permissions';
import type { UserRole } from '../types/auth';

const roles: UserRole[] = ['operator', 'planner', 'manager', 'business_manager', 'admin'];

it.each([
  ['/import', ['planner']],
  ['/classification', ['planner']],
  ['/compare', ['planner', 'manager', 'business_manager']],
] as const)('enforces access to %s for the documented roles', (path, allowed) => {
  expect(roles.filter((role) => canAccess(role, path))).toEqual(allowed);
});
