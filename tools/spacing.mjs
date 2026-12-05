// Spacing check for tools/screenshots.mjs: measures the open page (or dialog) in the browser, from
// computed styles and bounding boxes, against the kit's design.md §4 and §5 numbers. Each check is
// { where, what, want, got, ok }; misses are printed as they are found and every check goes to
// <out>/spacing.json for docs/audit-<version>.md.
//   §5 main column 16 16 96 (phone) / 24 32 48 (desktop); blocks of a page, cards in a column and
//      columns 16 apart; card padding 20 22; card head gap 12 and 12 under it; rows in a card from
//      gap (no sibling margins); settings rows 14 0 (4 under a head), gap 16; buttons side by side 8.
//   §4 linked lists: 20 20 6 6 / 6 / 6 6 20 20, 2 apart; rows of one list the same height.
//   Rows (SwitchRow, .list-row): at least 64 high, 8 14 padding, 14 between icon, text and control,
//   the icon centred on the row. Card heads: the icon centred on the title. Cards never stretched.
import { writeFileSync, readFileSync, existsSync } from 'node:fs';
import { join } from 'node:path';

/* global document, getComputedStyle, innerWidth */
function measure() {
    const checks = [];
    const n = (v) => Math.round(parseFloat(v) || 0);
    const add = (where, what, want, got) =>
        checks.push({ where, what, want: String(want), got: String(got), ok: String(want) === String(got) });
    const near = (where, what, a, b, tol = 1) =>
        checks.push({
            where,
            what,
            want: `<= ${tol}`,
            got: String(Math.abs(Math.round(a - b))),
            ok: Math.abs(a - b) <= tol,
        });
    const shown = (el) => el.getClientRects().length > 0 && el.getBoundingClientRect().height > 0.5;
    const pad = (cs) => [cs.paddingTop, cs.paddingRight, cs.paddingBottom, cs.paddingLeft].map(n).join(' ');
    const name = (el) =>
        (el.querySelector('h2, .t, .grow > :first-child')?.textContent ?? el.className)
            .trim()
            .replace(/\s+/g, ' ')
            .slice(0, 28);
    const kids = (el) => [...el.children].filter(shown);
    const vgaps = (list) =>
        list.slice(1).map((c, i) => Math.round(c.getBoundingClientRect().top - list[i].getBoundingClientRect().bottom));
    const phone = innerWidth <= 760;
    const dialog = [...document.querySelectorAll('dialog[open]')].pop();

    // Margins between siblings (design.md §5): only a margin that pulls something to an edge is fine
    const margins = (where, list) => {
        for (const c of list) {
            const cs = getComputedStyle(c);
            for (const side of ['Top', 'Bottom']) {
                const m = n(cs[`margin${side}`]);
                if (m !== 0) add(where, `margin-${side.toLowerCase()} on ${name(c)}`, 0, m);
            }
        }
    };

    if (!dialog) {
        const main = document.querySelector('.main-col');
        add('page', 'main column padding', phone ? '16 16 96 16' : '24 32 48 32', pad(getComputedStyle(main)));
        const page = document.querySelector('.page, .settings-page, main .content > *');
        if (page) {
            const blocks = kids(page);
            add('page', 'gap between blocks (computed)', 16, n(getComputedStyle(page).rowGap));
            vgaps(blocks).forEach((g, i) => add('page', `block ${i + 1} to ${i + 2}`, 16, g));
            margins('page', blocks);
        }
        for (const cols of document.querySelectorAll('.page-cols, .cols')) {
            if (!shown(cols)) continue;
            const cs = getComputedStyle(cols);
            add('columns', 'gap', 16, n(cs.columnGap));
            // Chromium reports flex-start as "flow-start" in some versions: both keep the cards' heights
            if (!phone && innerWidth > 900)
                add(
                    'columns',
                    'cards keep their height (align-items)',
                    'flex-start',
                    cs.alignItems.replace('flow-start', 'flex-start')
                );
            for (const col of kids(cols)) {
                const cards = kids(col);
                vgaps(cards).forEach((g, i) => add('columns', `${name(cards[i])} to ${name(cards[i + 1])}`, 16, g));
            }
        }
    }

    const scope = dialog ?? document;
    for (const card of scope.querySelectorAll('.card')) {
        if (!shown(card)) continue;
        const where = `card ${name(card)}`;
        const cs = getComputedStyle(card);
        add(where, 'padding', '20 22 20 22', pad(cs));
        const list = kids(card);
        const stack = card.classList.contains('stack');
        if (stack) {
            vgaps(list).forEach((g, i) =>
                checks.push({
                    where,
                    what: `${name(list[i])} to ${name(list[i + 1])}`,
                    want: 'gap',
                    got: String(g),
                    ok: true,
                })
            );
            margins(where, list);
        }
        // Not stretched: the last block ends where the padding starts
        const last = list[list.length - 1];
        if (last)
            near(
                where,
                'not stretched (last block to padding)',
                card.getBoundingClientRect().bottom - n(cs.paddingBottom),
                last.getBoundingClientRect().bottom + n(getComputedStyle(last).marginBottom),
                1
            );
        const head = card.querySelector(':scope > .card-head');
        if (head) {
            add(where, 'head gap', 12, n(getComputedStyle(head).columnGap));
            const next = list[list.indexOf(head) + 1];
            if (next) {
                // Under the head: 12 px (a settings row adds its own 4 px padding inside, as the kit's cards)
                const g = Math.round(next.getBoundingClientRect().top - head.getBoundingClientRect().bottom);
                add(where, 'space under the head', 12, g);
            }
            const icon = head.querySelector(':scope > .ms') ?? head.firstElementChild;
            const h2 = head.querySelector('h2');
            if (icon && h2) {
                const a = icon.getBoundingClientRect();
                const b = h2.getBoundingClientRect();
                near(where, 'head icon centred on the title', a.top + a.height / 2, b.top + b.height / 2, 1);
            }
        }
        // Settings rows
        const settings = [...card.querySelectorAll('.setting')].filter((r) => shown(r) && r.closest('.card') === card);
        settings.forEach((r, i) => {
            const rs = getComputedStyle(r);
            // After the head, or first of a group under a lead line (Settings' strict card): no line, 4 px
            const afterHead =
                r.previousElementSibling?.classList.contains('card-head') ||
                (r.parentElement.classList.contains('rows') && !r.previousElementSibling);
            add(where, `setting ${name(r)} padding`, afterHead ? '4 0 14 0' : '14 0 14 0', pad(rs));
            add(where, `setting ${name(r)} gap`, 16, n(rs.columnGap));
            add(
                where,
                `setting ${name(r)} line`,
                afterHead || (i === 0 && !r.previousElementSibling) ? '0' : '1',
                n(rs.borderTopWidth)
            );
            // M3 lists: a leading icon is centred on a two-line row, like SwitchRow's
            const ic = r.querySelector(':scope > .ms');
            const g = r.querySelector(':scope > .grow');
            if (ic && g) {
                const a = ic.getBoundingClientRect();
                const t = g.getBoundingClientRect();
                near(
                    where,
                    `setting ${name(r)} icon centred on its text`,
                    a.top + a.height / 2,
                    t.top + t.height / 2,
                    1
                );
            }
            const btns = [...r.querySelectorAll(':scope > .acts > .btn, :scope > .btn')].filter(shown);
            btns.slice(1).forEach((b, k) => {
                const pr = btns[k].getBoundingClientRect();
                const br = b.getBoundingClientRect();
                if (Math.abs(pr.top - br.top) < 2)
                    add(where, 'buttons side by side', 8, Math.round(br.left - pr.right));
            });
        });
    }

    // Linked lists and their rows
    for (const l of scope.querySelectorAll('.linked')) {
        if (!shown(l)) continue;
        const rows = kids(l);
        const where = `linked ${name(l.closest('.card') ?? l)}`;
        add(where, 'rows apart', 2, n(getComputedStyle(l).rowGap));
        vgaps(rows).forEach((g, i) => add(where, `row ${i + 1} to ${i + 2}`, 2, g));
        rows.forEach((r, i) => {
            const cs = getComputedStyle(r);
            const radii = [
                cs.borderTopLeftRadius,
                cs.borderTopRightRadius,
                cs.borderBottomRightRadius,
                cs.borderBottomLeftRadius,
            ]
                .map(n)
                .join(' ');
            const want =
                rows.length === 1
                    ? '20 20 20 20'
                    : i === 0
                      ? '20 20 6 6'
                      : i === rows.length - 1
                        ? '6 6 20 20'
                        : '6 6 6 6';
            add(where, `row ${i + 1} corners`, want, radii);
        });
        const hs = [...new Set(rows.map((r) => Math.round(r.getBoundingClientRect().height)))];
        checks.push({ where, what: 'row heights', want: 'one height', got: hs.join(' / '), ok: hs.length === 1 });
    }
    for (const r of scope.querySelectorAll('.sw, .list-row')) {
        if (!shown(r)) continue;
        const cs = getComputedStyle(r);
        const where = `row ${name(r)}`;
        checks.push({
            where,
            what: 'height',
            want: '>= 64',
            got: String(Math.round(r.getBoundingClientRect().height)),
            ok: r.getBoundingClientRect().height >= 63.5,
        });
        const p = pad(cs).split(' ');
        add(where, 'padding (top left)', '8 14', `${p[0]} ${p[3]}`);
        add(where, 'gap', 14, n(cs.columnGap));
        const ic = r.querySelector(':scope > .ms');
        if (ic) {
            const a = ic.getBoundingClientRect();
            const b = r.getBoundingClientRect();
            near(where, 'icon centred on the row', a.top + a.height / 2, b.top + b.height / 2, 1);
        }
    }

    // A dialog: the form's fields 16 apart, the actions 8 apart
    if (dialog) {
        for (const f of dialog.querySelectorAll('.form')) {
            add('dialog', 'form gap', 16, n(getComputedStyle(f).rowGap));
            vgaps(kids(f)).forEach((g, i) => add('dialog', `field ${i + 1} to ${i + 2}`, 16, g));
            margins('dialog form', kids(f));
        }
        const acts = [...dialog.querySelectorAll('footer .btn, .actions .btn')].filter(shown);
        acts.slice(1).forEach((b, k) => {
            const pr = acts[k].getBoundingClientRect();
            const br = b.getBoundingClientRect();
            if (Math.abs(pr.top - br.top) < 2) add('dialog', 'actions side by side', 8, Math.round(br.left - pr.right));
        });
    }
    return checks;
}

/** Measures the page as it is now; prints the misses; keeps every check in <out>/spacing.json under `label`. */
export async function spacing(p, label, out) {
    const checks = await p.evaluate(measure);
    const file = join(out, 'spacing.json');
    const all = existsSync(file) ? JSON.parse(readFileSync(file, 'utf8')) : {};
    all[label] = checks;
    writeFileSync(file, JSON.stringify(all, null, 1));
    const miss = checks.filter((c) => !c.ok);
    console.log(`spacing ${label}: ${checks.length} checks, ${miss.length} off`);
    for (const c of miss) console.log(`  OFF ${c.where} | ${c.what}: want ${c.want}, got ${c.got}`);
    return checks;
}
