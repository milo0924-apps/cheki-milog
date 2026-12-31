import { OshiColorOption, formatNumber } from './types';

export type ShareTemplate = 'ranking' | 'bar_race' | 'photo_grid' | 'report';

export interface ShareRankRow {
  rank: number;
  name: string;
  groupName: string;
  count: number;
  totalCost: number;
  percentage: number;
  colorCss: string;
  imageUrl: string | null;
}

export interface ShareCardOptions {
  template: ShareTemplate;
  title: string;
  periodLabel: string;
  totalCount: number;
  totalCost: number;
  activeDays: number;
  currencySymbol: string;
  showGroupName: boolean;
  showCount: boolean;
  showPercentage: boolean;
  showCost: boolean;
  darkBackground: boolean;
  accent: OshiColorOption;
  items: ShareRankRow[];
  showAllInOneCard?: boolean;
  maxLongCardItems?: number; // 0 = 全部
  pageIndex?: number;
}

export function getEffectiveLongCardItems(opts: Pick<ShareCardOptions, 'items' | 'maxLongCardItems'>): ShareRankRow[] {
  const limit = opts.maxLongCardItems ?? 0;
  return limit > 0 ? opts.items.slice(0, limit) : opts.items;
}

export function getShareCardTotalPages(
  opts: Pick<ShareCardOptions, 'template' | 'items' | 'showAllInOneCard'>
): number {
  if (opts.template === 'ranking' && opts.showAllInOneCard) return 1;
  if (opts.template === 'report') return 1;
  const pageSize = opts.template === 'photo_grid' ? 9 : 8;
  return Math.max(1, Math.ceil(opts.items.length / pageSize));
}

export function getShareCardHeight(
  opts: Pick<ShareCardOptions, 'template' | 'items' | 'showAllInOneCard' | 'maxLongCardItems'>
): number {
  if (opts.template === 'ranking' && opts.showAllInOneCard) {
    const shown = getEffectiveLongCardItems(opts).length;
    if (shown > 0) {
      return Math.max(760, 322 + shown * 116 + 128);
    }
  }
  return 1350;
}

function loadImage(url: string | null): Promise<HTMLImageElement | null> {
  if (!url) return Promise.resolve(null);
  return new Promise((resolve) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => resolve(img);
    img.onerror = () => resolve(null);
    img.src = url;
  });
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

function truncate(s: string, maxLen: number): string {
  return s.length <= maxLen ? s : `${s.slice(0, maxLen - 1)}…`;
}

