/**
 * Nébula Notifications Worker (Cloudflare Workers Free + Firebase Spark)
 *
 * Reemplaza Firebase Cloud Functions v2 (plan Blaze) sin coste alguno:
 * - Verifica Firebase ID Tokens con Web Crypto (RS256 + JWKs oficiales de Google).
 * - Comprueba permisos administrativos mediante custom claim `admin: true` o
 *   allowlist en Cloudflare Secrets (`ADMIN_UIDS` / `ADMIN_EMAILS` con email verificado).
 * - Valida en Firestore (con Service Account) que la obra y el capítulo existan realmente.
 * - Deduplica atómicamente cada notificación en `notificationLogs/{workId}_{chapterId}`.
 * - Consulta seguidores (`users` where `following array-contains workId`) respetando
 *   `notificationsEnabled !== false`.
 * - Envía push notifications vía FCM HTTP v1 API en lotes paginados (`BATCH_SIZE <= 30`)
 *   para mantenerse siempre bajo el límite gratuito de 50 subrequests de Cloudflare Workers.
 * - Limpia tokens FCM inválidos o caducados en un único commit de Firestore por lote.
 */

export interface Env {
  FIREBASE_PROJECT_ID: string;
  ALLOWED_ORIGINS: string;
  BATCH_SIZE?: string;
  FIREBASE_SERVICE_ACCOUNT_JSON: string;
  ADMIN_UIDS?: string;
  ADMIN_EMAILS?: string;
}

interface ServiceAccount {
  project_id?: string;
  client_email: string;
  private_key: string;
  token_uri?: string;
}

interface VerifiedFirebaseToken {
  uid: string;
  email: string;
  emailVerified: boolean;
  isAdminClaim: boolean;
}

interface GoogleJwk extends JsonWebKey {
  kid?: string;
  alg?: string;
  use?: string;
}

type FirestoreValue =
  | { stringValue: string }
  | { integerValue: string }
  | { doubleValue: number }
  | { booleanValue: boolean }
  | { nullValue: null }
  | { timestampValue: string }
  | { referenceValue: string }
  | { arrayValue: { values?: FirestoreValue[] } }
  | { mapValue: { fields?: Record<string, FirestoreValue> } };

interface FirestoreDocument {
  name: string;
  fields?: Record<string, FirestoreValue>;
  createTime?: string;
  updateTime?: string;
}

interface RunQueryRow {
  document?: FirestoreDocument;
  readTime?: string;
}

interface TokenTarget {
  token: string;
  uid: string;
}

interface NotifyRequestBody {
  workId?: unknown;
  chapterId?: unknown;
  batchToken?: unknown;
}

interface SendResult {
  ok: boolean;
  stale: boolean;
  errorCode?: string;
}

const GOOGLE_CERTS_URL =
  "https://www.googleapis.com/robot/v1/metadata/jwk/securetoken@system.gserviceaccount.com";
const GOOGLE_TOKEN_URL = "https://oauth2.googleapis.com/token";
const OAUTH_SCOPES =
  "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging";
const ANDROID_CHANNEL_ID = "nebula_new_chapters";
const ID_REGEX = /^[A-Za-z0-9_-]{1,128}$/;
const UUID_REGEX = /^[A-Za-z0-9_-]{16,128}$/;
const MAX_BODY_BYTES = 4096;
const QUERY_LIMIT = 100;
const MAX_EMPTY_SCAN_PAGES = 3;

let cachedCerts: { keys: GoogleJwk[]; expiresAt: number } | null = null;
let cachedOAuth: { cacheKey: string; token: string; expiresAt: number } | null = null;

function parseAllowedOrigins(raw: string | undefined): Set<string> {
  const out = new Set<string>();
  if (!raw) return out;
  for (const part of raw.split(",")) {
    const clean = part.trim().replace(/\/+$/, "");
    if (clean) out.add(clean);
  }
  return out;
}

function parseCsvSet(raw: string | undefined, lowerCase = false): Set<string> {
  const out = new Set<string>();
  if (!raw) return out;
  for (const part of raw.split(",")) {
    const clean = part.trim();
    if (!clean) continue;
    out.add(lowerCase ? clean.toLowerCase() : clean);
  }
  return out;
}

function parseBatchSize(raw: string | undefined): number {
  const parsed = Number.parseInt((raw ?? "").trim(), 10);
  if (!Number.isFinite(parsed) || parsed < 1) return 25;
  return Math.min(parsed, 30);
}

