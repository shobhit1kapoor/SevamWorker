#!/usr/bin/env bash
set -euo pipefail

mode=${1:-preview}
ref=${STAGING_PROJECT_REF:-}
if [[ ! $ref =~ ^[a-z0-9]{20}$ || $ref == jvuhiqltwufzsjxhadga ]]; then
  echo 'Set a separate staging project reference; the original project is prohibited.' >&2
  exit 1
fi
if [[ $mode != preview && $mode != apply ]]; then
  echo 'Mode must be preview or apply.' >&2
  exit 1
fi
if [[ $mode == apply && ${CONFIRM_STAGING_REF:-} != "$ref" ]]; then
  echo 'Apply requires the exact staging project reference as confirmation.' >&2
  exit 1
fi
if [[ -z ${SUPABASE_ACCESS_TOKEN:-} || -z ${SUPABASE_DB_PASSWORD:-} ]]; then
  echo 'Supabase staging credentials are required.' >&2
  exit 1
fi

supabase db push --remote="$ref" --skip-vault --dry-run
if [[ $mode == preview ]]; then
  exit 0
fi

supabase db push --remote="$ref" --skip-vault --yes
for path in supabase/functions/*/; do
  name=${path%/}
  name=${name##*/}
  [[ $name == _shared ]] && continue
  case "$name" in
    partner-push|partner-push-drain|partner-cashfree-webhook|partner-cashfree-reconcile|customer-job-otp|partner-provider-readiness|partner-kyc-cleanup)
      supabase functions deploy "$name" --remote="$ref" --no-verify-jwt --use-api --yes ;;
    *) supabase functions deploy "$name" --remote="$ref" --use-api --yes ;;
  esac
done
