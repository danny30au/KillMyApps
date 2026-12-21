import type { AppSettings, BackupPayload, BackupPreviewData, SelectionMode } from '../types.ts';
import { APP_VERSION } from '../data/appsCatalog.ts';
import { isSafePackageName } from './killCommands.ts';

export const BACKUP_FORMAT_NAME = 'killmyapps-backup';
export const BACKUP_FORMAT_VERSION = 1;
export const MAX_BACKUP_BYTES = 2 * 1024 * 1024;
export const MAX_PACKAGE_COUNT = 10000;

export function createDefaultFileName(now = new Date()): string {
  const yyyy = now.getFullYear();
  const mm = String(now.getMonth() + 1).padStart(2, '0');
  const dd = String(now.getDate()).padStart(2, '0');
  return `KillMyApps-Backup-${yyyy}-${mm}-${dd}.json`;
}

export function createUtcTimestamp(now = new Date()): string {
  const yyyy = now.getUTCFullYear();
  const mm = String(now.getUTCMonth() + 1).padStart(2, '0');
  const dd = String(now.getUTCDate()).padStart(2, '0');
  const hh = String(now.getUTCHours()).padStart(2, '0');
  const min = String(now.getUTCMinutes()).padStart(2, '0');
  const ss = String(now.getUTCSeconds()).padStart(2, '0');
  return `${yyyy}-${mm}-${dd}T${hh}:${min}:${ss}Z`;
}

export function isValidUtcTimestamp(value: unknown): value is string {
  if (typeof value !== 'string') return false;
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})Z$/.exec(value);
  if (!match) return false;
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  const hour = Number(match[4]);
  const minute = Number(match[5]);
  const second = Number(match[6]);
  const date = new Date(Date.UTC(year, month - 1, day, hour, minute, second));
  return (
    date.getUTCFullYear() === year &&
    date.getUTCMonth() === month - 1 &&
    date.getUTCDate() === day &&
    date.getUTCHours() === hour &&
    date.getUTCMinutes() === minute &&
    date.getUTCSeconds() === second
  );
}

export function formatBackupDate(createdAt: string): string {
  if (!isValidUtcTimestamp(createdAt)) {
    const trimmed = String(createdAt).trim();
    return trimmed ? trimmed : 'Unknown';
  }
  const date = new Date(createdAt);
  const yyyy = date.getFullYear();
  const mm = String(date.getMonth() + 1).padStart(2, '0');
  const dd = String(date.getDate()).padStart(2, '0');
  const hh = String(date.getHours()).padStart(2, '0');
  const min = String(date.getMinutes()).padStart(2, '0');
  return `${yyyy}-${mm}-${dd}  ${hh}:${min}`;
}

export function formatDelayLabel(minutes: number): string {
  if (!Number.isFinite(minutes) || minutes <= 0) return 'Delay: Off';
  const clamped = Math.min(15, Math.floor(minutes));
  if (clamped === 1) return 'Delay: 1 Minute';
  return `Delay: ${clamped} Minutes`;
}

export function formatScheduledTimeLabel(timeSlot: number): string {
  const safeSlot = Number.isFinite(timeSlot) ? timeSlot : 7;
  const clamped = Math.max(0, Math.min(47, Math.floor(safeSlot)));
  const hour = Math.floor(clamped / 2);
  const minute = clamped % 2 === 0 ? '00' : '30';
  return `Around: ${String(hour).padStart(2, '0')}:${minute}`;
}

