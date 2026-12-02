// src/App.tsx
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { DashboardStats } from './components/DashboardStats.tsx';
import { MapPanel } from './components/MapPanel.tsx';
import { MessagesTable } from './components/MessagesTable.tsx';
import { canReadReports } from './services/auth/models.ts';
import type { LoginSession } from './services/auth/models.ts';
import { createBrowserServices } from './services/browser-services.ts';
import { ApiError } from './services/http/errors.ts';
import {
  buildDemoSummary,
  createInitialDemoReports,
  createSimulatedDemoReport,
} from './services/reports/demo-fixtures.ts';
import { mergeReportPages, resolveSelectedReport } from './services/reports/merge-reports.ts';
import type { ReportItem, ReportSummary } from './services/reports/models.ts';
import type { MessageType } from './types/resilia.ts';

const PAGE_LIMIT = 20;

function initServices() {
  try {
    return { services: createBrowserServices(), error: null as string | null };
  } catch (err) {
    const message = err instanceof Error ? err.message : 'No se pudieron iniciar los servicios web';
    return { services: null, error: message };
  }
}

const { services, error: servicesInitError } = initServices();

function formatError(err: unknown): { kind: 'auth' | 'forbidden' | 'network' | 'other'; message: string } {
  if (err instanceof ApiError) {
    if (err.code === 'unauthenticated' || err.code === 'credentials') {
      return { kind: 'auth', message: `${err.message} (HTTP ${err.status ?? 401}). Verifica o vuelve a iniciar sesión.` };
    }
    if (err.code === 'forbidden') {
      return { kind: 'forbidden', message: `${err.message} (HTTP 403). Se requiere rol OPERATOR o ADMIN.` };
    }
    if (err.code === 'network' || err.code === 'timeout') {
      return { kind: 'network', message: 'Sin conexión con el Nodo RESILIA UNMSM. Verifica que FastAPI esté activo.' };
    }
    return { kind: 'other', message: err.message };
  }
  return { kind: 'other', message: 'Ocurrió un error inesperado al consultar el nodo.' };
}

