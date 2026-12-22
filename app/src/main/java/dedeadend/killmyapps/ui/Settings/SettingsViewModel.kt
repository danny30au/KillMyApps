package dedeadend.killmyapps.ui.Settings

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import dedeadend.killmyapps.App
import dedeadend.killmyapps.util.AutoKillHelper
import dedeadend.killmyapps.widget.BaseWidgetProvider

class SettingsViewModel : ViewModel() {

    // themeMode = 0 -> auto , 1 -> light , 2 -> dark
    // listMode = 0 -> user , 1 -> launcher , 2 -> system
    // selectionMode = 0 -> exclude , 1 -> include
    // killerMode = (0 -> auto) , 1 -> root , 2 -> shizuku , 3 -> shizuku+
    // killLevel = 0 -> soft , 1 -> deep , 2 -> killer

    private val themeMode = MutableLiveData<Int>()
    private val killerMode = MutableLiveData<Int>()
    private val killLevel = MutableLiveData<Int>()
    private val listMode = MutableLiveData<Int>()
    private val selectionMode = MutableLiveData<Int>()
    private val hideKillMyApps = MutableLiveData<Boolean>()
    private val hideDefaultLauncher = MutableLiveData<Boolean>()
    private val hideDefaultAlarm = MutableLiveData<Boolean>()
    private val hideDefaultKeyboard = MutableLiveData<Boolean>()
    private val hideDefaultDialer = MutableLiveData<Boolean>()
    private val hideDefaultSMS = MutableLiveData<Boolean>()
    private val hideCriticalSystemApps = MutableLiveData<Boolean>()
    private val showAppsPkgName = MutableLiveData<Boolean>()
    private val clickToAppInfo = MutableLiveData<Boolean>()
    private val longClickToMenu = MutableLiveData<Boolean>()
    private val showScrollAnimation = MutableLiveData<Boolean>()
    private val screenOffAutoKill = MutableLiveData<Boolean>()
    private val screenOffAutoKillDelay = MutableLiveData<Int>()
    private val scheduledAutoKill = MutableLiveData<Boolean>()
    private val scheduledAutoKillTime = MutableLiveData<Int>()

    /** 0 = none, 1 = screen-off auto-kill, 2 = scheduled auto-kill */
    private var pendingNotificationToggle = 0

    init {
        loadSettings()
    }

    fun setPendingNotificationToggle(toggle: Int) {
        pendingNotificationToggle = toggle
    }

    fun consumePendingNotificationToggle(): Int {
        val pending = pendingNotificationToggle
        pendingNotificationToggle = 0
        return pending
    }

    private fun loadSettings() {
        val prefs = App.settings ?: return
        themeMode.value = prefs.getInt(App.THEME_MODE, 0)
        killerMode.value = prefs.getInt(App.KILLER_MODE, 1)
        killLevel.value = prefs.getInt(App.KILLER_LEVEL, 1)
        listMode.value = prefs.getInt(App.LIST_MODE, 0)
        selectionMode.value = prefs.getInt(App.SELECTION_MODE, 0)
        hideKillMyApps.value = prefs.getBoolean(App.HIDE_KILL_MY_APPS, true)
        hideDefaultLauncher.value = prefs.getBoolean(App.HIDE_DEFAULT_LAUNCHER, true)
        hideDefaultAlarm.value = prefs.getBoolean(App.HIDE_DEFAULT_ALARM, true)
        hideDefaultKeyboard.value = prefs.getBoolean(App.HIDE_DEFAULT_KEYBOARD, true)
        hideDefaultDialer.value = prefs.getBoolean(App.HIDE_DEFAULT_DIALER, true)
        hideDefaultSMS.value = prefs.getBoolean(App.HIDE_DEFAULT_SMS, true)
        hideCriticalSystemApps.value = prefs.getBoolean(App.HIDE_CRITICAL_SYSTEM_APPS, true)
        showAppsPkgName.value = prefs.getBoolean(App.SHOW_PKG_NAME, true)
        clickToAppInfo.value = prefs.getBoolean(App.CLICK_TO_APP_INFO, true)
        longClickToMenu.value = prefs.getBoolean(App.LONG_CLICK_TO_MENU, true)
        showScrollAnimation.value = prefs.getBoolean(App.SHOW_SCROLL_ANIMATION, false)
        screenOffAutoKill.value = prefs.getBoolean(App.SCREEN_OFF_AUTO_KILL, false)
        screenOffAutoKillDelay.value = prefs.getInt(App.SCREEN_OFF_AUTO_KILL_DELAY, 0)
        scheduledAutoKill.value = prefs.getBoolean(App.SCHEDULED_AUTO_KILL, false)

        val hour = prefs.getInt(App.SCHEDULED_AUTO_KILL_HOUR, 3)
        val minute = prefs.getInt(App.SCHEDULED_AUTO_KILL_MINUTE, 30)
        scheduledAutoKillTime.value = hour * 2 + if (minute >= 30) 1 else 0
    }

