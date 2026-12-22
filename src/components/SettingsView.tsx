import React, { useRef } from 'react';
import { Download, ExternalLink, Info, Upload } from 'lucide-react';
import type {
  AppSettings,
  KillLevel,
  KillerMode,
  ListMode,
  SelectionMode,
  ThemeMode,
} from '../types';
import { APP_VERSION } from '../data/appsCatalog';
import { formatDelayLabel, formatScheduledTimeLabel } from '../utils/backupManager';

interface SettingsViewProps {
  settings: AppSettings;
  onUpdateSettings: (patch: Partial<AppSettings>) => void;
  onExportBackup: () => void;
  onImportBackupFile: (file: File) => void;
  onOpenInfoDialog: () => void;
  onInfoToast: (msg: string) => void;
}

function SectionCard({
  title,
  children,
}: {
  title: string;
  children: React.ReactNode;
}) {
  return (
    <section className="rounded-2xl bg-white dark:bg-zinc-900 border border-slate-200 dark:border-zinc-800 shadow-xs p-5">
      <h2 className="text-base font-bold text-[#C2185B] dark:text-[#F48FB1] mb-3">
        {title}
      </h2>
      {children}
    </section>
  );
}

function RadioRow<T extends number>({
  name,
  label,
  value,
  currentValue,
  onChange,
}: {
  name: string;
  label: string;
  value: T;
  currentValue: T;
  onChange: (val: T) => void;
}) {
  const checked = currentValue === value;
  return (
    <label className="flex items-center justify-between gap-3 py-2.5 cursor-pointer select-none group">
      <span className="text-sm font-semibold text-slate-800 dark:text-zinc-200 group-hover:text-slate-950 dark:group-hover:text-white">
        {label}
      </span>
      <input
        type="radio"
        name={name}
        value={value}
        checked={checked}
        onChange={() => onChange(value)}
        className="w-4 h-4 accent-[#EC407A] cursor-pointer shrink-0"
      />
    </label>
  );
}

function CheckboxRow({
  label,
  checked,
  onChange,
}: {
  label: string;
  checked: boolean;
  onChange: (checked: boolean) => void;
}) {
  return (
    <label className="flex items-center justify-between gap-3 py-2.5 cursor-pointer select-none group">
      <span className="text-sm font-semibold text-slate-800 dark:text-zinc-200 group-hover:text-slate-950 dark:group-hover:text-white">
        {label}
      </span>
      <input
        type="checkbox"
        checked={checked}
        onChange={(e) => onChange(e.target.checked)}
        className="w-4 h-4 rounded accent-[#EC407A] cursor-pointer shrink-0"
      />
    </label>
  );
}

