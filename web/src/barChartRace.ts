import {
  ChekiAppData,
  ChekiRecordItem,
  OshiColorOption,
  formatNumber,
  rgbCss,
} from './types';

export interface RaceMemberInfo {
  key: string;
  name: string;
  colorCss: string;
  r: number;
  g: number;
  b: number;
  imageUrl: string | null;
}

export interface RaceKeyframe {
  label: string;
  countsByKey: Record<string, number>;
  rankIndexByKey: Record<string, number>;
  maxCount: number;
  totalChekis: number;
  activeDays: number;
  memberCount: number;
}

export interface BarChartRaceData {
  dateRangeLabel: string;
  members: Record<string, RaceMemberInfo>;
  keyframes: RaceKeyframe[];
}

export const RACE_CANVAS_WIDTH = 720;
export const RACE_CANVAS_HEIGHT = 900;

function epochDayToUTCDate(epochDay: number): { year: number; month: number; day: number } {
  const dt = new Date(epochDay * 86_400_000);
  return {
    year: dt.getUTCFullYear(),
    month: dt.getUTCMonth() + 1,
    day: dt.getUTCDate(),
  };
}

function endOfMonthEpochDay(year: number, month: number): number {
  return Math.floor(Date.UTC(year, month, 0) / 86_400_000);
}

function buildKeyframe(
  label: string,
  runningCounts: Record<string, number>,
  activeDays: number
): RaceKeyframe {
  const snapshot: Record<string, number> = { ...runningCounts };
  const sortedKeys = Object.keys(snapshot).sort(
    (a, b) => (snapshot[b] ?? 0) - (snapshot[a] ?? 0) || a.localeCompare(b)
  );
  const rankIndexByKey: Record<string, number> = {};
  sortedKeys.forEach((k, idx) => {
    rankIndexByKey[k] = idx;
  });
  let maxCount = 1;
  let totalChekis = 0;
  let memberCount = 0;
  for (const v of Object.values(snapshot)) {
    if (v > maxCount) maxCount = v;
    totalChekis += v;
    if (v > 0) memberCount++;
  }
  return {
    label,
    countsByKey: snapshot,
    rankIndexByKey,
    maxCount,
    totalChekis,
    activeDays,
    memberCount,
  };
}

