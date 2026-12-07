// The report's shareable image: a tall (1080 wide, as high as its tiles) bento of rounded tiles in the theme's
// colors (the kit's roles, read from the page, light or dark as the app is), in the kit's font, with
// a few of the kit's shapes behind. Drawn on a canvas while the app is open; the PNG goes to the
// native side (Shield.shareImage) for the clipboard or the share sheet.
import { shapePath } from '@beedywool/kit/lib/shapes';
import { bucket, dayLabel, dayShort, duration, hourLabel, type Balance, type Peak, type WeekDay } from './report';

export interface BentoInput {
    /** "Week 49" */
    title: string;
    /** "Nov 30 – Dec 6" */
    range: string;
    avg: number | null;
    /** The daily average's change from last week, ms; null without last week */
    delta: number | null;
    days: WeekDay[];
    /** The top apps (up to 5): name, icon (a data URL or ''), the week's time */
    top: { label: string; icon: string; ms: number }[];
    /** ms per hour, per weekday (null: no data that day) */
    grid: (number[] | null)[];
    peak: Peak | null;
    balance: Balance | null;
}

export const BENTO_W = 1080;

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
    const icons = await Promise.all(b.top.slice(0, 5).map((a) => image(a.icon)));

    // Every size first, so the canvas is exactly as high as the tiles
    const pad = 72; // page edge
    const gap = 28; // between tiles
    const P = 56; // inside a tile
    const inner = BENTO_W - pad * 2;
    const half = (inner - gap) / 2;
    const apps = b.top.slice(0, 5);
    const H = {
        head: 300,
        hero: 380,
        pair: 270,
        chart: 560,
        peak: 640,
        apps: P + 60 + Math.max(1, apps.length) * 112 + P - 16,
        balance: 330,
    };
    const height = pad + H.head + H.hero + H.pair + H.chart + H.peak + H.apps + H.balance + gap * 6 + pad;

    const cv = document.createElement('canvas');
    cv.width = BENTO_W;
    cv.height = height;
    const g = cv.getContext('2d');
    if (!g) throw new Error('No canvas.');
    g.textBaseline = 'alphabetic';

    // The page, and the kit's shapes behind the header only (never between tiles)
    g.fillStyle = c.surface;
    g.fillRect(0, 0, BENTO_W, height);
    shape(g, 'cookie', 940, 150, 190, c.pc, 0.4);
    shape(g, 'flower', 740, 250, 70, c.tc, 0.3);

    // Header: the brand, the week, its dates
    let y = pad;
    g.save();
    g.letterSpacing = '6px';
    text(g, 'SHIELD', pad, y + 40, 32, c.onSv, 600);
    g.restore();
    text(g, b.title, pad, y + 150, 104, c.onSurface, 500);
    text(g, b.range, pad, y + 216, 42, c.onSv);
    y += H.head;

    // Hero: the daily average and its change
    tile(g, pad, y, inner, H.hero, c.pc, 56);
    text(g, 'Daily screen time', pad + P, y + P + 34, 38, c.onPc, 500);
    text(g, b.avg == null ? 'No data' : duration(b.avg), pad + P - 4, y + 216, 128, c.onPc, 500, inner - P * 2);
    if (b.delta != null && b.avg != null) {
        const m = Math.round(Math.abs(b.delta) / 60e3);
        const name = m === 0 ? 'trending_flat' : b.delta < 0 ? 'trending_down' : 'trending_up';
        const words =
            m === 0
                ? 'Same as last week'
                : `${duration(Math.abs(b.delta))} ${b.delta < 0 ? 'less' : 'more'} than last week`;
        g.font = `500 34px ${FONT}`;
        const w = g.measureText(words).width + 48 + 24 + 40;
        g.save();
        g.globalAlpha = 0.14;
        tile(g, pad + P, y + H.hero - P - 56, w, 56, c.onPc, 28);
        g.restore();
        icon(g, name, pad + P + 20, y + H.hero - P - 14, 36, c.onPc);
        text(g, words, pad + P + 72, y + H.hero - P - 16, 34, c.onPc, 500);
    }
    y += H.hero + gap;

    // Two facts: the week's total and its busiest day
    const known = b.days.filter((d) => d.ms != null);
    const total = known.reduce((a, d) => a + (d.ms ?? 0), 0);
    const most = known.reduce<WeekDay | null>((m, d) => (m == null || (d.ms ?? 0) > (m.ms ?? 0) ? d : m), null);
    const fact = (x: number, fill: string, ink: string, label: string, value: string, line: string) => {
        tile(g, x, y, half, H.pair, fill, 56);
        text(g, label, x + P - 8, y + P + 26, 32, ink, 500, half - P * 2);
        let size = 64;
        g.font = `500 ${size}px ${FONT}`;
        while (size > 40 && g.measureText(value).width > half - P * 2) g.font = `500 ${(size -= 2)}px ${FONT}`;
        text(g, value, x + P - 6, y + P + 112, size, ink, 500, half - P * 2);
        if (line) text(g, line, x + P - 8, y + H.pair - P + 8, 30, ink, 400, half - P * 2);
    };
    fact(pad, c.secc, c.onSecc, 'This week', known.length ? duration(total) : '–', 'Screen time in all');
    fact(
        pad + half + gap,
        c.tc,
        c.onTc,
        'Most used day',
        most?.ms ? dayLabel(most.key).split(',')[0]! : '–',
        most?.ms ? duration(most.ms) : ''
    );
    y += H.pair + gap;

    // The week's bars with their times, the usual behind them, the average as a dashed line
    tile(g, pad, y, inner, H.chart, c.sc, 56);
    text(g, 'Every day', pad + P, y + P + 30, 36, c.onSurface, 500);
    const top = y + P + 80;
    const base = y + H.chart - P - 104;
    const plotH = base - top;
    const max = Math.max(1, ...b.days.map((d) => Math.max(d.ms ?? 0, d.usual ?? 0)), b.avg ?? 0);
    const colW = (inner - P * 2) / 7;
    const hatch = stripes(g, c.primary);
    const short = (ms: number) => {
        const m = Math.round(ms / 60e3);
        return m < 60 ? `${m}m` : `${Math.floor(m / 60)}h${m % 60 ? String(m % 60).padStart(2, '0') : ''}`;
    };
    if (b.avg) {
        const ay = base - (b.avg / max) * plotH;
        g.save();
        g.strokeStyle = c.onSurface;
        g.globalAlpha = 0.6;
        g.lineWidth = 4;
        g.setLineDash([16, 12]);
        g.beginPath();
        g.moveTo(pad + P - 16, ay);
        g.lineTo(pad + inner - P + 16, ay);
        g.stroke();
        g.restore();
    }
    b.days.forEach((d, i) => {
        const cx = pad + P + colW * i + colW / 2;
        if (d.usual) {
            const h = Math.max(8, (d.usual / max) * plotH);
            g.save();
            g.globalAlpha = 0.28;
            tile(g, cx - 42, base - h, 84, h, c.onSv, 24);
            g.fillStyle = hatch;
            g.globalAlpha = 0.35;
            g.beginPath();
            g.roundRect(cx - 42, base - h, 84, h, 24);
            g.fill();
            g.restore();
        }
        g.textAlign = 'center';
        if (d.ms != null) {
            const h = Math.max(12, (d.ms / max) * plotH);
            tile(g, cx - 28, base - h, 56, h, c.primary, 22);
        }
        text(g, dayShort(d.key).charAt(0), cx, base + 52, 32, c.onSurface, 500);
        if (d.ms != null) text(g, short(d.ms), cx, base + 96, 28, c.onSv);
        g.textAlign = 'left';
    });
    y += H.chart + gap;

    // Peak hours: hour × day, four shades of minutes used, the busiest hour outlined
    tile(g, pad, y, inner, H.peak, c.sc, 56);
    text(g, 'Peak hours', pad + P, y + P + 30, 36, c.onSurface, 500);
    if (b.peak) {
        g.textAlign = 'right';
        text(
            g,
            `${hourLabel(b.peak.hour)} · ${duration(b.peak.ms)} a day`,
            pad + inner - P,
            y + P + 30,
            32,
            c.onSv,
            500
        );
        g.textAlign = 'left';
    }
    const labelW = 52;
    const gx = pad + P + labelW;
    const gw = inner - P * 2 - labelW;
    const cell = gw / 24;
    const rowH = 52;
    const gy = y + P + 80;
    // A shade: the primary over the empty cell at 0, 30, 62 or 100 % (the page's PeakGrid mixes)
    const cellFill = (x: number, cy: number, w: number, h: number, k: number) => {
        tile(g, x, cy, w, h, c.sch, 6);
        if (!k) return;
        g.save();
        g.globalAlpha = [0, 0.3, 0.62, 1][k]!;
        tile(g, x, cy, w, h, c.primary, 6);
        g.restore();
    };
    for (let d = 0; d < 7; d++) {
        const ry = gy + d * rowH;
        const day = b.days[d];
        text(g, day ? dayShort(day.key).charAt(0) : '', pad + P, ry + 36, 28, c.onSv, 500);
        const hours = b.grid[d];
        for (let h = 0; h < 24; h++) {
            const x = gx + h * cell + 2;
            const w = cell - 4;
            if (!hours) {
                g.save();
                g.strokeStyle = c.outlineV;
                g.setLineDash([6, 6]);
                g.lineWidth = 2;
                g.beginPath();
                g.roundRect(x + 1, ry + 7, w - 2, rowH - 16, 6);
                g.stroke();
                g.restore();
                continue;
            }
            cellFill(x, ry + 6, w, rowH - 14, bucket(hours[h] ?? 0));
        }
    }
    if (b.peak) {
        g.save();
        g.strokeStyle = c.onSurface;
        g.lineWidth = 3;
        g.beginPath();
        g.roundRect(gx + b.peak.hour * cell, gy, cell, rowH * 7 - 4, 10);
        g.stroke();
        g.restore();
    }
    const ty = gy + rowH * 7 + 36;
    g.textAlign = 'center';
    for (const h of [0, 6, 12, 18, 24]) text(g, String(h), gx + h * cell, ty, 26, c.onSv);
    g.textAlign = 'left';
    // Legend: the four shades
    const ly = ty + 56;
    const names = ['0–15', '15–30', '30–45', '45–60 min'];
    let lx = pad + P;
    names.forEach((n, k) => {
        cellFill(lx, ly - 24, 28, 28, k);
        lx += 40 + text(g, n, lx + 40, ly, 26, c.onSv) + 36;
    });
    y += H.peak + gap;

    // Top apps: icon, name, time, and a bar against the first
    tile(g, pad, y, inner, H.apps, c.sc, 56);
    text(g, 'Top apps', pad + P, y + P + 30, 36, c.onSurface, 500);
    const first = Math.max(1, apps[0]?.ms ?? 1);
    apps.forEach((a, i) => {
        const ry = y + P + 70 + i * 112;
        const img = icons[i];
        g.save();
        g.beginPath();
        g.roundRect(pad + P, ry, 84, 84, 26);
        g.clip();
        if (img) g.drawImage(img, pad + P, ry, 84, 84);
        else {
            g.fillStyle = c.pc;
            g.fillRect(pad + P, ry, 84, 84);
        }
        g.restore();
        if (!img) {
            g.textAlign = 'center';
            text(g, a.label.charAt(0), pad + P + 42, ry + 58, 40, c.onPc, 600);
            g.textAlign = 'left';
        }
        const tx = pad + P + 112;
        const tw = inner - P * 2 - 112;
        g.textAlign = 'right';
        const tW = text(g, duration(a.ms), pad + inner - P, ry + 36, 32, c.onSv, 500);
        g.textAlign = 'left';
        text(g, a.label, tx, ry + 36, 36, c.onSurface, 500, tw - tW - 24);
        tile(g, tx, ry + 58, tw, 16, c.sch, 8);
        tile(g, tx, ry + 58, Math.max(16, (tw * a.ms) / first), 16, c.primary, 8);
    });
    if (!apps.length) text(g, 'No apps yet', pad + P, y + P + 120, 34, c.onSv);
    y += H.apps + gap;

    // Screen balance: on and off while awake, a day
    tile(g, pad, y, inner, H.balance, c.secc, 56);
    text(g, 'While awake, a day', pad + P, y + P + 30, 36, c.onSecc, 500);
    const bal = b.balance;
    if (bal && bal.on + bal.off > 0) {
        const bw = inner - P * 2;
        const on = bal.on / (bal.on + bal.off);
        const by = y + P + 74;
        tile(g, pad + P, by, bw, 28, c.surface, 14);
        tile(g, pad + P, by, Math.max(28, bw * on), 28, c.primary, 14);
        const vy = y + H.balance - P - 8;
        text(g, 'Screen on', pad + P, vy - 50, 30, c.onSecc);
        text(g, duration(bal.on), pad + P, vy, 46, c.onSecc, 500);
        g.textAlign = 'right';
        text(g, 'Screen off', pad + inner - P, vy - 50, 30, c.onSecc);
        text(g, duration(bal.off), pad + inner - P, vy, 46, c.onSecc, 500);
        g.textAlign = 'left';
    } else text(g, 'No data', pad + P, y + P + 120, 40, c.onSecc, 500);

    return cv.toDataURL('image/png');
}
