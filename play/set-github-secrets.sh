#!/usr/bin/env bash
# Puts the upload key into the GitHub secrets that .github/workflows/play.yml signs with
# (play/README.md, step 4). Reads upload-keystore.jks and keystore.properties from the project root;
# nothing is printed. Needs `gh` signed in with access to the repository.
set -euo pipefail
cd "$(dirname "$0")/.."
REPO=ruperstilcki/kodopocket-android

for file in upload-keystore.jks keystore.properties; do
  if [ ! -f "$file" ]; then echo "$file ne postoji; prvo pokreni play/make-upload-key.sh." >&2; exit 1; fi
done
value() { sed -n "s/^$1=//p" keystore.properties | tr -d '\n'; }

base64 -w0 upload-keystore.jks | gh secret set SIGNING_KEYSTORE_BASE64 --repo "$REPO"
value storePassword | gh secret set SIGNING_STORE_PASSWORD --repo "$REPO"
value keyAlias | gh secret set SIGNING_KEY_ALIAS --repo "$REPO"
value keyPassword | gh secret set SIGNING_KEY_PASSWORD --repo "$REPO"
echo "Tajne SIGNING_* su postavljene u $REPO:"
gh secret list --repo "$REPO"
