import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

test('login screens expose account activation entry without self-registration wording', async () => {
  const harmonyLogin = await readFile(new URL('../entry/src/main/ets/pages/Index.ets', import.meta.url), 'utf8');
  const webLogin = await readFile(new URL('../../web/src/pages/LoginPage.vue', import.meta.url), 'utf8');

  assert.match(harmonyLogin, /id\('login-activate'\)/);
  assert.match(harmonyLogin, /账号激活/);
  assert.match(harmonyLogin, /验证并激活/);
  assert.doesNotMatch(harmonyLogin, /注册/);

  assert.match(webLogin, /账号激活/);
  assert.match(webLogin, /宿管账号激活/);
  assert.match(webLogin, /验证并激活/);
  assert.doesNotMatch(webLogin, /注册/);
});
