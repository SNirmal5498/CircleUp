import { useState, type InputHTMLAttributes } from 'react';
import { EyeIcon, EyeOffIcon } from '../../../shared/components/Icons';

interface PasswordInputProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> {
  id: string;
  hasError?: boolean;
}

export function PasswordInput({
  id,
  hasError = false,
  className,
  disabled,
  ...props
}: PasswordInputProps) {
  const [visible, setVisible] = useState(false);

  const inputClassName = [
    'cu-input',
    'cu-password-input',
    hasError ? 'cu-input--error' : '',
    className ?? '',
  ]
    .filter(Boolean)
    .join(' ');

  return (
    <div className="cu-password-wrap">
      <input
        {...props}
        id={id}
        type={visible ? 'text' : 'password'}
        className={inputClassName}
        disabled={disabled}
        aria-invalid={hasError || undefined}
      />
      <button
        type="button"
        className="cu-password-toggle"
        onClick={() => setVisible((prev) => !prev)}
        disabled={disabled}
        aria-label={visible ? 'Hide password' : 'Show password'}
        aria-pressed={visible}
        aria-controls={id}
      >
        {visible ? <EyeOffIcon size={17} /> : <EyeIcon size={17} />}
      </button>
    </div>
  );
}