export function SettingsView({
  settings,
  onUpdateSettings,
  onExportBackup,
  onImportBackupFile,
  onOpenInfoDialog,
  onInfoToast,
}: SettingsViewProps) {
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const scheduledTimeSlot =
    settings.scheduledAutoKillHour * 2 + (settings.scheduledAutoKillMinute >= 30 ? 1 : 0);

  return (
    <div className="flex-1 overflow-y-auto overscroll-y-contain p-4 sm:p-6">
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 items-start">
        <SectionCard title="Application Theme">
          <div className="divide-y divide-slate-100 dark:divide-zinc-800/70">
            <RadioRow<ThemeMode>
              name="themeMode"
              label="Auto"
              value={0}
              currentValue={settings.themeMode}
              onChange={(themeMode) => onUpdateSettings({ themeMode })}
            />
            <RadioRow<ThemeMode>
              name="themeMode"
              label="Light"
              value={1}
              currentValue={settings.themeMode}
              onChange={(themeMode) => onUpdateSettings({ themeMode })}
            />
            <RadioRow<ThemeMode>
              name="themeMode"
              label="Dark"
              value={2}
              currentValue={settings.themeMode}
              onChange={(themeMode) => onUpdateSettings({ themeMode })}
            />
          </div>
        </SectionCard>

        <SectionCard title="Killer Engine">
          <div className="divide-y divide-slate-100 dark:divide-zinc-800/70">
            <RadioRow<KillerMode>
              name="killerMode"
              label="Root"
              value={1}
              currentValue={settings.killerMode}
              onChange={(killerMode) => onUpdateSettings({ killerMode })}
            />
            <RadioRow<KillerMode>
              name="killerMode"
              label="Shizuku"
              value={2}
              currentValue={settings.killerMode}
              onChange={(killerMode) => onUpdateSettings({ killerMode })}
            />
            <RadioRow<KillerMode>
              name="killerMode"
              label="Shizuku+"
              value={3}
              currentValue={settings.killerMode}
              onChange={(killerMode) => onUpdateSettings({ killerMode })}
            />
          </div>
          <p className="mt-3 text-xs text-slate-600 dark:text-zinc-400 leading-relaxed">
            Note: Shizuku+ is still standard Shizuku under the hood. It uses an AIDL UserService
            for higher stability and better compatibility with modified Shizuku builds.
          </p>
          <div className="mt-3 pt-3 border-t border-slate-100 dark:border-zinc-800 flex items-center justify-between gap-3">
            <label className="flex items-center gap-2 text-xs font-semibold text-slate-700 dark:text-zinc-300 cursor-pointer">
              <input
                type="checkbox"
                checked={settings.engineAccessGranted}
                onChange={(e) => {
                  onUpdateSettings({ engineAccessGranted: e.target.checked });
                  onInfoToast(
                    e.target.checked
                      ? 'Root/Shizuku access enabled'
                      : 'Root/Shizuku access revoked'
                  );
                }}
                className="w-4 h-4 rounded accent-[#EC407A]"
              />
              Simulate Root / Shizuku permission granted
            </label>
            <button
              type="button"
              onClick={onOpenInfoDialog}
              className="inline-flex items-center gap-1 text-xs font-semibold text-[#C2185B] dark:text-[#F48FB1] hover:underline shrink-0"
            >
              <Info className="w-3.5 h-3.5" aria-hidden="true" />
              Help
            </button>
          </div>
        </SectionCard>

        <SectionCard title="Kill Level">
          <div className="divide-y divide-slate-100 dark:divide-zinc-800/70">
            <RadioRow<KillLevel>
              name="killLevel"
              label="Soft (hibernate + keep notifications)"
              value={0}
              currentValue={settings.killLevel}
              onChange={(killLevel) => onUpdateSettings({ killLevel })}
            />
            <RadioRow<KillLevel>
              name="killLevel"
              label="Deep (default full stop)"
              value={1}
              currentValue={settings.killLevel}
              onChange={(killLevel) => onUpdateSettings({ killLevel })}
            />
            <RadioRow<KillLevel>
              name="killLevel"
              label="Killer (deeper than deep + clear recents)"
              value={2}
              currentValue={settings.killLevel}
              onChange={(killLevel) => onUpdateSettings({ killLevel })}
            />
          </div>
          <p className="mt-3 text-xs text-slate-600 dark:text-zinc-400 leading-relaxed">
            Note: Apps killed in Soft level will appear again in the running apps list. This is
            normal behavior since they are not completely dead.
          </p>
        </SectionCard>

        <SectionCard title="Source Mode">
          <div className="divide-y divide-slate-100 dark:divide-zinc-800/70">
            <RadioRow<ListMode>
              name="listMode"
              label="User (only load user installed apps)"
              value={0}
              currentValue={settings.listMode}
              onChange={(listMode) => onUpdateSettings({ listMode })}
            />
            <RadioRow<ListMode>
              name="listMode"
              label="Launcher (only load launchable apps)"
              value={1}
              currentValue={settings.listMode}
              onChange={(listMode) => onUpdateSettings({ listMode })}
            />
            <RadioRow<ListMode>
              name="listMode"
              label="System (load all apps)"
              value={2}
              currentValue={settings.listMode}
              onChange={(listMode) => onUpdateSettings({ listMode })}
            />
          </div>
        </SectionCard>

        <SectionCard title="Selection Mode">
          <div className="divide-y divide-slate-100 dark:divide-zinc-800/70">
            <RadioRow<SelectionMode>
              name="selectionMode"
              label="Exclude (don't kill selected apps)"
              value={0}
              currentValue={settings.selectionMode}
              onChange={(selectionMode) => onUpdateSettings({ selectionMode })}
            />
            <RadioRow<SelectionMode>
              name="selectionMode"
              label="Include (only kill selected apps)"
              value={1}
              currentValue={settings.selectionMode}
              onChange={(selectionMode) => onUpdateSettings({ selectionMode })}
            />
          </div>
        </SectionCard>

        <SectionCard title="Hide Critical Apps">
          <div className="divide-y divide-slate-100 dark:divide-zinc-800/70">
            <CheckboxRow
              label="Hide KillMyApps app"
              checked={settings.hideKillMyApps}
              onChange={(hideKillMyApps) => onUpdateSettings({ hideKillMyApps })}
            />
            <CheckboxRow
              label="Hide default Launcher app"
              checked={settings.hideDefaultLauncher}
              onChange={(hideDefaultLauncher) => onUpdateSettings({ hideDefaultLauncher })}
            />
            <CheckboxRow
              label="Hide default Alarm app"
              checked={settings.hideDefaultAlarm}
              onChange={(hideDefaultAlarm) => onUpdateSettings({ hideDefaultAlarm })}
            />
            <CheckboxRow
              label="Hide default Keyboard app"
              checked={settings.hideDefaultKeyboard}
              onChange={(hideDefaultKeyboard) => onUpdateSettings({ hideDefaultKeyboard })}
            />
            <CheckboxRow
              label="Hide default Dialer app"
              checked={settings.hideDefaultDialer}
              onChange={(hideDefaultDialer) => onUpdateSettings({ hideDefaultDialer })}
            />
            <CheckboxRow
              label="Hide default SMS app"
              checked={settings.hideDefaultSMS}
              onChange={(hideDefaultSMS) => onUpdateSettings({ hideDefaultSMS })}
            />
            <CheckboxRow
              label="Hide critical system apps"
              checked={settings.hideCriticalSystemApps}
              onChange={(hideCriticalSystemApps) =>
                onUpdateSettings({ hideCriticalSystemApps })
              }
            />
          </div>
        </SectionCard>

        <SectionCard title="List UI">
          <div className="divide-y divide-slate-100 dark:divide-zinc-800/70">
            <CheckboxRow
              label="Show apps package name"
              checked={settings.showPkgName}
              onChange={(showPkgName) => onUpdateSettings({ showPkgName })}
            />
            <CheckboxRow
              label="Show fancy list animation"
              checked={settings.showScrollAnimation}
              onChange={(showScrollAnimation) => onUpdateSettings({ showScrollAnimation })}
            />
            <CheckboxRow
              label="Tap on apps to open app info settings"
              checked={settings.clickToAppInfo}
              onChange={(clickToAppInfo) => onUpdateSettings({ clickToAppInfo })}
            />
            <CheckboxRow
              label="Tap and hold on apps to copy package name"
              checked={settings.longClickToMenu}
              onChange={(longClickToMenu) => onUpdateSettings({ longClickToMenu })}
            />
          </div>
        </SectionCard>

        <SectionCard title="Auto Killer">
          <div className="divide-y divide-slate-100 dark:divide-zinc-800/70">
            <div className="pb-2">
              <CheckboxRow
                label="Auto kill on screen lock"
                checked={settings.screenOffAutoKill}
                onChange={(screenOffAutoKill) => onUpdateSettings({ screenOffAutoKill })}
              />
              {settings.screenOffAutoKill && (
                <div className="mt-2 mb-2 px-2 flex items-center gap-4">
                  <span className="text-xs font-bold text-slate-700 dark:text-zinc-300 w-32 shrink-0 tabular-nums">
                    {formatDelayLabel(settings.screenOffAutoKillDelay)}
                  </span>
                  <input
                    type="range"
                    min={0}
                    max={15}
                    step={1}
                    value={settings.screenOffAutoKillDelay}
                    onChange={(e) =>
                      onUpdateSettings({ screenOffAutoKillDelay: Number(e.target.value) })
                    }
                    aria-label="Screen lock auto kill delay in minutes"
                    className="flex-1 accent-[#EC407A] cursor-pointer"
                  />
                </div>
              )}
            </div>

            <div className="pt-1">
              <CheckboxRow
                label="Auto kill at scheduled time"
                checked={settings.scheduledAutoKill}
                onChange={(scheduledAutoKill) => onUpdateSettings({ scheduledAutoKill })}
              />
              {settings.scheduledAutoKill && (
                <div className="mt-2 mb-2 px-2 flex items-center gap-4">
                  <span className="text-xs font-bold text-slate-700 dark:text-zinc-300 w-32 shrink-0 tabular-nums">
                    {formatScheduledTimeLabel(scheduledTimeSlot)}
                  </span>
                  <input
                    type="range"
                    min={0}
                    max={47}
                    step={1}
                    value={scheduledTimeSlot}
                    onChange={(e) => {
                      const slot = Number(e.target.value);
                      onUpdateSettings({
                        scheduledAutoKillHour: Math.floor(slot / 2),
                        scheduledAutoKillMinute: slot % 2 === 0 ? 0 : 30,
                      });
                    }}
                    aria-label="Scheduled auto kill time"
                    className="flex-1 accent-[#EC407A] cursor-pointer"
                  />
                </div>
              )}
            </div>
          </div>
          <p className="mt-3 text-xs text-slate-600 dark:text-zinc-400 leading-relaxed">
            WARNING: Auto kill forcibly closes background apps without confirmation, which can
            cause unsaved data loss, broken downloads, or other related problems. Please use this
            feature with caution.
          </p>
        </SectionCard>

        <SectionCard title="Backup & Restore">
          <p className="text-xs text-slate-600 dark:text-zinc-400 leading-relaxed mb-4">
            Export your Settings and app Selection to local storage, or restore them from an
            existing backup.
          </p>
          <input
            ref={fileInputRef}
            type="file"
            accept=".json,application/json"
            tabIndex={-1}
            aria-hidden="true"
            aria-label="Import backup JSON file"
            className="sr-only"
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (file) {
                onImportBackupFile(file);
              }
              e.target.value = '';
            }}
          />
          <div className="grid grid-cols-2 gap-3">
            <button
              type="button"
              onClick={onExportBackup}
              className="inline-flex items-center justify-center gap-2 px-4 py-2.5 rounded-lg border border-slate-300 dark:border-zinc-700 text-xs font-bold text-[#C2185B] dark:text-[#F48FB1] hover:bg-pink-50 dark:hover:bg-pink-950/30 transition-colors"
            >
              <Download className="w-3.5 h-3.5" aria-hidden="true" />
              Backup
            </button>
            <button
              type="button"
              onClick={() => fileInputRef.current?.click()}
              className="inline-flex items-center justify-center gap-2 px-4 py-2.5 rounded-lg border border-slate-300 dark:border-zinc-700 text-xs font-bold text-[#C2185B] dark:text-[#F48FB1] hover:bg-pink-50 dark:hover:bg-pink-950/30 transition-colors"
            >
              <Upload className="w-3.5 h-3.5" aria-hidden="true" />
              Restore
            </button>
          </div>
        </SectionCard>

        <SectionCard title="About">
          <div className="flex flex-col items-center text-center py-2">
            <div className="flex items-center gap-4 mb-3">
              <a
                href="https://github.com/dedeadend/KillMyApps/"
                target="_blank"
                rel="noopener noreferrer"
                aria-label="GitHub repository"
                className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-slate-200 dark:border-zinc-700 text-xs font-semibold text-slate-700 dark:text-zinc-200 hover:bg-slate-100 dark:hover:bg-zinc-800 transition-colors"
              >
                GitHub
                <ExternalLink className="w-3.5 h-3.5" aria-hidden="true" />
              </a>
              <a
                href="https://t.me/dedeadend_projects/"
                target="_blank"
                rel="noopener noreferrer"
                aria-label="Telegram channel"
                className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-slate-200 dark:border-zinc-700 text-xs font-semibold text-slate-700 dark:text-zinc-200 hover:bg-slate-100 dark:hover:bg-zinc-800 transition-colors"
              >
                Telegram
                <ExternalLink className="w-3.5 h-3.5" aria-hidden="true" />
              </a>
            </div>
            <p className="text-sm font-bold text-slate-900 dark:text-zinc-100">
              Developed by DeDeadend
            </p>
            <p className="text-xs font-bold text-slate-500 dark:text-zinc-400 mt-1 tabular-nums">
              version {APP_VERSION}
            </p>
          </div>
        </SectionCard>
      </div>
    </div>
  );
}