function buildCorsHeaders(origin: string | null, allowed: Set<string>): Headers {
  const headers = new Headers();
  headers.set("Vary", "Origin");
  if (origin && allowed.has(origin)) {
    headers.set("Access-Control-Allow-Origin", origin);
    headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
    headers.set("Access-Control-Allow-Headers", "Authorization, Content-Type");
    headers.set("Access-Control-Max-Age", "86400");
  }
  return headers;
}

function jsonResponse(
  status: number,
  body: Record<string, unknown>,
  corsHeaders: Headers
): Response {
  const headers = new Headers(corsHeaders);
  headers.set("Content-Type", "application/json; charset=utf-8");
  headers.set("Cache-Control", "no-store");
  headers.set("X-Content-Type-Options", "nosniff");
  return new Response(JSON.stringify(body), { status, headers });
}

function base64UrlDecodeToBytes(input: string): Uint8Array {
  const padded = input.replace(/-/g, "+").replace(/_/g, "/");
  const mod = padded.length % 4;
  const b64 = mod === 0 ? padded : padded + "=".repeat(4 - mod);
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function base64UrlEncodeBytes(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64UrlEncodeJson(obj: unknown): string {
  return base64UrlEncodeBytes(new TextEncoder().encode(JSON.stringify(obj)));
}

function decodeJwtPart(part: string): Record<string, unknown> {
  const text = new TextDecoder().decode(base64UrlDecodeToBytes(part));
  const parsed = JSON.parse(text);
  if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
    throw new Error("JWT part is not an object");
  }
  return parsed as Record<string, unknown>;
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const normalized = pem
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN [A-Z0-9 ]+-----/g, "")
    .replace(/-----END [A-Z0-9 ]+-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(normalized);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

function timingSafeEqual(a: string, b: string): boolean {
  const enc = new TextEncoder();
  const ab = enc.encode(a);
  const bb = enc.encode(b);
  if (ab.length !== bb.length) return false;
  let diff = 0;
  for (let i = 0; i < ab.length; i++) {
    diff |= ab[i] ^ bb[i];
  }
  return diff === 0;
}

async function fetchGoogleJwks(forceRefresh = false): Promise<GoogleJwk[]> {
  const now = Date.now();
  if (!forceRefresh && cachedCerts && cachedCerts.expiresAt > now) {
    return cachedCerts.keys;
  }

  const res = await fetch(GOOGLE_CERTS_URL);
  if (!res.ok) {
    throw new Error(`Failed to fetch Firebase public keys (${res.status})`);
  }

  const cc = res.headers.get("Cache-Control") || "";
  const maxAgeMatch = cc.match(/max-age=(\d+)/i);
  const ttlSeconds = maxAgeMatch ? Math.max(60, Number.parseInt(maxAgeMatch[1], 10)) : 3600;

  const data = (await res.json()) as { keys?: GoogleJwk[] };
  const keys = Array.isArray(data.keys) ? data.keys : [];
  cachedCerts = { keys, expiresAt: now + ttlSeconds * 1000 };
  return keys;
}

async function verifyFirebaseIdToken(
  authHeader: string | null,
  projectId: string
): Promise<VerifiedFirebaseToken> {
  if (!authHeader || !authHeader.startsWith("Bearer ")) {
    throw new AuthError(401, "Missing Bearer Firebase ID token.");
  }

  const token = authHeader.slice("Bearer ".length).trim();
  const parts = token.split(".");
  if (parts.length !== 3) {
    throw new AuthError(401, "Malformed Firebase ID token.");
  }

  let header: Record<string, unknown>;
  let payload: Record<string, unknown>;
  try {
    header = decodeJwtPart(parts[0]);
    payload = decodeJwtPart(parts[1]);
  } catch {
    throw new AuthError(401, "Invalid Firebase ID token encoding.");
  }

  if (header.alg !== "RS256" || typeof header.kid !== "string" || !header.kid) {
    throw new AuthError(401, "Unsupported Firebase ID token algorithm or key.");
  }

  const nowSec = Math.floor(Date.now() / 1000);
  const expectedIssuer = `https://securetoken.google.com/${projectId}`;

  if (payload.iss !== expectedIssuer) {
    throw new AuthError(401, "Invalid token issuer.");
  }
  if (payload.aud !== projectId) {
    throw new AuthError(401, "Invalid token audience.");
  }
  if (typeof payload.sub !== "string" || payload.sub.length === 0 || payload.sub.length > 128) {
    throw new AuthError(401, "Invalid token subject.");
  }
  if (typeof payload.exp !== "number" || payload.exp <= nowSec) {
    throw new AuthError(401, "Firebase ID token expired.");
  }
  if (typeof payload.iat !== "number" || payload.iat > nowSec + 60) {
    throw new AuthError(401, "Firebase ID token issued in the future.");
  }
  if (typeof payload.auth_time !== "number" || payload.auth_time > nowSec + 60) {
    throw new AuthError(401, "Invalid token auth_time.");
  }

  let jwks = await fetchGoogleJwks(false);
  let jwk = jwks.find((k) => k.kid === header.kid);
  if (!jwk) {
    jwks = await fetchGoogleJwks(true);
    jwk = jwks.find((k) => k.kid === header.kid);
  }
  if (!jwk) {
    throw new AuthError(401, "Signing key not found for Firebase ID token.");
  }

  const cryptoKey = await crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );

  const signingInput = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
  const signature = base64UrlDecodeToBytes(parts[2]);

  const valid = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    cryptoKey,
    signature,
    signingInput
  );

  if (!valid) {
    throw new AuthError(401, "Invalid Firebase ID token signature.");
  }

  return {
    uid: payload.sub,
    email: typeof payload.email === "string" ? payload.email.trim().toLowerCase() : "",
    emailVerified: payload.email_verified === true,
    isAdminClaim: payload.admin === true,
  };
}

