import { createApp } from 'vue';
import { kit, appVersion, githubReleaseUpdater } from '@beedywool/kit';
import '@beedywool/kit/styles.css';
import './styles.css';
import App from './App.vue';
import { router } from './router';
import { APP, MARK, REPO, THEME } from './app';
import { ICONS } from './icons';
import { Shield } from './lib/shield';

// The kit's install. Shield is a Capacitor app on the phone: no service worker or install prompt
// (`pwa: false`, no App card), no sign-in, and its updates are the GitHub releases' APK, checked from
// Settings → About: a newer release is downloaded and Android's installer opens.
createApp(App)
    .use(router)
    .use(kit, {
        app: APP,
        mark: MARK,
        icons: ICONS,
        router,
        theme: THEME,
        pwa: false,
        settings: { auth: false, appCard: false },
        // A phone app, not a browser: the theme line says what System does
        text: { themeSaved: 'System follows the phone' },
        updates: githubReleaseUpdater({
            repo: REPO,
            current: appVersion(),
            install: (url) => Shield.installApk({ url }),
            open: (url) => Shield.openUrl({ url }),
        }),
    })
    .mount('#app');
