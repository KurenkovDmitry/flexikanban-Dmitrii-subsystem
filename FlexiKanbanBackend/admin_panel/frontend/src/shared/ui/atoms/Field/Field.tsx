import { useState, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes, type TextareaHTMLAttributes } from 'react';

import { classNames } from '../../../lib/class-names';

import './Field.scss';

function PasswordToggleIcon({ revealed }: { revealed: boolean }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <path
        d="M2 12C3.9 8.8 7.3 6.5 12 6.5C16.7 6.5 20.1 8.8 22 12C20.1 15.2 16.7 17.5 12 17.5C7.3 17.5 3.9 15.2 2 12Z"
        stroke="currentColor"
        strokeWidth="1.7"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
      <circle cx="12" cy="12" r="3" stroke="currentColor" strokeWidth="1.7" />
      {!revealed ? <path d="M5 19L19 5" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" /> : null}
    </svg>
  );
}

interface FieldShellProps {
  className?: string;
  label: string;
  hint?: string;
  children: ReactNode;
}

export function FieldShell({ className, label, hint, children }: FieldShellProps) {
  return (
    <label className={classNames('ui-field', className)}>
      <span className="ui-field__label">{label}</span>
      {children}
      {hint ? <span className="ui-field__hint">{hint}</span> : null}
    </label>
  );
}

interface InputFieldProps extends InputHTMLAttributes<HTMLInputElement> {
  label: string;
  hint?: string;
  revealable?: boolean;
}

export function InputField({ className, hint, label, revealable = false, type, ...props }: InputFieldProps) {
  const [revealed, setRevealed] = useState(false);
  const passwordMode = revealable && type === 'password';
  const resolvedType = passwordMode ? (revealed ? 'text' : 'password') : type;

  return (
    <FieldShell className={className} label={label} hint={hint}>
      {passwordMode ? (
        <span className="ui-field__control-wrap ui-field__control-wrap--with-action">
          <input {...props} type={resolvedType} className="ui-field__control" />
          <button
            type="button"
            className="ui-field__action"
            data-active={revealed ? 'true' : 'false'}
            onClick={() => setRevealed((value) => !value)}
            aria-label={revealed ? 'Скрыть пароль' : 'Показать пароль'}
            title={revealed ? 'Скрыть пароль' : 'Показать пароль'}
          >
            <PasswordToggleIcon revealed={revealed} />
          </button>
        </span>
      ) : (
        <input {...props} type={resolvedType} className="ui-field__control" />
      )}
    </FieldShell>
  );
}

interface TextareaFieldProps extends TextareaHTMLAttributes<HTMLTextAreaElement> {
  label: string;
  hint?: string;
}

export function TextareaField({ className, label, hint, ...props }: TextareaFieldProps) {
  return (
    <FieldShell className={className} label={label} hint={hint}>
      <textarea {...props} className="ui-field__control ui-field__control--textarea" />
    </FieldShell>
  );
}

interface SelectFieldProps extends SelectHTMLAttributes<HTMLSelectElement> {
  label: string;
  hint?: string;
}

export function SelectField({ children, className, label, hint, ...props }: SelectFieldProps) {
  return (
    <FieldShell className={className} label={label} hint={hint}>
      <select {...props} className="ui-field__control">
        {children}
      </select>
    </FieldShell>
  );
}

interface ToggleFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> {
  label: string;
  hint?: string;
  description?: string;
}

export function ToggleField({ checked, className, description, hint, label, ...props }: ToggleFieldProps) {
  const active = typeof checked === 'boolean' ? checked : Boolean(props.defaultChecked);

  return (
    <FieldShell className={className} label={label} hint={hint}>
      <span className="ui-toggle">
        <input {...props} checked={checked} type="checkbox" className="ui-toggle__input" />
        <span className="ui-toggle__track" aria-hidden="true">
          <span className="ui-toggle__thumb" />
        </span>
        <span className="ui-toggle__copy">
          <span className="ui-toggle__state">{active ? 'Включено' : 'Выключено'}</span>
          {description ? <span className="ui-toggle__description">{description}</span> : null}
        </span>
      </span>
    </FieldShell>
  );
}

interface SliderFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> {
  label: string;
  hint?: string;
  minLabel?: string;
  maxLabel?: string;
  valueLabel?: string;
}

export function SliderField({
  className,
  hint,
  label,
  maxLabel,
  minLabel,
  value,
  valueLabel,
  ...props
}: SliderFieldProps) {
  const resolvedValue = valueLabel ?? (Array.isArray(value) ? value.join(', ') : String(value ?? ''));

  return (
    <FieldShell className={className} label={label} hint={hint}>
      <div className="ui-slider">
        <div className="ui-slider__row">
          <input {...props} type="range" value={value} className="ui-slider__control" />
          <span className="ui-slider__value">{resolvedValue}</span>
        </div>
        <div className="ui-slider__labels">
          <span>{minLabel ?? String(props.min ?? '')}</span>
          <span>{maxLabel ?? String(props.max ?? '')}</span>
        </div>
      </div>
    </FieldShell>
  );
}
