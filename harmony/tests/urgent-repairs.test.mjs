import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const source = (path) => readFile(new URL('../entry/src/main/ets/' + path, import.meta.url), 'utf8');

test('repair cards, detail and dispatch routes render the urgent badge and reason', async () => {
  const [parts, home, repairs, task, route] = await Promise.all([
    source('components/ServiceParts.ets'),
    source('features/home/HomeWorkspace.ets'),
    source('features/repairs/RepairWorkspace.ets'),
    source('features/dispatch/RouteTaskCard.ets'),
    source('features/dispatch/RoutePage.ets'),
  ]);
  assert.match(parts, /serviceUrgentBadge[\s\S]*?Text\('▲ 加急'\)/);
  for (const view of [home, repairs]) {
    assert.match(view, /\$\$\.order\.priority === 'URGENT'[^\n]*serviceUrgentBadge\(/);
    assert.match(view, /'加急原因：' \+ \$\$\.order\.urgentReason/);
  }
  assert.match(repairs, /selected\.priority === 'URGENT'[^\n]*serviceUrgentBadge\(/);
  assert.match(repairs, /label: '加急原因', value: this\.state\.selected\.urgentReason/);
  assert.match(repairs, /controller\.setPriority\(/);
  assert.match(repairs, /repairPriorityFilter = \['', 'URGENT', 'NORMAL'\]\[index\]/);
  assert.match(task, /this\.task\.priority === 'URGENT'[^\n]*serviceUrgentBadge\(/);
  assert.match(task, /'加急原因：' \+ this\.task\.urgentReason/);
  assert.match(route, /item\.task\.priority === 'URGENT'[^\n]*serviceUrgentBadge\(/);
  assert.match(route, /'加急原因：' \+ item\.task\.urgentReason/);
});
