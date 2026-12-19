import { DEFAULT_APPS_CATALOG, DEFAULT_SELECTED_PACKAGES } from '../data/appsCatalog';
import { DEFAULT_SETTINGS, type AppSettings, type InstalledApp } from '../types';

const SETTINGS_KEY = 'killmyapps_settings_v1';
const SELECTED_PKGS_KEY = 'killmyapps_selected_packages_v1';
const RUNNING_STATE_KEY = 'killmyapps_running_state_v1';

export function loadSettings(): AppSettings {
  try {
    const raw = localStorage.getItem(SETTINGS_KEY);
    if (!raw) return { ...DEFAULT_SETTINGS };
    const parsed = JSON.parse(raw) as Partial<AppSettings>;
    return { ...DEFAULT_SETTINGS, ...parsed };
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
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed) && parsed.every((item) => typeof item === 'string')) {
      return parsed;
    }
    return [...DEFAULT_SELECTED_PACKAGES];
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
    const runningMap = JSON.parse(raw) as Record<string, boolean>;
    return DEFAULT_APPS_CATALOG.map((app) => ({
      ...app,
      isRunning:
        typeof runningMap[app.pkgName] === 'boolean' ? runningMap[app.pkgName] : app.isRunning,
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
