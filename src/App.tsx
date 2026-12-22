import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Heart, Home, LayoutGrid, Search, Settings, X } from 'lucide-react';
import type {
  AppSettings,
  BackupPreviewData,
  InstalledApp,
  TabRoute,
  ToastState,
} from './types';
import { DEFAULT_APPS_CATALOG } from './data/appsCatalog';
import { getFilteredRunningApps, partitionSelectionApps } from './utils/appFilter';
import {
  createBackupPayload,
  createDefaultFileName,
  parseAndValidateBackup,
} from './utils/backupManager';
import {
  loadAppsState,
  loadSelectedPackages,
  loadSettings,
  saveAppsRunningState,
  saveSelectedPackages,
  saveSettings,
} from './utils/storage';
import { SnowLogoIcon } from './components/Icons';
import { CapsuleToast } from './components/CapsuleToast';
import { HomeView } from './components/HomeView';
import { SelectionView } from './components/SelectionView';
import { SettingsView } from './components/SettingsView';
import { AppInfoDialog, BackupPreviewDialog, InfoDialog } from './components/Dialogs';

export function App() {
  const [activeTab, setActiveTab] = useState<TabRoute>('home');
  const [settings, setSettings] = useState<AppSettings>(() => loadSettings());
  const [selectedPackages, setSelectedPackages] = useState<string[]>(() =>
    loadSelectedPackages()
  );
  const [appsState, setAppsState] = useState<InstalledApp[]>(() => loadAppsState());
  const [softKilledTemp, setSoftKilledTemp] = useState<Set<string>>(() => new Set());
  const [searchQuery, setSearchQuery] = useState('');
  const [toast, setToast] = useState<ToastState | null>(null);
  const [infoDialogOpen, setInfoDialogOpen] = useState(false);
  const [inspectedApp, setInspectedApp] = useState<InstalledApp | null>(null);
  const [backupPreviewState, setBackupPreviewState] = useState<{
    open: boolean;
    preview: BackupPreviewData | null;
    error: string | null;
  }>({ open: false, preview: null, error: null });

  const toastTimerRef = useRef<number | null>(null);
  const killTimersRef = useRef<Set<number>>(new Set());
  const toastSeqRef = useRef(0);
  const killAllInProgressRef = useRef(false);

  useEffect(() => {
    const timers = killTimersRef.current;
    return () => {
      if (toastTimerRef.current !== null) {
        window.clearTimeout(toastTimerRef.current);
        toastTimerRef.current = null;
      }
      for (const timerId of timers) {
        window.clearTimeout(timerId);
      }
      timers.clear();
      killAllInProgressRef.current = false;
    };
  }, []);

  // Sync themeMode (0 = auto, 1 = light, 2 = dark) with <html class="dark">
  useEffect(() => {
    const root = document.documentElement;
    const media = window.matchMedia('(prefers-color-scheme: dark)');

    const applyTheme = () => {
      const shouldBeDark =
        settings.themeMode === 2 || (settings.themeMode === 0 && media.matches);
      root.classList.toggle('dark', shouldBeDark);
    };

    applyTheme();
    media.addEventListener('change', applyTheme);
    return () => media.removeEventListener('change', applyTheme);
  }, [settings.themeMode]);

  useEffect(() => {
    saveSettings(settings);
  }, [settings]);

  useEffect(() => {
    saveSelectedPackages(selectedPackages);
  }, [selectedPackages]);

  useEffect(() => {
    saveAppsRunningState(appsState);
  }, [appsState]);

  const showToast = useCallback(
    (status: ToastState['status'], message: string, durationMs = 2200) => {
      if (toastTimerRef.current !== null) {
        window.clearTimeout(toastTimerRef.current);
      }
      const id = ++toastSeqRef.current;
      setToast({ id, status, message });
      if (status !== 'loading') {
        toastTimerRef.current = window.setTimeout(() => {
          setToast((prev) => (prev?.id === id ? null : prev));
        }, durationMs);
      }
    },
    []
  );

  const effectiveAppsForHome = useMemo(() => {
    if (softKilledTemp.size === 0) return appsState;
    return appsState.map((app) =>
      softKilledTemp.has(app.pkgName) ? { ...app, isRunning: false } : app
    );
  }, [appsState, softKilledTemp]);

  const unfilteredRunningApps = useMemo(
    () => getFilteredRunningApps(effectiveAppsForHome, settings, selectedPackages, ''),
    [effectiveAppsForHome, settings, selectedPackages]
  );

  const runningApps = useMemo(
    () =>
      getFilteredRunningApps(
        effectiveAppsForHome,
        settings,
        selectedPackages,
        searchQuery
      ),
    [effectiveAppsForHome, settings, selectedPackages, searchQuery]
  );

  const selectionPartition = useMemo(
    () => partitionSelectionApps(appsState, settings, selectedPackages, searchQuery),
    [appsState, settings, selectedPackages, searchQuery]
  );

  const handleTabChange = (tab: TabRoute) => {
    setActiveTab(tab);
    setSearchQuery('');
  };

  const handleUpdateSettings = (patch: Partial<AppSettings>) => {
    setSettings((prev) => ({ ...prev, ...patch }));
  };

  const handleKillSingleApp = useCallback(
    (app: InstalledApp) => {
      showToast('loading', 'Killing...');
      const timerId = window.setTimeout(() => {
        killTimersRef.current.delete(timerId);
        if (!settings.engineAccessGranted) {
          showToast('error', 'Failed');
          setInfoDialogOpen(true);
          return;
        }

        if (settings.killLevel === 0) {
          setSoftKilledTemp((prev) => {
            const next = new Set(prev);
            next.add(app.pkgName);
            return next;
          });
        } else {
          setAppsState((prev) =>
            prev.map((item) =>
              item.pkgName === app.pkgName ? { ...item, isRunning: false } : item
            )
          );
        }

        showToast('success', `"${app.name}" is dead`);
      }, 180);
      killTimersRef.current.add(timerId);
    },
    [settings.engineAccessGranted, settings.killLevel, showToast]
  );

  const handleManualStop = useCallback(
    (app: InstalledApp) => {
      setAppsState((prev) =>
        prev.map((item) =>
          item.pkgName === app.pkgName ? { ...item, isRunning: false } : item
        )
      );
      showToast('success', `"${app.name}" stopped manually`);
    },
    [showToast]
  );

  const handleKillAllApps = useCallback(() => {
    if (killAllInProgressRef.current || runningApps.length === 0) return;
    killAllInProgressRef.current = true;
    const targets = runningApps.map((a) => a.pkgName);
    const count = targets.length;
    showToast('loading', 'Killing...');

    const timerId = window.setTimeout(() => {
      killTimersRef.current.delete(timerId);
      killAllInProgressRef.current = false;
      if (!settings.engineAccessGranted) {
        showToast('error', 'Failed');
        setInfoDialogOpen(true);
        return;
      }

      const targetSet = new Set(targets);
      if (settings.killLevel === 0) {
        setSoftKilledTemp((prev) => {
          const next = new Set(prev);
          for (const pkg of targets) next.add(pkg);
          return next;
        });
      } else {
        setAppsState((prev) =>
          prev.map((item) =>
            targetSet.has(item.pkgName) ? { ...item, isRunning: false } : item
          )
        );
      }

      showToast('success', count === 1 ? '1 app is dead' : `${count} apps are dead`);
    }, 240);
    killTimersRef.current.add(timerId);
  }, [runningApps, settings.engineAccessGranted, settings.killLevel, showToast]);

  const handleRefreshHome = () => {
    // Soft-killed apps reappear on refresh; if all apps are dead globally, allow resetting demo running state
    if (softKilledTemp.size > 0) {
      setSoftKilledTemp(new Set());
      showToast('info', 'Refreshed running apps');
      return;
    }
    const anyRunning = appsState.some((app) => app.isRunning);
    if (!anyRunning) {
      setAppsState(DEFAULT_APPS_CATALOG.map((app) => ({ ...app })));
      showToast('info', 'Scanned running apps');
      return;
    }
    if (unfilteredRunningApps.length === 0) {
      showToast('info', 'No running apps match your current filters');
      return;
    }
    showToast('info', 'Running apps list up to date');
  };

  const handleRefreshSelection = () => {
    showToast('info', 'App selection list refreshed');
  };

  const handleAddToSelection = useCallback(
    (app: InstalledApp) => {
      setSelectedPackages((prev) =>
        prev.includes(app.pkgName) ? prev : [...prev, app.pkgName]
      );
      showToast('info', `"${app.name}" added to selection list`);
    },
    [showToast]
  );

  const handleRemoveFromSelection = useCallback(
    (app: InstalledApp) => {
      setSelectedPackages((prev) => prev.filter((pkg) => pkg !== app.pkgName));
      showToast('info', `"${app.name}" removed from selection list`);
    },
    [showToast]
  );

  const handleCopyPkgName = useCallback(
    async (pkgName: string) => {
      try {
        if (!navigator.clipboard?.writeText) {
          throw new Error('Clipboard API unavailable');
        }
        await navigator.clipboard.writeText(pkgName);
        showToast('info', 'package name copied to clipboard');
      } catch {
        showToast('error', 'Failed to copy package name');
      }
    },
    [showToast]
  );

  const handleExportBackup = () => {
    try {
      const payload = createBackupPayload(settings, selectedPackages);
      const json = JSON.stringify(payload, null, 2);
      const blob = new Blob([json], { type: 'application/json' });
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = createDefaultFileName();
      document.body.appendChild(anchor);
      anchor.click();
      document.body.removeChild(anchor);
      URL.revokeObjectURL(url);
      showToast('success', 'Backup saved successfully');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Unknown error';
      showToast('error', `Backup failed: ${msg}`);
    }
  };

  const handleImportBackupFile = async (file: File) => {
    try {
      const text = await file.text();
      const preview = parseAndValidateBackup(text, file.name);
      setBackupPreviewState({ open: true, preview, error: null });
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Invalid backup file.';
      setBackupPreviewState({ open: true, preview: null, error: msg });
    }
  };

  const handleConfirmRestore = () => {
    const preview = backupPreviewState.preview;
    if (!preview) return;
    setSelectedPackages(preview.packages);
    setSettings((prev) => ({
      ...prev,
      ...preview.settings,
      selectionMode: preview.selectionMode,
    }));
    setBackupPreviewState({ open: false, preview: null, error: null });
    showToast('success', 'Backup restored successfully');
  };

  const showSearchInHeader =
    (activeTab === 'home' && unfilteredRunningApps.length > 0) ||
    (activeTab === 'selection' &&
      selectionPartition.selectedApps.length + selectionPartition.unselectedApps.length > 0);

  return (
    <div className="h-dvh md:h-auto md:min-h-screen flex flex-col bg-slate-50 dark:bg-zinc-950 text-slate-900 dark:text-zinc-100 pb-14 md:pb-0">
      <CapsuleToast toast={toast} />

      {/* Top App Bar matching KillMyApps #C2185B header */}
      <header className="sticky top-0 z-40 bg-[#C2185B] text-white shadow-sm shrink-0">
        <div className="max-w-6xl mx-auto px-4 sm:px-6 h-14 md:h-16 flex items-center justify-between gap-4 sm:gap-8">
          {/* Brand Zone */}
          <div className="flex items-center gap-3 shrink-0">
            <SnowLogoIcon className="w-8 h-8 text-white animate-kma-logo shrink-0" />
            <h1 className="font-display text-xl font-bold italic tracking-tight whitespace-nowrap">
              Kill My Apps
            </h1>
          </div>

          {/* Desktop Navigation Links */}
          <nav
            aria-label="Primary sections"
            className="hidden md:flex items-center gap-6 text-sm font-semibold"
          >
            <button
              type="button"
              onClick={() => handleTabChange('selection')}
              className={`py-1.5 border-b-2 transition-colors whitespace-nowrap shrink-0 ${
                activeTab === 'selection'
                  ? 'border-white text-white'
                  : 'border-transparent text-white/75 hover:text-white'
              }`}
            >
              Selection
            </button>
            <button
              type="button"
              onClick={() => handleTabChange('home')}
              className={`py-1.5 border-b-2 transition-colors whitespace-nowrap shrink-0 ${
                activeTab === 'home'
                  ? 'border-white text-white'
                  : 'border-transparent text-white/75 hover:text-white'
              }`}
            >
              Running Apps
            </button>
            <button
              type="button"
              onClick={() => handleTabChange('settings')}
              className={`py-1.5 border-b-2 transition-colors whitespace-nowrap shrink-0 ${
                activeTab === 'settings'
                  ? 'border-white text-white'
                  : 'border-transparent text-white/75 hover:text-white'
              }`}
            >
              Settings
            </button>
          </nav>

          {/* Right Header Slot: Search on Home/Selection, Donate on Settings */}
          <div className="flex items-center shrink-0">
            {activeTab === 'settings' ? (
              <a
                href="https://nowpayments.io/donation/dedeadend/"
                target="_blank"
                rel="noopener noreferrer"
                onClick={() => showToast('info', 'Thank You')}
                className="inline-flex items-center gap-2 h-9 md:h-10 px-4 rounded-full bg-[#2c2c2c]/80 hover:bg-[#2c2c2c] text-white text-sm font-medium transition-colors whitespace-nowrap shrink-0"
              >
                <Heart className="w-4 h-4 text-[#F48FB1]" aria-hidden="true" />
                Donate
              </a>
            ) : showSearchInHeader ? (
              <div className="flex items-center gap-2 h-9 md:h-10 w-36 sm:w-56 px-3.5 rounded-full bg-[#2c2c2c]/80 focus-within:bg-[#2c2c2c] transition-colors">
                <Search className="w-4 h-4 text-white/85 shrink-0" aria-hidden="true" />
                <input
                  type="search"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Search"
                  aria-label="Search apps"
                  className="w-full bg-transparent text-sm text-white placeholder-white/80 focus:outline-none"
                />
                {searchQuery && (
                  <button
                    type="button"
                    onClick={() => setSearchQuery('')}
                    aria-label="Clear search"
                    className="text-white/75 hover:text-white shrink-0"
                  >
                    <X className="w-3.5 h-3.5" aria-hidden="true" />
                  </button>
                )}
              </div>
            ) : (
              <div className="w-10 h-9 md:h-10" aria-hidden="true" />
            )}
          </div>
        </div>
      </header>

      {/* Main Content Container */}
      <main className="flex-1 flex flex-col min-h-0 max-w-6xl w-full mx-auto bg-white dark:bg-zinc-900 md:my-6 md:rounded-2xl md:border md:border-slate-200 md:dark:border-zinc-800 md:shadow-xs overflow-hidden">
        {activeTab === 'home' && (
          <HomeView
            apps={runningApps}
            totalUnfilteredCount={unfilteredRunningApps.length}
            settings={settings}
            searchQuery={searchQuery}
            onKillApp={handleKillSingleApp}
            onKillAll={handleKillAllApps}
            onRefresh={handleRefreshHome}
            onInspectApp={setInspectedApp}
            onCopyPkg={handleCopyPkgName}
            onOpenInfo={() => setInfoDialogOpen(true)}
          />
        )}

        {activeTab === 'selection' && (
          <SelectionView
            selectedApps={selectionPartition.selectedApps}
            unselectedApps={selectionPartition.unselectedApps}
            settings={settings}
            searchQuery={searchQuery}
            onAdd={handleAddToSelection}
            onRemove={handleRemoveFromSelection}
            onRefresh={handleRefreshSelection}
            onInspectApp={setInspectedApp}
            onCopyPkg={handleCopyPkgName}
          />
        )}

        {activeTab === 'settings' && (
          <SettingsView
            settings={settings}
            onUpdateSettings={handleUpdateSettings}
            onExportBackup={handleExportBackup}
            onImportBackupFile={handleImportBackupFile}
            onOpenInfoDialog={() => setInfoDialogOpen(true)}
            onInfoToast={(msg) => showToast('info', msg)}
          />
        )}
      </main>

      {/* Mobile Bottom Navigation Bar matching bottom_nav_menu.xml */}
      <nav
        aria-label="Mobile navigation"
        className="md:hidden fixed bottom-0 left-0 right-0 z-40 h-14 bg-white/95 dark:bg-zinc-900/95 backdrop-blur-md border-t border-slate-200 dark:border-zinc-800 grid grid-cols-3"
      >
        <button
          type="button"
          onClick={() => handleTabChange('selection')}
          className={`flex flex-col items-center justify-center gap-1 text-[11px] font-semibold transition-colors ${
            activeTab === 'selection'
              ? 'text-[#C2185B] dark:text-[#F48FB1]'
              : 'text-slate-500 dark:text-zinc-400'
          }`}
        >
          <LayoutGrid className="w-5 h-5" aria-hidden="true" />
          <span>Selection</span>
        </button>

        <button
          type="button"
          onClick={() => handleTabChange('home')}
          className={`flex flex-col items-center justify-center gap-1 text-[11px] font-semibold transition-colors ${
            activeTab === 'home'
              ? 'text-[#C2185B] dark:text-[#F48FB1]'
              : 'text-slate-500 dark:text-zinc-400'
          }`}
        >
          <Home className="w-5 h-5" aria-hidden="true" />
          <span>Running Apps</span>
        </button>

        <button
          type="button"
          onClick={() => handleTabChange('settings')}
          className={`flex flex-col items-center justify-center gap-1 text-[11px] font-semibold transition-colors ${
            activeTab === 'settings'
              ? 'text-[#C2185B] dark:text-[#F48FB1]'
              : 'text-slate-500 dark:text-zinc-400'
          }`}
        >
          <Settings className="w-5 h-5" aria-hidden="true" />
          <span>Settings</span>
        </button>
      </nav>

      {/* Dialogs */}
      <InfoDialog open={infoDialogOpen} onClose={() => setInfoDialogOpen(false)} />
      <BackupPreviewDialog
        open={backupPreviewState.open}
        preview={backupPreviewState.preview}
        error={backupPreviewState.error}
        onCancel={() =>
          setBackupPreviewState({ open: false, preview: null, error: null })
        }
        onConfirm={handleConfirmRestore}
      />
      <AppInfoDialog
        app={inspectedApp}
        killLevel={settings.killLevel}
        engineAccessGranted={settings.engineAccessGranted}
        onClose={() => setInspectedApp(null)}
        onForceStop={handleKillSingleApp}
        onManualStop={handleManualStop}
        onCopyPkg={handleCopyPkgName}
      />
    </div>
  );
}

export default App;
