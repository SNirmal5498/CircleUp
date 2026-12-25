#!/bin/sh
set -eu

# Generates a least-privilege Valkey ACL file in /data/users.acl (tmpfs inside container)
# on every container start so ACL authentication survives container recreation without
# storing plaintext passwords in Git or host files.

if [ -z "${VALKEY_USERNAME:-}" ] || [ -z "${VALKEY_PASSWORD:-}" ]; then
  echo "ERROR: VALKEY_USERNAME and VALKEY_PASSWORD must be set for authenticated Valkey startup." >&2
  exit 1
fi

if [ "$VALKEY_USERNAME" = "default" ]; then
  echo "ERROR: VALKEY_USERNAME must not be 'default'." >&2
  exit 1
fi

ACL_FILE="/data/users.acl"
umask 077
# Disable unauthenticated default user and grant app user access minus dangerous admin/ACL commands.
{
  printf 'user default off\n'
  printf 'user %s on >%s ~* &* +@all -flushall -flushdb -shutdown -debug -module -acl\n' \
    "$VALKEY_USERNAME" "$VALKEY_PASSWORD"
} > "$ACL_FILE"

exec valkey-server --save "" --appendonly no --aclfile "$ACL_FILE"
