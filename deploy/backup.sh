#!/bin/sh
# Copia la base con pg_dump (formato custom, comprimido) cada BACKUP_INTERVAL_HOURS horas y borra las copias con más de
# BACKUP_KEEP_DAYS días. Si una falla, reintenta cada BACKUP_RETRY_MINUTES. Con /extra montado en otro disco
# (BACKUP_EXTRA_DIR) guarda ahí una segunda copia. El resultado queda en backup_status (panel de soporte).
# «backup.sh una-vez» hace una sola copia y termina con error si no pudo (antes de actualizar).
set -eu
interval=$(( ${BACKUP_INTERVAL_HOURS:-24} * 3600 ))
retry=$(( ${BACKUP_RETRY_MINUTES:-5} * 60 ))
keep=${BACKUP_KEEP_DAYS:-14}

log() { echo "$(date -u +%FT%TZ) $*"; }

# La tabla puede no existir todavía (primera vez, o copia previa a una actualización): no es un error de la copia
status() { psql -qtA -c "$1" >/dev/null 2>&1 || true; }

fail() {
  log "ERROR: $*" >&2
  status "update backup_status set last_error_at = now()"
  return 1
}

# Solo borra viejas después de una copia buena: si fallan durante semanas, las anteriores se conservan
rotate() { find "$1" -maxdepth 1 -name "${PGDATABASE}-*.dump" -mtime +"$keep" -delete; }

copy() {
  i=0
  until pg_isready -q; do
    i=$((i + 1))
    [ "$i" -lt 30 ] || { fail "la base no responde"; return 1; }
    sleep 2
  done
  name="${PGDATABASE}-$(date -u +%Y%m%d-%H%M%S).dump"
  file="/backups/$name"
  if ! pg_dump -Fc -f "$file.tmp" || ! pg_restore -l "$file.tmp" >/dev/null; then
    rm -f "$file.tmp"
    fail "falló pg_dump"
    return 1
  fi
  mv "$file.tmp" "$file"
  log "copia creada: $file ($(du -h "$file" | cut -f1))"
  rotate /backups
  if [ -n "${BACKUP_EXTRA:-}" ]; then
    if cp "$file" "/extra/$name.tmp" && mv "/extra/$name.tmp" "/extra/$name"; then
      rotate /extra
      log "segunda copia guardada"
    else
      rm -f "/extra/$name.tmp"
      fail "no se pudo guardar la segunda copia"
      return 1
    fi
  fi
  status "update backup_status set last_ok_at = now(), last_ok_bytes = $(wc -c < "$file")"
}

if [ "${1:-}" = "una-vez" ]; then
  copy
  exit
fi

while true; do
  if copy; then sleep "$interval"; else sleep "$retry"; fi
done
