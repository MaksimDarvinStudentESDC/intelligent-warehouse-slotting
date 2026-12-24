import SortableHeader from '../components/ui/SortableHeader';
import { sortRows, useTableSort } from '../utils/tableSort';
import { useState, type FormEvent } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import Alert from '../components/ui/Alert';
import Button from '../components/ui/Button';
import Card from '../components/ui/Card';
import Input from '../components/ui/Input';
import Select from '../components/ui/Select';
import { useAuth } from '../context/AuthContext';
import { ApiError, apiErrorReason, describeApiError } from '../services/apiClient';
import {
  assignUserRole,
  createUser,
  deactivateUser,
  listUsers,
  type ManagedUser,
} from '../services/userAdministrationService';
import type { UserRole } from '../types/auth';

const usersKey = ['admin-users'];
const roleLabels: Record<UserRole, string> = {
  operator: 'Operator',
  planner: 'Planner',
  manager: 'Manager',
  business_manager: 'Business Manager',
  admin: 'Admin',
};
const roleOptions = Object.entries(roleLabels).map(([value, label]) => ({ value, label }));

export default function UserAdministrationPage() {
  const { user } = useAuth();
  const client = useQueryClient();
  const users = useQuery({ queryKey: usersKey, queryFn: listUsers });
  const { sort, changeSort } = useTableSort<'login' | 'fullName' | 'role' | 'status'>('login');
  const accounts = sortRows(
    users.data ?? [],
    sort,
    (account, key) => {
      if (key === 'role') return roleLabels[account.role];
      if (key === 'status') return account.active ? 'Active' : 'Inactive';
      return account[key];
    },
    (a, b) => a.id - b.id,
  );
  const [action, setAction] = useState<{ target: ManagedUser; type: 'role' | 'deactivate' } | null>(
    null,
  );
  const [creating, setCreating] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  function start() {
    setError('');
    setNotice('');
  }

  async function save(request: () => Promise<ManagedUser>, message: string): Promise<boolean> {
    if (saving) return false;
    start();
    setSaving(true);
    try {
      const account = await request();
      await client.invalidateQueries({ queryKey: usersKey });
      setNotice(`${account.login}: ${message}`);
      setAction(null);
      setCreating(false);
      return true;
    } catch (cause) {
      const reason =
        cause instanceof ApiError && [400, 409].includes(cause.status)
          ? apiErrorReason(cause.message)
          : '';
      setError(reason || describeApiError(cause, 'Unable to save account changes.').message);
      return false;
    } finally {
      setSaving(false);
    }
  }

  async function submitUser(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const values = new FormData(form);
    const login = String(values.get('login') ?? '').trim();
    const fullName = String(values.get('fullName') ?? '').trim();
    const password = String(values.get('password') ?? '');
    const role = values.get('role') as UserRole;
    if (!login || !fullName || !password.trim() || new TextEncoder().encode(password).length > 72) {
      setError(
        'Enter a login, a name and a password of 8 characters or more and at most 72 UTF-8 bytes.',
      );
      return;
    }
    const passwordInput = form.elements.namedItem('password');
    if (passwordInput instanceof HTMLInputElement) passwordInput.value = '';
    await save(() => createUser({ login, fullName, password, role }), 'account created.');
  }

  function cancel() {
    start();
    setAction(null);
    setCreating(false);
  }

  return (
    <>
      <h1>Users</h1>
      {notice && <Alert tone="success">{notice}</Alert>}
      {error && <Alert tone="error">{error}</Alert>}
      {!creating && !action && (
        <div className="section-spacing">
          <Button
            type="button"
            onClick={() => {
              start();
              setCreating(true);
            }}
          >
            Create user
          </Button>
        </div>
      )}
      {creating && (
        <Card className="panel">
          <h2>Create user</h2>
          <form onSubmit={(event) => void submitUser(event)}>
            <Input
              id="new-user-login"
              name="login"
              label="Login"
              required
              maxLength={64}
              autoComplete="off"
              disabled={saving}
            />
            <Input
              id="new-user-name"
              name="fullName"
              label="Full name"
              required
              maxLength={128}
              disabled={saving}
            />
            <Input
              id="new-user-password"
              name="password"
              label="Initial password"
              type="password"
              autoComplete="new-password"
              required
              minLength={8}
              maxLength={72}
              disabled={saving}
            />
            <Select
              id="new-user-role"
              name="role"
              label="Role"
              options={roleOptions}
              disabled={saving}
            />
            <Button type="submit" loading={saving}>
              Create account
            </Button>{' '}
            <Button type="button" variant="secondary" disabled={saving} onClick={cancel}>
              Cancel
            </Button>
          </form>
        </Card>
      )}
      {action && (
        <Card className="panel">
          {action.type === 'role' ? (
            <form
              onSubmit={(event) => {
                event.preventDefault();
                const role = new FormData(event.currentTarget).get('role') as UserRole;
                void save(() => assignUserRole(action.target.id, role), 'role updated.');
              }}
            >
              <h2>Change role for {action.target.login}</h2>
              <Select
                id="managed-user-role"
                name="role"
                label="Role"
                options={roleOptions}
                defaultValue={action.target.role}
                disabled={saving}
              />
              <Button type="submit" loading={saving}>
                Save role
              </Button>{' '}
              <Button type="button" variant="secondary" disabled={saving} onClick={cancel}>
                Cancel
              </Button>
            </form>
          ) : (
            <>
              <h2>Deactivate {action.target.login}?</h2>
              <p>This account will lose access immediately, including any current session.</p>
              <Button
                type="button"
                loading={saving}
                onClick={() =>
                  void save(() => deactivateUser(action.target.id), 'account deactivated.')
                }
              >
                Confirm deactivation
              </Button>{' '}
              <Button type="button" variant="secondary" disabled={saving} onClick={cancel}>
                Cancel
              </Button>
            </>
          )}
        </Card>
      )}
      <Card className="panel">
        {users.isPending && <p role="status">Loading users…</p>}
        {users.isError && (
          <>
            <Alert tone="error">Unable to load users.</Alert>
            <Button type="button" loading={users.isFetching} onClick={() => void users.refetch()}>
              Retry
            </Button>
          </>
        )}
        {users.isSuccess &&
          (!users.data.length ? (
            <p>No accounts found.</p>
          ) : (
            <div className="tablewrap" role="region" aria-label="User accounts" tabIndex={0}>
              <table>
                <thead>
                  <tr>
                    <SortableHeader column="login" label="Login" sort={sort} onSort={changeSort} />
                    <SortableHeader
                      column="fullName"
                      label="Full name"
                      sort={sort}
                      onSort={changeSort}
                    />
                    <SortableHeader column="role" label="Role" sort={sort} onSort={changeSort} />
                    <SortableHeader
                      column="status"
                      label="Status"
                      sort={sort}
                      onSort={changeSort}
                    />
                    <th scope="col">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {accounts.map((account) => (
                    <tr key={account.id}>
                      <th scope="row">{account.login}</th>
                      <td>{account.fullName}</td>
                      <td>{roleLabels[account.role]}</td>
                      <td>{account.active ? 'Active' : 'Inactive'}</td>
                      <td>
                        {account.id === user?.id ? (
                          'Your account'
                        ) : (
                          <>
                            <Button
                              type="button"
                              variant="secondary"
                              disabled={creating || action !== null}
                              aria-label={`Change role for ${account.login}`}
                              onClick={() => {
                                start();
                                setAction({ target: account, type: 'role' });
                              }}
                            >
                              Change role
                            </Button>{' '}
                            {account.active && (
                              <Button
                                type="button"
                                variant="secondary"
                                disabled={creating || action !== null}
                                aria-label={`Deactivate ${account.login}`}
                                onClick={() => {
                                  start();
                                  setAction({ target: account, type: 'deactivate' });
                                }}
                              >
                                Deactivate
                              </Button>
                            )}
                          </>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          ))}
      </Card>
    </>
  );
}
