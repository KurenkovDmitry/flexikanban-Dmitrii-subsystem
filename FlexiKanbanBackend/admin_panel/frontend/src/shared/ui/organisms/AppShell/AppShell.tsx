import type { ReactNode } from 'react';
import { useEffect, useState } from 'react';
import { Link, NavLink } from 'react-router-dom';

import type { AppTheme } from '../../../types/theme';
import { Badge } from '../../atoms/Badge/Badge';
import { Button } from '../../atoms/Button/Button';
import { classNames } from '../../../lib/class-names';

import './AppShell.scss';

export interface NavigationItem {
  to: string;
  label: string;
  description: string;
}

interface AppShellProps {
  children: ReactNode;
  navigation: NavigationItem[];
  role: string;
  theme: AppTheme;
  onThemeChange: (theme: AppTheme) => void;
  logoutUrl: string;
}

export function AppShell({
  children,
  logoutUrl,
  navigation,
  onThemeChange,
  role,
  theme,
}: AppShellProps) {
  const [menuOpen, setMenuOpen] = useState(false);
  const [mobileHeaderHidden, setMobileHeaderHidden] = useState(false);

  useEffect(() => {
    if (typeof window === 'undefined') {
      return;
    }

    let lastTop = window.scrollY;
    let frame = 0;
    const mobileMedia = window.matchMedia('(max-width: 1040px)');

    const syncHeaderState = () => {
      frame = 0;
      const top = window.scrollY;

      if (!mobileMedia.matches || menuOpen) {
        setMobileHeaderHidden(false);
        lastTop = top;
        return;
      }

      if (top < 56) {
        setMobileHeaderHidden(false);
        lastTop = top;
        return;
      }

      const delta = top - lastTop;
      if (delta > 18) {
        setMobileHeaderHidden(true);
      } else if (delta < -12) {
        setMobileHeaderHidden(false);
      }
      lastTop = top;
    };

    const handleScroll = () => {
      if (frame) {
        return;
      }
      frame = window.requestAnimationFrame(syncHeaderState);
    };

    syncHeaderState();
    window.addEventListener('scroll', handleScroll, { passive: true });
    window.addEventListener('resize', syncHeaderState);

    return () => {
      if (frame) {
        window.cancelAnimationFrame(frame);
      }
      window.removeEventListener('scroll', handleScroll);
      window.removeEventListener('resize', syncHeaderState);
    };
  }, [menuOpen]);

  const menuIconClassName = classNames('app-shell__menu-icon', menuOpen && 'app-shell__menu-icon--open');

  return (
    <div className="app-shell">
      <aside className={classNames('app-shell__sidebar', menuOpen && 'app-shell__sidebar--open')}>
        <div className="app-shell__brand">
          <span className="app-shell__eyebrow">FlexiKanban</span>
          <h1 className="app-shell__title">Панель управления</h1>
          <p className="app-shell__subtitle">Разделы панели собраны по задачам и функциям.</p>
        </div>

        <nav className="app-shell__nav" aria-label="Основная навигация">
          {navigation.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              className={({ isActive }) =>
                classNames('app-shell__nav-link', isActive && 'app-shell__nav-link--active')
              }
              onClick={() => setMenuOpen(false)}
            >
              <span className="app-shell__nav-title">{item.label}</span>
              <span className="app-shell__nav-description">{item.description}</span>
            </NavLink>
          ))}
        </nav>
      </aside>
      <button
        type="button"
        className={classNames('app-shell__backdrop', menuOpen && 'app-shell__backdrop--open')}
        onClick={() => setMenuOpen(false)}
        aria-label="Закрыть меню"
      />
      <Button
        size="sm"
        variant="secondary"
        className={classNames(
          'app-shell__floating-menu-button',
          (mobileHeaderHidden || menuOpen) && 'app-shell__floating-menu-button--visible',
        )}
        onClick={() => setMenuOpen((value) => !value)}
        aria-label={menuOpen ? 'Закрыть меню' : 'Открыть меню'}
        aria-expanded={menuOpen}
      >
        <span className={menuIconClassName} aria-hidden="true">
          <span />
          <span />
          <span />
        </span>
        <span className="app-shell__sr-only">Меню</span>
      </Button>

      <div className="app-shell__content">
        <header className={classNames('app-shell__header', mobileHeaderHidden && 'app-shell__header--hidden')}>
          <div className="app-shell__header-main">
            <Button
              size="sm"
              variant="secondary"
              className="app-shell__menu-button"
              onClick={() => setMenuOpen((value) => !value)}
              aria-label={menuOpen ? 'Закрыть меню' : 'Открыть меню'}
              aria-expanded={menuOpen}
            >
              <span className={menuIconClassName} aria-hidden="true">
                <span />
                <span />
                <span />
              </span>
              <span className="app-shell__menu-label">Меню</span>
            </Button>
            <div>
              <p className="app-shell__header-kicker">Внутренняя админка</p>
              <div className="app-shell__header-row">
                <h2 className="app-shell__header-title">Панель управления</h2>
                <Badge tone="info">{role}</Badge>
              </div>
            </div>
          </div>

          <div className="app-shell__header-actions">
            <div className="app-shell__theme-switch" role="group" aria-label="Выбор темы">
              <Button
                size="sm"
                variant={theme === 'legacy' ? 'primary' : 'ghost'}
                onClick={() => onThemeChange('legacy')}
                aria-pressed={theme === 'legacy'}
              >
                Классическая
              </Button>
              <Button
                size="sm"
                variant={theme === 'light' ? 'primary' : 'ghost'}
                onClick={() => onThemeChange('light')}
                aria-pressed={theme === 'light'}
              >
                Light
              </Button>
            </div>
            <Link className="app-shell__header-link" to="/docs">
              Docs
            </Link>
            <a className="app-shell__header-link app-shell__header-link--danger" href={logoutUrl}>
              Выйти
            </a>
          </div>
        </header>

        <main className="app-shell__main">{children}</main>
      </div>
    </div>
  );
}
