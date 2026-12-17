# Instalación gratuita: Oracle Cloud Always Free + DuckDNS

Guía paso a paso para tener Shift Manager en internet con HTTPS sin pagar: una VM *Always Free* de Oracle Cloud y un subdominio gratuito de DuckDNS (`algo.duckdns.org`). La operación diaria (actualizar, copias, restaurar) está en [README.md](README.md).

Lleva una hora aproximadamente, casi toda esperando.

## 1. Cuenta de Oracle Cloud

1. Crear la cuenta en <https://signup.cloud.oracle.com>. Piden una tarjeta solo para verificar la identidad: los recursos *Always Free* no se cobran.
2. Elegir la **región de inicio** con cuidado: no se puede cambiar y los recursos gratuitos viven ahí. Para Argentina conviene **Brazil East (São Paulo)** o **Chile Central (Santiago)**.
3. No pasar la cuenta a *Pay As You Go* si no se quiere arriesgar cargos.

## 2. Crear la VM

En la consola: **Compute → Instances → Create instance**.

| Campo | Valor |
|---|---|
| Image | **Canonical Ubuntu 24.04** |
| Shape | **Ampere → VM.Standard.A1.Flex**, 2 OCPU y 12 GB de RAM (el límite gratis es 4 OCPU / 24 GB en total) |
| Networking | Crear una VCN nueva con subred **pública** y *Assign a public IPv4 address* activado |
| SSH keys | *Generate a key pair* y **descargar la clave privada** (no se puede volver a bajar) |

Si aparece *Out of capacity* para Ampere: probar otro *availability domain*, reintentar más tarde, o usar **VM.Standard.E2.1.Micro** (AMD, 1 GB de RAM, también gratis). En la Micro el script activa 2 GB de swap y la primera compilación tarda bastante más.

Anotar la **IP pública** de la instancia.

## 3. Abrir los puertos 80 y 443 en Oracle

En la instancia: **Subnet → Security List (Default) → Add Ingress Rules**, dos reglas:

| Source CIDR | IP Protocol | Destination port |
|---|---|---|
| `0.0.0.0/0` | TCP | `80,443` |
| `0.0.0.0/0` | UDP | `443` |

(El firewall interno de Ubuntu lo abre el script del paso 5.)

## 4. Subdominio en DuckDNS

1. Entrar en <https://www.duckdns.org> con GitHub o Google.
2. Crear un subdominio, por ejemplo `miturnos` → `miturnos.duckdns.org`.
3. En *current ip* poner la IP pública de la VM y **update ip**.
4. Copiar el **token** que muestra arriba (el script lo usa para mantener la IP actualizada).

## 5. Instalar en la VM

Desde tu PC (PowerShell), con la clave descargada:

```powershell
ssh -i C:\ruta\a\ssh-key.key ubuntu@<IP-PUBLICA>
```

Ya en la VM:

```bash
git clone https://github.com/FrancoBavaresco/AppHorarios.git
cd AppHorarios
sudo bash deploy/setup-server.sh miturnos.duckdns.org tu-correo@ejemplo.com <TOKEN-DUCKDNS>
```

El script ([setup-server.sh](setup-server.sh)):

1. Instala Docker y Compose desde los paquetes de Ubuntu.
2. Activa swap si la VM tiene menos de 2 GB de RAM.
3. Abre 80/443 en el firewall del sistema (las imágenes de Oracle bloquean todo salvo SSH).
4. Programa la actualización de DuckDNS cada 5 minutos.
5. Crea `deploy/.env` con contraseñas generadas al azar (si ya existe, lo deja como está).
6. Compila las imágenes y levanta el stack.

La primera compilación tarda entre 5 y 15 minutos. Cuando termina, abrir `https://miturnos.duckdns.org` y registrar la empresa.

## 6. Después de instalar

- **Copias fuera del servidor:** las copias quedan en `~/AppHorarios/deploy/backups` de la VM. Bajarlas cada tanto a tu PC:
  ```powershell
  scp -i C:\ruta\a\ssh-key.key "ubuntu@<IP-PUBLICA>:AppHorarios/deploy/backups/*.dump" D:\Backups\ShiftManager\
  ```
- **Actualizar a una versión nueva:** `cd ~/AppHorarios && git pull && cd deploy && docker compose -f docker-compose.prod.yml up -d --build`.
- **Dominio propio más adelante:** apuntar su registro A a la IP de la VM, cambiar `DOMAIN` en `deploy/.env` y correr `docker compose -f docker-compose.prod.yml up -d`. Caddy saca el certificado nuevo solo.
- **Inactividad:** Oracle puede reclamar VMs *Always Free* casi sin uso de CPU durante 7 días; con la app en uso real no pasa.

## Problemas comunes

| Síntoma | Causa probable |
|---|---|
| El navegador no conecta | Faltan las reglas del paso 3, o el dominio no apunta a la IP (`nslookup miturnos.duckdns.org`) |
| *Certificado no válido* | Caddy no pudo validar con Let's Encrypt: `docker compose -f docker-compose.prod.yml logs web` |
| `permission denied` al usar `docker` | Cerrar la sesión SSH y volver a entrar (el usuario se agregó al grupo `docker`) |
| La compilación se corta en una VM Micro | Falta memoria: verificar el swap con `free -h` y volver a correr el script |
