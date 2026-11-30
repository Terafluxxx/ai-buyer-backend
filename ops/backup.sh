#!/usr/bin/env bash
# Atomic, immutable backup sets. Differential images refer directly to the weekly full image.
set -euo pipefail
umask 077
: "${BACKUP_DIR:?}" "${PGDATABASE:?}" "${BACKUP_REMOTE:?Set private rclone remote and prefix}"
mkdir -p "$BACKUP_DIR"
cd "$BACKUP_DIR"
exec 9>.lock
flock -n 9 || exit 1
week=$(date -u +%G-W%V)
stamp=$(date -u +%Y%m%dT%H%M%S%NZ)
mode=${1:-auto}
case "$mode" in auto) if [[ -f "$week/base" ]]; then mode=diff; else mode=full; fi;; full|diff);; *) exit 2;; esac
mkdir -p "$week"
work=$(mktemp -d "$week/.pending.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
args=()
if [[ $mode == diff ]]; then
    base=$(cat "$week/base")
    args+=(--incremental="$week/$base/manifest")
    printf '%s\n' "$base" >"$work/parent"
else
    pg_dump -Fc --no-owner --no-acl --file="$work/database.dump" "$PGDATABASE"
fi
pg_basebackup --pgdata="$work/image" --checkpoint=fast --wal-method=stream "${args[@]}"
pg_verifybackup "$work/image"
cp "$work/image/backup_manifest" "$work/manifest"
tar -C "$work/image" -czf "$work/image.tar.gz" .
rm -rf -- "$work/image"
files=(image.tar.gz manifest)
if [[ $mode == diff ]]; then files+=(parent); else files+=(database.dump); fi
(cd "$work" && sha256sum "${files[@]}" > SHA256SUMS)
name="$mode-$stamp"
# Archive is eligible for recovery only after upload, round-trip verification and READY marker.
rclone copy "$work" "$BACKUP_REMOTE/$week/$name" --immutable
rclone check "$work" "$BACKUP_REMOTE/$week/$name" --download
printf '%s\n' "$name" >"$work/READY"
rclone copyto "$work/READY" "$BACKUP_REMOTE/$week/$name/READY" --immutable
mv "$work" "$week/$name"
if [[ $mode == full ]]; then
    printf '%s\n' "$name" >"$week/.base.tmp"
    mv "$week/.base.tmp" "$week/base"
fi
printf 'Verified backup: %s/%s\n' "$week" "$name"
