import { useEffect, useRef, type ReactNode } from 'react';
import { Info, ShieldAlert, X } from 'lucide-react';
import type { BackupPreviewData, InstalledApp, KillLevel } from '../types';
import { APP_PACKAGE_NAME } from '../data/appsCatalog';
import { buildSingleKillScript } from '../utils/killCommands';

const openModalStack: symbol[] = [];
let savedBodyOverflow: string | null = null;

function ModalFrame({
  labelledBy,
  onClose,
  className,
  children,
}: {
  labelledBy: string;
  onClose: () => void;
  className: string;
  children: ReactNode;
}) {
  const panelRef = useRef<HTMLDivElement | null>(null);
  const onCloseRef = useRef(onClose);
  onCloseRef.current = onClose;

  useEffect(() => {
    const modalToken = Symbol('modal');
    if (openModalStack.length === 0) {
      savedBodyOverflow = document.body.style.overflow;
      document.body.style.overflow = 'hidden';
    }
    openModalStack.push(modalToken);

    const previouslyFocused = document.activeElement as HTMLElement | null;
    const panel = panelRef.current;

    const getFocusable = () => {
      if (!panel) return [] as HTMLElement[];
      return Array.from(
        panel.querySelectorAll<HTMLElement>(
          'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
        )
      );
    };

    const initial = getFocusable()[0] ?? panel;
    initial?.focus();

    const handleKeyDown = (e: KeyboardEvent) => {
      if (openModalStack[openModalStack.length - 1] !== modalToken) return;
      if (e.key === 'Escape') {
        e.preventDefault();
        onCloseRef.current();
        return;
      }
      if (e.key === 'Tab') {
        const focusable = getFocusable();
        if (focusable.length === 0) {
          e.preventDefault();
          return;
        }
        const first = focusable[0];
        const last = focusable[focusable.length - 1];
        if (e.shiftKey && document.activeElement === first) {
          e.preventDefault();
          last.focus();
        } else if (!e.shiftKey && document.activeElement === last) {
          e.preventDefault();
          first.focus();
        }
      }
    };

    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('keydown', handleKeyDown);
      const idx = openModalStack.lastIndexOf(modalToken);
      if (idx !== -1) openModalStack.splice(idx, 1);
      if (openModalStack.length === 0 && savedBodyOverflow !== null) {
        document.body.style.overflow = savedBodyOverflow;
        savedBodyOverflow = null;
      }
      if (previouslyFocused && previouslyFocused.isConnected) {
        previouslyFocused.focus();
      }
    };
  }, []);

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 backdrop-blur-xs p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby={labelledBy}
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) {
          onClose();
        }
      }}
    >
      <div
        ref={panelRef}
        tabIndex={-1}
        className={`w-full max-w-md max-h-[calc(100dvh-2rem)] overflow-y-auto rounded-2xl bg-white dark:bg-zinc-900 border border-slate-200 dark:border-zinc-800 shadow-xl p-6 focus:outline-none ${className}`}
      >
        {children}
      </div>
    </div>
  );
}

export function InfoDialog({
  open,
  onClose,
}: {
  open: boolean;
  onClose: () => void;
}) {
  if (!open) return null;

  return (
    <ModalFrame labelledBy="info-dialog-title" onClose={onClose} className="text-center">
      <div className="w-14 h-14 mx-auto mb-3 rounded-full bg-pink-50 dark:bg-pink-950/50 flex items-center justify-center text-[#EC407A] animate-kma-info-pulse">
        <Info className="w-8 h-8" aria-hidden="true" />
      </div>
      <h2
        id="info-dialog-title"
        className="text-lg font-bold text-slate-900 dark:text-zinc-100"
      >
        Root/Shizuku Required
      </h2>
      <div className="mt-4 space-y-3 text-sm text-slate-600 dark:text-zinc-300 leading-relaxed text-left">
        <p>
          All of the KILL features require Root or Shizuku access to operate.
        </p>
        <p>
          Without it, you can still use the app, but you&apos;ll need to manually kill running
          apps by tapping on each one and selecting the Force Stop option.
        </p>
        <p>
          You can change your preferred mode between Root and Shizuku anytime in the app settings.
        </p>
      </div>
      <button
        type="button"
        onClick={onClose}
        className="mt-6 px-6 py-2.5 rounded-lg bg-[#C2185B] hover:bg-[#AD1457] text-white text-sm font-semibold uppercase tracking-wide transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#EC407A]"
      >
        close
      </button>
    </ModalFrame>
  );
}

