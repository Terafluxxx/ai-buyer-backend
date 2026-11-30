#!/usr/bin/env bash
# Reconstruct a PG17 cluster from a verified private remote into a new PGDATA.
set -euo pipefail
umask 077
: "${BACKUP_REMOTE:?}"
week=${1:?ISO week}; name=${2:?set name}; dest=${3:?new absolute PGDATA}
[[ $week =~ ^[0-9]{4}-W[0-9]{2}$ && $name =~ ^(full|diff)-[0-9]+T[0-9]+Z$ && $dest == /* && ! -e $dest ]]
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
fetch() {
    local set=$1 part=$2
    mkdir "$work/$part" "$work/$part/image"
    rclone copy "$BACKUP_REMOTE/$week/$set" "$work/$part"
    [[ $(cat "$work/$part/READY") == "$set" ]]
    (cd "$work/$part" && sha256sum -c SHA256SUMS && tar --no-same-owner -xzf image.tar.gz -C image)
    pg_verifybackup "$work/$part/image"
}
fetch "$name" current
if [[ $name == diff-* ]]; then
    base=$(cat "$work/current/parent")
    [[ $base =~ ^full-[0-9]+T[0-9]+Z$ ]]
    fetch "$base" base
    pg_combinebackup -o "$dest" "$work/base/image" "$work/current/image"
else
    cp -a "$work/current/image" "$dest"
fi
chmod 700 "$dest"
pg_verifybackup "$dest"
