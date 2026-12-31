import JSZip from 'jszip';
import initSqlJs from 'sql.js';
import {
  CategoryItem,
  ChekiAppData,
  ChekiPhotoItem,
  ChekiRecordItem,
  DailyExpenseItem,
  DEFAULT_SETTINGS,
  EventItem,
  GroupItem,
  HallItem,
  ImportSummary,
  MemberItem,
  MonthlyBudgetItem,
  OshiColorKey,
  MemberSortMode,
  MemberViewMode,
  dateStrToEpochDay,
  effectiveTotalCost,
  effectiveUnitPrice,
  epochDayToDateStr,
  nextId,
} from './types';
import { getAllImageBlobs, saveImageBlobsBatch } from './db';

function extractBasename(rawPath: string | null | undefined): string | null {
  if (!rawPath) return null;
  const norm = String(rawPath).replace(/\\/g, '/');
  const idx = norm.lastIndexOf('/');
  const name = idx >= 0 ? norm.slice(idx + 1) : norm;
  return name.trim() || null;
}

export async function importBackupFile(
  file: File,
  currentData: ChekiAppData,
  replaceExisting: boolean
): Promise<{ data: ChekiAppData; summary: ImportSummary }> {
  const buf = await file.arrayBuffer();
  const bytes = new Uint8Array(buf);
  if (bytes.length < 4) {
    throw new Error('檔案內容為空或格式無效');
  }

  const isZip = bytes[0] === 0x50 && bytes[1] === 0x4b;
  if (!isZip) {
    const text = new TextDecoder('utf-8').decode(bytes);
    return importCsvText(text, currentData, replaceExisting);
  }

  const zip = await JSZip.loadAsync(buf);
  const imageEntries: Array<[string, Blob]> = [];
  const imageNames = new Set<string>();

  let chekiLogJsonEntry: JSZip.JSZipObject | null = null;
  let myDbEntry: JSZip.JSZipObject | null = null;

  for (const [path, entry] of Object.entries(zip.files)) {
    if (entry.dir) continue;
    const norm = path.replace(/\\/g, '/');
    if (norm === 'chekilog_backup.json' || norm.endsWith('/chekilog_backup.json')) {
      chekiLogJsonEntry = entry;
    } else if (norm === 'my.db' || norm.endsWith('/my.db')) {
      myDbEntry = entry;
    } else if (norm.startsWith('images/')) {
      const base = extractBasename(norm);
      if (base && !base.includes('..')) {
        const blob = await entry.async('blob');
        imageEntries.push([base, blob]);
        imageNames.add(base);
      }
    }
  }

  await saveImageBlobsBatch(imageEntries);

  if (chekiLogJsonEntry) {
    const jsonStr = await chekiLogJsonEntry.async('string');
    return importChekiLogJson(jsonStr, imageNames, currentData, replaceExisting);
  }

  if (myDbEntry) {
    const dbBytes = await myDbEntry.async('uint8array');
    return importChekirokuSqlite(dbBytes, imageNames, currentData, replaceExisting);
  }

  throw new Error('ZIP 中找不到有效的備份資料檔（chekilog_backup.json 或 my.db）');
}

