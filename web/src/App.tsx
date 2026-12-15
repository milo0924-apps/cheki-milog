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
import { HomeView } from './views/HomeView';
import { CalendarView } from './views/CalendarView';
import { MembersView } from './views/MembersView';
import { StatsView } from './views/StatsView';
import { SettingsView } from './views/SettingsView';
import {
  ExpenseModal,
  MemberDetailModal,
  MemberModal,
  PhotoLightbox,
  RecordModal,
  SamePersonModal,
} from './components/Modals';

type MainTab = 'home' | 'calendar' | 'members' | 'stats' | 'settings';

const NAV_ITEMS: Array<{ id: MainTab; label: string; title: string; icon: React.ComponentType<{ className?: string }> }> = [
  { id: 'home', label: '紀錄', title: 'Cheki miLog', icon: LayoutGrid },
  { id: 'calendar', label: '日曆', title: '推し活日曆', icon: CalendarDays },
  { id: 'members', label: '成員', title: '成員與團體', icon: Users },
  { id: 'stats', label: '統計', title: '統計、花費與分享', icon: BarChart3 },
  { id: 'settings', label: '設定', title: '設定與備份', icon: Settings },
];

export default function App() {
  const [data, setData] = useState<ChekiAppData>(() => createInitialData());
  const [loaded, setLoaded] = useState(false);
  const [imageUrls, setImageUrls] = useState<Record<string, string>>({});
  const [tab, setTab] = useState<MainTab>('home');
  const [toast, setToast] = useState<string | null>(null);
  const [isImporting, setIsImporting] = useState(false);
  const [importSummary, setImportSummary] = useState<ImportSummary | null>(null);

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

  // Persist on changes
  const updateData = (updater: (prev: ChekiAppData) => ChekiAppData) => {
    setData((prev) => {
      const next = updater(prev);
      saveAppData(next).catch(() => {});
      return next;
    });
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
  const activeNav = NAV_ITEMS.find((n) => n.id === tab)!;

  if (!loaded) {
    return (
      <div className="min-h-screen flex items-center justify-center text-sm font-semibold text-slate-500">
        載入 Cheki miLog 中...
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
              <div className="font-black text-lg leading-tight">Cheki miLog</div>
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
            {NAV_ITEMS.map((item) => {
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
          <button
            onClick={() => setRecordModal({ open: true, initialDay: todayEpochDay() })}
            className="lg:hidden inline-flex items-center gap-1 px-3.5 py-2 rounded-xl accent-bg text-white text-xs font-bold shadow-xs"
          >
            <Plus className="w-4 h-4" /> 新增紀錄
          </button>
        </header>

        <main className="flex-1 w-full max-w-6xl mx-auto px-4 sm:px-6 pt-4">
          {tab === 'home' && (
            <HomeView
              data={data}
              imageUrls={imageUrls}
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
              onUpdateSettings={(patch) => updateData((p) => ({ ...p, settings: { ...p.settings, ...patch } }))}
              onExportZip={() => {
                exportZipBackup(data)
                  .then(() => notify('已匯出 Cheki miLog 完整備份 (.zip)！'))
                  .catch((e) => notify(`匯出失敗：${e.message}`));
              }}
              onExportCsv={() => {
                exportCsvBackup(data);
                notify('已匯出 CSV 報表！');
              }}
              onImportFile={handleImport}
              onSaveCategory={(name, defaultPrice, existingId) => {
                updateData((p) =>
                  existingId != null
                    ? {
                        ...p,
                        categories: p.categories.map((c) =>
                          c.id === existingId ? { ...c, name, defaultUnitPrice: defaultPrice } : c
                        ),
                      }
                    : {
                        ...p,
                        categories: [
                          ...p.categories,
                          {
                            id: nextId(p.categories),
                            name,
                            isDefaultTallyTarget: true,
                            defaultUnitPrice: defaultPrice,
                            sortOrder: p.categories.length,
                          },
                        ],
                      }
                );
                notify(`已儲存分類「${name}」`);
              }}
              onDeleteCategory={(id) => {
                updateData((p) => ({ ...p, categories: p.categories.filter((c) => c.id !== id) }));
                notify('已刪除分類');
              }}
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
        </main>
      </div>

      {/* Mobile Bottom Nav */}
      <nav className="lg:hidden fixed bottom-0 inset-x-0 z-30 bg-white/95 dark:bg-[#141620]/95 backdrop-blur-md border-t border-slate-200/80 dark:border-slate-800/80 grid grid-cols-5 py-1.5">
        {NAV_ITEMS.map((item) => {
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
