import type { AppSettings, InstalledApp } from '../types.ts';
import { APP_PACKAGE_NAME } from '../data/appsCatalog.ts';

export const CRITICAL_PACKAGES = new Set<string>([
  // AOSP Core
  'android',
  'com.android.systemui',
  'com.android.settings',
  'com.android.providers.downloads',
  'com.android.providers.media',
  'com.android.bluetooth',
  'com.android.nfc',
  'com.android.phone',
  'com.android.server.telecom',
  'com.android.providers.settings',

  // Google Service / MicroG
  'com.google.android.gms',
  'com.google.android.gsf',
  'org.microg.gms.droidguard',
  'com.google.android.packageinstaller',

  // MIUI / HyperOS
  'com.miui.securitycenter',
  'com.miui.powerkeeper',
  'com.miui.guardprovider',
  'com.xiaomi.finddevice',
  'com.miui.core',
  'com.miui.home',

  // One UI
  'com.samsung.android.lool',
  'com.samsung.android.securitylogagent',
  'com.samsung.android.biometrics.app.setting',
  'com.samsung.android.incallui',
  'com.samsung.android.sm_cn',

  // ColorOS / OxygenOS
  'com.coloros.safecenter',
  'com.oplus.battery',
  'com.oplus.safe',

  // EMUI
  'com.huawei.systemmanager',
]);

export function compareAppsByName(a: InstalledApp, b: InstalledApp): number {
  const byName = a.name.localeCompare(b.name, undefined, { sensitivity: 'base' });
  if (byName !== 0) return byName;
  return a.pkgName.localeCompare(b.pkgName, undefined, { sensitivity: 'base' });
}

function matchesBaseFilters(
  app: InstalledApp,
  settings: AppSettings,
  forceHideKillMyApps: boolean
): boolean {
  if (settings.listMode === 0 && app.isSystem) return false;
  if (settings.listMode === 1 && !app.isLaunchable) return false;

  const hideKillMyApps = forceHideKillMyApps || settings.hideKillMyApps;
  if (hideKillMyApps && app.pkgName === APP_PACKAGE_NAME) return false;
  if (settings.hideCriticalSystemApps && CRITICAL_PACKAGES.has(app.pkgName)) return false;
  if (settings.hideDefaultLauncher && app.categoryRole === 'launcher') return false;
  if (settings.hideDefaultAlarm && app.categoryRole === 'alarm') return false;
  if (settings.hideDefaultKeyboard && app.categoryRole === 'keyboard') return false;
  if (settings.hideDefaultDialer && app.categoryRole === 'dialer') return false;
  if (settings.hideDefaultSMS && app.categoryRole === 'sms') return false;

  return true;
}

export function getFilteredRunningApps(
  apps: InstalledApp[],
  settings: AppSettings,
  selectedPackages: string[],
  searchQuery = '',
  forceHideKillMyApps = false
): InstalledApp[] {
  const selectedSet = new Set(selectedPackages);
  const normalizedQuery = searchQuery.trim().toLowerCase();

  return apps
    .filter((app) => {
      if (!app.isRunning) return false;
      if (!matchesBaseFilters(app, settings, forceHideKillMyApps)) return false;

      if (settings.selectionMode === 0 && selectedSet.has(app.pkgName)) return false;
      if (settings.selectionMode === 1 && !selectedSet.has(app.pkgName)) return false;

      if (normalizedQuery) {
        const matchesName = app.name.toLowerCase().includes(normalizedQuery);
        const matchesPkg = app.pkgName.toLowerCase().includes(normalizedQuery);
        if (!matchesName && !matchesPkg) return false;
      }

      return true;
    })
    .sort(compareAppsByName);
}

export function partitionSelectionApps(
  apps: InstalledApp[],
  settings: AppSettings,
  selectedPackages: string[],
  searchQuery = ''
): { selectedApps: InstalledApp[]; unselectedApps: InstalledApp[] } {
  const selectedSet = new Set(selectedPackages);
  const normalizedQuery = searchQuery.trim().toLowerCase();

  const selectedApps: InstalledApp[] = [];
  const unselectedApps: InstalledApp[] = [];

  for (const app of apps) {
    if (!matchesBaseFilters(app, settings, false)) continue;

    if (normalizedQuery) {
      const matchesName = app.name.toLowerCase().includes(normalizedQuery);
      const matchesPkg = app.pkgName.toLowerCase().includes(normalizedQuery);
      if (!matchesName && !matchesPkg) continue;
    }

    if (selectedSet.has(app.pkgName)) {
      selectedApps.push(app);
    } else {
      unselectedApps.push(app);
    }
  }

  selectedApps.sort(compareAppsByName);
  unselectedApps.sort(compareAppsByName);

  return { selectedApps, unselectedApps };
}
