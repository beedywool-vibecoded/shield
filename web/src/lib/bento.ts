// The report's shareable image: a story-sized (1080 × 1920) bento of rounded tiles in the theme's
// colors (the kit's roles, read from the page, light or dark as the app is), in the kit's font, with
// a few of the kit's shapes behind. Drawn on a canvas while the app is open; the PNG goes to the
// native side (Shield.shareImage) for the clipboard or the share sheet.
import { shapePath } from '@beedywool/kit/lib/shapes';
import { dayShort, duration, hourLabel, type Balance, type Peak, type WeekDay } from './report';

export interface BentoInput {
    /** "Week 49" */
    title: string;
    /** "Nov 30 – Dec 6" */
    range: string;
    avg: number | null;
    /** The daily average's change from last week, ms; null without last week */
    delta: number | null;
    days: WeekDay[];
    /** The top 3 apps: name, icon (a data URL or ''), time */
    top: { label: string; icon: string; ms: number }[];
    peak: Peak | null;
    balance: Balance | null;
    /** Feeds and apps Shield blocked that week */
    blocks: number;
}

export const BENTO_W = 1080;
export const BENTO_H = 1920;
const FONT = "'Google Sans Flex', 'Google Sans', 'Roboto Flex', system-ui, sans-serif";
const ICONS = "'Material Symbols Rounded'";

type Ctx = CanvasRenderingContext2D;

function roles() {
    const cs = getComputedStyle(document.documentElement);
    const v = (n: string) => cs.getPropertyValue(`--${n}`).trim();
    return {
        surface: v('surface'),
        sc: v('sc'),
        sch: v('sch'),
        schh: v('schh'),
        primary: v('primary'),
        onPrimary: v('on-primary'),
        pc: v('pc'),
        onPc: v('on-pc'),
        secc: v('secc'),
        onSecc: v('on-secc'),
        tc: v('tc'),
        onTc: v('on-tc'),
        onSurface: v('on-surface'),
        onSv: v('on-sv'),
        outlineV: v('outline-v'),
    };
}

function tile(g: Ctx, x: number, y: number, w: number, h: number, fill: string, r = 48) {
    g.fillStyle = fill;
    g.beginPath();
    g.roundRect(x, y, w, h, r);
    g.fill();
}

function text(g: Ctx, s: string, x: number, y: number, size: number, color: string, weight = 400, maxW = 0) {
    g.font = `${weight} ${size}px ${FONT}`;
    g.fillStyle = color;
    let t = s;
    if (maxW && g.measureText(t).width > maxW) {
        while (t.length > 1 && g.measureText(`${t}…`).width > maxW) t = t.slice(0, -1);
        t = `${t.trimEnd()}…`;
    }
    g.fillText(t, x, y);
    return g.measureText(t).width;
}

function icon(g: Ctx, name: string, x: number, y: number, size: number, color: string) {
    g.font = `${size}px ${ICONS}`;
    g.fillStyle = color;
    g.fillText(name, x, y);
}

function shape(
    g: Ctx,
    kind: Parameters<typeof shapePath>[0],
    cx: number,
    cy: number,
    r: number,
    fill: string,
    alpha = 1
) {
    g.save();
    g.globalAlpha = alpha;
    g.fillStyle = fill;
    g.fill(new Path2D(shapePath(kind, cx, cy, r, 180)));
    g.restore();
}

async function image(src: string): Promise<HTMLImageElement | null> {
    if (!src) return null;
    const img = new Image();
    img.src = src;
    try {
        await img.decode();
        return img;
    } catch {
        return null;
    }
}

/** Diagonal stripes in a color: the "usual for this weekday" behind each bar */
function stripes(g: Ctx, color: string): CanvasPattern | string {
    const c = document.createElement('canvas');
    c.width = c.height = 20;
    const p = c.getContext('2d');
    if (!p) return color;
    p.strokeStyle = color;
    p.lineWidth = 5;
    p.beginPath();
    for (const o of [-20, 0, 20]) {
        p.moveTo(o, 20);
        p.lineTo(o + 20, 0);
    }
    p.stroke();
    return g.createPattern(c, 'repeat') ?? color;
}

