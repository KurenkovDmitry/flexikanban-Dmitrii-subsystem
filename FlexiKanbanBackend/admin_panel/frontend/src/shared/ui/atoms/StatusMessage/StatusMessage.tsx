import { classNames } from '../../../lib/class-names';

import './StatusMessage.scss';

type StatusTone = 'muted' | 'info' | 'warning' | 'danger' | 'success';

interface StatusMessageProps {
  children: string;
  tone?: StatusTone;
}

export function StatusMessage({ children, tone = 'muted' }: StatusMessageProps) {
  return <div className={classNames('ui-status', `ui-status--${tone}`)}>{children}</div>;
}
