export type OshiColorKey =
  | 'pink'
  | 'red'
  | 'lightblue'
  | 'blue'
  | 'purple'
  | 'green'
  | 'yellow'
  | 'white'
  | 'black';

export interface OshiColorOption {
  key: OshiColorKey;
  label: string;
  hex: string;
  secondaryHex: string;
}

export const OSHI_COLORS: OshiColorOption[] = [
  { key: 'pink', label: '櫻花粉', hex: '#EC4899', secondaryHex: '#8B5CF6' },
  { key: 'red', label: '應援紅', hex: '#EF4444', secondaryHex: '#F97316' },
  { key: 'lightblue', label: '天空藍', hex: '#0EA5E9', secondaryHex: '#38BDF8' },
  { key: 'blue', label: '皇家藍', hex: '#2563EB', secondaryHex: '#6366F1' },
  { key: 'purple', label: '薰衣草紫', hex: '#8B5CF6', secondaryHex: '#EC4899' },
  { key: 'green', label: '應援綠', hex: '#10B981', secondaryHex: '#14B8A6' },
  { key: 'yellow', label: '檸檬黃', hex: '#EAB308', secondaryHex: '#F59E0B' },
  { key: 'white', label: '純淨白', hex: '#475569', secondaryHex: '#64748B' },
  { key: 'black', label: '暗夜黑', hex: '#18181B', secondaryHex: '#3F3F46' },
];

export function getOshiColor(key?: string): OshiColorOption {
  return OSHI_COLORS.find((c) => c.key === key) ?? OSHI_COLORS[0];
}

export type MemberViewMode = 'small_grid' | 'medium_grid' | 'detailed';
export type MemberSortMode = 'cheki_desc' | 'last_met_desc' | 'meet_days_desc' | 'manual';

export interface GroupItem {
  id: number;
  name: string;
  sortOrder: number;
}

export interface MemberItem {
  id: number;
  name: string;
  groupId: number | null;
  red: number;
  green: number;
  blue: number;
  imageName: string | null;
  hashtag: string | null;
  isFavorite: boolean;
  favoriteOrder: number;
  isHidden: boolean;
  sortOrder: number;
  samePersonId: number | null;
  samePersonOrder: number;
  defaultUnitPrice: number;
  createdAt: number;
}

export interface CategoryItem {
  id: number;
  name: string;
  isDefaultTallyTarget: boolean;
  defaultUnitPrice: number;
  sortOrder: number;
}

export interface EventItem {
  id: number;
  name: string;
  imageName: string | null;
  lastUsedAt: number;
}

export interface HallItem {
  id: number;
  name: string;
  address: string | null;
  latitude: number | null;
  longitude: number | null;
  countryCode: string | null;
  lastUsedAt: number;
}

export interface ChekiRecordItem {
  id: number;
  dateEpochDay: number;
  memberId: number;
  count: number;
  unitPrice: number; // 0 = follow default, >0 = per-day override, -1 = free (0)
  extraCost: number;
  eventId: number | null;
  categoryId: number | null;
  hallId: number | null;
  memo: string;
  createdAt: number;
}

export interface ChekiPhotoItem {
  id: number;
  recordId: number;
  imageName: string;
  sortOrder: number;
}

export interface MonthlyBudgetItem {
  yearMonth: string; // "2026-12"
  budgetAmount: number;
}

export interface DailyExpenseItem {
  id: number;
  dateEpochDay: number;
  title: string;
  amount: number;
  receiptImageNames: string[];
  note: string;
  createdAt: number;
}

export interface UserSettings {
  themeColor: OshiColorKey;
  themeMode: 0 | 1 | 2; // 0=System, 1=Light, 2=Dark
  currencySymbol: string;
  defaultChekiPrice: number;
  defaultMonthlyBudget: number;
  mergeSamePerson: boolean;
  memberViewMode: MemberViewMode;
  memberSortMode: MemberSortMode;
  pinFavoritesFirst: boolean;
}

export interface ChekiAppData {
  groups: GroupItem[];
  members: MemberItem[];
  categories: CategoryItem[];
  events: EventItem[];
  halls: HallItem[];
  records: ChekiRecordItem[];
  photos: ChekiPhotoItem[];
  budgets: MonthlyBudgetItem[];
  dailyExpenses: DailyExpenseItem[];
  settings: UserSettings;
}

export interface ImportSummary {
  sourceFormat: string;
  groupCount: number;
  memberCount: number;
  categoryCount: number;
  recordCount: number;
  expenseCount: number;
  imageCount: number;
  samePersonGroupCount: number;
}

