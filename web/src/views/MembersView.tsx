import React, { useMemo, useState } from 'react';
import {
  Search,
  UserPlus,
  Star,
  ArrowUpDown,
  LayoutGrid,
  Grid3x3,
  List,
  GripVertical,
  ArrowUp,
  ArrowDown,
  ArrowUpToLine,
  Link2,
  Plus,
  Edit3,
  X,
} from 'lucide-react';
import {
  ChekiAppData,
  GroupItem,
  MemberItem,
  MemberSortMode,
  MemberViewMode,
  effectiveTotalCost,
  formatMoney,
  formatNumber,
  formatShortDate,
} from '../types';
import { Avatar } from '../components/Avatar';

interface MemberStats {
  totalCount: number;
  totalCost: number;
  meetDays: number;
  lastMetDay: number | null;
}

const SORT_LABELS: Record<MemberSortMode, string> = {
  cheki_desc: 'Cheki 數由多至少',
  last_met_desc: '最近見面日子',
  meet_days_desc: '見面日數量',
  manual: '手動自訂順序',
};

const VIEW_LABELS: Record<MemberViewMode, string> = {
  small_grid: '小圖示',
  medium_grid: '中圖示',
  detailed: '詳細資料',
};

export const MembersView: React.FC<{
  data: ChekiAppData;
  imageUrls: Record<string, string>;
  onUpdateSettings: (patch: Partial<ChekiAppData['settings']>) => void;
  onToggleFavorite: (memberId: number) => void;
  onSaveManualOrder: (orderedIds: number[]) => void;
  onOpenMemberDetail: (member: MemberItem) => void;
  onOpenNewMember: () => void;
  onSaveGroup: (name: string, existing?: GroupItem) => void;
  onDeleteGroup: (id: number) => void;
  onOpenLinkSamePerson: () => void;
  onUnlinkSamePerson: (memberId: number) => void;
}> = ({
  data,
  imageUrls,
  onUpdateSettings,
  onToggleFavorite,
  onSaveManualOrder,
  onOpenMemberDetail,
  onOpenNewMember,
  onSaveGroup,
  onDeleteGroup,
  onOpenLinkSamePerson,
  onUnlinkSamePerson,
}) => {
  const [subTab, setSubTab] = useState<'members' | 'groups' | 'same'>('members');
  const [query, setQuery] = useState('');
  const [isReordering, setIsReordering] = useState(false);
  const [reorderList, setReorderList] = useState<MemberItem[]>([]);

  const { memberViewMode: viewMode, memberSortMode: sortMode, pinFavoritesFirst } = data.settings;
  const groupMap = useMemo(() => new Map(data.groups.map((g) => [g.id, g])), [data.groups]);

  const statsMap = useMemo(() => {
    const map = new Map<number, MemberStats>();
    const daysByM = new Map<number, Set<number>>();
    data.records.forEach((r) => {
      const cur = map.get(r.memberId) ?? { totalCount: 0, totalCost: 0, meetDays: 0, lastMetDay: null };
      cur.totalCount += r.count;
      cur.totalCost += effectiveTotalCost(data, r);
      cur.lastMetDay = cur.lastMetDay == null ? r.dateEpochDay : Math.max(cur.lastMetDay, r.dateEpochDay);
      map.set(r.memberId, cur);
      const set = daysByM.get(r.memberId) ?? new Set<number>();
      set.add(r.dateEpochDay);
      daysByM.set(r.memberId, set);
    });
    daysByM.forEach((set, mid) => {
      const st = map.get(mid);
      if (st) st.meetDays = set.size;
    });
    return map;
  }, [data]);

  const visibleMembers = useMemo(() => data.members.filter((m) => !m.isHidden), [data.members]);

  const sortedMembers = useMemo(() => {
    const cmp = (a: MemberItem, b: MemberItem): number => {
      const sa = statsMap.get(a.id) ?? { totalCount: 0, totalCost: 0, meetDays: 0, lastMetDay: null };
      const sb = statsMap.get(b.id) ?? { totalCount: 0, totalCost: 0, meetDays: 0, lastMetDay: null };
      if (pinFavoritesFirst && sortMode !== 'manual' && a.isFavorite !== b.isFavorite) {
        return a.isFavorite ? -1 : 1;
      }
      switch (sortMode) {
        case 'cheki_desc':
          return sb.totalCount - sa.totalCount || (sb.lastMetDay ?? -999999) - (sa.lastMetDay ?? -999999) || a.sortOrder - b.sortOrder;
        case 'last_met_desc':
          return (sb.lastMetDay ?? -999999) - (sa.lastMetDay ?? -999999) || sb.totalCount - sa.totalCount;
        case 'meet_days_desc':
          return sb.meetDays - sa.meetDays || sb.totalCount - sa.totalCount;
        case 'manual':
          return a.sortOrder - b.sortOrder || a.id - b.id;
      }
    };
    return [...visibleMembers].sort(cmp);
  }, [visibleMembers, statsMap, sortMode, pinFavoritesFirst]);

  const filteredMembers = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return sortedMembers;
    return sortedMembers.filter(
      (m) =>
        m.name.toLowerCase().includes(q) ||
        (m.groupId != null && (groupMap.get(m.groupId)?.name.toLowerCase().includes(q) ?? false))
    );
  }, [sortedMembers, query, groupMap]);

  const startReorder = () => {
    setReorderList(sortedMembers);
    setIsReordering(true);
  };

  const moveItem = (from: number, to: number) => {
    if (to < 0 || to >= reorderList.length || from === to) return;
    setReorderList((prev) => {
      const next = [...prev];
      const [item] = next.splice(from, 1);
      next.splice(to, 0, item);
      return next;
    });
  };

  const sameGroups = useMemo(() => {
    const map = new Map<number, MemberItem[]>();
    visibleMembers.forEach((m) => {
      if (m.samePersonId != null) {
        const list = map.get(m.samePersonId) ?? [];
        list.push(m);
        map.set(m.samePersonId, list);
      }
    });
    return Array.from(map.entries()).sort((a, b) => a[0] - b[0]);
  }, [visibleMembers]);

  return (
    <div className="space-y-4 pb-24">
      {/* Sub-tabs */}
      <div className="grid grid-cols-3 p-1 rounded-2xl bg-slate-200/70 dark:bg-slate-800/70">
        {(
          [
            ['members', `成員 (${visibleMembers.length})`],
            ['groups', `團體 (${data.groups.length})`],
            ['same', '同一人合併'],
          ] as const
        ).map(([k, lbl]) => (
          <button
            key={k}
            onClick={() => {
              setSubTab(k);
              setIsReordering(false);
            }}
            className={`py-2 rounded-xl text-xs sm:text-sm font-bold transition ${
              subTab === k
                ? 'bg-white dark:bg-[#181a24] shadow-xs accent-text'
                : 'text-slate-600 dark:text-slate-400'
            }`}
          >
            {lbl}
          </button>
        ))}
      </div>

      {subTab === 'members' && isReordering && (
        <div className="space-y-3">
          <div className="rounded-2xl p-3.5 bg-pink-500/12 border border-pink-500/30 flex items-center justify-between gap-3">
            <div>
              <div className="font-bold text-sm">手動調整成員順序</div>
              <div className="text-xs text-slate-500">使用置頂 / 上下按鈕調整順序，按「完成」儲存</div>
            </div>
            <div className="flex gap-2">
              <button
                onClick={() => setIsReordering(false)}
                className="px-3 py-1.5 rounded-xl text-xs font-semibold bg-white dark:bg-slate-800"
              >
                取消
              </button>
              <button
                onClick={() => {
                  onSaveManualOrder(reorderList.map((m) => m.id));
                  setIsReordering(false);
                }}
                className="px-4 py-1.5 rounded-xl text-xs font-bold accent-bg text-white"
              >
                完成
              </button>
            </div>
          </div>

          <div className="space-y-1.5">
            {reorderList.map((m, idx) => {
              const st = statsMap.get(m.id);
              const gName = m.groupId != null ? groupMap.get(m.groupId)?.name : null;
              return (
                <div
                  key={m.id}
                  className="flex items-center gap-2.5 p-2.5 rounded-2xl bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800"
                >
                  <span className="w-7 text-center text-xs font-bold text-slate-400">{idx + 1}</span>
                  <Avatar member={m} imageUrl={m.imageName ? imageUrls[m.imageName] : null} size={38} />
                  <div className="flex-1 min-w-0">
                    <div className="font-bold text-sm truncate">{m.name}</div>
                    <div className="text-xs text-slate-500 truncate">
                      {gName ? `${gName} · ` : ''}
                      {formatNumber(st?.totalCount ?? 0)} 張
                    </div>
                  </div>
                  <div className="flex items-center gap-1">
                    {idx > 0 && (
                      <>
                        <button
                          onClick={() => moveItem(idx, 0)}
                          title="移到最頂"
                          className="p-1.5 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800"
                        >
                          <ArrowUpToLine className="w-4 h-4" />
                        </button>
                        <button
                          onClick={() => moveItem(idx, idx - 1)}
                          title="上移"
                          className="p-1.5 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800"
                        >
                          <ArrowUp className="w-4 h-4" />
                        </button>
                      </>
                    )}
                    {idx < reorderList.length - 1 && (
                      <button
                        onClick={() => moveItem(idx, idx + 1)}
                        title="下移"
                        className="p-1.5 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800"
                      >
                        <ArrowDown className="w-4 h-4" />
                      </button>
                    )}
                    <GripVertical className="w-4 h-4 text-slate-400 ml-1" />
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}

      {subTab === 'members' && !isReordering && (
        <>
          {/* Search + Add */}
          <div className="flex gap-2">
            <div className="relative flex-1">
              <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-3" />
              <input
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="搜尋成員或團體..."
                className="w-full pl-10 pr-8 py-2.5 rounded-2xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800 text-sm"
              />
              {query && (
                <button onClick={() => setQuery('')} className="absolute right-3 top-2.5 text-slate-400">
                  <X className="w-4 h-4" />
                </button>
              )}
            </div>
            <button
              onClick={onOpenNewMember}
              className="px-4 rounded-2xl accent-bg text-white font-bold text-xs inline-flex items-center gap-1.5 shrink-0"
            >
              <UserPlus className="w-4 h-4" /> 新增成員
            </button>
          </div>

          {/* Sort & View Mode Controls */}
          <div className="flex flex-wrap items-center gap-2">
            <div className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800 text-xs">
              <ArrowUpDown className="w-3.5 h-3.5 accent-text" />
              <select
                value={sortMode}
                onChange={(e) => onUpdateSettings({ memberSortMode: e.target.value as MemberSortMode })}
                className="bg-transparent font-bold outline-none cursor-pointer"
              >
                {(Object.keys(SORT_LABELS) as MemberSortMode[]).map((k) => (
                  <option key={k} value={k} className="dark:bg-[#181a24]">
                    {SORT_LABELS[k]}
                  </option>
                ))}
              </select>
            </div>

            <label className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800 text-xs font-semibold cursor-pointer">
              <input
                type="checkbox"
                checked={pinFavoritesFirst}
                onChange={(e) => onUpdateSettings({ pinFavoritesFirst: e.target.checked })}
                className="accent-pink-500"
              />
              最愛置頂
            </label>

            {sortMode === 'manual' && (
              <button
                onClick={startReorder}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl accent-bg text-white text-xs font-bold"
              >
                <GripVertical className="w-3.5 h-3.5" /> 調整順序
              </button>
            )}

            <div className="ml-auto inline-flex p-0.5 rounded-xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-800">
              {(
                [
                  ['small_grid', Grid3x3],
                  ['medium_grid', LayoutGrid],
                  ['detailed', List],
                ] as const
              ).map(([mode, Icon]) => (
                <button
                  key={mode}
                  title={VIEW_LABELS[mode]}
                  onClick={() => onUpdateSettings({ memberViewMode: mode })}
                  className={`px-2.5 py-1.5 rounded-lg inline-flex items-center gap-1 text-xs font-semibold transition ${
                    viewMode === mode ? 'accent-bg text-white' : 'text-slate-500 hover:text-slate-800 dark:hover:text-slate-200'
                  }`}
                >
                  <Icon className="w-3.5 h-3.5" />
                  <span className="hidden sm:inline">{VIEW_LABELS[mode]}</span>
                </button>
              ))}
            </div>
          </div>

          {/* Responsive Adaptive Member Grid */}
          <div
            className={
              viewMode === 'small_grid'
                ? 'grid grid-cols-3 sm:grid-cols-4 md:grid-cols-5 lg:grid-cols-6 gap-2.5'
                : viewMode === 'medium_grid'
                  ? 'grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-3'
                  : 'grid grid-cols-1 md:grid-cols-2 gap-2.5'
            }
          >
            {filteredMembers.map((m) => {
              const st = statsMap.get(m.id) ?? { totalCount: 0, totalCost: 0, meetDays: 0, lastMetDay: null };
              const gName = m.groupId != null ? groupMap.get(m.groupId)?.name : null;

              if (viewMode === 'small_grid') {
                return (
                  <button
                    key={m.id}
                    type="button"
                    onClick={() => onOpenMemberDetail(m)}
                    className="rounded-2xl p-2.5 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 flex flex-col items-center gap-1.5 transition"
                  >
                    <Avatar
                      member={m}
                      imageUrl={m.imageName ? imageUrls[m.imageName] : null}
                      size={56}
                      borderWidth={2.5}
                      showFavoriteBadge
                    />
                    <div className="text-xs font-bold truncate w-full text-center">{m.name}</div>
                    <div className="text-xs font-extrabold accent-text">{formatNumber(st.totalCount)} 張</div>
                  </button>
                );
              }

              if (viewMode === 'medium_grid') {
                return (
                  <div
                    key={m.id}
                    onClick={() => onOpenMemberDetail(m)}
                    className="relative rounded-2xl p-3 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 cursor-pointer flex flex-col items-center gap-1.5 transition"
                  >
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        onToggleFavorite(m.id);
                      }}
                      className="absolute top-2 right-2 p-1 rounded-full hover:bg-slate-100 dark:hover:bg-slate-800"
                    >
                      <Star
                        className={`w-4 h-4 ${
                          m.isFavorite ? 'text-amber-500 fill-amber-500' : 'text-slate-300 dark:text-slate-600'
                        }`}
                      />
                    </button>
                    <Avatar member={m} imageUrl={m.imageName ? imageUrls[m.imageName] : null} size={64} borderWidth={3} />
                    <div className="text-sm font-bold truncate w-full text-center mt-0.5">{m.name}</div>
                    <div className="text-[11px] text-slate-500 truncate w-full text-center">{gName ?? '無團體'}</div>
                    <div className="w-full mt-1 px-2.5 py-1.5 rounded-xl bg-slate-100/80 dark:bg-slate-800/70 flex items-center justify-between text-xs">
                      <span className="font-extrabold accent-text">{formatNumber(st.totalCount)} 張</span>
                      <span className="text-slate-500 font-medium">
                        {st.totalCost > 0 ? formatMoney(st.totalCost, data.settings.currencySymbol) : `${st.meetDays}天`}
                      </span>
                    </div>
                  </div>
                );
              }

              return (
                <div
                  key={m.id}
                  onClick={() => onOpenMemberDetail(m)}
                  className="rounded-2xl p-3 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 hover:border-slate-300 dark:hover:border-slate-700 cursor-pointer flex items-center gap-3 transition"
                >
                  <Avatar
                    member={m}
                    imageUrl={m.imageName ? imageUrls[m.imageName] : null}
                    size={54}
                    borderWidth={2.5}
                    showFavoriteBadge
                  />
                  <div className="flex-1 min-w-0">
                    <div className="flex items-center gap-1.5">
                      <span className="font-bold truncate">{m.name}</span>
                      {m.samePersonId != null && (
                        <span className="text-[10px] font-bold px-1.5 py-0.5 rounded-md bg-pink-500/15 accent-text">
                          同一人
                        </span>
                      )}
                    </div>
                    {gName && <div className="text-xs text-slate-500 truncate">{gName}</div>}
                    <div className="text-[11px] text-slate-400 mt-0.5">
                      見面 {st.meetDays} 天 · 最近 {st.lastMetDay != null ? formatShortDate(st.lastMetDay) : '—'}
                    </div>
                  </div>
                  <div className="text-right shrink-0">
                    <div className="text-sm font-extrabold accent-text">{formatNumber(st.totalCount)} 張</div>
                    {st.totalCost > 0 && (
                      <div className="text-xs text-slate-500">{formatMoney(st.totalCost, data.settings.currencySymbol)}</div>
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={(e) => {
                      e.stopPropagation();
                      onToggleFavorite(m.id);
                    }}
                    className="p-1.5 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800"
                  >
                    <Star
                      className={`w-4 h-4 ${
                        m.isFavorite ? 'text-amber-500 fill-amber-500' : 'text-slate-300 dark:text-slate-600'
                      }`}
                    />
                  </button>
                </div>
              );
            })}
          </div>
        </>
      )}

      {subTab === 'groups' && (
        <div className="space-y-3">
          <button
            onClick={() => {
              const name = prompt('請輸入新團體名稱：');
              if (name?.trim()) onSaveGroup(name.trim());
            }}
            className="w-full py-3 rounded-2xl bg-white dark:bg-[#181a24] border border-dashed border-slate-300 dark:border-slate-700 font-bold text-sm accent-text inline-flex items-center justify-center gap-1.5 hover:opacity-80"
          >
            <Plus className="w-4 h-4" /> 新增團體
          </button>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            {data.groups.map((g) => {
              const gMembers = visibleMembers
                .filter((m) => m.groupId === g.id)
                .sort((a, b) => (statsMap.get(b.id)?.totalCount ?? 0) - (statsMap.get(a.id)?.totalCount ?? 0));
              const totalCnt = gMembers.reduce((s, m) => s + (statsMap.get(m.id)?.totalCount ?? 0), 0);
              return (
                <div
                  key={g.id}
                  className="rounded-2xl p-4 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-3"
                >
                  <div className="flex items-center justify-between">
                    <div>
                      <div className="font-bold text-base">{g.name}</div>
                      <div className="text-xs text-slate-500">
                        {gMembers.length} 位成員 · 共 {formatNumber(totalCnt)} 張
                      </div>
                    </div>
                    <div className="flex gap-1">
                      <button
                        onClick={() => {
                          const name = prompt('重新命名團體：', g.name);
                          if (name?.trim()) onSaveGroup(name.trim(), g);
                        }}
                        className="p-2 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-500"
                      >
                        <Edit3 className="w-4 h-4" />
                      </button>
                      <button
                        onClick={() => {
                          if (confirm(`確定要刪除團體「${g.name}」嗎？`)) onDeleteGroup(g.id);
                        }}
                        className="p-2 rounded-xl hover:bg-rose-500/10 text-rose-500"
                      >
                        <X className="w-4 h-4" />
                      </button>
                    </div>
                  </div>
                  {gMembers.length > 0 && (
                    <div className="flex gap-2.5 overflow-x-auto pb-1">
                      {gMembers.map((m) => (
                        <button
                          key={m.id}
                          onClick={() => onOpenMemberDetail(m)}
                          className="flex flex-col items-center gap-1 w-14 shrink-0"
                        >
                          <Avatar member={m} imageUrl={m.imageName ? imageUrls[m.imageName] : null} size={42} borderWidth={2} />
                          <span className="text-[11px] truncate w-full text-center">{m.name}</span>
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      )}

      {subTab === 'same' && (
        <div className="space-y-3">
          <div className="rounded-2xl p-4 bg-pink-500/10 border border-pink-500/20 space-y-2">
            <div className="font-bold text-sm">改名／移籍／兼任「同一人」合併</div>
            <p className="text-xs text-slate-600 dark:text-slate-300">
              將同一位偶像在不同團體或不同名義下的紀錄合併在一起，統計排行與 SNS 分享圖卡即可自動合算總張數與花費。
            </p>
            <button
              onClick={onOpenLinkSamePerson}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl accent-bg text-white text-xs font-bold"
            >
              <Link2 className="w-4 h-4" /> 新增同一人合併組合
            </button>
          </div>

          {sameGroups.length === 0 ? (
            <div className="text-center py-10 text-sm text-slate-500">目前尚無同一人合併設定</div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              {sameGroups.map(([sid, list]) => {
                const ordered = [...list].sort((a, b) => a.samePersonOrder - b.samePersonOrder);
                const sumCount = ordered.reduce((s, m) => s + (statsMap.get(m.id)?.totalCount ?? 0), 0);
                const sumCost = ordered.reduce((s, m) => s + (statsMap.get(m.id)?.totalCost ?? 0), 0);
                return (
                  <div
                    key={sid}
                    className="rounded-2xl p-4 bg-white dark:bg-[#181a24] border border-slate-200/70 dark:border-slate-800 space-y-2.5"
                  >
                    <div className="flex items-center justify-between">
                      <span className="font-bold text-sm">
                        合併組 #{sid} · {ordered[0]?.name}
                      </span>
                      <span className="text-xs font-bold accent-text">
                        合計 {formatNumber(sumCount)} 張
                        {sumCost > 0 ? ` · ${formatMoney(sumCost, data.settings.currencySymbol)}` : ''}
                      </span>
                    </div>
                    {ordered.map((m) => (
                      <div key={m.id} className="flex items-center gap-2.5">
                        <Avatar member={m} imageUrl={m.imageName ? imageUrls[m.imageName] : null} size={36} borderWidth={2} />
                        <div className="flex-1 min-w-0">
                          <div className="text-sm font-semibold truncate">{m.name}</div>
                          <div className="text-xs text-slate-500 truncate">
                            {(m.groupId != null ? groupMap.get(m.groupId)?.name : '') || '無團體'} ·{' '}
                            {formatNumber(statsMap.get(m.id)?.totalCount ?? 0)} 張
                          </div>
                        </div>
                        <button
                          onClick={() => onUnlinkSamePerson(m.id)}
                          className="text-xs font-bold text-rose-500 hover:underline"
                        >
                          解除
                        </button>
                      </div>
                    ))}
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}
    </div>
  );
};
