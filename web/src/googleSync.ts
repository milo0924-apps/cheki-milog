import { ChekiAppData } from './types';
import { buildZipBackupBlob, importBackupFile } from './backup';

declare global {
  interface Window {
    google?: {
      accounts?: {
        oauth2?: {
          initTokenClient: (config: {
            client_id: string;
            scope: string;
            callback: (resp: { access_token?: string; expires_in?: number; error?: string }) => void;
            error_callback?: (err: any) => void;
          }) => {
            requestAccessToken: (opts?: { prompt?: string; hint?: string }) => void;
          };
          revoke: (token: string, done?: () => void) => void;
        };
      };
    };
  }
}

export interface GoogleUserProfile {
  email: string;
  name: string;
  picture?: string;
}

export interface CloudSyncMeta {
  version: number;
  updatedAt: number;
  recordCount: number;
  memberCount: number;
  device: string;
}

export interface SyncSessionState {
  user: GoogleUserProfile | null;
  autoSyncEnabled: boolean;
  lastSyncedAt: number;
  localUpdatedAt: number;
  customClientId: string;
}

const META_FILENAME = 'cheki_milog_sync_meta.json';
const BACKUP_FILENAME = 'cheki_milog_cloud_sync.zip';
const SCOPES =
  'https://www.googleapis.com/auth/drive.appdata https://www.googleapis.com/auth/userinfo.email https://www.googleapis.com/auth/userinfo.profile';

const LS_KEY = 'cheki_milog_google_sync_state';

let cachedAccessToken: string | null = null;
let tokenExpiresAt = 0;

export function getEffectiveGoogleClientId(customClientId?: string): string {
  const fromEnv = (import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined)?.trim() ?? '';
  return (customClientId?.trim() || fromEnv).trim();
}

export function loadSyncSessionState(): SyncSessionState {
  try {
    const raw = localStorage.getItem(LS_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      return {
        user: parsed.user ?? null,
        autoSyncEnabled: parsed.autoSyncEnabled ?? true,
        lastSyncedAt: Number(parsed.lastSyncedAt ?? 0),
        localUpdatedAt: Number(parsed.localUpdatedAt ?? 0),
        customClientId: String(parsed.customClientId ?? ''),
      };
    }
  } catch {
    // ignore
  }
  return {
    user: null,
    autoSyncEnabled: true,
    lastSyncedAt: 0,
    localUpdatedAt: 0,
    customClientId: '',
  };
}

export function saveSyncSessionState(state: SyncSessionState): void {
  try {
    localStorage.setItem(LS_KEY, JSON.stringify(state));
  } catch {
    // ignore
  }
}

export function requestGoogleToken(
  clientId: string,
  silent: boolean,
  loginHint?: string
): Promise<string> {
  if (cachedAccessToken && Date.now() < tokenExpiresAt - 60_000) {
    return Promise.resolve(cachedAccessToken);
  }
  return new Promise((resolve, reject) => {
    const oauth2 = window.google?.accounts?.oauth2;
    if (!oauth2) {
      reject(new Error('Google 登入元件尚未載入，請重新整理頁面再試'));
      return;
    }
    if (!clientId) {
      reject(new Error('尚未設定 Google OAuth Client ID（請於設定頁或 Vercel 環境變數填入）'));
      return;
    }
    const client = oauth2.initTokenClient({
      client_id: clientId,
      scope: SCOPES,
      callback: (resp) => {
        if (resp.error || !resp.access_token) {
          reject(new Error(resp.error ?? 'Google 授權已取消'));
          return;
        }
        cachedAccessToken = resp.access_token;
        tokenExpiresAt = Date.now() + (resp.expires_in ?? 3500) * 1000;
        resolve(resp.access_token);
      },
      error_callback: (err) => {
        reject(new Error(err?.message ?? 'Google 登入視窗已關閉'));
      },
    });
    client.requestAccessToken({
      prompt: silent ? '' : 'consent',
      hint: loginHint,
    });
  });
}

export function signOutGoogle(): void {
  if (cachedAccessToken && window.google?.accounts?.oauth2) {
    try {
      window.google.accounts.oauth2.revoke(cachedAccessToken);
    } catch {
      // ignore
    }
  }
  cachedAccessToken = null;
  tokenExpiresAt = 0;
}