function isAuthorizedAdmin(user: VerifiedFirebaseToken, env: Env): boolean {
  if (user.isAdminClaim) return true;

  const adminUids = parseCsvSet(env.ADMIN_UIDS, false);
  if (adminUids.has(user.uid)) return true;

  const adminEmails = parseCsvSet(env.ADMIN_EMAILS, true);
  if (user.emailVerified && user.email && adminEmails.has(user.email)) {
    return true;
  }

  return false;
}

class AuthError extends Error {
  status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

function loadServiceAccount(env: Env): ServiceAccount {
  const raw = env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim();
  if (!raw) {
    throw new Error("Missing FIREBASE_SERVICE_ACCOUNT_JSON secret.");
  }
  const parsed = JSON.parse(raw) as Partial<ServiceAccount>;
  if (!parsed.client_email || !parsed.private_key) {
    throw new Error("Invalid FIREBASE_SERVICE_ACCOUNT_JSON secret.");
  }
  if (parsed.project_id && parsed.project_id !== env.FIREBASE_PROJECT_ID) {
    throw new Error("Service account project_id does not match FIREBASE_PROJECT_ID.");
  }
  return parsed as ServiceAccount;
}

async function getServiceAccountAccessToken(env: Env): Promise<string> {
  const sa = loadServiceAccount(env);
  const nowSec = Math.floor(Date.now() / 1000);
  const cacheKey = `${sa.client_email}:${env.FIREBASE_PROJECT_ID}`;

  if (cachedOAuth && cachedOAuth.cacheKey === cacheKey && cachedOAuth.expiresAt > nowSec + 120) {
    return cachedOAuth.token;
  }

  const assertionHeader = base64UrlEncodeJson({ alg: "RS256", typ: "JWT" });
  const assertionPayload = base64UrlEncodeJson({
    iss: sa.client_email,
    scope: OAUTH_SCOPES,
    aud: GOOGLE_TOKEN_URL,
    iat: nowSec,
    exp: nowSec + 3600,
  });
  const unsigned = `${assertionHeader}.${assertionPayload}`;

  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(unsigned)
  );
  const jwt = `${unsigned}.${base64UrlEncodeBytes(new Uint8Array(sig))}`;

  const body = new URLSearchParams({
    grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
    assertion: jwt,
  });

  const res = await fetch(GOOGLE_TOKEN_URL, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: body.toString(),
  });

  if (!res.ok) {
    throw new Error(`OAuth2 token exchange failed (${res.status})`);
  }

  const data = (await res.json()) as { access_token?: string; expires_in?: number };
  if (!data.access_token) {
    throw new Error("OAuth2 response missing access_token.");
  }

  const expiresIn = typeof data.expires_in === "number" ? data.expires_in : 3600;
  cachedOAuth = {
    cacheKey,
    token: data.access_token,
    expiresAt: nowSec + expiresIn,
  };
  return data.access_token;
}

function getStringField(doc: FirestoreDocument | null, field: string): string {
  const val = doc?.fields?.[field];
  if (val && "stringValue" in val) return val.stringValue;
  return "";
}

function getNumberField(doc: FirestoreDocument | null, field: string): number {
  const val = doc?.fields?.[field];
  if (!val) return 0;
  if ("integerValue" in val) return Number.parseInt(val.integerValue, 10) || 0;
  if ("doubleValue" in val) return Number.isFinite(val.doubleValue) ? val.doubleValue : 0;
  return 0;
}

