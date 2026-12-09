// Fixed examples for mqtt-claims.js. Run without a local Node:
//   docker run --rm -v "$PWD/docker/logto:/w" -w /w node:22-alpine node mqtt-claims.test.js
const assert = require('node:assert/strict');
const { getCustomJwtClaims } = require('./mqtt-claims.js');

const MQTT = 'mqtt://emqx';
const deny = { permission: 'deny', action: 'all', topic: '#' };

(async () => {
  // A user who owns their topics only.
  let c = await getCustomJwtClaims({
    token: { aud: MQTT, scope: 'mqtt:own' },
    context: { user: { roles: [{ name: 'user' }] } },
  });
  assert.deepEqual(c.roles, ['user']);
  assert.deepEqual(c.acl, [
    { permission: 'allow', action: 'all', topic: 'users/${username}/#' },
    deny,
  ]);

  // A service (client credentials: no context at all).
  c = await getCustomJwtClaims({
    token: { aud: MQTT, scope: 'mqtt:telemetry:read mqtt:commands:write' },
  });
  assert.equal(c.roles, undefined);
  assert.deepEqual(c.acl, [
    { permission: 'allow', action: 'subscribe', topic: 'devices/+/telemetry' },
    { permission: 'allow', action: 'subscribe', topic: 'devices/+/status' },
    { permission: 'allow', action: 'publish', topic: 'devices/+/commands' },
    deny,
  ]);

  // No MQTT scope granted: still ends with deny all.
  c = await getCustomJwtClaims({ token: { aud: MQTT, scope: '' } });
  assert.deepEqual(c.acl, [deny]);

  // A token for another API (the REST API) gets roles but never an acl.
  c = await getCustomJwtClaims({
    token: { aud: 'http://localhost:8103/api', scope: 'telemetry:read' },
    context: { user: { roles: [{ name: 'admin' }, { name: 'user' }] } },
  });
  assert.deepEqual(c.roles, ['admin', 'user']);
  assert.equal(c.acl, undefined);

  // A device (client credentials, no context): its own subtree only. ${username} is the client id,
  // because EMQX has already checked username == sub.
  const own = { permission: 'allow', action: 'all', topic: 'devices/${username}/#' };
  c = await getCustomJwtClaims({ token: { aud: MQTT, scope: 'mqtt:device' } });
  assert.equal(c.roles, undefined);
  assert.deepEqual(c.acl, [own, deny]);

  // Device scope combined with telemetry read: own subtree first, deny last.
  c = await getCustomJwtClaims({ token: { aud: MQTT, scope: 'mqtt:device mqtt:telemetry:read' } });
  assert.deepEqual(c.acl, [
    own,
    { permission: 'allow', action: 'subscribe', topic: 'devices/+/telemetry' },
    { permission: 'allow', action: 'subscribe', topic: 'devices/+/status' },
    deny,
  ]);

  // A device token for the REST API never carries an acl.
  c = await getCustomJwtClaims({
    token: { aud: 'http://localhost:8103/api', scope: 'device telemetry:publish' },
  });
  assert.equal(c.acl, undefined);

  // aud may be an array.
  c = await getCustomJwtClaims({ token: { aud: [MQTT], scope: 'mqtt:own' } });
  assert.equal(c.acl.length, 2);

  console.log('mqtt-claims: all examples pass');
})();
