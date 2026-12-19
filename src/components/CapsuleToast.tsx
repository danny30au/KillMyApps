import { AlertCircle, CheckCircle2, Info, Loader2 } from 'lucide-react';
import type { ToastState } from '../types';

export function CapsuleToast({ toast }: { toast: ToastState | null }) {
  if (!toast) return null;

  return (
    <div
      role="status"
      aria-live="polite"
      className="fixed top-20 left-1/2 -translate-x-1/2 z-50 pointer-events-none px-4"
    >
      <div className="flex items-center gap-2.5 bg-zinc-900 dark:bg-zinc-100 text-white dark:text-zinc-900 px-4 py-2 rounded-full shadow-lg border border-black/10 dark:border-white/15">
        {toast.status === 'loading' && (
          <Loader2 className="w-4 h-4 animate-spin text-[#EC407A]" aria-hidden="true" />
        )}
        {toast.status === 'success' && (
          <CheckCircle2 className="w-4 h-4 text-[#EC407A]" aria-hidden="true" />
        )}
        {toast.status === 'error' && (
          <AlertCircle className="w-4 h-4 text-red-400 dark:text-red-600" aria-hidden="true" />
        )}
        {toast.status === 'info' && (
          <Info className="w-4 h-4 text-[#EC407A]" aria-hidden="true" />
        )}
        <span className="text-xs font-semibold whitespace-nowrap">{toast.message}</span>
      </div>
    </div>
  );
}
