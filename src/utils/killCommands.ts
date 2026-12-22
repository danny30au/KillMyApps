import type { KillLevel } from '../types.ts';
import { APP_PACKAGE_NAME } from '../data/appsCatalog.ts';

export const CMD_SLEEP = 'cmd input keyevent 223 2>/dev/null || input keyevent 223';

export function isSafePackageName(pkg: string | null | undefined): pkg is string {
  if (!pkg) return false;
  const len = pkg.length;
  if (len < 3 || len > 255) return false;

  let hasDot = false;
  let prevDot = true;
  for (let i = 0; i < len; i++) {
    const code = pkg.charCodeAt(i);
    if (code === 46) {
      // '.'
      if (prevDot) return false;
      hasDot = true;
      prevDot = true;
    } else if (
      (code >= 97 && code <= 122) || // a-z
      (code >= 65 && code <= 90) || // A-Z
      (code >= 48 && code <= 57) || // 0-9
      code === 95 // _
    ) {
      prevDot = false;
    } else {
      return false;
    }
  }
  return hasDot && !prevDot;
}

function getKillCommandsForPackage(
  pkgName: string,
  level: KillLevel,
  batchMode: boolean
): string[] {
  const killSuffix = batchMode ? ' && any_ok=1' : ' || status=1';
  switch (level) {
    case 0: // Soft
      return [
        `cmd activity kill ${pkgName}${killSuffix}`,
        `cmd activity set-inactive ${pkgName} true 2>/dev/null || true`,
      ];
    case 2: // Killer
      return [
        `cmd activity force-stop ${pkgName}${killSuffix}`,
        `(s=0; trap '[ "$s" = 1 ] && cmd package unsuspend ${pkgName} 2>/dev/null || true' EXIT TERM INT HUP; if cmd package suspend ${pkgName} 2>/dev/null; then s=1; cmd package unsuspend ${pkgName} 2>/dev/null && s=0; fi) || true`,
      ];
    case 1: // Deep (default)
    default:
      return [`cmd activity force-stop ${pkgName}${killSuffix}`];
  }
}

export function buildSingleKillScript(pkgName: string, level: KillLevel): string | null {
  if (!isSafePackageName(pkgName)) return null;
  return (
    ['status=0', ...getKillCommandsForPackage(pkgName, level, false), 'exit $status'].join('\n') +
    '\n'
  );
}

export interface BatchScriptResult {
  script: string;
  killSelf: boolean;
  targetCount: number;
}

export function buildBatchScript(
  packages: string[],
  level: KillLevel,
  includeSleep = false
): BatchScriptResult {
  if (packages.length === 0) {
    return {
      script: includeSleep ? `${CMD_SLEEP}\nexit $?\n` : '',
      killSelf: false,
      targetCount: 0,
    };
  }

  const lines: string[] = ['status=0', 'any_ok=0'];
  let killSelf = false;
  let targetCount = 0;

  for (const pkg of packages) {
    if (pkg === APP_PACKAGE_NAME) {
      killSelf = true;
      continue;
    }
    if (!isSafePackageName(pkg)) continue;
    lines.push(...getKillCommandsForPackage(pkg, level, true));
    targetCount++;
  }

  if (targetCount === 0 && !includeSleep) {
    return { script: '', killSelf, targetCount: 0 };
  }

  if (targetCount > 0) {
    lines.push('if [ "$any_ok" != 1 ]; then status=1; fi');
  }

  if (includeSleep) {
    lines.push(`${CMD_SLEEP} || status=1`);
  }

  lines.push('exit $status');
  return {
    script: `${lines.join('\n')}\n`,
    killSelf,
    targetCount,
  };
}