export const DEFAULT_SETTINGS: UserSettings = {
  themeColor: 'pink',
  themeMode: 0,
  currencySymbol: 'HK$',
  defaultChekiPrice: 70,
  defaultMonthlyBudget: 3000,
  mergeSamePerson: true,
  memberViewMode: 'medium_grid',
  memberSortMode: 'cheki_desc',
  pinFavoritesFirst: true,
};

export function createInitialData(): ChekiAppData {
  return {
    groups: [],
    members: [],
    categories: [
      { id: 1, name: '拍立得', isDefaultTallyTarget: true, defaultUnitPrice: 0, sortOrder: 0 },
      { id: 2, name: '自拍', isDefaultTallyTarget: true, defaultUnitPrice: 0, sortOrder: 1 },
    ],
    events: [],
    halls: [],
    records: [],
    photos: [],
    budgets: [],
    dailyExpenses: [],
    settings: { ...DEFAULT_SETTINGS },
  };
}

// --- Date & Money Utilities (UTC epochDay, exact match with Java LocalDate.toEpochDay()) ---
const MS_PER_DAY = 86_400_000;
const WEEKDAYS = ['日', '一', '二', '三', '四', '五', '六'];

export function dateStrToEpochDay(dateStr: string): number {
  const [y, m, d] = dateStr.split('-').map(Number);
  return Math.floor(Date.UTC(y, (m || 1) - 1, d || 1) / MS_PER_DAY);
}

export function epochDayToDateStr(epochDay: number): string {
  const dt = new Date(epochDay * MS_PER_DAY);
  const y = dt.getUTCFullYear();
  const m = String(dt.getUTCMonth() + 1).padStart(2, '0');
  const d = String(dt.getUTCDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function todayEpochDay(): number {
  const now = new Date();
  return Math.floor(Date.UTC(now.getFullYear(), now.getMonth(), now.getDate()) / MS_PER_DAY);
}

export function epochDayToYearMonth(epochDay: number): string {
  const dt = new Date(epochDay * MS_PER_DAY);
  return `${dt.getUTCFullYear()}-${String(dt.getUTCMonth() + 1).padStart(2, '0')}`;
}

export function formatDateWithWeekday(epochDay: number): string {
  const dt = new Date(epochDay * MS_PER_DAY);
  const y = dt.getUTCFullYear();
  const m = String(dt.getUTCMonth() + 1).padStart(2, '0');
  const d = String(dt.getUTCDate()).padStart(2, '0');
  const wd = WEEKDAYS[dt.getUTCDay()];
  return `${y}/${m}/${d} (${wd})`;
}

export function formatShortDate(epochDay: number): string {
  const dt = new Date(epochDay * MS_PER_DAY);
  const y = String(dt.getUTCFullYear()).slice(-2);
  const m = String(dt.getUTCMonth() + 1).padStart(2, '0');
  const d = String(dt.getUTCDate()).padStart(2, '0');
  return `${y}/${m}/${d}`;
}

export function formatNumber(n: number): string {
  return Math.round(n).toLocaleString('en-US');
}

export function formatMoney(amount: number, symbol: string): string {
  return `${symbol}${formatNumber(amount)}`;
}

export function rgbCss(m?: MemberItem | null): string {
  if (!m) return 'rgb(236, 72, 153)';
  return `rgb(${m.red}, ${m.green}, ${m.blue})`;
}

export function nextId(items: { id: number }[]): number {
  return items.reduce((max, item) => Math.max(max, item.id), 0) + 1;
}

export function fallbackUnitPrice(
  data: ChekiAppData,
  memberId: number | null,
  categoryId: number | null
): number {
  if (memberId != null) {
    const m = data.members.find((x) => x.id === memberId);
    if (m && m.defaultUnitPrice > 0) return m.defaultUnitPrice;
  }
  if (categoryId != null) {
    const c = data.categories.find((x) => x.id === categoryId);
    if (c && c.defaultUnitPrice > 0) return c.defaultUnitPrice;
  }
  return data.settings.defaultChekiPrice;
}

export function effectiveUnitPrice(data: ChekiAppData, rec: ChekiRecordItem): number {
  if (rec.unitPrice < 0) return 0;
  if (rec.unitPrice > 0) return rec.unitPrice;
  return fallbackUnitPrice(data, rec.memberId, rec.categoryId);
}

export function effectiveTotalCost(data: ChekiAppData, rec: ChekiRecordItem): number {
  return rec.count * effectiveUnitPrice(data, rec) + rec.extraCost;
}

export function budgetForMonth(data: ChekiAppData, yearMonth: string): number {
  const found = data.budgets.find((b) => b.yearMonth === yearMonth);
  return found ? found.budgetAmount : data.settings.defaultMonthlyBudget;
}
