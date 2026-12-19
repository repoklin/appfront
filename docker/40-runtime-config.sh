#!/bin/sh
set -eu

API_URL="${API_URL:-}"
APP_CHECK_RECAPTCHA_SITE_KEY="${APP_CHECK_RECAPTCHA_SITE_KEY:-}"

# These values are public client configuration, not secrets. Restrict characters
# so a deployment variable cannot inject executable JavaScript into the bundle.
case "$API_URL" in
  *[!A-Za-z0-9:/._-]*)
    echo "API_URL contains unsupported characters." >&2
    exit 1
    ;;
esac

case "$APP_CHECK_RECAPTCHA_SITE_KEY" in
  *[!A-Za-z0-9_-]*)
    echo "APP_CHECK_RECAPTCHA_SITE_KEY contains unsupported characters." >&2
    exit 1
    ;;
esac

printf 'window.KRIPTA_CONFIG = Object.freeze({apiBaseUrl:"%s",appCheckRecaptchaSiteKey:"%s"});\n' \
  "$API_URL" "$APP_CHECK_RECAPTCHA_SITE_KEY" \
  > /usr/share/nginx/html/runtime-config.js
