import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { stripTypeScriptTypes } from 'node:module';

const source = await readFile(new URL('../entry/src/main/ets/services/PendingRepairs.ets', import.meta.url), 'utf8');
const { pendingRepairPaths, prioritizedPendingRepairs } = await import('data:text/javascript;base64,' + Buffer.from(stripTypeScriptTypes(source.replace(/^import .*;$/gm, ''))).toString('base64'));

function preview(records) {
  const pages = pendingRepairPaths().map(path => {
    const query = new URL(path, 'http://example.invalid').searchParams;
    return records.filter(order => order.status === query.get('status') && order.priority === query.get('priority'))
      .sort((a, b) => b.submittedAt.localeCompare(a.submittedAt))
      .slice(0, Number(query.get('pageSize')));
  });
  return prioritizedPendingRepairs(pages, 3).map(item => item.id);
}

test('new completed records cannot hide an older unresolved order from the manager preview', () => {
  const records = [
    {id: 'old-open', status: 'SUBMITTED', priority: 'NORMAL', submittedAt: '2026-11-01T00:00:00Z'},
    ...Array.from({length: 8}, (_, i) => ({id: `done-${i}`, status: 'COMPLETED', submittedAt: `2026-11-07T0${i}:00:00Z`}))
  ];
  assert.deepEqual(preview(records), ['old-open']);
});

test('manager preview ranks status and urgency before submission time', () => {
  const records = ['SUBMITTED', 'ACCEPTED', 'PROCESSING', 'PENDING_CONFIRMATION', 'CANCELLED', 'REJECTED']
    .map((status, index) => ({id: status, status, priority: index === 1 ? 'URGENT' : 'NORMAL', submittedAt: `2026-11-0${index + 1}T00:00:00Z`}));
  assert.deepEqual(preview(records), ['SUBMITTED', 'ACCEPTED', 'PENDING_CONFIRMATION']);
});

test('newer ordinary submissions cannot hide older urgent submissions', () => {
  const submitted = (id, priority, day) => ({
    id, priority, status: 'SUBMITTED', submittedAt: `2026-11-0${day}T00:00:00Z`,
  });
  const records = [submitted('older-urgent', 'URGENT', 1), submitted('newer-urgent', 'URGENT', 2),
    ...Array.from({length: 5}, (_, i) => submitted(`ordinary-${i}`, 'NORMAL', i + 3))];
  assert.deepEqual(preview(records), ['newer-urgent', 'older-urgent', 'ordinary-4']);
  assert.equal(prioritizedPendingRepairs([[records[0]], [records[0]]], 3).length, 1);
});