function importChekiLogJson(
  jsonStr: string,
  imageNames: Set<string>,
  currentData: ChekiAppData,
  replaceExisting: boolean
): { data: ChekiAppData; summary: ImportSummary } {
  const root = JSON.parse(jsonStr);

  const groups: GroupItem[] = (root.groups ?? []).map((g: any, i: number) => ({
    id: Number(g.id),
    name: String(g.name ?? ''),
    sortOrder: Number(g.sortOrder ?? i),
  }));

  const categories: CategoryItem[] = (root.categories ?? []).map((c: any, i: number) => ({
    id: Number(c.id),
    name: String(c.name ?? ''),
    isDefaultTallyTarget: Boolean(c.isDefaultTallyTarget ?? true),
    defaultUnitPrice: Number(c.defaultUnitPrice ?? 0),
    sortOrder: Number(c.sortOrder ?? i),
  }));

  const events: EventItem[] = (root.events ?? []).map((e: any) => ({
    id: Number(e.id),
    name: String(e.name ?? ''),
    imageName: extractBasename(e.imageName),
    lastUsedAt: Number(e.lastUsedAt ?? Date.now()),
  }));

  const halls: HallItem[] = (root.halls ?? []).map((h: any) => ({
    id: Number(h.id),
    name: String(h.name ?? ''),
    address: h.address ?? null,
    latitude: h.latitude ?? null,
    longitude: h.longitude ?? null,
    countryCode: h.countryCode ?? null,
    lastUsedAt: Number(h.lastUsedAt ?? Date.now()),
  }));

  const members: MemberItem[] = (root.members ?? []).map((m: any, i: number) => ({
    id: Number(m.id),
    name: String(m.name ?? ''),
    groupId: m.groupId == null ? null : Number(m.groupId),
    red: Number(m.red ?? 236),
    green: Number(m.green ?? 72),
    blue: Number(m.blue ?? 153),
    imageName: extractBasename(m.imageName),
    hashtag: m.hashtag ?? null,
    isFavorite: Boolean(m.isFavorite ?? false),
    favoriteOrder: Number(m.favoriteOrder ?? 0),
    isHidden: Boolean(m.isHidden ?? false),
    sortOrder: Number(m.sortOrder ?? i),
    samePersonId: m.samePersonId == null ? null : Number(m.samePersonId),
    samePersonOrder: Number(m.samePersonOrder ?? 0),
    defaultUnitPrice: Number(m.defaultUnitPrice ?? 0),
    createdAt: Number(m.createdAt ?? Date.now()),
  }));

  const records: ChekiRecordItem[] = (root.records ?? []).map((r: any) => ({
    id: Number(r.id),
    dateEpochDay: Number(r.dateEpochDay),
    memberId: Number(r.memberId),
    count: Math.max(1, Number(r.count ?? 1)),
    unitPrice: Number(r.unitPrice ?? 0),
    extraCost: Math.max(0, Number(r.extraCost ?? 0)),
    eventId: r.eventId == null ? null : Number(r.eventId),
    categoryId: r.categoryId == null ? null : Number(r.categoryId),
    hallId: r.hallId == null ? null : Number(r.hallId),
    memo: String(r.memo ?? ''),
    createdAt: Number(r.createdAt ?? Date.now()),
  }));

  const photos: ChekiPhotoItem[] = (root.photos ?? [])
    .map((p: any, i: number) => ({
      id: Number(p.id ?? i + 1),
      recordId: Number(p.recordId),
      imageName: extractBasename(p.imageName) ?? '',
      sortOrder: Number(p.sortOrder ?? 0),
    }))
    .filter((p: ChekiPhotoItem) => p.imageName.length > 0);

  const budgets: MonthlyBudgetItem[] = (root.budgets ?? []).map((b: any) => ({
    yearMonth: String(b.yearMonth),
    budgetAmount: Number(b.budgetAmount ?? 0),
  }));

  const dailyExpenses: DailyExpenseItem[] = (root.dailyExpenses ?? []).map((d: any, i: number) => ({
    id: Number(d.id ?? i + 1),
    dateEpochDay: Number(d.dateEpochDay),
    title: String(d.title ?? '門票'),
    amount: Math.max(0, Number(d.amount ?? 0)),
    receiptImageNames: Array.isArray(d.receiptImageNames)
      ? d.receiptImageNames.map((n: any) => extractBasename(String(n))).filter(Boolean)
      : [],
    note: String(d.note ?? ''),
    createdAt: Number(d.createdAt ?? Date.now()),
  }));

  const restoredSettings = { ...currentData.settings };
  if (replaceExisting && root.settings) {
    const s = root.settings;
    if (s.currencySymbol) restoredSettings.currencySymbol = String(s.currencySymbol);
    if (s.defaultChekiPrice != null) restoredSettings.defaultChekiPrice = Number(s.defaultChekiPrice);
    if (s.defaultMonthlyBudget != null) restoredSettings.defaultMonthlyBudget = Number(s.defaultMonthlyBudget);
    if (s.themeColor) restoredSettings.themeColor = String(s.themeColor) as OshiColorKey;
    if (s.themeMode != null) restoredSettings.themeMode = Number(s.themeMode) as 0 | 1 | 2;
    if (s.mergeSamePerson != null) restoredSettings.mergeSamePerson = Boolean(s.mergeSamePerson);
    if (s.memberViewMode) restoredSettings.memberViewMode = String(s.memberViewMode) as MemberViewMode;
    if (s.memberSortMode) restoredSettings.memberSortMode = String(s.memberSortMode) as MemberSortMode;
    if (s.pinFavoritesFirst != null) restoredSettings.pinFavoritesFirst = Boolean(s.pinFavoritesFirst);
  }

  const incoming: ChekiAppData = {
    groups,
    members,
    categories: categories.length ? categories : currentData.categories,
    events,
    halls,
    records,
    photos,
    budgets,
    dailyExpenses,
    settings: restoredSettings,
  };

  const finalData = replaceExisting ? incoming : mergeAppData(currentData, incoming);

  return {
    data: finalData,
    summary: {
      sourceFormat: 'Chekmilog 完整備份 (.zip)',
      groupCount: groups.length,
      memberCount: members.length,
      categoryCount: categories.length,
      recordCount: records.length,
      expenseCount: dailyExpenses.length,
      imageCount: imageNames.size,
      samePersonGroupCount: new Set(members.map((m) => m.samePersonId).filter((x) => x != null)).size,
    },
  };
}

