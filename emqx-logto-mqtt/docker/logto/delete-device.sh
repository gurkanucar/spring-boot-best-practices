#!/usr/bin/env bash
# Deletes a device created by create-device.sh: its Logto machine-to-machine application.
# Refuses anything that is not a device (wrong type or no "device" role), so a typo cannot delete
# emqx-web, mqtt-service or the Management API application.
#
# Needs: the same .env / environment as setup.sh (ENV_FILE, LOGTO_ENDPOINT, LOGTO_TOKEN_ENDPOINT,
# LOGTO_M2M_CLIENT_ID / LOGTO_M2M_CLIENT_SECRET).
#
# Usage (from the module directory): bash docker/logto/delete-device.sh <client_id>
set -euo pipefail
# A failing API call inside $(...) must stop the script, not yield an empty value.
shopt -s inherit_errexit

client_id=${1:-}
# The id goes into a URL path; Logto ids are letters, digits and dashes.
[[ $client_id =~ ^[A-Za-z0-9_-]+$ ]] || { echo "Usage: $0 <client_id>" >&2; exit 2; }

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

app=$(api GET "/api/applications/$client_id") \
  || { echo "No application with id $client_id (see the error above)" >&2; exit 1; }
type=$(jq -r .type <<< "$app")
[ "$type" = MachineToMachine ] \
  || { echo "Application $client_id is of type $type, not a device: not deleted" >&2; exit 1; }
roles=$(api GET "/api/applications/$client_id/roles")
jq -e 'any(.[]; .name == "device")' <<< "$roles" > /dev/null \
  || { echo "Application $client_id does not have the role device: not deleted" >&2; exit 1; }

name=$(jq -r .name <<< "$app")
api DELETE "/api/applications/$client_id" > /dev/null
echo "Deleted device \"$name\" ($client_id)"

cat >&2 << EOF
Note: the device's current access token stays valid until it expires (max 24 h); EMQX checks only
the signature and the claims. To cut the device off at once, also kick and ban its client id in EMQX:
  DELETE /api/v5/clients/$client_id
  POST   /api/v5/banned   {"as": "clientid", "who": "$client_id"}
EOF
