import {
  createContext,
  useContext,
  useState,
  useCallback,
  useEffect,
  useRef,
  type ReactNode,
} from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { getCurrentUser, login as requestLogin } from '../services/authService';
import Spinner from '../components/ui/Spinner';
import Button from '../components/ui/Button';
import { ApiError, setApiSession } from '../services/apiClient';
import type { LoginRequest, User } from '../types/auth';
interface AuthState {
  user: User | null;
  login: (credentials: LoginRequest) => Promise<void>;
  logout: () => void;
}
const AuthContext = createContext<AuthState | null>(null);
const sessionKey = 'warehouse.auth.session';
type StoredSession = { token: string; expiresAt: number };

function readSession(): StoredSession | null {
  try {
    const raw = sessionStorage.getItem(sessionKey);
    if (!raw) return null;
    const value = JSON.parse(raw);
    if (
      typeof value?.token === 'string' &&
      value.token &&
      Number.isFinite(value.expiresAt) &&
      value.expiresAt > Date.now()
    )
      return value;
    sessionStorage.removeItem(sessionKey);
  } catch {
    // The app can still sign in when browser storage is unavailable.
  }
  return null;
}

function rememberSession(session: StoredSession | null) {
  try {
    if (session) sessionStorage.setItem(sessionKey, JSON.stringify(session));
    else sessionStorage.removeItem(sessionKey);
  } catch {
    // Keep the active session in memory if browser storage is unavailable.
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [initialSession] = useState(readSession);
  const [user, setUser] = useState<User | null>(null);
  const [restoreStatus, setRestoreStatus] = useState(initialSession ? 'pending' : 'ready');
  const [restoreAttempt, setRestoreAttempt] = useState(0);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  const queryClient = useQueryClient();

  const logout = useCallback(() => {
    clearTimeout(timer.current);
    rememberSession(null);
    setApiSession(null);
    setUser(null);
    setRestoreStatus('ready');
    void queryClient.cancelQueries();
    queryClient.clear();
  }, [queryClient]);

  const activateSession = useCallback(
    (session: StoredSession) => {
      clearTimeout(timer.current);
      setApiSession(session.token, logout);
      timer.current = setTimeout(logout, Math.max(0, session.expiresAt - Date.now()));
    },
    [logout],
  );

  useEffect(() => {
    const controller = new AbortController();
    if (initialSession) {
      if (initialSession.expiresAt <= Date.now()) {
        queueMicrotask(() => {
          if (!controller.signal.aborted) logout();
        });
      } else {
        activateSession(initialSession);
        void getCurrentUser(controller.signal).then(
          (restoredUser) => {
            if (controller.signal.aborted || initialSession.expiresAt <= Date.now()) return;
            setUser(restoredUser);
            setRestoreStatus('ready');
          },
          (error: unknown) => {
            if (controller.signal.aborted) return;
            if (error instanceof ApiError && (error.status === 401 || error.status === 403))
              logout();
            else if (initialSession.expiresAt > Date.now()) setRestoreStatus('error');
          },
        );
      }
    }
    return () => {
      controller.abort();
      clearTimeout(timer.current);
      setApiSession(null);
    };
  }, [activateSession, initialSession, logout, restoreAttempt]);

  const login = async (credentials: LoginRequest) => {
    const result = await requestLogin(credentials);
    logout();
    const session = { token: result.accessToken, expiresAt: Date.now() + result.expiresIn * 1000 };
    rememberSession(session);
    activateSession(session);
    setUser(result.user);
  };

  if (restoreStatus !== 'ready') {
    return (
      <main className="auth-screen">
        <section className="panel auth-panel" aria-label="Session restoration">
          {restoreStatus === 'pending' ? (
            <Spinner label="Restoring session…" />
          ) : (
            <>
              <p role="alert">Unable to restore the session. Check the connection and try again.</p>
              <div className="action-group">
                <Button
                  type="button"
                  onClick={() => {
                    setRestoreStatus('pending');
                    setRestoreAttempt((attempt) => attempt + 1);
                  }}
                >
                  Retry
                </Button>
                <Button type="button" variant="secondary" onClick={logout}>
                  Sign out
                </Button>
              </div>
            </>
          )}
        </section>
      </main>
    );
  }
  return <AuthContext.Provider value={{ user, login, logout }}>{children}</AuthContext.Provider>;
}
export function useAuth() {
  const value = useContext(AuthContext);
  if (!value) throw new Error('AuthProvider is required');
  return value;
}
