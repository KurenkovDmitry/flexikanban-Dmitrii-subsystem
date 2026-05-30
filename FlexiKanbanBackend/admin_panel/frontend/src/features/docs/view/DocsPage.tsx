import { useEffect, useState } from 'react';

import { Button } from '../../../shared/ui/atoms/Button/Button';
import { EmptyState } from '../../../shared/ui/atoms/EmptyState/EmptyState';
import { FieldShell, InputField, SliderField } from '../../../shared/ui/atoms/Field/Field';
import { Panel } from '../../../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../../../shared/ui/atoms/StatusMessage/StatusMessage';
import { DOCS_OVERVIEW_FILE } from '../overview/system-map.data';
import type { DocsSearchResult, DocsSuggestItem } from '../types/docs.types';
import { useDocsPage } from '../business/use-docs-page';
import { ProjectStructureOverview } from './ProjectStructureOverview';

import './DocsPage.scss';

function formatMatchPlaces(matchPlaces: string[]): string {
  const mapping: Record<string, string> = {
    content: 'содержимое',
    path: 'путь',
    section: 'раздел',
    title: 'название',
  };

  return matchPlaces.map((item) => mapping[item] || item).join(', ') || 'не указано';
}

function renderBadges(item: DocsSuggestItem | DocsSearchResult) {
  const badges = [];
  badges.push(item.popular ? 'Популярное' : 'Редкое');
  if (Number.isFinite(item.error_pct) && item.error_pct > 0 && item.error_pct <= 60) {
    badges.push(`ошибка ${item.error_pct}%`);
  }
  item.reasons.slice(0, 2).forEach((reason) => badges.push(reason.replace(/_/g, ' ')));
  return badges;
}

type DocsFontFamily = 'sans' | 'serif' | 'mono';

function readStoredFontScale(): number {
  if (typeof window === 'undefined') {
    return 100;
  }
  const stored = Number(window.localStorage.getItem('docs.reader.fontScale') || '100');
  if (!Number.isFinite(stored) || stored < 90 || stored > 125) {
    return 100;
  }
  return stored;
}

function readStoredFontFamily(): DocsFontFamily {
  if (typeof window === 'undefined') {
    return 'sans';
  }
  const stored = window.localStorage.getItem('docs.reader.fontFamily');
  return stored === 'serif' || stored === 'mono' ? stored : 'sans';
}

function fontFamilyValue(value: DocsFontFamily): string {
  if (value === 'serif') {
    return "Georgia, 'Times New Roman', serif";
  }
  if (value === 'mono') {
    return "'JetBrains Mono', 'Fira Code', 'Cascadia Code', monospace";
  }
  return "'Segoe UI', system-ui, -apple-system, sans-serif";
}

