export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message);
  }
}

export function apiErrorReason(message: string): string {
  try {
    const body = JSON.parse(message);
    return typeof body?.message === 'string' ? body.message : '';
  } catch {
    return message;
  }
}

export function describeApiError(
  cause: unknown,
  fallback: string,
): { title: string; message: string } {
  if (!(cause instanceof ApiError)) return { title: 'Check the request', message: fallback };
  const reason = apiErrorReason(cause.message);
  if (cause.status === 404 && reason === 'Product not found')
    return {
      title: 'Product not found',
      message:
        'No product was found with the specified ID. Please check the product identifier and try again.',
    };
  if (reason === 'Batch code already exists in warehouse')
    return {
      title: 'Batch code already exists',
      message:
        'A batch with this code already exists in the warehouse. Please enter a unique batch code.',
    };
  if (reason === 'STALE_RECOMMENDATION')
    return {
      title: 'Recommendations are outdated',
      message:
        'The selected location has changed. Refresh recommendations to view available storage locations.',
    };
  if (reason === 'BATCH_EXPIRED' || reason === 'Expired batch cannot be ranked')
    return {
      title: 'Batch has expired',
      message: 'This batch cannot be placed because its expiry date has passed.',
    };
  if (reason === 'BATCH_NOT_AWAITING_PUTAWAY')
    return {
      title: 'Batch is no longer awaiting placement',
      message:
        'This batch is no longer awaiting placement. Check its current status before continuing.',
    };
  switch (cause.status) {
    case 0:
      return {
        title: 'Connection unavailable',
        message: 'Cannot connect to the server. Check your connection and try again.',
      };
    case 400:
      return { title: 'Invalid request', message: 'Check the entered values and try again.' };
    case 401:
      return {
        title: 'Authentication required',
        message:
          cause.message === 'Invalid login or password.'
            ? cause.message
            : 'Session expired. Please sign in again.',
      };
    case 403:
      return {
        title: 'Access denied',
        message: 'You do not have permission to perform this action.',
      };
    case 404:
      return {
        title: 'Resource not found',
        message: 'The requested resource could not be found. Check the entered identifiers.',
      };
    case 409:
      return {
        title: 'Request conflict',
        message: 'The current state does not allow this operation.',
      };
    default:
      return { title: 'Server error', message: fallback };
  }
}
let token: string | null = null;
let onUnauthorized: (() => void) | undefined;
export function setApiSession(value: string | null, handler?: () => void) {
  token = value;
  onUnauthorized = handler;
}
export async function api<T>(path: string, options?: RequestInit): Promise<T> {
  const requestToken = path === '/auth/login' ? null : token;
  const headers = new Headers(options?.headers);
  if (!headers.has('Content-Type') && !(options?.body instanceof FormData)) {
    headers.set('Content-Type', 'application/json');
  }
  if (requestToken) headers.set('Authorization', `Bearer ${requestToken}`);
  let response: Response;
  try {
    response = await fetch(`/api${path}`, { ...options, headers });
  } catch {
    throw new ApiError(0, 'Cannot connect to the server. Check that the backend is running.');
  }
  if (!response.ok) {
    if (response.status === 401) {
      if (requestToken && requestToken === token) onUnauthorized?.();
      throw new ApiError(
        401,
        path === '/auth/login'
          ? 'Invalid login or password.'
          : 'Session expired. Please sign in again.',
      );
    }
    if (response.status === 403)
      throw new ApiError(403, 'You do not have permission to perform this action.');
    const body = await response.text();
    throw new ApiError(
      response.status,
      apiErrorReason(body) || `Request failed (${response.status})`,
    );
  }
  return response.json() as Promise<T>;
}