export function createBackupPayload(
  settings: AppSettings,
  selectedPackages: string[],
  now = new Date()
): BackupPayload {
  const uniquePackages = new Set<string>();
  for (const rawPkg of selectedPackages) {
    const pkg = rawPkg.trim();
    if (!isSafePackageName(pkg)) {
      throw new Error('The selection contains an invalid package name.');
    }
    uniquePackages.add(pkg);
  }
  if (uniquePackages.size > MAX_PACKAGE_COUNT) {
    throw new Error('The selection contains too many packages to back up.');
  }

  const payload: BackupPayload = {
    format: BACKUP_FORMAT_NAME,
    version: BACKUP_FORMAT_VERSION,
    createdAt: createUtcTimestamp(now),
    appVersion: APP_VERSION,
    selection: {
      mode: settings.selectionMode,
      packages: Array.from(uniquePackages),
    },
    settings: {
      themeMode: settings.themeMode,
      killerMode: settings.killerMode,
      killLevel: settings.killLevel,
      listMode: settings.listMode,
      hideKillMyApps: settings.hideKillMyApps,
      hideDefaultLauncher: settings.hideDefaultLauncher,
      hideDefaultAlarm: settings.hideDefaultAlarm,
      hideDefaultKeyboard: settings.hideDefaultKeyboard,
      hideDefaultDialer: settings.hideDefaultDialer,
      hideDefaultSMS: settings.hideDefaultSMS,
      hideCriticalSystemApps: settings.hideCriticalSystemApps,
      showPkgName: settings.showPkgName,
      clickToAppInfo: settings.clickToAppInfo,
      longClickToMenu: settings.longClickToMenu,
      showScrollAnimation: settings.showScrollAnimation,
      screenOffAutoKill: settings.screenOffAutoKill,
      screenOffAutoKillDelay: settings.screenOffAutoKillDelay,
      scheduledAutoKill: settings.scheduledAutoKill,
      scheduledAutoKillHour: settings.scheduledAutoKillHour,
      scheduledAutoKillMinute: settings.scheduledAutoKillMinute,
    },
  };

  if (new TextEncoder().encode(JSON.stringify(payload, null, 2)).length > MAX_BACKUP_BYTES) {
    throw new Error('The backup is too large.');
  }

  return payload;
}

function readInteger(
  obj: Record<string, unknown>,
  key: string,
  min: number,
  max: number
): number {
  const value = obj[key];
  if (typeof value !== 'number' || !Number.isInteger(value)) {
    throw new Error(`The backup contains an invalid value for ${key}.`);
  }
  if (value < min || value > max) {
    throw new Error(`The backup contains an out-of-range value for ${key}.`);
  }
  return value;
}

