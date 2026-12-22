package dedeadend.killmyapps.ui.Settings;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import java.util.Objects;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.util.AutoKillHelper;
import dedeadend.killmyapps.widget.BaseWidgetProvider;

public class SettingsViewModel extends ViewModel {

    // themeMode = 0 -> auto , 1 -> light , 2 -> dark
    // listMode = 0 -> user , 1 -> launcher , 2 -> system
    // selectionMode = 0 -> exclude , 1 -> include
    // killerMode = (0 -> auto) , 1 -> root , 2 -> shizuku , 3 -> shizuku+
    // killLevel = 0 -> soft , 1 -> deep , 2 -> killer

    private final MutableLiveData<Integer> themeMode = new MutableLiveData<>();
    private final MutableLiveData<Integer> killerMode = new MutableLiveData<>();
    private final MutableLiveData<Integer> killLevel = new MutableLiveData<>();
    private final MutableLiveData<Integer> listMode = new MutableLiveData<>();
    private final MutableLiveData<Integer> selectionMode = new MutableLiveData<>();
    private final MutableLiveData<Boolean> hideKillMyApps = new MutableLiveData<>();
    private final MutableLiveData<Boolean> hideDefaultLauncher = new MutableLiveData<>();
    private final MutableLiveData<Boolean> hideDefaultAlarm = new MutableLiveData<>();
    private final MutableLiveData<Boolean> hideDefaultKeyboard = new MutableLiveData<>();
    private final MutableLiveData<Boolean> hideDefaultDialer = new MutableLiveData<>();
    private final MutableLiveData<Boolean> hideDefaultSMS = new MutableLiveData<>();
    private final MutableLiveData<Boolean> hideCriticalSystemApps = new MutableLiveData<>();
    private final MutableLiveData<Boolean> showAppsPkgName = new MutableLiveData<>();
    private final MutableLiveData<Boolean> clickToAppInfo = new MutableLiveData<>();
    private final MutableLiveData<Boolean> longClickToMenu = new MutableLiveData<>();
    private final MutableLiveData<Boolean> showScrollAnimation = new MutableLiveData<>();
    private final MutableLiveData<Boolean> screenOffAutoKill = new MutableLiveData<>();
    private final MutableLiveData<Integer> screenOffAutoKillDelay = new MutableLiveData<>();
    private final MutableLiveData<Boolean> scheduledAutoKill = new MutableLiveData<>();
    private final MutableLiveData<Integer> scheduledAutoKillTime = new MutableLiveData<>();
    /** 0 = none, 1 = screen-off auto-kill, 2 = scheduled auto-kill */
    private int pendingNotificationToggle;

    public SettingsViewModel() {
        loadSettings();
    }

    public void setPendingNotificationToggle(int toggle) {
        pendingNotificationToggle = toggle;
    }

    public int consumePendingNotificationToggle() {
        int pending = pendingNotificationToggle;
        pendingNotificationToggle = 0;
        return pending;
    }

    private void loadSettings() {
        themeMode.setValue(App.settings.getInt(App.THEME_MODE, 0));
        killerMode.setValue(App.settings.getInt(App.KILLER_MODE, 1));
        killLevel.setValue(App.settings.getInt(App.KILLER_LEVEL, 1));
        listMode.setValue(App.settings.getInt(App.LIST_MODE, 0));
        selectionMode.setValue(App.settings.getInt(App.SELECTION_MODE, 0));
        hideKillMyApps.setValue(App.settings.getBoolean(App.HIDE_KILL_MY_APPS, true));
        hideDefaultLauncher.setValue(App.settings.getBoolean(App.HIDE_DEFAULT_LAUNCHER, true));
        hideDefaultAlarm.setValue(App.settings.getBoolean(App.HIDE_DEFAULT_ALARM, true));
        hideDefaultKeyboard.setValue(App.settings.getBoolean(App.HIDE_DEFAULT_KEYBOARD, true));
        hideDefaultDialer.setValue(App.settings.getBoolean(App.HIDE_DEFAULT_DIALER, true));
        hideDefaultSMS.setValue(App.settings.getBoolean(App.HIDE_DEFAULT_SMS, true));
        hideCriticalSystemApps.setValue(App.settings.getBoolean(App.HIDE_CRITICAL_SYSTEM_APPS, true));
        showAppsPkgName.setValue(App.settings.getBoolean(App.SHOW_PKG_NAME, true));
        clickToAppInfo.setValue(App.settings.getBoolean(App.CLICK_TO_APP_INFO, true));
        longClickToMenu.setValue(App.settings.getBoolean(App.LONG_CLICK_TO_MENU, true));
        showScrollAnimation.setValue(App.settings.getBoolean(App.SHOW_SCROLL_ANIMATION, false));
        screenOffAutoKill.setValue(App.settings.getBoolean(App.SCREEN_OFF_AUTO_KILL, false));
        screenOffAutoKillDelay.setValue(App.settings.getInt(App.SCREEN_OFF_AUTO_KILL_DELAY, 0));
        scheduledAutoKill.setValue(App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false));

