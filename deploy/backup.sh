#!/bin/sh
# Copia la base con pg_dump (formato custom, comprimido) cada BACKUP_INTERVAL_HOURS horas
# y borra las copias con más de BACKUP_KEEP_DAYS días.
set -eu
interval=$(( ${BACKUP_INTERVAL_HOURS:-24} * 3600 ))
keep=${BACKUP_KEEP_DAYS:-14}

while true; do
  file="/backups/${PGDATABASE}-$(date -u +%Y%m%d-%H%M%S).dump"
  if pg_dump -Fc -f "$file.tmp"; then
    mv "$file.tmp" "$file"
    echo "$(date -u +%FT%TZ) copia creada: $file ($(du -h "$file" | cut -f1))"
  else
    rm -f "$file.tmp"
    echo "$(date -u +%FT%TZ) ERROR: falló pg_dump" >&2
  fi
  find /backups -name "${PGDATABASE}-*.dump" -mtime +"$keep" -delete
  sleep "$interval"
done
