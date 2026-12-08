// Shield's own icon names, on top of the kit's (BASE_ICONS in @beedywool/kit/lib/icons.ts). Add a
// name here (one `name: 'ligature',` per line) and run `npm run icons` in web/.
import type { IconMap } from '@beedywool/kit';

export const ICONS = {
    // The app and its sections
    guard: 'shield',
    limits: 'hourglass_empty',
    stats: 'bar_chart',
    // The watched apps (Material symbols, not the brands' marks)
    instagram: 'photo_camera',
    youtube: 'smart_display',
    tiktok: 'music_note',
    facebook: 'thumb_up',
    snapchat: 'chat_bubble',
    // Limits, wait screen, stats
    breathe: 'self_improvement',
    today: 'today',
    opens: 'touch_app',
    apps: 'grid_view',
    // Strict mode and phone access
    nfc: 'nfc',
    contactless: 'contactless',
    accessibility: 'accessibility_new',
    phone: 'phone_android',
    emergency: 'lock_clock',
    timer: 'timer',
    backup: 'backup',
    restore: 'settings_backup_restore',
    // Modes: the card, the app list's boxes, and the icons a mode may take (MODE_ICONS in config.ts)
    modes: 'do_not_disturb_on',
    checked: 'check_box',
    unchecked: 'check_box_outline_blank',
    focus: 'center_focus_strong',
    work: 'work',
    sleep: 'bedtime',
    school: 'school',
    book: 'menu_book',
    sport: 'fitness_center',
    family: 'family_restroom',
    drive: 'directions_car',
    // The screen-time report: its section, cards, changes and the usage access row
    report: 'insights',
    balance: 'contrast',
    trendUp: 'trending_up',
    trendDown: 'trending_down',
    trendFlat: 'trending_flat',
    usage: 'data_usage',
    week: 'date_range',
} as const satisfies IconMap;

declare module '@beedywool/kit/lib/icons' {
    // eslint-disable-next-line @typescript-eslint/no-empty-object-type
    interface IconRegistry extends Record<keyof typeof ICONS, true> {}
}
