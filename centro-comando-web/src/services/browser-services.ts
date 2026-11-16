import { createServices } from './create-services.ts';
import { ApiError } from './http/errors.ts';

export function createBrowserServices(baseUrl = import.meta.env.VITE_API_URL || 'http://localhost:8000') {
  let storage: Storage;
  try { storage = window.localStorage; }
  catch { throw new ApiError('storage', 'El navegador no permite guardar la sesión'); }
  const services = createServices({ baseUrl, storage });
  return {
    ...services,
    startRevocationRetries(onError: (error: unknown) => void = () => {}) {
      const retry = () => { void services.auth.flushPendingRevocations().catch(onError); };
      window.addEventListener('online', retry);
      retry();
      return () => window.removeEventListener('online', retry);
    },
  };
}
