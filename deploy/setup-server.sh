#!/usr/bin/env bash
# Prepara un servidor Ubuntu (p. ej. una VM Always Free de Oracle Cloud) y levanta Shift Manager.
#
# Uso, desde la carpeta del repositorio clonado:
#   sudo bash deploy/setup-server.sh <dominio> <correo> [token-duckdns]
#
# Es seguro volver a ejecutarlo: no pisa un deploy/.env existente ni duplica reglas.
set -euo pipefail

USAGE="Uso: sudo bash deploy/setup-server.sh <dominio> <correo> [token-duckdns]"
if [ $# -lt 2 ]; then
  echo "$USAGE" >&2
  exit 1
fi
DOMAIN="$1"
EMAIL="$2"
DUCKDNS_TOKEN="${3:-}"
DEPLOY_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_DIR="$(dirname "$DEPLOY_DIR")"
APP_USER="${SUDO_USER:-root}"

if [ "$(id -u)" -ne 0 ]; then
  echo "Ejecutar con sudo." >&2
  exit 1
fi
if [ -n "$DUCKDNS_TOKEN" ]; then
  case "$DOMAIN" in
    *.duckdns.org) SUB="${DOMAIN%.duckdns.org}" ;;
    *) echo "El token de DuckDNS solo sirve para dominios *.duckdns.org (recibido: $DOMAIN)." >&2; exit 1 ;;
  esac
fi

echo "==> 1/6 Paquetes (Docker, Compose, git)"
export DEBIAN_FRONTEND=noninteractive
apt-get update -q
apt-get install -y -q docker.io docker-compose-v2 git openssl curl cron
systemctl enable --now docker
if [ "$APP_USER" != "root" ]; then
  usermod -aG docker "$APP_USER"
fi

echo "==> 2/6 Memoria de intercambio (solo si hay menos de 2 GB de RAM)"
mem_kb=$(awk '/MemTotal/ {print $2}' /proc/meminfo)
if [ "$mem_kb" -lt 2000000 ] && ! swapon --show | grep -q '^/swapfile'; then
  fallocate -l 2G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
  echo "    swap de 2 GB activado"
else
  echo "    no hace falta"
fi

echo "==> 3/6 Firewall del sistema: abrir 80/tcp, 443/tcp y 443/udp"
# Las imágenes Ubuntu de Oracle Cloud traen iptables con un REJECT al final de INPUT:
# sin estas reglas Caddy no recibe tráfico aunque la VCN lo permita.
open_port() {
  iptables -C INPUT -p "$1" --dport "$2" -j ACCEPT 2>/dev/null \
    || iptables -I INPUT 1 -p "$1" --dport "$2" -j ACCEPT
}
open_port tcp 80
open_port tcp 443
open_port udp 443
if command -v netfilter-persistent >/dev/null 2>&1; then
  netfilter-persistent save >/dev/null
fi
if command -v ufw >/dev/null 2>&1 && ufw status | grep -q "Status: active"; then
  ufw allow 80/tcp && ufw allow 443/tcp && ufw allow 443/udp
fi

echo "==> 4/6 DuckDNS"
if [ -n "$DUCKDNS_TOKEN" ]; then
  umask 077
  printf '%s' "$DUCKDNS_TOKEN" > /etc/duckdns.token
  umask 022
  cat > /usr/local/bin/duckdns-update <<EOF
#!/bin/sh
# Mantiene $DOMAIN apuntando a la IP pública de este servidor.
curl -fsS "https://www.duckdns.org/update?domains=$SUB&token=\$(cat /etc/duckdns.token)&ip=" -o /var/log/duckdns.log
EOF
  chmod 755 /usr/local/bin/duckdns-update
  echo "*/5 * * * * root /usr/local/bin/duckdns-update" > /etc/cron.d/duckdns
  systemctl enable --now cron >/dev/null 2>&1 || true
  /usr/local/bin/duckdns-update
  if [ "$(cat /var/log/duckdns.log)" = "OK" ]; then
    echo "    $DOMAIN actualizado (se refresca cada 5 minutos)"
  else
    echo "    DuckDNS respondió '$(cat /var/log/duckdns.log)': revisar el subdominio y el token" >&2
    exit 1
  fi
else
  echo "    sin token: el registro DNS de $DOMAIN se administra a mano"
fi

echo "==> 5/6 Configuración (deploy/.env)"
ENV_FILE="$DEPLOY_DIR/.env"
if [ -f "$ENV_FILE" ]; then
  echo "    ya existe: se conserva (secretos sin cambios)"
else
  sed -e "s|^DOMAIN=.*|DOMAIN=$DOMAIN|" \
      -e "s|^ACME_EMAIL=.*|ACME_EMAIL=$EMAIL|" \
      -e "s|^POSTGRES_PASSWORD=.*|POSTGRES_PASSWORD=$(openssl rand -hex 24)|" \
      -e "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -hex 32)|" \
      "$DEPLOY_DIR/.env.example" > "$ENV_FILE"
  chmod 600 "$ENV_FILE"
  echo "    creado con contraseñas generadas"
fi
chown -R "$APP_USER": "$REPO_DIR"

echo "==> 6/6 Compilar y levantar (la primera vez tarda varios minutos)"
resolved=$(getent ahostsv4 "$DOMAIN" | awk 'NR==1 {print $1}' || true)
echo "    $DOMAIN resuelve a: ${resolved:-(todavía no resuelve)}"
cd "$DEPLOY_DIR"
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml ps

cat <<EOF

Listo. Abrí https://$DOMAIN y registrá la empresa.
Si el certificado no aparece, revisá: docker compose -f docker-compose.prod.yml logs web
(lo habitual: el dominio no apunta a esta IP o faltan las reglas 80/443 en la VCN de Oracle).
EOF