    fun reloadSettings() {
        val prefs = App.settings ?: return
        val restoredHour = prefs.getInt(App.SCHEDULED_AUTO_KILL_HOUR, 3)
        val restoredMinute = prefs.getInt(App.SCHEDULED_AUTO_KILL_MINUTE, 30)
        val restoredTime = restoredHour * 2 + if (restoredMinute >= 30) 1 else 0
        val restoredEnabled = prefs.getBoolean(App.SCHEDULED_AUTO_KILL, false)

        val previousTime = scheduledAutoKillTime.value
        val previousEnabled = scheduledAutoKill.value
        val scheduleChanged = (previousTime != null && previousTime != restoredTime) ||
            (previousEnabled != null && previousEnabled != restoredEnabled)
        loadSettings()
        if (scheduleChanged) {
            AutoKillHelper.onScheduledSettingsChanged(restoredEnabled)
        }
        BaseWidgetProvider.refreshAllMultiWidgets(App.context)
    }

    private fun updateInt(
        target: MutableLiveData<Int>,
        key: String,
        value: Int,
        refreshWidgets: Boolean = false
    ) {
        if (target.value == value) return
        App.settings?.edit()?.putInt(key, value)?.apply()
        target.value = value
        if (refreshWidgets) BaseWidgetProvider.refreshAllMultiWidgets(App.context)
    }

    private fun updateBoolean(
        target: MutableLiveData<Boolean>,
        key: String,
        value: Boolean,
        refreshWidgets: Boolean = false
    ) {
        if (target.value == value) return
        App.settings?.edit()?.putBoolean(key, value)?.apply()
        target.value = value
        if (refreshWidgets) BaseWidgetProvider.refreshAllMultiWidgets(App.context)
    }

    fun setThemeMode(mode: Int) {
        if (themeMode.value == mode) return
        App.settings?.edit()?.putInt(App.THEME_MODE, mode)?.apply()
        themeMode.value = mode
        App.setAppThemeMode()
    }

    fun setKillerMode(mode: Int) = updateInt(killerMode, App.KILLER_MODE, mode, true)

    fun setKillLevel(level: Int) = updateInt(killLevel, App.KILLER_LEVEL, level)

    fun setListMode(mode: Int) = updateInt(listMode, App.LIST_MODE, mode, true)

    fun setSelectionMode(mode: Int) = updateInt(selectionMode, App.SELECTION_MODE, mode, true)

    fun setHideKillMyApps(hide: Boolean) = updateBoolean(hideKillMyApps, App.HIDE_KILL_MY_APPS, hide, true)

    fun setHideDefaultLauncher(hide: Boolean) = updateBoolean(hideDefaultLauncher, App.HIDE_DEFAULT_LAUNCHER, hide, true)

    fun setHideDefaultAlarm(hide: Boolean) = updateBoolean(hideDefaultAlarm, App.HIDE_DEFAULT_ALARM, hide, true)

    fun setHideDefaultKeyboard(hide: Boolean) = updateBoolean(hideDefaultKeyboard, App.HIDE_DEFAULT_KEYBOARD, hide, true)

    fun setHideDefaultDialer(hide: Boolean) = updateBoolean(hideDefaultDialer, App.HIDE_DEFAULT_DIALER, hide, true)

    fun setHideDefaultSMS(hide: Boolean) = updateBoolean(hideDefaultSMS, App.HIDE_DEFAULT_SMS, hide, true)