function getBooleanField(doc: FirestoreDocument | null, field: string, fallback: boolean): boolean {
  const val = doc?.fields?.[field];
  if (val && "booleanValue" in val) return val.booleanValue;
  return fallback;
}

function getStringArrayField(doc: FirestoreDocument | null, field: string): string[] {
  const val = doc?.fields?.[field];
  if (!val || !("arrayValue" in val) || !Array.isArray(val.arrayValue.values)) {
    return [];
  }
  const out: string[] = [];
  for (const item of val.arrayValue.values) {
    if (item && "stringValue" in item) {
      const clean = item.stringValue.trim();
      if (clean) out.push(clean);
    }
  }
  return out;
}

function extractDocId(fullDocName: string): string {
  const idx = fullDocName.lastIndexOf("/");
  return idx >= 0 ? fullDocName.slice(idx + 1) : fullDocName;
}

function firestoreBaseUrl(projectId: string): string {
  return `https://firestore.googleapis.com/v1/projects/${projectId}/databases/(default)/documents`;
}

async function firestoreGetDoc(
  baseUrl: string,
  accessToken: string,
  docPath: string
): Promise<FirestoreDocument | null> {
  const res = await fetch(`${baseUrl}/${docPath}`, {
    method: "GET",
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (res.status === 404) return null;
  if (!res.ok) {
    throw new Error(`Firestore GET ${docPath} failed (${res.status})`);
  }
  return (await res.json()) as FirestoreDocument;
}

async function acquireInitialLog(
  baseUrl: string,
  projectId: string,
  accessToken: string,
  logId: string,
  workId: string,
  chapterId: string,
  chapterNumber: number,
  requestedByUid: string,
  batchToken: string
): Promise<{ acquired: boolean; updateTime?: string }> {
  const docName = `projects/${projectId}/databases/(default)/documents/notificationLogs/${logId}`;
  const nowIso = new Date().toISOString();

  const res = await fetch(`${baseUrl}:commit`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      writes: [
        {
          update: {
            name: docName,
            fields: {
              workId: { stringValue: workId },
              chapterId: { stringValue: chapterId },
              chapterNumber: { integerValue: String(Math.trunc(chapterNumber)) },
              status: { stringValue: "sending_batch" },
              batchToken: { stringValue: batchToken },
              requestedByUid: { stringValue: requestedByUid },
              sentCount: { integerValue: "0" },
              failureCount: { integerValue: "0" },
              staleTokensCleaned: { integerValue: "0" },
              lastUserDocPath: { stringValue: "" },
              skipTokenOffset: { integerValue: "0" },
              startedAt: { timestampValue: nowIso },
              updatedAt: { timestampValue: nowIso },
            },
          },
          currentDocument: { exists: false },
        },
      ],
    }),
  });

  if (res.status === 409) {
    return { acquired: false };
  }
  if (!res.ok) {
    const errText = await res.text();
    if (errText.includes("ALREADY_EXISTS")) {
      return { acquired: false };
    }
    throw new Error(`Failed to create notification log (${res.status})`);
  }

  const data = (await res.json()) as { writeResults?: Array<{ updateTime?: string }> };
  return { acquired: true, updateTime: data.writeResults?.[0]?.updateTime };
}

async function lockContinuationLog(
  baseUrl: string,
  projectId: string,
  accessToken: string,
  logId: string,
  expectedUpdateTime: string
): Promise<boolean> {
  const docName = `projects/${projectId}/databases/(default)/documents/notificationLogs/${logId}`;
  const res = await fetch(`${baseUrl}:commit`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      writes: [
        {
          update: {
            name: docName,
            fields: {
              status: { stringValue: "sending_batch" },
              updatedAt: { timestampValue: new Date().toISOString() },
            },
          },
          updateMask: { fieldPaths: ["status", "updatedAt"] },
          currentDocument: { updateTime: expectedUpdateTime },
        },
      ],
    }),
  });

  if (res.status === 409) return false;
  if (!res.ok) {
    const text = await res.text();
    if (text.includes("FAILED_PRECONDITION") || text.includes("ABORTED")) {
      return false;
    }
    throw new Error(`Failed to lock continuation log (${res.status})`);
  }
  return true;
}

