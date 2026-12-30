import React, { useEffect, useRef, useState } from 'react';
import {
  Camera,
  LayoutGrid,
  CalendarDays,
  Users,
  BarChart3,
  Settings,
  Plus,
  CheckCircle2,
  X,
  Cloud,
  RefreshCw,
  BookOpen,
  Smartphone,
  Download,
  ArrowRight,
  Sparkles,
  CalendarRange,
  ExternalLink,
} from 'lucide-react';
import {
  ChekiAppData,
  ChekiRecordItem,
  DailyExpenseItem,
  GroupItem,
  ImportSummary,
  MemberItem,
  createInitialData,
  effectiveTotalCost,
  getOshiColor,
  nextId,
  todayEpochDay,
} from './types';
import { loadAllImageObjectUrls, loadAppData, saveAppData } from './db';
import { exportCsvBackup, exportZipBackup, importBackupFile } from './backup';
import {
  CloudSyncMeta,
  SyncSessionState,
  downloadCloudSnapshot,
  fetchCloudMeta,
  fetchGoogleUserProfile,
  getEffectiveGoogleClientId,
  loadSyncSessionState,
  requestGoogleToken,
  saveSyncSessionState,
  signOutGoogle,
  uploadCloudSnapshot,
} from './googleSync';
import { HomeView } from './views/HomeView';
import { CalendarView } from './views/CalendarView';
import { MembersView } from './views/MembersView';
import { StatsView } from './views/StatsView';
import { SettingsView } from './views/SettingsView';
import { GuideView, LatestApkInfo } from './views/GuideView';
import {
  ExpenseModal,
  MemberDetailModal,
  MemberModal,
  PhotoLightbox,
  RecordModal,
  SamePersonModal,
} from './components/Modals';

type MainTab = 'home' | 'calendar' | 'members' | 'stats' | 'settings' | 'guide';

const WELCOME_STORAGE_KEY = 'cheki_milog_welcome_v1';
const FALLBACK_RELEASES_URL = 'https://github.com/milo0924-apps/cheki-milog/releases/latest';

const BOTTOM_NAV_ITEMS: Array<{ id: MainTab; label: string; title: string; icon: React.ComponentType<{ className?: string }> }> = [
  { id: 'home', label: '紀錄', title: 'Chekmilog', icon: LayoutGrid },
  { id: 'calendar', label: '日曆', title: '推し活日曆', icon: CalendarDays },
  { id: 'members', label: '成員', title: '成員與團體', icon: Users },
  { id: 'stats', label: '統計', title: '統計、花費與分享', icon: BarChart3 },
  { id: 'settings', label: '設定', title: '設定與備份', icon: Settings },
];

const SIDEBAR_NAV_ITEMS: Array<{ id: MainTab; label: string; title: string; icon: React.ComponentType<{ className?: string }> }> = [
  ...BOTTOM_NAV_ITEMS,
  { id: 'guide', label: '說明', title: '安裝與使用說明', icon: BookOpen },
];