function App() {
  const [session, setSession] = useState<LoginSession | null>(() => services?.auth.restore() ?? null);
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [authBusy, setAuthBusy] = useState(false);

  const [demoMode, setDemoMode] = useState(false);
  const [filterType, setFilterType] = useState<MessageType | 'ALL'>('ALL');
  const [reloadKey, setReloadKey] = useState(0);

  const [items, setItems] = useState<ReportItem[]>([]);
  const [summary, setSummary] = useState<ReportSummary | null>(null);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [conflictCount, setConflictCount] = useState(0);

  const [loading, setLoading] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const pageRequest = useRef<AbortController | null>(null);
  const [statusBanner, setStatusBanner] = useState<{ kind: string; message: string } | null>(
    servicesInitError ? { kind: 'other', message: servicesInitError } : null,
  );

  useEffect(() => {
    if (!services) return;
    return services.startRevocationRetries();
  }, []);

  useEffect(() => {
    pageRequest.current?.abort();
    if (demoMode || !services || !session) return;
    if (!canReadReports(session.user)) return;

    const controller = new AbortController();
    const filters = filterType === 'ALL' ? {} : { type: filterType };

    void (async () => {
      await Promise.resolve();
      if (controller.signal.aborted) return;
      setLoading(true);
      setStatusBanner(null);
      setNextCursor(null);
      setSummary(null);
      const summaryRequest = services.reports.summary(filters, controller.signal).then(
        (totals) => {
          if (!controller.signal.aborted) setSummary(totals);
        },
        (err: unknown) => {
          if (!controller.signal.aborted) setStatusBanner(formatError(err));
        },
      );
      try {
        const page = await services.reports.list({ ...filters, limit: PAGE_LIMIT }, controller.signal);
        if (controller.signal.aborted) return;
        const merged = mergeReportPages([], page.items);
        setItems(merged.items);
        setNextCursor(page.next_cursor);
        setConflictCount(merged.conflicts.length);
      } catch (err) {
        if (controller.signal.aborted || (err instanceof DOMException && err.name === 'AbortError')) return;
        setStatusBanner(formatError(err));
      } finally {
        if (!controller.signal.aborted) setLoading(false);
      }
      await summaryRequest;
    })();

    return () => {
      controller.abort();
      pageRequest.current?.abort();
    };
  }, [session, filterType, demoMode, reloadKey]);

  const handleLogin = async (event: FormEvent) => {
    event.preventDefault();
    if (!services) return;
    setAuthBusy(true);
    setStatusBanner(null);
    try {
      const nextSession = await services.auth.login(username, password);
      setSession(nextSession);
      setPassword('');
      setDemoMode(false);
    } catch (err) {
      setStatusBanner(formatError(err));
    } finally {
      setAuthBusy(false);
    }
  };

  const handleLogout = () => {
    pageRequest.current?.abort();
    services?.auth.logout();
    setSession(null);
    if (!demoMode) {
      setItems([]);
      setSummary(null);
      setNextCursor(null);
      setSelectedId(null);
    }
  };

  const handleToggleDemo = () => {
    pageRequest.current?.abort();
    if (!demoMode) {
      const demoItems = createInitialDemoReports();
      setDemoMode(true);
      setItems(demoItems);
      setSummary(buildDemoSummary(demoItems));
      setNextCursor(null);
      setSelectedId(demoItems[0]?.message.id ?? null);
      setConflictCount(0);
      setStatusBanner(null);
    } else {
      setDemoMode(false);
      setItems([]);
      setSummary(null);
      setNextCursor(null);
      setSelectedId(null);
      setReloadKey((k) => k + 1);
    }
  };

  const handleSimulateDemo = () => {
    if (!demoMode) return;
    const simulated = createSimulatedDemoReport();
    setItems((prev) => {
      const merged = mergeReportPages([simulated], prev);
      setSummary(buildDemoSummary(merged.items));
      return merged.items;
    });
    setSelectedId(simulated.message.id);
  };

  const handleLoadMore = async () => {
    if (!services || !nextCursor || demoMode || loading || pageRequest.current) return;
    const controller = new AbortController();
    pageRequest.current = controller;
    const filters = filterType === 'ALL' ? {} : { type: filterType };
    setLoadingMore(true);
    try {
      const page = await services.reports.list({ ...filters, limit: PAGE_LIMIT, cursor: nextCursor }, controller.signal);
      if (controller.signal.aborted) return;
      setItems((prev) => {
        if (page.items.length === 0) return prev;
        const merged = mergeReportPages(prev, page.items);
        if (merged.conflicts.length > 0) setConflictCount((c) => c + merged.conflicts.length);
        return merged.items;
      });
      setNextCursor(page.next_cursor);
    } catch (err) {
      if (!controller.signal.aborted) setStatusBanner(formatError(err));
    } finally {
      if (pageRequest.current === controller) {
        pageRequest.current = null;
        setLoadingMore(false);
      }
    }
  };

  const visibleItems = useMemo(
    () => demoMode && filterType !== 'ALL' ? items.filter((item) => item.message.type === filterType) : items,
    [demoMode, filterType, items],
  );
  const selectedReport = resolveSelectedReport(visibleItems, selectedId);
  const selectReport = useCallback((item: ReportItem) => setSelectedId(item.message.id), []);
  const roleAllowed = session ? canReadReports(session.user) : false;

  return (
    <div style={{ backgroundColor: '#F4F6F9', minHeight: '100vh', fontFamily: 'system-ui, -apple-system, sans-serif' }}>
      <div
        style={{
          backgroundColor: '#4A0710',
          color: '#E2E8F0',
          padding: '6px 28px',
          fontSize: '12px',
          display: 'flex',
          justifyContent: 'space-between',
          borderBottom: '1px solid rgba(255,255,255,0.1)',
        }}
      >
        <span>UNIVERSIDAD NACIONAL MAYOR DE SAN MARCOS — Universidad del Perú, Decana de América</span>
        <span>Facultad de Ingeniería de Sistemas e Informática (FISI) • Red de Emergencia P2P</span>
      </div>

      <header
        style={{
          backgroundColor: '#6B0F1A',
          color: '#FFFFFF',
          padding: '18px 28px',
          borderBottom: '4px solid #D4AF37',
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          flexWrap: 'wrap',
          gap: '12px',
          boxShadow: '0 4px 10px rgba(0,0,0,0.12)',
        }}
      >
        <div>
          <div style={{ fontSize: '11px', color: '#FDE68A', fontWeight: 700, letterSpacing: '1px', textTransform: 'uppercase' }}>
            Sistema Distribuido de Comunicación y Coordinación de Emergencias
          </div>
          <h1 style={{ margin: '4px 0 0 0', fontSize: '22px', fontWeight: 800, letterSpacing: '0.5px', fontFamily: 'Georgia, serif' }}>
            RESILIA — CENTRO DE COMANDO UNMSM
          </h1>
          <div style={{ color: demoMode ? '#FDE68A' : session ? '#86EFAC' : '#FCA5A5', fontSize: '12px', marginTop: '4px' }}>
            {demoMode
              ? '● Modo Demostración Explícito (datos ficticios separados del nodo real)'
              : session
              ? `● Sesión activa: ${session.user.username} (${session.user.role}) — API /v1/reports`
              : '● Sin sesión activa — inicia sesión con cuenta OPERATOR o ADMIN'}
          </div>
        </div>

        <div style={{ display: 'flex', gap: '10px', alignItems: 'center', flexWrap: 'wrap' }}>
          <select
            value={filterType}
              onChange={(e) => {
                pageRequest.current?.abort();
                setFilterType(e.target.value as MessageType | 'ALL');
              }}
            style={{
              backgroundColor: '#FFFFFF',
              color: '#1E293B',
              border: '1px solid #D4AF37',
              padding: '9px 12px',
              borderRadius: '4px',
              fontSize: '12px',
              fontWeight: 600,
            }}
          >
            <option value="ALL">Todos los reportes</option>
            <option value="SOS">Solo SOS (P1)</option>
            <option value="INCIDENT">Solo INCIDENT (P2)</option>
            <option value="NOTICE">Solo NOTICE (P3)</option>
            <option value="CHECK_IN">Solo CHECK_IN (P4)</option>
          </select>

          {!demoMode && session && roleAllowed && (
            <button
              type="button"
              onClick={() => {
                pageRequest.current?.abort();
                setReloadKey((k) => k + 1);
              }}
              disabled={loading}
              style={{
                backgroundColor: '#FFFFFF',
                color: '#6B0F1A',
                border: '1px solid #FFFFFF',
                padding: '9px 14px',
                borderRadius: '4px',
                cursor: 'pointer',
                fontWeight: 700,
                fontSize: '12px',
              }}
            >
              {loading ? 'Consultando...' : '↻ Actualizar Nodo'}
            </button>
          )}

          {demoMode && (
            <button
              type="button"
              onClick={handleSimulateDemo}
              style={{
                backgroundColor: '#D4AF37',
                color: '#3B070E',
                border: 'none',
                padding: '9px 16px',
                borderRadius: '4px',
                cursor: 'pointer',
                fontWeight: 800,
                fontSize: '12px',
              }}
            >
              + Simular Reporte Demo
            </button>
          )}

          <button
            type="button"
            onClick={handleToggleDemo}
            style={{
              backgroundColor: 'transparent',
              color: '#FDE68A',
              border: '1px solid #D4AF37',
              padding: '9px 12px',
              borderRadius: '4px',
              cursor: 'pointer',
              fontWeight: 700,
              fontSize: '12px',
            }}
          >
            {demoMode ? 'Salir de Modo Demo' : 'Modo Demo'}
          </button>

          {session && (
            <button
              type="button"
              onClick={handleLogout}
              style={{
                backgroundColor: '#4A0710',
                color: '#FFFFFF',
                border: '1px solid rgba(255,255,255,0.3)',
                padding: '9px 12px',
                borderRadius: '4px',
                cursor: 'pointer',
                fontWeight: 600,
                fontSize: '12px',
              }}
            >
              Cerrar sesión
            </button>
          )}
        </div>
      </header>

      <main style={{ padding: '24px 28px', maxWidth: '1400px', margin: '0 auto' }}>
        {statusBanner && (
          <div
            style={{
              marginBottom: '16px',
              padding: '12px 16px',
              borderRadius: '6px',
              backgroundColor: statusBanner.kind === 'auth' || statusBanner.kind === 'forbidden' ? '#FEF2F2' : '#FFFBEB',
              border: '1px solid #F59E0B',
              color: '#7C2D12',
              fontSize: '13px',
              fontWeight: 600,
            }}
          >
            ⚠ {statusBanner.message}
          </div>
        )}

        {conflictCount > 0 && (
          <div
            style={{
              marginBottom: '16px',
              padding: '10px 16px',
              borderRadius: '6px',
              backgroundColor: '#FEF2F2',
              border: '1px solid #DC2626',
              color: '#991B1B',
              fontSize: '12px',
              fontWeight: 600,
            }}
          >
            ⚠ Se detectaron {conflictCount} conflictos de contenido inmutable para un mismo UUID (conservados sin sobrescribir).
          </div>
        )}

        {!demoMode && !session && (
          <form
            onSubmit={handleLogin}
            style={{
              maxWidth: '420px',
              margin: '32px auto',
              backgroundColor: '#FFFFFF',
              padding: '24px',
              borderRadius: '6px',
              border: '1px solid #E2E8F0',
              borderTop: '4px solid #6B0F1A',
              boxShadow: '0 2px 8px rgba(0,0,0,0.06)',
              display: 'flex',
              flexDirection: 'column',
              gap: '12px',
            }}
          >
            <h2 style={{ margin: 0, color: '#6B0F1A', fontSize: '18px' }}>Acceso al Centro de Comando</h2>
            <p style={{ margin: 0, color: '#64748B', fontSize: '12px' }}>
              Ingresa con una cuenta con rol <strong>OPERATOR</strong> o <strong>ADMIN</strong> del Nodo UNMSM.
            </p>
            <input
              type="text"
              placeholder="Usuario"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              style={{ padding: '10px', borderRadius: '4px', border: '1px solid #CBD5E1' }}
            />
            <input
              type="password"
              placeholder="Contraseña"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              style={{ padding: '10px', borderRadius: '4px', border: '1px solid #CBD5E1' }}
            />
            <button
              type="submit"
              disabled={authBusy}
              style={{
                backgroundColor: '#6B0F1A',
                color: '#FFFFFF',
                border: 'none',
                padding: '10px',
                borderRadius: '4px',
                fontWeight: 700,
                cursor: authBusy ? 'wait' : 'pointer',
              }}
            >
              {authBusy ? 'Autenticando...' : 'Iniciar sesión'}
            </button>
          </form>
        )}

        {!demoMode && session && !roleAllowed && (
          <div style={{ padding: '20px', backgroundColor: '#FEF2F2', border: '1px solid #FCA5A5', borderRadius: '6px', color: '#991B1B' }}>
            La cuenta <strong>{session.user.username}</strong> tiene rol <strong>{session.user.role}</strong> y no cuenta con permiso administrativo para consultar <code>/v1/reports</code>.
          </div>
        )}

        {(demoMode || (session && roleAllowed)) && (
          <>
            <DashboardStats items={visibleItems} summary={summary} />
            <div style={{ display: 'grid', gridTemplateColumns: '1.25fr 1.75fr', gap: '22px' }}>
              <MapPanel
                items={visibleItems}
                selectedReport={selectedReport}
                onSelect={selectReport}
              />
              <MessagesTable
                items={visibleItems}
                selectedId={selectedReport?.message.id}
                onSelect={selectReport}
                hasMore={!demoMode && nextCursor !== null}
                loadingMore={loadingMore}
                onLoadMore={handleLoadMore}
              />
            </div>
          </>
        )}
      </main>
    </div>
  );
}

export default App;