export function buildBarChartRaceData(
  records: ChekiRecordItem[],
  data: ChekiAppData,
  imageUrls: Record<string, string>,
  mergeSamePerson: boolean,
  isMonthMode: boolean
): BarChartRaceData {
  const memberMap = new Map(data.members.map((m) => [m.id, m]));
  const visibleRecs = records
    .filter((r) => {
      const m = memberMap.get(r.memberId);
      return r.count > 0 && r.dateEpochDay > 0 && m != null && !m.isHidden;
    })
    .sort((a, b) => a.dateEpochDay - b.dateEpochDay);

  if (visibleRecs.length === 0) {
    return { dateRangeLabel: '', members: {}, keyframes: [] };
  }

  const keyOf = (r: ChekiRecordItem): string => {
    const m = memberMap.get(r.memberId);
    return mergeSamePerson && m?.samePersonId != null ? `sp_${m.samePersonId}` : `m_${r.memberId}`;
  };

  const members: Record<string, RaceMemberInfo> = {};
  for (const r of visibleRecs) {
    const k = keyOf(r);
    if (!members[k]) {
      let rep = memberMap.get(r.memberId) ?? null;
      if (k.startsWith('sp_')) {
        const sid = Number(k.slice(3));
        const inGrp = data.members
          .filter((m) => m.samePersonId === sid && !m.isHidden)
          .sort((a, b) => a.samePersonOrder - b.samePersonOrder);
        rep = inGrp[0] ?? rep;
      }
      members[k] = {
        key: k,
        name: rep?.name ?? '未知成員',
        colorCss: rgbCss(rep),
        r: rep?.red ?? 236,
        g: rep?.green ?? 72,
        b: rep?.blue ?? 153,
        imageUrl: rep?.imageName ? imageUrls[rep.imageName] ?? null : null,
      };
    }
  }

  const minD = epochDayToUTCDate(visibleRecs[0].dateEpochDay);
  const maxD = epochDayToUTCDate(visibleRecs[visibleRecs.length - 1].dateEpochDay);
  const dateRangeLabel = `${minD.year}/${minD.month}/${minD.day} – ${maxD.year}/${maxD.month}/${maxD.day}`;

  const keyframes: RaceKeyframe[] = [];
  const runningCounts: Record<string, number> = {};
  const seenDays = new Set<number>();
  let recIdx = 0;

  if (isMonthMode) {
    const uniqueDays = Array.from(new Set(visibleRecs.map((r) => r.dateEpochDay))).sort((a, b) => a - b);
    for (const day of uniqueDays) {
      while (recIdx < visibleRecs.length && visibleRecs[recIdx].dateEpochDay <= day) {
        const r = visibleRecs[recIdx++];
        const k = keyOf(r);
        runningCounts[k] = (runningCounts[k] ?? 0) + r.count;
        seenDays.add(r.dateEpochDay);
      }
      const d = epochDayToUTCDate(day);
      keyframes.push(buildKeyframe(`${d.month}月${d.day}日`, runningCounts, seenDays.size));
    }
  } else {
    let curY = minD.year;
    let curM = minD.month;
    while (curY < maxD.year || (curY === maxD.year && curM <= maxD.month)) {
      const endDay = endOfMonthEpochDay(curY, curM);
      while (recIdx < visibleRecs.length && visibleRecs[recIdx].dateEpochDay <= endDay) {
        const r = visibleRecs[recIdx++];
        const k = keyOf(r);
        runningCounts[k] = (runningCounts[k] ?? 0) + r.count;
        seenDays.add(r.dateEpochDay);
      }
      keyframes.push(buildKeyframe(`${curY}年${curM}月`, runningCounts, seenDays.size));
      curM++;
      if (curM > 12) {
        curM = 1;
        curY++;
      }
    }
  }

  // Always prepend a 0-count starting keyframe so the race smoothly grows from 0
  if (keyframes.length > 0) {
    const first = keyframes[0];
    const zeroCounts: Record<string, number> = {};
    for (const k of Object.keys(first.countsByKey)) zeroCounts[k] = 0;
    keyframes.unshift({
      label: first.label,
      countsByKey: zeroCounts,
      rankIndexByKey: first.rankIndexByKey,
      maxCount: Math.max(1, first.maxCount),
      totalChekis: 0,
      activeDays: 0,
      memberCount: 0,
    });
  }

  return { dateRangeLabel, members, keyframes };
}

export async function preloadRaceAvatars(
  members: Record<string, RaceMemberInfo>
): Promise<Record<string, HTMLImageElement | null>> {
  const result: Record<string, HTMLImageElement | null> = {};
  await Promise.all(
    Object.values(members).map(async (m) => {
      if (!m.imageUrl) {
        result[m.key] = null;
        return;
      }
      result[m.key] = await new Promise<HTMLImageElement | null>((resolve) => {
        const img = new Image();
        img.crossOrigin = 'anonymous';
        img.onload = () => resolve(img);
        img.onerror = () => resolve(null);
        img.src = m.imageUrl!;
      });
    })
  );
  return result;
}

function smoothstep(t: number): number {
  const x = Math.max(0, Math.min(1, t));
  return x * x * (3 - 2 * x);
}

function lerp(a: number, b: number, t: number): number {
  return a + (b - a) * t;
}

function isLightRgb(r: number, g: number, b: number): boolean {
  return 0.299 * r + 0.587 * g + 0.114 * b > 165;
}

function truncate(s: string, maxLen: number): string {
  return s.length <= maxLen ? s : `${s.slice(0, maxLen - 1)}…`;
}

function drawRoundedRect(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number) {
  ctx.beginPath();
  ctx.roundRect(x, y, w, h, r);
  ctx.closePath();
}

function drawCoverImage(ctx: CanvasRenderingContext2D, img: HTMLImageElement, x: number, y: number, w: number, h: number) {
  const scale = Math.max(w / img.width, h / img.height);
  const sw = w / scale;
  const sh = h / scale;
  const sx = (img.width - sw) / 2;
  const sy = (img.height - sh) / 2;
  ctx.drawImage(img, sx, sy, sw, sh, x, y, w, h);
}

