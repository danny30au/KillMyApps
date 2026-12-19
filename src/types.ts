export type ThemeMode = 0 | 1 | 2; // 0 = auto, 1 = light, 2 = dark
export type KillerMode = 1 | 2 | 3; // 1 = root, 2 = shizuku, 3 = shizuku+
export type KillLevel = 0 | 1 | 2; // 0 = soft, 1 = deep, 2 = killer
export type ListMode = 0 | 1 | 2; // 0 = user, 1 = launcher, 2 = system
export type SelectionMode = 0 | 1; // 0 = exclude, 1 = include

export type AppCategoryRole =
  | 'killmyapps'
  | 'launcher'
  | 'alarm'
  | 'keyboard'
  | 'dialer'
  | 'sms'
  | 'critical';

export interface InstalledApp {
  name: string;
  pkgName: string;
  isSystem: boolean;
  isLaunchable: boolean;
  isRunning: boolean;
  categoryRole?: AppCategoryRole;
  iconColor: string;
  iconGlyph: string;
  versionName: string;
  memoryMb: number;
}

export interface AppSettings {
  themeMode: ThemeMode;
  killerMode: KillerMode;
  killLevel: KillLevel;
  listMode: ListMode;
  selectionMode: SelectionMode;
  hideKillMyApps: boolean;
  hideDefaultLauncher: boolean;
  hideDefaultAlarm: boolean;
  hideDefaultKeyboard: boolean;
  hideDefaultDialer: boolean;
  hideDefaultSMS: boolean;
  hideCriticalSystemApps: boolean;
  showPkgName: boolean;
  clickToAppInfo: boolean;
  longClickToMenu: boolean;
  showScrollAnimation: boolean;
  screenOffAutoKill: boolean;
  screenOffAutoKillDelay: number; // 0..15 minutes
  scheduledAutoKill: boolean;
  scheduledAutoKillHour: number; // 0..23
  scheduledAutoKillMinute: number; // 0 | 30
  engineAccessGranted: boolean;
}

export const DEFAULT_SETTINGS: AppSettings = {
  themeMode: 0,
  killerMode: 1,
  killLevel: 1,
  listMode: 0,
  selectionMode: 0,
  hideKillMyApps: true,
  hideDefaultLauncher: true,
  hideDefaultAlarm: true,
  hideDefaultKeyboard: true,
  hideDefaultDialer: true,
  hideDefaultSMS: true,
  hideCriticalSystemApps: true,
  showPkgName: true,
  clickToAppInfo: true,
  longClickToMenu: true,
  showScrollAnimation: true,
  screenOffAutoKill: false,
  screenOffAutoKillDelay: 0,
  scheduledAutoKill: false,
  scheduledAutoKillHour: 3,
  scheduledAutoKillMinute: 30,
  engineAccessGranted: true,
};

export interface BackupPayload {
  format: string;
  version: number;
  createdAt: string;
  appVersion: string;
  selection: {
    mode: SelectionMode;
    packages: string[];
  };
  settings: Omit<AppSettings, 'engineAccessGranted' | 'selectionMode'>;
}

export interface BackupPreviewData {
  fileName: string;
  createdAt: string;
  formattedCreatedAt: string;
  appVersion: string;
  selectionMode: SelectionMode;
  packages: string[];
  settings: Omit<AppSettings, 'engineAccessGranted'>;
  settingsCount: number;
}

export type TabRoute = 'selection' | 'home' | 'settings';

export interface ToastState {
  id: number;
  status: 'loading' | 'success' | 'error' | 'info';
  message: string;
}
