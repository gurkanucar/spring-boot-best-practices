// Logto custom token claims (Console -> Custom JWT, or docker/logto/setup.sh).
// Runs for user access tokens and client-credentials tokens.
//
//   roles : the user's Logto role names (user tokens only); the REST API turns them into ROLE_*.
//   acl   : EMQX's per-client topic permissions, only in tokens for the MQTT API resource. Built from
//           the token's scopes, so one mechanism covers users, services and devices. EMQX applies the list in
//           order; it always ends with "deny all" because EMQX's JWT ACL otherwise lets through
//           whatever no rule mentions (authorization.no_match = deny in emqx.conf is the second lock).
//           ${username} is EMQX's placeholder, filled in with the MQTT username (= the token's sub).
const MQTT_RESOURCE = 'mqtt://emqx';

const getCustomJwtClaims = async ({ token, context }) => {
  const claims = {};

  if (context && context.user && Array.isArray(context.user.roles)) {
    claims.roles = context.user.roles.map((role) => role.name);
  }

  const audiences = Array.isArray(token.aud) ? token.aud : [token.aud];
  if (audiences.includes(MQTT_RESOURCE)) {
    const scopes = (token.scope || '').split(' ').filter(Boolean);
    const acl = [];
    // Devices are M2M applications: sub (and so ${username}) is the Logto client id, so this rule
    // confines a device to its own subtree devices/<client id>/...
    if (scopes.includes('mqtt:device')) {
      acl.push({ permission: 'allow', action: 'all', topic: 'devices/${username}/#' });
    }
    if (scopes.includes('mqtt:own')) {
      acl.push({ permission: 'allow', action: 'all', topic: 'users/${username}/#' });
    }
    if (scopes.includes('mqtt:telemetry:read')) {
      acl.push({ permission: 'allow', action: 'subscribe', topic: 'devices/+/telemetry' });
      acl.push({ permission: 'allow', action: 'subscribe', topic: 'devices/+/status' });
    }
    if (scopes.includes('mqtt:commands:write')) {
      acl.push({ permission: 'allow', action: 'publish', topic: 'devices/+/commands' });
    }
    acl.push({ permission: 'deny', action: 'all', topic: '#' });
    claims.acl = acl;
  }

  return claims;
};

// Logto evaluates the file as a script; the export only exists for the test.
if (typeof module !== 'undefined') module.exports = { getCustomJwtClaims };