    fun setHideCriticalSystemApps(hide: Boolean) = updateBoolean(hideCriticalSystemApps, App.HIDE_CRITICAL_SYSTEM_APPS, hide, true)

    fun setShowAppsPkgName(show: Boolean) = updateBoolean(showAppsPkgName, App.SHOW_PKG_NAME, show)

    fun setClickToAppInfo(click: Boolean) = updateBoolean(clickToAppInfo, App.CLICK_TO_APP_INFO, click)

    fun setLongClickToMenu(longClick: Boolean) = updateBoolean(longClickToMenu, App.LONG_CLICK_TO_MENU, longClick)

    fun setShowScrollAnimation(show: Boolean) = updateBoolean(showScrollAnimation, App.SHOW_SCROLL_ANIMATION, show)

    fun setScreenOffAutoKill(screenOff: Boolean) {
        if (screenOffAutoKill.value == screenOff) return
        App.settings?.edit()?.putBoolean(App.SCREEN_OFF_AUTO_KILL, screenOff)?.apply()
        screenOffAutoKill.value = screenOff
        if (screenOff) {
            AutoKillHelper.enableScreenOffKill()
        } else {
            AutoKillHelper.disableScreenOffKill()
        }
    }

    fun setScreenOffAutoKillDelay(delay: Int) = updateInt(screenOffAutoKillDelay, App.SCREEN_OFF_AUTO_KILL_DELAY, delay)

    fun setScheduledAutoKill(isScheduled: Boolean) {
        if (scheduledAutoKill.value == isScheduled) return
        App.settings?.edit()?.putBoolean(App.SCHEDULED_AUTO_KILL, isScheduled)?.apply()
        scheduledAutoKill.value = isScheduled
        AutoKillHelper.onScheduledSettingsChanged(isScheduled)
    }

    fun setScheduledAutoKillTime(time: Int) {
        if (scheduledAutoKillTime.value == time) return
        val hour = time / 2
        val minute = if (time % 2 == 0) 0 else 30
        val prefs = App.settings
        prefs?.edit()
            ?.putInt(App.SCHEDULED_AUTO_KILL_HOUR, hour)
            ?.putInt(App.SCHEDULED_AUTO_KILL_MINUTE, minute)
            ?.apply()
        scheduledAutoKillTime.value = time
        if (prefs?.getBoolean(App.SCHEDULED_AUTO_KILL, false) == true) {
            AutoKillHelper.onScheduledSettingsChanged(true)
        }
    }

    fun getThemeMode(): LiveData<Int> = themeMode

    fun getKillerMode(): LiveData<Int> = killerMode

    fun getKillLevel(): LiveData<Int> = killLevel

    fun getListMode(): LiveData<Int> = listMode

    fun getSelectionMode(): LiveData<Int> = selectionMode

    fun getHideKillMyApps(): LiveData<Boolean> = hideKillMyApps

    fun getHideDefaultLauncher(): LiveData<Boolean> = hideDefaultLauncher

    fun getHideDefaultAlarm(): LiveData<Boolean> = hideDefaultAlarm

    fun getHideDefaultKeyboard(): LiveData<Boolean> = hideDefaultKeyboard

    fun getHideDefaultDialer(): LiveData<Boolean> = hideDefaultDialer

    fun getHideDefaultSMS(): LiveData<Boolean> = hideDefaultSMS

    fun getHideCriticalSystemApps(): LiveData<Boolean> = hideCriticalSystemApps

    fun getShowAppsPkgName(): LiveData<Boolean> = showAppsPkgName

    fun getClickToAppInfo(): LiveData<Boolean> = clickToAppInfo

    fun getLongClickToMenu(): LiveData<Boolean> = longClickToMenu

    fun getShowScrollAnimation(): LiveData<Boolean> = showScrollAnimation

    fun getScreenOffAutoKill(): LiveData<Boolean> = screenOffAutoKill

    fun getScreenOffAutoKillDelay(): LiveData<Int> = screenOffAutoKillDelay

    fun getScheduledAutoKill(): LiveData<Boolean> = scheduledAutoKill

    fun getScheduledAutoKillTime(): LiveData<Int> = scheduledAutoKillTime
}
