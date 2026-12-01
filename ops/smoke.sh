#!/usr/bin/env bash
set -euo pipefail

base=${BASE_URL:-http://127.0.0.1:8088}
for ((i = 0; i < 45; i++)); do
    if curl --fail --silent --max-time 3 "$base/api/summary" >/dev/null; then break; fi
    sleep 2
done

node --input-type=module - "$base" <<'JS'
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';

const base = process.argv[2];
const call = (path, method, body) => fetch(base + path, {
  method,
  ...(body && { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }),
  signal: AbortSignal.timeout(8000),
});
assert.equal((await call('/')).status, 200);
assert.equal((await call('/api/incidents?' + new URLSearchParams({ q: 'a' + String.fromCharCode(0) + 'b' }))).status, 400);
const title = 'Smoke ' + randomUUID();
const response = await call('/api/incidents', 'POST', {
  title, flight: 'ZX204', airport: 'LIS', description: 'Synthetic smoke check.', severity: 'HIGH',
});
assert.equal(response.status, 201);
const location = response.headers.get('Location');
const created = await response.json();
const persisted = await (await call(location)).json();
assert.equal(persisted.createdAt, created.createdAt);
const statuses = await Promise.all([0, 0].map(revision =>
  call(location + '/status', 'PATCH', { revision, status: 'IN_PROGRESS' }).then(reply => reply.status)));
assert.deepEqual(statuses.sort(), [200, 409]);
const results = await (await call('/api/incidents?' + new URLSearchParams({ q: title }))).json();
assert.equal(results.items.length, 1);
assert.equal(results.items[0].revision, 1);
assert.equal((await call(location + '/status', 'PATCH', { revision: 1, status: 'RESOLVED' })).status, 200);
console.log('Verified PostgreSQL persistence, search, one concurrent winner and resolution.');
JS
