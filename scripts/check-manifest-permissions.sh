#!/usr/bin/env bash
set -euo pipefail

# Checks merged AndroidManifest.xml files for forbidden network permissions.
# standard flavor: MUST NOT declare INTERNET, ACCESS_NETWORK_STATE, or ACCESS_WIFI_STATE.
# gmail flavor (when added): allows ONLY INTERNET and ACCESS_NETWORK_STATE beyond base permissions.

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APP_BUILD="${ROOT_DIR}/app/build/intermediates/merged_manifests"

check_manifest() {
  local flavor="$1"
  local manifest_path="$2"

  if [[ ! -f "${manifest_path}" ]]; then
    echo "Skipping ${flavor}: merged manifest not found at ${manifest_path}"
    return 0
  fi

  local perms
  perms="$(grep -oE 'android:name="android\.permission\.[^"]+"' "${manifest_path}" | sed -E 's/android:name="([^"]+)"/\1/' | sort -u || true)"

  echo "Permissions in ${flavor} (${manifest_path}):"
  echo "${perms:-  (none)}"

  if [[ "${flavor}" == "standard" ]]; then
    if ! grep -q 'android:allowBackup="false"' "${manifest_path}"; then
      echo "ERROR: android:allowBackup=\"false\" missing in ${manifest_path}!" >&2
      exit 1
    fi
    for forbidden in \
      "android.permission.INTERNET" \
      "android.permission.ACCESS_NETWORK_STATE" \
      "android.permission.ACCESS_WIFI_STATE" \
      "android.permission.CHANGE_NETWORK_STATE" \
      "android.permission.CHANGE_WIFI_STATE"; do
      if grep -qx "${forbidden}" <<< "${perms}"; then
        echo "ERROR: Forbidden permission ${forbidden} found in standard flavor!" >&2
        exit 1
      fi
    done
  elif [[ "${flavor}" == "gmail" ]]; then
    for forbidden in \
      "android.permission.ACCESS_WIFI_STATE" \
      "android.permission.CHANGE_NETWORK_STATE" \
      "android.permission.CHANGE_WIFI_STATE"; do
      if grep -qx "${forbidden}" <<< "${perms}"; then
        echo "ERROR: Forbidden permission ${forbidden} found in gmail flavor!" >&2
        exit 1
      fi
    done
  fi
}

check_addon_manifest() {
  local manifest_path="$1"
  local perms
  perms="$(grep -oE 'android:name="(android\.permission|com\.mizuq\.permission)\.[^"]+"' "${manifest_path}" | sed -E 's/android:name="([^"]+)"/\1/' | sort -u || true)"

  echo "Permissions in gmail-addon (${manifest_path}):"
  echo "${perms:-  (none)}"

  for forbidden in \
    "android.permission.READ_SMS" \
    "android.permission.RECEIVE_SMS" \
    "android.permission.SEND_SMS" \
    "android.permission.ACCESS_WIFI_STATE" \
    "android.permission.CHANGE_NETWORK_STATE" \
    "android.permission.CHANGE_WIFI_STATE" \
    "android.permission.READ_EXTERNAL_STORAGE" \
    "android.permission.WRITE_EXTERNAL_STORAGE"; do
    if grep -qx "${forbidden}" <<< "${perms}"; then
      echo "ERROR: Forbidden permission ${forbidden} found in gmail-addon!" >&2
      exit 1
    fi
  done
}

STD_RELEASE="${APP_BUILD}/standardRelease/processStandardReleaseManifest/AndroidManifest.xml"
STD_DEBUG="${APP_BUILD}/standardDebug/processStandardDebugManifest/AndroidManifest.xml"

if [[ -f "${STD_RELEASE}" ]]; then
  check_manifest "standard" "${STD_RELEASE}"
elif [[ -f "${STD_DEBUG}" ]]; then
  check_manifest "standard" "${STD_DEBUG}"
else
  echo "ERROR: No standard merged manifest found under ${APP_BUILD}." >&2
  exit 1
fi

GMAIL_RELEASE="${APP_BUILD}/gmailRelease/processGmailReleaseManifest/AndroidManifest.xml"
if [[ -f "${GMAIL_RELEASE}" ]]; then
  check_manifest "gmail" "${GMAIL_RELEASE}"
fi

ADDON_BUILD="${ROOT_DIR}/gmail-addon/build/intermediates/merged_manifests"
ADDON_RELEASE="${ADDON_BUILD}/release/processReleaseManifest/AndroidManifest.xml"
ADDON_DEBUG="${ADDON_BUILD}/debug/processDebugManifest/AndroidManifest.xml"
if [[ -f "${ADDON_RELEASE}" ]]; then
  check_addon_manifest "${ADDON_RELEASE}"
elif [[ -f "${ADDON_DEBUG}" ]]; then
  check_addon_manifest "${ADDON_DEBUG}"
fi

echo "Manifest permission checks passed."