async function importChekirokuSqlite(
  dbBytes: Uint8Array,
  imageNames: Set<string>,
  currentData: ChekiAppData,
  replaceExisting: boolean
): Promise<{ data: ChekiAppData; summary: ImportSummary }> {
  const SQL = await initSqlJs({
    locateFile: () => '/sql-wasm.wasm',
  });
  const db = new SQL.Database(dbBytes);

  try {
    const queryRows = (sql: string): Record<string, any>[] => {
      try {
        const res = db.exec(sql);
        if (!res.length) return [];
        const { columns, values } = res[0];
        return values.map((row) => {
          const obj: Record<string, any> = {};
          columns.forEach((col, i) => {
            obj[col] = row[i];
          });
          return obj;
        });
      } catch {
        return [];
      }
    };

    const groupOrder = new Map<number, number>();
    queryRows('SELECT id, group_id FROM group_sort_order_list ORDER BY id ASC').forEach((r, idx) => {
      const gid = Number(r.group_id);
      if (gid && !groupOrder.has(gid)) groupOrder.set(gid, idx);
    });

    const catOrder = new Map<number, number>();
    queryRows('SELECT id, category_id FROM category_sort_order_list ORDER BY id ASC').forEach((r, idx) => {
      const cid = Number(r.category_id);
      if (cid && !catOrder.has(cid)) catOrder.set(cid, idx);
    });

    const memberOrder = new Map<number, number>();
    queryRows('SELECT id, member_id FROM member_sort_order_list ORDER BY id ASC').forEach((r, idx) => {
      const mid = Number(r.member_id);
      if (mid && !memberOrder.has(mid)) memberOrder.set(mid, idx);
    });

    const favoritesMap = new Map<number, number>();
    queryRows('SELECT member_id, sort_order FROM member_favorites').forEach((r) => {
      favoritesMap.set(Number(r.member_id), Number(r.sort_order ?? 0));
    });

    const hiddenSet = new Set<number>();
    queryRows('SELECT member_id FROM member_hidden_list').forEach((r) => {
      hiddenSet.add(Number(r.member_id));
    });

    const samePersonMap = new Map<number, [number, number]>();
    queryRows('SELECT same_id, member_id, sort_order FROM same_person').forEach((r) => {
      const sid = Number(r.same_id);
      const mid = Number(r.member_id);
      if (sid > 0 && mid > 0) samePersonMap.set(mid, [sid, Number(r.sort_order ?? 0)]);
    });

    const groups: GroupItem[] = queryRows('SELECT id, name FROM group_name')
      .filter((r) => String(r.name ?? '').trim().length > 0)
      .map((r) => {
        const id = Number(r.id);
        return { id, name: String(r.name).trim(), sortOrder: groupOrder.get(id) ?? id };
      });
    const validGroupIds = new Set(groups.map((g) => g.id));

    const categories: CategoryItem[] = queryRows('SELECT * FROM category_name')
      .filter((r) => String(r.name ?? '').trim().length > 0)
      .map((r) => {
        const id = Number(r.id);
        return {
          id,
          name: String(r.name).trim(),
          isDefaultTallyTarget: Number(r.is_default_tally_target ?? 1) !== 0,
          defaultUnitPrice: 0,
          sortOrder: catOrder.get(id) ?? id,
        };
      });
    const validCatIds = new Set(categories.map((c) => c.id));

    const events: EventItem[] = queryRows('SELECT * FROM event_name')
      .filter((r) => {
        const n = String(r.event_name ?? '').trim();
        return n.length > 0 && !n.includes('K團主催');
      })
      .map((r) => ({
        id: Number(r.id),
        name: String(r.event_name).trim(),
        imageName: extractBasename(r.image_path),
        lastUsedAt: Number(r.last_used_at ?? Date.now()),
      }));
    const validEventIds = new Set(events.map((e) => e.id));

    const halls: HallItem[] = queryRows('SELECT * FROM hall_name')
      .filter((r) => String(r.hall_name ?? '').trim().length > 0)
      .map((r) => ({
        id: Number(r.id),
        name: String(r.hall_name).trim(),
        address: r.formatted_address ?? null,
        latitude: r.latitude ?? null,
        longitude: r.longitude ?? null,
        countryCode: r.country_code ?? null,
        lastUsedAt: Number(r.last_used_at ?? Date.now()),
      }));
    const validHallIds = new Set(halls.map((h) => h.id));

    const members: MemberItem[] = queryRows('SELECT * FROM member_info').map((r) => {
      const id = Number(r.id);
      const gid = r.group_id != null && validGroupIds.has(Number(r.group_id)) ? Number(r.group_id) : null;
      const baseImg = extractBasename(r.image_path);
      const sp = samePersonMap.get(id);
      return {
        id,
        name: String(r.member_name ?? '').trim() || `未命名成員 #${id}`,
        groupId: gid,
        red: Math.max(0, Math.min(255, Number(r.red ?? 236))),
        green: Math.max(0, Math.min(255, Number(r.green ?? 72))),
        blue: Math.max(0, Math.min(255, Number(r.blue ?? 153))),
        imageName: baseImg && imageNames.has(baseImg) ? baseImg : null,
        hashtag: r.hashtag ?? null,
        isFavorite: favoritesMap.has(id),
        favoriteOrder: favoritesMap.get(id) ?? 0,
        isHidden: hiddenSet.has(id),
        sortOrder: memberOrder.get(id) ?? id,
        samePersonId: sp ? sp[0] : null,
        samePersonOrder: sp ? sp[1] : 0,
        defaultUnitPrice: 0,
        createdAt: Number(r.created_at ?? Date.now()),
      };
    });
    const validMemberIds = new Set(members.map((m) => m.id));

    const records: ChekiRecordItem[] = queryRows('SELECT * FROM cheki_info')
      .filter((r) => validMemberIds.has(Number(r.member_id)))
      .map((r) => {
        const ms = Number(r.date ?? Date.now());
        const epochDay = Math.floor(ms / 86_400_000);
        const evId = r.event_id != null && validEventIds.has(Number(r.event_id)) ? Number(r.event_id) : null;
        const cId = r.category_id != null && validCatIds.has(Number(r.category_id)) ? Number(r.category_id) : null;
        const hId = r.hall_id != null && validHallIds.has(Number(r.hall_id)) ? Number(r.hall_id) : null;
        return {
          id: Number(r.id),
          dateEpochDay: epochDay,
          memberId: Number(r.member_id),
          count: Math.max(1, Number(r.count ?? 1)),
          unitPrice: 0,
          extraCost: 0,
          eventId: evId,
          categoryId: cId,
          hallId: hId,
          memo: String(r.memo ?? '').trim(),
          createdAt: ms,
        };
      });
    const validRecordIds = new Set(records.map((r) => r.id));

    const photos: ChekiPhotoItem[] = queryRows('SELECT * FROM cheki_images')
      .filter((r) => validRecordIds.has(Number(r.cheki_info_id)))
      .map((r, i) => ({
        id: Number(r.id ?? i + 1),
        recordId: Number(r.cheki_info_id),
        imageName: extractBasename(r.image_path) ?? '',
        sortOrder: Number(r.sort_order ?? 0),
      }))
      .filter((p) => p.imageName && imageNames.has(p.imageName));

    const incoming: ChekiAppData = {
      groups,
      members,
      categories: categories.length ? categories : currentData.categories,
      events,
      halls,
      records,
      photos,
      budgets: [],
      dailyExpenses: [],
      settings: { ...DEFAULT_SETTINGS, ...currentData.settings },
    };

    const finalData = replaceExisting ? incoming : mergeAppData(currentData, incoming);

    return {
      data: finalData,
      summary: {
        sourceFormat: '舊版拍立得備份檔',
        groupCount: groups.length,
        memberCount: members.length,
        categoryCount: categories.length,
        recordCount: records.length,
        expenseCount: 0,
        imageCount: imageNames.size,
        samePersonGroupCount: new Set(members.map((m) => m.samePersonId).filter((x) => x != null)).size,
      },
    };
  } finally {
    db.close();
  }
}