        int hour = App.settings.getInt(App.SCHEDULED_AUTO_KILL_HOUR, 3);
        int minute = App.settings.getInt(App.SCHEDULED_AUTO_KILL_MINUTE, 30);
        scheduledAutoKillTime.setValue(hour * 2 + (minute >= 30 ? 1 : 0));
    }

    public void reloadSettings() {
        int restoredHour = App.settings.getInt(App.SCHEDULED_AUTO_KILL_HOUR, 3);
        int restoredMinute = App.settings.getInt(App.SCHEDULED_AUTO_KILL_MINUTE, 30);
        int restoredTime = restoredHour * 2 + (restoredMinute >= 30 ? 1 : 0);
        boolean restoredEnabled = App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false);

        Integer previousTime = scheduledAutoKillTime.getValue();
        Boolean previousEnabled = scheduledAutoKill.getValue();
        boolean scheduleChanged = (previousTime != null && previousTime != restoredTime)
                || (previousEnabled != null && previousEnabled != restoredEnabled);
        loadSettings();
        if (scheduleChanged)
            AutoKillHelper.onScheduledSettingsChanged(restoredEnabled);
        BaseWidgetProvider.refreshAllMultiWidgets(App.context);
    }

    private void updateInt(MutableLiveData<Integer> target, String key, int value) {
        updateInt(target, key, value, false);
    }

    private void updateInt(MutableLiveData<Integer> target, String key, int value, boolean refreshWidgets) {
        if (Objects.equals(target.getValue(), value)) return;
        App.settings.edit().putInt(key, value).apply();
        target.setValue(value);
        if (refreshWidgets) BaseWidgetProvider.refreshAllMultiWidgets(App.context);
    }

    private void updateBoolean(MutableLiveData<Boolean> target, String key, boolean value) {
        updateBoolean(target, key, value, false);
    }

    private void updateBoolean(MutableLiveData<Boolean> target, String key, boolean value, boolean refreshWidgets) {
        if (Objects.equals(target.getValue(), value)) return;
        App.settings.edit().putBoolean(key, value).apply();
        target.setValue(value);
        if (refreshWidgets) BaseWidgetProvider.refreshAllMultiWidgets(App.context);
    }

    public void setThemeMode(int mode) {
        if (Objects.equals(themeMode.getValue(), mode)) return;
        App.settings.edit().putInt(App.THEME_MODE, mode).apply();
        themeMode.setValue(mode);
        App.setAppThemeMode();
    }

    public void setKillerMode(int mode) {
        updateInt(killerMode, App.KILLER_MODE, mode, true);
    }

    public void setKillLevel(int level) {
        updateInt(killLevel, App.KILLER_LEVEL, level);
    }

    public void setListMode(int mode) {
        updateInt(listMode, App.LIST_MODE, mode, true);
    }

    public void setSelectionMode(int mode) {
        updateInt(selectionMode, App.SELECTION_MODE, mode, true);
    }

    public void setHideKillMyApps(boolean hide) {
        updateBoolean(hideKillMyApps, App.HIDE_KILL_MY_APPS, hide, true);
    }

    public void setHideDefaultLauncher(boolean hide) {
        updateBoolean(hideDefaultLauncher, App.HIDE_DEFAULT_LAUNCHER, hide, true);
    }

    public void setHideDefaultAlarm(boolean hide) {
        updateBoolean(hideDefaultAlarm, App.HIDE_DEFAULT_ALARM, hide, true);
    }

    public void setHideDefaultKeyboard(boolean hide) {
        updateBoolean(hideDefaultKeyboard, App.HIDE_DEFAULT_KEYBOARD, hide, true);
    }

    public void setHideDefaultDialer(boolean hide) {
        updateBoolean(hideDefaultDialer, App.HIDE_DEFAULT_DIALER, hide, true);
    }

    public void setHideDefaultSMS(boolean hide) {
        updateBoolean(hideDefaultSMS, App.HIDE_DEFAULT_SMS, hide, true);
    }

    public void setHideCriticalSystemApps(boolean hide) {
        updateBoolean(hideCriticalSystemApps, App.HIDE_CRITICAL_SYSTEM_APPS, hide, true);
    }

    public void setShowAppsPkgName(boolean show) {
        updateBoolean(showAppsPkgName, App.SHOW_PKG_NAME, show);
    }

    public void setClickToAppInfo(boolean click) {
        updateBoolean(clickToAppInfo, App.CLICK_TO_APP_INFO, click);
    }

    public void setLongClickToMenu(boolean longClick) {
        updateBoolean(longClickToMenu, App.LONG_CLICK_TO_MENU, longClick);
    }

    public void setShowScrollAnimation(boolean show) {
        updateBoolean(showScrollAnimation, App.SHOW_SCROLL_ANIMATION, show);
    }

    public void setScreenOffAutoKill(boolean screenOff) {
        if (Objects.equals(screenOffAutoKill.getValue(), screenOff)) return;
        App.settings.edit().putBoolean(App.SCREEN_OFF_AUTO_KILL, screenOff).apply();
        screenOffAutoKill.setValue(screenOff);
        if (screenOff)
            AutoKillHelper.enableScreenOffKill();
        else
            AutoKillHelper.disableScreenOffKill();
    }

    public void setScreenOffAutoKillDelay(int delay) {
        updateInt(screenOffAutoKillDelay, App.SCREEN_OFF_AUTO_KILL_DELAY, delay);
    }

    public void setScheduledAutoKill(boolean isScheduled) {
        if (Objects.equals(scheduledAutoKill.getValue(), isScheduled)) return;
        App.settings.edit().putBoolean(App.SCHEDULED_AUTO_KILL, isScheduled).apply();
        scheduledAutoKill.setValue(isScheduled);
        AutoKillHelper.onScheduledSettingsChanged(isScheduled);
    }

    public void setScheduledAutoKillTime(int time) {
        if (Objects.equals(scheduledAutoKillTime.getValue(), time)) return;
        int hour = time / 2;
        int minute = (time % 2 == 0) ? 0 : 30;
        App.settings.edit()
                .putInt(App.SCHEDULED_AUTO_KILL_HOUR, hour)
                .putInt(App.SCHEDULED_AUTO_KILL_MINUTE, minute)
                .apply();
        scheduledAutoKillTime.setValue(time);
        if (App.settings.getBoolean(App.SCHEDULED_AUTO_KILL, false))
            AutoKillHelper.onScheduledSettingsChanged(true);
    }

    public LiveData<Integer> getThemeMode() {
        return themeMode;
    }

    public LiveData<Integer> getKillerMode() {
        return killerMode;
    }

    public LiveData<Integer> getKillLevel() {
        return killLevel;
    }

    public LiveData<Integer> getListMode() {
        return listMode;
    }

    public LiveData<Integer> getSelectionMode() {
        return selectionMode;
    }

    public LiveData<Boolean> getHideKillMyApps() {
        return hideKillMyApps;
    }

    public LiveData<Boolean> getHideDefaultLauncher() {
        return hideDefaultLauncher;
    }

    public LiveData<Boolean> getHideDefaultAlarm() {
        return hideDefaultAlarm;
    }

    public LiveData<Boolean> getHideDefaultKeyboard() {
        return hideDefaultKeyboard;
    }

    public LiveData<Boolean> getHideDefaultDialer() {
        return hideDefaultDialer;
    }

    public LiveData<Boolean> getHideDefaultSMS() {
        return hideDefaultSMS;
    }

    public LiveData<Boolean> getHideCriticalSystemApps() {
        return hideCriticalSystemApps;
    }

    public LiveData<Boolean> getShowAppsPkgName() {
        return showAppsPkgName;
    }

    public LiveData<Boolean> getClickToAppInfo() {
        return clickToAppInfo;
    }

    public LiveData<Boolean> getLongClickToMenu() {
        return longClickToMenu;
    }

    public LiveData<Boolean> getShowScrollAnimation() {
        return showScrollAnimation;
    }

    public LiveData<Boolean> getScreenOffAutoKill() {
        return screenOffAutoKill;
    }

    public LiveData<Integer> getScreenOffAutoKillDelay() {
        return screenOffAutoKillDelay;
    }

    public LiveData<Boolean> getScheduledAutoKill() {
        return scheduledAutoKill;
    }

    public LiveData<Integer> getScheduledAutoKillTime() {
        return scheduledAutoKillTime;
    }
}