async function updateNotificationLog(
  baseUrl: string,
  projectId: string,
  accessToken: string,
  logId: string,
  fields: Record<string, FirestoreValue>
): Promise<void> {
  const docName = `projects/${projectId}/databases/(default)/documents/notificationLogs/${logId}`;
  const fieldPaths = Object.keys(fields);
  const res = await fetch(`${baseUrl}:commit`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      writes: [
        {
          update: { name: docName, fields },
          updateMask: { fieldPaths },
        },
      ],
    }),
  });
  if (!res.ok) {
    throw new Error(`Failed to update notification log (${res.status})`);
  }
}

async function queryFollowersPage(
  baseUrl: string,
  accessToken: string,
  workId: string,
  cursorDocPath: string,
  inclusiveStart: boolean
): Promise<FirestoreDocument[]> {
  const structuredQuery: Record<string, unknown> = {
    select: {
      fields: [
        { fieldPath: "fcmTokens" },
        { fieldPath: "notificationsEnabled" },
      ],
    },
    from: [{ collectionId: "users" }],
    where: {
      fieldFilter: {
        field: { fieldPath: "following" },
        op: "ARRAY_CONTAINS",
        value: { stringValue: workId },
      },
    },
    orderBy: [{ field: { fieldPath: "__name__" }, direction: "ASCENDING" }],
    limit: QUERY_LIMIT,
  };

  if (cursorDocPath) {
    structuredQuery.startAt = {
      values: [{ referenceValue: cursorDocPath }],
      before: inclusiveStart,
    };
  }

  const res = await fetch(`${baseUrl}:runQuery`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ structuredQuery }),
  });

  if (!res.ok) {
    throw new Error(`Firestore runQuery failed (${res.status})`);
  }

  const rows = (await res.json()) as RunQueryRow[];
  const docs: FirestoreDocument[] = [];
  for (const row of rows) {
    if (row.document && row.document.name) {
      docs.push(row.document);
    }
  }
  return docs;
}

async function sendFcmNotification(
  projectId: string,
  accessToken: string,
  token: string,
  title: string,
  body: string,
  data: Record<string, string>,
  tag: string
): Promise<SendResult> {
  const endpoint = `https://fcm.googleapis.com/v1/projects/${projectId}/messages:send`;
  const res = await fetch(endpoint, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      message: {
        token,
        notification: {
          title,
          body,
        },
        data,
        android: {
          priority: "HIGH",
          notification: {
            channel_id: ANDROID_CHANNEL_ID,
            tag,
          },
        },
      },
    }),
  });

  if (res.ok) {
    return { ok: true, stale: false };
  }

  let errorCode = "";
  let errorMessage = "";
  try {
    const errJson = (await res.json()) as {
      error?: {
        status?: string;
        message?: string;
        details?: Array<{ "@type"?: string; errorCode?: string }>;
      };
    };
    errorCode = errJson.error?.status || "";
    errorMessage = errJson.error?.message || "";
    if (Array.isArray(errJson.error?.details)) {
      for (const detail of errJson.error.details) {
        if (
          detail["@type"] === "type.googleapis.com/google.firebase.fcm.v1.FcmError" &&
          detail.errorCode
        ) {
          errorCode = detail.errorCode;
          break;
        }
      }
    }
  } catch {
    errorCode = `HTTP_${res.status}`;
  }

  const lowerMsg = errorMessage.toLowerCase();
  const isStale =
    errorCode === "UNREGISTERED" ||
    errorCode === "SENDER_ID_MISMATCH" ||
    (errorCode === "INVALID_ARGUMENT" && lowerMsg.includes("registration token"));

  return { ok: false, stale: isStale, errorCode: errorCode || `HTTP_${res.status}` };
}

async function cleanupStaleTokens(
  baseUrl: string,
  projectId: string,
  accessToken: string,
  staleByUid: Map<string, Set<string>>
): Promise<number> {
  if (staleByUid.size === 0) return 0;

  const writes: Array<Record<string, unknown>> = [];
  let totalRemoved = 0;

  staleByUid.forEach((tokensSet, uid) => {
    const values = Array.from(tokensSet).map((t) => ({ stringValue: t }));
    if (values.length === 0) return;
    totalRemoved += values.length;
    writes.push({
      transform: {
        document: `projects/${projectId}/databases/(default)/documents/users/${uid}`,
        fieldTransforms: [
          {
            fieldPath: "fcmTokens",
            removeAllFromArray: { values },
          },
        ],
      },
    });
  });

  if (writes.length === 0) return 0;

  const res = await fetch(`${baseUrl}:commit`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ writes }),
  });

  if (!res.ok) {
    // No abortar el envío completado si la limpieza falla momentáneamente.
    return 0;
  }
  return totalRemoved;
}

