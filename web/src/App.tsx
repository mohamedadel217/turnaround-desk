import { useEffect, useRef, useState, type FormEvent } from 'react';
import { api, ApiError, errorMessage, json } from './api';

const statuses = ['OPEN', 'IN_PROGRESS', 'RESOLVED'] as const;
const severities = ['LOW', 'MEDIUM', 'HIGH'] as const;
type Status = (typeof statuses)[number];
type Severity = (typeof severities)[number];
type Incident = {
  id: string; title: string; flight: string; airport: string; description: string;
  status: Status; severity: Severity; revision: number; createdAt: string; updatedAt: string;
};
type Page = { items: Incident[]; hasMore: boolean };
type Summary = { awaiting: number; active: number; urgent: number; resolved: number };
const statusLabel = { OPEN: 'Open', IN_PROGRESS: 'In progress', RESOLVED: 'Resolved' };
const pageSize = 12;
const dateFormat = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' });
const cards = [
  ['awaiting', 'New reports'], ['active', 'In progress'], ['urgent', 'High priority'], ['resolved', 'Resolved'],
] as const;

export function App() {
  const [query, setQuery] = useState('');
  const [status, setStatus] = useState('');
  const [severity, setSeverity] = useState('');
  const [offset, setOffset] = useState(0);
  const [version, setVersion] = useState(0);
  const [page, setPage] = useState<Page>();
  const [summary, setSummary] = useState<Summary>();
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [selection, setSelection] = useState<string>();
  const [detail, setDetail] = useState<Incident>();
  const [detailError, setDetailError] = useState('');
  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [creating, setCreating] = useState(false);
  const [notice, setNotice] = useState('');
  const detailHeading = useRef<HTMLHeadingElement>(null);
  // Set when the focused control is about to unmount (form closes, resolve button disappears).
  const focusDetail = useRef(false);

  useEffect(() => {
    if (focusDetail.current && !editing) {
      focusDetail.current = false;
      detailHeading.current?.focus();
    }
  });

  useEffect(() => {
    const controller = new AbortController();
    const params = new URLSearchParams({ q: query, offset: String(offset) });
    if (status) params.set('status', status);
    if (severity) params.set('severity', severity);
    setLoading(true);
    setLoadError('');
    Promise.all([
      api<Page>(`/api/incidents?${params}`, { signal: controller.signal }),
      api<Summary>('/api/summary', { signal: controller.signal }),
    ]).then(([nextPage, totals]) => {
      if (!controller.signal.aborted) {
        setPage(nextPage);
        setSummary(totals);
      }
    }).catch(error => {
      if (!controller.signal.aborted) setLoadError(errorMessage(error));
    }).finally(() => {
      if (!controller.signal.aborted) setLoading(false);
    });
    return () => controller.abort();
  }, [query, status, severity, offset, version]);

  useEffect(() => {
    if (!selection || editing) return;
    const controller = new AbortController();
    setDetailError('');
    api<Incident>(`/api/incidents/${selection}`, { signal: controller.signal })
      .then(data => { if (!controller.signal.aborted) setDetail(data); })
      .catch(error => { if (!controller.signal.aborted) setDetailError(errorMessage(error)); });
    return () => controller.abort();
  }, [selection, version, editing]);

  const reload = () => setVersion(value => value + 1);

  function select(id: string) {
    setEditing(false);
    setDetail(undefined);
    setDetailError('');
    setNotice('');
    setSelection(id);
    if (selection === id) reload();
  }

  async function advance(incident: Incident) {
    if (saving) return;
    const next = incident.status === 'OPEN' ? 'IN_PROGRESS' : 'RESOLVED';
    setSaving(true);
    setNotice('');
    try {
      setDetail(await api<Incident>(`/api/incidents/${incident.id}/status`, json('PATCH', {
        revision: incident.revision, status: next,
      })));
      setNotice(`Case moved to ${statusLabel[next].toLowerCase()}.`);
      if (next === 'RESOLVED') focusDetail.current = true;
      reload();
    } catch (error) {
      setNotice(errorMessage(error));
      if (error instanceof ApiError && error.status === 409) reload();
    } finally {
      setSaving(false);
    }
  }

  return <>
    <header className="top"><div className="brand"><span className="mark" aria-hidden="true">↗</span> Turnaround Desk</div>
      <span className="context">Ground operations</span>
    </header>
    <main>
      <section className="hero"><div><p className="eyebrow">SHIFT WORKSPACE</p><h1>Incident queue</h1>
        <p>Track ground issues from first report to resolution.</p></div>
        <button className="primary" disabled={saving || creating || editing} onClick={() => { setEditing(true); setNotice(''); }}>＋ Report incident</button>
      </section>
      <section className="summary" aria-label="Queue summary">
        {cards.map(([key, label]) => <div className={key === 'urgent' ? 'urgent' : ''} key={key}>
          <span>{label}</span><strong>{summary?.[key] ?? '–'}</strong>
        </div>)}
      </section>
      <div className="sr-only" role="status">{notice}</div>
      <div className="workspace">
        <section className="panel" aria-labelledby="queue" aria-busy={loading}>
          <div className="panel-head"><h2 id="queue">All incidents</h2>
            <div className="filters">
              <label>Search<input type="search" value={query} maxLength={100} placeholder="Title, flight, airport" onChange={event => {
                setQuery(event.target.value); setOffset(0);
              }} /></label>
              <label>Status<select value={status} onChange={event => { setStatus(event.target.value); setOffset(0); }}>
                <option value="">All statuses</option>
                {statuses.map(value => <option key={value} value={value}>{statusLabel[value]}</option>)}
              </select></label>
              <label>Priority<select value={severity} onChange={event => { setSeverity(event.target.value); setOffset(0); }}>
                <option value="">All priorities</option>
                {severities.map(value => <option key={value} value={value}>{value.toLowerCase()}</option>)}
              </select></label>
            </div>
          </div>
          {loadError ? <p className="message" role="alert">{loadError} <button onClick={reload}>Retry</button></p>
            : loading && !page?.items.length ? <p className="message" role="status">Loading incidents…</p>
            : !page?.items.length ? <p className="message">{offset ? 'No cases on this page.' : 'No cases match these filters.'}</p>
            : <ul className="queue">{page.items.map(incident => <li key={incident.id}>
              <button className="queue-item" disabled={saving || creating || editing} aria-pressed={selection === incident.id && !editing}
                onClick={() => select(incident.id)}>
                <span><strong>{incident.title}</strong><small>{incident.flight} · {incident.airport}</small></span>
                <span className={`pill ${incident.severity.toLowerCase()}`}>{incident.severity.toLowerCase()}</span>
                <span className="status">{statusLabel[incident.status]}</span>
              </button>
            </li>)}</ul>}
          <div className="paging"><button disabled={offset === 0 || loading} onClick={() => setOffset(offset - pageSize)}>Previous</button>
            <span>Page {offset / pageSize + 1}</span><button disabled={loading || !!loadError || !page?.hasMore || offset + pageSize > 10000}
              onClick={() => setOffset(offset + pageSize)}>Next</button></div>
        </section>

        <aside className="panel detail" aria-label={editing ? 'Report incident' : 'Case details'}>
          {editing ? <NewIncident submitting={creating} onSubmitting={setCreating} onCancel={() => {
            focusDetail.current = true; setEditing(false);
          }} onCreated={incident => {
            focusDetail.current = true;
            setDetail(incident); setSelection(incident.id); setEditing(false); setOffset(0); setNotice('Incident reported.'); reload();
          }} />
            : <><h2 ref={detailHeading} tabIndex={-1}>Case details</h2>
              {notice && <p className="notice">{notice}</p>}
              {detailError ? <p role="alert">{detailError} <button onClick={reload}>Retry</button></p>
                : !selection ? <p>Select an incident from the queue, or report a new one.</p>
                : !detail ? <p role="status">Loading case…</p>
                : <div className="case">
                    <div className="case-tags"><span className={`pill ${detail.severity.toLowerCase()}`}>{detail.severity.toLowerCase()} priority</span>
                      <span className="pill">{statusLabel[detail.status]}</span></div>
                    <h3>{detail.title}</h3>
                    <p className="case-description">{detail.description}</p>
                    <dl><div><dt>Flight</dt><dd>{detail.flight}</dd></div><div><dt>Airport</dt><dd>{detail.airport}</dd></div>
                      <div><dt>Updated</dt><dd>{dateFormat.format(new Date(detail.updatedAt))}</dd></div></dl>
                    {detail.status !== 'RESOLVED' && <button className="primary" aria-disabled={saving} onClick={() => void advance(detail)}>
                      {saving ? 'Saving…' : detail.status === 'OPEN' ? 'Start work' : 'Resolve case'}
                    </button>}
                  </div>}
            </>}
        </aside>
      </div>
    </main>
  </>;
}

