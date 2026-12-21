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
  MAX_BACKUP_BYTES,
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
  const [inspectedPkgName, setInspectedPkgName] = useState<string | null>(null);
  const [backupPreviewState, setBackupPreviewState] = useState<{
    open: boolean;
    preview: BackupPreviewData | null;
    error: string | null;
  }>({ open: false, preview: null, error: null });

  const toastTimerRef = useRef<number | null>(null);
  const killTimerRef = useRef<number | null>(null);
  const killInFlightRef = useRef(false);
  const toastSeqRef = useRef(0);
  const settingsRef = useRef(settings);
  settingsRef.current = settings;

  const didMountSettingsRef = useRef(false);
  const didMountPackagesRef = useRef(false);
  const didMountAppsRef = useRef(false);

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
    return () => {
      if (toastTimerRef.current !== null) {
        window.clearTimeout(toastTimerRef.current);
      }
      if (killTimerRef.current !== null) {
        window.clearTimeout(killTimerRef.current);
      }
    };
  }, []);

  useEffect(() => {
    if (!didMountSettingsRef.current) {
      didMountSettingsRef.current = true;
      return;
    }
    saveSettings(settings);
  }, [settings]);

  useEffect(() => {
    if (!didMountPackagesRef.current) {
      didMountPackagesRef.current = true;
      return;
    }
    saveSelectedPackages(selectedPackages);
  }, [selectedPackages]);

  useEffect(() => {
    if (!didMountAppsRef.current) {
      didMountAppsRef.current = true;
      return;
    }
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

  const inspectedApp = useMemo(
    () =>
      inspectedPkgName
        ? effectiveAppsForHome.find((a) => a.pkgName === inspectedPkgName) ?? null
        : null,
    [effectiveAppsForHome, inspectedPkgName]
  );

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

  const unfilteredSelectionPartition = useMemo(
    () => partitionSelectionApps(effectiveAppsForHome, settings, selectedPackages, ''),
    [effectiveAppsForHome, settings, selectedPackages]
  );

  const selectionPartition = useMemo(
    () => partitionSelectionApps(effectiveAppsForHome, settings, selectedPackages, searchQuery),
    [effectiveAppsForHome, settings, selectedPackages, searchQuery]
  );

  const handleTabChange = (tab: TabRoute) => {
    setActiveTab(tab);
    setSearchQuery('');
  };

  const handleUpdateSettings = (patch: Partial<AppSettings>) => {
    setSettings((prev) => ({ ...prev, ...patch }));
  };

  const handleKillSingleApp = (app: InstalledApp): boolean => {
    if (killInFlightRef.current) {
      showToast('info', 'Another kill is already in progress');
      return false;
    }
    killInFlightRef.current = true;
    showToast('loading', 'Killing...');
    killTimerRef.current = window.setTimeout(() => {
      killInFlightRef.current = false;
      killTimerRef.current = null;
      const latest = settingsRef.current;
      if (!latest.engineAccessGranted) {
        showToast('error', 'Failed');
        setInfoDialogOpen(true);
        return;
      }

      if (latest.killLevel === 0) {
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
    return true;
  };

  const handleManualStopApp = (app: InstalledApp) => {
    setAppsState((prev) =>
      prev.map((item) =>
        item.pkgName === app.pkgName ? { ...item, isRunning: false } : item
      )
    );
    showToast('info', `"${app.name}" force stopped manually`);
  };

  const handleKillAllApps = () => {
    if (runningApps.length === 0 || killInFlightRef.current) return;
    killInFlightRef.current = true;
    const targets = runningApps.map((a) => a.pkgName);
    const count = targets.length;
    showToast('loading', 'Killing...');

    killTimerRef.current = window.setTimeout(() => {
      killInFlightRef.current = false;
      killTimerRef.current = null;
      const latest = settingsRef.current;
      if (!latest.engineAccessGranted) {
        showToast('error', 'Failed');
        setInfoDialogOpen(true);
        return;
      }

      const targetSet = new Set(targets);
      if (latest.killLevel === 0) {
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
  };

  const handleRefreshHome = () => {
    // Soft-killed apps reappear on refresh; only reset demo catalog when truly no apps remain running
    if (softKilledTemp.size > 0) {
      setSoftKilledTemp(new Set());
      showToast('info', 'Refreshed running apps');
      return;
    }
    if (appsState.every((app) => !app.isRunning)) {
      setAppsState(DEFAULT_APPS_CATALOG.map((app) => ({ ...app })));
      showToast('info', 'Scanned running apps');
      return;
    }
    showToast('info', 'Running apps list up to date');
  };

  const handleRefreshSelection = () => {
    showToast('info', 'App selection list refreshed');
  };

  const handleAddToSelection = (app: InstalledApp) => {
    setSelectedPackages((prev) =>
      prev.includes(app.pkgName) ? prev : [...prev, app.pkgName]
    );
    showToast('info', `"${app.name}" added to selection list`);
  };

  const handleRemoveFromSelection = (app: InstalledApp) => {
    setSelectedPackages((prev) => prev.filter((pkg) => pkg !== app.pkgName));
    showToast('info', `"${app.name}" removed from selection list`);
  };

  const handleCopyPkgName = async (pkgName: string) => {
    if (!navigator.clipboard?.writeText) {
      showToast('error', 'Clipboard unavailable in this browser context');
      return;
    }
    try {
      await navigator.clipboard.writeText(pkgName);
      showToast('info', 'package name copied to clipboard');
    } catch {
      showToast('error', 'Could not copy package name');
    }
  };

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
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
      showToast('success', 'Backup saved successfully');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Unknown error';
      showToast('error', `Backup failed: ${msg}`);
    }
  };

  const handleImportBackupFile = async (file: File) => {
    if (file.size > MAX_BACKUP_BYTES) {
      setBackupPreviewState({
        open: true,
        preview: null,
        error: 'The selected backup is too large.',
      });
      return;
    }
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
    }));
    setBackupPreviewState({ open: false, preview: null, error: null });
    showToast('success', 'Backup restored successfully');
  };

  const unfilteredSelectionCount =
    unfilteredSelectionPartition.selectedApps.length +
    unfilteredSelectionPartition.unselectedApps.length;

  const showSearchInHeader =
    (activeTab === 'home' && unfilteredRunningApps.length > 0) ||
    (activeTab === 'selection' && unfilteredSelectionCount > 0);

  return (
    <div className="h-dvh md:h-auto md:min-h-screen flex flex-col bg-slate-50 dark:bg-zinc-950 text-slate-900 dark:text-zinc-100 pb-14 md:pb-0">
      <CapsuleToast toast={toast} />

      {/* Top App Bar matching KillMyApps #C2185B header */}
      <header className="sticky top-0 z-40 bg-[#C2185B] text-white shadow-sm shrink-0">
        <div className="max-w-6xl mx-auto px-3 sm:px-6 h-14 md:h-16 flex items-center justify-between gap-2 sm:gap-8">
          {/* Brand Zone */}
          <div className="flex items-center gap-2 sm:gap-3 shrink-0 min-w-0">
            <SnowLogoIcon className="w-7 h-7 sm:w-8 sm:h-8 text-white animate-kma-logo shrink-0" />
            <h1 className="font-display text-base sm:text-xl font-bold italic tracking-tight whitespace-nowrap">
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
              aria-current={activeTab === 'selection' ? 'page' : undefined}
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
              aria-current={activeTab === 'home' ? 'page' : undefined}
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
              aria-current={activeTab === 'settings' ? 'page' : undefined}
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
          <div className="flex items-center shrink min-w-0">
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
              <div className="flex items-center gap-1.5 sm:gap-2 h-9 md:h-10 w-full max-w-36 sm:max-w-56 sm:w-56 px-2.5 sm:px-3.5 rounded-full bg-[#2c2c2c]/80 focus-within:bg-[#2c2c2c] transition-colors">
                <Search className="w-4 h-4 text-white/85 shrink-0" aria-hidden="true" />
                <input
                  type="search"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Search"
                  aria-label="Search apps"
                  className="w-full min-w-0 bg-transparent text-sm text-white placeholder-white/75 focus:outline-none"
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
            onInspectApp={(app) => setInspectedPkgName(app.pkgName)}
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
            onInspectApp={(app) => setInspectedPkgName(app.pkgName)}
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
          aria-current={activeTab === 'selection' ? 'page' : undefined}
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
          aria-current={activeTab === 'home' ? 'page' : undefined}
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
          aria-current={activeTab === 'settings' ? 'page' : undefined}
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
        onClose={() => setInspectedPkgName(null)}
        onForceStop={handleKillSingleApp}
        onManualStop={handleManualStopApp}
        onCopyPkg={handleCopyPkgName}
      />
    </div>
  );
}

export default App;
