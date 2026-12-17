import React, { useMemo, useState } from 'react';
import {
  X,
  Trash2,
  Plus,
  Minus,
  ImagePlus,
  Search,
  Check,
  MapPin,
  Ticket,
  Edit3,
  Link2,
  EyeOff,
} from 'lucide-react';
import {
  ChekiAppData,
  ChekiRecordItem,
  DailyExpenseItem,
  MemberItem,
  dateStrToEpochDay,
  epochDayToDateStr,
  fallbackUnitPrice,
  formatDateWithWeekday,
  formatMoney,
  formatNumber,
  todayEpochDay,
} from '../types';
import { compressImageFile, saveImageBlob } from '../db';
import { Avatar } from './Avatar';

const PRESET_RGB: Array<[number, number, number]> = [
  [236, 72, 153],
  [239, 68, 68],
  [249, 115, 22],
  [234, 179, 8],
  [76, 175, 80],
  [20, 184, 166],
  [14, 165, 233],
  [37, 99, 235],
  [139, 92, 246],
  [224, 224, 224],
  [39, 39, 42],
];

// --- Record Editor Modal ---
export const RecordModal: React.FC<{
  data: ChekiAppData;
  imageUrls: Record<string, string>;
  editing?: ChekiRecordItem | null;
  initialEpochDay?: number;
  initialMemberId?: number | null;
  onImageAdded: (name: string, url: string) => void;
  onDeleteEvent: (id: number) => void;
  onDelete?: (id: number) => void;
  onSave: (payload: {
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
  }) => void;
  onClose: () => void;
}> = ({
  data,
  imageUrls,
  editing,
  initialEpochDay,
  initialMemberId,
  onImageAdded,
  onDeleteEvent,
  onDelete,
  onSave,
  onClose,
}) => {
  const [dateStr, setDateStr] = useState(() =>
    epochDayToDateStr(editing?.dateEpochDay ?? initialEpochDay ?? todayEpochDay())
  );
  const [memberId, setMemberId] = useState<number | null>(
    editing?.memberId ?? initialMemberId ?? data.members.find((m) => !m.isHidden)?.id ?? data.members[0]?.id ?? null
  );
  const [memberQuery, setMemberQuery] = useState('');
  const [showMemberPicker, setShowMemberPicker] = useState(false);
  const [categoryId, setCategoryId] = useState<number | null>(
    editing?.categoryId ?? data.categories[0]?.id ?? null
  );
  const [count, setCount] = useState(editing?.count ?? 1);
  const [unitPriceText, setUnitPriceText] = useState(() => {
    if (!editing) return '';
    if (editing.unitPrice < 0) return '0';
    if (editing.unitPrice > 0) return String(editing.unitPrice);
    return '';
  });
  const [extraCostText, setExtraCostText] = useState(() =>
    editing && editing.extraCost > 0 ? String(editing.extraCost) : ''
  );
  const [hallName, setHallName] = useState(() =>
    editing?.hallId != null ? data.halls.find((h) => h.id === editing.hallId)?.name ?? '' : ''
  );
  const [eventName, setEventName] = useState(() =>
    editing?.eventId != null ? data.events.find((e) => e.id === editing.eventId)?.name ?? '' : ''
  );
  const [memo, setMemo] = useState(editing?.memo ?? '');
  const [photoNames, setPhotoNames] = useState<string[]>(() =>
    editing ? data.photos.filter((p) => p.recordId === editing.id).map((p) => p.imageName) : []
  );

  const selectedMember = data.members.find((m) => m.id === memberId) ?? null;
  const groupMap = useMemo(() => new Map(data.groups.map((g) => [g.id, g.name])), [data.groups]);

  const fallbackPrice = fallbackUnitPrice(data, memberId, categoryId);
  const parsedOverride = unitPriceText === '' ? null : parseInt(unitPriceText, 10);
  const activeUnitPrice =
    unitPriceText === '' ? fallbackPrice : parsedOverride === 0 ? 0 : parsedOverride || fallbackPrice;
  const unitPriceToSave =
    unitPriceText === '' ? 0 : parsedOverride === 0 ? -1 : parsedOverride || 0;
  const extraCost = parseInt(extraCostText, 10) || 0;
  const subtotal = count * activeUnitPrice + extraCost;

  const selectedEpochDay = dateStrToEpochDay(dateStr);
  const sameDayHall = useMemo(() => {
    const rec = data.records.find((r) => r.dateEpochDay === selectedEpochDay && r.hallId != null);
    if (!rec) return null;
    return data.halls.find((h) => h.id === rec.hallId)?.name ?? null;
  }, [data.records, data.halls, selectedEpochDay]);

  const filteredMembers = useMemo(() => {
    const q = memberQuery.trim().toLowerCase();
    const list = data.members.filter((m) => !m.isHidden);
    if (!q) return list;
    return list.filter(
      (m) =>
        m.name.toLowerCase().includes(q) ||
        (m.groupId != null && (groupMap.get(m.groupId) ?? '').toLowerCase().includes(q))
    );
  }, [data.members, memberQuery, groupMap]);

  const handlePhotoUpload = async (files: FileList | null) => {
    if (!files) return;
    const added: string[] = [];
    for (const f of Array.from(files).slice(0, 8 - photoNames.length)) {
      const { name, blob } = await compressImageFile(f, 1280);
      await saveImageBlob(name, blob);
      onImageAdded(name, URL.createObjectURL(blob));
      added.push(name);
    }
    setPhotoNames((prev) => [...prev, ...added].slice(0, 8));
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-end sm:items-center justify-center p-0 sm:p-4">
      <div className="bg-white dark:bg-[#181a24] w-full sm:max-w-lg max-h-[92vh] rounded-t-3xl sm:rounded-3xl flex flex-col overflow-hidden shadow-2xl">
        <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <h3 className="text-lg font-bold">{editing ? '編輯拍立得紀錄' : '新增拍立得紀錄'}</h3>
          <div className="flex items-center gap-1">
            {editing && onDelete && (
              <button
                onClick={() => {
                  if (confirm('確定要刪除這筆紀錄嗎？')) {
                    onDelete(editing.id);
                    onClose();
                  }
                }}
                className="p-2 rounded-xl text-rose-500 hover:bg-rose-500/10"
              >
                <Trash2 className="w-5 h-5" />
              </button>
            )}
            <button onClick={onClose} className="p-2 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800">
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        <div className="p-5 overflow-y-auto space-y-4">
          {/* Date */}
          <div className="flex items-center gap-2">
            <input
              type="date"
              value={dateStr}
              onChange={(e) => setDateStr(e.target.value)}
              className="flex-1 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm font-medium"
            />
            <button
              type="button"
              onClick={() => setDateStr(epochDayToDateStr(todayEpochDay()))}
              className="px-3 py-2 rounded-xl text-xs font-semibold bg-slate-100 dark:bg-slate-800 hover:opacity-80"
            >
              今天
            </button>
            <button
              type="button"
              onClick={() => setDateStr(epochDayToDateStr(todayEpochDay() - 1))}
              className="px-3 py-2 rounded-xl text-xs font-semibold bg-slate-100 dark:bg-slate-800 hover:opacity-80"
            >
              昨天
            </button>
          </div>

          {/* Member */}
          <div>
            <label className="text-xs font-semibold text-slate-500 block mb-1.5">成員</label>
            <button
              type="button"
              onClick={() => setShowMemberPicker((v) => !v)}
              className="w-full flex items-center gap-3 p-2.5 rounded-2xl bg-slate-100/80 dark:bg-slate-800/80 hover:opacity-90 text-left"
            >
              {selectedMember ? (
                <>
                  <Avatar
                    member={selectedMember}
                    imageUrl={selectedMember.imageName ? imageUrls[selectedMember.imageName] : null}
                    size={42}
                  />
                  <div className="flex-1 min-w-0">
                    <div className="font-bold truncate">{selectedMember.name}</div>
                    <div className="text-xs text-slate-500 truncate">
                      {selectedMember.groupId != null ? groupMap.get(selectedMember.groupId) : '無所屬團體'}
                    </div>
                  </div>
                </>
              ) : (
                <span className="text-sm text-slate-500 py-2 px-1">請選擇成員（若尚未建立請先新增成員或匯入備份）</span>
              )}
            </button>

            {showMemberPicker && (
              <div className="mt-2 p-2.5 rounded-2xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 space-y-2">
                <div className="relative">
                  <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
                  <input
                    value={memberQuery}
                    onChange={(e) => setMemberQuery(e.target.value)}
                    placeholder="搜尋成員或團體..."
                    className="w-full pl-9 pr-3 py-1.5 rounded-xl bg-white dark:bg-[#181a24] border border-slate-200 dark:border-slate-700 text-sm"
                  />
                </div>
                <div className="max-h-48 overflow-y-auto space-y-1">
                  {filteredMembers.map((m) => (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() => {
                        setMemberId(m.id);
                        setShowMemberPicker(false);
                      }}
                      className={`w-full flex items-center gap-2.5 p-1.5 rounded-xl text-left ${
                        m.id === memberId ? 'bg-pink-500/15' : 'hover:bg-slate-200/60 dark:hover:bg-slate-800'
                      }`}
                    >
                      <Avatar member={m} imageUrl={m.imageName ? imageUrls[m.imageName] : null} size={34} showFavoriteBadge />
                      <div className="flex-1 min-w-0">
                        <div className="text-sm font-semibold truncate">{m.name}</div>
                        <div className="text-[11px] text-slate-500 truncate">
                          {m.groupId != null ? groupMap.get(m.groupId) : ''}
                        </div>
                      </div>
                      {m.id === memberId && <Check className="w-4 h-4 accent-text" />}
                    </button>
                  ))}
                </div>
              </div>
            )}
          </div>

          {/* Category */}
          <div>
            <label className="text-xs font-semibold text-slate-500 block mb-1.5">分類</label>
            <div className="flex flex-wrap gap-2">
              {data.categories.map((c) => (
                <button
                  key={c.id}
                  type="button"
                  onClick={() => setCategoryId(c.id)}
                  className={`px-3 py-1.5 rounded-xl text-xs font-semibold border transition ${
                    categoryId === c.id
                      ? 'accent-bg text-white border-transparent'
                      : 'border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900'
                  }`}
                >
                  {c.name}
                  {c.defaultUnitPrice > 0 ? ` (${data.settings.currencySymbol}${c.defaultUnitPrice})` : ''}
                </button>
              ))}
            </div>
          </div>

          {/* Count */}
          <div>
            <label className="text-xs font-semibold text-slate-500 block mb-1.5">拍攝張數</label>
            <div className="flex items-center justify-between gap-2 flex-wrap">
              <div className="flex items-center gap-3">
                <button
                  type="button"
                  onClick={() => setCount((c) => Math.max(1, c - 1))}
                  className="w-9 h-9 rounded-xl bg-slate-100 dark:bg-slate-800 flex items-center justify-center"
                >
                  <Minus className="w-4 h-4" />
                </button>
                <span className="text-2xl font-extrabold accent-text min-w-[3.5rem] text-center">{count} 張</span>
                <button
                  type="button"
                  onClick={() => setCount((c) => c + 1)}
                  className="w-9 h-9 rounded-xl bg-slate-100 dark:bg-slate-800 flex items-center justify-center"
                >
                  <Plus className="w-4 h-4" />
                </button>
              </div>
              <div className="flex gap-1.5">
                {[2, 3, 5, 10].map((n) => (
                  <button
                    key={n}
                    type="button"
                    onClick={() => setCount(n)}
                    className="px-2.5 py-1.5 rounded-lg text-xs font-bold bg-slate-100 dark:bg-slate-800 hover:opacity-80"
                  >
                    ×{n}
                  </button>
                ))}
              </div>
            </div>
          </div>

          {/* Pricing */}
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-slate-500">
                花費金額（預設 {data.settings.currencySymbol}
                {fallbackPrice}/張）
              </span>
              <span className="text-sm font-extrabold accent-text">
                小計 {formatMoney(subtotal, data.settings.currencySymbol)}
              </span>
            </div>
            <div className="grid grid-cols-2 gap-2.5">
              <input
                type="number"
                inputMode="numeric"
                value={unitPriceText}
                onChange={(e) => setUnitPriceText(e.target.value.replace(/\D/g, ''))}
                placeholder={`此日單價 (預設 ${fallbackPrice})`}
                className="rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
              />
              <input
                type="number"
                inputMode="numeric"
                value={extraCostText}
                onChange={(e) => setExtraCostText(e.target.value.replace(/\D/g, ''))}
                placeholder="額外花費 (周邊等)"
                className="rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
              />
            </div>
            <div className="flex flex-wrap gap-1.5">
              <button
                type="button"
                onClick={() => setUnitPriceText('')}
                className={`px-2.5 py-1 rounded-lg text-xs font-semibold ${
                  unitPriceText === ''
                    ? 'accent-bg text-white'
                    : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                }`}
              >
                預設 {data.settings.currencySymbol}
                {fallbackPrice}
              </button>
              {[80, 100, 120, 0]
                .filter((p) => p !== fallbackPrice)
                .map((p) => (
                  <button
                    key={p}
                    type="button"
                    onClick={() => setUnitPriceText(String(p))}
                    className={`px-2.5 py-1 rounded-lg text-xs font-semibold ${
                      unitPriceText === String(p)
                        ? 'accent-bg text-white'
                        : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                    }`}
                  >
                    {p === 0 ? `無料 ${data.settings.currencySymbol}0` : `${data.settings.currencySymbol}${p}`}
                  </button>
                ))}
            </div>
          </div>

          {/* LiveHouse */}
          <div className="space-y-1.5">
            <label className="text-xs font-semibold text-slate-500 block">場地 / LiveHouse（自動記下常用場地）</label>
            <input
              value={hallName}
              onChange={(e) => setHallName(e.target.value)}
              placeholder="輸入或從下方點選常用場地"
              className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
            />
            <div className="flex flex-wrap gap-1.5">
              {sameDayHall && sameDayHall !== hallName && (
                <button
                  type="button"
                  onClick={() => setHallName(sameDayHall)}
                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-semibold bg-sky-500/15 text-sky-600 dark:text-sky-400"
                >
                  <MapPin className="w-3 h-3" /> 沿用當日：{sameDayHall}
                </button>
              )}
              {data.halls.map((h) => (
                <button
                  key={h.id}
                  type="button"
                  onClick={() => setHallName(hallName === h.name ? '' : h.name)}
                  className={`px-2.5 py-1 rounded-lg text-xs font-medium ${
                    hallName === h.name
                      ? 'accent-bg text-white'
                      : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                  }`}
                >
                  {h.name}
                </button>
              ))}
            </div>
          </div>

          {/* Event */}
          <div className="space-y-1.5">
            <label className="text-xs font-semibold text-slate-500 block">活動名稱（選填）</label>
            <input
              value={eventName}
              onChange={(e) => setEventName(e.target.value)}
              placeholder="例如：對盤、生誕祭..."
              className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
            />
            {data.events.length > 0 && (
              <div className="flex flex-wrap gap-1.5">
                {data.events.slice(0, 8).map((ev) => (
                  <span
                    key={ev.id}
                    className={`inline-flex items-center gap-1 px-2.5 py-1 rounded-lg text-xs font-medium ${
                      eventName === ev.name
                        ? 'accent-bg text-white'
                        : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                    }`}
                  >
                    <button type="button" onClick={() => setEventName(eventName === ev.name ? '' : ev.name)}>
                      {ev.name}
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        if (eventName === ev.name) setEventName('');
                        onDeleteEvent(ev.id);
                      }}
                      className="opacity-70 hover:opacity-100"
                    >
                      <X className="w-3 h-3" />
                    </button>
                  </span>
                ))}
              </div>
            )}
          </div>

          {/* Memo */}
          <div>
            <label className="text-xs font-semibold text-slate-500 block mb-1.5">備註 / Repo 心得</label>
            <textarea
              rows={2}
              value={memo}
              onChange={(e) => setMemo(e.target.value)}
              placeholder="記下對話內容或心得..."
              className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm resize-none"
            />
          </div>

          {/* Photos */}
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-slate-500">拍立得照片 ({photoNames.length}/8)</span>
              <label className="inline-flex items-center gap-1 text-xs font-bold accent-text cursor-pointer">
                <ImagePlus className="w-4 h-4" /> 加入照片
                <input
                  type="file"
                  accept="image/*"
                  multiple
                  className="hidden"
                  onChange={(e) => handlePhotoUpload(e.target.files)}
                />
              </label>
            </div>
            {photoNames.length > 0 && (
              <div className="flex flex-wrap gap-2">
                {photoNames.map((n) => (
                  <div key={n} className="relative w-16 h-16">
                    <img src={imageUrls[n]} alt="" className="w-full h-full object-cover rounded-xl" />
                    <button
                      type="button"
                      onClick={() => setPhotoNames((prev) => prev.filter((x) => x !== n))}
                      className="absolute -top-1.5 -right-1.5 w-5 h-5 rounded-full bg-black/75 text-white flex items-center justify-center"
                    >
                      <X className="w-3 h-3" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>

        <div className="p-4 border-t border-slate-200 dark:border-slate-800">
          <button
            type="button"
            disabled={memberId == null}
            onClick={() => {
              if (memberId == null) return;
              onSave({
                existingId: editing?.id,
                dateEpochDay: selectedEpochDay,
                memberId,
                count,
                unitPrice: unitPriceToSave,
                extraCost,
                categoryId,
                eventName,
                hallName,
                memo,
                photoNames,
              });
              onClose();
            }}
            className="w-full py-3 rounded-2xl accent-bg text-white font-bold disabled:opacity-40"
          >
            {editing ? '儲存變更' : '新增紀錄'}
          </button>
        </div>
      </div>
    </div>
  );
};

// --- Daily Expense (門票 / Drink收費 / 過數) Modal ---
export const ExpenseModal: React.FC<{
  currencySymbol: string;
  imageUrls: Record<string, string>;
  editing?: DailyExpenseItem | null;
  initialEpochDay?: number;
  initialTitle?: string;
  initialAmount?: number;
  onImageAdded: (name: string, url: string) => void;
  onDelete?: (id: number) => void;
  onSave: (payload: {
    existingId?: number;
    dateEpochDay: number;
    title: string;
    amount: number;
    receiptImageNames: string[];
    note: string;
  }) => void;
  onClose: () => void;
}> = ({
  currencySymbol,
  imageUrls,
  editing,
  initialEpochDay,
  initialTitle = '門票',
  initialAmount = 0,
  onImageAdded,
  onDelete,
  onSave,
  onClose,
}) => {
  const [dateStr, setDateStr] = useState(() =>
    epochDayToDateStr(editing?.dateEpochDay ?? initialEpochDay ?? todayEpochDay())
  );
  const [title, setTitle] = useState(editing?.title ?? initialTitle);
  const [amountText, setAmountText] = useState(() => {
    const a = editing?.amount ?? initialAmount;
    return a > 0 ? String(a) : '';
  });
  const [note, setNote] = useState(editing?.note ?? '');
  const [receipts, setReceipts] = useState<string[]>(editing?.receiptImageNames ?? []);

  const handleUpload = async (files: FileList | null) => {
    if (!files) return;
    const added: string[] = [];
    for (const f of Array.from(files).slice(0, 4 - receipts.length)) {
      const { name, blob } = await compressImageFile(f, 1280);
      await saveImageBlob(name, blob);
      onImageAdded(name, URL.createObjectURL(blob));
      added.push(name);
    }
    setReceipts((prev) => [...prev, ...added].slice(0, 4));
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-end sm:items-center justify-center p-0 sm:p-4">
      <div className="bg-white dark:bg-[#181a24] w-full sm:max-w-md max-h-[90vh] rounded-t-3xl sm:rounded-3xl flex flex-col overflow-hidden shadow-2xl">
        <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <h3 className="text-lg font-bold inline-flex items-center gap-2">
            <Ticket className="w-5 h-5 text-amber-500" />
            {editing ? '編輯門票／過數紀錄' : '記下門票／過數紀錄'}
          </h3>
          <div className="flex items-center gap-1">
            {editing && onDelete && (
              <button
                onClick={() => {
                  if (confirm('確定要刪除此筆開支？')) {
                    onDelete(editing.id);
                    onClose();
                  }
                }}
                className="p-2 rounded-xl text-rose-500 hover:bg-rose-500/10"
              >
                <Trash2 className="w-5 h-5" />
              </button>
            )}
            <button onClick={onClose} className="p-2 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800">
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        <div className="p-5 overflow-y-auto space-y-4">
          <input
            type="date"
            value={dateStr}
            onChange={(e) => setDateStr(e.target.value)}
            className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
          />

          <div className="flex flex-wrap gap-1.5">
            {[
              ['門票', ''],
              ['Drink收費', '20'],
              ['周邊 / 物販', ''],
              ['交通 / 遠征', ''],
            ].map(([t, presetAmt]) => (
              <button
                key={t}
                type="button"
                onClick={() => {
                  setTitle(t);
                  if (presetAmt) setAmountText(presetAmt);
                }}
                className={`px-3 py-1.5 rounded-xl text-xs font-semibold ${
                  title === t ? 'bg-amber-500 text-white' : 'bg-slate-100 dark:bg-slate-800'
                }`}
              >
                {t}
              </button>
            ))}
          </div>

          <input
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder="項目名稱（例如：門票、Drink收費）"
            className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
          />

          <input
            type="number"
            inputMode="numeric"
            value={amountText}
            onChange={(e) => setAmountText(e.target.value.replace(/\D/g, ''))}
            placeholder={`金額 (${currencySymbol})`}
            className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm font-bold"
          />

          <textarea
            rows={2}
            value={note}
            onChange={(e) => setNote(e.target.value)}
            placeholder="備註（選填）"
            className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm resize-none"
          />

          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold text-slate-500">過數截圖 / 門票收據 ({receipts.length}/4)</span>
              <label className="inline-flex items-center gap-1 text-xs font-bold accent-text cursor-pointer">
                <ImagePlus className="w-4 h-4" /> 上傳圖片
                <input
                  type="file"
                  accept="image/*"
                  multiple
                  className="hidden"
                  onChange={(e) => handleUpload(e.target.files)}
                />
              </label>
            </div>
            {receipts.length > 0 && (
              <div className="flex flex-wrap gap-2">
                {receipts.map((n) => (
                  <div key={n} className="relative w-16 h-16">
                    <img src={imageUrls[n]} alt="" className="w-full h-full object-cover rounded-xl" />
                    <button
                      type="button"
                      onClick={() => setReceipts((prev) => prev.filter((x) => x !== n))}
                      className="absolute -top-1.5 -right-1.5 w-5 h-5 rounded-full bg-black/75 text-white flex items-center justify-center"
                    >
                      <X className="w-3 h-3" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>

        <div className="p-4 border-t border-slate-200 dark:border-slate-800">
          <button
            type="button"
            disabled={!title.trim()}
            onClick={() => {
              onSave({
                existingId: editing?.id,
                dateEpochDay: dateStrToEpochDay(dateStr),
                title: title.trim(),
                amount: parseInt(amountText, 10) || 0,
                receiptImageNames: receipts,
                note: note.trim(),
              });
              onClose();
            }}
            className="w-full py-3 rounded-2xl bg-amber-500 text-white font-bold disabled:opacity-40"
          >
            儲存開支
          </button>
        </div>
      </div>
    </div>
  );
};

// --- Member Editor Modal ---
export const MemberModal: React.FC<{
  data: ChekiAppData;
  imageUrls: Record<string, string>;
  editing?: MemberItem | null;
  onImageAdded: (name: string, url: string) => void;
  onDelete?: (id: number) => void;
  onSave: (member: Omit<MemberItem, 'id'> & { id?: number }) => void;
  onClose: () => void;
}> = ({ data, imageUrls, editing, onImageAdded, onDelete, onSave, onClose }) => {
  const [name, setName] = useState(editing?.name ?? '');
  const [groupId, setGroupId] = useState<number | null>(editing?.groupId ?? null);
  const [rgb, setRgb] = useState<[number, number, number]>([
    editing?.red ?? 236,
    editing?.green ?? 72,
    editing?.blue ?? 153,
  ]);
  const [imageName, setImageName] = useState<string | null>(editing?.imageName ?? null);
  const [priceText, setPriceText] = useState(
    editing && editing.defaultUnitPrice > 0 ? String(editing.defaultUnitPrice) : ''
  );
  const [hashtag, setHashtag] = useState(editing?.hashtag ?? '');
  const [isFavorite, setIsFavorite] = useState(editing?.isFavorite ?? false);
  const [isHidden, setIsHidden] = useState(editing?.isHidden ?? false);

  const handleAvatarUpload = async (file: File | null) => {
    if (!file) return;
    const { name: imgName, blob } = await compressImageFile(file, 720);
    await saveImageBlob(imgName, blob);
    onImageAdded(imgName, URL.createObjectURL(blob));
    setImageName(imgName);
  };

  return (
    <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-end sm:items-center justify-center p-0 sm:p-4">
      <div className="bg-white dark:bg-[#181a24] w-full sm:max-w-md max-h-[90vh] rounded-t-3xl sm:rounded-3xl flex flex-col overflow-hidden shadow-2xl">
        <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <h3 className="text-lg font-bold">{editing ? '編輯成員' : '新增成員'}</h3>
          <div className="flex items-center gap-1">
            {editing && onDelete && (
              <button
                onClick={() => {
                  if (confirm(`確定要刪除成員「${editing.name}」及其所有紀錄嗎？`)) {
                    onDelete(editing.id);
                    onClose();
                  }
                }}
                className="p-2 rounded-xl text-rose-500 hover:bg-rose-500/10"
              >
                <Trash2 className="w-5 h-5" />
              </button>
            )}
            <button onClick={onClose} className="p-2 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800">
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        <div className="p-5 overflow-y-auto space-y-4">
          <div className="flex flex-col items-center gap-2">
            <label className="cursor-pointer">
              <Avatar
                member={{
                  id: 0,
                  name: name || '?',
                  groupId,
                  red: rgb[0],
                  green: rgb[1],
                  blue: rgb[2],
                  imageName,
                  hashtag: null,
                  isFavorite,
                  favoriteOrder: 0,
                  isHidden: false,
                  sortOrder: 0,
                  samePersonId: null,
                  samePersonOrder: 0,
                  defaultUnitPrice: 0,
                  createdAt: 0,
                }}
                imageUrl={imageName ? imageUrls[imageName] : null}
                size={76}
                borderWidth={3}
              />
              <input
                type="file"
                accept="image/*"
                className="hidden"
                onChange={(e) => handleAvatarUpload(e.target.files?.[0] ?? null)}
              />
            </label>
            <span className="text-xs font-semibold accent-text">點擊頭像上傳照片</span>
          </div>

          <input
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder="成員名稱 *"
            className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
          />

          <select
            value={groupId ?? ''}
            onChange={(e) => setGroupId(e.target.value ? Number(e.target.value) : null)}
            className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
          >
            <option value="">無所屬團體</option>
            {data.groups.map((g) => (
              <option key={g.id} value={g.id}>
                {g.name}
              </option>
            ))}
          </select>

          <div>
            <span className="text-xs font-semibold text-slate-500 block mb-2">應援色</span>
            <div className="flex flex-wrap gap-2">
              {PRESET_RGB.map(([r, g, b]) => {
                const selected = rgb[0] === r && rgb[1] === g && rgb[2] === b;
                return (
                  <button
                    key={`${r}-${g}-${b}`}
                    type="button"
                    onClick={() => setRgb([r, g, b])}
                    className={`w-8 h-8 rounded-full transition ${
                      selected ? 'ring-2 ring-offset-2 ring-slate-900 dark:ring-white scale-110' : ''
                    }`}
                    style={{ backgroundColor: `rgb(${r},${g},${b})` }}
                  />
                );
              })}
            </div>
          </div>

          <input
            type="number"
            inputMode="numeric"
            value={priceText}
            onChange={(e) => setPriceText(e.target.value.replace(/\D/g, ''))}
            placeholder={`個人專屬單張價 (${data.settings.currencySymbol}，留空套用預設 ${data.settings.defaultChekiPrice})`}
            className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
          />

          <input
            value={hashtag}
            onChange={(e) => setHashtag(e.target.value)}
            placeholder="應援 Hashtag（選填）"
            className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
          />

          <label className="flex items-center justify-between py-1 cursor-pointer">
            <span className="text-sm font-medium">設為最愛置頂</span>
            <input
              type="checkbox"
              checked={isFavorite}
              onChange={(e) => setIsFavorite(e.target.checked)}
              className="w-5 h-5 accent-pink-500"
            />
          </label>

          {editing && (
            <label className="flex items-center justify-between py-1 cursor-pointer">
              <div>
                <div className="text-sm font-medium">典藏／隱藏此成員（黑名單）</div>
                <div className="text-[11px] text-slate-500">隱藏可見紀錄，但保留總張數與花費</div>
              </div>
              <input
                type="checkbox"
                checked={isHidden}
                onChange={(e) => setIsHidden(e.target.checked)}
                className="w-5 h-5 accent-pink-500"
              />
            </label>
          )}
        </div>

        <div className="p-4 border-t border-slate-200 dark:border-slate-800">
          <button
            type="button"
            disabled={!name.trim()}
            onClick={() => {
              onSave({
                id: editing?.id,
                name: name.trim(),
                groupId,
                red: rgb[0],
                green: rgb[1],
                blue: rgb[2],
                imageName,
                hashtag: hashtag.trim() || null,
                isFavorite,
                favoriteOrder: editing?.favoriteOrder ?? 0,
                isHidden,
                sortOrder: editing?.sortOrder ?? data.members.length,
                samePersonId: editing?.samePersonId ?? null,
                samePersonOrder: editing?.samePersonOrder ?? 0,
                defaultUnitPrice: parseInt(priceText, 10) || 0,
                createdAt: editing?.createdAt ?? Date.now(),
              });
              onClose();
            }}
            className="w-full py-3 rounded-2xl accent-bg text-white font-bold disabled:opacity-40"
          >
            儲存成員
          </button>
        </div>
      </div>
    </div>
  );
};

// --- Member Detail Modal ---
export const MemberDetailModal: React.FC<{
  member: MemberItem;
  data: ChekiAppData;
  imageUrls: Record<string, string>;
  effectiveCostFn: (r: ChekiRecordItem) => number;
  onEdit: () => void;
  onHide: () => void;
  onAddRecord: () => void;
  onClose: () => void;
}> = ({ member, data, imageUrls, effectiveCostFn, onEdit, onHide, onAddRecord, onClose }) => {
  const linked = useMemo(
    () =>
      member.samePersonId != null
        ? data.members.filter((m) => m.samePersonId === member.samePersonId && !m.isHidden)
        : [member],
    [member, data.members]
  );
  const [includeSame, setIncludeSame] = useState(linked.length > 1);
  const targetIds = useMemo(
    () => new Set(includeSame ? linked.map((m) => m.id) : [member.id]),
    [includeSame, linked, member.id]
  );
  const recs = useMemo(() => data.records.filter((r) => targetIds.has(r.memberId)), [data.records, targetIds]);
  const totalCount = recs.reduce((s, r) => s + r.count, 0);
  const totalCost = recs.reduce((s, r) => s + effectiveCostFn(r), 0);
  const days = new Set(recs.map((r) => r.dateEpochDay)).size;
  const firstDay = recs.length ? Math.min(...recs.map((r) => r.dateEpochDay)) : null;
  const lastDay = recs.length ? Math.max(...recs.map((r) => r.dateEpochDay)) : null;
  const daysSince = firstDay != null ? Math.max(0, todayEpochDay() - firstDay) + 1 : null;
  const groupName = member.groupId != null ? data.groups.find((g) => g.id === member.groupId)?.name : null;

  return (
    <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4">
      <div className="bg-white dark:bg-[#181a24] w-full max-w-md rounded-3xl p-5 space-y-4 shadow-2xl">
        <div className="flex items-center gap-3">
          <Avatar
            member={member}
            imageUrl={member.imageName ? imageUrls[member.imageName] : null}
            size={60}
            borderWidth={3}
            showFavoriteBadge
          />
          <div className="flex-1 min-w-0">
            <h3 className="text-lg font-bold truncate">{member.name}</h3>
            {groupName && <p className="text-xs text-slate-500">{groupName}</p>}
          </div>
          <button
            onClick={() => {
              if (
                confirm(
                  `確定要典藏隱藏「${member.name}」嗎？\n\n隱藏後不會顯示於首頁、日曆、成員清單、統計排行與分享圖卡中，但總 Cheki 張數與總花費不會扣掉。隨時可於設定恢復顯示。`
                )
              ) {
                onHide();
              }
            }}
            title="典藏隱藏此成員"
            className="p-2 rounded-xl text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800"
          >
            <EyeOff className="w-5 h-5" />
          </button>
          <button onClick={onEdit} title="編輯成員" className="p-2 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800">
            <Edit3 className="w-5 h-5" />
          </button>
          <button onClick={onClose} className="p-2 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800">
            <X className="w-5 h-5" />
          </button>
        </div>

        {linked.length > 1 && (
          <label className="flex items-center justify-between text-xs bg-slate-100 dark:bg-slate-800/80 px-3 py-2 rounded-xl cursor-pointer">
            <span>合算同一人（{linked.map((m) => m.name).join(' / ')}）</span>
            <input type="checkbox" checked={includeSame} onChange={(e) => setIncludeSame(e.target.checked)} />
          </label>
        )}

        <div className="grid grid-cols-2 gap-2.5">
          <div className="p-3 rounded-2xl bg-slate-100/80 dark:bg-slate-800/70">
            <div className="text-xs text-slate-500">總張數</div>
            <div className="text-xl font-extrabold accent-text">{formatNumber(totalCount)} 張</div>
          </div>
          <div className="p-3 rounded-2xl bg-slate-100/80 dark:bg-slate-800/70">
            <div className="text-xs text-slate-500">見面天數</div>
            <div className="text-xl font-extrabold">{days} 天</div>
          </div>
          <div className="p-3 rounded-2xl bg-slate-100/80 dark:bg-slate-800/70">
            <div className="text-xs text-slate-500">累積花費</div>
            <div className="text-xl font-extrabold">
              {totalCost > 0 ? formatMoney(totalCost, data.settings.currencySymbol) : '—'}
            </div>
          </div>
          <div className="p-3 rounded-2xl bg-slate-100/80 dark:bg-slate-800/70">
            <div className="text-xs text-slate-500">初見至今</div>
            <div className="text-xl font-extrabold">{daysSince != null ? `${daysSince} 天` : '尚無紀錄'}</div>
          </div>
        </div>

        {firstDay != null && (
          <div className="text-xs text-slate-500 space-y-0.5">
            <div>首次紀錄：{formatDateWithWeekday(firstDay)}</div>
            {lastDay != null && <div>最近見面：{formatDateWithWeekday(lastDay)}</div>}
          </div>
        )}

        <button onClick={onAddRecord} className="w-full py-3 rounded-2xl accent-bg text-white font-bold">
          + 新增此成員紀錄
        </button>
      </div>
    </div>
  );
};

// --- Same Person Link Modal ---
export const SamePersonModal: React.FC<{
  data: ChekiAppData;
  imageUrls: Record<string, string>;
  onConfirm: (memberIds: number[]) => void;
  onClose: () => void;
}> = ({ data, imageUrls, onConfirm, onClose }) => {
  const [query, setQuery] = useState('');
  const [selected, setSelected] = useState<number[]>([]);
  const groupMap = useMemo(() => new Map(data.groups.map((g) => [g.id, g.name])), [data.groups]);
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const visible = data.members.filter((m) => !m.isHidden);
    if (!q) return visible;
    return visible.filter(
      (m) =>
        m.name.toLowerCase().includes(q) ||
        (m.groupId != null && (groupMap.get(m.groupId) ?? '').toLowerCase().includes(q))
    );
  }, [data.members, query, groupMap]);

  const toggle = (id: number) =>
    setSelected((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));

  return (
    <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-4">
      <div className="bg-white dark:bg-[#181a24] w-full max-w-md max-h-[85vh] rounded-3xl flex flex-col overflow-hidden shadow-2xl">
        <div className="flex items-center justify-between px-5 py-4 border-b border-slate-200 dark:border-slate-800">
          <h3 className="text-base font-bold inline-flex items-center gap-2">
            <Link2 className="w-4 h-4 accent-text" /> 選擇要合併為同一人的成員 (至少 2 位)
          </h3>
          <button onClick={onClose} className="p-1.5 rounded-xl hover:bg-slate-100 dark:hover:bg-slate-800">
            <X className="w-5 h-5" />
          </button>
        </div>
        <div className="p-4 space-y-2.5 overflow-y-auto flex-1">
          <input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="搜尋成員或團體..."
            className="w-full rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-900 px-3 py-2 text-sm"
          />
          <div className="space-y-1">
            {filtered.map((m) => {
              const checked = selected.includes(m.id);
              return (
                <button
                  key={m.id}
                  type="button"
                  onClick={() => toggle(m.id)}
                  className={`w-full flex items-center gap-2.5 p-2 rounded-xl text-left ${
                    checked ? 'bg-pink-500/15' : 'hover:bg-slate-100 dark:hover:bg-slate-800'
                  }`}
                >
                  <input type="checkbox" readOnly checked={checked} className="accent-pink-500" />
                  <Avatar member={m} imageUrl={m.imageName ? imageUrls[m.imageName] : null} size={34} />
                  <div className="min-w-0 flex-1">
                    <div className="text-sm font-semibold truncate">{m.name}</div>
                    <div className="text-xs text-slate-500 truncate">
                      {m.groupId != null ? groupMap.get(m.groupId) : ''}
                    </div>
                  </div>
                </button>
              );
            })}
          </div>
        </div>
        <div className="p-4 border-t border-slate-200 dark:border-slate-800">
          <button
            disabled={selected.length < 2}
            onClick={() => {
              onConfirm(selected);
              onClose();
            }}
            className="w-full py-2.5 rounded-2xl accent-bg text-white font-bold disabled:opacity-40"
          >
            合併 ({selected.length} 位)
          </button>
        </div>
      </div>
    </div>
  );
};

// --- Fullscreen Photo Lightbox ---
export const PhotoLightbox: React.FC<{ url: string; onClose: () => void }> = ({ url, onClose }) => (
  <div
    onClick={onClose}
    className="fixed inset-0 z-50 bg-black/85 flex items-center justify-center p-4"
  >
    <button
      onClick={onClose}
      className="fixed top-4 right-4 p-2 rounded-full bg-white/15 text-white hover:bg-white/25"
    >
      <X className="w-6 h-6" />
    </button>
    <img src={url} alt="" className="max-w-full max-h-[88vh] rounded-2xl object-contain" />
  </div>
);
