# Entrar con Google

Con esto aparece el botón **«Continuar con Google»** en:

- **Iniciar sesión** (cualquier persona cuya cuenta use ese mismo correo de Google).
- **Registrar empresa** (el encargado crea la empresa con su cuenta de Google).
- **El link para sumarse** que el encargado comparte por WhatsApp (`/join/...`).

Es gratis y no pide tarjeta. Sin configurarlo, todo funciona igual con correo y contraseña.

## 1. Crear el ID de cliente

1. Entrá a https://console.cloud.google.com con tu cuenta de Google y creá un proyecto (p. ej. «Shift Manager»).
2. **APIs y servicios → Pantalla de consentimiento de OAuth** (o *Google Auth Platform → Branding*):
   - Tipo de usuario: **Externo**.
   - Nombre de la app: `Shift Manager`, correo de asistencia y correo del desarrollador: el tuyo.
   - No hace falta agregar permisos (*scopes*): usa solo nombre, correo y foto, que no requieren verificación.
   - En **Público** (*Audience*) tocá **Publicar app** para pasarla a «En producción». Si queda «En prueba», solo
     pueden entrar las cuentas que agregues como usuarios de prueba.
3. **Credenciales → Crear credenciales → ID de cliente de OAuth** (*Clients → Create client*):
   - Tipo: **Aplicación web**.
   - **Orígenes de JavaScript autorizados**: la dirección pública, p. ej. `https://desktop-6lcn0cq.tailf65aff.ts.net`,
     y para desarrollo `http://localhost:5173` y `http://localhost`.
   - URIs de redireccionamiento: no hacen falta (el botón usa una ventana emergente).
4. Copiá el **ID de cliente** (termina en `.apps.googleusercontent.com`). No hace falta el *secreto*.

## 2. Cargarlo y reiniciar

En `deploy/.env`:

```
GOOGLE_CLIENT_ID=1234567890-abc123.apps.googleusercontent.com
```

y volvé a levantar la app (`powershell -ExecutionPolicy Bypass -File deploy\iniciar-pc.ps1` en tu PC).
Para desarrollo local: definí la variable de entorno `GOOGLE_CLIENT_ID` antes de `./mvnw spring-boot:run`.

## Cómo funciona

- El botón de Google entrega un *ID token* firmado; el backend verifica firma (claves públicas de Google), emisor,
  audiencia (tu ID de cliente), vencimiento y que el correo esté verificado.
- La cuenta se vincula por el identificador de Google; la primera vez se busca por correo, así que un encargado o
  empleado que ya tenía contraseña puede entrar también con Google: escribe su contraseña una sola vez, para vincularlo.
- Quien llega por primera vez con Google elige una contraseña en el momento. Es la misma cuenta: después entra con Google
  o con correo y contraseña.
- Iniciar sesión con Google **no crea empresas ni membresías**: quien no pertenece a ninguna empresa recibe el aviso de
  pedirle el link a su encargado.

## Problemas comunes

- **«Error 400: origin_mismatch»**: falta la dirección exacta (con `https://`, sin barra final) en *Orígenes autorizados*.
  Los cambios pueden tardar unos minutos.
- **«Acceso bloqueado: la app está en prueba»**: publicá la app (paso 2) o agregá la cuenta como usuario de prueba.
- **No aparece el botón**: el backend no tiene `GOOGLE_CLIENT_ID` (revisá `/api/auth/config`).
