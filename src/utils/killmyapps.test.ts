import test from 'node:test';
import assert from 'node:assert/strict';
import { DEFAULT_APPS_CATALOG, DEFAULT_SELECTED_PACKAGES } from '../data/appsCatalog.ts';
import { DEFAULT_SETTINGS, type AppSettings } from '../types.ts';
import { getFilteredRunningApps, partitionSelectionApps } from './appFilter.ts';
import { buildBatchScript, buildSingleKillScript, isSafePackageName } from './killCommands.ts';
import {
  MAX_BACKUP_BYTES,
  createBackupPayload,
  createDefaultFileName,
  formatBackupDate,
  formatDelayLabel,
  formatScheduledTimeLabel,
  isValidUtcTimestamp,
  parseAndValidateBackup,
} from './backupManager.ts';
import { loadAppsState, loadSelectedPackages, loadSettings } from './storage.ts';

function installMockLocalStorage(initial: Record<string, string> = {}) {
  const store = new Map<string, string>(Object.entries(initial));
  const mock = {
    getItem: (k: string) => store.get(k) ?? null,
    setItem: (k: string, v: string) => void store.set(k, v),
    removeItem: (k: string) => void store.delete(k),
    clear: () => store.clear(),
  };
  Object.defineProperty(globalThis, 'localStorage', {
    value: mock,
    configurable: true,
    writable: true,
  });
  return store;
}

test('getFilteredRunningApps applies Exclude and Include selection modes', () => {
  const excludeSettings: AppSettings = { ...DEFAULT_SETTINGS, selectionMode: 0, listMode: 0 };
  const excludedResult = getFilteredRunningApps(
    DEFAULT_APPS_CATALOG,
    excludeSettings,
    DEFAULT_SELECTED_PACKAGES
  );
  assert.equal(excludedResult.some((a) => a.pkgName === 'org.telegram.messenger'), false);
  assert.equal(excludedResult.some((a) => a.pkgName === 'com.spotify.music'), true);

  const includeSettings: AppSettings = { ...DEFAULT_SETTINGS, selectionMode: 1, listMode: 0 };
  const includedResult = getFilteredRunningApps(
    DEFAULT_APPS_CATALOG,
    includeSettings,
    DEFAULT_SELECTED_PACKAGES
  );
  assert.deepEqual(
    includedResult.map((a) => a.pkgName),
    ['com.x8bit.bitwarden', 'org.telegram.messenger']
  );
});

test('getFilteredRunningApps respects listMode, searchQuery, and hide flags', () => {
  const systemVisible: AppSettings = {
    ...DEFAULT_SETTINGS,
    listMode: 2,
    hideCriticalSystemApps: false,
    hideDefaultAlarm: false,
    hideKillMyApps: false,
  };
  const withCritical = getFilteredRunningApps(DEFAULT_APPS_CATALOG, systemVisible, []);
  assert.equal(withCritical.some((a) => a.pkgName === 'com.android.systemui'), true);
  assert.equal(withCritical.some((a) => a.pkgName === 'com.google.android.deskclock'), true);
  assert.equal(withCritical.some((a) => a.pkgName === 'dedeadend.killmyapps'), true);

  const systemHidden: AppSettings = {
    ...DEFAULT_SETTINGS,
    listMode: 2,
    hideCriticalSystemApps: true,
    hideDefaultAlarm: true,
    hideKillMyApps: true,
  };
  const withoutCritical = getFilteredRunningApps(DEFAULT_APPS_CATALOG, systemHidden, []);
  assert.equal(withoutCritical.some((a) => a.pkgName === 'com.android.systemui'), false);
  assert.equal(withoutCritical.some((a) => a.pkgName === 'com.google.android.deskclock'), false);
  assert.equal(withoutCritical.some((a) => a.pkgName === 'dedeadend.killmyapps'), false);

  const forcedHide = getFilteredRunningApps(DEFAULT_APPS_CATALOG, systemVisible, [], '', true);
  assert.equal(forcedHide.some((a) => a.pkgName === 'dedeadend.killmyapps'), false);

  const searched = getFilteredRunningApps(DEFAULT_APPS_CATALOG, DEFAULT_SETTINGS, [], 'spotify');
  assert.deepEqual(
    searched.map((a) => a.pkgName),
    ['com.spotify.music']
  );

  const launcherMode = getFilteredRunningApps(
    DEFAULT_APPS_CATALOG,
    { ...DEFAULT_SETTINGS, listMode: 1 },
    []
  );
  assert.ok(launcherMode.every((a) => a.isLaunchable));
});

