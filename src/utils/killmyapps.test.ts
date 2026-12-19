import test from 'node:test';
import assert from 'node:assert/strict';
import { DEFAULT_APPS_CATALOG, DEFAULT_SELECTED_PACKAGES } from '../data/appsCatalog';
import { DEFAULT_SETTINGS, type AppSettings } from '../types';
import { getFilteredRunningApps, partitionSelectionApps } from './appFilter';
import { buildBatchScript, buildSingleKillScript, isSafePackageName } from './killCommands';
import {
  createBackupPayload,
  formatDelayLabel,
  formatScheduledTimeLabel,
  parseAndValidateBackup,
} from './backupManager';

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

test('getFilteredRunningApps respects listMode and hide flags', () => {
  const systemVisible: AppSettings = {
    ...DEFAULT_SETTINGS,
    listMode: 2,
    hideCriticalSystemApps: false,
    hideDefaultAlarm: false,
  };
  const withCritical = getFilteredRunningApps(DEFAULT_APPS_CATALOG, systemVisible, []);
  assert.equal(withCritical.some((a) => a.pkgName === 'com.android.systemui'), true);
  assert.equal(withCritical.some((a) => a.pkgName === 'com.google.android.deskclock'), true);

  const systemHidden: AppSettings = {
    ...DEFAULT_SETTINGS,
    listMode: 2,
    hideCriticalSystemApps: true,
    hideDefaultAlarm: true,
  };
  const withoutCritical = getFilteredRunningApps(DEFAULT_APPS_CATALOG, systemHidden, []);
  assert.equal(withoutCritical.some((a) => a.pkgName === 'com.android.systemui'), false);
  assert.equal(withoutCritical.some((a) => a.pkgName === 'com.google.android.deskclock'), false);
});

test('partitionSelectionApps separates selected and unselected apps sorted alphabetically', () => {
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
});

test('killCommands validates package names and builds level-specific scripts', () => {
  assert.equal(isSafePackageName('com.spotify.music'), true);
  assert.equal(isSafePackageName('bad;rm -rf /'), false);
  assert.equal(isSafePackageName('nodot'), false);

  const soft = buildSingleKillScript('com.spotify.music', 0);
  assert.ok(soft?.includes('cmd activity kill com.spotify.music'));
  assert.ok(soft?.includes('cmd activity set-inactive com.spotify.music true'));

  const batch = buildBatchScript(['dedeadend.killmyapps', 'com.discord'], 2, true);
  assert.equal(batch.killSelf, true);
  assert.equal(batch.targetCount, 1);
  assert.ok(batch.script.includes('cmd activity force-stop com.discord'));
  assert.ok(batch.script.includes('cmd package suspend com.discord'));
  assert.ok(batch.script.includes('keyevent 223'));
});

test('backup round-trip serializes and validates schema accurately', () => {
  const payload = createBackupPayload(
    { ...DEFAULT_SETTINGS, themeMode: 2, killLevel: 2, selectionMode: 1 },
    ['com.spotify.music', 'org.telegram.messenger', 'com.spotify.music'],
    new Date('2026-03-15T10:20:30Z')
  );
  const preview = parseAndValidateBackup(JSON.stringify(payload), 'my-backup.json');
  assert.equal(preview.fileName, 'my-backup.json');
  assert.equal(preview.selectionMode, 1);
  assert.deepEqual(preview.packages, ['com.spotify.music', 'org.telegram.messenger']);
  assert.equal(preview.settings.themeMode, 2);
  assert.equal(preview.settings.killLevel, 2);
  assert.equal(preview.settingsCount, 20);

  assert.throws(
    () => parseAndValidateBackup(JSON.stringify({ ...payload, format: 'wrong' })),
    /not a KillMyApps backup/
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
});

test('delay and scheduled time labels match Android formatting', () => {
  assert.equal(formatDelayLabel(0), 'Delay: Off');
  assert.equal(formatDelayLabel(1), 'Delay: 1 Minute');
  assert.equal(formatDelayLabel(5), 'Delay: 5 Minutes');
  assert.equal(formatScheduledTimeLabel(7), 'Around: 03:30');
  assert.equal(formatScheduledTimeLabel(0), 'Around: 00:00');
  assert.equal(formatScheduledTimeLabel(47), 'Around: 23:30');
});