export async function fetchGoogleUserProfile(token: string): Promise<GoogleUserProfile> {
  const res = await fetch('https://www.googleapis.com/oauth2/v3/userinfo', {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!res.ok) throw new Error('無法取得 Google 帳號資訊');
  const json = await res.json();
  return {
    email: String(json.email ?? ''),
    name: String(json.name ?? json.email ?? 'Google 使用者'),
    picture: json.picture ? String(json.picture) : undefined,
  };
}

async function findAppDataFileId(token: string, filename: string): Promise<string | null> {
  const q = encodeURIComponent(`name='${filename}' and 'appDataFolder' in parents and trashed=false`);
  const res = await fetch(
    `https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&q=${q}&fields=files(id,name,modifiedTime)&pageSize=1`,
    { headers: { Authorization: `Bearer ${token}` } }
  );
  if (!res.ok) throw new Error(`Google Drive 查詢失敗 (${res.status})`);
  const json = await res.json();
  return json.files?.[0]?.id ?? null;
}

async function uploadAppDataFile(
  token: string,
  filename: string,
  mimeType: string,
  body: Blob | string
): Promise<string> {
  const existingId = await findAppDataFileId(token, filename);
  if (existingId) {
    const res = await fetch(
      `https://www.googleapis.com/upload/drive/v3/files/${existingId}?uploadType=media`,
      {
        method: 'PATCH',
        headers: {
          Authorization: `Bearer ${token}`,
          'Content-Type': mimeType,
        },
        body,
      }
    );
    if (!res.ok) throw new Error(`Google Drive 更新失敗 (${res.status})`);
    return existingId;
  }

  const metadata = {
    name: filename,
    parents: ['appDataFolder'],
  };
  const form = new FormData();
  form.append('metadata', new Blob([JSON.stringify(metadata)], { type: 'application/json' }));
  form.append('file', typeof body === 'string' ? new Blob([body], { type: mimeType }) : body);

  const res = await fetch(
    'https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id',
    {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}` },
      body: form,
    }
  );
  if (!res.ok) throw new Error(`Google Drive 上傳失敗 (${res.status})`);
  const json = await res.json();
  return String(json.id);
}

export async function fetchCloudMeta(token: string): Promise<CloudSyncMeta | null> {
  const fileId = await findAppDataFileId(token, META_FILENAME);
  if (!fileId) return null;
  const res = await fetch(`https://www.googleapis.com/drive/v3/files/${fileId}?alt=media`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!res.ok) return null;
  return (await res.json()) as CloudSyncMeta;
}

export async function uploadCloudSnapshot(
  token: string,
  data: ChekiAppData,
  updatedAt: number = Date.now()
): Promise<CloudSyncMeta> {
  const zipBlob = await buildZipBackupBlob(data);
  await uploadAppDataFile(token, BACKUP_FILENAME, 'application/zip', zipBlob);
  const meta: CloudSyncMeta = {
    version: 2,
    updatedAt,
    recordCount: data.records.length,
    memberCount: data.members.length,
    device: 'Web',
  };
  await uploadAppDataFile(token, META_FILENAME, 'application/json', JSON.stringify(meta));
  return meta;
}

export async function downloadCloudSnapshot(
  token: string,
  currentData: ChekiAppData,
  replaceExisting: boolean
): Promise<{ data: ChekiAppData; meta: CloudSyncMeta | null }> {
  const fileId = await findAppDataFileId(token, BACKUP_FILENAME);
  if (!fileId) {
    throw new Error('Google 雲端尚未建立任何同步備份');
  }
  const res = await fetch(`https://www.googleapis.com/drive/v3/files/${fileId}?alt=media`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!res.ok) throw new Error(`雲端備份下載失敗 (${res.status})`);
  const blob = await res.blob();
  const file = new File([blob], BACKUP_FILENAME, { type: 'application/zip' });
  const { data } = await importBackupFile(file, currentData, replaceExisting);
  const meta = await fetchCloudMeta(token);
  return { data, meta };
}
