import React, { useEffect, useMemo, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight, Download, Share2, Edit3, Plus, Minus, Play, Pause, RotateCcw, Film } from 'lucide-react';
import {
  ChekiAppData,
  ChekiRecordItem,
  MemberItem,
  budgetForMonth,
  dateStrToEpochDay,
  effectiveTotalCost,
  epochDayToYearMonth,
  formatMoney,
  formatNumber,
  getOshiColor,
  rgbCss,
} from '../types';
import { Avatar } from '../components/Avatar';
import {
  ShareCardOptions,
  ShareRankRow,
  ShareTemplate,
  getShareCardHeight,
  getShareCardTotalPages,
  renderShareCardCanvas,
} from '../shareCard';
import { triggerDownload } from '../backup';
import {
  RACE_CANVAS_HEIGHT,
  RACE_CANVAS_WIDTH,
  buildBarChartRaceData,
  drawBarChartRaceFrame,
  preloadRaceAvatars,
  recordBarChartRaceVideo,
} from '../barChartRace';

type PeriodMode = 'all' | 'year' | 'month';
type TallyMode = 'member' | 'group' | 'category';

interface RankItem {
  key: string;
  rank: number;
  title: string;
  subtitle: string;
  count: number;
  totalCost: number;
  percentage: number;
  colorCss: string;
  repMember: MemberItem | null;
}

function buildRankings(
  records: ChekiRecordItem[],
  tallyMode: TallyMode,
  mergeSame: boolean,
  data: ChekiAppData,
  totalCount: number
): RankItem[] {
  if (!records.length) return [];
  const memberMap = new Map(data.members.map((m) => [m.id, m]));
  const groupMap = new Map(data.groups.map((g) => [g.id, g]));
  const catMap = new Map(data.categories.map((c) => [c.id, c]));
  const denom = Math.max(1, totalCount);

  if (tallyMode === 'member') {
    const grouped = new Map<string, ChekiRecordItem[]>();
    records.forEach((r) => {
      const m = memberMap.get(r.memberId);
      if (m?.isHidden) return;
      const key = mergeSame && m?.samePersonId != null ? `sp_${m.samePersonId}` : `m_${r.memberId}`;
      const list = grouped.get(key) ?? [];
      list.push(r);
      grouped.set(key, list);
    });
    return Array.from(grouped.entries())
      .map(([key, list]) => {
        const cnt = list.reduce((s, r) => s + r.count, 0);
        const cost = list.reduce((s, r) => s + effectiveTotalCost(data, r), 0);
        let rep: MemberItem | null = null;
        if (key.startsWith('sp_')) {
          const sid = Number(key.slice(3));
          const inGroup = data.members
            .filter((m) => m.samePersonId === sid && !m.isHidden)
            .sort((a, b) => a.samePersonOrder - b.samePersonOrder);
          rep = inGroup[0] ?? memberMap.get(list[0].memberId) ?? null;
        } else {
          rep = memberMap.get(list[0].memberId) ?? null;
        }
        return {
          key,
          rank: 0,
          title: rep?.name ?? '未知成員',
          subtitle: rep?.groupId != null ? groupMap.get(rep.groupId)?.name ?? '' : '',
          count: cnt,
          totalCost: cost,
          percentage: (cnt * 100) / denom,
          colorCss: rgbCss(rep),
          repMember: rep,
        };
      })
      .sort((a, b) => b.count - a.count)
      .map((item, i) => ({ ...item, rank: i + 1 }));
  }

  if (tallyMode === 'group') {
    const grouped = new Map<number, ChekiRecordItem[]>();
    records.forEach((r) => {
      const m = memberMap.get(r.memberId);
      if (m?.isHidden) return;
      const gid = m?.groupId ?? -1;
      const list = grouped.get(gid) ?? [];
      list.push(r);
      grouped.set(gid, list);
    });
    return Array.from(grouped.entries())
      .map(([gid, list]) => {
        const cnt = list.reduce((s, r) => s + r.count, 0);
        const cost = list.reduce((s, r) => s + effectiveTotalCost(data, r), 0);
        const countByM = new Map<number, number>();
        list.forEach((r) => countByM.set(r.memberId, (countByM.get(r.memberId) ?? 0) + r.count));
        let topId = list[0].memberId;
        let topV = -1;
        countByM.forEach((v, k) => {
          if (v > topV) {
            topV = v;
            topId = k;
          }
        });
        const topM = memberMap.get(topId) ?? null;
        return {
          key: `g_${gid}`,
          rank: 0,
          title: gid > 0 ? groupMap.get(gid)?.name ?? '未知團體' : '未分組',
          subtitle: `${new Set(list.map((r) => r.memberId)).size} 位成員`,
          count: cnt,
          totalCost: cost,
          percentage: (cnt * 100) / denom,
          colorCss: rgbCss(topM),
          repMember: topM,
        };
      })
      .sort((a, b) => b.count - a.count)
      .map((item, i) => ({ ...item, rank: i + 1 }));
  }

  const palette = ['#EC4899', '#0EA5E9', '#8B5CF6', '#10B981', '#F59E0B'];
  const grouped = new Map<number, ChekiRecordItem[]>();
  records.forEach((r) => {
    const cid = r.categoryId ?? -1;
    const list = grouped.get(cid) ?? [];
    list.push(r);
    grouped.set(cid, list);
  });
  return Array.from(grouped.entries())
    .map(([cid, list], idx) => {
      const cnt = list.reduce((s, r) => s + r.count, 0);
      const cost = list.reduce((s, r) => s + effectiveTotalCost(data, r), 0);
      return {
        key: `c_${cid}`,
        rank: 0,
        title: cid > 0 ? catMap.get(cid)?.name ?? '未分類' : '未分類',
        subtitle: `${list.length} 筆紀錄`,
        count: cnt,
        totalCost: cost,
        percentage: (cnt * 100) / denom,
        colorCss: palette[idx % palette.length],
        repMember: null,
      };
    })
    .sort((a, b) => b.count - a.count)
    .map((item, i) => ({ ...item, rank: i + 1 }));
}