function NewIncident({ onCancel, onCreated, submitting, onSubmitting }: {
  onCancel: () => void;
  onCreated: (incident: Incident) => void;
  submitting: boolean;
  onSubmitting: (value: boolean) => void;
}) {
  const [error, setError] = useState('');
  const [fields, setFields] = useState<Record<string, string>>({});

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting) return;
    const data = Object.fromEntries(new FormData(event.currentTarget));
    onSubmitting(true); setError(''); setFields({});
    try {
      onCreated(await api<Incident>('/api/incidents', json('POST', data)));
    } catch (failure) {
      setError(errorMessage(failure));
      if (failure instanceof ApiError) setFields(failure.fields);
    } finally {
      onSubmitting(false);
    }
  }
  const fieldError = (name: string) => fields[name] && <small className="field-error" id={`${name}-error`}>{fields[name]}</small>;
  const describe = (name: string) => fields[name]
    ? { 'aria-describedby': `${name}-error`, 'aria-invalid': true } : {};

  return <form onSubmit={submit}>
    <h2>Report incident</h2>
    <label>Title<input name="title" required maxLength={120} autoFocus {...describe('title')} />{fieldError('title')}</label>
    <div className="two"><label>Flight<input name="flight" required pattern="[A-Za-z0-9]{2,3}[0-9]{1,4}[A-Za-z]?" placeholder="ZX204"
      {...describe('flight')} />{fieldError('flight')}</label>
      <label>Airport<input name="airport" required pattern="[A-Za-z]{3}" placeholder="LIS" {...describe('airport')} />
        {fieldError('airport')}</label></div>
    <label>Priority<select name="severity" defaultValue="MEDIUM">{severities.map(value => <option key={value} value={value}>{value.toLowerCase()}</option>)}</select></label>
    <label>Description<textarea name="description" rows={4} maxLength={1000} required {...describe('description')} />
      {fieldError('description')}</label>
    {error && <p className="field-error" role="alert">{error}</p>}
    <div className="form-actions"><button type="button" disabled={submitting} onClick={onCancel}>Cancel</button>
      <button className="primary" aria-disabled={submitting}>{submitting ? 'Reporting…' : 'Create incident'}</button></div>
  </form>;
}
