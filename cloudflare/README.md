# Nébula Notifications Worker (Cloudflare Workers Free + Firebase Spark)

Backend 100 % gratuito para enviar notificaciones push con **Firebase Cloud Messaging (FCM HTTP v1)** sin Firebase Cloud Functions ni plan Blaze.

## 1. Requisitos previos (todo gratuito)
- Proyecto Firebase `stream-hs` en **plan Spark** (Authentication + Firestore + FCM).
- Cuenta gratuita de **Cloudflare** (plan Free: 100.000 peticiones/día, 50 subrequests/invocación).
- Node.js 18+ en tu ordenador para desplegar con `wrangler`.

## 2. Crear la clave de Service Account en Firebase (gratis)
1. Abre **Firebase Console → `stream-hs` → Configuración del proyecto → Cuentas de servicio**.
2. Pulsa **Generar nueva clave privada** y descarga el archivo JSON.
3. **Nunca** subas ese archivo a Git, al APK ni al panel web administrador.
4. Verifica que **Firebase Cloud Messaging API (V1)** esté habilitada en **Configuración del proyecto → Cloud Messaging**.

## 3. Configurar `wrangler.toml`
Edita `ALLOWED_ORIGINS` en `wrangler.toml` con el dominio exacto (sin `/` final) desde donde sirves tu panel administrador.

## 4. Desplegar gratis y cargar los secretos
```bash
cd cloudflare/nebula-notifications-worker
npm install
npx wrangler login

# Secretos privados (se guardan cifrados en Cloudflare)
npx wrangler secret put FIREBASE_SERVICE_ACCOUNT_JSON   # pega el contenido completo del JSON en una sola línea o multilínea
npx wrangler secret put ADMIN_UIDS                      # UID(s) de administrador separados por comas
npx wrangler secret put ADMIN_EMAILS                    # opcional: correo(s) verificados separados por comas

# Verificación de tipos y despliegue
npm run typecheck
npm run deploy
```

Copia la URL resultante (`https://nebula-notifications.<tu-subdominio>.workers.dev`).

## 5. Prueba rápida
```bash
curl https://nebula-notifications.<tu-subdominio>.workers.dev/health
```
Debe responder `{"ok":true,"service":"nebula-notifications-worker","mode":"spark-fcm-v1"}`.

Para probar el flujo completo:
1. Confirma un usuario normal recibe `403` en `POST /notify-chapter`.
2. Confirma una petición sin token recibe `401`.
3. Publica un capítulo real desde el panel administrador; el cliente llama a `notifyNewChapter(...)` tras confirmar la escritura en Firestore.
4. Revisa `notificationLogs/{workId}_{chapterId}` en Firestore Console (`status: "sent"`, `sentCount`, `failureCount`, `staleTokensCleaned`).
5. Repite la llamada para el mismo `workId` y `chapterId`: debe devolver `status: "skipped_duplicate"` y **no** enviar una segunda notificación.