export async function renderBento(b: BentoInput): Promise<string> {
    await Promise.all([
        document.fonts.load(`500 100px ${FONT}`),
        document.fonts.load(`400 40px ${FONT}`),
        document.fonts.load(`40px ${ICONS}`),
    ]).catch(() => {});
    const c = roles();
    const cv = document.createElement('canvas');
    cv.width = BENTO_W;
    cv.height = BENTO_H;
    const g = cv.getContext('2d');
    if (!g) throw new Error('No canvas.');
    g.textBaseline = 'alphabetic';

    // The page and a few of the kit's shapes behind the tiles
    g.fillStyle = c.surface;
    g.fillRect(0, 0, BENTO_W, BENTO_H);
    shape(g, 'cookie', 930, 150, 300, c.pc, 0.75);
    shape(g, 'flower', 120, 1860, 260, c.secc, 0.9);
    shape(g, 'sunny', 1040, 1180, 150, c.tc, 0.6);

    const pad = 64;
    const gap = 28;
    const inner = BENTO_W - pad * 2;

    // Header: the brand, the week, its dates
    g.save();
    g.letterSpacing = '6px';
    text(g, 'SHIELD', pad, 118, 32, c.onSv, 600);
    g.restore();
    text(g, b.title, pad, 222, 100, c.onSurface, 500);
    text(g, b.range, pad, 284, 42, c.onSv);

    // Hero: the daily average and its change
    let y = 324;
    tile(g, pad, y, inner, 330, c.pc, 56);
    text(g, 'Daily screen time', pad + 56, y + 84, 38, c.onPc, 500);
    text(g, b.avg == null ? 'No data' : duration(b.avg), pad + 52, y + 216, 128, c.onPc, 500, inner - 100);
    if (b.delta != null && b.avg != null) {
        const m = Math.round(Math.abs(b.delta) / 60e3);
        const name = m === 0 ? 'trending_flat' : b.delta < 0 ? 'trending_down' : 'trending_up';
        const words =
            m === 0
                ? 'Same as last week'
                : `${duration(Math.abs(b.delta))} ${b.delta < 0 ? 'less' : 'more'} than last week`;
        g.font = `500 34px ${FONT}`;
        const w = g.measureText(words).width + 56 + 40 + 28;
        g.save();
        g.globalAlpha = 0.14;
        tile(g, pad + 52, y + 248, w, 56, c.onPc, 28);
        g.restore();
        icon(g, name, pad + 72, y + 290, 36, c.onPc);
        text(g, words, pad + 120, y + 288, 34, c.onPc, 500);
    }

    // The week's bars, the usual behind them, the average as a dashed line
    y += 330 + gap;
    const chartH = 440;
    tile(g, pad, y, inner, chartH, c.sc, 56);
    text(g, 'Every day', pad + 56, y + 76, 36, c.onSv, 500);
    const top = y + 118;
    const base = y + chartH - 96;
    const plotH = base - top;
    const max = Math.max(1, ...b.days.map((d) => Math.max(d.ms ?? 0, d.usual ?? 0)), b.avg ?? 0);
    const colW = (inner - 112) / 7;
    const hatch = stripes(g, c.primary);
    b.days.forEach((d, i) => {
        const cx = pad + 56 + colW * i + colW / 2;
        if (d.usual) {
            const h = Math.max(8, (d.usual / max) * plotH);
            g.save();
            g.globalAlpha = 0.28;
            tile(g, cx - 44, base - h, 88, h, c.onSv, 24);
            g.fillStyle = hatch;
            g.globalAlpha = 0.35;
            g.beginPath();
            g.roundRect(cx - 44, base - h, 88, h, 24);
            g.fill();
            g.restore();
        }
        if (d.ms != null) {
            const h = Math.max(12, (d.ms / max) * plotH);
            tile(g, cx - 30, base - h, 60, h, c.primary, 22);
        }
        g.textAlign = 'center';
        text(g, dayShort(d.key).charAt(0), cx, base + 62, 34, c.onSv, 500);
        g.textAlign = 'left';
    });
    if (b.avg) {
        const ay = base - (b.avg / max) * plotH;
        g.save();
        g.strokeStyle = c.onSurface;
        g.globalAlpha = 0.7;
        g.lineWidth = 4;
        g.setLineDash([16, 12]);
        g.beginPath();
        g.moveTo(pad + 40, ay);
        g.lineTo(pad + inner - 40, ay);
        g.stroke();
        g.restore();
    }

    // Top apps (left), the busiest hour and the screen balance (right)
    y += chartH + gap;
    const rowH = 470;
    const leftW = 568;
    const rightX = pad + leftW + gap;
    const rightW = inner - leftW - gap;
    tile(g, pad, y, leftW, rowH, c.secc, 56);
    text(g, 'Top apps', pad + 48, y + 76, 36, c.onSecc, 500);
    const icons = await Promise.all(b.top.map((a) => image(a.icon)));
    b.top.slice(0, 3).forEach((a, i) => {
        const ry = y + 116 + i * 116;
        const img = icons[i];
        g.save();
        g.beginPath();
        g.roundRect(pad + 48, ry, 92, 92, 28);
        g.clip();
        if (img) g.drawImage(img, pad + 48, ry, 92, 92);
        else {
            g.fillStyle = c.pc;
            g.fillRect(pad + 48, ry, 92, 92);
        }
        g.restore();
        if (!img) {
            g.textAlign = 'center';
            text(g, a.label.charAt(0), pad + 94, ry + 62, 44, c.onPc, 600);
            g.textAlign = 'left';
        }
        text(g, a.label, pad + 164, ry + 42, 38, c.onSecc, 500, leftW - 164 - 40);
        text(g, duration(a.ms), pad + 164, ry + 84, 32, c.onSecc);
    });
    if (!b.top.length) text(g, 'No apps yet', pad + 48, y + 160, 36, c.onSecc);

    const half = (rowH - gap) / 2;
    tile(g, rightX, y, rightW, half, c.tc, 56);
    text(g, 'Busiest hour', rightX + 44, y + 70, 32, c.onTc, 500);
    text(g, b.peak ? hourLabel(b.peak.hour) : '–', rightX + 40, y + 172, 88, c.onTc, 500);

    const by = y + half + gap;
    tile(g, rightX, by, rightW, half, c.sc, 56);
    text(g, 'Screen off, awake', rightX + 44, by + 70, 32, c.onSv, 500, rightW - 88);
    const bal = b.balance;
    const share = bal && bal.on + bal.off > 0 ? bal.off / (bal.on + bal.off) : null;
    text(g, share == null ? '–' : `${Math.round(share * 100)}%`, rightX + 40, by + 160, 80, c.onSurface, 500);
    if (share != null) {
        const bw = rightW - 88;
        tile(g, rightX + 44, by + 184, bw, 18, c.secc, 9);
        tile(g, rightX + 44, by + 184, Math.max(18, bw * (1 - share)), 18, c.primary, 9);
    }

    // What Shield blocked that week
    y += rowH + gap;
    const lastH = BENTO_H - pad - y;
    tile(g, pad, y, inner, lastH, c.sch, 56);
    shape(g, 'cookie', pad + 48 + 56, y + lastH / 2, 58, c.pc);
    g.textAlign = 'center';
    icon(g, 'shield', pad + 104, y + lastH / 2 + 24, 48, c.onPc);
    g.textAlign = 'left';
    const n = b.blocks;
    text(
        g,
        n === 1 ? '1 block by Shield' : `${n} blocks by Shield`,
        pad + 196,
        y + lastH / 2 - 4,
        44,
        c.onSurface,
        500
    );
    text(g, 'Short-video feeds and apps', pad + 196, y + lastH / 2 + 44, 32, c.onSv);

    return cv.toDataURL('image/png');
}
