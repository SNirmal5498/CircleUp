#!/usr/bin/env bash
set -euo pipefail

# Generates local development CA, Group Service server certificate, and Expense Service
# client certificate for mutual TLS (mTLS) gRPC communication.
# NEVER commit generated keys or certificates to Git.

OUT_DIR="${1:-$(dirname "$0")/generated}"
DAYS="${CERT_DAYS:-365}"

mkdir -p "$OUT_DIR"

echo "Generating CircleUp development mTLS certificates in: $OUT_DIR"

# 1. Local development CA
openssl genrsa -out "$OUT_DIR/ca.key" 4096
openssl req -x509 -new -nodes -key "$OUT_DIR/ca.key" -sha256 -days "$DAYS" \
  -subj "/CN=CircleUp-Dev-Root-CA/O=CircleUp" \
  -out "$OUT_DIR/ca.crt"

# 2. Group Service certificate (serverAuth for :9093 + clientAuth for calling User Service :9091)
cat > "$OUT_DIR/group-server.ext" <<EOF
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth,clientAuth
subjectAltName=DNS:circleup-group,DNS:localhost
EOF

openssl genrsa -out "$OUT_DIR/group-server.key" 2048
openssl req -new -key "$OUT_DIR/group-server.key" \
  -subj "/CN=circleup-group/O=CircleUp" \
  -out "$OUT_DIR/group-server.csr"
openssl x509 -req -in "$OUT_DIR/group-server.csr" \
  -CA "$OUT_DIR/ca.crt" -CAkey "$OUT_DIR/ca.key" -CAcreateserial \
  -out "$OUT_DIR/group-server.crt" -days "$DAYS" -sha256 \
  -extfile "$OUT_DIR/group-server.ext"

# 3. Expense Service client certificate (SAN: DNS:circleup-expense)
cat > "$OUT_DIR/expense-client.ext" <<EOF
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=clientAuth
subjectAltName=DNS:circleup-expense
EOF

openssl genrsa -out "$OUT_DIR/expense-client.key" 2048
openssl req -new -key "$OUT_DIR/expense-client.key" \
  -subj "/CN=circleup-expense/O=CircleUp" \
  -out "$OUT_DIR/expense-client.csr"
openssl x509 -req -in "$OUT_DIR/expense-client.csr" \
  -CA "$OUT_DIR/ca.crt" -CAkey "$OUT_DIR/ca.key" -CAcreateserial \
  -out "$OUT_DIR/expense-client.crt" -days "$DAYS" -sha256 \
  -extfile "$OUT_DIR/expense-client.ext"

# 4. Media Service client certificate (SAN: DNS:circleup-media)
cat > "$OUT_DIR/media-client.ext" <<EOF
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=clientAuth
subjectAltName=DNS:circleup-media
EOF

openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$OUT_DIR/media-client.key"
openssl req -new -key "$OUT_DIR/media-client.key" \
  -subj "/CN=circleup-media/O=CircleUp" \
  -out "$OUT_DIR/media-client.csr"
openssl x509 -req -in "$OUT_DIR/media-client.csr" \
  -CA "$OUT_DIR/ca.crt" -CAkey "$OUT_DIR/ca.key" -CAcreateserial \
  -out "$OUT_DIR/media-client.crt" -days "$DAYS" -sha256 \
  -extfile "$OUT_DIR/media-client.ext"

# 5. User Service server certificate (SAN: DNS:circleup-user, DNS:localhost)
cat > "$OUT_DIR/user-server.ext" <<EOF
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
subjectAltName=DNS:circleup-user,DNS:localhost
EOF

openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$OUT_DIR/user-server.key"
openssl req -new -key "$OUT_DIR/user-server.key" \
  -subj "/CN=circleup-user/O=CircleUp" \
  -out "$OUT_DIR/user-server.csr"
openssl x509 -req -in "$OUT_DIR/user-server.csr" \
  -CA "$OUT_DIR/ca.crt" -CAkey "$OUT_DIR/ca.key" -CAcreateserial \
  -out "$OUT_DIR/user-server.crt" -days "$DAYS" -sha256 \
  -extfile "$OUT_DIR/user-server.ext"

# 6. Auth Service client certificate (SAN: DNS:circleup-auth)
cat > "$OUT_DIR/auth-client.ext" <<EOF
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=clientAuth
subjectAltName=DNS:circleup-auth
EOF

openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$OUT_DIR/auth-client.key"
openssl req -new -key "$OUT_DIR/auth-client.key" \
  -subj "/CN=circleup-auth/O=CircleUp" \
  -out "$OUT_DIR/auth-client.csr"
openssl x509 -req -in "$OUT_DIR/auth-client.csr" \
  -CA "$OUT_DIR/ca.crt" -CAkey "$OUT_DIR/ca.key" -CAcreateserial \
  -out "$OUT_DIR/auth-client.crt" -days "$DAYS" -sha256 \
  -extfile "$OUT_DIR/auth-client.ext"

# 7. Call Service client certificate (SAN: DNS:circleup-call)
cat > "$OUT_DIR/call-client.ext" <<EOF
basicConstraints=CA:FALSE
keyUsage=critical,digitalSignature,keyEncipherment
extendedKeyUsage=clientAuth
subjectAltName=DNS:circleup-call
EOF

openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$OUT_DIR/call-client.key"
openssl req -new -key "$OUT_DIR/call-client.key" \
  -subj "/CN=circleup-call/O=CircleUp" \
  -out "$OUT_DIR/call-client.csr"
openssl x509 -req -in "$OUT_DIR/call-client.csr" \
  -CA "$OUT_DIR/ca.crt" -CAkey "$OUT_DIR/ca.key" -CAcreateserial \
  -out "$OUT_DIR/call-client.crt" -days "$DAYS" -sha256 \
  -extfile "$OUT_DIR/call-client.ext"

# Clean up temporary CSR/extension/serial files
rm -f "$OUT_DIR"/*.csr "$OUT_DIR"/*.ext "$OUT_DIR"/*.srl

# Keep private keys restricted to owner read
chmod 600 "$OUT_DIR"/*.key
chmod 644 "$OUT_DIR"/*.crt

echo "Done. Generated CA, group-server, user-server, expense-client, media-client, auth-client, and call-client certs in $OUT_DIR"
