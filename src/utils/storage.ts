import { DEFAULT_APPS_CATALOG, DEFAULT_SELECTED_PACKAGES } from '../data/appsCatalog';
import { DEFAULT_SETTINGS, type AppSettings, type InstalledApp } from '../types';
import { isSafePackageName } from './killCommands';

const SETTINGS_KEY = 'killmyapps_settings_v1';
const SELECTED_PKGS_KEY = 'killmyapps_selected_packages_v1';
const RUNNING_STATE_KEY = 'killmyapps_running_state_v1';

function isPlainObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function asBoolean(value: unknown, fallback: boolean): boolean {
  return typeof value === 'boolean' ? value : fallback;
}

function asEnum<T extends number>(
  value: unknown,
  allowed: readonly T[],
  fallback: T
): T {
  return typeof value === 'number' && allowed.includes(value as T)
    ? (value as T)
    : fallback;
}

function asIntInRange(
  value: unknown,
  min: number,
  max: number,
  fallback: number
): number {
  return typeof value === 'number' && Number.isInteger(value) && value >= min && value <= max
    ? value
    : fallback;
}

export function loadSettings(): AppSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY);
    if (!raw) return { ...DEFAULT_SETTINGS };
    const parsed: unknown = JSON.parse(raw);
    if (!isPlainObject(parsed)) return { ...DEFAULT_SETTINGS };

    const rawKillerMode = parsed.killerMode === 0 ? 1 : parsed.killerMode;

    return {
      themeMode: asEnum(parsed.themeMode, [0, 1, 2] as const, DEFAULT_SETTINGS.themeMode),
      killerMode: asEnum(rawKillerMode, [1, 2, 3] as const, DEFAULT_SETTINGS.killerMode),
      killLevel: asEnum(parsed.killLevel, [0, 1, 2] as const, DEFAULT_SETTINGS.killLevel),
      listMode: asEnum(parsed.listMode, [0, 1, 2] as const, DEFAULT_SETTINGS.listMode),
      selectionMode: asEnum(
        parsed.selectionMode,
        [0, 1] as const,
        DEFAULT_SETTINGS.selectionMode
      ),
      hideKillMyApps: asBoolean(parsed.hideKillMyApps, DEFAULT_SETTINGS.hideKillMyApps),
      hideDefaultLauncher: asBoolean(
        parsed.hideDefaultLauncher,
        DEFAULT_SETTINGS.hideDefaultLauncher
      ),
      hideDefaultAlarm: asBoolean(
        parsed.hideDefaultAlarm,
        DEFAULT_SETTINGS.hideDefaultAlarm
      ),
      hideDefaultKeyboard: asBoolean(
        parsed.hideDefaultKeyboard,
        DEFAULT_SETTINGS.hideDefaultKeyboard
      ),
      hideDefaultDialer: asBoolean(
        parsed.hideDefaultDialer,
        DEFAULT_SETTINGS.hideDefaultDialer
      ),
      hideDefaultSMS: asBoolean(parsed.hideDefaultSMS, DEFAULT_SETTINGS.hideDefaultSMS),
      hideCriticalSystemApps: asBoolean(
        parsed.hideCriticalSystemApps,
        DEFAULT_SETTINGS.hideCriticalSystemApps
      ),
      showPkgName: asBoolean(parsed.showPkgName, DEFAULT_SETTINGS.showPkgName),
      clickToAppInfo: asBoolean(parsed.clickToAppInfo, DEFAULT_SETTINGS.clickToAppInfo),
      longClickToMenu: asBoolean(parsed.longClickToMenu, DEFAULT_SETTINGS.longClickToMenu),
      showScrollAnimation: asBoolean(
        parsed.showScrollAnimation,
        DEFAULT_SETTINGS.showScrollAnimation
      ),
      screenOffAutoKill: asBoolean(
        parsed.screenOffAutoKill,
        DEFAULT_SETTINGS.screenOffAutoKill
      ),
      screenOffAutoKillDelay: asIntInRange(
        parsed.screenOffAutoKillDelay,
        0,
        15,
        DEFAULT_SETTINGS.screenOffAutoKillDelay
      ),
      scheduledAutoKill: asBoolean(
        parsed.scheduledAutoKill,
        DEFAULT_SETTINGS.scheduledAutoKill
      ),
      scheduledAutoKillHour: asIntInRange(
        parsed.scheduledAutoKillHour,
        0,
        23,
        DEFAULT_SETTINGS.scheduledAutoKillHour
      ),
      scheduledAutoKillMinute: asEnum(
        parsed.scheduledAutoKillMinute,
        [0, 30] as const,
        DEFAULT_SETTINGS.scheduledAutoKillMinute
      ),
      engineAccessGranted: asBoolean(
        parsed.engineAccessGranted,
        DEFAULT_SETTINGS.engineAccessGranted
      ),
    };
  } catch {
    return { ...DEFAULT_SETTINGS };
  }
}

export function saveSettings(settings: AppSettings): void {
  try {
    localStorage.setItem(SETTINGS_KEY, JSON.stringify(settings));
  } catch {
    // Ignore storage quota errors
  }
}

export function loadSelectedPackages(): string[] {
  try {
    const raw = localStorage.getItem(SELECTED_PKGS_KEY);
    if (!raw) return [...DEFAULT_SELECTED_PACKAGES];
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [...DEFAULT_SELECTED_PACKAGES];
    const seen = new Set<string>();
    for (const item of parsed) {
      if (typeof item !== 'string') continue;
      const trimmed = item.trim();
      if (isSafePackageName(trimmed)) {
        seen.add(trimmed);
      }
    }
    return Array.from(seen);
  } catch {
    return [...DEFAULT_SELECTED_PACKAGES];
  }
}

export function saveSelectedPackages(packages: string[]): void {
  try {
    localStorage.setItem(SELECTED_PKGS_KEY, JSON.stringify(packages));
  } catch {
    // Ignore storage quota errors
  }
}

export function loadAppsState(): InstalledApp[] {
  try {
    const raw = localStorage.getItem(RUNNING_STATE_KEY);
    if (!raw) return DEFAULT_APPS_CATALOG.map((app) => ({ ...app }));
    const parsed: unknown = JSON.parse(raw);
    if (!isPlainObject(parsed)) return DEFAULT_APPS_CATALOG.map((app) => ({ ...app }));
    return DEFAULT_APPS_CATALOG.map((app) => ({
      ...app,
      isRunning:
        typeof parsed[app.pkgName] === 'boolean'
          ? (parsed[app.pkgName] as boolean)
          : app.isRunning,
    }));
  } catch {
    return DEFAULT_APPS_CATALOG.map((app) => ({ ...app }));
  }
}

export function saveAppsRunningState(apps: InstalledApp[]): void {
  try {
    const map: Record<string, boolean> = {};
    for (const app of apps) {
      map[app.pkgName] = app.isRunning;
    }
    localStorage.setItem(RUNNING_STATE_KEY, JSON.stringify(map));
  } catch {
    // Ignore storage quota errors
  }
}