export function drawBarChartRaceFrame(
  ctx: CanvasRenderingContext2D,
  width: number,
  height: number,
  data: BarChartRaceData,
  avatars: Record<string, HTMLImageElement | null>,
  progress: number,
  topN: number,
  darkBackground: boolean,
  accent: OshiColorOption
) {
  const scale = width / 720;
  const bgColor = darkBackground ? '#13151E' : '#FAFAFB';
  const trackColor = darkBackground ? '#252938' : '#E5E7EB';
  const textPrimary = darkBackground ? '#F8FAFC' : '#111827';
  const textSecondary = darkBackground ? '#94A3B8' : '#6B7280';
  const borderStroke = darkBackground ? '#2F3448' : '#D1D5DB';
  const heroColor = accent.key === 'white' ? (darkBackground ? '#FFFFFF' : '#18181B') : accent.hex;

  ctx.save();
  ctx.globalAlpha = 1;
  ctx.fillStyle = bgColor;
  ctx.fillRect(0, 0, width, height);

  if (data.keyframes.length === 0) {
    ctx.fillStyle = textSecondary;
    ctx.font = `600 ${Math.round(26 * scale)}px system-ui, sans-serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText('此期間尚無紀錄', width / 2, height / 2);
    ctx.restore();
    return;
  }

  // Last 15% holds the final frame
  const animFrac = Math.max(0, Math.min(1, progress / 0.85));
  const maxIdx = Math.max(1, data.keyframes.length - 1);
  const exactPos = animFrac * maxIdx;
  const idx0 = Math.min(data.keyframes.length - 1, Math.floor(exactPos));
  const idx1 = Math.min(data.keyframes.length - 1, idx0 + 1);
  const localT = smoothstep(exactPos - idx0);

  const kf0 = data.keyframes[idx0];
  const kf1 = data.keyframes[idx1];
  const pad = 34 * scale;

  ctx.textAlign = 'left';
  ctx.textBaseline = 'alphabetic';
  ctx.fillStyle = textSecondary;
  ctx.font = `700 ${Math.round(20 * scale)}px system-ui, sans-serif`;
  ctx.fillText('動態跑分表', pad, 46 * scale);

  const displayLabel = localT < 0.5 ? kf0.label : kf1.label;
  ctx.fillStyle = heroColor;
  ctx.font = `800 ${Math.round(62 * scale)}px system-ui, sans-serif`;
  ctx.fillText(displayLabel, pad, 114 * scale);

  const interpTotal = Math.round(lerp(kf0.totalChekis, kf1.totalChekis, localT));
  const interpDays = Math.round(lerp(kf0.activeDays, kf1.activeDays, localT));
  const interpMembers = Math.round(lerp(kf0.memberCount, kf1.memberCount, localT));
  ctx.fillStyle = textSecondary;
  ctx.font = `500 ${Math.round(20 * scale)}px system-ui, sans-serif`;
  ctx.fillText(
    `${data.dateRangeLabel}  ·  ${formatNumber(interpTotal)} 張 · ${interpDays} 天 · ${interpMembers} 人`,
    pad,
    150 * scale
  );

  const allKeys = new Set([...Object.keys(kf0.countsByKey), ...Object.keys(kf1.countsByKey)]);
  const interpMax = Math.max(1, lerp(kf0.maxCount, kf1.maxCount, localT));

  interface BarEntry {
    key: string;
    info: RaceMemberInfo;
    value: number;
    displayInt: number;
    ySlot: number;
  }

  const entries: BarEntry[] = [];
  allKeys.forEach((k) => {
    const info = data.members[k];
    if (!info) return;
    const v0 = kf0.countsByKey[k] ?? 0;
    const v1 = kf1.countsByKey[k] ?? 0;
    const value = lerp(v0, v1, localT);
    if (value <= 0.05 && v1 <= 0) return;
    const r0 = Math.min(topN + 1, kf0.rankIndexByKey[k] ?? topN + 1);
    const r1 = Math.min(topN + 1, kf1.rankIndexByKey[k] ?? topN + 1);
    const ySlot = lerp(r0, r1, localT);
    if (ySlot > topN + 0.25) return;
    entries.push({ key: k, info, value, displayInt: Math.max(0, Math.round(value)), ySlot });
  });
  entries.sort((a, b) => a.ySlot - b.ySlot);

  // Tied ranks (1, 1, 3, ...)
  const sortedByVal = [...entries].sort((a, b) => b.displayInt - a.displayInt);
  const rankMap: Record<string, number> = {};
  let curRank = 1;
  sortedByVal.forEach((e, i) => {
    if (i > 0 && e.displayInt < sortedByVal[i - 1].displayInt) curRank = i + 1;
    rankMap[e.key] = curRank;
  });

  const chartTop = 178 * scale;
  const chartBottom = height - 76 * scale;
  const rowPitch = (chartBottom - chartTop) / topN;
  const barHeight = Math.max(28 * scale, Math.min(48 * scale, rowPitch * 0.74));
  const avatarRadius = barHeight * 0.48;

  const rankX = pad + 18 * scale;
  const barLeft = pad + 42 * scale;
  const countReserve = 76 * scale;
  const barRight = width - pad - countReserve;
  const barTrackWidth = Math.max(120 * scale, barRight - barLeft);

  ctx.save();
  ctx.beginPath();
  ctx.rect(0, chartTop - 4 * scale, width, chartBottom - chartTop + 8 * scale);
  ctx.clip();

  // Static background tracks
  ctx.fillStyle = trackColor;
  for (let slot = 0; slot < topN; slot++) {
    const cy = chartTop + slot * rowPitch + rowPitch / 2;
    drawRoundedRect(ctx, barLeft, cy - barHeight / 2, barTrackWidth, barHeight, barHeight / 2);
    ctx.fill();
  }

  const rankFontPx = Math.round(Math.max(18 * scale, Math.min(26 * scale, barHeight * 0.56)));
  const nameFontPx = Math.round(Math.max(18 * scale, Math.min(25 * scale, barHeight * 0.56)));
  const countFontPx = Math.round(Math.max(20 * scale, Math.min(28 * scale, barHeight * 0.62)));

  for (const entry of entries) {
    const cy = chartTop + entry.ySlot * rowPitch + rowPitch / 2;
    const top = cy - barHeight / 2;
    const alpha = entry.ySlot > topN - 1 ? Math.max(0, Math.min(1, topN - entry.ySlot)) : 1;
    if (alpha <= 0.02) continue;

    ctx.globalAlpha = alpha;
    const ratio = Math.max(0, Math.min(1, entry.value / interpMax));
    const fillWidth = Math.max(barHeight * 1.15, barTrackWidth * ratio);
    const fillRight = barLeft + fillWidth;

    // Rank number
    ctx.fillStyle = textSecondary;
    ctx.font = `700 ${rankFontPx}px system-ui, sans-serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(String(rankMap[entry.key] ?? ''), rankX, cy + 1);

    // Filled bar
    drawRoundedRect(ctx, barLeft, top, fillWidth, barHeight, barHeight / 2);
    ctx.fillStyle = entry.info.colorCss;
    ctx.fill();
    if (isLightRgb(entry.info.r, entry.info.g, entry.info.b)) {
      ctx.strokeStyle = borderStroke;
      ctx.lineWidth = 1.5 * scale;
      ctx.stroke();
    }

    // Circular avatar
    const avatarCx = barLeft + avatarRadius + 2 * scale;
    const img = avatars[entry.key];
    ctx.save();
    ctx.beginPath();
    ctx.arc(avatarCx, cy, avatarRadius - 1, 0, Math.PI * 2);
    ctx.closePath();
    ctx.clip();
    if (img) {
      drawCoverImage(ctx, img, avatarCx - avatarRadius, cy - avatarRadius, avatarRadius * 2, avatarRadius * 2);
    } else {
      ctx.fillStyle = entry.info.colorCss;
      ctx.fillRect(avatarCx - avatarRadius, cy - avatarRadius, avatarRadius * 2, avatarRadius * 2);
    }
    ctx.restore();

    ctx.beginPath();
    ctx.arc(avatarCx, cy, avatarRadius - 1, 0, Math.PI * 2);
    ctx.strokeStyle = darkBackground ? '#13151E' : '#FFFFFF';
    ctx.lineWidth = 2.5 * scale;
    ctx.stroke();

    // Member name
    const nameX = barLeft + avatarRadius * 2 + 12 * scale;
    const nameStr = truncate(entry.info.name, 14);
    ctx.font = `700 ${nameFontPx}px system-ui, sans-serif`;
    ctx.textAlign = 'left';
    ctx.textBaseline = 'middle';
    const nameWidth = ctx.measureText(nameStr).width;
    const fitsInside = nameX + nameWidth + 10 * scale <= fillRight;
    ctx.fillStyle = fitsInside
      ? isLightRgb(entry.info.r, entry.info.g, entry.info.b)
        ? '#111827'
        : '#FFFFFF'
      : textPrimary;
    ctx.fillText(nameStr, nameX, cy + 1);

    // Value count
    const countX = Math.min(
      width - pad - 48 * scale,
      Math.max(fillRight + 10 * scale, !fitsInside ? nameX + nameWidth + 12 * scale : fillRight + 10 * scale)
    );
    ctx.fillStyle = textPrimary;
    ctx.font = `800 ${countFontPx}px system-ui, sans-serif`;
    ctx.fillText(formatNumber(entry.displayInt), countX, cy + 1);
  }

  ctx.restore();

  // Footer
  ctx.globalAlpha = 1;
  ctx.textBaseline = 'alphabetic';
  ctx.fillStyle = textSecondary;
  ctx.font = `500 ${Math.round(20 * scale)}px system-ui, sans-serif`;
  ctx.textAlign = 'left';
  ctx.fillText(`顯示前 ${topN} 項`, pad, height - 26 * scale);

  ctx.fillStyle = heroColor;
  ctx.font = `800 ${Math.round(26 * scale)}px system-ui, sans-serif`;
  ctx.textAlign = 'right';
  ctx.fillText('Chekmilog', width - pad, height - 24 * scale);

  ctx.restore();
}

