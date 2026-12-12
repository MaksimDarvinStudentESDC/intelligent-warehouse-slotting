import { api } from './apiClient';
import type { User, UserRole } from '../types/auth';

export type ManagedUser = User & { active: boolean };

export const listUsers = () => api<ManagedUser[]>('/admin/users');

export const createUser = (details: {
  login: string;
  fullName: string;
  password: string;
  role: UserRole;
}) => api<ManagedUser>('/admin/users', { method: 'POST', body: JSON.stringify(details) });

export const assignUserRole = (id: number, role: UserRole) =>
  api<ManagedUser>(`/admin/users/${id}/role`, { method: 'PUT', body: JSON.stringify({ role }) });

export const deactivateUser = (id: number) =>
  api<ManagedUser>(`/admin/users/${id}/deactivate`, { method: 'POST' });
