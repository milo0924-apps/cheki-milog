import React, { useEffect, useMemo, useState } from 'react';
import { Users, ChevronDown, Check, X, Upload, Ticket, Plus } from 'lucide-react';
import {
  ChekiAppData,
  ChekiRecordItem,
  DailyExpenseItem,
  budgetForMonth,
  effectiveTotalCost,
  effectiveUnitPrice,
  epochDayToYearMonth,
  formatDateWithWeekday,
  formatMoney,
  formatNumber,
  rgbCss,
  todayEpochDay,
} from '../types';
import { Avatar } from '../components/Avatar';

export const HomeView: React.FC<{
  data: ChekiAppData;
  imageUrls: Record<string, string>;
  onAddRecord: () => void;
  onEditRecord: (rec: ChekiRecordItem) => void;
  onAddExpense: () => void;
  onEditExpense: (exp: DailyExpenseItem) => void;
  onPhotoClick: (url: string) => void;
  onQuickImport: () => void;
}> = ({ data, imageUrls, onAddRecord, onEditRecord, onAddExpense, onEditExpense, onPhotoClick, onQuickImport }) => {
  const [selectedMemberId, setSelectedMemberId] = useState<number | null>(null);
  const [showMemberPicker, setShowMemberPicker] = useState(false);
  const [selectedCatId, setSelectedCatId] = useState<number | null>(null);

  const nowYm = epochDayToYearMonth(todayEpochDay());
  const [nowY, nowM] = nowYm.split('-').map(Number);

  const memberMap = useMemo(() => new Map(data.members.map((m) => [m.id, m])), [data.members]);
  const groupMap = useMemo(() => new Map(data.groups.map((g) => [g.id, g.name])), [data.groups]);
  const catMap = useMemo(() => new Map(data.categories.map((c) => [c.id, c.name])), [data.categories]);
  const eventMap = useMemo(() => new Map(data.events.map((e) => [e.id, e.name])), [data.events]);
  const hallMap = useMemo(() => new Map(data.halls.map((h) => [h.id, h.name])), [data.halls]);
  const photosByRecord = useMemo(() => {
    const map = new Map<number, string[]>();
    data.photos.forEach((p) => {
      const list = map.get(p.recordId) ?? [];
      list.push(p.imageName);
      map.set(p.recordId, list);
    });
    return map;
  }, [data.photos]);

  const monthRecords = useMemo(
    () => data.records.filter((r) => epochDayToYearMonth(r.dateEpochDay) === nowYm),
    [data.records, nowYm]
  );
  const monthExpenses = useMemo(
    () => data.dailyExpenses.filter((e) => epochDayToYearMonth(e.dateEpochDay) === nowYm),
    [data.dailyExpenses, nowYm]
  );
  const monthCount = monthRecords.reduce((s, r) => s + r.count, 0);
  const monthChekiCost = monthRecords.reduce((s, r) => s + effectiveTotalCost(data, r), 0);
  const monthOtherCost = monthExpenses.reduce((s, e) => s + e.amount, 0);
  const monthCost = monthChekiCost + monthOtherCost;
  const monthBudget = budgetForMonth(data, nowYm);
  const totalCount = data.records.reduce((s, r) => s + r.count, 0);
  const totalDays = useMemo(() => {
    const days = new Set<number>();
    data.records.forEach((r) => {
      const m = memberMap.get(r.memberId);
      if (r.count > 0 && r.dateEpochDay > 0 && m && !m.isHidden) {
        days.add(r.dateEpochDay);
      }
    });
    return days.size;
  }, [data.records, memberMap]);
  const visibleMembers = useMemo(() => data.members.filter((m) => !m.isHidden), [data.members]);
  const visibleMemberCount = visibleMembers.length;

  const countByMember = useMemo(() => {
    const map = new Map<number, number>();
    data.records.forEach((r) => map.set(r.memberId, (map.get(r.memberId) ?? 0) + r.count));
    return map;
  }, [data.records]);

  const sortedFilterMembers = useMemo(
    () =>
      [...visibleMembers].sort(
        (a, b) =>
          (countByMember.get(b.id) ?? 0) - (countByMember.get(a.id) ?? 0) ||
          a.sortOrder - b.sortOrder ||
          a.name.localeCompare(b.name)
      ),
    [visibleMembers, countByMember]
  );

  useEffect(() => {
    if (selectedMemberId != null) {
      const m = memberMap.get(selectedMemberId);
      if (!m || m.isHidden) setSelectedMemberId(null);
    }
  }, [selectedMemberId, memberMap]);

  const selectedMember = selectedMemberId != null ? memberMap.get(selectedMemberId) ?? null : null;

  const filteredRecords = useMemo(() => {
    return data.records.filter((r) => {
      const m = memberMap.get(r.memberId);
      if (m?.isHidden) return false;
      if (selectedMemberId != null && r.memberId !== selectedMemberId) return false;
      if (selectedCatId != null && r.categoryId !== selectedCatId) return false;
      return true;
    });
  }, [data.records, selectedMemberId, selectedCatId, memberMap]);

  const groupedDays = useMemo(() => {
    const daySet = new Set<number>();
    filteredRecords.forEach((r) => daySet.add(r.dateEpochDay));
    if (selectedMemberId == null && selectedCatId == null) {
      data.dailyExpenses.forEach((e) => daySet.add(e.dateEpochDay));
    }
    const recsByDay = new Map<number, ChekiRecordItem[]>();
    filteredRecords.forEach((r) => {
      const list = recsByDay.get(r.dateEpochDay) ?? [];
      list.push(r);
      recsByDay.set(r.dateEpochDay, list);
    });
    const expsByDay = new Map<number, DailyExpenseItem[]>();
    data.dailyExpenses.forEach((e) => {
      const list = expsByDay.get(e.dateEpochDay) ?? [];
      list.push(e);
      expsByDay.set(e.dateEpochDay, list);
    });

    return Array.from(daySet)
      .sort((a, b) => b - a)
      .map((day) => ({
        day,
        records: (recsByDay.get(day) ?? []).sort((a, b) => b.count - a.count || b.id - a.id),
        expenses: selectedMemberId == null && selectedCatId == null ? expsByDay.get(day) ?? [] : [],
      }));
  }, [filteredRecords, data.dailyExpenses, selectedMemberId, selectedCatId]);

  const budgetRatio = monthBudget > 0 ? monthCost / monthBudget : 0;

  return (
    <div className="space-y-4 pb-24">
      {/* Hero Summary Card */}
      <div className="accent-gradient rounded-3xl p-5 sm:p-6 text-white shadow-lg space-y-4">
        <div className="flex items-start justify-between gap-4">
          <div>
            <div className="text-xs sm:text-sm font-medium text-white/85">
              {nowY}年 {nowM}月 推し活總覽
            </div>
            <div className="text-3xl sm:text-4xl font-black tracking-tight mt-0.5">
              {formatNumber(monthCount)} 張
            </div>
          </div>
          <div className="text-right">
            <div className="text-sm font-bold">累計 {formatNumber(totalCount)} 張</div>
            <div className="text-xs text-white/85">
              共 {totalDays} 天參戰 · {visibleMemberCount} 位成員
            </div>
          </div>
        </div>

        {(monthBudget > 0 || monthCost > 0) && (
          <div className="space-y-1.5">
            <div className="flex items-center justify-between text-xs font-semibold">
              <span>
                本月總花費 {formatMoney(monthCost, data.settings.currencySymbol)}
                {monthOtherCost > 0 && `（含門票/其他 ${formatMoney(monthOtherCost, data.settings.currencySymbol)}）`}
              </span>
              {monthBudget > 0 && (
                <span className="text-white/90">
                  預算 {formatMoney(monthBudget, data.settings.currencySymbol)} ({Math.round(budgetRatio * 100)}%)
                </span>
              )}
            </div>
            {monthBudget > 0 && (
              <div className="w-full h-2 rounded-full bg-white/25 overflow-hidden">
                <div
                  className={`h-full rounded-full transition-all ${
                    budgetRatio >= 1 ? 'bg-rose-300' : budgetRatio >= 0.85 ? 'bg-amber-300' : 'bg-white'
                  }`}
                  style={{ width: `${Math.min(100, budgetRatio * 100)}%` }}
                />
              </div>
            )}
          </div>
        )}
      </div>

      {/* Empty Welcome: Choose New Record or Import Old Records */}
      {data.records.length === 0 && (
        <div className="rounded-3xl p-6 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 text-center space-y-3.5 shadow-xs">
          <div className="w-12 h-12 rounded-2xl accent-bg/15 mx-auto flex items-center justify-center accent-text">
            <Plus className="w-6 h-6" />
          </div>
          <h3 className="text-base font-extrabold">歡迎使用 Chekmilog！開始記錄你的推し活</h3>
          <p className="text-xs text-slate-500 max-w-md mx-auto leading-relaxed">
            你可以直接新增第一筆拍立得紀錄，或選擇匯入原有的備份檔（支援{' '}
            <code className="font-semibold">.zip</code>、<code className="font-semibold">.csv</code>{' '}
            與舊版備份檔）。所有資料皆安全儲存在本機，也可於設定登入 Google 帳號自動同步。
          </p>
          <div className="flex flex-wrap items-center justify-center gap-2.5 pt-1">
            <button
              onClick={onAddRecord}
              className="inline-flex items-center gap-2 px-5 py-2.5 rounded-2xl accent-bg text-white text-sm font-bold shadow-sm hover:opacity-95"
            >
              <Plus className="w-4 h-4" /> 新增第一筆 Cheki 紀錄
            </button>
            <button
              onClick={onQuickImport}
              className="inline-flex items-center gap-2 px-5 py-2.5 rounded-2xl bg-slate-100 dark:bg-slate-800 text-slate-800 dark:text-slate-100 text-sm font-bold hover:opacity-85"
            >
              <Upload className="w-4 h-4 accent-text" /> 匯入舊紀錄備份檔
            </button>
          </div>
        </div>
      )}

      {/* Direct Member Filter Picker (Zero typing!) + Quick Expense */}
      <div className="flex flex-wrap items-center gap-2">
        <div className="flex-1 min-w-[210px] flex items-center gap-2">
          <button
            type="button"
            onClick={() => setShowMemberPicker(true)}
            className="flex-1 flex items-center gap-2.5 px-3.5 py-2.5 rounded-2xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 text-left transition"
          >
            {selectedMember ? (
              <>
                <Avatar
                  member={selectedMember}
                  imageUrl={selectedMember.imageName ? imageUrls[selectedMember.imageName] : null}
                  size={28}
                  borderWidth={2}
                />
                <div className="flex-1 min-w-0">
                  <div className="text-sm font-bold truncate">{selectedMember.name}</div>
                  <div className="text-[11px] accent-text font-semibold truncate">
                    {selectedMember.groupId != null && groupMap.get(selectedMember.groupId)
                      ? `${groupMap.get(selectedMember.groupId)} · `
                      : ''}
                    篩選結果 {formatNumber(filteredRecords.reduce((s, r) => s + r.count, 0))} 張
                  </div>
                </div>
              </>
            ) : (
              <>
                <Users className="w-4 h-4 accent-text shrink-0" />
                <span className="flex-1 text-sm font-semibold text-slate-700 dark:text-slate-200 truncate">
                  選擇成員篩選：全部成員
                </span>
              </>
            )}
            <ChevronDown className="w-4 h-4 text-slate-400 shrink-0" />
          </button>
          {selectedMember && (
            <button
              type="button"
              onClick={() => setSelectedMemberId(null)}
              title="清除成員篩選"
              className="p-2.5 rounded-2xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800 text-slate-500 hover:text-rose-500"
            >
              <X className="w-4 h-4" />
            </button>
          )}
        </div>
        <button
          onClick={onAddExpense}
          className="inline-flex items-center gap-1.5 px-3.5 py-2.5 rounded-2xl bg-amber-500/15 text-amber-600 dark:text-amber-400 text-xs font-bold hover:bg-amber-500/25"
        >
          <Ticket className="w-4 h-4" /> 記門票/Drink
        </button>
      </div>

      {/* Member Filter Modal */}
      {showMemberPicker && (
        <div
          onClick={() => setShowMemberPicker(false)}
          className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-end sm:items-center justify-center p-0 sm:p-4"
        >
          <div
            onClick={(e) => e.stopPropagation()}
            className="bg-white dark:bg-[#181a24] w-full sm:max-w-md max-h-[82vh] rounded-t-3xl sm:rounded-3xl flex flex-col overflow-hidden shadow-2xl"
          >
            <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200 dark:border-slate-800">
              <h3 className="text-base font-extrabold inline-flex items-center gap-2">
                <Users className="w-4 h-4 accent-text" /> 選擇成員篩選
              </h3>
              <button
                type="button"
                onClick={() => setShowMemberPicker(false)}
                className="p-1.5 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800"
              >
                <X className="w-5 h-5" />
              </button>
            </div>
            <div className="p-3 overflow-y-auto space-y-1">
              <button
                type="button"
                onClick={() => {
                  setSelectedMemberId(null);
                  setShowMemberPicker(false);
                }}
                className={`w-full flex items-center gap-3 px-3 py-2.5 rounded-2xl text-left transition ${
                  selectedMemberId == null
                    ? 'bg-pink-500/12 accent-text font-bold'
                    : 'bg-slate-50 dark:bg-slate-900/60 hover:bg-slate-100 dark:hover:bg-slate-800'
                }`}
              >
                <div className="w-9 h-9 rounded-full bg-pink-500/15 accent-text flex items-center justify-center shrink-0">
                  <Users className="w-4 h-4" />
                </div>
                <span className="flex-1 text-sm font-bold">全部成員（顯示全部紀錄）</span>
                {selectedMemberId == null && <Check className="w-4 h-4 accent-text shrink-0" />}
              </button>

              {sortedFilterMembers.map((m) => {
                const isSelected = selectedMemberId === m.id;
                const gName = m.groupId != null ? groupMap.get(m.groupId) : '';
                const cnt = countByMember.get(m.id) ?? 0;
                return (
                  <button
                    key={m.id}
                    type="button"
                    onClick={() => {
                      setSelectedMemberId(m.id);
                      setShowMemberPicker(false);
                    }}
                    className={`w-full flex items-center gap-3 px-3 py-2 rounded-2xl text-left transition ${
                      isSelected
                        ? 'bg-pink-500/12'
                        : 'hover:bg-slate-100 dark:hover:bg-slate-800/70'
                    }`}
                  >
                    <Avatar
                      member={m}
                      imageUrl={m.imageName ? imageUrls[m.imageName] : null}
                      size={38}
                      borderWidth={2}
                      showFavoriteBadge
                    />
                    <div className="flex-1 min-w-0">
                      <div className="text-sm font-bold truncate">{m.name}</div>
                      {gName && <div className="text-xs text-slate-500 truncate">{gName}</div>}
                    </div>
                    <span className="text-xs font-extrabold accent-text shrink-0">
                      {formatNumber(cnt)} 張
                    </span>
                    {isSelected && <Check className="w-4 h-4 accent-text shrink-0" />}
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {data.categories.length > 1 && data.records.length > 0 && (
        <div className="flex flex-wrap gap-2">
          <button
            onClick={() => setSelectedCatId(null)}
            className={`px-3 py-1.5 rounded-xl text-xs font-semibold ${
              selectedCatId == null
                ? 'accent-bg text-white'
                : 'bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800'
            }`}
          >
            全部分類
          </button>
          {data.categories.map((c) => (
            <button
              key={c.id}
              onClick={() => setSelectedCatId(selectedCatId === c.id ? null : c.id)}
              className={`px-3 py-1.5 rounded-xl text-xs font-semibold ${
                selectedCatId === c.id
                  ? 'accent-bg text-white'
                  : 'bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800'
              }`}
            >
              {c.name}
            </button>
          ))}
        </div>
      )}

      {/* Timeline */}
      <div className="space-y-5">
        {groupedDays.map(({ day, records, expenses }) => {
          const dayCount = records.reduce((s, r) => s + r.count, 0);
          const dayCost =
            records.reduce((s, r) => s + effectiveTotalCost(data, r), 0) +
            expenses.reduce((s, e) => s + e.amount, 0);
          return (
            <div key={day} className="space-y-2.5">
              <div className="flex items-center justify-between px-1">
                <h4 className="text-sm font-bold text-slate-800 dark:text-slate-200">{formatDateWithWeekday(day)}</h4>
                <span className="text-xs font-bold accent-text">
                  {dayCount > 0 ? `${formatNumber(dayCount)} 張` : ''}
                  {dayCount > 0 && dayCost > 0 ? ' · ' : ''}
                  {dayCost > 0 ? formatMoney(dayCost, data.settings.currencySymbol) : ''}
                </span>
              </div>

              <div className="grid grid-cols-1 md:grid-cols-2 gap-2.5">
                {records.map((rec) => {
                  const m = memberMap.get(rec.memberId);
                  const gName = m?.groupId != null ? groupMap.get(m.groupId) : null;
                  const cName = rec.categoryId != null ? catMap.get(rec.categoryId) : null;
                  const eName = rec.eventId != null ? eventMap.get(rec.eventId) : null;
                  const hName = rec.hallId != null ? hallMap.get(rec.hallId) : null;
                  const effCost = effectiveTotalCost(data, rec);
                  const effUnit = effectiveUnitPrice(data, rec);
                  const recPhotos = photosByRecord.get(rec.id) ?? [];

                  return (
                    <div
                      key={rec.id}
                      onClick={() => onEditRecord(rec)}
                      className="rounded-2xl p-3.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 cursor-pointer transition space-y-2.5 shadow-2xs"
                    >
                      <div className="flex items-center gap-3">
                        <Avatar member={m} imageUrl={m?.imageName ? imageUrls[m.imageName] : null} size={46} />
                        <div className="flex-1 min-w-0">
                          <div className="flex items-center gap-1.5">
                            <span className="font-bold truncate">{m?.name ?? '未知成員'}</span>
                            {gName && (
                              <span className="text-[11px] px-1.5 py-0.5 rounded-md bg-slate-100 dark:bg-slate-800 text-slate-500 truncate">
                                {gName}
                              </span>
                            )}
                          </div>
                          <div className="flex flex-wrap items-center gap-1.5 mt-1 text-xs text-slate-500">
                            {cName && (
                              <span
                                className="text-[11px] font-semibold px-1.5 py-0.5 rounded-md"
                                style={{
                                  color: rgbCss(m),
                                  backgroundColor: m ? `rgba(${m.red},${m.green},${m.blue},0.13)` : 'rgba(236,72,153,0.13)',
                                }}
                              >
                                {cName}
                              </span>
                            )}
                            {hName && <span className="truncate">@{hName}</span>}
                            {eName && <span className="truncate">{eName}</span>}
                          </div>
                        </div>
                        <div className="text-right shrink-0">
                          <div className="text-xl font-black accent-text">×{rec.count}</div>
                          <div
                            className={`text-[11px] font-semibold ${
                              rec.unitPrice > 0 ? 'accent-text' : 'text-slate-500'
                            }`}
                          >
                            {rec.unitPrice < 0
                              ? `免費 ${data.settings.currencySymbol}0`
                              : rec.unitPrice > 0
                                ? `${formatMoney(effCost, data.settings.currencySymbol)} (${data.settings.currencySymbol}${effUnit})`
                                : formatMoney(effCost, data.settings.currencySymbol)}
                          </div>
                        </div>
                      </div>

                      {rec.memo && (
                        <div className="text-xs text-slate-600 dark:text-slate-300 bg-slate-100/70 dark:bg-slate-800/60 px-2.5 py-1.5 rounded-xl whitespace-pre-wrap">
                          {rec.memo}
                        </div>
                      )}

                      {recPhotos.length > 0 && (
                        <div className="flex gap-2 overflow-x-auto pt-0.5">
                          {recPhotos.map((pn) =>
                            imageUrls[pn] ? (
                              <img
                                key={pn}
                                src={imageUrls[pn]}
                                alt=""
                                onClick={(e) => {
                                  e.stopPropagation();
                                  onPhotoClick(imageUrls[pn]);
                                }}
                                className="w-16 h-16 rounded-xl object-cover shrink-0 hover:opacity-90"
                              />
                            ) : null
                          )}
                        </div>
                      )}
                    </div>
                  );
                })}

                {expenses.map((exp) => (
                  <div
                    key={`exp-${exp.id}`}
                    onClick={() => onEditExpense(exp)}
                    className="rounded-2xl p-3.5 bg-amber-50/70 dark:bg-amber-950/20 border border-amber-200/70 dark:border-amber-900/40 cursor-pointer transition space-y-2"
                  >
                    <div className="flex items-center justify-between gap-3">
                      <div className="flex items-center gap-2.5 min-w-0">
                        <div className="w-10 h-10 rounded-xl bg-amber-500/15 text-amber-600 dark:text-amber-400 flex items-center justify-center shrink-0">
                          <Ticket className="w-5 h-5" />
                        </div>
                        <div className="min-w-0">
                          <div className="font-bold text-sm truncate">{exp.title}</div>
                          {exp.note && <div className="text-xs text-slate-500 truncate">{exp.note}</div>}
                        </div>
                      </div>
                      <div className="text-base font-extrabold text-amber-600 dark:text-amber-400 shrink-0">
                        {formatMoney(exp.amount, data.settings.currencySymbol)}
                      </div>
                    </div>
                    {exp.receiptImageNames.length > 0 && (
                      <div className="flex gap-2 overflow-x-auto">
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
                              className="w-14 h-14 rounded-xl object-cover shrink-0"
                            />
                          ) : null
                        )}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            </div>
          );
        })}

        {data.records.length > 0 && groupedDays.length === 0 && (
          <div className="text-center py-12 text-sm text-slate-500">找不到符合條件的紀錄</div>
        )}
      </div>
    </div>
  );
};