export function DocsPage() {
  const [libraryOpen, setLibraryOpen] = useState(false);
  const [viewerFontScale, setViewerFontScale] = useState(readStoredFontScale);
  const [viewerFontFamily, setViewerFontFamily] = useState<DocsFontFamily>(readStoredFontFamily);
  const [showBackToTop, setShowBackToTop] = useState(false);
  const {
    activeFile,
    activeHtml,
    clearSearch,
    filterQuery,
    groupedDocs,
    handleDocumentNavigation,
    handleSearchOpen,
    handleSuggestionPick,
    handleTocNavigation,
    handleViewerClick,
    loadingDocument,
    loadingSearch,
    localSuggestions,
    relatedQueries,
    runSearch,
    searchHasMore,
    searchMatch,
    searchQuery,
    searchResults,
    searchStrict,
    searchSuggestions,
    setFilterQuery,
    setSearchMatch,
    setSearchQuery,
    setSearchStrict,
    standaloneUrl,
    status,
    tocItems,
    tocOpen,
    toggleToc,
    viewerRef,
  } = useDocsPage();
  const overviewOpen = activeFile === DOCS_OVERVIEW_FILE;

  useEffect(() => {
    if (typeof window === 'undefined') {
      return;
    }
    window.localStorage.setItem('docs.reader.fontScale', String(viewerFontScale));
  }, [viewerFontScale]);

  useEffect(() => {
    if (typeof window === 'undefined') {
      return;
    }
    window.localStorage.setItem('docs.reader.fontFamily', viewerFontFamily);
  }, [viewerFontFamily]);

  useEffect(() => {
    const viewer = viewerRef.current;
    if (!viewer) {
      setShowBackToTop(false);
      return;
    }

    const handleScroll = () => {
      setShowBackToTop(viewer.scrollTop > 280);
    };

    handleScroll();
    viewer.addEventListener('scroll', handleScroll);
    return () => {
      viewer.removeEventListener('scroll', handleScroll);
    };
  }, [activeHtml, viewerRef]);

  function resetReaderSettings() {
    setViewerFontScale(100);
    setViewerFontFamily('sans');
  }

  function scrollViewerToTop() {
    viewerRef.current?.scrollTo({ top: 0, behavior: 'smooth' });
  }

  return (
    <div className="page-grid docs-page">
      <div className="docs-page__layout">
        <Panel
          className="docs-page__sidebar"
          title="Docs Library"
          subtitle="Документация собрана в одном разделе с быстрым переходом по материалам."
          actions={
            <div className="docs-page__panel-actions">
              <Button
                size="sm"
                variant="secondary"
                onClick={() => {
                  handleDocumentNavigation(DOCS_OVERVIEW_FILE);
                  setLibraryOpen(false);
                }}
              >
                Схема проекта
              </Button>
              <Button
                size="sm"
                variant="secondary"
                className="docs-page__mobile-toggle"
                onClick={() => setLibraryOpen((value) => !value)}
                aria-expanded={libraryOpen}
              >
                {libraryOpen ? 'Скрыть библиотеку' : 'Показать библиотеку'}
              </Button>
              <a href={standaloneUrl} className="docs-page__link" target="_blank" rel="noreferrer">
                Открыть в новой вкладке
              </a>
            </div>
          }
        >
          <div
            className={
              libraryOpen
                ? 'docs-page__sidebar-stack docs-page__sidebar-stack--open'
                : 'docs-page__sidebar-stack'
            }
          >
            <div className="docs-page__filter-block">
              <InputField
                label="Фильтр файлов"
                value={filterQuery}
                onChange={(event) => setFilterQuery(event.target.value)}
                placeholder="README, admin, notifications..."
              />

              {localSuggestions.length ? (
                <div className="docs-page__suggest-box">
                  {localSuggestions.map((item) => (
                    <button
                      key={`${item.file}-${item.title}`}
                      type="button"
                      className="docs-page__suggest-item"
                      onClick={() => {
                        handleSuggestionPick(item, filterQuery);
                        setLibraryOpen(false);
                      }}
                    >
                      <span className="docs-page__suggest-title">{item.title || item.file}</span>
                      <span className="docs-page__suggest-meta">{item.file}</span>
                      <span className="docs-page__suggest-hit">{formatMatchPlaces(item.match_places)}</span>
                      <span className="docs-page__badges">
                        {renderBadges(item).map((badge) => (
                          <span key={`${item.file}-${badge}`} className="docs-page__badge">
                            {badge}
                          </span>
                        ))}
                      </span>
                    </button>
                  ))}
                </div>
              ) : null}
            </div>

            {!overviewOpen && tocItems.length ? (
              <section className="docs-page__toc-section">
                <button type="button" className="docs-page__toc-toggle" onClick={toggleToc}>
                  {tocOpen ? '▼' : '▶'} Оглавление
                </button>
                {tocOpen ? (
                  <div className="docs-page__toc-list">
                    {tocItems.map((item) => (
                      <button
                        key={item.id}
                        type="button"
                        className={`docs-page__toc-item docs-page__toc-item--h${item.level}`}
                        onClick={() => handleTocNavigation(item.id)}
                      >
                        {item.label}
                      </button>
                    ))}
                  </div>
                ) : null}
              </section>
            ) : null}

            <div className="docs-page__sections">
              {groupedDocs.length ? (
                groupedDocs.map((group) => (
                  <section key={group.section} className="docs-page__section">
                    <h3 className="docs-page__section-title">{group.section}</h3>
                    <div className="docs-page__section-items">
                      {group.items.map((doc) => (
                        <button
                          key={doc.file}
                          type="button"
                          className={
                            doc.file === activeFile
                              ? 'docs-page__doc-button docs-page__doc-button--active'
                              : 'docs-page__doc-button'
                          }
                          onClick={() => {
                            handleDocumentNavigation(doc.file);
                            setLibraryOpen(false);
                          }}
                        >
                          <span className="docs-page__doc-title">{doc.title}</span>
                          <span className="docs-page__doc-file">{doc.file}</span>
                        </button>
                      ))}
                    </div>
                  </section>
                ))
              ) : (
                <EmptyState title="Файлы не найдены" description="Измените фильтр или дождитесь загрузки индекса." />
              )}
            </div>
          </div>
        </Panel>

        <div className="docs-page__content">
          <Panel
            title="Global Search"
            subtitle="Поиск по документации с подсказками, связанными запросами и постраничной выдачей."
          >
            <div className="docs-page__global-search">
              <div className="docs-page__search-row">
                <InputField
                  className="docs-page__search-input"
                  label="Поисковый запрос"
                  value={searchQuery}
                  onChange={(event) => setSearchQuery(event.target.value)}
                  placeholder="owner access, kafka retention, notification grid..."
                />
                <div className="page-toolbar docs-page__search-actions">
                  <Button size="sm" onClick={() => void runSearch({ reset: true })}>
                    Искать
                  </Button>
                  <Button size="sm" variant="secondary" onClick={clearSearch}>
                    Очистить
                  </Button>
                </div>
              </div>

              <div className="docs-page__filters">
                <label className="docs-page__filter">
                  <span className="docs-page__filter-label">Поле</span>
                  <select
                    className="docs-page__select"
                    value={searchMatch}
                    onChange={(event) => setSearchMatch(event.target.value as typeof searchMatch)}
                  >
                    <option value="all">Все</option>
                    <option value="names">Только названия</option>
                    <option value="content">Только содержимое</option>
                    <option value="paths">Только пути</option>
                  </select>
                </label>

                <label className="docs-page__check">
                  <input
                    type="checkbox"
                    checked={searchStrict}
                    onChange={(event) => setSearchStrict(event.target.checked)}
                  />
                  <span>Строгий поиск</span>
                </label>
              </div>

              {relatedQueries.length ? (
                <div className="docs-page__related">
                  {relatedQueries.map((item) => (
                    <button
                      key={item}
                      type="button"
                      className="docs-page__related-chip"
                      onClick={() => {
                        setSearchQuery(item);
                        void runSearch({ reset: true, query: item });
                      }}
                    >
                      {item}
                    </button>
                  ))}
                </div>
              ) : null}

              {searchSuggestions.length ? (
                <div className="docs-page__global-suggest">
                  {searchSuggestions.map((item) => (
                    <button
                      key={`${item.file}-${item.title}`}
                      type="button"
                      className="docs-page__global-suggest-item"
                      onClick={() => handleSearchOpen(item.file, searchQuery)}
                    >
                      <span className="docs-page__suggest-title">{item.title || item.file}</span>
                      <span className="docs-page__suggest-meta">{item.file}</span>
                      <span className="docs-page__badges">
                        {renderBadges(item).map((badge) => (
                          <span key={`${item.file}-search-${badge}`} className="docs-page__badge">
                            {badge}
                          </span>
                        ))}
                      </span>
                    </button>
                  ))}
                </div>
              ) : null}

              {searchResults.length ? (
                <div className="docs-page__search-results">
                  {searchResults.map((result) => (
                    <article key={`${result.file}-${result.title}`} className="docs-page__search-result">
                      <div className="docs-page__search-result-head">
                        <div>
                          <div className="docs-page__search-title">{result.title}</div>
                          <div className="docs-page__search-meta">{result.file}</div>
                        </div>
                        <Button size="sm" variant="secondary" onClick={() => handleSearchOpen(result.file, searchQuery)}>
                          <span className="docs-page__search-open-label">Открыть</span>
                        </Button>
                      </div>

                      <div className="docs-page__search-extra">
                        Где: {formatMatchPlaces(result.match_places)} | Погрешность: {result.error_pct}%
                      </div>
                      <p className="docs-page__search-snippet">{result.snippet}</p>
                      <div className="docs-page__badges">
                        {renderBadges(result).map((badge) => (
                          <span key={`${result.file}-result-${badge}`} className="docs-page__badge">
                            {badge}
                          </span>
                        ))}
                      </div>
                    </article>
                  ))}
                </div>
              ) : (
                <StatusMessage tone={loadingSearch ? 'info' : 'muted'}>
                  {loadingSearch ? 'Поиск выполняется...' : 'Введите запрос, чтобы увидеть результаты поиска по документации.'}
                </StatusMessage>
              )}

              {searchHasMore ? (
                <div className="docs-page__more-wrap">
                  <Button size="sm" variant="secondary" onClick={() => void runSearch({ reset: false })}>
                    Показать ещё
                  </Button>
                </div>
              ) : null}
            </div>
          </Panel>

          <Panel
            className="docs-page__viewer-panel"
            title={overviewOpen ? 'Project Overview' : activeFile ? 'Documentation Viewer' : 'Documentation'}
            subtitle={
              overviewOpen
                ? 'Стартовая схема, ответственные, технические связи и сверка с текущей реализацией.'
                : activeFile || 'Откройте документ слева или из поиска.'
            }
            actions={
              <div className="docs-page__panel-actions">
                <Button
                  size="sm"
                  variant="secondary"
                  onClick={() => {
                    handleDocumentNavigation(DOCS_OVERVIEW_FILE);
                    setLibraryOpen(false);
                  }}
                >
                  Схема проекта
                </Button>
                {activeFile ? (
                  <a href={standaloneUrl} className="docs-page__link" target="_blank" rel="noreferrer">
                    Новая вкладка
                  </a>
                ) : null}
              </div>
            }
          >
            {overviewOpen ? null : (
              <div className="docs-page__reader-tools">
                <SliderField
                  className="docs-page__reader-slider"
                  label="Размер текста"
                  min={90}
                  max={125}
                  step={5}
                  minLabel="90%"
                  maxLabel="125%"
                  value={viewerFontScale}
                  valueLabel={`${viewerFontScale}%`}
                  onChange={(event) => setViewerFontScale(Number(event.target.value))}
                />
                <FieldShell label="Шрифт">
                  <select
                    className="ui-field__control"
                    value={viewerFontFamily}
                    onChange={(event) => setViewerFontFamily(event.target.value as DocsFontFamily)}
                  >
                    <option value="sans">Sans</option>
                    <option value="serif">Serif</option>
                    <option value="mono">Mono</option>
                  </select>
                </FieldShell>
                <div className="page-toolbar docs-page__reader-actions">
                  <Button size="sm" variant="secondary" onClick={resetReaderSettings}>
                    Сбросить
                  </Button>
                </div>
              </div>
            )}
            <StatusMessage tone={loadingDocument ? 'info' : 'muted'}>{status}</StatusMessage>
            {overviewOpen ? (
              <ProjectStructureOverview onNavigate={handleDocumentNavigation} />
            ) : activeHtml ? (
              <div className="docs-page__viewer-shell">
                <div
                  ref={viewerRef}
                  className="docs-page__viewer"
                  style={{
                    fontSize: `${viewerFontScale}%`,
                    fontFamily: fontFamilyValue(viewerFontFamily),
                  }}
                  onClick={handleViewerClick}
                  dangerouslySetInnerHTML={{ __html: activeHtml }}
                />
                {showBackToTop ? (
                  <Button size="sm" className="docs-page__backtotop" onClick={scrollViewerToTop}>
                    Наверх
                  </Button>
                ) : null}
              </div>
            ) : (
              <EmptyState title="Документ не открыт" description="Выберите markdown-файл из навигации или из поиска." />
            )}
          </Panel>
        </div>
      </div>
    </div>
  );
}