export async function recordBarChartRaceVideo(
  data: BarChartRaceData,
  avatars: Record<string, HTMLImageElement | null>,
  topN: number,
  darkBackground: boolean,
  accent: OshiColorOption,
  durationSeconds: number,
  onProgress: (p: number) => void
): Promise<{ blob: Blob; ext: string; mimeType: string }> {
  if (typeof MediaRecorder === 'undefined') {
    throw new Error('此瀏覽器不支援直接錄製影片，請改用 Android App 或新版 Chrome / Safari');
  }

  const canvas = document.createElement('canvas');
  canvas.width = RACE_CANVAS_WIDTH;
  canvas.height = RACE_CANVAS_HEIGHT;
  const ctx = canvas.getContext('2d')!;

  const candidates = [
    { mime: 'video/mp4;codecs=avc1', ext: 'mp4' },
    { mime: 'video/mp4', ext: 'mp4' },
    { mime: 'video/webm;codecs=vp9', ext: 'webm' },
    { mime: 'video/webm;codecs=vp8', ext: 'webm' },
    { mime: 'video/webm', ext: 'webm' },
  ];
  const chosen = candidates.find((c) => MediaRecorder.isTypeSupported(c.mime)) ?? { mime: '', ext: 'webm' };

  const stream = canvas.captureStream(30);
  const recorder = chosen.mime
    ? new MediaRecorder(stream, { mimeType: chosen.mime, videoBitsPerSecond: 3_500_000 })
    : new MediaRecorder(stream, { videoBitsPerSecond: 3_500_000 });

  const chunks: BlobPart[] = [];
  recorder.ondataavailable = (ev) => {
    if (ev.data && ev.data.size > 0) chunks.push(ev.data);
  };

  const stopped = new Promise<void>((resolve) => {
    recorder.onstop = () => resolve();
  });

  // Draw initial frame before starting
  drawBarChartRaceFrame(ctx, RACE_CANVAS_WIDTH, RACE_CANVAS_HEIGHT, data, avatars, 0, topN, darkBackground, accent);
  recorder.start(100);

  const totalMs = Math.max(3000, durationSeconds * 1000);
  const startTime = performance.now();

  await new Promise<void>((resolve) => {
    const step = (now: number) => {
      const p = Math.min(1, (now - startTime) / totalMs);
      drawBarChartRaceFrame(ctx, RACE_CANVAS_WIDTH, RACE_CANVAS_HEIGHT, data, avatars, p, topN, darkBackground, accent);
      onProgress(p);
      if (p < 1) {
        requestAnimationFrame(step);
      } else {
        setTimeout(() => {
          recorder.stop();
          resolve();
        }, 120);
      }
    };
    requestAnimationFrame(step);
  });

  await stopped;
  stream.getTracks().forEach((t) => t.stop());

  const finalMime = recorder.mimeType || chosen.mime || 'video/webm';
  const ext = finalMime.includes('mp4') ? 'mp4' : chosen.ext;
  return {
    blob: new Blob(chunks, { type: finalMime }),
    ext,
    mimeType: finalMime,
  };
}