function readBoolean(obj: Record<string, unknown>, key: string): boolean {
  const value = obj[key];
  if (typeof value !== 'boolean') {
    throw new Error(`The backup contains an invalid value for ${key}.`);
  }
  return value;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

export function parseAndValidateBackup(
  jsonText: string,
  fileName = 'Selected backup file'
): BackupPreviewData {
  if (new TextEncoder().encode(jsonText).length > MAX_BACKUP_BYTES) {
    throw new Error('The selected backup is too large.');
  }

  let parsed: unknown;
  try {
    parsed = JSON.parse(jsonText);
  } catch {
    throw new Error('The selected file is not valid JSON.');
  }

  if (!isRecord(parsed)) {
    throw new Error('The backup is incomplete or has an invalid structure.');
  }

  if (parsed.format !== BACKUP_FORMAT_NAME) {
    throw new Error('This file is not a KillMyApps backup.');
  }

  const version = readInteger(parsed, 'version', 1, Number.MAX_SAFE_INTEGER);
  if (version !== BACKUP_FORMAT_VERSION) {
    throw new Error('This backup format version is not supported.');
  }

  const createdAt = parsed.createdAt;
  if (typeof createdAt !== 'string' || !createdAt.trim()) {
    throw new Error('The backup is missing createdAt.');
  }
  if (!isValidUtcTimestamp(createdAt)) {
    throw new Error('The backup contains an invalid creation date.');
  }

  const appVersion =
    typeof parsed.appVersion === 'string' && parsed.appVersion.trim()
      ? parsed.appVersion
      : 'Unknown';

  if (!isRecord(parsed.selection)) {
    throw new Error('The backup is incomplete or has an invalid structure.');
  }

  const selectionMode = readInteger(parsed.selection, 'mode', 0, 1) as SelectionMode;
  const packageArray = parsed.selection.packages;
  if (!Array.isArray(packageArray)) {
    throw new Error('The backup is incomplete or has an invalid structure.');
  }
  if (packageArray.length > MAX_PACKAGE_COUNT) {
    throw new Error('The backup contains too many selected packages.');
  }

  const uniquePackages = new Set<string>();
  for (const entry of packageArray) {
    if (typeof entry !== 'string') {
      throw new Error('The backup contains an invalid package entry.');
    }
    const pkg = entry.trim();
    if (!isSafePackageName(pkg)) {
      throw new Error('The backup contains an invalid package name.');
    }
    uniquePackages.add(pkg);
  }

  if (!isRecord(parsed.settings)) {
    throw new Error('The backup is incomplete or has an invalid structure.');
  }

  const s = parsed.settings;
  const themeMode = readInteger(s, 'themeMode', 0, 2) as 0 | 1 | 2;
  const rawKillerMode = readInteger(s, 'killerMode', 0, 3);
  const killerMode = (rawKillerMode === 0 ? 1 : rawKillerMode) as 1 | 2 | 3;
  const killLevel = readInteger(s, 'killLevel', 0, 2) as 0 | 1 | 2;
  const listMode = readInteger(s, 'listMode', 0, 2) as 0 | 1 | 2;

  const hideKillMyApps = readBoolean(s, 'hideKillMyApps');
  const hideDefaultLauncher = readBoolean(s, 'hideDefaultLauncher');
  const hideDefaultAlarm = readBoolean(s, 'hideDefaultAlarm');
  const hideDefaultKeyboard = readBoolean(s, 'hideDefaultKeyboard');
  const hideDefaultDialer = readBoolean(s, 'hideDefaultDialer');
  const hideDefaultSMS = readBoolean(s, 'hideDefaultSMS');
  const hideCriticalSystemApps = readBoolean(s, 'hideCriticalSystemApps');

  const showPkgName = readBoolean(s, 'showPkgName');
  const clickToAppInfo = readBoolean(s, 'clickToAppInfo');
  const longClickToMenu = readBoolean(s, 'longClickToMenu');
  const showScrollAnimation = readBoolean(s, 'showScrollAnimation');

  const screenOffAutoKill = readBoolean(s, 'screenOffAutoKill');
  const screenOffAutoKillDelay = readInteger(s, 'screenOffAutoKillDelay', 0, 15);
  const scheduledAutoKill = readBoolean(s, 'scheduledAutoKill');
  const scheduledAutoKillHour = readInteger(s, 'scheduledAutoKillHour', 0, 23);
  const scheduledAutoKillMinute = readInteger(s, 'scheduledAutoKillMinute', 0, 30);

  if (scheduledAutoKillMinute !== 0 && scheduledAutoKillMinute !== 30) {
    throw new Error('The backup contains an invalid scheduled time.');
  }
  const validatedMinute = scheduledAutoKillMinute as 0 | 30;

  const settingsObj: Omit<AppSettings, 'engineAccessGranted'> = {
    themeMode,
    killerMode,
    killLevel,
    listMode,
    selectionMode,
    hideKillMyApps,
    hideDefaultLauncher,
    hideDefaultAlarm,
    hideDefaultKeyboard,
    hideDefaultDialer,
    hideDefaultSMS,
    hideCriticalSystemApps,
    showPkgName,
    clickToAppInfo,
    longClickToMenu,
    showScrollAnimation,
    screenOffAutoKill,
    screenOffAutoKillDelay,
    scheduledAutoKill,
    scheduledAutoKillHour,
    scheduledAutoKillMinute: validatedMinute,
  };

  return {
    fileName,
    createdAt,
    formattedCreatedAt: formatBackupDate(createdAt),
    appVersion,
    selectionMode,
    packages: Array.from(uniquePackages),
    settings: settingsObj,
    settingsCount: Object.keys(settingsObj).length, // 20 settings keys + selectionMode = 21
  };
}
