package dedeadend.killmyapps.util

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import dedeadend.killmyapps.App
import dedeadend.killmyapps.model.PKGName
import dedeadend.killmyapps.widget.BaseWidgetProvider
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object BackupManager {

    const val MIME_TYPE = "application/json"
    const val FORMAT_NAME = "killmyapps-backup"
    const val FORMAT_VERSION = 1
    private const val MAX_BACKUP_BYTES = 2 * 1024 * 1024
    private const val MAX_PACKAGE_COUNT = 10000

    @JvmStatic
    @Throws(IOException::class, BackupException::class)
    fun writeBackup(context: Context?, destination: Uri?) {
        requireBackgroundThread()
        if (context == null || destination == null) {
            throw IllegalArgumentException("Context and destination Uri are required.")
        }

        val jsonBytes: ByteArray = try {
            createBackupJson(context).toString(2).toByteArray(StandardCharsets.UTF_8)
        } catch (e: JSONException) {
            throw BackupException("Could not create the backup JSON.", e)
        }

        if (jsonBytes.size > MAX_BACKUP_BYTES) {
            throw BackupException("The backup is too large.")
        }

        val outputStream = try {
            context.contentResolver.openOutputStream(destination, "wt")
        } catch (_: IllegalArgumentException) {
            context.contentResolver.openOutputStream(destination, "w")
        } ?: throw IOException("Android could not open the selected destination file.")

        outputStream.use { out ->
            out.write(jsonBytes)
            out.flush()
        }
    }

    @JvmStatic
    @Throws(IOException::class, BackupException::class)
    fun readBackup(context: Context?, source: Uri?): BackupData {
        requireBackgroundThread()
        if (context == null || source == null) {
            throw IllegalArgumentException("Context and source Uri are required.")
        }

        val jsonText: String = context.contentResolver.openInputStream(source).use { stream ->
            if (stream == null) {
                throw IOException("Android could not open the selected backup file.")
            }
            ByteArrayOutputStream().use { output ->
                val buffer = ByteArray(8192)
                var read: Int
                var total = 0

                while (stream.read(buffer).also { read = it } != -1) {
                    total += read
                    if (total > MAX_BACKUP_BYTES) {
                        throw BackupException("The selected backup is too large.")
                    }
                    output.write(buffer, 0, read)
                }
                output.toString(StandardCharsets.UTF_8.name())
            }
        }

        val normalizedJsonText = if (jsonText.startsWith("\uFEFF")) jsonText.substring(1) else jsonText
        val root: JSONObject = try {
            JSONObject(normalizedJsonText)
        } catch (e: JSONException) {
            throw BackupException("The selected file is not valid JSON.", e)
        }

        return parseAndValidate(context, source, root)
    }

    @JvmStatic
    @JvmOverloads
    @Throws(BackupException::class)
    fun restoreBackup(context: Context?, backup: BackupData?, applyPostEffects: Boolean = true) {
        requireBackgroundThread()
        if (backup == null) {
            throw IllegalArgumentException("Backup data is required.")
        }
        val database = App.database
        val settings = App.settings
        if (database == null || settings == null) {
            throw BackupException("The app database or settings are not initialized.")
        }

        val previousPackages = database.getAllBlocking()
        val previousSettings = settings.all
        val newPackages = ArrayList<PKGName>(backup.packages.size)
        for (packageName in backup.packages) {
            newPackages.add(PKGName(packageName))
        }

        try {
            replacePackages(newPackages)
        } catch (e: RuntimeException) {
            throw BackupException("Could not restore the app selection. Existing data was kept.", e)
        }

        val updatedKeys = ArrayList<String>(backup.settings.keys)
        updatedKeys.add(App.SELECTION_MODE)

        try {
            val editor = settings.edit()
            for ((key, value) in backup.settings) {
                putPreferenceValue(editor, key, value)
            }
            editor.putInt(App.SELECTION_MODE, backup.selectionMode)

            if (!editor.commit()) {
                throw rollbackRestore(previousPackages, previousSettings, updatedKeys, null)
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: RuntimeException) {
            throw rollbackRestore(previousPackages, previousSettings, updatedKeys, e)
        }

        if (applyPostEffects) {
            App.handler?.post { applyPostRestoreEffects() }
        }
    }

    @JvmStatic
    fun applyPostRestoreEffects() {
        App.setAppThemeMode()
        if (App.settings?.getInt(App.KILLER_MODE, 1) != 3) {
            ShizukuPlusUtils.unbindService()
        }
        App.initAutoKillServicesAfterRestore()
        BaseWidgetProvider.refreshAllMultiWidgets(App.context)
    }

    private fun replacePackages(newPackages: List<PKGName>) {
        val database = App.database
            ?: throw IllegalStateException("App database is not initialized.")
        database.replaceAllBlocking(newPackages)
    }

    private fun rollbackRestore(
        previousPackages: List<PKGName>,
        previousSettings: Map<String, *>,
        updatedKeys: List<String>,
        cause: RuntimeException?
    ): BackupException {
        val settingsRestored = restorePreviousSettings(previousSettings, updatedKeys)
        val packagesRestored = restorePackages(previousPackages)

        val message = if (settingsRestored && packagesRestored) {
            "Could not save backup settings. Previous data was restored."
        } else {
            "Could not save backup settings, and rollback was incomplete. Please check your settings and selection."
        }

        return if (cause == null) {
            BackupException(message)
        } else {
            BackupException(message, cause)
        }
    }

    private fun restorePreviousSettings(
        previousSettings: Map<String, *>,
        keys: List<String>
    ): Boolean {
        val settings = App.settings ?: return false
        return try {
            val editor = settings.edit()
            for (key in keys) {
                val value = previousSettings[key]
                if (value == null) {
                    editor.remove(key)
                } else {
                    putPreferenceValue(editor, key, value)
                }
            }
            editor.commit()
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun restorePackages(previousPackages: List<PKGName>): Boolean {
        return try {
            replacePackages(previousPackages)
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    @JvmStatic
    fun createDefaultFileName(): String {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return "KillMyApps-Backup-$date.json"
    }

    @JvmStatic
    fun formatBackupDate(createdAt: String?): String {
        val date = parseUtcTimestamp(createdAt)
        if (date == null) {
            return if (createdAt.isNullOrBlank()) "Unknown" else createdAt
        }
        return SimpleDateFormat("yyyy-MM-dd  HH:mm", Locale.getDefault()).format(date)
    }

    private fun parseUtcTimestamp(value: String?): Date? {
        if (value.isNullOrEmpty()) return null

        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }

        val position = ParsePosition(0)
        val date = format.parse(value, position)
        return if (date != null && position.index == value.length) date else null
    }

    @Throws(JSONException::class, BackupException::class)
    private fun createBackupJson(context: Context): JSONObject {
        val prefs = App.settings
            ?: throw BackupException("The app settings are not initialized.")
        val database = App.database
            ?: throw BackupException("The app database is not initialized.")

        val root = JSONObject()
        root.put("format", FORMAT_NAME)
        root.put("version", FORMAT_VERSION)
        root.put("createdAt", createUtcTimestamp())
        root.put("appVersion", getAppVersionName(context))

        val selection = JSONObject()
        selection.put("mode", prefs.getInt(App.SELECTION_MODE, 0))

        val packages = JSONArray()
        val selectedPackages = database.getAllBlocking()
        for (item in selectedPackages) {
            if (packages.length() >= MAX_PACKAGE_COUNT) {
                throw BackupException("The selection contains too many packages to back up.")
            }
            packages.put(item.name)
        }

        selection.put("packages", packages)
        root.put("selection", selection)

        val settings = JSONObject()
        settings.put("themeMode", prefs.getInt(App.THEME_MODE, 0))
        settings.put("killerMode", prefs.getInt(App.KILLER_MODE, 1))
        settings.put("killLevel", prefs.getInt(App.KILLER_LEVEL, 1))
        settings.put("listMode", prefs.getInt(App.LIST_MODE, 0))

        settings.put("hideKillMyApps", prefs.getBoolean(App.HIDE_KILL_MY_APPS, true))
        settings.put("hideDefaultLauncher", prefs.getBoolean(App.HIDE_DEFAULT_LAUNCHER, true))
        settings.put("hideDefaultAlarm", prefs.getBoolean(App.HIDE_DEFAULT_ALARM, true))
        settings.put("hideDefaultKeyboard", prefs.getBoolean(App.HIDE_DEFAULT_KEYBOARD, true))
        settings.put("hideDefaultDialer", prefs.getBoolean(App.HIDE_DEFAULT_DIALER, true))
        settings.put("hideDefaultSMS", prefs.getBoolean(App.HIDE_DEFAULT_SMS, true))
        settings.put("hideCriticalSystemApps", prefs.getBoolean(App.HIDE_CRITICAL_SYSTEM_APPS, true))

        settings.put("showPkgName", prefs.getBoolean(App.SHOW_PKG_NAME, true))
        settings.put("clickToAppInfo", prefs.getBoolean(App.CLICK_TO_APP_INFO, true))
        settings.put("longClickToMenu", prefs.getBoolean(App.LONG_CLICK_TO_MENU, true))
        settings.put("showScrollAnimation", prefs.getBoolean(App.SHOW_SCROLL_ANIMATION, false))

        settings.put("screenOffAutoKill", prefs.getBoolean(App.SCREEN_OFF_AUTO_KILL, false))
        settings.put("screenOffAutoKillDelay", prefs.getInt(App.SCREEN_OFF_AUTO_KILL_DELAY, 0))
        settings.put("scheduledAutoKill", prefs.getBoolean(App.SCHEDULED_AUTO_KILL, false))
        settings.put("scheduledAutoKillHour", prefs.getInt(App.SCHEDULED_AUTO_KILL_HOUR, 3))
        settings.put("scheduledAutoKillMinute", prefs.getInt(App.SCHEDULED_AUTO_KILL_MINUTE, 30))
        root.put("settings", settings)

        return root
    }

    @Throws(BackupException::class)
    private fun parseAndValidate(context: Context, source: Uri, root: JSONObject): BackupData {
        try {
            if (FORMAT_NAME != root.optString("format")) {
                throw BackupException("This file is not a KillMyApps backup.")
            }

            val version = readInteger(root, "version", 1, Int.MAX_VALUE)
            if (version != FORMAT_VERSION) {
                throw BackupException("This backup format version is not supported.")
            }

            val createdAt = readRequiredString(root, "createdAt")
            if (parseUtcTimestamp(createdAt) == null) {
                throw BackupException("The backup contains an invalid creation date.")
            }
            val rawAppVersion = root.opt("appVersion")
            val appVersion = if (rawAppVersion is String && rawAppVersion.isNotBlank()) rawAppVersion else "Unknown"

            val selection = root.getJSONObject("selection")
            val selectionMode = readInteger(selection, "mode", 0, 1)
            val packageArray = selection.getJSONArray("packages")
            if (packageArray.length() > MAX_PACKAGE_COUNT) {
                throw BackupException("The backup contains too many selected packages.")
            }

            val uniquePackages = LinkedHashSet<String>()
            for (i in 0 until packageArray.length()) {
                val value = packageArray.get(i)
                if (value !is String) {
                    throw BackupException("The backup contains an invalid package entry.")
                }

                val packageName = value.trim()
                if (!isValidPackageName(packageName)) {
                    throw BackupException("The backup contains an invalid package name.")
                }
                uniquePackages.add(packageName)
            }

            val settingsJson = root.getJSONObject("settings")
            val settings = LinkedHashMap<String, Any>()

            addIntegerSetting(settings, settingsJson, "themeMode", App.THEME_MODE, 0, 2)
            addIntegerSetting(settings, settingsJson, "killerMode", App.KILLER_MODE, 0, 3)
            when (settings[App.KILLER_MODE] as Int) {
                0 -> settings[App.KILLER_MODE] = 1
                2 -> settings[App.KILLER_MODE] = 3
            }
            addIntegerSetting(settings, settingsJson, "killLevel", App.KILLER_LEVEL, 0, 2)
            addIntegerSetting(settings, settingsJson, "listMode", App.LIST_MODE, 0, 2)

            addBooleanSetting(settings, settingsJson, "hideKillMyApps", App.HIDE_KILL_MY_APPS)
            addBooleanSetting(settings, settingsJson, "hideDefaultLauncher", App.HIDE_DEFAULT_LAUNCHER)
            addBooleanSetting(settings, settingsJson, "hideDefaultAlarm", App.HIDE_DEFAULT_ALARM)
            addBooleanSetting(settings, settingsJson, "hideDefaultKeyboard", App.HIDE_DEFAULT_KEYBOARD)
            addBooleanSetting(settings, settingsJson, "hideDefaultDialer", App.HIDE_DEFAULT_DIALER)
            addBooleanSetting(settings, settingsJson, "hideDefaultSMS", App.HIDE_DEFAULT_SMS)
            addBooleanSetting(settings, settingsJson, "hideCriticalSystemApps", App.HIDE_CRITICAL_SYSTEM_APPS)

            addBooleanSetting(settings, settingsJson, "showPkgName", App.SHOW_PKG_NAME)
            addBooleanSetting(settings, settingsJson, "clickToAppInfo", App.CLICK_TO_APP_INFO)
            addBooleanSetting(settings, settingsJson, "longClickToMenu", App.LONG_CLICK_TO_MENU)
            addBooleanSetting(settings, settingsJson, "showScrollAnimation", App.SHOW_SCROLL_ANIMATION)

            addBooleanSetting(settings, settingsJson, "screenOffAutoKill", App.SCREEN_OFF_AUTO_KILL)
            addIntegerSetting(settings, settingsJson, "screenOffAutoKillDelay", App.SCREEN_OFF_AUTO_KILL_DELAY, 0, 15)
            addBooleanSetting(settings, settingsJson, "scheduledAutoKill", App.SCHEDULED_AUTO_KILL)
            addIntegerSetting(settings, settingsJson, "scheduledAutoKillHour", App.SCHEDULED_AUTO_KILL_HOUR, 0, 23)
            addIntegerSetting(settings, settingsJson, "scheduledAutoKillMinute", App.SCHEDULED_AUTO_KILL_MINUTE, 0, 30)

            val minute = settings[App.SCHEDULED_AUTO_KILL_MINUTE] as Int
            if (minute != 0 && minute != 30) {
                throw BackupException("The backup contains an invalid scheduled time.")
            }

            return BackupData(
                getDisplayName(context, source),
                createdAt,
                appVersion,
                selectionMode,
                ArrayList(uniquePackages),
                settings
            )
        } catch (e: JSONException) {
            throw BackupException("The backup is incomplete or has an invalid structure.", e)
        }
    }

    @Throws(JSONException::class, BackupException::class)
    private fun addIntegerSetting(
        result: MutableMap<String, Any>,
        source: JSONObject,
        jsonKey: String,
        preferenceKey: String,
        min: Int,
        max: Int
    ) {
        result[preferenceKey] = readInteger(source, jsonKey, min, max)
    }

    @Throws(JSONException::class, BackupException::class)
    private fun addBooleanSetting(
        result: MutableMap<String, Any>,
        source: JSONObject,
        jsonKey: String,
        preferenceKey: String
    ) {
        val value = source.get(jsonKey)
        if (value !is Boolean) {
            throw BackupException("The backup contains an invalid value for $jsonKey.")
        }
        result[preferenceKey] = value
    }

    @Throws(JSONException::class, BackupException::class)
    private fun readInteger(obj: JSONObject, key: String, min: Int, max: Int): Int {
        val value = obj.get(key)
        if (value !is Number) {
            throw BackupException("The backup contains an invalid value for $key.")
        }

        val asDouble = value.toDouble()
        val asLong = value.toLong()
        if (asDouble != asLong.toDouble() || asLong < min || asLong > max) {
            throw BackupException("The backup contains an out-of-range value for $key.")
        }
        return asLong.toInt()
    }

    @Throws(JSONException::class, BackupException::class)
    private fun readRequiredString(obj: JSONObject, key: String): String {
        val value = obj.get(key)
        if (value !is String || value.trim().isEmpty()) {
            throw BackupException("The backup is missing $key.")
        }
        return value
    }

    private fun isValidPackageName(value: String): Boolean {
        return KillCommandHelper.isSafePackageName(value)
    }

    private fun putPreferenceValue(editor: SharedPreferences.Editor, key: String, value: Any) {
        when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            is String -> editor.putString(key, value)
            else -> throw IllegalArgumentException("Unsupported preference value for $key")
        }
    }

    private fun createUtcTimestamp(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return format.format(Date())
    }

    private fun getAppVersionName(context: Context): String {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "Unknown"
        } catch (_: Exception) {
            "Unknown"
        }
    }

    private fun getDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        val name = cursor.getString(index)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Exception) {
        }
        return "Selected backup file"
    }

    private fun requireBackgroundThread() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw IllegalStateException("BackupManager file and database operations must run on a background thread.")
        }
    }

    class BackupData internal constructor(
        val fileName: String,
        val createdAt: String,
        val appVersion: String,
        val selectionMode: Int,
        packages: List<String>,
        settings: Map<String, Any>
    ) {
        internal val packages: List<String> = Collections.unmodifiableList(packages)
        internal val settings: Map<String, Any> = Collections.unmodifiableMap(settings)

        val formattedCreatedAt: String
            get() = formatBackupDate(createdAt)

        val packageCount: Int
            get() = packages.size

        val settingsCount: Int
            get() = settings.size + 1
    }

    class BackupException : Exception {
        constructor(message: String?) : super(message)
        constructor(message: String?, cause: Throwable?) : super(message, cause)

        companion object {
            private const val serialVersionUID = 1L
        }
    }
}
