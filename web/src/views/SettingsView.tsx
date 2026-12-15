import React, { useEffect, useRef, useState } from 'react';
import {
  Download,
  Upload,
  Table,
  Palette,
  Tag,
  Wallet,
  MapPin,
  Info,
  ExternalLink,
  Smartphone,
  Plus,
  X,
  Check,
} from 'lucide-react';
import { ChekiAppData, OSHI_COLORS, formatMoney } from '../types';

export const SettingsView: React.FC<{
  data: ChekiAppData;
  onUpdateSettings: (patch: Partial<ChekiAppData['settings']>) => void;
  onExportZip: () => void;
  onExportCsv: () => void;
  onImportFile: (file: File, replaceExisting: boolean) => void;
  onSaveCategory: (name: string, defaultPrice: number, existingId?: number) => void;
  onDeleteCategory: (id: number) => void;
  onAddHall: (name: string) => void;
  onDeleteHall: (id: number) => void;
}> = ({
  data,
  onUpdateSettings,
  onExportZip,
  onExportCsv,
  onImportFile,
  onSaveCategory,
  onDeleteCategory,
  onAddHall,
  onDeleteHall,
}) => {
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [importReplace, setImportReplace] = useState(true);
  const [latestApk, setLatestApk] = useState<{ tag: string; url: string } | null>(null);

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

      {/* 1. Backup & Two-Way Sync with Android */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3">
        <div className="flex items-center gap-2 font-bold text-base">
          <Download className="w-5 h-5 accent-text" /> 資料備份與還原（與 Android 版 100% 互通）
        </div>
        <p className="text-xs text-slate-500 leading-relaxed">
          網頁版匯出的 <code className="font-semibold">.zip</code> 與 Android 版 Cheki miLog
          完全相容！可直接將手機備份匯入網頁大螢幕編輯，再匯出 <code className="font-semibold">.zip</code>{' '}
          傳回手機還原；同時也支援匯入 <code className="font-semibold">.chekiroku</code> 與{' '}
          <code className="font-semibold">.csv</code>。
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

      {/* 2. Theme & Dark Mode */}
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

      {/* 4. Categories */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-2.5">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2 font-bold text-base">
            <Tag className="w-5 h-5 accent-text" /> 分類與預設單價
          </div>
          <button
            onClick={() => {
              const name = prompt('新分類名稱（例如：宿題、手機合照）：');
              if (!name?.trim()) return;
              const p = prompt('此分類預設單價（留空或 0 則沿用全域預設）：', '0');
              onSaveCategory(name.trim(), Math.max(0, parseInt(p ?? '0', 10) || 0));
            }}
            className="inline-flex items-center gap-1 text-xs font-bold accent-text"
          >
            <Plus className="w-4 h-4" /> 新增分類
          </button>
        </div>
        <div className="divide-y divide-slate-100 dark:divide-slate-800">
          {data.categories.map((c) => (
            <div key={c.id} className="py-2 flex items-center justify-between">
              <button
                onClick={() => {
                  const p = prompt(`修改「${c.name}」預設單價（0 = 沿用全域預設）：`, String(c.defaultUnitPrice));
                  if (p != null && !isNaN(Number(p))) onSaveCategory(c.name, Math.max(0, Number(p)), c.id);
                }}
                className="text-left"
              >
                <div className="font-semibold text-sm">{c.name}</div>
                <div className="text-xs text-slate-500">
                  {c.defaultUnitPrice > 0
                    ? `預設單價：${formatMoney(c.defaultUnitPrice, data.settings.currencySymbol)}`
                    : `沿用全域預設 (${formatMoney(data.settings.defaultChekiPrice, data.settings.currencySymbol)})`}
                </div>
              </button>
              {data.categories.length > 1 && (
                <button
                  onClick={() => {
                    if (confirm(`確定要刪除分類「${c.name}」嗎？`)) onDeleteCategory(c.id);
                  }}
                  className="p-1.5 text-slate-400 hover:text-rose-500"
                >
                  <X className="w-4 h-4" />
                </button>
              )}
            </div>
          ))}
        </div>
      </section>

      {/* 5. Saved LiveHouses */}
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

      {/* 6. Android APK Download & Author Info */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-4">
        <div className="flex items-center justify-between gap-3 flex-wrap">
          <div className="flex items-center gap-2 font-bold text-base">
            <Info className="w-5 h-5 accent-text" /> 關於 Cheki miLog Web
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
          Cheki miLog Web v1.4.1 · 純瀏覽器本機儲存（IndexedDB）· 無廣告 · 完整支援 Android 版雙向備份同步與 Chekiroku 轉移
        </p>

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
    </div>
  );
};
