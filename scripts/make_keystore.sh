#!/bin/bash
# Creates the key that signs the app, with a random password. Run once, then back up keystore/ and
# keystore.properties somewhere safe: without them you can't publish updates to an installed app.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/env.sh
if [ -e keystore/release.jks ] || [ -e keystore.properties ]; then
  echo "A signing key already exists. Not replacing it." >&2
  exit 1
fi
umask 077
mkdir -p keystore
password="$(openssl rand -hex 24)"
# The password goes through the environment, so it never shows up in the process list.
KEYSTORE_PASSWORD="$password" keytool -genkeypair -keystore keystore/release.jks -storetype PKCS12 \
  -storepass:env KEYSTORE_PASSWORD -alias halalcheck -keyalg RSA -keysize 4096 -validity 10950 \
  -dname "CN=Taza" 2>/dev/null
cat > keystore.properties <<EOF
storeFile=keystore/release.jks
storePassword=$password
keyAlias=halalcheck
keyPassword=$password
EOF
echo "Created keystore/release.jks and keystore.properties. Back both up."