test('partitionSelectionApps separates selected and unselected apps sorted alphabetically and filters by search', () => {
  const { selectedApps, unselectedApps } = partitionSelectionApps(
    DEFAULT_APPS_CATALOG,
    DEFAULT_SETTINGS,
    ['org.telegram.messenger', 'com.spotify.music']
  );
  assert.deepEqual(
    selectedApps.map((a) => a.name),
    ['Spotify', 'Telegram']
  );
  assert.equal(unselectedApps.some((a) => a.pkgName === 'com.spotify.music'), false);
  assert.equal(unselectedApps.some((a) => a.name === 'Duolingo'), true);

  const filtered = partitionSelectionApps(
    DEFAULT_APPS_CATALOG,
    DEFAULT_SETTINGS,
    ['org.telegram.messenger', 'com.spotify.music'],
    'spot'
  );
  assert.deepEqual(
    filtered.selectedApps.map((a) => a.pkgName),
    ['com.spotify.music']
  );
  assert.equal(filtered.unselectedApps.length, 0);
});

test('killCommands validates package names and builds level-specific scripts', () => {
  assert.equal(isSafePackageName('com.spotify.music'), true);
  assert.equal(isSafePackageName('a.b'), true);
  assert.equal(isSafePackageName('ab'), false);
  assert.equal(isSafePackageName('bad;rm -rf /'), false);
  assert.equal(isSafePackageName('nodot'), false);
  assert.equal(isSafePackageName('.leading.dot'), false);
  assert.equal(isSafePackageName('trailing.dot.'), false);
  assert.equal(isSafePackageName('double..dot'), false);
  assert.equal(isSafePackageName(`a.${'b'.repeat(254)}`), false);

  assert.equal(buildSingleKillScript('bad;id', 1), null);
  const soft = buildSingleKillScript('com.spotify.music', 0);
  assert.ok(soft?.includes('cmd activity kill com.spotify.music'));
  assert.ok(soft?.includes('cmd activity set-inactive com.spotify.music true'));
  const deep = buildSingleKillScript('com.spotify.music', 1);
  assert.ok(deep?.includes('cmd activity force-stop com.spotify.music'));

  const batch = buildBatchScript(['dedeadend.killmyapps', 'com.discord', 'bad;id'], 2, true);
  assert.equal(batch.killSelf, true);
  assert.equal(batch.targetCount, 1);
  assert.ok(batch.script.includes('cmd activity force-stop com.discord'));
  assert.ok(batch.script.includes('cmd package suspend com.discord'));
  assert.ok(batch.script.includes('keyevent 223'));
  assert.equal(batch.script.includes('bad;id'), false);

  const selfOnly = buildBatchScript(['dedeadend.killmyapps'], 1, false);
  assert.equal(selfOnly.killSelf, true);
  assert.equal(selfOnly.targetCount, 0);
  assert.equal(selfOnly.script, '');

  const empty = buildBatchScript([], 1, false);
  assert.equal(empty.killSelf, false);
  assert.equal(empty.targetCount, 0);
  assert.equal(empty.script, '');
});

