import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const relayScript = fileURLToPath(new URL('../../scripts/lan-relay.mjs', import.meta.url));

function freePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.listen(0, '127.0.0.1', () => {
      const { port } = srv.address();
      srv.close((err) => (err ? reject(err) : resolve(port)));
    });
    srv.on('error', reject);
  });
}

test('a colliding lan-relay instance exits without clobbering the live owner pidFile', async () => {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'dormlink-relay-'));
  const pidFile = path.join(tmpDir, 'lan-relay.pid');
  const port = await freePort();
  const cfg = JSON.stringify({
    pidFile,
    mappings: [{ listenHost: '127.0.0.1', listenPort: port, targetHost: '127.0.0.1', targetPort: port }],
  });

  const owner = spawn(process.execPath, [relayScript, cfg], { stdio: ['ignore', 'pipe', 'pipe'] });
  try {
    await new Promise((resolve, reject) => {
      owner.stdout.on('data', (chunk) => {
        if (String(chunk).includes('Listening on')) resolve();
      });
      owner.on('exit', (code) => reject(new Error(`Owner exited early with ${code}`)));
    });

    assert.equal(fs.readFileSync(pidFile, 'utf8').trim(), String(owner.pid));

    const collideCode = await new Promise((resolve) => {
      const dup = spawn(process.execPath, [relayScript, cfg], { stdio: 'ignore' });
      dup.on('exit', (code) => resolve(code));
    });

    assert.equal(collideCode, 1);
    assert.equal(fs.readFileSync(pidFile, 'utf8').trim(), String(owner.pid));
  } finally {
    owner.kill();
    await new Promise((resolve) => owner.on('exit', resolve));
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});
