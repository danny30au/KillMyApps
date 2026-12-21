import { useEffect, useRef, type MouseEvent, type PointerEvent } from 'react';
import { Copy } from 'lucide-react';
import type { InstalledApp } from '../types';
import { PauseKillIcon, SelectionActionCircleIcon } from './Icons';

interface AppRowProps {
  app: InstalledApp;
  showPkgName: boolean;
  clickToAppInfo: boolean;
  longClickToMenu: boolean;
  showScrollAnimation: boolean;
  index: number;
  variant: 'kill' | 'add' | 'remove';
  onAction: (app: InstalledApp) => void;
  onInspect: (app: InstalledApp) => void;
  onCopyPkg: (pkgName: string) => void;
}

export function AppRow({
  app,
  showPkgName,
  clickToAppInfo,
  longClickToMenu,
  showScrollAnimation,
  index,
  variant,
  onAction,
  onInspect,
  onCopyPkg,
}: AppRowProps) {
  const longPressTimerRef = useRef<number | null>(null);
  const longPressedRef = useRef(false);
  const pointerStartRef = useRef<{ x: number; y: number } | null>(null);

  const cancelLongPress = (resetFired = false) => {
    if (longPressTimerRef.current !== null) {
      window.clearTimeout(longPressTimerRef.current);
      longPressTimerRef.current = null;
    }
    pointerStartRef.current = null;
    if (resetFired) {
      longPressedRef.current = false;
    }
  };

  useEffect(() => {
    return () => cancelLongPress(true);
  }, []);

  const startLongPress = (e: PointerEvent<HTMLElement>) => {
    if (!longClickToMenu || e.button !== 0) return;
    cancelLongPress(true);
    pointerStartRef.current = { x: e.clientX, y: e.clientY };
    longPressTimerRef.current = window.setTimeout(() => {
      longPressTimerRef.current = null;
      pointerStartRef.current = null;
      longPressedRef.current = true;
      onCopyPkg(app.pkgName);
    }, 520);
  };

  const handlePointerMove = (e: PointerEvent<HTMLElement>) => {
    const start = pointerStartRef.current;
    if (!start) return;
    if (Math.hypot(e.clientX - start.x, e.clientY - start.y) > 10) {
      cancelLongPress(false);
    }
  };

  const handleContextMenu = (e: MouseEvent<HTMLElement>) => {
    if (!longClickToMenu) return;
    e.preventDefault();
    const alreadyCopied = longPressedRef.current;
    cancelLongPress(false);
    longPressedRef.current = true;
    if (!alreadyCopied) {
      onCopyPkg(app.pkgName);
    }
  };

  const handleRowClick = () => {
    if (longPressedRef.current) {
      longPressedRef.current = false;
      return;
    }
    if (clickToAppInfo) {
      onInspect(app);
    }
  };

  const actionLabel =
    variant === 'kill'
      ? `Kill ${app.name}`
      : variant === 'remove'
      ? `Remove ${app.name} from selection`
      : `Add ${app.name} to selection`;

  const rowIdentityContent = (
    <>
      <div
        className="w-12 h-12 rounded-2xl shrink-0 flex items-center justify-center text-white font-display font-bold text-sm shadow-xs select-none"
        style={{ backgroundColor: app.iconColor }}
        aria-hidden="true"
      >
        {app.iconGlyph}
      </div>

      <div className="flex-1 min-w-0">
        <div className="text-[15px] font-bold text-slate-900 dark:text-zinc-100 truncate">
          {app.name}
        </div>
        {showPkgName && (
          <div className="text-xs italic font-mono text-slate-500 dark:text-zinc-400 truncate mt-0.5">
            {app.pkgName}
          </div>
        )}
      </div>
    </>
  );

  return (
    <div
      style={
        showScrollAnimation
          ? { animationDelay: `${Math.min(index, 10) * 18}ms` }
          : undefined
      }
      className={`flex items-center gap-3.5 px-4 py-2.5 bg-white dark:bg-zinc-900 border-b border-slate-100 dark:border-zinc-800/80 transition-colors hover:bg-slate-50/80 dark:hover:bg-zinc-800/50 ${
        showScrollAnimation ? 'animate-kma-row' : ''
      }`}
    >
      {clickToAppInfo ? (
        <button
          type="button"
          onClick={handleRowClick}
          onPointerDown={startLongPress}
          onPointerMove={handlePointerMove}
          onPointerUp={() => cancelLongPress(false)}
          onPointerLeave={() => cancelLongPress(true)}
          onPointerCancel={() => cancelLongPress(true)}
          onContextMenu={handleContextMenu}
          className="flex items-center gap-3.5 flex-1 min-w-0 text-left rounded-lg py-1 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#EC407A]"
          aria-label={`Open app info for ${app.name}`}
        >
          {rowIdentityContent}
        </button>
      ) : (
        <div
          onClick={longClickToMenu ? handleRowClick : undefined}
          onPointerDown={longClickToMenu ? startLongPress : undefined}
          onPointerMove={longClickToMenu ? handlePointerMove : undefined}
          onPointerUp={longClickToMenu ? () => cancelLongPress(false) : undefined}
          onPointerLeave={longClickToMenu ? () => cancelLongPress(true) : undefined}
          onPointerCancel={longClickToMenu ? () => cancelLongPress(true) : undefined}
          onContextMenu={longClickToMenu ? handleContextMenu : undefined}
          className="flex items-center gap-3.5 flex-1 min-w-0 text-left rounded-lg py-1 cursor-default"
        >
          {rowIdentityContent}
        </div>
      )}

      {longClickToMenu && (
        <button
          type="button"
          onClick={() => onCopyPkg(app.pkgName)}
          title={`Copy package name ${app.pkgName}`}
          aria-label={`Copy package name for ${app.name}`}
          className="w-10 h-10 shrink-0 rounded-full flex items-center justify-center text-slate-400 hover:text-slate-700 dark:text-zinc-500 dark:hover:text-zinc-200 hover:bg-slate-100 dark:hover:bg-zinc-800 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#EC407A]"
        >
          <Copy className="w-4 h-4" aria-hidden="true" />
        </button>
      )}

      <button
        type="button"
        onClick={() => onAction(app)}
        aria-label={actionLabel}
        title={actionLabel}
        className="w-11 h-11 shrink-0 rounded-full flex items-center justify-center active:scale-90 transition-transform hover:bg-slate-100 dark:hover:bg-zinc-800 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#EC407A]"
      >
        {variant === 'kill' ? (
          <PauseKillIcon className="w-9 h-9 text-[#EC407A] dark:text-[#F48FB1]" />
        ) : (
          <SelectionActionCircleIcon mode={variant} className="w-9 h-9" />
        )}
      </button>
    </div>
  );
}
