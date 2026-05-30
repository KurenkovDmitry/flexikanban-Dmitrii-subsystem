import type { ReactNode } from 'react';

import { classNames } from '../../../lib/class-names';

import './Panel.scss';

interface PanelProps {
  children: ReactNode;
  className?: string;
  title?: string;
  subtitle?: string;
  actions?: ReactNode;
}

export function Panel({ actions, children, className, subtitle, title }: PanelProps) {
  return (
    <section className={classNames('ui-panel', className)}>
      {(title || subtitle || actions) && (
        <header className="ui-panel__header">
          <div className="ui-panel__heading">
            {title ? <h2 className="ui-panel__title">{title}</h2> : null}
            {subtitle ? <p className="ui-panel__subtitle">{subtitle}</p> : null}
          </div>
          {actions ? <div className="ui-panel__actions">{actions}</div> : null}
        </header>
      )}
      <div className="ui-panel__body">{children}</div>
    </section>
  );
}
