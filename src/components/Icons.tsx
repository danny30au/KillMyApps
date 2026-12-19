export function SnowLogoIcon({ className = 'w-9 h-9' }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" className={className} aria-hidden="true">
      <circle cx="12" cy="12" r="2.2" stroke="currentColor" strokeWidth="2" />
      {[30, 90, 150, 210, 270, 330].map((angle) => (
        <g key={angle} transform={`rotate(${angle} 12 12)`}>
          <path
            d="M12 9.5 L12 4.5"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
          />
          <path
            d="M9.5 2 L12 4.5 L14.5 2"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        </g>
      ))}
      {[0, 60, 120, 180, 240, 300].map((angle) => (
        <circle
          key={angle}
          cx="12"
          cy="5.5"
          r="0.8"
          fill="currentColor"
          transform={`rotate(${angle} 12 12)`}
        />
      ))}
    </svg>
  );
}

export function PauseKillIcon({ className = 'w-9 h-9' }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" className={className} aria-hidden="true">
      <path
        fill="currentColor"
        fillRule="evenodd"
        clipRule="evenodd"
        d="M12 2C17.53 2 22 6.47 22 12C22 17.53 17.53 22 12 22C6.47 22 2 17.53 2 12C2 6.47 6.47 2 12 2ZM13 9C13 8.45 13.45 8 14 8C14.55 8 15 8.45 15 9V15C15 15.55 14.55 16 14 16C13.45 16 13 15.55 13 15V9ZM9 9C9 8.45 9.45 8 10 8C10.55 8 11 8.45 11 9V15C11 15.55 10.55 16 10 16C9.45 16 9 15.55 9 15V9Z"
      />
    </svg>
  );
}

export function SelectionActionCircleIcon({
  mode,
  className = 'w-9 h-9',
}: {
  mode: 'add' | 'remove';
  className?: string;
}) {
  return (
    <svg
      viewBox="0 0 24 24"
      className={`${className} ${mode === 'add' ? 'rotate-45 text-[#29B6F6]' : 'text-[#EC407A] dark:text-[#F48FB1]'}`}
      aria-hidden="true"
    >
      <path
        fill="currentColor"
        d="M12 22C17.5 22 22 17.5 22 12C22 6.5 17.5 2 12 2C6.5 2 2 6.5 2 12C2 17.5 6.5 22 12 22M15.54 9.88L13.41 12l2.13 2.12c0.39 0.39 0.39 1.03 0 1.42c-0.39 0.39-1.02 0.39-1.42 0L12 13.41l-2.12 2.13c-0.39 0.39-1.03 0.39-1.42 0c-0.39-0.39-0.39-1.02 0-1.42L10.59 12L8.46 9.88c-0.39-0.39-0.39-1.02 0-1.42c0.39-0.39 1.03-0.39 1.42 0L12 10.59l2.12-2.13c0.39-0.39 1.02-0.39 1.42 0C15.93 8.86 15.93 9.49 15.54 9.88z"
      />
    </svg>
  );
}
