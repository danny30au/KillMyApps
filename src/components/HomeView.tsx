import { useState } from 'react';
import { Info, RefreshCw, Terminal } from 'lucide-react';
import type { AppSettings, InstalledApp } from '../types';
import { buildBatchScript } from '../utils/killCommands';
import { AppRow } from './AppRow';

interface HomeViewProps {
  apps: InstalledApp[];
  totalUnfilteredCount: number;
  settings: AppSettings;
  searchQuery: string;
  onKillApp: (app: InstalledApp) => void;
  onKillAll: () => void;
  onRefresh: () => void;
  onInspectApp: (app: InstalledApp) => void;
  onCopyPkg: (pkgName: string) => void;
  onOpenInfo: () => void;
}

const KILLER_LABELS = {
  1: 'Root',
  2: 'Shizuku',
  3: 'Shizuku+',
} as const;

const KILL_LEVEL_LABELS = {
  0: 'Soft',
  1: 'Deep',
  2: 'Killer',
} as const;

export function HomeView({
  apps,
  totalUnfilteredCount,
  settings,
  searchQuery,
  onKillApp,
  onKillAll,
  onRefresh,
  onInspectApp,
  onCopyPkg,
  onOpenInfo,
}: HomeViewProps) {
  const [imgFailed, setImgFailed] = useState(false);
  const [showScriptPreview, setShowScriptPreview] = useState(false);

  const isAllDead = totalUnfilteredCount === 0;
  const isSearchEmpty = totalUnfilteredCount > 0 && apps.length === 0;

  const batchPreview = showScriptPreview
    ? buildBatchScript(
        apps.map((a) => a.pkgName),
        settings.killLevel,
        false
      )
    : null;

  const previewText = batchPreview
    ? batchPreview.script
      ? batchPreview.killSelf
        ? `${batchPreview.script}# Note: KillMyApps also terminates itself via Killer.selfDestruct().`
        : batchPreview.script
      : batchPreview.killSelf
      ? '# KillMyApps will terminate itself via Killer.selfDestruct().'
      : '# No target packages in the current list.'
    : '';

  return (
    <div className="flex flex-col flex-1 min-h-0">
      {/* Sub-header context & actions */}
      <div className="flex flex-wrap items-center justify-between gap-3 px-4 sm:px-6 py-3 border-b border-slate-200 dark:border-zinc-800 bg-white dark:bg-zinc-900">
        <div className="flex items-center gap-2 text-xs text-slate-500 dark:text-zinc-400 tabular-nums">
          <span className="font-semibold text-slate-800 dark:text-zinc-200">
            {apps.length} {apps.length === 1 ? 'running app' : 'running apps'}
          </span>
          <span aria-hidden="true">·</span>
          <span>{KILLER_LABELS[settings.killerMode]}</span>
          <span aria-hidden="true">·</span>
          <span>{KILL_LEVEL_LABELS[settings.killLevel]}</span>
          <span aria-hidden="true">·</span>
          <span>{settings.selectionMode === 0 ? 'Exclude mode' : 'Include mode'}</span>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setShowScriptPreview((prev) => !prev)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium text-slate-600 dark:text-zinc-300 hover:bg-slate-100 dark:hover:bg-zinc-800 transition-colors whitespace-nowrap shrink-0"
            aria-expanded={showScriptPreview}
          >
            <Terminal className="w-3.5 h-3.5" aria-hidden="true" />
            Shell Script
          </button>
          <button
            type="button"
            onClick={onOpenInfo}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium text-slate-600 dark:text-zinc-300 hover:bg-slate-100 dark:hover:bg-zinc-800 transition-colors whitespace-nowrap shrink-0"
          >
            <Info className="w-3.5 h-3.5" aria-hidden="true" />
            Requirements
          </button>
          <button
            type="button"
            onClick={onRefresh}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium text-slate-700 dark:text-zinc-200 bg-slate-100 dark:bg-zinc-800 hover:bg-slate-200 dark:hover:bg-zinc-700 transition-colors whitespace-nowrap shrink-0"
          >
            <RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />
            Refresh
          </button>
        </div>
      </div>

      {showScriptPreview && (
        <div className="px-4 sm:px-6 py-3 bg-slate-50 dark:bg-zinc-950 border-b border-slate-200 dark:border-zinc-800">
          <div className="text-xs font-medium text-slate-600 dark:text-zinc-400 mb-1.5">
            Batch shell script ({KILLER_LABELS[settings.killerMode]} ·{' '}
            {KILL_LEVEL_LABELS[settings.killLevel]})
          </div>
          <pre className="rounded-xl bg-slate-900 text-slate-100 p-3 text-[11px] font-mono overflow-x-auto max-h-40 leading-relaxed">
            {previewText}
          </pre>
        </div>
      )}

      {/* Main list / Empty state */}
      <div className="flex-1 overflow-y-auto">
        {isAllDead ? (
          <div className="flex flex-col items-center justify-center min-h-[380px] px-6 py-12 text-center">
            {!imgFailed ? (
              <img
                src="/luffy.png"
                alt="All apps stopped illustration"
                onError={() => setImgFailed(true)}
                className="w-32 h-32 object-contain mb-4 select-none"
              />
            ) : (
              <div className="w-28 h-28 rounded-full bg-pink-50 dark:bg-pink-950/40 flex items-center justify-center text-[#C2185B] dark:text-[#F48FB1] mb-4 font-display text-2xl font-bold">
                0
              </div>
            )}
            <p className="text-lg font-bold text-slate-900 dark:text-zinc-100">
              All DEAD
            </p>
            <p className="text-sm text-slate-500 dark:text-zinc-400 mt-1 max-w-sm">
              No matching running apps remain. Refresh to scan again or relaunch stopped apps.
            </p>
            <button
              type="button"
              onClick={onRefresh}
              className="mt-5 inline-flex items-center gap-2 px-4 py-2 rounded-lg bg-[#C2185B] hover:bg-[#AD1457] text-white text-xs font-semibold transition-colors"
            >
              <RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />
              Scan Running Apps
            </button>
          </div>
        ) : isSearchEmpty ? (
          <div className="flex flex-col items-center justify-center min-h-[300px] px-6 py-12 text-center">
            <p className="text-base font-bold text-slate-800 dark:text-zinc-200">
              No apps match &ldquo;{searchQuery}&rdquo;
            </p>
            <p className="text-xs text-slate-500 dark:text-zinc-400 mt-1">
              Clear the search query to see all {totalUnfilteredCount} running apps.
            </p>
          </div>
        ) : (
          <div>
            {apps.map((app, index) => (
              <AppRow
                key={app.pkgName}
                app={app}
                index={index}
                showPkgName={settings.showPkgName}
                clickToAppInfo={settings.clickToAppInfo}
                longClickToMenu={settings.longClickToMenu}
                showScrollAnimation={settings.showScrollAnimation}
                variant="kill"
                onAction={onKillApp}
                onInspect={onInspectApp}
                onCopyPkg={onCopyPkg}
              />
            ))}
          </div>
        )}
      </div>

      {/* Bottom KILL ALL bar */}
      {!isAllDead && apps.length > 0 && (
        <div className="shrink-0 p-3 sm:px-6 bg-white dark:bg-zinc-900 border-t border-slate-200 dark:border-zinc-800">
          <button
            type="button"
            onClick={onKillAll}
            className="w-full py-3 rounded-xl bg-[#C2185B] hover:bg-[#AD1457] active:scale-[0.99] text-white text-sm font-bold tracking-wider uppercase transition-all shadow-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#EC407A]"
          >
            KILL ALL
          </button>
        </div>
      )}
    </div>
  );
}
