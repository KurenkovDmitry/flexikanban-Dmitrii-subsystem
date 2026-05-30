import type { ReactNode } from 'react';

import { classNames } from '../../../lib/class-names';

import './DataPreview.scss';

interface DataPreviewProps {
  children: ReactNode;
  className?: string;
}

export function DataPreview({ children, className }: DataPreviewProps) {
  return <pre className={classNames('ui-data-preview', className)}>{children}</pre>;
}