export default function App() {
  const [data, setData] = useState<ChekiAppData>(() => createInitialData());
  const [loaded, setLoaded] = useState(false);
  const [imageUrls, setImageUrls] = useState<Record<string, string>>({});
  const [tab, setTab] = useState<MainTab>('home');
  const [toast, setToast] = useState<string | null>(null);
  const [isImporting, setIsImporting] = useState(false);
  const [importSummary, setImportSummary] = useState<ImportSummary | null>(null);

  // Google Cloud Sync state
  const [syncState, setSyncState] = useState<SyncSessionState>(() => loadSyncSessionState());
  const [isSyncing, setIsSyncing] = useState(false);
  const [syncConflict, setSyncConflict] = useState<{ token: string; cloudMeta: CloudSyncMeta } | null>(null);
  const autoSyncTimerRef = useRef<number | null>(null);
  const dataRef = useRef<ChekiAppData>(data);
  const syncStateRef = useRef<SyncSessionState>(syncState);
  dataRef.current = data;
  syncStateRef.current = syncState;

  const updateSyncState = (updater: (prev: SyncSessionState) => SyncSessionState) => {
    setSyncState((prev) => {
      const next = updater(prev);
      saveSyncSessionState(next);
      return next;
    });
  };

  // Modals
  const [recordModal, setRecordModal] = useState<{
    open: boolean;
    editing?: ChekiRecordItem | null;
    initialDay?: number;
    initialMemberId?: number | null;
  }>({ open: false });
  const [expenseModal, setExpenseModal] = useState<{
    open: boolean;
    editing?: DailyExpenseItem | null;
    initialDay?: number;
    initialTitle?: string;
    initialAmount?: number;
  }>({ open: false });
  const [memberModal, setMemberModal] = useState<{ open: boolean; editing?: MemberItem | null }>({ open: false });
  const [detailMemberId, setDetailMemberId] = useState<number | null>(null);
  const [showSamePersonModal, setShowSamePersonModal] = useState(false);
  const [lightboxUrl, setLightboxUrl] = useState<string | null>(null);
  const [latestApk, setLatestApk] = useState<LatestApkInfo | null>(null);
  const [showWelcomeModal, setShowWelcomeModal] = useState<boolean>(() => {
    try {
      const isStandalone =
        window.matchMedia?.('(display-mode: standalone)').matches || (window.navigator as any).standalone === true;
      if (isStandalone) return false;
      return !localStorage.getItem(WELCOME_STORAGE_KEY);
    } catch {
      return false;
    }
  });

  const isIOS = /iPhone|iPad|iPod/i.test(navigator.userAgent);
  const isAndroid = /Android/i.test(navigator.userAgent);

  const dismissWelcomeModal = () => {
    try {
      localStorage.setItem(WELCOME_STORAGE_KEY, '1');
    } catch {
      // ignore storage errors
    }
    setShowWelcomeModal(false);
  };

  useEffect(() => {
    fetch('https://api.github.com/repos/milo0924-apps/cheki-milog/releases/latest', {
      headers: { Accept: 'application/vnd.github+json' },
    })
      .then((r) => (r.ok ? r.json() : null))
      .then((json) => {
        if (!json) return;
        const apk = (json.assets ?? []).find((a: any) => String(a.name ?? '').endsWith('.apk'));
        if (apk?.browser_download_url) {
          setLatestApk({ tag: json.tag_name, url: apk.browser_download_url });
        }
      })
      .catch(() => {});
  }, []);

  const handleDownloadAndroidApk = () => {
    const url = latestApk?.url ?? FALLBACK_RELEASES_URL;
    const a = document.createElement('a');
    a.href = url;
    if (latestApk?.url) {
      a.download = `Chekmilog_${latestApk.tag}.apk`;
    } else {
      a.target = '_blank';
      a.rel = 'noreferrer';
    }
    document.body.appendChild(a);
    a.click();
    a.remove();
    notify(
      latestApk
        ? `已開始下載 Android APK (${latestApk.tag})，下載完成後點擊檔案即可安裝！`
        : '已開啟最新 Android APK 下載頁面！'
    );
  };

  const quickImportRef = useRef<HTMLInputElement | null>(null);

  const notify = (msg: string) => {
    setToast(msg);
  };

  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 3200);
    return () => clearTimeout(t);
  }, [toast]);

  // Initial load from IndexedDB
  useEffect(() => {
    Promise.all([loadAppData(), loadAllImageObjectUrls()]).then(([d, urls]) => {
      setData(d);
      setImageUrls(urls);
      setLoaded(true);
    });
  }, []);

  // Persist on changes + schedule debounced Google Drive auto-sync
  const updateData = (updater: (prev: ChekiAppData) => ChekiAppData, markModified = true) => {
    setData((prev) => {
      const next = updater(prev);
      saveAppData(next).catch(() => {});
      if (markModified) {
        const now = Date.now();
        updateSyncState((s) => ({ ...s, localUpdatedAt: now }));
        scheduleAutoUpload();
      }
      return next;
    });
  };

  const scheduleAutoUpload = () => {
    const s = syncStateRef.current;
    if (!s.user || !s.autoSyncEnabled) return;
    if (autoSyncTimerRef.current != null) window.clearTimeout(autoSyncTimerRef.current);
    autoSyncTimerRef.current = window.setTimeout(async () => {
      const curSync = syncStateRef.current;
      const clientId = getEffectiveGoogleClientId(curSync.customClientId);
      if (!curSync.user || !curSync.autoSyncEnabled || !clientId) return;
      try {
        setIsSyncing(true);
        const token = await requestGoogleToken(clientId, true, curSync.user.email);
        const ts = Date.now();
        await uploadCloudSnapshot(token, dataRef.current, ts);
        updateSyncState((prev) => ({ ...prev, lastSyncedAt: ts, localUpdatedAt: ts }));
      } catch {
        // Silent fallback if browser blocked background token refresh
      } finally {
        setIsSyncing(false);
      }
    }, 3500);
  };

  const runSmartSync = async (token: string, interactive: boolean) => {
    setIsSyncing(true);
    try {
      const cloudMeta = await fetchCloudMeta(token);
      const curData = dataRef.current;
      const curSync = syncStateRef.current;
      const hasLocalData = curData.records.length > 0 || curData.members.length > 0;

      if (!cloudMeta) {
        if (hasLocalData) {
          const ts = Date.now();
          await uploadCloudSnapshot(token, curData, ts);
          updateSyncState((s) => ({ ...s, lastSyncedAt: ts, localUpdatedAt: ts }));
          notify('已將本機資料首次備份至 Google 雲端！');
        } else if (interactive) {
          notify('Google 雲端目前尚無資料');
        }
        return;
      }

      const localHasUnsyncedChanges = curSync.localUpdatedAt > curSync.lastSyncedAt;
      const cloudIsNewer = cloudMeta.updatedAt > curSync.lastSyncedAt;

      if (!hasLocalData) {
        // Empty local device -> automatically pull cloud!
        const { data: downloaded } = await downloadCloudSnapshot(token, curData, true);
        await saveAppData(downloaded);
        const urls = await loadAllImageObjectUrls();
        setData(downloaded);
        setImageUrls(urls);
        updateSyncState((s) => ({ ...s, lastSyncedAt: cloudMeta.updatedAt, localUpdatedAt: cloudMeta.updatedAt }));
        notify('已從 Google 雲端自動同步您的資料！');
      } else if (curSync.lastSyncedAt === 0 && hasLocalData) {
        // First time connecting on a device that already has local data AND cloud also has data -> ask user!
        setSyncConflict({ token, cloudMeta });
      } else if (cloudIsNewer && !localHasUnsyncedChanges) {
        const { data: downloaded } = await downloadCloudSnapshot(token, curData, true);
        await saveAppData(downloaded);
        const urls = await loadAllImageObjectUrls();
        setData(downloaded);
        setImageUrls(urls);
        updateSyncState((s) => ({ ...s, lastSyncedAt: cloudMeta.updatedAt, localUpdatedAt: cloudMeta.updatedAt }));
        notify('已從 Google 雲端自動同步最新資料！');
      } else if (localHasUnsyncedChanges && !cloudIsNewer) {
        const ts = Date.now();
        await uploadCloudSnapshot(token, curData, ts);
        updateSyncState((s) => ({ ...s, lastSyncedAt: ts, localUpdatedAt: ts }));
        if (interactive) notify('已將最新變更同步至 Google 雲端！');
      } else if (cloudIsNewer && localHasUnsyncedChanges) {
        setSyncConflict({ token, cloudMeta });
      } else if (interactive) {
        notify('資料已是最新狀態，無需同步');
      }
    } finally {
      setIsSyncing(false);
    }
  };

  const handleGoogleSignIn = async () => {
    const clientId = getEffectiveGoogleClientId(syncStateRef.current.customClientId);
    if (!clientId) {
      notify('尚未設定 Google OAuth Web Client ID，請先於設定頁或 Vercel 設定');
      setTab('settings');
      return;
    }
    setIsSyncing(true);
    try {
      const token = await requestGoogleToken(clientId, false, syncStateRef.current.user?.email);
      const profile = await fetchGoogleUserProfile(token);
      updateSyncState((s) => ({ ...s, user: profile }));
      await runSmartSync(token, true);
    } catch (err: any) {
      notify(`Google 登入失敗：${err?.message ?? '已取消'}`);
      setIsSyncing(false);
    }
  };

  const handleGoogleSignOut = () => {
    signOutGoogle();
    updateSyncState((s) => ({ ...s, user: null, lastSyncedAt: 0 }));
    notify('已登出 Google 帳號');
  };

  const handleSyncNow = async () => {
    const curSync = syncStateRef.current;
    const clientId = getEffectiveGoogleClientId(curSync.customClientId);
    if (!curSync.user) {
      await handleGoogleSignIn();
      return;
    }
    try {
      setIsSyncing(true);
      const token = await requestGoogleToken(clientId, false, curSync.user.email);
      await runSmartSync(token, true);
    } catch (err: any) {
      notify(`同步失敗：${err?.message ?? '無法取得授權'}`);
      setIsSyncing(false);
    }
  };

  const handleForceUploadCloud = async () => {
    const curSync = syncStateRef.current;
    const clientId = getEffectiveGoogleClientId(curSync.customClientId);
    try {
      setIsSyncing(true);
      const token = await requestGoogleToken(clientId, false, curSync.user?.email);
      const ts = Date.now();
      await uploadCloudSnapshot(token, dataRef.current, ts);
      updateSyncState((s) => ({ ...s, lastSyncedAt: ts, localUpdatedAt: ts }));
      notify('已強制上傳本機資料覆蓋 Google 雲端！');
    } catch (err: any) {
      notify(`上傳失敗：${err?.message ?? '授權錯誤'}`);
    } finally {
      setIsSyncing(false);
    }
  };

  const handleForceDownloadCloud = async () => {
    const curSync = syncStateRef.current;
    const clientId = getEffectiveGoogleClientId(curSync.customClientId);
    try {
      setIsSyncing(true);
      const token = await requestGoogleToken(clientId, false, curSync.user?.email);
      const { data: downloaded, meta } = await downloadCloudSnapshot(token, dataRef.current, true);
      await saveAppData(downloaded);
      const urls = await loadAllImageObjectUrls();
      setData(downloaded);
      setImageUrls(urls);
      const ts = meta?.updatedAt ?? Date.now();
      updateSyncState((s) => ({ ...s, lastSyncedAt: ts, localUpdatedAt: ts }));
      notify('已從 Google 雲端拉取並還原完整資料！');
    } catch (err: any) {
      notify(`下載失敗：${err?.message ?? '雲端尚無資料'}`);
    } finally {
      setIsSyncing(false);
    }
  };

  const resolveSyncConflict = async (mode: 'cloud' | 'local' | 'merge') => {
    if (!syncConflict) return;
    const { token, cloudMeta } = syncConflict;
    setSyncConflict(null);
    setIsSyncing(true);
    try {
      if (mode === 'cloud') {
        const { data: downloaded } = await downloadCloudSnapshot(token, dataRef.current, true);
        await saveAppData(downloaded);
        const urls = await loadAllImageObjectUrls();
        setData(downloaded);
        setImageUrls(urls);
        updateSyncState((s) => ({ ...s, lastSyncedAt: cloudMeta.updatedAt, localUpdatedAt: cloudMeta.updatedAt }));
        notify('已採用 Google 雲端資料覆蓋本機！');
      } else if (mode === 'local') {
        const ts = Date.now();
        await uploadCloudSnapshot(token, dataRef.current, ts);
        updateSyncState((s) => ({ ...s, lastSyncedAt: ts, localUpdatedAt: ts }));
        notify('已上傳本機資料覆蓋 Google 雲端！');
      } else {
        const { data: merged } = await downloadCloudSnapshot(token, dataRef.current, false);
        await saveAppData(merged);
        const urls = await loadAllImageObjectUrls();
        setData(merged);
        setImageUrls(urls);
        const ts = Date.now();
        await uploadCloudSnapshot(token, merged, ts);
        updateSyncState((s) => ({ ...s, lastSyncedAt: ts, localUpdatedAt: ts }));
        notify('已合併兩邊資料並同步至 Google 雲端！');
      }
    } catch (err: any) {
      notify(`同步失敗：${err?.message}`);
    } finally {
      setIsSyncing(false);
    }
  };

  // Apply Oshi Theme Color & Dark Mode
  useEffect(() => {
    const opt = getOshiColor(data.settings.themeColor);
    document.documentElement.style.setProperty('--accent', opt.hex);
    document.documentElement.style.setProperty('--accent-secondary', opt.secondaryHex);

    const applyDark = () => {
      const isDark =
        data.settings.themeMode === 2 ||
        (data.settings.themeMode === 0 && window.matchMedia('(prefers-color-scheme: dark)').matches);
      document.documentElement.classList.toggle('dark', isDark);
    };
    applyDark();
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    mq.addEventListener('change', applyDark);
    return () => mq.removeEventListener('change', applyDark);
  }, [data.settings.themeColor, data.settings.themeMode]);

  const handleImageAdded = (name: string, url: string) => {
    setImageUrls((prev) => ({ ...prev, [name]: url }));
  };

  // --- CRUD Handlers ---
  const handleSaveRecord = (payload: {
    existingId?: number;
    dateEpochDay: number;
    memberId: number;
    count: number;
    unitPrice: number;
    extraCost: number;
    categoryId: number | null;
    eventName: string;
    hallName: string;
    memo: string;
    photoNames: string[];
  }) => {
    updateData((prev) => {
      const now = Date.now();
      let events = [...prev.events];
      let eventId: number | null = null;
      if (payload.eventName.trim()) {
        const name = payload.eventName.trim();
        const found = events.find((e) => e.name.toLowerCase() === name.toLowerCase());
        if (found) {
          eventId = found.id;
          events = events.map((e) => (e.id === found.id ? { ...e, lastUsedAt: now } : e));
        } else {
          eventId = nextId(events);
          events.unshift({ id: eventId, name, imageName: null, lastUsedAt: now });
        }
      }

      let halls = [...prev.halls];
      let hallId: number | null = null;
      if (payload.hallName.trim()) {
        const name = payload.hallName.trim();
        const found = halls.find((h) => h.name.toLowerCase() === name.toLowerCase());
        if (found) {
          hallId = found.id;
          halls = halls.map((h) => (h.id === found.id ? { ...h, lastUsedAt: now } : h));
        } else {
          hallId = nextId(halls);
          halls.unshift({
            id: hallId,
            name,
            address: null,
            latitude: null,
            longitude: null,
            countryCode: null,
            lastUsedAt: now,
          });
        }
      }

      let records = [...prev.records];
      let savedId: number;
      if (payload.existingId != null) {
        savedId = payload.existingId;
        records = records.map((r) =>
          r.id === savedId
            ? {
                ...r,
                dateEpochDay: payload.dateEpochDay,
                memberId: payload.memberId,
                count: payload.count,
                unitPrice: payload.unitPrice,
                extraCost: payload.extraCost,
                categoryId: payload.categoryId,
                eventId,
                hallId,
                memo: payload.memo.trim(),
              }
            : r
        );
      } else {
        savedId = nextId(records);
        records.unshift({
          id: savedId,
          dateEpochDay: payload.dateEpochDay,
          memberId: payload.memberId,
          count: payload.count,
          unitPrice: payload.unitPrice,
          extraCost: payload.extraCost,
          categoryId: payload.categoryId,
          eventId,
          hallId,
          memo: payload.memo.trim(),
          createdAt: now,
        });
      }

      let photos = prev.photos.filter((p) => p.recordId !== savedId);
      let nextPhotoId = nextId(photos);
      payload.photoNames.forEach((img, idx) => {
        photos.push({ id: nextPhotoId++, recordId: savedId, imageName: img, sortOrder: idx });
      });

      return { ...prev, events, halls, records, photos };
    });
    notify(payload.existingId ? '已更新拍立得紀錄' : '已新增拍立得紀錄');
  };

  const handleDeleteRecord = (id: number) => {
    updateData((prev) => ({
      ...prev,
      records: prev.records.filter((r) => r.id !== id),
      photos: prev.photos.filter((p) => p.recordId !== id),
    }));
    notify('已刪除紀錄');
  };

  const handleSaveExpense = (payload: {
    existingId?: number;
    dateEpochDay: number;
    title: string;
    amount: number;
    receiptImageNames: string[];
    note: string;
  }) => {
    updateData((prev) => {
      let dailyExpenses = [...prev.dailyExpenses];
      if (payload.existingId != null) {
        dailyExpenses = dailyExpenses.map((e) =>
          e.id === payload.existingId
            ? {
                ...e,
                dateEpochDay: payload.dateEpochDay,
                title: payload.title,
                amount: payload.amount,
                receiptImageNames: payload.receiptImageNames,
                note: payload.note,
              }
            : e
        );
      } else {
        dailyExpenses.unshift({
          id: nextId(dailyExpenses),
          dateEpochDay: payload.dateEpochDay,
          title: payload.title,
          amount: payload.amount,
          receiptImageNames: payload.receiptImageNames,
          note: payload.note,
          createdAt: Date.now(),
        });
      }
      return { ...prev, dailyExpenses };
    });
    notify('已儲存門票／開支紀錄');
  };

  const handleDeleteExpense = (id: number) => {
    updateData((prev) => ({
      ...prev,
      dailyExpenses: prev.dailyExpenses.filter((e) => e.id !== id),
    }));
    notify('已刪除開支紀錄');
  };

  const handleSaveMember = (member: Omit<MemberItem, 'id'> & { id?: number }) => {
    updateData((prev) => {
      if (member.id != null) {
        return {
          ...prev,
          members: prev.members.map((m) => (m.id === member.id ? { ...(member as MemberItem) } : m)),
        };
      }
      return {
        ...prev,
        members: [...prev.members, { ...member, id: nextId(prev.members) }],
      };
    });
    notify(member.id ? `已更新成員「${member.name}」` : `已新增成員「${member.name}」`);
  };

  const handleDeleteMember = (id: number) => {
    updateData((prev) => ({
      ...prev,
      members: prev.members.filter((m) => m.id !== id),
      records: prev.records.filter((r) => r.memberId !== id),
    }));
    notify('已刪除成員及其紀錄');
  };

  const handleSetMembersHidden = (ids: number[], hidden: boolean) => {
    if (!ids.length) return;
    const idSet = new Set(ids);
    updateData((prev) => ({
      ...prev,
      members: prev.members.map((m) => (idSet.has(m.id) ? { ...m, isHidden: hidden } : m)),
    }));
    if (ids.length === 1) {
      const target = data.members.find((m) => m.id === ids[0]);
      notify(
        hidden
          ? `已典藏隱藏「${target?.name ?? '成員'}」（總張數與花費不變）`
          : `已恢復顯示「${target?.name ?? '成員'}」`
      );
    } else {
      notify(
        hidden
          ? `已典藏隱藏 ${ids.length} 位成員（總張數與花費不變）`
          : `已恢復顯示 ${ids.length} 位成員`
      );
    }
  };

  const handleImport = async (file: File, replaceExisting: boolean) => {
    setIsImporting(true);
    try {
      const { data: newData, summary } = await importBackupFile(file, data, replaceExisting);
      await saveAppData(newData);
      const freshUrls = await loadAllImageObjectUrls();
      setData(newData);
      setImageUrls(freshUrls);
      setImportSummary(summary);
    } catch (err: any) {
      notify(`匯入失敗：${err?.message ?? '檔案格式不正確'}`);
    } finally {
      setIsImporting(false);
    }
  };

  const detailMember = detailMemberId != null ? data.members.find((m) => m.id === detailMemberId) ?? null : null;
  const activeNav = SIDEBAR_NAV_ITEMS.find((n) => n.id === tab)!;

  if (!loaded) {
    return (
      <div className="min-h-screen flex items-center justify-center text-sm font-semibold text-slate-500">
        載入 Chekmilog 中...
      </div>
    );
  }

  return (
    <div className="min-h-screen flex flex-col lg:flex-row">
      {/* Desktop Left Sidebar */}
      <aside className="hidden lg:flex lg:flex-col lg:w-64 lg:fixed lg:inset-y-0 bg-white dark:bg-[#141620] border-r border-slate-200/80 dark:border-slate-800/80 p-4 justify-between">
        <div className="space-y-6">
          <div className="flex items-center gap-2.5 px-2 pt-1">
            <div className="w-10 h-10 rounded-2xl accent-gradient text-white flex items-center justify-center shadow-sm">
              <Camera className="w-5 h-5" />
            </div>
            <div>
              <div className="font-black text-lg leading-tight">Chekmilog</div>
              <div className="text-[11px] text-slate-500">推し活拍立得手帳 · by milo</div>
            </div>
          </div>

          <button
            onClick={() => setRecordModal({ open: true, initialDay: todayEpochDay() })}
            className="w-full py-3 rounded-2xl accent-bg text-white font-bold text-sm inline-flex items-center justify-center gap-2 shadow-sm hover:opacity-95"
          >
            <Plus className="w-4 h-4" /> 新增拍立得紀錄
          </button>

          <nav className="space-y-1">
            {SIDEBAR_NAV_ITEMS.map((item) => {
              const Icon = item.icon;
              const active = tab === item.id;
              return (
                <button
                  key={item.id}
                  onClick={() => setTab(item.id)}
                  className={`w-full flex items-center gap-3 px-3.5 py-2.5 rounded-2xl text-sm font-bold transition ${
                    active
                      ? 'bg-pink-500/12 accent-text'
                      : 'text-slate-600 dark:text-slate-400 hover:bg-slate-100 dark:hover:bg-slate-800/60'
                  }`}
                >
                  <Icon className="w-5 h-5" />
                  {item.label}
                </button>
              );
            })}
          </nav>
          <div className="pt-2 border-t border-slate-200/70 dark:border-slate-800/70">
            <a
              href="https://hkidolevent.vercel.app/"
              target="_blank"
              rel="noreferrer"
              className="w-full flex items-center gap-2.5 px-3.5 py-2.5 rounded-2xl text-xs font-bold text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800/60 transition"
            >
              <CalendarRange className="w-4 h-4 accent-text shrink-0" />
              <span className="flex-1 truncate">HK地下偶像時間表</span>
              <ExternalLink className="w-3.5 h-3.5 text-slate-400 shrink-0" />
            </a>
          </div>
        </div>

        <div className="px-3 py-2.5 rounded-2xl bg-slate-100/70 dark:bg-slate-800/50 text-xs text-slate-500">
          <div className="font-bold text-slate-700 dark:text-slate-200">作者：milo</div>
          <a
            href="https://www.instagram.com/milo.160/"
            target="_blank"
            rel="noreferrer"
            className="accent-text font-semibold hover:underline"
          >
            IG : milo.160
          </a>
        </div>
      </aside>

      {/* Main Content Area */}
      <div className="flex-1 lg:pl-64 flex flex-col min-h-screen">
        {/* Top Header */}
        <header className="sticky top-0 z-30 backdrop-blur-md bg-slate-50/85 dark:bg-[#0f1117]/85 border-b border-slate-200/60 dark:border-slate-800/60 px-4 sm:px-6 py-3.5 flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <Camera className="w-5 h-5 accent-text lg:hidden" />
            <h1 className="text-lg sm:text-xl font-black tracking-tight">{activeNav.title}</h1>
          </div>
          <div className="flex items-center gap-2">
            <button
              onClick={() => setTab('guide')}
              className={`lg:hidden inline-flex items-center gap-1 px-2.5 py-1.5 rounded-xl border text-xs font-bold transition ${
                tab === 'guide'
                  ? 'accent-bg text-white border-transparent'
                  : 'bg-white dark:bg-[#181a24] border-slate-200 dark:border-slate-800 hover:opacity-85'
              }`}
              title="安裝與使用說明"
            >
              <BookOpen className="w-3.5 h-3.5" />
              <span>說明</span>
            </button>
            <button
              onClick={() => (syncState.user ? handleSyncNow() : setTab('settings'))}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800 text-xs font-bold hover:opacity-85"
              title={syncState.user ? `已登入 ${syncState.user.email}，點擊立即同步` : '登入 Google 自動同步'}
            >
              {isSyncing ? (
                <RefreshCw className="w-3.5 h-3.5 accent-text animate-spin" />
              ) : (
                <Cloud className={`w-3.5 h-3.5 ${syncState.user ? 'text-emerald-500' : 'text-slate-400'}`} />
              )}
              <span className="hidden sm:inline">
                {isSyncing ? '同步中...' : syncState.user ? 'Google 已同步' : 'Google 同步'}
              </span>
            </button>
            <button
              onClick={() => setRecordModal({ open: true, initialDay: todayEpochDay() })}
              className="lg:hidden inline-flex items-center gap-1 px-3.5 py-2 rounded-xl accent-bg text-white text-xs font-bold shadow-xs"
            >
              <Plus className="w-4 h-4" /> 新增紀錄
            </button>
          </div>
        </header>

        <main className="flex-1 w-full max-w-6xl mx-auto px-4 sm:px-6 pt-4">
          {tab === 'home' && (
            <HomeView
              data={data}
              imageUrls={imageUrls}
              onAddRecord={() => setRecordModal({ open: true, initialDay: todayEpochDay() })}
              onEditRecord={(rec) => setRecordModal({ open: true, editing: rec })}
              onAddExpense={() => setExpenseModal({ open: true, initialDay: todayEpochDay(), initialTitle: '門票' })}
              onEditExpense={(exp) => setExpenseModal({ open: true, editing: exp })}
              onPhotoClick={(url) => setLightboxUrl(url)}
              onQuickImport={() => quickImportRef.current?.click()}
            />
          )}

          {tab === 'calendar' && (
            <CalendarView
              data={data}
              imageUrls={imageUrls}
              onAddRecordForDay={(day) => setRecordModal({ open: true, initialDay: day })}
              onEditRecord={(rec) => setRecordModal({ open: true, editing: rec })}
              onAddExpenseForDay={(day, title, amount) =>
                setExpenseModal({ open: true, initialDay: day, initialTitle: title, initialAmount: amount })
              }
              onEditExpense={(exp) => setExpenseModal({ open: true, editing: exp })}
              onPhotoClick={(url) => setLightboxUrl(url)}
            />
          )}

          {tab === 'members' && (
            <MembersView
              data={data}
              imageUrls={imageUrls}
              onUpdateSettings={(patch) => updateData((p) => ({ ...p, settings: { ...p.settings, ...patch } }))}
              onToggleFavorite={(id) =>
                updateData((p) => ({
                  ...p,
                  members: p.members.map((m) => (m.id === id ? { ...m, isFavorite: !m.isFavorite } : m)),
                }))
              }
              onSaveManualOrder={(orderedIds) => {
                const orderMap = new Map(orderedIds.map((id, idx) => [id, idx]));
                updateData((p) => ({
                  ...p,
                  members: p.members.map((m) => ({ ...m, sortOrder: orderMap.get(m.id) ?? m.sortOrder })),
                }));
                notify('已儲存手動排列順序');
              }}
              onOpenMemberDetail={(m) => setDetailMemberId(m.id)}
              onOpenNewMember={() => setMemberModal({ open: true, editing: null })}
              onSaveGroup={(name, existing?: GroupItem) => {
                updateData((p) =>
                  existing
                    ? { ...p, groups: p.groups.map((g) => (g.id === existing.id ? { ...g, name } : g)) }
                    : { ...p, groups: [...p.groups, { id: nextId(p.groups), name, sortOrder: p.groups.length }] }
                );
                notify(`已儲存團體「${name}」`);
              }}
              onDeleteGroup={(id) => {
                updateData((p) => ({
                  ...p,
                  groups: p.groups.filter((g) => g.id !== id),
                  members: p.members.map((m) => (m.groupId === id ? { ...m, groupId: null } : m)),
                }));
                notify('已刪除團體');
              }}
              onOpenLinkSamePerson={() => setShowSamePersonModal(true)}
              onUnlinkSamePerson={(mid) => {
                updateData((p) => {
                  const target = p.members.find((m) => m.id === mid);
                  if (!target?.samePersonId) return p;
                  const sid = target.samePersonId;
                  const remaining = p.members.filter((m) => m.samePersonId === sid && m.id !== mid);
                  return {
                    ...p,
                    members: p.members.map((m) => {
                      if (m.id === mid) return { ...m, samePersonId: null, samePersonOrder: 0 };
                      if (remaining.length === 1 && m.id === remaining[0].id) {
                        return { ...m, samePersonId: null, samePersonOrder: 0 };
                      }
                      return m;
                    }),
                  };
                });
                notify('已解除同一人合併');
              }}
            />
          )}

          {tab === 'stats' && (
            <StatsView
              data={data}
              imageUrls={imageUrls}
              onUpdateSettings={(patch) => updateData((p) => ({ ...p, settings: { ...p.settings, ...patch } }))}
              onSetMonthBudget={(yearMonth, amount) => {
                updateData((p) => {
                  const others = p.budgets.filter((b) => b.yearMonth !== yearMonth);
                  return { ...p, budgets: [...others, { yearMonth, budgetAmount: amount }] };
                });
                notify(`已更新 ${yearMonth} 預算`);
              }}
              onNotify={notify}
            />
          )}

          {tab === 'settings' && (
            <SettingsView
              data={data}
              imageUrls={imageUrls}
              latestApk={latestApk}
              syncState={syncState}
              isSyncing={isSyncing}
              onGoogleSignIn={handleGoogleSignIn}
              onGoogleSignOut={handleGoogleSignOut}
              onSyncNow={handleSyncNow}
              onForceUploadCloud={handleForceUploadCloud}
              onForceDownloadCloud={handleForceDownloadCloud}
              onToggleAutoSync={(enabled) => updateSyncState((s) => ({ ...s, autoSyncEnabled: enabled }))}
              onSaveCustomClientId={(cid) => {
                updateSyncState((s) => ({ ...s, customClientId: cid }));
                notify('已儲存 Google OAuth Client ID');
              }}
              onUpdateSettings={(patch) => updateData((p) => ({ ...p, settings: { ...p.settings, ...patch } }))}
              onSetMembersHidden={handleSetMembersHidden}
              onOpenGuide={() => setTab('guide')}
              onExportZip={() => {
                exportZipBackup(data)
                  .then(() => notify('已匯出 Chekmilog 完整備份 (.zip)！'))
                  .catch((e) => notify(`匯出失敗：${e.message}`));
              }}
              onExportCsv={() => {
                exportCsvBackup(data);
                notify('已匯出 CSV 報表！');
              }}
              onImportFile={handleImport}
              onAddHall={(name) => {
                updateData((p) => {
                  if (p.halls.some((h) => h.name.toLowerCase() === name.toLowerCase())) return p;
                  return {
                    ...p,
                    halls: [
                      {
                        id: nextId(p.halls),
                        name,
                        address: null,
                        latitude: null,
                        longitude: null,
                        countryCode: null,
                        lastUsedAt: Date.now(),
                      },
                      ...p.halls,
                    ],
                  };
                });
                notify(`已新增場地「${name}」`);
              }}
              onDeleteHall={(id) => {
                updateData((p) => ({
                  ...p,
                  halls: p.halls.filter((h) => h.id !== id),
                  records: p.records.map((r) => (r.hallId === id ? { ...r, hallId: null } : r)),
                }));
                notify('已刪除場地');
              }}
            />
          )}

          {tab === 'guide' && (
            <GuideView
              latestApk={latestApk}
              onDownloadAndroidApk={handleDownloadAndroidApk}
              onAddRecord={() => {
                setTab('home');
                setRecordModal({ open: true, initialDay: todayEpochDay() });
              }}
              onQuickImport={() => quickImportRef.current?.click()}
              onGoSettings={() => setTab('settings')}
              onShowWelcomeAgain={() => setShowWelcomeModal(true)}
            />
          )}
        </main>
      </div>

      {/* Mobile Bottom Nav */}
      <nav className="lg:hidden fixed bottom-0 inset-x-0 z-30 bg-white/95 dark:bg-[#141620]/95 backdrop-blur-md border-t border-slate-200/80 dark:border-slate-800/80 grid grid-cols-5 py-1.5">
        {BOTTOM_NAV_ITEMS.map((item) => {
          const Icon = item.icon;
          const active = tab === item.id;
          return (
            <button
              key={item.id}
              onClick={() => setTab(item.id)}
              className={`flex flex-col items-center justify-center gap-0.5 py-1 text-[11px] font-bold ${
                active ? 'accent-text' : 'text-slate-500'
              }`}
            >
              <Icon className="w-5 h-5" />
              {item.label}
            </button>
          );
        })}
      </nav>

      {/* Hidden quick import input for Home empty state */}
      <input
        ref={quickImportRef}
        type="file"
        accept=".zip,.chekiroku,.csv,application/zip,text/csv,application/octet-stream"
        className="hidden"
        onChange={(e) => {
          const f = e.target.files?.[0];
          if (f) handleImport(f, true);
          e.target.value = '';
        }}
      />

      {/* Modals */}
      {recordModal.open && (
        <RecordModal
          data={data}
          imageUrls={imageUrls}
          editing={recordModal.editing}
          initialEpochDay={recordModal.initialDay}
          initialMemberId={recordModal.initialMemberId}
          onImageAdded={handleImageAdded}
          onDeleteEvent={(id) => {
            updateData((p) => ({
              ...p,
              events: p.events.filter((e) => e.id !== id),
              records: p.records.map((r) => (r.eventId === id ? { ...r, eventId: null } : r)),
            }));
          }}
          onDelete={handleDeleteRecord}
          onSave={handleSaveRecord}
          onClose={() => setRecordModal({ open: false })}
        />
      )}

      {expenseModal.open && (
        <ExpenseModal
          currencySymbol={data.settings.currencySymbol}
          imageUrls={imageUrls}
          editing={expenseModal.editing}
          initialEpochDay={expenseModal.initialDay}
          initialTitle={expenseModal.initialTitle}
          initialAmount={expenseModal.initialAmount}
          onImageAdded={handleImageAdded}
          onDelete={handleDeleteExpense}
          onSave={handleSaveExpense}
          onClose={() => setExpenseModal({ open: false })}
        />
      )}

      {memberModal.open && (
        <MemberModal
          data={data}
          imageUrls={imageUrls}
          editing={memberModal.editing}
          onImageAdded={handleImageAdded}
          onDelete={handleDeleteMember}
          onSave={handleSaveMember}
          onClose={() => setMemberModal({ open: false })}
        />
      )}

      {detailMember && (
        <MemberDetailModal
          member={detailMember}
          data={data}
          imageUrls={imageUrls}
          effectiveCostFn={(r) => effectiveTotalCost(data, r)}
          onEdit={() => {
            setDetailMemberId(null);
            setMemberModal({ open: true, editing: detailMember });
          }}
          onHide={() => {
            const id = detailMember.id;
            setDetailMemberId(null);
            handleSetMembersHidden([id], true);
          }}
          onAddRecord={() => {
            const id = detailMember.id;
            setDetailMemberId(null);
            setRecordModal({ open: true, initialDay: todayEpochDay(), initialMemberId: id });
          }}
          onClose={() => setDetailMemberId(null)}
        />
      )}

      {showSamePersonModal && (
        <SamePersonModal
          data={data}
          imageUrls={imageUrls}
          onConfirm={(ids) => {
            updateData((p) => {
              const existingSid = p.members.find((m) => ids.includes(m.id) && m.samePersonId != null)?.samePersonId;
              const targetSid =
                existingSid ?? p.members.reduce((max, m) => Math.max(max, m.samePersonId ?? 0), 0) + 1;
              return {
                ...p,
                members: p.members.map((m) => {
                  const idx = ids.indexOf(m.id);
                  return idx >= 0 ? { ...m, samePersonId: targetSid, samePersonOrder: idx } : m;
                }),
              };
            });
            notify(`已將 ${ids.length} 位成員合併為同一人`);
          }}
          onClose={() => setShowSamePersonModal(false)}
        />
      )}

      {lightboxUrl && <PhotoLightbox url={lightboxUrl} onClose={() => setLightboxUrl(null)} />}

      {/* Importing overlay */}
      {isImporting && (
        <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-[#181a24] rounded-3xl px-6 py-5 shadow-2xl flex items-center gap-4">
            <div className="w-6 h-6 border-3 border-pink-500 border-t-transparent rounded-full animate-spin" />
            <span className="font-bold text-sm">正在解析備份檔並載入照片...</span>
          </div>
        </div>
      )}

      {/* Import Summary Modal */}
      {importSummary && (
        <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-[#181a24] w-full max-w-sm rounded-3xl p-6 shadow-2xl space-y-4">
            <div className="flex items-center gap-2 font-extrabold text-lg">
              <CheckCircle2 className="w-6 h-6 accent-text" /> 資料匯入成功！
            </div>
            <div className="text-xs font-semibold text-slate-500">來源：{importSummary.sourceFormat}</div>
            <ul className="text-sm space-y-1 border-y border-slate-100 dark:border-slate-800 py-3">
              <li>• 拍立得紀錄：{importSummary.recordCount} 筆</li>
              <li>• 成員：{importSummary.memberCount} 位</li>
              <li>• 團體：{importSummary.groupCount} 組</li>
              <li>• 分類：{importSummary.categoryCount} 種</li>
              {importSummary.expenseCount > 0 && <li>• 門票 / 開支：{importSummary.expenseCount} 筆</li>}
              <li>• 頭像與照片：{importSummary.imageCount} 張</li>
              {importSummary.samePersonGroupCount > 0 && (
                <li>• 同一人合併：{importSummary.samePersonGroupCount} 組</li>
              )}
            </ul>
            <button
              onClick={() => setImportSummary(null)}
              className="w-full py-2.5 rounded-2xl accent-bg text-white font-bold text-sm"
            >
              開始使用
            </button>
          </div>
        </div>
      )}

      {/* Sync Conflict Resolution Modal */}
      {syncConflict && (
        <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-[#181a24] w-full max-w-md rounded-3xl p-6 shadow-2xl space-y-4">
            <div className="flex items-center gap-2 font-extrabold text-lg">
              <Cloud className="w-6 h-6 accent-text" /> 偵測到本機與 Google 雲端皆有資料
            </div>
            <div className="text-xs text-slate-500 space-y-1 bg-slate-100 dark:bg-slate-800/70 p-3 rounded-2xl">
              <div>
                <strong>Google 雲端：</strong>
                {syncConflict.cloudMeta.recordCount} 筆紀錄 · {syncConflict.cloudMeta.memberCount} 位成員（來源：
                {syncConflict.cloudMeta.device}，{new Date(syncConflict.cloudMeta.updatedAt).toLocaleString('zh-Hant')}）
              </div>
              <div>
                <strong>目前瀏覽器：</strong>
                {data.records.length} 筆紀錄 · {data.members.length} 位成員
              </div>
            </div>
            <div className="space-y-2">
              <button
                onClick={() => resolveSyncConflict('cloud')}
                className="w-full py-2.5 rounded-2xl accent-bg text-white font-bold text-sm"
              >
                下載雲端資料（覆蓋本機）
              </button>
              <button
                onClick={() => resolveSyncConflict('merge')}
                className="w-full py-2.5 rounded-2xl bg-slate-100 dark:bg-slate-800 font-bold text-sm"
              >
                合併兩邊資料並同步（不遺失）
              </button>
              <button
                onClick={() => resolveSyncConflict('local')}
                className="w-full py-2.5 rounded-2xl border border-slate-200 dark:border-slate-700 font-bold text-sm"
              >
                上傳本機資料（覆蓋雲端）
              </button>
              <button
                onClick={() => setSyncConflict(null)}
                className="w-full py-2 text-xs text-slate-400 font-semibold"
              >
                稍後決定
              </button>
            </div>
          </div>
        </div>
      )}

      {/* First-Launch App Install Recommendation Modal */}
      {showWelcomeModal && (
        <div className="fixed inset-0 z-50 bg-black/55 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-[#181a24] w-full max-w-md max-h-[90vh] rounded-3xl overflow-hidden shadow-2xl flex flex-col">
            <div className="accent-gradient px-5 py-4 text-white flex items-center justify-between">
              <div className="flex items-center gap-2 font-extrabold text-base">
                <Sparkles className="w-5 h-5" /> 歡迎使用 Chekmilog！
              </div>
              <button
                type="button"
                onClick={dismissWelcomeModal}
                className="p-1.5 rounded-xl bg-white/15 hover:bg-white/25"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-5 overflow-y-auto space-y-3.5">
              <p className="text-xs text-slate-500 leading-relaxed">
                為了享有最流暢、全螢幕且更方便開啟的推し活紀錄體驗，推薦依你的手機選擇以下方式使用：
              </p>

              {/* Show matching OS card first */}
              {(isAndroid ? (['android', 'ios'] as const) : (['ios', 'android'] as const)).map((platform) =>
                platform === 'ios' ? (
                  <div
                    key="ios"
                    className={`rounded-2xl p-4 border space-y-2.5 ${
                      isIOS
                        ? 'border-pink-400/70 bg-pink-500/5'
                        : 'border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-900/50'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <div className="font-extrabold text-sm flex items-center gap-1.5">
                        <Smartphone className="w-4 h-4 accent-text" /> iPhone / iPad（Apple 用戶）
                      </div>
                      {isIOS && (
                        <span className="text-[10px] font-bold px-2 py-0.5 rounded-full accent-bg text-white">
                          你的裝置推薦
                        </span>
                      )}
                    </div>
                    <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
                      推薦透過 Safari「<strong>加入主畫面</strong>」將網頁版改為獨立 App 使用，免網址列、全螢幕體驗更佳！
                    </p>
                    <button
                      type="button"
                      onClick={() => {
                        dismissWelcomeModal();
                        setTab('guide');
                      }}
                      className="w-full py-2.5 px-3.5 rounded-xl accent-bg text-white font-bold text-xs inline-flex items-center justify-center gap-1.5 shadow-xs hover:opacity-95"
                    >
                      <BookOpen className="w-4 h-4" /> 一鍵查看「改為 App」教學（前往說明欄）
                      <ArrowRight className="w-3.5 h-3.5" />
                    </button>
                  </div>
                ) : (
                  <div
                    key="android"
                    className={`rounded-2xl p-4 border space-y-2.5 ${
                      isAndroid
                        ? 'border-emerald-500/70 bg-emerald-500/5'
                        : 'border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-900/50'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <div className="font-extrabold text-sm flex items-center gap-1.5">
                        <Download className="w-4 h-4 text-emerald-500" /> Android 用戶（原生 App）
                      </div>
                      {isAndroid && (
                        <span className="text-[10px] font-bold px-2 py-0.5 rounded-full bg-emerald-500 text-white">
                          你的裝置推薦
                        </span>
                      )}
                    </div>
                    <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
                      推薦直接安裝 Android APK，支援 9 色桌面圖示切換與 App 內自動更新！下載後點擊檔案即可安裝。
                    </p>
                    <button
                      type="button"
                      onClick={() => {
                        handleDownloadAndroidApk();
                        dismissWelcomeModal();
                      }}
                      className="w-full py-2.5 px-3.5 rounded-xl bg-emerald-600 hover:bg-emerald-500 text-white font-bold text-xs inline-flex items-center justify-center gap-1.5 shadow-xs"
                    >
                      <Download className="w-4 h-4" />
                      {latestApk ? `一鍵下載並安裝 Android APK (${latestApk.tag})` : '一鍵下載並安裝最新 APK'}
                    </button>
                  </div>
                )
              )}
            </div>

            <div className="px-5 py-3.5 border-t border-slate-200 dark:border-slate-800 flex items-center justify-between gap-2">
              <button
                type="button"
                onClick={dismissWelcomeModal}
                className="w-full py-2.5 rounded-2xl bg-slate-100 dark:bg-slate-800 text-xs font-bold hover:opacity-85"
              >
                先使用網頁版開始記錄
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Toast */}
      {toast && (
        <div className="fixed bottom-20 lg:bottom-6 left-1/2 -translate-x-1/2 z-50 px-4 py-2.5 rounded-2xl bg-slate-900 dark:bg-white text-white dark:text-slate-900 text-xs font-bold shadow-lg flex items-center gap-2">
          <span>{toast}</span>
          <button onClick={() => setToast(null)}>
            <X className="w-3.5 h-3.5 opacity-70" />
          </button>
        </div>
      )}
    </div>
  );
}