export function BackupPreviewDialog({
  open,
  preview,
  error,
  onCancel,
  onConfirm,
}: {
  open: boolean;
  preview: BackupPreviewData | null;
  error: string | null;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  if (!open) return null;

  return (
    <ModalFrame labelledBy="backup-preview-title" onClose={onCancel} className="">
      <div className="flex items-center justify-between mb-4">
        <h2
          id="backup-preview-title"
          className="text-lg font-bold text-slate-900 dark:text-zinc-100"
        >
          {error ? 'Invalid Backup' : 'Restore Backup'}
        </h2>
        <button
          type="button"
          onClick={onCancel}
          aria-label="Close restore dialog"
          className="w-9 h-9 rounded-full flex items-center justify-center text-slate-500 hover:bg-slate-100 dark:hover:bg-zinc-800"
        >
          <X className="w-4 h-4" aria-hidden="true" />
        </button>
      </div>

      {error && (
        <div className="rounded-xl bg-red-50 dark:bg-red-950/40 border border-red-200 dark:border-red-900/60 p-4 text-sm font-medium text-red-700 dark:text-red-300">
          {error}
        </div>
      )}

      {preview && !error && (
        <div className="space-y-4">
          <div className="rounded-xl border border-slate-200 dark:border-zinc-700 bg-slate-50 dark:bg-zinc-950/60 p-4 space-y-3">
            <div>
              <div className="text-xs text-slate-500 dark:text-zinc-400">Backup file</div>
              <div className="text-sm font-bold text-[#C2185B] dark:text-[#F48FB1] mt-0.5 break-all">
                {preview.fileName}
              </div>
            </div>

            <div className="h-px bg-slate-200 dark:bg-zinc-800" />

            <div className="grid grid-cols-2 gap-3">
              <div>
                <div className="text-xs text-slate-500 dark:text-zinc-400">Created</div>
                <div className="text-xs font-bold text-slate-900 dark:text-zinc-100 mt-0.5 tabular-nums">
                  {preview.formattedCreatedAt}
                </div>
              </div>
              <div>
                <div className="text-xs text-slate-500 dark:text-zinc-400">App version</div>
                <div className="text-xs font-bold text-slate-900 dark:text-zinc-100 mt-0.5 tabular-nums">
                  {preview.appVersion}
                </div>
              </div>
            </div>

            <div className="h-px bg-slate-200 dark:bg-zinc-800" />

            <div className="space-y-1.5 text-xs">
              <div className="flex items-center justify-between">
                <span className="text-slate-500 dark:text-zinc-400">Settings</span>
                <span className="font-bold text-slate-900 dark:text-zinc-100 tabular-nums">
                  {preview.settingsCount}
                </span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500 dark:text-zinc-400">Selected apps</span>
                <span className="font-bold text-slate-900 dark:text-zinc-100 tabular-nums">
                  {preview.packages.length}
                </span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500 dark:text-zinc-400">Selection mode</span>
                <span className="font-bold text-slate-900 dark:text-zinc-100">
                  {preview.selectionMode === 0 ? 'Exclude' : 'Include'}
                </span>
              </div>
            </div>
          </div>

          <p className="text-xs text-slate-600 dark:text-zinc-400">
            Restoring will replace your current Selection and Settings.
          </p>
        </div>
      )}

      <div className="mt-6 flex items-center justify-end gap-3">
        <button
          type="button"
          onClick={onCancel}
          className="px-4 py-2 rounded-lg text-sm font-semibold text-slate-700 dark:text-zinc-200 hover:bg-slate-100 dark:hover:bg-zinc-800 transition-colors"
        >
          {error ? 'Close' : 'Cancel'}
        </button>
        {preview && !error && (
          <button
            type="button"
            onClick={onConfirm}
            className="px-4 py-2 rounded-lg text-sm font-semibold bg-[#C2185B] hover:bg-[#AD1457] text-white transition-colors"
          >
            Restore
          </button>
        )}
      </div>
    </ModalFrame>
  );
}

export function AppInfoDialog({
  app,
  killLevel,
  engineAccessGranted,
  onClose,
  onForceStop,
  onManualStop,
  onCopyPkg,
}: {
  app: InstalledApp | null;
  killLevel: KillLevel;
  engineAccessGranted: boolean;
  onClose: () => void;
  onForceStop: (app: InstalledApp) => void;
  onManualStop: (app: InstalledApp) => void;
  onCopyPkg: (pkgName: string) => void;
}) {
  if (!app) return null;

  const isSelf = app.pkgName === APP_PACKAGE_NAME;
  const commandPreview = isSelf
    ? '# KillMyApps terminates itself via Killer.selfDestruct()\n# (finishAndRemoveTask + Process.killProcess).'
    : buildSingleKillScript(app.pkgName, killLevel);

  const actionLabel = !engineAccessGranted
    ? 'Force Stop (Manual)'
    : killLevel === 0
    ? 'Soft Stop'
    : 'Force Stop';

  return (
    <ModalFrame labelledBy="app-info-title" onClose={onClose} className="">
      <div className="flex items-start justify-between gap-4">
        <div className="flex items-center gap-3.5 min-w-0">
          <div
            className="w-12 h-12 rounded-2xl shrink-0 flex items-center justify-center text-white font-display font-bold text-sm"
            style={{ backgroundColor: app.iconColor }}
          >
            {app.iconGlyph}
          </div>
          <div className="min-w-0">
            <h2
              id="app-info-title"
              className="text-base font-bold text-slate-900 dark:text-zinc-100 truncate"
            >
              {app.name}
            </h2>
            <p className="text-xs font-mono text-slate-500 dark:text-zinc-400 truncate mt-0.5">
              {app.pkgName}
            </p>
          </div>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close app info"
          className="w-9 h-9 rounded-full shrink-0 flex items-center justify-center text-slate-500 hover:bg-slate-100 dark:hover:bg-zinc-800"
        >
          <X className="w-4 h-4" aria-hidden="true" />
        </button>
      </div>

      <div className="mt-5 grid grid-cols-3 gap-3 rounded-xl border border-slate-200 dark:border-zinc-800 bg-slate-50 dark:bg-zinc-950/60 p-3.5 text-center">
        <div>
          <div className="text-xs text-slate-500 dark:text-zinc-400">Status</div>
          <div className="text-xs font-bold text-slate-900 dark:text-zinc-100 mt-1">
            {app.isRunning ? 'Running' : 'Stopped'}
          </div>
        </div>
        <div>
          <div className="text-xs text-slate-500 dark:text-zinc-400">Version</div>
          <div className="text-xs font-bold text-slate-900 dark:text-zinc-100 mt-1 tabular-nums">
            {app.versionName}
          </div>
        </div>
        <div>
          <div className="text-xs text-slate-500 dark:text-zinc-400">Memory</div>
          <div className="text-xs font-bold text-slate-900 dark:text-zinc-100 mt-1 tabular-nums">
            {app.isRunning ? `${app.memoryMb} MB` : '0 MB'}
          </div>
        </div>
      </div>

      {commandPreview && (
        <div className="mt-4">
          <div className="text-xs font-medium text-slate-500 dark:text-zinc-400 mb-1.5">
            {isSelf ? 'Self-Termination Behavior' : 'Generated Shell Command'}
          </div>
          <pre className="rounded-xl bg-slate-900 text-slate-100 p-3 text-[11px] font-mono overflow-x-auto leading-relaxed">
            {commandPreview.trim()}
          </pre>
        </div>
      )}

      <div className="mt-5 flex flex-wrap items-center justify-end gap-2.5">
        <button
          type="button"
          onClick={() => onCopyPkg(app.pkgName)}
          className="px-4 py-2 rounded-lg border border-slate-200 dark:border-zinc-700 text-xs font-semibold text-slate-700 dark:text-zinc-200 hover:bg-slate-100 dark:hover:bg-zinc-800 transition-colors"
        >
          Copy package
        </button>
        {app.isRunning && (
          <button
            type="button"
            onClick={() => {
              if (!engineAccessGranted) {
                onManualStop(app);
              } else {
                onForceStop(app);
              }
              onClose();
            }}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-[#C2185B] hover:bg-[#AD1457] text-white text-xs font-semibold transition-colors"
          >
            <ShieldAlert className="w-3.5 h-3.5" aria-hidden="true" />
            {actionLabel}
          </button>
        )}
      </div>
    </ModalFrame>
  );
}
