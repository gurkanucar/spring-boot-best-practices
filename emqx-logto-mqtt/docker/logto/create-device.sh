#!/usr/bin/env bash
# Registers one IoT device as a Logto machine-to-machine application with the "device" role.
# The device then gets its own access tokens with the client credentials grant: no device table,
# no device password in our application, and Logto's client id is the device id everywhere
# (MQTT username and client id, topics devices/<client id>/...).
#
# stdout carries only "client_id=..." and "client_secret=..." (so the output can be redirected into
# a file for flashing); everything else goes to stderr.
#
# Needs: docker/logto/setup.sh has run (role "device"), and the same .env / environment as setup.sh
# (ENV_FILE, LOGTO_ENDPOINT, LOGTO_TOKEN_ENDPOINT, LOGTO_M2M_CLIENT_ID / LOGTO_M2M_CLIENT_SECRET).
#
# Usage (from the module directory): bash docker/logto/create-device.sh <name>
set -euo pipefail
# A failing API call inside $(...) must stop the script, not yield an empty value.
shopt -s inherit_errexit

name=${1:-}
[ -n "$name" ] || { echo "Usage: $0 <device name>" >&2; exit 2; }

cd "$(dirname "$0")/../.."
ENV_FILE=${ENV_FILE:-.env}
set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

LOGTO=${LOGTO_ENDPOINT:-http://localhost:3011}
TOKEN_ENDPOINT=${LOGTO_TOKEN_ENDPOINT:-$LOGTO}
: "${LOGTO_M2M_CLIENT_ID:?set LOGTO_M2M_CLIENT_ID in $ENV_FILE}"
: "${LOGTO_M2M_CLIENT_SECRET:?set LOGTO_M2M_CLIENT_SECRET in $ENV_FILE}"

# Management API token, as in setup.sh.
token=$(curl -sf -u "$LOGTO_M2M_CLIENT_ID:$LOGTO_M2M_CLIENT_SECRET" \
  -d grant_type=client_credentials -d resource=https://default.logto.app/api -d scope=all \
  "$TOKEN_ENDPOINT/oidc/token" | sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p') || true
[ -n "$token" ] || { echo "Could not get a Management API token: check the M2M app and its role" >&2; exit 1; }

api() { # method path [json] -> response body; non-zero with the error body on stderr for HTTP >= 300
  local response status
  response=$(curl -sS -X "$1" "$LOGTO$2" -H "Authorization: Bearer $token" \
    -H "Content-Type: application/json" ${3:+--data-binary "$3"} -w '\n%{http_code}')
  status=${response##*$'\n'}
  response=${response%$'\n'*}
  if [ "$status" -ge 300 ]; then
    echo "Management API $1 $2 failed: HTTP $status $response" >&2
    return 1
  fi
  printf '%s' "$response"
}

if command -v jq > /dev/null 2>&1; then JQ=(command jq); else JQ=(docker run --rm -i ghcr.io/jqlang/jq:1.7.1); fi
jq() { "${JQ[@]}" "$@"; }

# Logto allows duplicate application names; a second device with the same name would be ambiguous.
# "search" narrows the list on the server (with thousands of devices the full list is large); the
# exact comparison is done here.
query=$(jq -rn --arg n "$name" '$n | @uri')
existing=$(api GET "/api/applications?search=$query" | jq -r --arg n "$name" '.[] | select(.name == $n) | .id')
[ -z "$existing" ] || { echo "An application named \"$name\" already exists ($existing)" >&2; exit 1; }

roles=$(api GET /api/roles)
role_id=$(jq -r '.[] | select(.name == "device" and .type == "MachineToMachine") | .id' <<< "$roles")
[ -n "$role_id" ] || { echo "No machine-to-machine role \"device\": run docker/logto/setup.sh first" >&2; exit 1; }

app_id=$(api POST /api/applications "$(jq -n --arg n "$name" \
  '{name: $n, type: "MachineToMachine", description: "IoT device"}')" | jq -r .id)
[ -n "$app_id" ] || { echo "Logto returned no application id" >&2; exit 1; }
api POST "/api/applications/$app_id/roles" "{\"roleIds\": [\"$role_id\"]}" > /dev/null
# Logto 1.43 does not return the secret when creating the application; it is read separately.
secret=$(api GET "/api/applications/$app_id/secrets" | jq -r '.[0].value // empty')
[ -n "$secret" ] || { echo "Application $app_id has no secret" >&2; exit 1; }

echo "client_id=$app_id"
echo "client_secret=$secret"

cat >&2 << EOF

Device "$name" registered (Logto application $app_id, role device).
What the device does:
  1. POST $LOGTO/oidc/token
       Authorization: Basic base64(client_id:client_secret)
       Content-Type: application/x-www-form-urlencoded
       grant_type=client_credentials&resource=mqtt://emqx&scope=mqtt:device
  2. Keep the access token for its full lifetime (24 h, "expires_in"); fetch the next one shortly
     before it expires, with a random delay (jitter) so that many devices never ask at the same time.
  3. MQTT: username = client_id ($app_id), password = the access token, client id = client_id.
     Topics: devices/$app_id/telemetry, devices/$app_id/status, devices/$app_id/commands.
WARNING: the client secret is as sensitive as a password. Store it only on the device; whoever
has it can act as this device until the application is deleted (docker/logto/delete-device.sh).
EOF
