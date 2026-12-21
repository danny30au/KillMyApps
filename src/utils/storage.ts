import { DEFAULT_APPS_CATALOG, DEFAULT_SELECTED_PACKAGES } from '../data/appsCatalog.ts';
import { DEFAULT_SETTINGS, type AppSettings, type InstalledApp } from '../types.ts';
import { isSafePackageName } from './killCommands.ts';

const SETTINGS_KEY = 'killmyapps_settings_v1';
const SELECTED_PKGS_KEY = 'killmyapps_selected_packages_v1';
const RUNNING_STATE_KEY = 'killmyapps_running_state_v1';

function isPlainObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function readIntEnum<T extends number>(
  source: Record<string, unknown>,
  key: keyof AppSettings,
  allowed: readonly T[],
  fallback: T
): T {
  const val = source[key];
  return typeof val === 'number' && allowed.includes(val as T) ? (val as T) : fallback;
}

function readIntRange(
  source: Record<string, unknown>,
  key: keyof AppSettings,
  min: number,
  max: number,
  fallback: number
): number {
  const val = source[key];
  return typeof val === 'number' && Number.isInteger(val) && val >= min && val <= max
    ? val
    : fallback;
}

function readBool(
  source: Record<string, unknown>,
  key: keyof AppSettings,
  fallback: boolean
): boolean {
  const val = source[key];
  return typeof val === 'boolean' ? val : fallback;
}

export function loadSettings(): AppSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY);
    if (!raw) return { ...DEFAULT_SETTINGS };
    const parsed: unknown = JSON.parse(raw);
    if (!isPlainObject(parsed)) return { ...DEFAULT_SETTINGS };
    return {
      themeMode: readIntEnum(parsed, 'themeMode', [0, 1, 2], DEFAULT_SETTINGS.themeMode),
      killerMode: readIntEnum(parsed, 'killerMode', [1, 2, 3], DEFAULT_SETTINGS.killerMode),
      killLevel: readIntEnum(parsed, 'killLevel', [0, 1, 2], DEFAULT_SETTINGS.killLevel),
      listMode: readIntEnum(parsed, 'listMode', [0, 1, 2], DEFAULT_SETTINGS.listMode),
      selectionMode: readIntEnum(parsed, 'selectionMode', [0, 1], DEFAULT_SETTINGS.selectionMode),
      hideKillMyApps: readBool(parsed, 'hideKillMyApps', DEFAULT_SETTINGS.hideKillMyApps),
      hideDefaultLauncher: readBool(
        parsed,
        'hideDefaultLauncher',
        DEFAULT_SETTINGS.hideDefaultLauncher
      ),
      hideDefaultAlarm: readBool(parsed, 'hideDefaultAlarm', DEFAULT_SETTINGS.hideDefaultAlarm),
      hideDefaultKeyboard: readBool(
        parsed,
        'hideDefaultKeyboard',
        DEFAULT_SETTINGS.hideDefaultKeyboard
      ),
      hideDefaultDialer: readBool(parsed, 'hideDefaultDialer', DEFAULT_SETTINGS.hideDefaultDialer),
      hideDefaultSMS: readBool(parsed, 'hideDefaultSMS', DEFAULT_SETTINGS.hideDefaultSMS),
      hideCriticalSystemApps: readBool(
        parsed,
        'hideCriticalSystemApps',
        DEFAULT_SETTINGS.hideCriticalSystemApps
      ),
      showPkgName: readBool(parsed, 'showPkgName', DEFAULT_SETTINGS.showPkgName),
      clickToAppInfo: readBool(parsed, 'clickToAppInfo', DEFAULT_SETTINGS.clickToAppInfo),
      longClickToMenu: readBool(parsed, 'longClickToMenu', DEFAULT_SETTINGS.longClickToMenu),
      showScrollAnimation: readBool(
        parsed,
        'showScrollAnimation',
        DEFAULT_SETTINGS.showScrollAnimation
      ),
      screenOffAutoKill: readBool(
        parsed,
        'screenOffAutoKill',
        DEFAULT_SETTINGS.screenOffAutoKill
      ),
      screenOffAutoKillDelay: readIntRange(
        parsed,
        'screenOffAutoKillDelay',
        0,
        15,
        DEFAULT_SETTINGS.screenOffAutoKillDelay
      ),
      scheduledAutoKill: readBool(
        parsed,
        'scheduledAutoKill',
        DEFAULT_SETTINGS.scheduledAutoKill
      ),
      scheduledAutoKillHour: readIntRange(
        parsed,
        'scheduledAutoKillHour',
        0,
        23,
        DEFAULT_SETTINGS.scheduledAutoKillHour
      ),
      scheduledAutoKillMinute: readIntEnum(
        parsed,
        'scheduledAutoKillMinute',
        [0, 30],
        DEFAULT_SETTINGS.scheduledAutoKillMinute
      ),
      engineAccessGranted: readBool(
        parsed,
        'engineAccessGranted',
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
    const unique = new Set<string>();
    for (const item of parsed) {
      if (typeof item !== 'string') continue;
      const trimmed = item.trim();
      if (isSafePackageName(trimmed)) {
        unique.add(trimmed);
      }
    }
    return unique.size > 0 || parsed.length === 0
      ? Array.from(unique)
      : [...DEFAULT_SELECTED_PACKAGES];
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
      isRunning: typeof parsed[app.pkgName] === 'boolean' ? (parsed[app.pkgName] as boolean) : app.isRunning,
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