function drawCircleAvatar(
  ctx: CanvasRenderingContext2D,
  cx: number,
  cy: number,
  radius: number,
  borderColor: string,
  name: string,
  img: HTMLImageElement | null
) {
  ctx.save();
  ctx.beginPath();
  ctx.arc(cx, cy, radius - 2, 0, Math.PI * 2);
  ctx.closePath();
  ctx.clip();
  if (img) {
    drawCoverImage(ctx, img, cx - radius, cy - radius, radius * 2, radius * 2);
  } else {
    ctx.fillStyle = borderColor;
    ctx.fillRect(cx - radius, cy - radius, radius * 2, radius * 2);
    ctx.fillStyle = '#FFFFFF';
    ctx.font = `700 ${Math.round(radius * 0.85)}px system-ui, sans-serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(name.slice(0, 1) || '?', cx, cy + 2);
  }
  ctx.restore();

  ctx.beginPath();
  ctx.arc(cx, cy, radius - 1.5, 0, Math.PI * 2);
  ctx.strokeStyle = borderColor;
  ctx.lineWidth = 5;
  ctx.stroke();
}

export async function renderShareCardCanvas(opts: ShareCardOptions): Promise<HTMLCanvasElement> {
  const width = 1080;
  const height = getShareCardHeight(opts);
  const canvas = document.createElement('canvas');
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext('2d')!;

  const accent = opts.accent.hex;
  const cardBg = opts.darkBackground ? '#1E202B' : '#FFFFFF';
  const textPrimary = opts.darkBackground ? '#F8FAFC' : '#0F172A';
  const textSecondary = opts.darkBackground ? '#94A3B8' : '#64748B';
  const trackColor = opts.darkBackground ? '#2E3142' : '#E2E8F0';

  // Background gradient
  const grad = ctx.createLinearGradient(0, 0, width, height);
  if (opts.darkBackground) {
    grad.addColorStop(0, '#111218');
    grad.addColorStop(1, '#1B1D2A');
  } else {
    grad.addColorStop(0, `${accent}20`);
    grad.addColorStop(1, '#FAFAFC');
  }
  ctx.fillStyle = grad;
  ctx.fillRect(0, 0, width, height);

  // Decorative circles
  ctx.fillStyle = `${accent}22`;
  ctx.beginPath();
  ctx.arc(width - 80, 90, 220, 0, Math.PI * 2);
  ctx.fill();
  ctx.beginPath();
  ctx.arc(60, height - 120, 180, 0, Math.PI * 2);
  ctx.fill();

  const pageIndex = opts.pageIndex ?? 0;
  const showAllInOne = Boolean(opts.showAllInOneCard);
  const pageItems =
    opts.template === 'ranking'
      ? showAllInOne
        ? getEffectiveLongCardItems(opts)
        : opts.items.slice(pageIndex * 8, pageIndex * 8 + 8)
      : opts.template === 'photo_grid'
        ? opts.items.slice(pageIndex * 9, pageIndex * 9 + 9)
        : opts.items.slice(0, 4);
  const loadedImages = await Promise.all(pageItems.map((it) => loadImage(it.imageUrl)));

  const pad = 56;

  if (opts.template === 'ranking') {
    ctx.fillStyle = accent;
    ctx.font = '700 32px system-ui, sans-serif';
    ctx.textAlign = 'left';
    ctx.fillText(opts.periodLabel, pad, 96);

    ctx.fillStyle = textPrimary;
    ctx.font = '800 54px system-ui, sans-serif';
    ctx.fillText(opts.title, pad, 162);

    // Summary pill (always includes 張數 / 天數 / 總人數, plus 花費 if showCost)
    drawRoundedRect(ctx, pad, 192, width - pad * 2, 98, 28);
    ctx.fillStyle = cardBg;
    ctx.fill();

    const cols = opts.showCost ? 4 : 3;
    const colW = (width - pad * 2) / cols;
    const statsData: Array<[string, string]> = [
      [`${formatNumber(opts.totalCount)} 張`, '總拍攝張數'],
      [`${opts.activeDays} 天`, '參戰天數'],
      [`${formatNumber(opts.items.length)} 人`, '總人數'],
    ];
    if (opts.showCost) {
      statsData.push([`${opts.currencySymbol}${formatNumber(opts.totalCost)}`, '累積花費']);
    }
    const valFontSize = cols === 4 ? 34 : 40;
    statsData.forEach(([val, lbl], i) => {
      const cx = pad + colW * (i + 0.5);
      ctx.fillStyle = textPrimary;
      ctx.font = `800 ${valFontSize}px system-ui, sans-serif`;
      ctx.textAlign = 'center';
      ctx.fillText(val, cx, 240);
      ctx.fillStyle = textSecondary;
      ctx.font = '500 22px system-ui, sans-serif';
      ctx.fillText(lbl, cx, 272);
    });

    const listTop = 322;
    const listH = height - 88 - listTop;
    drawRoundedRect(ctx, pad, listTop, width - pad * 2, listH, 32);
    ctx.fillStyle = cardBg;
    ctx.fill();

    const rankItems = pageItems;
    const maxCount = Math.max(1, ...opts.items.map((x) => x.count));
    const slotCount = showAllInOne ? Math.max(1, rankItems.length) : 8;
    const rowH = (listH - 40) / slotCount;

    rankItems.forEach((item, idx) => {
      const cy = listTop + 20 + idx * rowH + rowH / 2;
      ctx.fillStyle =
        item.rank === 1 ? '#EAB308' : item.rank === 2 ? '#94A3B8' : item.rank === 3 ? '#D97706' : textSecondary;
      ctx.font = '800 34px system-ui, sans-serif';
      ctx.textAlign = 'center';
      ctx.fillText(String(item.rank), pad + 44, cy + 10);

      const avatarCx = pad + 120;
      drawCircleAvatar(ctx, avatarCx, cy, 38, item.colorCss, item.name, loadedImages[idx]);

      const textX = avatarCx + 62;
      const rightX = width - pad - 34;

      ctx.textAlign = 'left';
      ctx.fillStyle = textPrimary;
      ctx.font = '700 32px system-ui, sans-serif';
      const dispName = truncate(item.name, 14);
      ctx.fillText(dispName, textX, cy - 10);

      if (opts.showGroupName && item.groupName) {
        const nw = ctx.measureText(dispName).width;
        ctx.fillStyle = textSecondary;
        ctx.font = '500 23px system-ui, sans-serif';
        ctx.fillText(truncate(item.groupName, 14), textX + nw + 14, cy - 10);
      }

      const barL = textX;
      const barR = rightX - 180;
      const barW = Math.max(60, barR - barL);
      drawRoundedRect(ctx, barL, cy + 10, barW, 14, 7);
      ctx.fillStyle = trackColor;
      ctx.fill();

      const fillW = Math.max(14, barW * (item.count / maxCount));
      drawRoundedRect(ctx, barL, cy + 10, fillW, 14, 7);
      ctx.fillStyle = item.colorCss;
      ctx.fill();

      ctx.textAlign = 'right';
      ctx.fillStyle = textPrimary;
      ctx.font = '800 32px system-ui, sans-serif';
      const rightMain = opts.showCount
        ? `${formatNumber(item.count)} 張`
        : opts.showCost
          ? `${opts.currencySymbol}${formatNumber(item.totalCost)}`
          : '';
      if (rightMain) ctx.fillText(rightMain, rightX, cy - 4);

      const subParts: string[] = [];
      if (opts.showPercentage) subParts.push(`${item.percentage.toFixed(1)}%`);
      if (opts.showCost && opts.showCount && item.totalCost > 0) {
        subParts.push(`${opts.currencySymbol}${formatNumber(item.totalCost)}`);
      }
      if (subParts.length) {
        ctx.fillStyle = textSecondary;
        ctx.font = '500 22px system-ui, sans-serif';
        ctx.fillText(subParts.join(' · '), rightX, cy + 28);
      }
    });
  } else if (opts.template === 'photo_grid') {
    ctx.textAlign = 'center';
    ctx.fillStyle = accent;
    ctx.font = '700 30px system-ui, sans-serif';
    ctx.fillText(opts.periodLabel, width / 2, 84);
    ctx.fillStyle = textPrimary;
    ctx.font = '800 48px system-ui, sans-serif';
    ctx.fillText(opts.title, width / 2, 144);
    ctx.fillStyle = textSecondary;
    ctx.font = '500 26px system-ui, sans-serif';
    const meta = `共 ${formatNumber(opts.totalCount)} 張 · ${opts.activeDays} 天參戰 · ${formatNumber(opts.items.length)} 人${
      opts.showCost && opts.totalCost > 0 ? ` · ${opts.currencySymbol}${formatNumber(opts.totalCost)}` : ''
    }`;
    ctx.fillText(meta, width / 2, 188);

    const gridTop = 228;
    const gap = 24;
    const cellW = (width - 48 * 2 - gap * 2) / 3;
    const cellH = 330;

    pageItems.forEach((item, idx) => {
      const col = idx % 3;
      const row = Math.floor(idx / 3);
      const l = 48 + col * (cellW + gap);
      const t = gridTop + row * (cellH + gap);

      drawRoundedRect(ctx, l, t, cellW, cellH, 20);
      ctx.fillStyle = cardBg;
      ctx.fill();

      const photoPad = 14;
      const photoSize = cellW - photoPad * 2;
      const px = l + photoPad;
      const py = t + photoPad;

      ctx.save();
      drawRoundedRect(ctx, px, py, photoSize, photoSize, 12);
      ctx.clip();
      const img = loadedImages[idx];
      if (img) {
        drawCoverImage(ctx, img, px, py, photoSize, photoSize);
      } else {
        ctx.fillStyle = item.colorCss;
        ctx.fillRect(px, py, photoSize, photoSize);
        ctx.fillStyle = '#FFFFFF';
        ctx.font = '800 84px system-ui, sans-serif';
        ctx.textAlign = 'center';
        ctx.textBaseline = 'middle';
        ctx.fillText(item.name.slice(0, 1), px + photoSize / 2, py + photoSize / 2);
      }
      ctx.restore();

      drawRoundedRect(ctx, px, py, photoSize, photoSize, 12);
      ctx.strokeStyle = item.colorCss;
      ctx.lineWidth = 4;
      ctx.stroke();

      drawRoundedRect(ctx, px + 10, py + 10, 56, 38, 12);
      ctx.fillStyle = item.colorCss;
      ctx.fill();
      ctx.fillStyle = '#FFFFFF';
      ctx.font = '800 22px system-ui, sans-serif';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'alphabetic';
      ctx.fillText(`#${item.rank}`, px + 38, py + 36);

      ctx.fillStyle = textPrimary;
      ctx.font = '700 26px system-ui, sans-serif';
      ctx.fillText(truncate(item.name, 10), l + cellW / 2, py + photoSize + 36);

      const subParts: string[] = [];
      if (opts.showCount) subParts.push(`${formatNumber(item.count)} 張`);
      if (opts.showPercentage) subParts.push(`${Math.round(item.percentage)}%`);
      ctx.fillStyle = textSecondary;
      ctx.font = '700 22px system-ui, sans-serif';
      ctx.fillText(subParts.join(' · '), l + cellW / 2, py + photoSize + 66);
    });
  } else {
    // Report template
    drawRoundedRect(ctx, pad, 64, width - pad * 2, 436, 36);
    ctx.fillStyle = cardBg;
    ctx.fill();

    ctx.textAlign = 'center';
    ctx.fillStyle = accent;
    ctx.font = '700 30px system-ui, sans-serif';
    ctx.fillText(`${opts.periodLabel} · ${opts.title}`, width / 2, 122);

    const top = pageItems[0];
    if (top) {
      drawCircleAvatar(ctx, width / 2, 250, 92, top.colorCss, top.name, loadedImages[0]);
      ctx.fillStyle = textPrimary;
      ctx.font = '800 44px system-ui, sans-serif';
      ctx.fillText(`No.1 ${top.name}`, width / 2, 404);
      ctx.fillStyle = textSecondary;
      ctx.font = '500 28px system-ui, sans-serif';
      const sub = `${opts.showGroupName && top.groupName ? `${top.groupName} · ` : ''}${formatNumber(top.count)} 張 (${top.percentage.toFixed(1)}%)`;
      ctx.fillText(sub, width / 2, 452);
    }

    const tileGap = 24;
    const tileW = (width - pad * 2 - tileGap) / 2;
    const tileH = 170;
    const tileTop = 532;
    const tiles: Array<[string, string]> = [
      ['總拍攝張數', `${formatNumber(opts.totalCount)} 張`],
      ['出勤參戰天數', `${opts.activeDays} 天`],
      ['總人數', `${formatNumber(opts.items.length)} 人`],
      opts.showCost
        ? ['總花費金額', `${opts.currencySymbol}${formatNumber(opts.totalCost)}`]
        : [
            '平均單日張數',
            opts.activeDays > 0 ? `${(opts.totalCount / opts.activeDays).toFixed(1)} 張` : '—',
          ],
    ];
    tiles.forEach(([k, v], i) => {
      const col = i % 2;
      const row = Math.floor(i / 2);
      const l = pad + col * (tileW + tileGap);
      const t = tileTop + row * (tileH + tileGap);
      drawRoundedRect(ctx, l, t, tileW, tileH, 28);
      ctx.fillStyle = cardBg;
      ctx.fill();
      ctx.textAlign = 'left';
      ctx.fillStyle = textSecondary;
      ctx.font = '500 26px system-ui, sans-serif';
      ctx.fillText(k, l + 34, t + 58);
      ctx.fillStyle = textPrimary;
      ctx.font = '800 46px system-ui, sans-serif';
      ctx.fillText(v, l + 34, t + 126);
    });

    const miniTop = tileTop + tileH * 2 + tileGap + 30;
    const miniH = height - 88 - miniTop;
    drawRoundedRect(ctx, pad, miniTop, width - pad * 2, miniH, 32);
    ctx.fillStyle = cardBg;
    ctx.fill();

    const miniItems = pageItems.slice(0, 4);
    const maxC = Math.max(1, ...miniItems.map((x) => x.count));
    const rowH = (miniH - 32) / 4;
    miniItems.forEach((item, idx) => {
      const cy = miniTop + 16 + idx * rowH + rowH / 2;
      drawCircleAvatar(ctx, pad + 58, cy, 28, item.colorCss, item.name, loadedImages[idx]);
      ctx.textAlign = 'left';
      ctx.fillStyle = textPrimary;
      ctx.font = '700 30px system-ui, sans-serif';
      ctx.fillText(`#${item.rank} ${truncate(item.name, 12)}`, pad + 106, cy - 6);
      ctx.textAlign = 'right';
      ctx.fillStyle = textSecondary;
      ctx.font = '700 28px system-ui, sans-serif';
      ctx.fillText(`${formatNumber(item.count)} 張`, width - pad - 34, cy - 6);

      const barL = pad + 106;
      const barW = width - pad - 34 - barL;
      drawRoundedRect(ctx, barL, cy + 12, barW, 12, 6);
      ctx.fillStyle = trackColor;
      ctx.fill();
      drawRoundedRect(ctx, barL, cy + 12, Math.max(12, barW * (item.count / maxC)), 12, 6);
      ctx.fillStyle = item.colorCss;
      ctx.fill();
    });
  }

  // Footer watermark (no personal author stamp)
  const totalPages = getShareCardTotalPages(opts);
  const footerText =
    totalPages > 1 && !showAllInOne ? `Chekmilog · 第 ${pageIndex + 1} / ${totalPages} 頁` : 'Chekmilog';
  ctx.textAlign = 'center';
  ctx.fillStyle = textSecondary;
  ctx.font = '700 26px system-ui, sans-serif';
  ctx.fillText(footerText, width / 2, height - 36);

  return canvas;
}
