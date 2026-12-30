import React, { useMemo, useRef, useState } from 'react';
import { ChevronLeft, ChevronRight, Plus, Ticket, Coffee, CalendarRange, ExternalLink } from 'lucide-react';
import {
  ChekiAppData,
  ChekiRecordItem,
  DailyExpenseItem,
  dateStrToEpochDay,
  effectiveTotalCost,
  effectiveUnitPrice,
  formatDateWithWeekday,
  formatMoney,
  formatNumber,
  todayEpochDay,
} from '../types';
import { Avatar } from '../components/Avatar';

export const CalendarView: React.FC<{
  data: ChekiAppData;
  imageUrls: Record<string, string>;
  onAddRecordForDay: (epochDay: number) => void;
  onEditRecord: (rec: ChekiRecordItem) => void;
  onAddExpenseForDay: (epochDay: number, title: string, amount: number) => void;
  onEditExpense: (exp: DailyExpenseItem) => void;
  onPhotoClick: (url: string) => void;
}> = ({
  data,
  imageUrls,
  onAddRecordForDay,
  onEditRecord,
  onAddExpenseForDay,
  onEditExpense,
  onPhotoClick,
}) => {
  const now = new Date();
  const [year, setYear] = useState(now.getFullYear());
  const [month, setMonth] = useState(now.getMonth() + 1); // 1..12
  const [selectedDay, setSelectedDay] = useState(todayEpochDay());
  const touchStartRef = useRef<{ x: number; y: number } | null>(null);

  const memberMap = useMemo(() => new Map(data.members.map((m) => [m.id, m])), [data.members]);
  const groupMap = useMemo(() => new Map(data.groups.map((g) => [g.id, g.name])), [data.groups]);
  const hallMap = useMemo(() => new Map(data.halls.map((h) => [h.id, h.name])), [data.halls]);

  const recordsByDay = useMemo(() => {
    const map = new Map<number, ChekiRecordItem[]>();
    data.records.forEach((r) => {
      const m = memberMap.get(r.memberId);
      if (r.count <= 0 || r.dateEpochDay <= 0 || !m || m.isHidden) return;
      const list = map.get(r.dateEpochDay) ?? [];
      list.push(r);
      map.set(r.dateEpochDay, list);
    });
    return map;
  }, [data.records, memberMap]);

  const expensesByDay = useMemo(() => {
    const map = new Map<number, DailyExpenseItem[]>();
    data.dailyExpenses.forEach((e) => {
      const list = map.get(e.dateEpochDay) ?? [];
      list.push(e);
      map.set(e.dateEpochDay, list);
    });
    return map;
  }, [data.dailyExpenses]);

  const firstOfMonth = new Date(Date.UTC(year, month - 1, 1));
  const startWeekday = firstOfMonth.getUTCDay(); // 0=Sun
  const daysInMonth = new Date(Date.UTC(year, month, 0)).getUTCDate();
  const monthStartDay = dateStrToEpochDay(`${year}-${String(month).padStart(2, '0')}-01`);
  const monthEndDay = monthStartDay + daysInMonth - 1;

  const monthRecords = data.records.filter((r) => r.dateEpochDay >= monthStartDay && r.dateEpochDay <= monthEndDay);
  const monthExpenses = data.dailyExpenses.filter((e) => e.dateEpochDay >= monthStartDay && e.dateEpochDay <= monthEndDay);
  const monthCount = monthRecords.reduce((s, r) => s + r.count, 0);
  const monthCost =
    monthRecords.reduce((s, r) => s + effectiveTotalCost(data, r), 0) +
    monthExpenses.reduce((s, e) => s + e.amount, 0);
  const monthDays = useMemo(() => {
    let cnt = 0;
    recordsByDay.forEach((_, day) => {
      if (day >= monthStartDay && day <= monthEndDay) cnt++;
    });
    return cnt;
  }, [recordsByDay, monthStartDay, monthEndDay]);

  const selectedRecords = useMemo(
    () => [...(recordsByDay.get(selectedDay) ?? [])].sort((a, b) => b.count - a.count || b.id - a.id),
    [recordsByDay, selectedDay]
  );
  const selectedExpenses = expensesByDay.get(selectedDay) ?? [];

  const shiftMonth = (delta: number) => {
    const d = new Date(Date.UTC(year, month - 1 + delta, 1));
    setYear(d.getUTCFullYear());
    setMonth(d.getUTCMonth() + 1);
  };

  const handleCalendarTouchStart = (e: React.TouchEvent) => {
    if (e.touches.length !== 1) return;
    touchStartRef.current = { x: e.touches[0].clientX, y: e.touches[0].clientY };
  };

  const handleCalendarTouchEnd = (e: React.TouchEvent) => {
    const start = touchStartRef.current;
    touchStartRef.current = null;
    if (!start || e.changedTouches.length !== 1) return;
    const dx = e.changedTouches[0].clientX - start.x;
    const dy = e.changedTouches[0].clientY - start.y;
    if (Math.abs(dx) > 48 && Math.abs(dx) > Math.abs(dy) * 1.2) {
      shiftMonth(dx < 0 ? 1 : -1);
    }
  };

  const today = todayEpochDay();
  const cells: Array<number | null> = [];
  for (let i = 0; i < startWeekday; i++) cells.push(null);
  for (let d = 1; d <= daysInMonth; d++) cells.push(monthStartDay + d - 1);
  while (cells.length % 7 !== 0) cells.push(null);

  return (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 pb-24">
      {/* Calendar Card (swipe left/right to switch month!) */}
      <div
        onTouchStart={handleCalendarTouchStart}
        onTouchEnd={handleCalendarTouchEnd}
        className="lg:col-span-7 rounded-3xl p-4 sm:p-5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-4 touch-pan-y"
      >
        <div className="flex items-center justify-between">
          <button
            onClick={() => shiftMonth(-1)}
            className="p-2 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            <ChevronLeft className="w-5 h-5" />
          </button>
          <div className="text-center">
            <div className="text-lg font-extrabold">
              {year}年 {month}月
            </div>
            <div className="text-xs font-semibold accent-text">
              {formatNumber(monthCount)} 張 · {monthDays} 天
              {monthCost > 0 ? ` · ${formatMoney(monthCost, data.settings.currencySymbol)}` : ''}
            </div>
          </div>
          <div className="flex items-center gap-1">
            <button
              onClick={() => {
                const t = new Date();
                setYear(t.getFullYear());
                setMonth(t.getMonth() + 1);
                setSelectedDay(todayEpochDay());
              }}
              className="px-2.5 py-1 rounded-xl text-xs font-bold accent-text hover:bg-slate-100 dark:hover:bg-slate-800"
            >
              今天
            </button>
            <button
              onClick={() => shiftMonth(1)}
              className="p-2 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800"
            >
              <ChevronRight className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Weekdays */}
        <div className="grid grid-cols-7 text-center text-xs font-bold">
          {['日', '一', '二', '三', '四', '五', '六'].map((wd, i) => (
            <div key={wd} className={i === 0 ? 'text-rose-500' : i === 6 ? 'text-blue-500' : 'text-slate-500'}>
              {wd}
            </div>
          ))}
        </div>

        {/* Days grid */}
        <div className="grid grid-cols-7 gap-1">
          {cells.map((epochDay, idx) => {
            if (epochDay == null) return <div key={`empty-${idx}`} className="h-16 sm:h-20" />;
            const dayNum = epochDay - monthStartDay + 1;
            const dayRecs = recordsByDay.get(epochDay) ?? [];
            const dayExps = expensesByDay.get(epochDay) ?? [];
            const sum = dayRecs.reduce((s, r) => s + r.count, 0);
            let topMember = null;
            if (dayRecs.length) {
              const countByM = new Map<number, number>();
              dayRecs.forEach((r) => countByM.set(r.memberId, (countByM.get(r.memberId) ?? 0) + r.count));
              let bestId = dayRecs[0].memberId;
              let bestVal = -1;
              countByM.forEach((v, k) => {
                if (v > bestVal) {
                  bestVal = v;
                  bestId = k;
                }
              });
              topMember = memberMap.get(bestId) ?? null;
            }
            const isSelected = epochDay === selectedDay;
            const isToday = epochDay === today;
            const col = idx % 7;

            return (
              <button
                key={epochDay}
                type="button"
                onClick={() => setSelectedDay(epochDay)}
                className={`h-16 sm:h-20 rounded-2xl p-1 flex flex-col items-center justify-start gap-0.5 border transition ${
                  isSelected
                    ? 'accent-border bg-pink-500/10'
                    : isToday
                      ? 'border-transparent bg-slate-100 dark:bg-slate-800/80'
                      : 'border-transparent hover:bg-slate-100/70 dark:hover:bg-slate-800/50'
                }`}
              >
                <div className="flex items-center gap-0.5">
                  <span
                    className={`text-[11px] font-bold ${
                      isSelected
                        ? 'accent-text'
                        : col === 0
                          ? 'text-rose-500'
                          : col === 6
                            ? 'text-blue-500'
                            : 'text-slate-700 dark:text-slate-200'
                    }`}
                  >
                    {dayNum}
                  </span>
                  {dayExps.length > 0 && <span className="w-1.5 h-1.5 rounded-full bg-amber-500" />}
                </div>
                {sum > 0 && (
                  <>
                    <Avatar
                      member={topMember}
                      imageUrl={topMember?.imageName ? imageUrls[topMember.imageName] : null}
                      size={26}
                      borderWidth={1.5}
                    />
                    <span className="text-[10px] font-extrabold accent-text leading-none">{sum}張</span>
                  </>
                )}
              </button>
            );
          })}
        </div>
      </div>

      {/* Selected Day Panel */}
      <div className="lg:col-span-5 space-y-3">
        <div className="rounded-3xl p-4 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="font-extrabold text-base">{formatDateWithWeekday(selectedDay)}</h3>
              {(selectedRecords.length > 0 || selectedExpenses.length > 0) && (
                <div className="text-xs font-semibold accent-text">
                  當日 {formatNumber(selectedRecords.reduce((s, r) => s + r.count, 0))} 張 ·{' '}
                  {formatMoney(
                    selectedRecords.reduce((s, r) => s + effectiveTotalCost(data, r), 0) +
                      selectedExpenses.reduce((s, e) => s + e.amount, 0),
                    data.settings.currencySymbol
                  )}
                </div>
              )}
            </div>
            <button
              onClick={() => onAddRecordForDay(selectedDay)}
              className="inline-flex items-center gap-1 px-3 py-2 rounded-xl accent-bg text-white text-xs font-bold"
            >
              <Plus className="w-4 h-4" /> 新增拍立得
            </button>
          </div>

          <div className="flex gap-2">
            <button
              onClick={() => onAddExpenseForDay(selectedDay, '門票', 0)}
              className="flex-1 inline-flex items-center justify-center gap-1.5 py-2 rounded-xl bg-amber-500/15 text-amber-600 dark:text-amber-400 text-xs font-bold hover:bg-amber-500/25"
            >
              <Ticket className="w-4 h-4" /> 記門票/過數
            </button>
            <button
              onClick={() => onAddExpenseForDay(selectedDay, 'Drink收費', 20)}
              className="flex-1 inline-flex items-center justify-center gap-1.5 py-2 rounded-xl bg-sky-500/15 text-sky-600 dark:text-sky-400 text-xs font-bold hover:bg-sky-500/25"
            >
              <Coffee className="w-4 h-4" /> Drink收費 ({data.settings.currencySymbol}20)
            </button>
          </div>
        </div>

        {/* HK地下偶像時間表 Shortcut */}
        <a
          href="https://hkidolevent.vercel.app/"
          target="_blank"
          rel="noreferrer"
          className="flex items-center gap-3 p-3.5 rounded-2xl bg-pink-500/8 dark:bg-pink-500/12 border border-pink-500/20 hover:border-pink-500/40 transition"
        >
          <div className="w-9 h-9 rounded-xl accent-bg/15 accent-text flex items-center justify-center shrink-0">
            <CalendarRange className="w-4 h-4" />
          </div>
          <div className="flex-1 min-w-0">
            <div className="text-xs font-extrabold">HK地下偶像時間表</div>
            <div className="text-[11px] text-slate-500 truncate">查看最新香港地下偶像 Live 活動與時間表</div>
          </div>
          <ExternalLink className="w-4 h-4 accent-text shrink-0" />
        </a>

        {selectedRecords.length === 0 && selectedExpenses.length === 0 ? (
          <div className="rounded-3xl p-8 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 text-center text-sm text-slate-500">
            這天還沒有紀錄
          </div>
        ) : (
          <div className="space-y-2.5">
            {selectedRecords.map((rec) => {
              const m = memberMap.get(rec.memberId);
              const gName = m?.groupId != null ? groupMap.get(m.groupId) : null;
              const hName = rec.hallId != null ? hallMap.get(rec.hallId) : null;
              const effCost = effectiveTotalCost(data, rec);
              const effUnit = effectiveUnitPrice(data, rec);
              return (
                <div
                  key={rec.id}
                  onClick={() => onEditRecord(rec)}
                  className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 cursor-pointer flex items-center gap-3"
                >
                  <Avatar member={m} imageUrl={m?.imageName ? imageUrls[m.imageName] : null} size={44} />
                  <div className="flex-1 min-w-0">
                    <div className="font-bold truncate">{m?.name ?? '未知成員'}</div>
                    <div className="text-xs text-slate-500 truncate">
                      {[gName, hName ? `@${hName}` : null, rec.memo || null].filter(Boolean).join(' · ')}
                    </div>
                  </div>
                  <div className="text-right shrink-0">
                    <div className="text-lg font-black accent-text">×{rec.count}</div>
                    <div className="text-[11px] text-slate-500">
                      {formatMoney(effCost, data.settings.currencySymbol)}
                      {rec.unitPrice > 0 ? ` (${data.settings.currencySymbol}${effUnit})` : ''}
                    </div>
                  </div>
                </div>
              );
            })}

            {selectedExpenses.map((exp) => (
              <div
                key={`cexp-${exp.id}`}
                onClick={() => onEditExpense(exp)}
                className="rounded-2xl p-3.5 bg-amber-50/70 dark:bg-amber-950/20 border border-amber-200/70 dark:border-amber-900/40 cursor-pointer space-y-2"
              >
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <Ticket className="w-4 h-4 text-amber-500" />
                    <span className="font-bold text-sm">{exp.title}</span>
                  </div>
                  <span className="font-extrabold text-amber-600 dark:text-amber-400">
                    {formatMoney(exp.amount, data.settings.currencySymbol)}
                  </span>
                </div>
                {exp.note && <div className="text-xs text-slate-500">{exp.note}</div>}
                {exp.receiptImageNames.length > 0 && (
                  <div className="flex gap-2">
                    {exp.receiptImageNames.map((rn) =>
                      imageUrls[rn] ? (
                        <img
                          key={rn}
                          src={imageUrls[rn]}
                          alt=""
                          onClick={(e) => {
                            e.stopPropagation();
                            onPhotoClick(imageUrls[rn]);
                          }}
                          className="w-12 h-12 rounded-xl object-cover"
                        />
                      ) : null
                    )}
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
};