function parseCsvRows(text: string): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let field = '';
  let inQuotes = false;
  const clean = text.replace(/^\uFEFF/, '');
  for (let i = 0; i < clean.length; i++) {
    const c = clean[i];
    if (inQuotes) {
      if (c === '"') {
        if (clean[i + 1] === '"') {
          field += '"';
          i++;
        } else {
          inQuotes = false;
        }
      } else {
        field += c;
      }
    } else if (c === '"') {
      inQuotes = true;
    } else if (c === ',') {
      row.push(field);
      field = '';
    } else if (c === '\r') {
      // ignore
    } else if (c === '\n') {
      row.push(field);
      field = '';
      if (row.some((v) => v.trim().length > 0)) rows.push(row);
      row = [];
    } else {
      field += c;
    }
  }
  if (field.length > 0 || row.length > 0) {
    row.push(field);
    if (row.some((v) => v.trim().length > 0)) rows.push(row);
  }
  return rows;
}

function importCsvText(
  text: string,
  currentData: ChekiAppData,
  replaceExisting: boolean
): { data: ChekiAppData; summary: ImportSummary } {
  const rows = parseCsvRows(text);
  if (rows.length < 2) throw new Error('CSV 檔案沒有可匯入的資料列');
  const header = rows[0].map((h) => h.trim());
  const findCol = (preds: string[], fallback = -1) => {
    const idx = header.findIndex((h) => preds.some((p) => h.toLowerCase().includes(p.toLowerCase())));
    return idx >= 0 ? idx : fallback;
  };

  const dateIdx = findCol(['日期', 'date'], 0);
  const memberIdx = findCol(['成員', 'member'], 1);
  const groupIdx = findCol(['團體', 'group']);
  const catIdx = findCol(['分類', 'category']);
  const countIdx = findCol(['張數', 'count']);
  const unitPriceIdx = findCol(['單價', 'unitprice']);
  const extraCostIdx = findCol(['額外', 'extracost']);
  const eventIdx = findCol(['活動', 'event']);
  const hallIdx = findCol(['場地', 'livehouse', 'hall']);
  const memoIdx = findCol(['備註', 'memo']);

  const col = (r: string[], i: number) => (i >= 0 && i < r.length ? r[i].trim() : '');

  const groups: GroupItem[] = [];
  const groupByName = new Map<string, number>();
  const categories: CategoryItem[] = [];
  const catByName = new Map<string, number>();
  const events: EventItem[] = [];
  const eventByName = new Map<string, number>();
  const halls: HallItem[] = [];
  const hallByName = new Map<string, number>();
  const members: MemberItem[] = [];
  const memberByKey = new Map<string, number>();
  const records: ChekiRecordItem[] = [];

  for (let i = 1; i < rows.length; i++) {
    const r = rows[i];
    const dateStr = col(r, dateIdx).replace(/\//g, '-');
    if (!/^\d{4}-\d{1,2}-\d{1,2}$/.test(dateStr)) continue;
    const memberName = col(r, memberIdx);
    if (!memberName) continue;

    const gName = col(r, groupIdx);
    let groupId: number | null = null;
    if (gName) {
      if (!groupByName.has(gName)) {
        const nid = groups.length + 1;
        groups.push({ id: nid, name: gName, sortOrder: groups.length });
        groupByName.set(gName, nid);
      }
      groupId = groupByName.get(gName)!;
    }

    const cName = col(r, catIdx) || '拍立得';
    if (!catByName.has(cName)) {
      const nid = categories.length + 1;
      categories.push({ id: nid, name: cName, isDefaultTallyTarget: true, defaultUnitPrice: 0, sortOrder: categories.length });
      catByName.set(cName, nid);
    }
    const catId = catByName.get(cName)!;

    const eName = col(r, eventIdx);
    let eventId: number | null = null;
    if (eName) {
      if (!eventByName.has(eName)) {
        const nid = events.length + 1;
        events.push({ id: nid, name: eName, imageName: null, lastUsedAt: Date.now() });
        eventByName.set(eName, nid);
      }
      eventId = eventByName.get(eName)!;
    }

    const hName = col(r, hallIdx);
    let hallId: number | null = null;
    if (hName) {
      if (!hallByName.has(hName)) {
        const nid = halls.length + 1;
        halls.push({ id: nid, name: hName, address: null, latitude: null, longitude: null, countryCode: null, lastUsedAt: Date.now() });
        hallByName.set(hName, nid);
      }
      hallId = hallByName.get(hName)!;
    }

    const mKey = `${memberName.toLowerCase()}__${groupId ?? ''}`;
    if (!memberByKey.has(mKey)) {
      const nid = members.length + 1;
      members.push({
        id: nid,
        name: memberName,
        groupId,
        red: 236,
        green: 72,
        blue: 153,
        imageName: null,
        hashtag: null,
        isFavorite: false,
        favoriteOrder: 0,
        isHidden: false,
        sortOrder: members.length,
        samePersonId: null,
        samePersonOrder: 0,
        defaultUnitPrice: 0,
        createdAt: Date.now(),
      });
      memberByKey.set(mKey, nid);
    }
    const memberId = memberByKey.get(mKey)!;

    const cnt = Math.max(1, parseInt(col(r, countIdx), 10) || 1);
    const uPrice = parseInt(col(r, unitPriceIdx), 10) || 0;
    const eCost = Math.max(0, parseInt(col(r, extraCostIdx), 10) || 0);

    records.push({
      id: records.length + 1,
      dateEpochDay: dateStrToEpochDay(dateStr),
      memberId,
      count: cnt,
      unitPrice: uPrice > 0 ? uPrice : 0,
      extraCost: eCost,
      eventId,
      categoryId: catId,
      hallId,
      memo: col(r, memoIdx),
      createdAt: Date.now(),
    });
  }

  if (!records.length) throw new Error('找不到有效的紀錄列，請確認 CSV 格式');

  const incoming: ChekiAppData = {
    groups,
    members,
    categories,
    events,
    halls,
    records,
    photos: [],
    budgets: [],
    dailyExpenses: [],
    settings: currentData.settings,
  };

  const finalData = replaceExisting ? incoming : mergeAppData(currentData, incoming);

  return {
    data: finalData,
    summary: {
      sourceFormat: 'CSV 報表 (.csv)',
      groupCount: groups.length,
      memberCount: members.length,
      categoryCount: categories.length,
      recordCount: records.length,
      expenseCount: 0,
      imageCount: 0,
      samePersonGroupCount: 0,
    },
  };
}

function mergeAppData(base: ChekiAppData, inc: ChekiAppData): ChekiAppData {
  const groups = [...base.groups];
  const groupIdMap = new Map<number, number>();
  for (const g of inc.groups) {
    const existing = groups.find((x) => x.name.toLowerCase() === g.name.toLowerCase());
    if (existing) {
      groupIdMap.set(g.id, existing.id);
    } else {
      const nid = nextId(groups);
      groups.push({ ...g, id: nid });
      groupIdMap.set(g.id, nid);
    }
  }

  const categories = [...base.categories];
  const catIdMap = new Map<number, number>();
  for (const c of inc.categories) {
    const existing = categories.find((x) => x.name.toLowerCase() === c.name.toLowerCase());
    if (existing) {
      catIdMap.set(c.id, existing.id);
    } else {
      const nid = nextId(categories);
      categories.push({ ...c, id: nid });
      catIdMap.set(c.id, nid);
    }
  }

  const events = [...base.events];
  const eventIdMap = new Map<number, number>();
  for (const e of inc.events) {
    const existing = events.find((x) => x.name.toLowerCase() === e.name.toLowerCase());
    if (existing) {
      eventIdMap.set(e.id, existing.id);
    } else {
      const nid = nextId(events);
      events.push({ ...e, id: nid });
      eventIdMap.set(e.id, nid);
    }
  }

  const halls = [...base.halls];
  const hallIdMap = new Map<number, number>();
  for (const h of inc.halls) {
    const existing = halls.find((x) => x.name.toLowerCase() === h.name.toLowerCase());
    if (existing) {
      hallIdMap.set(h.id, existing.id);
    } else {
      const nid = nextId(halls);
      halls.push({ ...h, id: nid });
      hallIdMap.set(h.id, nid);
    }
  }

  const members = [...base.members];
  const maxSameId = members.reduce((m, x) => Math.max(m, x.samePersonId ?? 0), 0);
  const memberIdMap = new Map<number, number>();
  for (const m of inc.members) {
    const mappedG = m.groupId != null ? groupIdMap.get(m.groupId) ?? null : null;
    const existing = members.find((x) => x.name.toLowerCase() === m.name.toLowerCase() && x.groupId === mappedG);
    if (existing) {
      memberIdMap.set(m.id, existing.id);
    } else {
      const nid = nextId(members);
      members.push({
        ...m,
        id: nid,
        groupId: mappedG,
        samePersonId: m.samePersonId != null ? m.samePersonId + maxSameId : null,
      });
      memberIdMap.set(m.id, nid);
    }
  }

  const records = [...base.records];
  const existingRecKeys = new Set(
    base.records.map((r) => `${r.dateEpochDay}|${r.memberId}|${r.count}|${(r.memo ?? '').trim()}`)
  );
  const existingRecCreatedKeys = new Set(
    base.records.filter((r) => r.createdAt > 0).map((r) => `${r.dateEpochDay}|${r.memberId}|${r.createdAt}`)
  );
  const recordIdMap = new Map<number, number>();
  for (const r of inc.records) {
    const mappedM = memberIdMap.get(r.memberId);
    if (mappedM == null) continue;
    const recKey = `${r.dateEpochDay}|${mappedM}|${r.count}|${(r.memo ?? '').trim()}`;
    const createdKey = r.createdAt > 0 ? `${r.dateEpochDay}|${mappedM}|${r.createdAt}` : '';
    if (existingRecKeys.has(recKey) || (createdKey && existingRecCreatedKeys.has(createdKey))) {
      continue;
    }
    const nid = nextId(records);
    records.push({
      ...r,
      id: nid,
      memberId: mappedM,
      eventId: r.eventId != null ? eventIdMap.get(r.eventId) ?? null : null,
      categoryId: r.categoryId != null ? catIdMap.get(r.categoryId) ?? null : null,
      hallId: r.hallId != null ? hallIdMap.get(r.hallId) ?? null : null,
    });
    existingRecKeys.add(recKey);
    if (createdKey) existingRecCreatedKeys.add(createdKey);
    recordIdMap.set(r.id, nid);
  }

  const photos = [...base.photos];
  for (const p of inc.photos) {
    const mappedR = recordIdMap.get(p.recordId);
    if (mappedR == null) continue;
    photos.push({ ...p, id: nextId(photos), recordId: mappedR });
  }

  const budgetMap = new Map<string, number>(base.budgets.map((b) => [b.yearMonth, b.budgetAmount]));
  for (const b of inc.budgets) budgetMap.set(b.yearMonth, b.budgetAmount);
  const budgets: MonthlyBudgetItem[] = Array.from(budgetMap.entries()).map(([yearMonth, budgetAmount]) => ({
    yearMonth,
    budgetAmount,
  }));

  const dailyExpenses = [...base.dailyExpenses];
  const existingExpKeys = new Set(
    base.dailyExpenses.map((e) => `${e.dateEpochDay}|${e.title}|${e.amount}|${e.createdAt}|${(e.note ?? '').trim()}`)
  );
  for (const d of inc.dailyExpenses) {
    const expKey = `${d.dateEpochDay}|${d.title}|${d.amount}|${d.createdAt}|${(d.note ?? '').trim()}`;
    if (existingExpKeys.has(expKey)) continue;
    existingExpKeys.add(expKey);
    dailyExpenses.push({ ...d, id: nextId(dailyExpenses) });
  }

  return {
    groups,
    members,
    categories,
    events,
    halls,
    records,
    photos,
    budgets,
    dailyExpenses,
    settings: base.settings,
  };
}

export async function buildZipBackupBlob(data: ChekiAppData): Promise<Blob> {
  const zip = new JSZip();
  const root = {
    format: 'chekilog',
    appName: 'Chekmilog',
    version: 2,
    exportedAt: Date.now(),
    settings: data.settings,
    groups: data.groups,
    categories: data.categories,
    events: data.events,
    halls: data.halls,
    members: data.members,
    records: data.records,
    photos: data.photos,
    budgets: data.budgets,
    dailyExpenses: data.dailyExpenses,
  };

  zip.file('chekilog_backup.json', JSON.stringify(root, null, 2));

  const referencedImages = new Set<string>();
  data.members.forEach((m) => m.imageName && referencedImages.add(m.imageName));
  data.events.forEach((e) => e.imageName && referencedImages.add(e.imageName));
  data.photos.forEach((p) => p.imageName && referencedImages.add(p.imageName));
  data.dailyExpenses.forEach((d) => d.receiptImageNames.forEach((n) => referencedImages.add(n)));

  const allBlobs = await getAllImageBlobs();
  const imgFolder = zip.folder('images');
  if (imgFolder) {
    for (const name of referencedImages) {
      const blob = allBlobs.get(name);
      if (blob) imgFolder.file(name, blob);
    }
  }

  return zip.generateAsync({ type: 'blob' });
}

export async function exportZipBackup(data: ChekiAppData): Promise<void> {
  const outBlob = await buildZipBackupBlob(data);
  const stamp = new Date().toISOString().slice(0, 10).replace(/-/g, '');
  triggerDownload(outBlob, `Chekmilog_backup_${stamp}.zip`);
}

export function exportCsvBackup(data: ChekiAppData): void {
  const groupMap = new Map(data.groups.map((g) => [g.id, g.name]));
  const memberMap = new Map(data.members.map((m) => [m.id, m]));
  const catMap = new Map(data.categories.map((c) => [c.id, c.name]));
  const eventMap = new Map(data.events.map((e) => [e.id, e.name]));
  const hallMap = new Map(data.halls.map((h) => [h.id, h.name]));

  const esc = (s: string) => (/[",\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s);
  const lines = ['\uFEFF日期,成員,團體,分類,張數,單價,額外花費,總花費,活動,場地,備註'];

  const sorted = [...data.records].sort((a, b) => b.dateEpochDay - a.dateEpochDay || b.count - a.count);
  for (const r of sorted) {
    const m = memberMap.get(r.memberId);
    const effUnit = effectiveUnitPrice(data, r);
    const effTotal = effectiveTotalCost(data, r);
    lines.push(
      [
        epochDayToDateStr(r.dateEpochDay),
        m?.name ?? '',
        m?.groupId != null ? groupMap.get(m.groupId) ?? '' : '',
        r.categoryId != null ? catMap.get(r.categoryId) ?? '' : '',
        String(r.count),
        String(effUnit),
        String(r.extraCost),
        String(effTotal),
        r.eventId != null ? eventMap.get(r.eventId) ?? '' : '',
        r.hallId != null ? hallMap.get(r.hallId) ?? '' : '',
        r.memo,
      ]
        .map(esc)
        .join(',')
    );
  }

  const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8' });
  const stamp = new Date().toISOString().slice(0, 10).replace(/-/g, '');
  triggerDownload(blob, `Chekmilog_records_${stamp}.csv`);
}

export function triggerDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 5000);
}
