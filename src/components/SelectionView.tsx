import { RefreshCw } from 'lucide-react';
import type { AppSettings, InstalledApp } from '../types';
import { AppRow } from './AppRow';

interface SelectionViewProps {
  selectedApps: InstalledApp[];
  unselectedApps: InstalledApp[];
  settings: AppSettings;
  searchQuery: string;
  onAdd: (app: InstalledApp) => void;
  onRemove: (app: InstalledApp) => void;
  onRefresh: () => void;
  onInspectApp: (app: InstalledApp) => void;
  onCopyPkg: (pkgName: string) => void;
}

export function SelectionView({
  selectedApps,
  unselectedApps,
  settings,
  searchQuery,
  onAdd,
  onRemove,
  onRefresh,
  onInspectApp,
  onCopyPkg,
}: SelectionViewProps) {
  const totalCount = selectedApps.length + unselectedApps.length;

  return (
    <div className="flex flex-col flex-1 min-h-0">
      <div className="flex flex-wrap items-center justify-between gap-3 px-4 sm:px-6 py-3 border-b border-slate-200 dark:border-zinc-800 bg-white dark:bg-zinc-900">
        <div className="flex items-center gap-2 text-xs text-slate-500 dark:text-zinc-400 tabular-nums">
          <span className="font-semibold text-slate-800 dark:text-zinc-200">
            {selectedApps.length} selected
          </span>
          <span aria-hidden="true">·</span>
          <span>{unselectedApps.length} unselected</span>
          <span aria-hidden="true">·</span>
          <span>
            {settings.selectionMode === 0
              ? 'Exclude (protected from kill)'
              : 'Include (only these will be killed)'}
          </span>
        </div>

        <button
          type="button"
          onClick={onRefresh}
          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium text-slate-700 dark:text-zinc-200 bg-slate-100 dark:bg-zinc-800 hover:bg-slate-200 dark:hover:bg-zinc-700 transition-colors whitespace-nowrap shrink-0"
        >
          <RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />
          Refresh
        </button>
      </div>

      <div className="flex-1 overflow-y-auto overscroll-y-contain">
        {totalCount === 0 ? (
          <div className="flex flex-col items-center justify-center min-h-[300px] px-6 py-12 text-center">
            <p className="text-base font-bold text-slate-800 dark:text-zinc-200">
              {searchQuery ? `No apps match "${searchQuery}"` : 'No apps available'}
            </p>
            <p className="text-xs text-slate-500 dark:text-zinc-400 mt-1">
              {searchQuery
                ? 'Clear the search query to view all available packages.'
                : 'Adjust Source Mode or Hide Critical Apps in Settings to view more packages.'}
            </p>
          </div>
        ) : (
          <div>
            {selectedApps.length > 0 && (
              <div>
                <div className="px-4 sm:px-6 py-2 bg-slate-50 dark:bg-zinc-950 border-b border-slate-200 dark:border-zinc-800 text-xs font-semibold text-[#C2185B] dark:text-[#F48FB1] tabular-nums">
                  Selected ({selectedApps.length})
                </div>
                {selectedApps.map((app, index) => (
                  <AppRow
                    key={app.pkgName}
                    app={app}
                    index={index}
                    showPkgName={settings.showPkgName}
                    clickToAppInfo={settings.clickToAppInfo}
                    longClickToMenu={settings.longClickToMenu}
                    showScrollAnimation={settings.showScrollAnimation}
                    variant="remove"
                    onAction={onRemove}
                    onInspect={onInspectApp}
                    onCopyPkg={onCopyPkg}
                  />
                ))}
              </div>
            )}

            {unselectedApps.length > 0 && (
              <div>
                <div className="px-4 sm:px-6 py-2 bg-slate-50 dark:bg-zinc-950 border-b border-slate-200 dark:border-zinc-800 text-xs font-semibold text-slate-500 dark:text-zinc-400 tabular-nums">
                  Installed Apps ({unselectedApps.length})
                </div>
                {unselectedApps.map((app, index) => (
                  <AppRow
                    key={app.pkgName}
                    app={app}
                    index={index}
                    showPkgName={settings.showPkgName}
                    clickToAppInfo={settings.clickToAppInfo}
                    longClickToMenu={settings.longClickToMenu}
                    showScrollAnimation={settings.showScrollAnimation}
                    variant="add"
                    onAction={onAdd}
                    onInspect={onInspectApp}
                    onCopyPkg={onCopyPkg}
                  />
                ))}
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
