import React, { useMemo, useRef, useState } from 'react';
import {
  Download,
  Upload,
  Table,
  Palette,
  Wallet,
  MapPin,
  Info,
  ExternalLink,
  Smartphone,
  Plus,
  X,
  Check,
  Cloud,
  RefreshCw,
  LogOut,
  CloudUpload,
  CloudDownload,
  EyeOff,
  ChevronDown,
  ChevronUp,
  Search,
  BookOpen,
  CalendarRange,
} from 'lucide-react';
import { ChekiAppData, OSHI_COLORS, formatMoney, formatNumber } from '../types';
import { SyncSessionState, getEffectiveGoogleClientId } from '../googleSync';
import { Avatar } from '../components/Avatar';
import { LatestApkInfo } from './GuideView';

export const SettingsView: React.FC<{
  data: ChekiAppData;
  imageUrls: Record<string, string>;
  latestApk: LatestApkInfo | null;
  syncState: SyncSessionState;
  isSyncing: boolean;
  onGoogleSignIn: () => void;
  onGoogleSignOut: () => void;
  onSyncNow: () => void;
  onForceUploadCloud: () => void;
  onForceDownloadCloud: () => void;
  onToggleAutoSync: (enabled: boolean) => void;
  onSaveCustomClientId: (clientId: string) => void;
  onUpdateSettings: (patch: Partial<ChekiAppData['settings']>) => void;
  onSetMembersHidden: (ids: number[], hidden: boolean) => void;
  onOpenGuide: () => void;
  onExportZip: () => void;
  onExportCsv: () => void;
  onImportFile: (file: File, replaceExisting: boolean) => void;
  onAddHall: (name: string) => void;
  onDeleteHall: (id: number) => void;
}> = ({
  data,
  imageUrls,
  latestApk,
  syncState,
  isSyncing,
  onGoogleSignIn,
  onGoogleSignOut,
  onSyncNow,
  onForceUploadCloud,
  onForceDownloadCloud,
  onToggleAutoSync,
  onSaveCustomClientId,
  onUpdateSettings,
  onSetMembersHidden,
  onOpenGuide,
  onExportZip,
  onExportCsv,
  onImportFile,
  onAddHall,
  onDeleteHall,
}) => {
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [importReplace, setImportReplace] = useState(true);
  const [showClientIdInput, setShowClientIdInput] = useState(false);
  const [clientIdDraft, setClientIdDraft] = useState(syncState.customClientId);
  const [expandHiddenList, setExpandHiddenList] = useState(false);
  const [showHidePicker, setShowHidePicker] = useState(false);
  const [hideQuery, setHideQuery] = useState('');
  const [hideSelectedIds, setHideSelectedIds] = useState<number[]>([]);
  const effectiveClientId = getEffectiveGoogleClientId(syncState.customClientId);

  const groupMap = useMemo(() => new Map(data.groups.map((g) => [g.id, g.name])), [data.groups]);
  const countByMember = useMemo(() => {
    const map = new Map<number, number>();
    data.records.forEach((r) => map.set(r.memberId, (map.get(r.memberId) ?? 0) + r.count));
    return map;
  }, [data.records]);
  const hiddenMembers = useMemo(
    () => data.members.filter((m) => m.isHidden).sort((a, b) => a.name.localeCompare(b.name)),
    [data.members]
  );
  const visibleMembers = useMemo(
    () =>
      data.members
        .filter((m) => !m.isHidden)
        .sort((a, b) => (countByMember.get(b.id) ?? 0) - (countByMember.get(a.id) ?? 0) || a.name.localeCompare(b.name)),
    [data.members, countByMember]
  );
  const filteredVisibleForPicker = useMemo(() => {
    const q = hideQuery.trim().toLowerCase();
    if (!q) return visibleMembers;
    return visibleMembers.filter(
      (m) =>
        m.name.toLowerCase().includes(q) ||
        (m.groupId != null && (groupMap.get(m.groupId) ?? '').toLowerCase().includes(q))
    );
  }, [visibleMembers, hideQuery, groupMap]);

  const triggerPick = (replace: boolean) => {
    setImportReplace(replace);
    fileInputRef.current?.click();
  };

  return (
    <div className="space-y-4 pb-24 max-w-3xl">
      <input
        ref={fileInputRef}
        type="file"
        accept=".zip,.chekiroku,.csv,application/zip,text/csv,application/octet-stream"
        className="hidden"
        onChange={(e) => {
          const f = e.target.files?.[0];
          if (f) onImportFile(f, importReplace);
          e.target.value = '';
        }}
      />

      {/* 0. Google Account Cloud Auto-Sync */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3.5">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2 font-bold text-base">
            <Cloud className="w-5 h-5 accent-text" /> Google 帳號自動同步（Google Drive 專屬空間）
          </div>
          {syncState.user && (
            <span className="text-[11px] font-bold px-2 py-0.5 rounded-full bg-emerald-500/15 text-emerald-600 dark:text-emerald-400">
              {isSyncing ? '同步中...' : '已連線'}
            </span>
          )}
        </div>

        <p className="text-xs text-slate-500 leading-relaxed">
          登入同一個 Google 帳號後，所有紀錄、頭像、照片與設定會加密儲存在您個人的 Google Drive
          隱藏專屬空間（appDataFolder），在 Android 手機版與網頁版之間自動雙向同步，終身免費且 100% 私密！
        </p>

        {!syncState.user ? (
          <div className="space-y-2.5">
            <button
              onClick={onGoogleSignIn}
              disabled={isSyncing}
              className="w-full py-3 rounded-2xl accent-bg text-white font-bold text-sm inline-flex items-center justify-center gap-2 disabled:opacity-50"
            >
              <Cloud className="w-4 h-4" />
              {isSyncing ? '登入中...' : '以 Google 帳號登入並開啟自動同步'}
            </button>
            {!effectiveClientId && (
              <div className="text-xs text-amber-600 dark:text-amber-400 bg-amber-500/10 px-3 py-2 rounded-xl">
                尚未設定 Google OAuth Web Client ID，請點擊下方填寫或於 Vercel 環境變數設定{' '}
                <code>VITE_GOOGLE_CLIENT_ID</code>。
              </div>
            )}
          </div>
        ) : (
          <div className="space-y-3">
            <div className="flex items-center gap-3 p-3 rounded-2xl bg-slate-100/80 dark:bg-slate-800/70">
              {syncState.user.picture ? (
                <img src={syncState.user.picture} alt="" className="w-10 h-10 rounded-full object-cover" />
              ) : (
                <div className="w-10 h-10 rounded-full accent-bg text-white flex items-center justify-center font-bold">
                  {syncState.user.name.slice(0, 1)}
                </div>
              )}
              <div className="flex-1 min-w-0">
                <div className="font-bold text-sm truncate">{syncState.user.name}</div>
                <div className="text-xs text-slate-500 truncate">{syncState.user.email}</div>
                <div className="text-[11px] text-slate-400 mt-0.5">
                  上次同步：
                  {syncState.lastSyncedAt > 0
                    ? new Date(syncState.lastSyncedAt).toLocaleString('zh-Hant')
                    : '尚未同步'}
                </div>
              </div>
              <button
                onClick={onGoogleSignOut}
                title="登出 Google"
                className="p-2 rounded-xl text-slate-500 hover:text-rose-500 hover:bg-rose-500/10"
              >
                <LogOut className="w-4 h-4" />
              </button>
            </div>

            <label className="flex items-center justify-between text-sm px-1 cursor-pointer">
              <span className="font-semibold">每次變更後自動背景同步</span>
              <input
                type="checkbox"
                checked={syncState.autoSyncEnabled}
                onChange={(e) => onToggleAutoSync(e.target.checked)}
                className="w-5 h-5 accent-pink-500"
              />
            </label>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
              <button
                onClick={onSyncNow}
                disabled={isSyncing}
                className="py-2.5 rounded-xl accent-bg text-white font-bold text-xs inline-flex items-center justify-center gap-1.5 disabled:opacity-50"
              >
                <RefreshCw className={`w-4 h-4 ${isSyncing ? 'animate-spin' : ''}`} /> 立即同步
              </button>
              <button
                onClick={onForceUploadCloud}
                disabled={isSyncing}
                className="py-2.5 rounded-xl bg-slate-100 dark:bg-slate-800 font-bold text-xs inline-flex items-center justify-center gap-1.5 hover:opacity-85 disabled:opacity-50"
              >
                <CloudUpload className="w-4 h-4" /> 上傳覆蓋雲端
              </button>
              <button
                onClick={onForceDownloadCloud}
                disabled={isSyncing}
                className="py-2.5 rounded-xl bg-slate-100 dark:bg-slate-800 font-bold text-xs inline-flex items-center justify-center gap-1.5 hover:opacity-85 disabled:opacity-50"
              >
                <CloudDownload className="w-4 h-4" /> 從雲端拉取
              </button>
            </div>
          </div>
        )}

        <div>
          <button
            type="button"
            onClick={() => setShowClientIdInput((v) => !v)}
            className="text-[11px] font-semibold text-slate-400 hover:text-slate-600 dark:hover:text-slate-200"
          >
            {showClientIdInput ? '收起' : '進階：自訂 Google OAuth Web Client ID'}
          </button>
          {showClientIdInput && (
            <div className="mt-2 flex gap-2">
              <input
                value={clientIdDraft}
                onChange={(e) => setClientIdDraft(e.target.value)}
                placeholder="xxxxx.apps.googleusercontent.com"
                className="flex-1 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-1.5 text-xs"
              />
              <button
                type="button"
                onClick={() => onSaveCustomClientId(clientIdDraft.trim())}
                className="px-3 py-1.5 rounded-xl accent-bg text-white text-xs font-bold"
              >
                儲存
              </button>
            </div>
          )}
        </div>
      </section>

      {/* 1. Theme & Dark Mode */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-4">
        <div className="flex items-center gap-2 font-bold text-base">
          <Palette className="w-5 h-5 accent-text" /> 應援色主題與顯示模式
        </div>

        <div className="flex flex-wrap gap-3">
          {OSHI_COLORS.map((opt) => {
            const active = data.settings.themeColor === opt.key;
            return (
              <button
                key={opt.key}
                onClick={() => onUpdateSettings({ themeColor: opt.key })}
                className="flex flex-col items-center gap-1"
              >
                <span
                  className={`w-9 h-9 rounded-full flex items-center justify-center transition ${
                    active ? 'ring-2 ring-offset-2 ring-slate-900 dark:ring-white scale-110' : ''
                  }`}
                  style={{ backgroundColor: opt.hex }}
                >
                  {active && <Check className={`w-4 h-4 ${opt.key === 'yellow' ? 'text-black' : 'text-white'}`} />}
                </span>
                <span className="text-[11px] text-slate-500">{opt.label}</span>
              </button>
            );
          })}
        </div>

        <div className="grid grid-cols-3 p-1 rounded-xl bg-slate-100 dark:bg-slate-800">
          {(
            [
              [0, '跟隨系統'],
              [1, '淺色模式'],
              [2, '深色模式'],
            ] as const
          ).map(([mode, lbl]) => (
            <button
              key={mode}
              onClick={() => onUpdateSettings({ themeMode: mode })}
              className={`py-2 rounded-lg text-xs font-bold transition ${
                data.settings.themeMode === mode
                  ? 'bg-white dark:bg-[#181a24] accent-text shadow-2xs'
                  : 'text-slate-500'
              }`}
            >
              {lbl}
            </button>
          ))}
        </div>
      </section>

      {/* 3. Currency, Default Price, Budget */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3">
        <div className="flex items-center gap-2 font-bold text-base">
          <Wallet className="w-5 h-5 accent-text" /> 花費幣別、預設單價與月預算
        </div>
        <div className="flex gap-2">
          {['HK$', 'NT$', '¥', '$'].map((sym) => (
            <button
              key={sym}
              onClick={() => onUpdateSettings({ currencySymbol: sym })}
              className={`px-3.5 py-1.5 rounded-xl text-xs font-bold ${
                data.settings.currencySymbol === sym
                  ? 'accent-bg text-white'
                  : 'bg-slate-100 dark:bg-slate-800'
              }`}
            >
              {sym}
            </button>
          ))}
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 pt-1">
          <button
            onClick={() => {
              const v = prompt(
                `設定預設 Cheki 單張價錢 (${data.settings.currencySymbol})：`,
                String(data.settings.defaultChekiPrice)
              );
              if (v != null && !isNaN(Number(v))) onUpdateSettings({ defaultChekiPrice: Math.max(0, Number(v)) });
            }}
            className="p-3.5 rounded-2xl bg-slate-100/70 dark:bg-slate-800/70 text-left hover:opacity-85"
          >
            <div className="text-xs text-slate-500">預設 Cheki 單張價錢</div>
            <div className="text-lg font-extrabold accent-text">
              {formatMoney(data.settings.defaultChekiPrice, data.settings.currencySymbol)} / 張
            </div>
          </button>

          <button
            onClick={() => {
              const v = prompt(
                `設定每月預設預算 (${data.settings.currencySymbol})：`,
                String(data.settings.defaultMonthlyBudget)
              );
              if (v != null && !isNaN(Number(v))) onUpdateSettings({ defaultMonthlyBudget: Math.max(0, Number(v)) });
            }}
            className="p-3.5 rounded-2xl bg-slate-100/70 dark:bg-slate-800/70 text-left hover:opacity-85"
          >
            <div className="text-xs text-slate-500">每月預設預算</div>
            <div className="text-lg font-extrabold accent-text">
              {formatMoney(data.settings.defaultMonthlyBudget, data.settings.currencySymbol)}
            </div>
          </button>
        </div>
      </section>

      {/* 3. Saved LiveHouses */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-2.5">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2 font-bold text-base">
            <MapPin className="w-5 h-5 accent-text" /> 常用 LiveHouse / 場地清單
          </div>
          <button
            onClick={() => {
              const name = prompt('新增常用 LiveHouse 名稱：');
              if (name?.trim()) onAddHall(name.trim());
            }}
            className="inline-flex items-center gap-1 text-xs font-bold accent-text"
          >
            <Plus className="w-4 h-4" /> 新增場地
          </button>
        </div>
        {data.halls.length === 0 ? (
          <div className="text-xs text-slate-500">尚未儲存任何場地</div>
        ) : (
          <div className="flex flex-wrap gap-2">
            {data.halls.map((h) => (
              <span
                key={h.id}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-slate-100 dark:bg-slate-800 text-xs font-semibold"
              >
                {h.name}
                <button onClick={() => onDeleteHall(h.id)} className="text-slate-400 hover:text-rose-500">
                  <X className="w-3.5 h-3.5" />
                </button>
              </span>
            ))}
          </div>
        )}
      </section>

      {/* 4. Hidden / Archived Idols Management (Blacklist) */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3">
        <div className="flex items-center gap-2 font-bold text-base">
          <EyeOff className="w-5 h-5 accent-text" /> 典藏／隱藏成員管理（黑名單）
        </div>
        <p className="text-xs text-slate-500 leading-relaxed">
          手動選擇特定成員進行典藏隱藏。隱藏後她的頭像與紀錄不會出現在首頁、日曆、成員清單、統計排行與分享圖卡中，但總 Cheki 張數與總花費不會扣掉。
        </p>

        <button
          type="button"
          disabled={visibleMembers.length === 0}
          onClick={() => {
            setHideQuery('');
            setHideSelectedIds([]);
            setShowHidePicker(true);
          }}
          className="w-full py-2.5 rounded-2xl bg-slate-100 dark:bg-slate-800 font-bold text-xs inline-flex items-center justify-center gap-1.5 hover:opacity-85 disabled:opacity-40"
        >
          <EyeOff className="w-4 h-4 accent-text" /> 選擇要隱藏的成員
        </button>

        {hiddenMembers.length > 0 ? (
          <div className="space-y-2">
            <button
              type="button"
              onClick={() => setExpandHiddenList((v) => !v)}
              className="w-full flex items-center justify-between px-3.5 py-2.5 rounded-2xl bg-slate-100/80 dark:bg-slate-800/70 text-xs font-bold"
            >
              <span>
                已典藏隱藏 {hiddenMembers.length} 位成員（點擊{expandHiddenList ? '收起' : '管理／恢復'}）
              </span>
              {expandHiddenList ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
            </button>

            {expandHiddenList && (
              <div className="divide-y divide-slate-100 dark:divide-slate-800">
                {hiddenMembers.map((m) => {
                  const gName = m.groupId != null ? groupMap.get(m.groupId) : '';
                  const cnt = countByMember.get(m.id) ?? 0;
                  return (
                    <div key={m.id} className="py-2 flex items-center gap-2.5">
                      <Avatar member={m} imageUrl={m.imageName ? imageUrls[m.imageName] : null} size={36} borderWidth={2} />
                      <div className="flex-1 min-w-0">
                        <div className="text-sm font-semibold truncate">{m.name}</div>
                        <div className="text-xs text-slate-500 truncate">
                          {gName ? `${gName} · ` : ''}
                          {formatNumber(cnt)} 張
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={() => onSetMembersHidden([m.id], false)}
                        className="px-3 py-1.5 rounded-xl text-xs font-bold accent-text hover:bg-pink-500/10"
                      >
                        恢復顯示
                      </button>
                    </div>
                  );
                })}
                {hiddenMembers.length > 1 && (
                  <div className="pt-2 flex justify-end">
                    <button
                      type="button"
                      onClick={() => {
                        onSetMembersHidden(
                          hiddenMembers.map((m) => m.id),
                          false
                        );
                        setExpandHiddenList(false);
                      }}
                      className="text-xs font-bold accent-text hover:underline"
                    >
                      全部恢復顯示
                    </button>
                  </div>
                )}
              </div>
            )}
          </div>
        ) : (
          <div className="text-xs text-slate-500">目前沒有隱藏任何成員</div>
        )}
      </section>

      {/* 5. Backup & Two-Way Sync with Android (Moved near bottom!) */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3">
        <div className="flex items-center gap-2 font-bold text-base">
          <Download className="w-5 h-5 accent-text" /> 資料備份與還原（與 Android 版 100% 互通）
        </div>
        <p className="text-xs text-slate-500 leading-relaxed">
          網頁版匯出的 <code className="font-semibold">.zip</code> 與 Android 版 Chekmilog
          完全相容！可直接將手機備份匯入網頁大螢幕編輯，再匯出 <code className="font-semibold">.zip</code>{' '}
          傳回手機還原；同時也支援匯入舊版拍立得備份檔與 <code className="font-semibold">.csv</code>。
        </p>

        <button
          onClick={onExportZip}
          className="w-full py-3 rounded-2xl accent-bg text-white font-bold text-sm inline-flex items-center justify-center gap-2"
        >
          <Download className="w-4 h-4" /> 下載完整備份檔 (.zip 含所有照片與設定)
        </button>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">
          <button
            onClick={() => triggerPick(true)}
            className="py-2.5 rounded-xl bg-slate-100 dark:bg-slate-800 font-bold text-xs inline-flex items-center justify-center gap-1.5 hover:opacity-85"
          >
            <Upload className="w-4 h-4 accent-text" /> 還原備份（覆蓋）
          </button>
          <button
            onClick={() => triggerPick(false)}
            className="py-2.5 rounded-xl bg-slate-100 dark:bg-slate-800 font-bold text-xs inline-flex items-center justify-center gap-1.5 hover:opacity-85"
          >
            <Upload className="w-4 h-4" /> 匯入合併
          </button>
          <button
            onClick={onExportCsv}
            className="py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 font-bold text-xs inline-flex items-center justify-center gap-1.5 hover:opacity-85"
          >
            <Table className="w-4 h-4" /> 下載 CSV 報表
          </button>
        </div>
      </section>

      {/* 5.5 Related App: HK地下偶像時間表 */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3">
        <div className="flex items-center gap-2 font-bold text-base">
          <CalendarRange className="w-5 h-5 accent-text" /> 相關推薦 App
        </div>
        <div className="flex items-center justify-between gap-3 flex-wrap">
          <div className="space-y-0.5 flex-1 min-w-[200px]">
            <div className="font-bold text-sm">HK地下偶像時間表</div>
            <p className="text-xs text-slate-500">
              查詢香港地下偶像 Live 活動、演出時間表與場地資訊
            </p>
            <div className="text-[11px] font-semibold accent-text">hkidolevent.vercel.app</div>
          </div>
          <a
            href="https://hkidolevent.vercel.app/"
            target="_blank"
            rel="noreferrer"
            className="inline-flex items-center gap-1.5 px-4 py-2.5 rounded-2xl accent-bg text-white text-xs font-bold shadow-xs hover:opacity-95"
          >
            立即開啟 <ExternalLink className="w-3.5 h-3.5" />
          </a>
        </div>
      </section>

      {/* 6. Android APK Download & Author Info */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-4">
        <div className="flex items-center justify-between gap-3 flex-wrap">
          <div className="flex items-center gap-2 font-bold text-base">
            <Info className="w-5 h-5 accent-text" /> 關於 Chekmilog Web
          </div>
          {latestApk && (
            <a
              href={latestApk.url}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl accent-bg text-white text-xs font-bold shadow-xs hover:opacity-95"
            >
              <Smartphone className="w-4 h-4" /> 下載 Android 版 ({latestApk.tag})
            </a>
          )}
        </div>

        <p className="text-xs text-slate-500">
          Chekmilog Web v1.7.0 · 純瀏覽器本機儲存（IndexedDB）＋ Google Drive 專屬自動同步 · 無廣告
        </p>

        <button
          type="button"
          onClick={onOpenGuide}
          className="w-full py-2.5 px-4 rounded-2xl bg-slate-100 dark:bg-slate-800 text-xs font-bold inline-flex items-center justify-center gap-2 hover:opacity-85"
        >
          <BookOpen className="w-4 h-4 accent-text" /> 查看說明欄（iPhone 改為 App 教學 / Android 安裝）
        </button>

        <div className="pt-3 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between">
          <div>
            <div className="font-bold text-sm">作者：milo</div>
            <div className="text-sm font-semibold accent-text">IG : milo.160</div>
          </div>
          <div className="flex gap-2">
            <a
              href="https://github.com/milo0924-apps/cheki-milog"
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl bg-slate-100 dark:bg-slate-800 text-xs font-bold hover:opacity-85"
            >
              GitHub <ExternalLink className="w-3.5 h-3.5" />
            </a>
            <a
              href="https://www.instagram.com/milo.160/"
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl accent-bg text-white text-xs font-bold hover:opacity-90"
            >
              開啟 IG <ExternalLink className="w-3.5 h-3.5" />
            </a>
          </div>
        </div>
      </section>
      {/* Multi-select Hide Member Picker Modal */}
      {showHidePicker && (
        <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4">
          <div className="bg-white dark:bg-[#181a24] w-full max-w-md max-h-[85vh] rounded-3xl flex flex-col overflow-hidden shadow-2xl">
            <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200 dark:border-slate-800">
              <h3 className="text-base font-bold inline-flex items-center gap-2">
                <EyeOff className="w-4 h-4 accent-text" /> 選擇要典藏隱藏的成員
              </h3>
              <button onClick={() => setShowHidePicker(false)} className="p-1.5 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800">
                <X className="w-5 h-5" />
              </button>
            </div>
            <div className="p-4 space-y-2.5 overflow-y-auto flex-1">
              <p className="text-xs text-slate-500">
                勾選的成員將從所有可見畫面隱藏，總 Cheki 張數與花費不會扣掉。
              </p>
              <div className="relative">
                <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
                <input
                  value={hideQuery}
                  onChange={(e) => setHideQuery(e.target.value)}
                  placeholder="搜尋成員或團體..."
                  className="w-full pl-9 pr-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 text-sm"
                />
              </div>
              <div className="space-y-1">
                {filteredVisibleForPicker.map((m) => {
                  const checked = hideSelectedIds.includes(m.id);
                  const gName = m.groupId != null ? groupMap.get(m.groupId) : '';
                  const cnt = countByMember.get(m.id) ?? 0;
                  return (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() =>
                        setHideSelectedIds((prev) =>
                          prev.includes(m.id) ? prev.filter((x) => x !== m.id) : [...prev, m.id]
                        )
                      }
                      className={`w-full flex items-center gap-2.5 p-2 rounded-xl text-left ${
                        checked ? 'bg-pink-500/15' : 'hover:bg-slate-100 dark:hover:bg-slate-800'
                      }`}
                    >
                      <input type="checkbox" readOnly checked={checked} className="accent-pink-500" />
                      <Avatar member={m} imageUrl={m.imageName ? imageUrls[m.imageName] : null} size={36} />
                      <div className="min-w-0 flex-1">
                        <div className="text-sm font-semibold truncate">{m.name}</div>
                        <div className="text-xs text-slate-500 truncate">
                          {gName ? `${gName} · ` : ''}
                          {formatNumber(cnt)} 張
                        </div>
                      </div>
                    </button>
                  );
                })}
              </div>
            </div>
            <div className="p-4 border-t border-slate-200 dark:border-slate-800">
              <button
                type="button"
                disabled={hideSelectedIds.length === 0}
                onClick={() => {
                  onSetMembersHidden(hideSelectedIds, true);
                  setShowHidePicker(false);
                }}
                className="w-full py-2.5 rounded-2xl accent-bg text-white font-bold disabled:opacity-40"
              >
                確認隱藏 ({hideSelectedIds.length} 位)
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