test('backup round-trip serializes, deduplicates, validates schema, and normalizes legacy killerMode 0', () => {
  const payload = createBackupPayload(
    { ...DEFAULT_SETTINGS, themeMode: 2, killLevel: 2, selectionMode: 1 },
    ['com.spotify.music', 'org.telegram.messenger', 'com.spotify.music'],
    new Date('2026-03-15T10:20:30Z')
  );
  assert.deepEqual(payload.selection.packages, ['com.spotify.music', 'org.telegram.messenger']);

  const preview = parseAndValidateBackup(JSON.stringify(payload), 'my-backup.json');
  assert.equal(preview.fileName, 'my-backup.json');
  assert.equal(preview.selectionMode, 1);
  assert.deepEqual(preview.packages, ['com.spotify.music', 'org.telegram.messenger']);
  assert.equal(preview.settings.themeMode, 2);
  assert.equal(preview.settings.killLevel, 2);
  assert.equal(preview.settingsCount, 21);

  const legacyMode = parseAndValidateBackup(
    JSON.stringify({ ...payload, settings: { ...payload.settings, killerMode: 0 } })
  );
  assert.equal(legacyMode.settings.killerMode, 1);

  assert.throws(
    () => createBackupPayload(DEFAULT_SETTINGS, ['bad;cmd']),
    /invalid package name/
  );
  assert.throws(
    () => parseAndValidateBackup('x'.repeat(MAX_BACKUP_BYTES + 1)),
    /too large/
  );
  assert.throws(
    () => parseAndValidateBackup(JSON.stringify({ ...payload, format: 'wrong' })),
    /not a KillMyApps backup/
  );
  assert.throws(
    () => parseAndValidateBackup(JSON.stringify({ ...payload, version: 99 })),
    /not supported/
  );
  assert.throws(
    () =>
      parseAndValidateBackup(
        JSON.stringify({
          ...payload,
          settings: { ...payload.settings, scheduledAutoKillMinute: 15 },
        })
      ),
    /invalid scheduled time/
  );
  assert.equal(isValidUtcTimestamp('2026-02-30T10:00:00Z'), false);
  assert.equal(isValidUtcTimestamp('2026-03-15T10:20:30Z'), true);
  assert.equal(formatBackupDate('invalid'), 'invalid');
  assert.equal(createDefaultFileName(new Date(2026, 0, 5)), 'KillMyApps-Backup-2026-01-05.json');
});

test('storage loaders sanitize corrupted JSON, invalid enums, and unsafe package names', () => {
  installMockLocalStorage({
    killmyapps_settings_v1: '"corrupt-string"',
    killmyapps_selected_packages_v1: JSON.stringify([
      'com.spotify.music',
      'com.spotify.music',
      'bad;cmd',
      123,
    ]),
    killmyapps_running_state_v1: 'null',
  });
  assert.deepEqual(loadSettings(), DEFAULT_SETTINGS);
  assert.deepEqual(loadSelectedPackages(), ['com.spotify.music']);
  assert.equal(loadAppsState().length, DEFAULT_APPS_CATALOG.length);

  installMockLocalStorage({
    killmyapps_settings_v1: JSON.stringify({
      killerMode: 99,
      killLevel: 5,
      screenOffAutoKillDelay: 999,
      scheduledAutoKillHour: 99,
      scheduledAutoKillMinute: 15,
      themeMode: 2,
    }),
  });
  const sanitized = loadSettings();
  assert.equal(sanitized.killerMode, DEFAULT_SETTINGS.killerMode);
  assert.equal(sanitized.killLevel, DEFAULT_SETTINGS.killLevel);
  assert.equal(sanitized.screenOffAutoKillDelay, DEFAULT_SETTINGS.screenOffAutoKillDelay);
  assert.equal(sanitized.scheduledAutoKillHour, DEFAULT_SETTINGS.scheduledAutoKillHour);
  assert.equal(sanitized.scheduledAutoKillMinute, DEFAULT_SETTINGS.scheduledAutoKillMinute);
  assert.equal(sanitized.themeMode, 2);
});

test('delay and scheduled time labels match Android formatting and handle edge values', () => {
  assert.equal(formatDelayLabel(0), 'Delay: Off');
  assert.equal(formatDelayLabel(Number.NaN), 'Delay: Off');
  assert.equal(formatDelayLabel(1), 'Delay: 1 Minute');
  assert.equal(formatDelayLabel(5), 'Delay: 5 Minutes');
  assert.equal(formatDelayLabel(999), 'Delay: 15 Minutes');
  assert.equal(formatScheduledTimeLabel(7), 'Around: 03:30');
  assert.equal(formatScheduledTimeLabel(Number.NaN), 'Around: 03:30');
  assert.equal(formatScheduledTimeLabel(0), 'Around: 00:00');
  assert.equal(formatScheduledTimeLabel(47), 'Around: 23:30');
});