async function handleNotifyChapter(
  request: Request,
  env: Env,
  corsHeaders: Headers
): Promise<Response> {
  const projectId = env.FIREBASE_PROJECT_ID?.trim();
  if (!projectId) {
    return jsonResponse(500, { ok: false, error: "FIREBASE_PROJECT_ID not configured." }, corsHeaders);
  }

  let caller: VerifiedFirebaseToken;
  try {
    caller = await verifyFirebaseIdToken(request.headers.get("Authorization"), projectId);
  } catch (err) {
    if (err instanceof AuthError) {
      return jsonResponse(err.status, { ok: false, error: err.message }, corsHeaders);
    }
    return jsonResponse(401, { ok: false, error: "Unauthorized." }, corsHeaders);
  }

  if (!isAuthorizedAdmin(caller, env)) {
    return jsonResponse(
      403,
      { ok: false, error: "Admin permissions required." },
      corsHeaders
    );
  }

  const contentType = request.headers.get("Content-Type") || "";
  if (!contentType.toLowerCase().includes("application/json")) {
    return jsonResponse(
      415,
      { ok: false, error: "Content-Type must be application/json." },
      corsHeaders
    );
  }

  const rawBody = await request.text();
  if (rawBody.length === 0 || rawBody.length > MAX_BODY_BYTES) {
    return jsonResponse(400, { ok: false, error: "Invalid request body size." }, corsHeaders);
  }

  let body: NotifyRequestBody;
  try {
    const parsed = JSON.parse(rawBody);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      throw new Error("not object");
    }
    body = parsed as NotifyRequestBody;
  } catch {
    return jsonResponse(400, { ok: false, error: "Malformed JSON body." }, corsHeaders);
  }

  const workId = typeof body.workId === "string" ? body.workId.trim() : "";
  const chapterId = typeof body.chapterId === "string" ? body.chapterId.trim() : "";
  const providedBatchToken =
    typeof body.batchToken === "string" ? body.batchToken.trim() : "";

  if (!ID_REGEX.test(workId) || !ID_REGEX.test(chapterId)) {
    return jsonResponse(
      400,
      { ok: false, error: "Invalid workId or chapterId format." },
      corsHeaders
    );
  }

  if (providedBatchToken && !UUID_REGEX.test(providedBatchToken)) {
    return jsonResponse(400, { ok: false, error: "Invalid batchToken format." }, corsHeaders);
  }

  const batchSize = parseBatchSize(env.BATCH_SIZE);
  const accessToken = await getServiceAccountAccessToken(env);
  const baseUrl = firestoreBaseUrl(projectId);
  const logId = `${workId}_${chapterId}`;

  // Verificar que la obra y el capítulo existen realmente en Firestore antes de notificar.
  const [workDoc, chapterDoc] = await Promise.all([
    firestoreGetDoc(baseUrl, accessToken, `works/${workId}`),
    firestoreGetDoc(baseUrl, accessToken, `works/${workId}/chapters/${chapterId}`),
  ]);

  if (!workDoc) {
    return jsonResponse(404, { ok: false, error: "Work not found in Firestore." }, corsHeaders);
  }
  if (!chapterDoc) {
    return jsonResponse(
      404,
      { ok: false, error: "Chapter not found in Firestore. Confirm publication first." },
      corsHeaders
    );
  }

  const workTitle = getStringField(workDoc, "title").trim() || "Obra seguida";
  const chapterNumber = getNumberField(chapterDoc, "number");
  const chapterTitle = getStringField(chapterDoc, "title").trim();

  let activeBatchToken = "";
  let prevSent = 0;
  let prevFailed = 0;
  let prevStale = 0;
  let cursorDocPath = "";
  let skipTokenOffset = 0;

  if (!providedBatchToken) {
    activeBatchToken = crypto.randomUUID();
    const lock = await acquireInitialLog(
      baseUrl,
      projectId,
      accessToken,
      logId,
      workId,
      chapterId,
      chapterNumber,
      caller.uid,
      activeBatchToken
    );

    if (!lock.acquired) {
      const existing = await firestoreGetDoc(
        baseUrl,
        accessToken,
        `notificationLogs/${logId}`
      );
      return jsonResponse(
        200,
        {
          ok: true,
          status: "skipped_duplicate",
          done: true,
          existingStatus: getStringField(existing, "status") || "unknown",
          sentCount: getNumberField(existing, "sentCount"),
          failureCount: getNumberField(existing, "failureCount"),
          staleTokensCleaned: getNumberField(existing, "staleTokensCleaned"),
        },
        corsHeaders
      );
    }
  } else {
    const existing = await firestoreGetDoc(
      baseUrl,
      accessToken,
      `notificationLogs/${logId}`
    );
    if (!existing || !existing.updateTime) {
      return jsonResponse(404, { ok: false, error: "Notification job not found." }, corsHeaders);
    }

    const currentStatus = getStringField(existing, "status");
    if (currentStatus === "sent" || currentStatus === "skipped_no_tokens") {
      return jsonResponse(
        200,
        {
          ok: true,
          status: "skipped_duplicate",
          done: true,
          existingStatus: currentStatus,
          sentCount: getNumberField(existing, "sentCount"),
          failureCount: getNumberField(existing, "failureCount"),
          staleTokensCleaned: getNumberField(existing, "staleTokensCleaned"),
        },
        corsHeaders
      );
    }

    const storedToken = getStringField(existing, "batchToken");
    if (!storedToken || !timingSafeEqual(storedToken, providedBatchToken)) {
      return jsonResponse(409, { ok: false, error: "Invalid continuation batchToken." }, corsHeaders);
    }

    if (currentStatus !== "partial") {
      return jsonResponse(
        409,
        { ok: false, error: `Notification job is currently '${currentStatus}'.` },
        corsHeaders
      );
    }

    const locked = await lockContinuationLog(
      baseUrl,
      projectId,
      accessToken,
      logId,
      existing.updateTime
    );
    if (!locked) {
      return jsonResponse(
        409,
        { ok: false, error: "Concurrent batch in progress. Retry shortly." },
        corsHeaders
      );
    }

    activeBatchToken = storedToken;
    prevSent = getNumberField(existing, "sentCount");
    prevFailed = getNumberField(existing, "failureCount");
    prevStale = getNumberField(existing, "staleTokensCleaned");
    cursorDocPath = getStringField(existing, "lastUserDocPath");
    skipTokenOffset = getNumberField(existing, "skipTokenOffset");
  }

  try {
    const batchTargets: TokenTarget[] = [];
    const seenTokensInBatch = new Set<string>();
    let nextCursorDocPath = cursorDocPath;
    let nextSkipTokenOffset = skipTokenOffset;
    let hasMore = false;
    let pagesScanned = 0;

    while (batchTargets.length < batchSize && pagesScanned < MAX_EMPTY_SCAN_PAGES) {
      pagesScanned += 1;
      const inclusiveStart = nextSkipTokenOffset > 0;
      const docs = await queryFollowersPage(
        baseUrl,
        accessToken,
        workId,
        nextCursorDocPath,
        inclusiveStart
      );

      if (docs.length === 0) {
        hasMore = false;
        break;
      }

      let filledBatch = false;
      for (let i = 0; i < docs.length; i++) {
        const doc = docs[i];
        const uid = extractDocId(doc.name);
        const notificationsEnabled = getBooleanField(doc, "notificationsEnabled", true);
        const rawTokens = notificationsEnabled ? getStringArrayField(doc, "fcmTokens") : [];
        const uniqueUserTokens = Array.from(new Set(rawTokens));

        let startIdx = 0;
        if (i === 0 && nextSkipTokenOffset > 0) {
          startIdx = nextSkipTokenOffset;
          nextSkipTokenOffset = 0;
        }

        let consumedInDoc = startIdx;
        while (consumedInDoc < uniqueUserTokens.length && batchTargets.length < batchSize) {
          const tok = uniqueUserTokens[consumedInDoc];
          consumedInDoc += 1;
          if (!seenTokensInBatch.has(tok)) {
            seenTokensInBatch.add(tok);
            batchTargets.push({ token: tok, uid });
          }
        }

        if (batchTargets.length >= batchSize) {
          nextCursorDocPath = doc.name;
          if (consumedInDoc < uniqueUserTokens.length) {
            nextSkipTokenOffset = consumedInDoc;
            hasMore = true;
          } else {
            nextSkipTokenOffset = 0;
            hasMore = i < docs.length - 1 || docs.length === QUERY_LIMIT;
          }
          filledBatch = true;
          break;
        }

        nextCursorDocPath = doc.name;
        nextSkipTokenOffset = 0;
      }

      if (filledBatch) {
        break;
      }

      if (docs.length < QUERY_LIMIT) {
        hasMore = false;
        break;
      }
      hasMore = true;
    }

    let batchSent = 0;
    let batchFailed = 0;
    const staleByUid = new Map<string, Set<string>>();

    if (batchTargets.length > 0) {
      const notificationTitle = `Nuevo capítulo · ${workTitle}`;
      const chapterLabel = chapterNumber > 0 ? `Capítulo ${chapterNumber}` : "Nuevo capítulo";
      const notificationBody = chapterTitle
        ? `${chapterLabel}: ${chapterTitle}`
        : `${chapterLabel} ya está disponible para leer en Nébula.`;

      const dataPayload: Record<string, string> = {
        workId,
        chapterId,
        chapterNumber: String(chapterNumber),
        workTitle,
      };

      const sendResults = await Promise.all(
        batchTargets.map((target) =>
          sendFcmNotification(
            projectId,
            accessToken,
            target.token,
            notificationTitle,
            notificationBody,
            dataPayload,
            logId
          )
        )
      );

      for (let i = 0; i < sendResults.length; i++) {
        const result = sendResults[i];
        const target = batchTargets[i];
        if (result.ok) {
          batchSent += 1;
        } else {
          batchFailed += 1;
          if (result.stale) {
            let set = staleByUid.get(target.uid);
            if (!set) {
              set = new Set<string>();
              staleByUid.set(target.uid, set);
            }
            set.add(target.token);
          }
        }
      }
    }

    const batchStaleCleaned = await cleanupStaleTokens(
      baseUrl,
      projectId,
      accessToken,
      staleByUid
    );

    if (nextSkipTokenOffset > 0 && nextCursorDocPath && batchStaleCleaned > 0) {
      const removedFromCursorUser =
        staleByUid.get(extractDocId(nextCursorDocPath))?.size ?? 0;
      nextSkipTokenOffset = Math.max(0, nextSkipTokenOffset - removedFromCursorUser);
    }

    const totalSent = prevSent + batchSent;
    const totalFailed = prevFailed + batchFailed;
    const totalStale = prevStale + batchStaleCleaned;
    const finalStatus = hasMore
      ? "partial"
      : totalSent === 0 && totalFailed === 0
      ? "skipped_no_tokens"
      : "sent";

    const nowIso = new Date().toISOString();
    const updateFields: Record<string, FirestoreValue> = {
      status: { stringValue: finalStatus },
      sentCount: { integerValue: String(totalSent) },
      failureCount: { integerValue: String(totalFailed) },
      staleTokensCleaned: { integerValue: String(totalStale) },
      lastUserDocPath: { stringValue: nextCursorDocPath },
      skipTokenOffset: { integerValue: String(nextSkipTokenOffset) },
      updatedAt: { timestampValue: nowIso },
    };
    if (!hasMore) {
      updateFields.completedAt = { timestampValue: nowIso };
      updateFields.batchToken = { stringValue: "" };
    }

    await updateNotificationLog(baseUrl, projectId, accessToken, logId, updateFields);

    return jsonResponse(
      200,
      {
        ok: true,
        status: finalStatus,
        done: !hasMore,
        batchToken: hasMore ? activeBatchToken : undefined,
        batchSent,
        batchFailed,
        batchStaleCleaned,
        sentCount: totalSent,
        failureCount: totalFailed,
        staleTokensCleaned: totalStale,
      },
      corsHeaders
    );
  } catch (err) {
    const safeMsg = err instanceof Error ? err.message.slice(0, 300) : "Unknown error";
    await updateNotificationLog(baseUrl, projectId, accessToken, logId, {
      status: { stringValue: "error" },
      errorMessage: { stringValue: safeMsg },
      updatedAt: { timestampValue: new Date().toISOString() },
    }).catch(() => undefined);

    return jsonResponse(500, { ok: false, error: "Notification dispatch failed." }, corsHeaders);
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);
    const origin = request.headers.get("Origin");
    const allowedOrigins = parseAllowedOrigins(env.ALLOWED_ORIGINS);
    const corsHeaders = buildCorsHeaders(origin, allowedOrigins);

    if (origin && !allowedOrigins.has(origin)) {
      return new Response(JSON.stringify({ ok: false, error: "Origin not allowed." }), {
        status: 403,
        headers: {
          "Content-Type": "application/json; charset=utf-8",
          Vary: "Origin",
        },
      });
    }

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }

    if (request.method === "GET" && url.pathname === "/health") {
      return jsonResponse(
        200,
        { ok: true, service: "nebula-notifications-worker", mode: "spark-fcm-v1" },
        corsHeaders
      );
    }

    if (request.method === "POST" && url.pathname === "/notify-chapter") {
      return handleNotifyChapter(request, env, corsHeaders);
    }

    return jsonResponse(404, { ok: false, error: "Not found." }, corsHeaders);
  },
};
