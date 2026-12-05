package casa.mignon.shield

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

/**
 * Uninstall protection: a device admin with no policies (res/xml/device_admin.xml). Android won't
 * uninstall an app whose admin is active, and in strict mode the accessibility service leaves the
 * page that would deactivate it.
 */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.admin_disable_warning)
}
