#!/bin/bash
#set -x

# Generates a TLS certificate for the mail server, signed by a certificate authority made for
# the occasion, using the JDK's keytool.
#
#   tools/generate-self-signed-cert.sh [--force] [extra-hostname-or-ip ...]
#
# Writes, relative to the current directory:
#   certs/jasper.p12   PKCS12 keystore for the server: its private key, its certificate, and
#                      the authority's certificate
#   certs/jasper.crt   the authority's certificate alone (PEM), to install as trusted on your
#                      devices
#
# The server's certificate is valid for localhost, 127.0.0.1, this machine's hostname (and
# <hostname>.local), its LAN IP if one can be found, plus any extra names/IPs passed in.
#
# Why an authority, and not one self-signed certificate: a device that is told to trust a
# certificate as a root accepts anything that certificate's key signs, for any site. So the
# thing devices trust here is an authority whose private key is thrown away as soon as it has
# signed the server's certificate. What stays on the server can only ever be the mail server.
# The price: a new certificate (they last 825 days) means a new authority to trust.
#
# Mail clients will warn about the certificate until you trust the authority: Thunderbird and
# Apple Mail offer to on first connect; on iOS, install the user's mail profile from Remote
# Manager (it carries the authority's certificate), or AirDrop/email yourself certs/jasper.crt
# and install that, then enable it under Settings > General > About > Certificate Trust
# Settings. For a certificate every device already trusts, use mkcert or Let's Encrypt and
# point tls.certificates / tls.private-key at the PEM files instead.

set -euo pipefail

OUT_DIR="certs"
KEYSTORE="${OUT_DIR}/jasper.p12"
CERT="${OUT_DIR}/jasper.crt"
ALIAS="jasper"
CA_ALIAS="jasper-ca"
# Apple platforms reject TLS server certificates valid for more than 825 days.
VALIDITY_DAYS=825

FORCE=false
EXTRA_NAMES=()
for arg in "$@"; do
  if [ "${arg}" = "--force" ]; then
    FORCE=true
  else
    EXTRA_NAMES+=("${arg}")
  fi
done

if ! command -v keytool > /dev/null; then
  echo "keytool not found; it ships with the JDK. Is JAVA_HOME/bin on your PATH?"
  exit 1
fi

if [ -e "${KEYSTORE}" ] && [ "${FORCE}" != "true" ]; then
  echo "${KEYSTORE} already exists; pass --force to replace it."
  exit 1
fi

HOST="$(hostname -s)"
LAN_IP="$(ipconfig getifaddr en0 2> /dev/null || hostname -I 2> /dev/null | awk '{print $1}' || true)"

SAN="dns:localhost,ip:127.0.0.1,dns:${HOST},dns:${HOST}.local"
if [ -n "${LAN_IP}" ]; then
  SAN="${SAN},ip:${LAN_IP}"
fi
for name in "${EXTRA_NAMES[@]+"${EXTRA_NAMES[@]}"}"; do
  if [[ "${name}" =~ ^[0-9.]+$ ]]; then
    SAN="${SAN},ip:${name}"
  else
    SAN="${SAN},dns:${name}"
  fi
done

# 16 random bytes as hex. (Not `tr < /dev/urandom | head`, which dies of SIGPIPE under pipefail.)
random_password() {
  od -An -N16 -tx1 /dev/urandom | tr -d ' \n'
}
PASSWORD="$(random_password)"
CA_PASSWORD="$(random_password)"

mkdir -p "${OUT_DIR}"
rm -f "${KEYSTORE}" "${CERT}"

# The authority's key lives only in this directory, which is removed however the script ends.
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "${WORK_DIR}"' EXIT
CA_KEYSTORE="${WORK_DIR}/ca.p12"

# The authority: may sign server certificates directly (pathlen:0), and nothing else.
keytool -genkeypair \
  -alias "${CA_ALIAS}" \
  -keyalg RSA -keysize 2048 -sigalg SHA256withRSA \
  -validity "${VALIDITY_DAYS}" \
  -dname "CN=Jasper Root CA (${HOST})" \
  -ext "BC:critical=ca:true,pathlen:0" \
  -ext "KU:critical=keyCertSign,cRLSign" \
  -storetype PKCS12 \
  -keystore "${CA_KEYSTORE}" \
  -storepass "${CA_PASSWORD}" \
  -keypass "${CA_PASSWORD}"

keytool -exportcert -rfc \
  -alias "${CA_ALIAS}" \
  -keystore "${CA_KEYSTORE}" \
  -storepass "${CA_PASSWORD}" \
  -file "${CERT}"

# The server's key, with a placeholder certificate that the authority's replaces below.
keytool -genkeypair \
  -alias "${ALIAS}" \
  -keyalg RSA -keysize 2048 -sigalg SHA256withRSA \
  -validity "${VALIDITY_DAYS}" \
  -dname "CN=${HOST}" \
  -storetype PKCS12 \
  -keystore "${KEYSTORE}" \
  -storepass "${PASSWORD}" \
  -keypass "${PASSWORD}"

keytool -certreq \
  -alias "${ALIAS}" \
  -keystore "${KEYSTORE}" \
  -storepass "${PASSWORD}" \
  -file "${WORK_DIR}/server.csr"

keytool -gencert -rfc \
  -alias "${CA_ALIAS}" \
  -keystore "${CA_KEYSTORE}" \
  -storepass "${CA_PASSWORD}" \
  -sigalg SHA256withRSA \
  -validity "${VALIDITY_DAYS}" \
  -ext "SAN=${SAN}" \
  -ext "EKU=serverAuth" \
  -ext "KU:critical=digitalSignature,keyEncipherment" \
  -ext "BC:critical=ca:false" \
  -infile "${WORK_DIR}/server.csr" \
  -outfile "${WORK_DIR}/server.crt"

# Server certificate first, then the authority's: the chain the server presents.
cat "${WORK_DIR}/server.crt" "${CERT}" > "${WORK_DIR}/chain.crt"
keytool -importcert -noprompt \
  -alias "${ALIAS}" \
  -keystore "${KEYSTORE}" \
  -storepass "${PASSWORD}" \
  -file "${WORK_DIR}/chain.crt" > /dev/null 2>&1

chmod 600 "${KEYSTORE}"

echo
echo "Certificate valid for: ${SAN}"
echo "Trust on your devices:  $(pwd)/${CERT}"
echo
echo "Add this to your config (e.g. ~/.config/jasper/jasper-dev.conf):"
echo
echo "  jasper.imap.tls {"
echo "    enabled = true"
echo "    keystore = \"$(pwd)/${KEYSTORE}\""
echo "    password = \"${PASSWORD}\""
echo "  }"
