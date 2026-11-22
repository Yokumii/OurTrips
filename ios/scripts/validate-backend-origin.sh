#!/bin/bash
set -euo pipefail

origin="${OURTRIPS_API_ORIGIN:-}"
if [[ -z "$origin" ]]; then
  echo 'error: Set OURTRIPS_API_ORIGIN in Config/Backend.local.xcconfig or pass it to xcodebuild.' >&2
  exit 1
fi

# Only an origin is accepted; paths, credentials, queries and fragments are forbidden.
if [[ ! "$origin" =~ ^https?://(\[[0-9a-fA-F:]+\]|[a-zA-Z0-9.-]+)(:([0-9]{1,5}))?/?$ ]]; then
  echo 'error: OURTRIPS_API_ORIGIN must be an http(s) origin without credentials, path, query or fragment.' >&2
  exit 1
fi

port="${BASH_REMATCH[3]:-}"
if [[ -n "$port" ]] && (( 10#$port < 1 || 10#$port > 65535 )); then
  echo 'error: OURTRIPS_API_ORIGIN port must be between 1 and 65535.' >&2
  exit 1
fi

if [[ "${CONFIGURATION:-}" != Debug && "$origin" != https://* ]]; then
  echo 'error: OURTRIPS_API_ORIGIN must use HTTPS outside Debug builds.' >&2
  exit 1
fi
