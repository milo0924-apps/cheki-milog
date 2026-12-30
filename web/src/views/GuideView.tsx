import React, { useState } from 'react';
import {
  Smartphone,
  Share,
  PlusSquare,
  CheckCircle2,
  Download,
  Copy,
  Check,
  Cloud,
  Upload,
  Plus,
  Sparkles,
  ExternalLink,
  Compass,
  CalendarRange,
} from 'lucide-react';

export interface LatestApkInfo {
  tag: string;
  url: string;
}

const FALLBACK_RELEASES_URL = 'https://github.com/milo0924-apps/cheki-milog/releases/latest';
const WEB_APP_URL = 'https://cheki-milog.vercel.app';

export const GuideView: React.FC<{
  latestApk: LatestApkInfo | null;
  onDownloadAndroidApk: () => void;
  onAddRecord: () => void;
  onQuickImport: () => void;
  onGoSettings: () => void;
  onShowWelcomeAgain: () => void;
}> = ({
  latestApk,
  onDownloadAndroidApk,
  onAddRecord,
  onQuickImport,
  onGoSettings,
  onShowWelcomeAgain,
}) => {
  const [copied, setCopied] = useState(false);

  const handleCopyUrl = async () => {
    try {
      await navigator.clipboard.writeText(WEB_APP_URL);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      // ignore clipboard fallback
    }
  };

  return (
    <div className="space-y-5 pb-24 max-w-3xl">
      {/* Intro Banner */}
      <section className="accent-gradient rounded-3xl p-5 sm:p-6 text-white shadow-lg space-y-2">
        <div className="inline-flex items-center gap-1.5 text-xs font-bold px-2.5 py-1 rounded-full bg-white/20">
          <Sparkles className="w-3.5 h-3.5" /> 安裝與使用說明欄
        </div>
        <h2 className="text-xl sm:text-2xl font-black tracking-tight">
          把 Chekmilog 變成手機專屬 App！
        </h2>
        <p className="text-xs sm:text-sm text-white/90 leading-relaxed">
          無論是 iPhone（Apple）還是 Android 手機，都可以像一般 App 一樣直接從桌面開啟，支援離線紀錄、花費統計與 Google 帳號跨裝置自動同步。
        </p>
      </section>

      {/* 1. Apple / iPhone Guide */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-4">
        <div className="flex items-start justify-between gap-3 flex-wrap">
          <div className="space-y-1">
            <span className="inline-flex items-center gap-1 text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-slate-900 text-white dark:bg-white dark:text-slate-900">
              Apple / iPhone / iPad 專用教學
            </span>
            <h3 className="text-base sm:text-lg font-extrabold flex items-center gap-2">
              <Smartphone className="w-5 h-5 accent-text" /> 如何將網頁版改為 iPhone App 使用？
            </h3>
          </div>
          <button
            type="button"
            onClick={handleCopyUrl}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-slate-100 dark:bg-slate-800 text-xs font-bold hover:opacity-85"
          >
            {copied ? <Check className="w-3.5 h-3.5 text-emerald-500" /> : <Copy className="w-3.5 h-3.5" />}
            {copied ? '已複製網址' : '複製網頁網址'}
          </button>
        </div>

        <p className="text-xs text-slate-500 leading-relaxed">
          iPhone 免經 App Store，只要透過 <strong>Safari</strong> 的「加入主畫面」功能，10 秒就能變成全螢幕無網址列的獨立 App，圖示會直接出現在桌面！
        </p>

        <div className="space-y-3">
          {/* Step 1 */}
          <div className="flex gap-3 p-3.5 rounded-2xl bg-slate-50 dark:bg-slate-900/70 border border-slate-200/60 dark:border-slate-800">
            <div className="w-7 h-7 rounded-full accent-bg text-white font-black text-xs flex items-center justify-center shrink-0 mt-0.5">
              1
            </div>
            <div className="space-y-1 flex-1">
              <div className="font-bold text-sm flex items-center gap-1.5">
                <Compass className="w-4 h-4 accent-text" /> 使用 Safari 瀏覽器開啟本網站
              </div>
              <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
                請確認是使用 iPhone 內建的 <strong>Safari</strong> 開啟 <code className="font-semibold">cheki-milog.vercel.app</code>。
                若你是從 IG、LINE 或 Threads 點連結進來，請先點畫面角落的「<strong>在 Safari 開啟</strong>」，或點擊上方「複製網頁網址」後貼到 Safari。
              </p>
            </div>
          </div>

          {/* Step 2 */}
          <div className="flex gap-3 p-3.5 rounded-2xl bg-slate-50 dark:bg-slate-900/70 border border-slate-200/60 dark:border-slate-800">
            <div className="w-7 h-7 rounded-full accent-bg text-white font-black text-xs flex items-center justify-center shrink-0 mt-0.5">
              2
            </div>
            <div className="space-y-1 flex-1">
              <div className="font-bold text-sm flex items-center gap-1.5">
                <Share className="w-4 h-4 accent-text" /> 點擊 Safari 底部中央的「分享」按鈕
              </div>
              <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
                點擊工具列最下方中間的「<strong>分享</strong>」圖示（一個方框加上向上箭頭的圖示；若使用 iPad 則在畫面上方右側）。
              </p>
            </div>
          </div>

          {/* Step 3 */}
          <div className="flex gap-3 p-3.5 rounded-2xl bg-slate-50 dark:bg-slate-900/70 border border-slate-200/60 dark:border-slate-800">
            <div className="w-7 h-7 rounded-full accent-bg text-white font-black text-xs flex items-center justify-center shrink-0 mt-0.5">
              3
            </div>
            <div className="space-y-1 flex-1">
              <div className="font-bold text-sm flex items-center gap-1.5">
                <PlusSquare className="w-4 h-4 accent-text" /> 往下滑點選「加入主畫面」
              </div>
              <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
                在跳出的分享選單中往下滑動，找到並點擊「<strong>加入主畫面（Add to Home Screen）</strong>」。
              </p>
            </div>
          </div>

          {/* Step 4 */}
          <div className="flex gap-3 p-3.5 rounded-2xl bg-slate-50 dark:bg-slate-900/70 border border-slate-200/60 dark:border-slate-800">
            <div className="w-7 h-7 rounded-full accent-bg text-white font-black text-xs flex items-center justify-center shrink-0 mt-0.5">
              4
            </div>
            <div className="space-y-1 flex-1">
              <div className="font-bold text-sm flex items-center gap-1.5">
                <CheckCircle2 className="w-4 h-4 text-emerald-500" /> 點擊右上角「加入」即完成！
              </div>
              <p className="text-xs text-slate-600 dark:text-slate-300 leading-relaxed">
                名稱保持 <strong>Chekmilog</strong> 並點右上角「<strong>加入</strong>」。回到 iPhone 主畫面就能看到粉紅色拍立得 App 圖示，點開即為全螢幕 App 介面！
              </p>
            </div>
          </div>
        </div>
      </section>

      {/* 2. Android APK One-Click Download & Install */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-4">
        <div className="space-y-1">
          <span className="inline-flex items-center gap-1 text-[11px] font-bold px-2.5 py-0.5 rounded-full bg-emerald-500/15 text-emerald-600 dark:text-emerald-400">
            Android 手機推薦
          </span>
          <h3 className="text-base sm:text-lg font-extrabold flex items-center gap-2">
            <Download className="w-5 h-5 accent-text" /> 安裝 Android 原生 App（APK）
          </h3>
        </div>

        <p className="text-xs text-slate-500 leading-relaxed">
          Android 用戶強烈推薦直接安裝原生 APK，享有更流暢的體驗、9 色應援色桌面圖示切換，以及開啟 App 自動檢測並於 App 內直接更新功能！
        </p>

        <div className="flex flex-wrap gap-2.5">
          <button
            type="button"
            onClick={onDownloadAndroidApk}
            className="flex-1 min-w-[220px] py-3 px-4 rounded-2xl accent-bg text-white font-bold text-sm inline-flex items-center justify-center gap-2 shadow-sm hover:opacity-95"
          >
            <Download className="w-4 h-4" />
            {latestApk ? `一鍵下載並安裝 APK (${latestApk.tag})` : '一鍵下載並安裝最新 APK'}
          </button>
          <a
            href={FALLBACK_RELEASES_URL}
            target="_blank"
            rel="noreferrer"
            className="px-4 py-3 rounded-2xl bg-slate-100 dark:bg-slate-800 text-xs font-bold inline-flex items-center justify-center gap-1.5 hover:opacity-85"
          >
            GitHub 下載頁 <ExternalLink className="w-3.5 h-3.5" />
          </a>
        </div>

        <ol className="text-xs text-slate-600 dark:text-slate-300 space-y-1.5 list-decimal list-inside bg-slate-50 dark:bg-slate-900/70 rounded-2xl p-3.5">
          <li>點擊上方按鈕下載最新 <code className="font-semibold">Chekmilog.apk</code> 安裝檔。</li>
          <li>下載完成後，點擊瀏覽器通知或「下載項目」中的 APK 檔即可開始安裝（首次安裝若系統詢問「允許安裝未知應用程式」，開啟允許即可）。</li>
          <li>安裝完成後，日後有新版本時打開 App 就會自動跳出更新提示並直接安裝！</li>
        </ol>
      </section>

      {/* 3. Quick Start & Cross-Device Sync */}
      <section className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3.5">
        <h3 className="text-base font-extrabold">快速上手指南</h3>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
          <button
            type="button"
            onClick={onAddRecord}
            className="p-3.5 rounded-2xl bg-slate-50 dark:bg-slate-900/70 border border-slate-200/60 dark:border-slate-800 text-left hover:border-pink-400 transition space-y-1"
          >
            <div className="font-bold text-sm flex items-center gap-1.5 accent-text">
              <Plus className="w-4 h-4" /> 新增第一筆 Cheki 紀錄
            </div>
            <p className="text-xs text-slate-500">直接開始記錄今天拍的拍立得張數、場地、金額與照片。</p>
          </button>

          <button
            type="button"
            onClick={onQuickImport}
            className="p-3.5 rounded-2xl bg-slate-50 dark:bg-slate-900/70 border border-slate-200/60 dark:border-slate-800 text-left hover:border-pink-400 transition space-y-1"
          >
            <div className="font-bold text-sm flex items-center gap-1.5 accent-text">
              <Upload className="w-4 h-4" /> 匯入舊紀錄備份檔
            </div>
            <p className="text-xs text-slate-500">支援匯入 .zip 完整備份、.csv 報表與舊版拍立得備份檔。</p>
          </button>
        </div>

        <button
          type="button"
          onClick={onGoSettings}
          className="w-full p-3.5 rounded-2xl bg-slate-50 dark:bg-slate-900/70 border border-slate-200/60 dark:border-slate-800 text-left hover:border-pink-400 transition flex items-center justify-between gap-3"
        >
          <div className="space-y-0.5">
            <div className="font-bold text-sm flex items-center gap-1.5">
              <Cloud className="w-4 h-4 accent-text" /> iPhone / Android / 電腦自動同步
            </div>
            <p className="text-xs text-slate-500">
              前往「設定」登入同一個 Google 帳號，即可透過個人 Google Drive 隱藏空間自動雙向同步全部資料與照片。
            </p>
          </div>
        </button>

        <a
          href="https://hkidolevent.vercel.app/"
          target="_blank"
          rel="noreferrer"
          className="w-full p-3.5 rounded-2xl bg-pink-500/8 dark:bg-pink-500/12 border border-pink-500/25 hover:border-pink-500/45 transition flex items-center justify-between gap-3"
        >
          <div className="space-y-0.5">
            <div className="font-bold text-sm flex items-center gap-1.5">
              <CalendarRange className="w-4 h-4 accent-text" /> 相關推薦 App：HK地下偶像時間表
            </div>
            <p className="text-xs text-slate-500">
              查詢香港地下偶像 Live 活動、演出時間表與場地資訊（hkidolevent.vercel.app）
            </p>
          </div>
          <ExternalLink className="w-4 h-4 accent-text shrink-0" />
        </a>

        <div className="pt-1 flex justify-end">
          <button
            type="button"
            onClick={onShowWelcomeAgain}
            className="text-xs font-semibold text-slate-400 hover:text-slate-600 dark:hover:text-slate-200"
          >
            重新顯示首次安裝推薦通知
          </button>
        </div>
      </section>
    </div>
  );
};
