import type { ButtonHTMLAttributes, ReactNode } from 'react';

import { classNames } from '../../../lib/class-names';

import './Button.scss';

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger';
type ButtonSize = 'md' | 'sm';

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  children: ReactNode;
  variant?: ButtonVariant;
  size?: ButtonSize;
}

export function Button({
  children,
  className,
  size = 'md',
  type = 'button',
  variant = 'primary',
  ...props
}: ButtonProps) {
  return (
    <button
      {...props}
      type={type}
      className={classNames('ui-button', `ui-button--${variant}`, `ui-button--${size}`, className)}
    >
      {children}
    </button>
  );
}