export const StatsView: React.FC<{
  data: ChekiAppData;
  imageUrls: Record<string, string>;
  onUpdateSettings: (patch: Partial<ChekiAppData['settings']>) => void;
  onSetMonthBudget: (yearMonth: string, amount: number) => void;
  onNotify: (msg: string) => void;
}> = ({ data, imageUrls, onUpdateSettings, onSetMonthBudget, onNotify }) => {
  const now = new Date();
  const [subTab, setSubTab] = useState<'ranking' | 'budget' | 'share'>('ranking');
  const [periodMode, setPeriodMode] = useState<PeriodMode>('month');
  const [year, setYear] = useState(now.getFullYear());
  const [month, setMonth] = useState(now.getMonth() + 1);
  const [tallyMode, setTallyMode] = useState<TallyMode>('member');

  // Share Card state
  const [template, setTemplate] = useState<ShareTemplate>('ranking');
  const [showGroupName, setShowGroupName] = useState(true);
  const [showCount, setShowCount] = useState(true);
  const [showPercentage, setShowPercentage] = useState(true);
  const [showCost, setShowCost] = useState(false);
  const [darkCard, setDarkCard] = useState(false);
  const [showAllInOneCard, setShowAllInOneCard] = useState(true);
  const [maxLongCardItems, setMaxLongCardItems] = useState(0); // 0 = 全部
  const [pageIndex, setPageIndex] = useState(0);
  const [previewDataUrl, setPreviewDataUrl] = useState<string | null>(null);
  const [lastCanvas, setLastCanvas] = useState<HTMLCanvasElement | null>(null);

  // Bar Chart Race state
  const [raceTopN, setRaceTopN] = useState(12);
  const [raceDurationSec, setRaceDurationSec] = useState(10);
  const [raceProgress, setRaceProgress] = useState(1);
  const [racePlaying, setRacePlaying] = useState(false);
  const [isExportingVideo, setIsExportingVideo] = useState(false);
  const [videoExportProgress, setVideoExportProgress] = useState(0);
  const [raceAvatars, setRaceAvatars] = useState<Record<string, HTMLImageElement | null>>({});
  const raceCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const raceProgressRef = useRef(raceProgress);
  raceProgressRef.current = raceProgress;

  const mergeSame = data.settings.mergeSamePerson;
  const selectedYm = `${year}-${String(month).padStart(2, '0')}`;

  const { filteredRecords, filteredExpenses } = useMemo(() => {
    if (periodMode === 'all') {
      return { filteredRecords: data.records, filteredExpenses: data.dailyExpenses };
    }
    if (periodMode === 'year') {
      const s = dateStrToEpochDay(`${year}-01-01`);
      const e = dateStrToEpochDay(`${year}-12-31`);
      return {
        filteredRecords: data.records.filter((r) => r.dateEpochDay >= s && r.dateEpochDay <= e),
        filteredExpenses: data.dailyExpenses.filter((x) => x.dateEpochDay >= s && x.dateEpochDay <= e),
      };
    }
    return {
      filteredRecords: data.records.filter((r) => epochDayToYearMonth(r.dateEpochDay) === selectedYm),
      filteredExpenses: data.dailyExpenses.filter((x) => epochDayToYearMonth(x.dateEpochDay) === selectedYm),
    };
  }, [data.records, data.dailyExpenses, periodMode, year, selectedYm]);

  const periodLabel =
    periodMode === 'all' ? '全期間統計' : periodMode === 'year' ? `${year}年 統計` : `${year}年 ${month}月`;

  const memberMap = useMemo(() => new Map(data.members.map((m) => [m.id, m])), [data.members]);
  const totalCount = filteredRecords.reduce((s, r) => s + r.count, 0);
  const chekiCost = filteredRecords.reduce((s, r) => s + effectiveTotalCost(data, r), 0);
  const otherCost = filteredExpenses.reduce((s, e) => s + e.amount, 0);
  const totalCost = chekiCost + otherCost;
  const activeDays = useMemo(() => {
    const days = new Set<number>();
    filteredRecords.forEach((r) => {
      const m = memberMap.get(r.memberId);
      if (r.count > 0 && r.dateEpochDay > 0 && m && !m.isHidden) {
        days.add(r.dateEpochDay);
      }
    });
    return days.size;
  }, [filteredRecords, memberMap]);

  const rankingRows = useMemo(
    () => buildRankings(filteredRecords, tallyMode, mergeSame, data, totalCount),
    [filteredRecords, tallyMode, mergeSame, data, totalCount]
  );

  const memberRanking = useMemo(
    () => buildRankings(filteredRecords, 'member', mergeSame, data, totalCount),
    [filteredRecords, mergeSame, data, totalCount]
  );

  // Target month budget analytics
  const targetYm = periodMode === 'month' ? selectedYm : `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`;
  const [tY, tM] = targetYm.split('-').map(Number);
  const targetMonthCost = useMemo(() => {
    const c1 = data.records
      .filter((r) => epochDayToYearMonth(r.dateEpochDay) === targetYm)
      .reduce((s, r) => s + effectiveTotalCost(data, r), 0);
    const c2 = data.dailyExpenses
      .filter((e) => epochDayToYearMonth(e.dateEpochDay) === targetYm)
      .reduce((s, e) => s + e.amount, 0);
    return c1 + c2;
  }, [data, targetYm]);
  const targetMonthBudget = budgetForMonth(data, targetYm);
  const budgetRatio = targetMonthBudget > 0 ? targetMonthCost / targetMonthBudget : 0;

  const last6Months = useMemo(() => {
    const arr: Array<{ ym: string; label: string; cost: number; count: number }> = [];
    for (let offset = 5; offset >= 0; offset--) {
      const d = new Date(Date.UTC(tY, tM - 1 - offset, 1));
      const ym = `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
      const recs = data.records.filter((r) => epochDayToYearMonth(r.dateEpochDay) === ym);
      const exps = data.dailyExpenses.filter((e) => epochDayToYearMonth(e.dateEpochDay) === ym);
      arr.push({
        ym,
        label: `${d.getUTCMonth() + 1}月`,
        cost: recs.reduce((s, r) => s + effectiveTotalCost(data, r), 0) + exps.reduce((s, e) => s + e.amount, 0),
        count: recs.reduce((s, r) => s + r.count, 0),
      });
    }
    return arr;
  }, [data, tY, tM]);

  const totalMemberCount = memberRanking.length;
  const effectiveMaxItems =
    maxLongCardItems <= 0 || maxLongCardItems >= totalMemberCount ? 0 : maxLongCardItems;
  const displayedCount = effectiveMaxItems === 0 ? totalMemberCount : effectiveMaxItems;
  const totalSharePages = useMemo(
    () =>
      getShareCardTotalPages({
        template,
        items: memberRanking as unknown as ShareRankRow[],
        showAllInOneCard,
      }),
    [template, memberRanking, showAllInOneCard]
  );

  useEffect(() => {
    if (pageIndex >= totalSharePages) setPageIndex(0);
  }, [totalSharePages, pageIndex, template]);

  const previewCardHeight = useMemo(
    () =>
      getShareCardHeight({
        template,
        items: memberRanking as unknown as ShareRankRow[],
        showAllInOneCard,
        maxLongCardItems: effectiveMaxItems,
      }),
    [template, memberRanking, showAllInOneCard, effectiveMaxItems]
  );

  const raceData = useMemo(() => {
    if (subTab !== 'share' || template !== 'bar_race') return null;
    return buildBarChartRaceData(filteredRecords, data, imageUrls, mergeSame, periodMode === 'month');
  }, [subTab, template, filteredRecords, data, imageUrls, mergeSame, periodMode]);

  useEffect(() => {
    if (!raceData) return;
    let cancelled = false;
    preloadRaceAvatars(raceData.members).then((map) => {
      if (!cancelled) setRaceAvatars(map);
    });
    return () => {
      cancelled = true;
    };
  }, [raceData]);

  // Auto-play when entering bar_race or changing period
  useEffect(() => {
    if (subTab === 'share' && template === 'bar_race' && raceData && raceData.keyframes.length > 0) {
      setRaceProgress(0);
      setRacePlaying(true);
    } else {
      setRacePlaying(false);
    }
  }, [subTab, template, raceData]);

  // Live 60fps animation loop for Bar Chart Race
  useEffect(() => {
    if (subTab !== 'share' || template !== 'bar_race' || !racePlaying || !raceData || raceData.keyframes.length === 0) {
      return;
    }
    let rafId = 0;
    let lastTime = performance.now();
    const totalMs = Math.max(3000, raceDurationSec * 1000);
    if (raceProgressRef.current >= 0.999) {
      raceProgressRef.current = 0;
      setRaceProgress(0);
    }
    const tick = (now: number) => {
      const dt = now - lastTime;
      lastTime = now;
      const nextP = Math.min(1, raceProgressRef.current + dt / totalMs);
      raceProgressRef.current = nextP;
      setRaceProgress(nextP);
      if (nextP < 1) {
        rafId = requestAnimationFrame(tick);
      } else {
        setRacePlaying(false);
      }
    };
    rafId = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(rafId);
  }, [subTab, template, racePlaying, raceDurationSec, raceData]);

  // Draw current Bar Chart Race frame onto canvas
  useEffect(() => {
    if (subTab !== 'share' || template !== 'bar_race' || !raceData) return;
    const canvas = raceCanvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    drawBarChartRaceFrame(
      ctx,
      RACE_CANVAS_WIDTH,
      RACE_CANVAS_HEIGHT,
      raceData,
      raceAvatars,
      raceProgress,
      raceTopN,
      darkCard,
      getOshiColor(data.settings.themeColor)
    );
  }, [subTab, template, raceData, raceAvatars, raceProgress, raceTopN, darkCard, data.settings.themeColor]);

  // Live render SNS share card when on share tab (static templates)
  useEffect(() => {
    if (subTab !== 'share' || template === 'bar_race') return;
    let cancelled = false;
    const shareItems: ShareRankRow[] = memberRanking.map((r) => ({
      rank: r.rank,
      name: r.title,
      groupName: r.subtitle,
      count: r.count,
      totalCost: r.totalCost,
      percentage: r.percentage,
      colorCss: r.colorCss,
      imageUrl: r.repMember?.imageName ? imageUrls[r.repMember.imageName] ?? null : null,
    }));
    const opts: ShareCardOptions = {
      template,
      title: '推し活 Cheki 排行',
      periodLabel,
      totalCount,
      totalCost,
      activeDays,
      currencySymbol: data.settings.currencySymbol,
      showGroupName,
      showCount,
      showPercentage,
      showCost,
      darkBackground: darkCard,
      accent: getOshiColor(data.settings.themeColor),
      items: shareItems,
      showAllInOneCard,
      maxLongCardItems: effectiveMaxItems,
      pageIndex: Math.min(pageIndex, Math.max(0, totalSharePages - 1)),
    };
    renderShareCardCanvas(opts).then((canvas) => {
      if (cancelled) return;
      setLastCanvas(canvas);
      setPreviewDataUrl(canvas.toDataURL('image/png'));
    });
    return () => {
      cancelled = true;
    };
  }, [
    subTab,
    template,
    periodLabel,
    totalCount,
    totalCost,
    activeDays,
    showGroupName,
    showCount,
    showPercentage,
    showCost,
    darkCard,
    showAllInOneCard,
    effectiveMaxItems,
    pageIndex,
    totalSharePages,
    data.settings.themeColor,
    data.settings.currencySymbol,
    memberRanking,
    imageUrls,
  ]);

  const handleDownloadCard = () => {
    if (!lastCanvas) return;
    lastCanvas.toBlob((blob) => {
      if (blob) {
        triggerDownload(blob, `Chekmilog_${Date.now()}.png`);
        onNotify('已下載高解析 SNS 分享圖卡！');
      }
    }, 'image/png');
  };

  const handleShareCard = async () => {
    if (!lastCanvas) return;
    const blob: Blob | null = await new Promise((res) => lastCanvas.toBlob(res, 'image/png'));
    if (!blob) return;
    const file = new File([blob], 'cheki_card.png', { type: 'image/png' });
    if (navigator.share && navigator.canShare?.({ files: [file] })) {
      try {
        await navigator.share({ files: [file], title: '成果分享' });
        return;
      } catch (err: any) {
        if (err?.name === 'AbortError') return;
      }
    }
    handleDownloadCard();
  };

  const handleExportRaceVideo = async (share: boolean) => {
    if (!raceData || raceData.keyframes.length === 0 || isExportingVideo) return;
    setRacePlaying(false);
    setIsExportingVideo(true);
    setVideoExportProgress(0);
    try {
      const { blob, ext, mimeType } = await recordBarChartRaceVideo(
        raceData,
        raceAvatars,
        raceTopN,
        darkCard,
        getOshiColor(data.settings.themeColor),
        raceDurationSec,
        (p) => setVideoExportProgress(p)
      );
      const filename = `cheki_race_${Date.now()}.${ext}`;
      if (share) {
        const file = new File([blob], filename, { type: mimeType });
        if (navigator.share && navigator.canShare?.({ files: [file] })) {
          try {
            await navigator.share({ files: [file], title: '動態跑分表' });
            return;
          } catch (err: any) {
            if (err?.name === 'AbortError') return;
          }
        }
        triggerDownload(blob, filename);
        onNotify(`已下載動態跑分表影片 (.${ext})，可直接從相簿／檔案分享！`);
      } else {
        triggerDownload(blob, filename);
        onNotify(`已下載動態跑分表影片 (.${ext})！`);
      }
    } catch (err: any) {
      onNotify(`影片匯出失敗：${err?.message ?? '瀏覽器不支援錄製'}`);
    } finally {
      setIsExportingVideo(false);
    }
  };

  const shiftMonth = (delta: number) => {
    const d = new Date(Date.UTC(year, month - 1 + delta, 1));
    setYear(d.getUTCFullYear());
    setMonth(d.getUTCMonth() + 1);
  };

  return (
    <div className="space-y-4 pb-24">
      {/* Sub-tabs */}
      <div className="grid grid-cols-3 p-1 rounded-2xl bg-slate-200/70 dark:bg-slate-800/70">
        {(
          [
            ['ranking', '排行統計'],
            ['budget', '花費預算'],
            ['share', 'SNS 分享卡'],
          ] as const
        ).map(([k, lbl]) => (
          <button
            key={k}
            onClick={() => setSubTab(k)}
            className={`py-2 rounded-xl text-xs sm:text-sm font-bold transition ${
              subTab === k ? 'bg-white dark:bg-[#181a24] shadow-xs accent-text' : 'text-slate-600 dark:text-slate-400'
            }`}
          >
            {lbl}
          </button>
        ))}
      </div>

      {/* Period Bar (Month first!) */}
      <div className="flex flex-wrap items-center gap-2">
        {(
          [
            ['month', '月份'],
            ['year', '年度'],
            ['all', '全期間'],
          ] as const
        ).map(([m, lbl]) => (
          <button
            key={m}
            onClick={() => setPeriodMode(m)}
            className={`px-3 py-1.5 rounded-xl text-xs font-bold ${
              periodMode === m
                ? 'accent-bg text-white'
                : 'bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800'
            }`}
          >
            {lbl}
          </button>
        ))}

        {periodMode === 'year' && (
          <div className="ml-auto inline-flex items-center gap-1 bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800 rounded-xl px-1">
            <button onClick={() => setYear((y) => y - 1)} className="p-1.5">
              <ChevronLeft className="w-4 h-4" />
            </button>
            <span className="text-sm font-bold px-2">{year}年</span>
            <button onClick={() => setYear((y) => y + 1)} className="p-1.5">
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>
        )}

        {periodMode === 'month' && (
          <div className="ml-auto inline-flex items-center gap-1 bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800 rounded-xl px-1">
            <button onClick={() => shiftMonth(-1)} className="p-1.5">
              <ChevronLeft className="w-4 h-4" />
            </button>
            <span className="text-sm font-bold px-2">
              {year}/{month}
            </span>
            <button onClick={() => shiftMonth(1)} className="p-1.5">
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>
        )}
      </div>

      {subTab === 'ranking' && (
        <div className="space-y-4">
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
            <div className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800">
              <div className="text-xs text-slate-500">總張數</div>
              <div className="text-xl font-black accent-text">{formatNumber(totalCount)} 張</div>
            </div>
            <div className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800">
              <div className="text-xs text-slate-500">參戰天數</div>
              <div className="text-xl font-black">{activeDays} 天</div>
            </div>
            <div className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800">
              <div className="text-xs text-slate-500">總人數</div>
              <div className="text-xl font-black">{formatNumber(memberRanking.length)} 人</div>
            </div>
            <div className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800">
              <div className="text-xs text-slate-500">總花費</div>
              <div className="text-xl font-black truncate">
                {formatMoney(totalCost, data.settings.currencySymbol)}
              </div>
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex gap-1.5">
              {(
                [
                  ['member', '依成員'],
                  ['group', '依團體'],
                  ['category', '依分類'],
                ] as const
              ).map(([m, lbl]) => (
                <button
                  key={m}
                  onClick={() => setTallyMode(m)}
                  className={`px-3 py-1.5 rounded-xl text-xs font-bold ${
                    tallyMode === m
                      ? 'accent-bg text-white'
                      : 'bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800'
                  }`}
                >
                  {lbl}
                </button>
              ))}
            </div>
            {tallyMode === 'member' && (
              <label className="inline-flex items-center gap-2 text-xs font-semibold cursor-pointer">
                <input
                  type="checkbox"
                  checked={mergeSame}
                  onChange={(e) => onUpdateSettings({ mergeSamePerson: e.target.checked })}
                  className="accent-pink-500 w-4 h-4"
                />
                合併同一人
              </label>
            )}
          </div>

          {rankingRows.length === 0 ? (
            <div className="text-center py-12 text-sm text-slate-500">此期間尚無紀錄</div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5">
              {rankingRows.map((row) => {
                const maxC = Math.max(1, rankingRows[0].count);
                return (
                  <div
                    key={row.key}
                    className="rounded-2xl p-3 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 flex items-center gap-3"
                  >
                    <div
                      className={`w-7 text-center text-base font-black ${
                        row.rank === 1
                          ? 'text-amber-500'
                          : row.rank === 2
                            ? 'text-slate-400'
                            : row.rank === 3
                              ? 'text-amber-700'
                              : 'text-slate-400'
                      }`}
                    >
                      {row.rank}
                    </div>
                    {row.repMember && (
                      <Avatar
                        member={row.repMember}
                        imageUrl={row.repMember.imageName ? imageUrls[row.repMember.imageName] : null}
                        size={44}
                      />
                    )}
                    <div className="flex-1 min-w-0 space-y-1">
                      <div className="flex items-baseline justify-between gap-2">
                        <div className="truncate">
                          <span className="font-bold text-sm">{row.title}</span>
                          {row.subtitle && <span className="text-xs text-slate-500 ml-1.5">{row.subtitle}</span>}
                        </div>
                        <span className="font-black text-sm accent-text shrink-0">{formatNumber(row.count)} 張</span>
                      </div>
                      <div className="w-full h-1.5 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden">
                        <div
                          className="h-full rounded-full"
                          style={{ width: `${Math.max(4, (row.count / maxC) * 100)}%`, backgroundColor: row.colorCss }}
                        />
                      </div>
                      <div className="flex justify-between text-[11px] text-slate-500">
                        <span>{row.percentage.toFixed(1)}%</span>
                        {row.totalCost > 0 && (
                          <span>{formatMoney(row.totalCost, data.settings.currencySymbol)}</span>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      {subTab === 'budget' && (
        <div className="space-y-4">
          {/* Monthly budget card */}
          <div className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="font-bold">
                {tY}年{tM}月 預算進度
              </h3>
              <button
                onClick={() => {
                  const v = prompt(`設定 ${tY}年${tM}月 預算 (${data.settings.currencySymbol})：`, String(targetMonthBudget));
                  if (v != null && !isNaN(Number(v))) onSetMonthBudget(targetYm, Math.max(0, Number(v)));
                }}
                className="inline-flex items-center gap-1 text-xs font-bold accent-text"
              >
                <Edit3 className="w-3.5 h-3.5" /> 調整預算
              </button>
            </div>
            <div className="flex items-baseline justify-between">
              <span className={`text-3xl font-black ${budgetRatio >= 1 ? 'text-rose-500' : 'accent-text'}`}>
                {formatMoney(targetMonthCost, data.settings.currencySymbol)}
              </span>
              <span className="text-sm text-slate-500">
                / {formatMoney(targetMonthBudget, data.settings.currencySymbol)}
              </span>
            </div>
            <div className="w-full h-2.5 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden">
              <div
                className={`h-full rounded-full ${
                  budgetRatio >= 1 ? 'bg-rose-500' : budgetRatio >= 0.85 ? 'bg-amber-500' : 'accent-bg'
                }`}
                style={{ width: `${Math.min(100, budgetRatio * 100)}%` }}
              />
            </div>
            <div className={`text-xs ${targetMonthBudget - targetMonthCost < 0 ? 'text-rose-500 font-bold' : 'text-slate-500'}`}>
              {targetMonthBudget >= targetMonthCost
                ? `剩餘額度 ${formatMoney(targetMonthBudget - targetMonthCost, data.settings.currencySymbol)}（已使用 ${Math.round(
                    budgetRatio * 100
                  )}%）`
                : `已超出預算 ${formatMoney(targetMonthCost - targetMonthBudget, data.settings.currencySymbol)}！`}
            </div>
          </div>

          <div className="grid grid-cols-3 gap-2.5">
            <div className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800">
              <div className="text-xs text-slate-500">Cheki 花費</div>
              <div className="text-lg font-extrabold">{formatMoney(chekiCost, data.settings.currencySymbol)}</div>
            </div>
            <div className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800">
              <div className="text-xs text-slate-500">門票/Drink等</div>
              <div className="text-lg font-extrabold text-amber-500">
                {formatMoney(otherCost, data.settings.currencySymbol)}
              </div>
            </div>
            <div className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800">
              <div className="text-xs text-slate-500">平均單張</div>
              <div className="text-lg font-extrabold">
                {formatMoney(totalCount > 0 ? Math.round(chekiCost / totalCount) : 0, data.settings.currencySymbol)}
              </div>
            </div>
          </div>

          {/* 6-Month Bar Chart */}
          <div className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-4">
            <h3 className="font-bold">近 6 個月花費趨勢</h3>
            <div className="h-44 flex items-end gap-3 pt-4">
              {last6Months.map((item) => {
                const maxV = Math.max(1, targetMonthBudget, ...last6Months.map((x) => x.cost));
                const hPct = Math.max(4, (item.cost / maxV) * 100);
                const over = targetMonthBudget > 0 && item.cost > targetMonthBudget;
                return (
                  <div key={item.ym} className="flex-1 flex flex-col items-center gap-1.5 h-full justify-end">
                    <div className="text-[11px] font-semibold text-slate-500">
                      {item.cost >= 1000 ? `${(item.cost / 1000).toFixed(1)}k` : item.cost}
                    </div>
                    <div className="w-full max-w-[44px] flex-1 flex items-end bg-slate-100 dark:bg-slate-800 rounded-xl overflow-hidden">
                      <div
                        className={`w-full rounded-xl transition-all ${over ? 'bg-rose-500' : 'accent-bg'}`}
                        style={{ height: `${hPct}%` }}
                      />
                    </div>
                    <div className="text-xs font-bold">{item.label}</div>
                    <div className="text-[10px] accent-text font-semibold">{item.count}張</div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {subTab === 'share' && (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
          <div className="lg:col-span-6 space-y-3">
            <div className="flex flex-wrap gap-2">
              {(
                [
                  ['ranking', '排行清單卡'],
                  ['bar_race', '動態跑分表'],
                  ['photo_grid', '拍立得九宮格'],
                  ['report', '成果摘要報表'],
                ] as const
              ).map(([t, lbl]) => (
                <button
                  key={t}
                  onClick={() => setTemplate(t)}
                  className={`px-3.5 py-2 rounded-xl text-xs font-bold ${
                    template === t
                      ? 'accent-bg text-white'
                      : 'bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800'
                  }`}
                >
                  {lbl}
                </button>
              ))}
            </div>

            {template === 'bar_race' ? (
              <div className="space-y-3">
                <div
                  className="relative rounded-3xl overflow-hidden bg-slate-200 dark:bg-slate-800 shadow-lg max-w-md mx-auto"
                  style={{ aspectRatio: `${RACE_CANVAS_WIDTH} / ${RACE_CANVAS_HEIGHT}` }}
                >
                  <canvas
                    ref={raceCanvasRef}
                    width={RACE_CANVAS_WIDTH}
                    height={RACE_CANVAS_HEIGHT}
                    className="w-full h-full block"
                  />
                  {!racePlaying && !isExportingVideo && (raceData?.keyframes.length ?? 0) > 0 && (
                    <button
                      type="button"
                      onClick={() => {
                        if (raceProgress >= 0.99) setRaceProgress(0);
                        setRacePlaying(true);
                      }}
                      className="absolute inset-0 flex items-center justify-center bg-black/15 hover:bg-black/25 transition"
                    >
                      <span className="w-14 h-14 rounded-full bg-black/60 text-white flex items-center justify-center shadow-lg">
                        {raceProgress >= 0.99 ? <RotateCcw className="w-6 h-6" /> : <Play className="w-7 h-7 ml-0.5" />}
                      </span>
                    </button>
                  )}
                </div>

                {/* Playback bar */}
                <div className="max-w-md mx-auto rounded-2xl px-3 py-2 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 flex items-center gap-2.5">
                  <button
                    type="button"
                    onClick={() => {
                      if (racePlaying) {
                        setRacePlaying(false);
                      } else {
                        if (raceProgress >= 0.99) setRaceProgress(0);
                        setRacePlaying(true);
                      }
                    }}
                    className="p-1.5 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800"
                  >
                    {racePlaying ? <Pause className="w-4 h-4" /> : <Play className="w-4 h-4" />}
                  </button>
                  <input
                    type="range"
                    min={0}
                    max={1}
                    step={0.002}
                    value={raceProgress}
                    onChange={(e) => {
                      setRacePlaying(false);
                      setRaceProgress(Number(e.target.value));
                    }}
                    className="flex-1 accent-pink-500"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      setRaceProgress(0);
                      setRacePlaying(true);
                    }}
                    className="p-1.5 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800"
                    title="重播"
                  >
                    <RotateCcw className="w-4 h-4" />
                  </button>
                </div>
              </div>
            ) : (
              <>
                {totalSharePages > 1 && (
                  <div className="flex items-center justify-between px-3 py-2 rounded-2xl bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 text-xs font-bold">
                    <button
                      type="button"
                      disabled={pageIndex === 0}
                      onClick={() => setPageIndex((p) => Math.max(0, p - 1))}
                      className="px-2.5 py-1 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800 disabled:opacity-35"
                    >
                      ◀ 上一頁
                    </button>
                    <span>
                      第 {pageIndex + 1} / {totalSharePages} 頁（共 {totalMemberCount} 位）
                    </span>
                    <button
                      type="button"
                      disabled={pageIndex >= totalSharePages - 1}
                      onClick={() => setPageIndex((p) => Math.min(totalSharePages - 1, p + 1))}
                      className="px-2.5 py-1 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800 disabled:opacity-35"
                    >
                      下一頁 ▶
                    </button>
                  </div>
                )}

                <div
                  className="rounded-3xl overflow-hidden bg-slate-200 dark:bg-slate-800 shadow-lg max-w-md mx-auto"
                  style={{ aspectRatio: `1080 / ${previewCardHeight}` }}
                >
                  {previewDataUrl && (
                    <img src={previewDataUrl} alt="SNS 分享圖卡預覽" className="w-full h-full object-contain" />
                  )}
                </div>
              </>
            )}
          </div>

          <div className="lg:col-span-6 space-y-4">
            {template === 'bar_race' ? (
              <>
                {isExportingVideo && (
                  <div className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-2">
                    <div className="flex items-center justify-between text-xs font-bold accent-text">
                      <span>正在錄製動態跑分表影片...</span>
                      <span>{Math.round(videoExportProgress * 100)}%</span>
                    </div>
                    <div className="w-full h-2 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden">
                      <div
                        className="h-full rounded-full accent-bg transition-all"
                        style={{ width: `${Math.round(videoExportProgress * 100)}%` }}
                      />
                    </div>
                  </div>
                )}

                <div className="flex gap-2.5">
                  <button
                    disabled={isExportingVideo || (raceData?.keyframes.length ?? 0) === 0}
                    onClick={() => handleExportRaceVideo(false)}
                    className="flex-1 py-3 rounded-2xl accent-bg text-white font-bold text-sm inline-flex items-center justify-center gap-2 disabled:opacity-45"
                  >
                    <Film className="w-4 h-4" /> 下載影片
                  </button>
                  <button
                    disabled={isExportingVideo || (raceData?.keyframes.length ?? 0) === 0}
                    onClick={() => handleExportRaceVideo(true)}
                    className="flex-1 py-3 rounded-2xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-700 font-bold text-sm inline-flex items-center justify-center gap-2 disabled:opacity-45"
                  >
                    <Share2 className="w-4 h-4" /> 分享影片
                  </button>
                </div>

                <div className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-4">
                  <h3 className="font-bold text-sm">動態跑分表設定</h3>

                  <div className="space-y-1.5">
                    <div className="text-xs font-semibold text-slate-500">顯示名次數量</div>
                    <div className="flex flex-wrap gap-1.5">
                      {[8, 10, 12, 15].map((n) => (
                        <button
                          key={n}
                          type="button"
                          onClick={() => setRaceTopN(n)}
                          className={`px-3 py-1.5 rounded-xl text-xs font-bold ${
                            raceTopN === n
                              ? 'accent-bg text-white'
                              : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                          }`}
                        >
                          前 {n} 名
                        </button>
                      ))}
                    </div>
                  </div>

                  <div className="space-y-1.5">
                    <div className="text-xs font-semibold text-slate-500">動畫播放速度</div>
                    <div className="flex flex-wrap gap-1.5">
                      {(
                        [
                          [14, '慢 (14秒)'],
                          [10, '標準 (10秒)'],
                          [6, '快 (6秒)'],
                        ] as const
                      ).map(([sec, lbl]) => (
                        <button
                          key={sec}
                          type="button"
                          onClick={() => setRaceDurationSec(sec)}
                          className={`px-3 py-1.5 rounded-xl text-xs font-bold ${
                            raceDurationSec === sec
                              ? 'accent-bg text-white'
                              : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                          }`}
                        >
                          {lbl}
                        </button>
                      ))}
                    </div>
                  </div>

                  <label className="flex items-center justify-between py-1 cursor-pointer text-sm">
                    <span>深色背景風格</span>
                    <input
                      type="checkbox"
                      checked={darkCard}
                      onChange={(e) => setDarkCard(e.target.checked)}
                      className="w-5 h-5 accent-pink-500"
                    />
                  </label>
                </div>
              </>
            ) : (
              <>
                <div className="flex gap-2.5">
                  <button
                    onClick={handleDownloadCard}
                    className="flex-1 py-3 rounded-2xl accent-bg text-white font-bold text-sm inline-flex items-center justify-center gap-2"
                  >
                    <Download className="w-4 h-4" /> 下載高解析 PNG
                  </button>
                  <button
                    onClick={handleShareCard}
                    className="flex-1 py-3 rounded-2xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-700 font-bold text-sm inline-flex items-center justify-center gap-2"
                  >
                    <Share2 className="w-4 h-4" /> 分享圖卡
                  </button>
                </div>

                <div className="rounded-3xl p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3">
                  <h3 className="font-bold text-sm">圖卡顯示項目</h3>

                  {template === 'ranking' && totalMemberCount > 0 && (
                    <div className="space-y-2.5 pb-2 border-b border-slate-100 dark:border-slate-800">
                      <label className="flex items-center justify-between py-1 cursor-pointer text-sm">
                        <span>單張長圖模式（關閉則每 8 位自動分頁）</span>
                        <input
                          type="checkbox"
                          checked={showAllInOneCard}
                          onChange={(e) => setShowAllInOneCard(e.target.checked)}
                          className="w-5 h-5 accent-pink-500"
                        />
                      </label>

                      {showAllInOneCard && (
                        <div className="space-y-2 pt-1">
                          <div className="flex items-center justify-between">
                            <span className="text-sm font-medium">顯示成員數量</span>
                            <div className="inline-flex items-center gap-2">
                              <button
                                type="button"
                                disabled={displayedCount <= 1}
                                onClick={() => {
                                  const cur = effectiveMaxItems === 0 ? totalMemberCount : effectiveMaxItems;
                                  if (cur > 1) setMaxLongCardItems(cur - 1);
                                }}
                                className="w-7 h-7 rounded-lg bg-slate-100 dark:bg-slate-800 flex items-center justify-center disabled:opacity-35"
                              >
                                <Minus className="w-3.5 h-3.5" />
                              </button>
                              <span className="text-xs font-extrabold accent-text min-w-[4.5rem] text-center">
                                {effectiveMaxItems === 0 ? `全部 (${totalMemberCount})` : `${displayedCount} 位`}
                              </span>
                              <button
                                type="button"
                                disabled={effectiveMaxItems === 0 || displayedCount >= totalMemberCount}
                                onClick={() => {
                                  const cur = effectiveMaxItems === 0 ? totalMemberCount : effectiveMaxItems;
                                  if (cur < totalMemberCount) {
                                    setMaxLongCardItems(cur + 1 >= totalMemberCount ? 0 : cur + 1);
                                  }
                                }}
                                className="w-7 h-7 rounded-lg bg-slate-100 dark:bg-slate-800 flex items-center justify-center disabled:opacity-35"
                              >
                                <Plus className="w-3.5 h-3.5" />
                              </button>
                            </div>
                          </div>
                          <div className="flex flex-wrap gap-1.5">
                            {[5, 10, 15, 20]
                              .filter((n) => n < totalMemberCount)
                              .map((n) => (
                                <button
                                  key={n}
                                  type="button"
                                  onClick={() => setMaxLongCardItems(n)}
                                  className={`px-2.5 py-1 rounded-xl text-xs font-bold ${
                                    effectiveMaxItems === n
                                      ? 'accent-bg text-white'
                                      : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                                  }`}
                                >
                                  Top {n}
                                </button>
                              ))}
                            <button
                              type="button"
                              onClick={() => setMaxLongCardItems(0)}
                              className={`px-2.5 py-1 rounded-xl text-xs font-bold ${
                                effectiveMaxItems === 0
                                  ? 'accent-bg text-white'
                                  : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                              }`}
                            >
                              全部 ({totalMemberCount})
                            </button>
                          </div>
                        </div>
                      )}
                    </div>
                  )}

                  {(
                    [
                      ['顯示團體名稱', showGroupName, setShowGroupName],
                      ['顯示拍攝張數', showCount, setShowCount],
                      ['顯示百分比', showPercentage, setShowPercentage],
                      ['顯示花費金額（公開分享可隱藏）', showCost, setShowCost],
                      ['深色背景風格', darkCard, setDarkCard],
                    ] as Array<[string, boolean, (v: boolean) => void]>
                  ).map(([lbl, checked, setter]) => (
                    <label key={lbl} className="flex items-center justify-between py-1 cursor-pointer text-sm">
                      <span>{lbl}</span>
                      <input
                        type="checkbox"
                        checked={checked}
                        onChange={(e) => setter(e.target.checked)}
                        className="w-5 h-5 accent-pink-500"
                      />
                    </label>
                  ))}
                </div>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
