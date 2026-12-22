import { useTheme, type ThemePreference } from '../theme/themeContext';

const OPTIONS: Array<{ value: ThemePreference; label: string }> = [
  { value: 'light', label: 'Light' },
  { value: 'dark', label: 'Dark' },
  { value: 'system', label: 'System' },
];

export function ThemeSwitcher({ className = '' }: { className?: string }) {
  const { preference, setPreference } = useTheme();

  return (
    <div
      className={`cu-theme-switch${className ? ` ${className}` : ''}`}
      role="group"
      aria-label="Color theme"
    >
      {OPTIONS.map((opt) => {
        const active = preference === opt.value;
        return (
          <button
            key={opt.value}
            type="button"
            className={`cu-theme-switch-btn${active ? ' cu-theme-switch-btn--active' : ''}`}
            aria-pressed={active}
            onClick={() => setPreference(opt.value)}
          >
            {opt.label}
          </button>
        );
      })}
    </div>
  );
}
