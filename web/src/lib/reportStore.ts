// The report's data while Shield is open: the day summaries (read from the native side, which first
// brings them up to date) and the icons of the apps shown. Kept here, so going back to the report
// shows it at once and refreshes it quietly (design.md §11); the icons are only the apps shown.
import { reactive } from 'vue';
import { Shield, type ReportData } from './shield';

export const report = reactive({
    data: null as ReportData | null,
    icons: {} as Record<string, string>,
    failed: false,
});

let loading: Promise<void> | null = null;

export function loadReport(): Promise<void> {
    loading ??= Shield.report()
        .then((d) => {
            report.data = d;
            report.failed = false;
        })
        .catch(() => {
            report.failed = true;
        })
        .finally(() => (loading = null));
    return loading;
}

/** The icons of these apps, read once each ('' for an app without one) */
export async function loadIcons(pkgs: string[]) {
    const missing = pkgs.filter((p) => !(p in report.icons));
    if (!missing.length) return;
    missing.forEach((p) => (report.icons[p] = ''));
    try {
        const { icons } = await Shield.reportIcons({ pkgs: missing });
        Object.assign(report.icons, icons);
    } catch {
        // No icons: the rows show the app's first letter
    }
}
