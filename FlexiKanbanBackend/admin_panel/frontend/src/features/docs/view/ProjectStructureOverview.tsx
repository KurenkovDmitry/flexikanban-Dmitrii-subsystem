import { useEffect, useState, type KeyboardEvent } from 'react';

import { Button } from '../../../shared/ui/atoms/Button/Button';
import {
  DOCS_OVERVIEW_TITLE,
  PROJECT_SCHEME_ASSET_URL,
  PROJECT_SCHEME_FALLBACK_ASSET_URL,
  PROJECT_SCHEME_VIEWBOX_HEIGHT,
  PROJECT_SCHEME_VIEWBOX_WIDTH,
  SCHEME_VALIDATION_NOTES,
  SYSTEM_MAP_EDGES,
  SYSTEM_MAP_NODES,
  resolveOwners,
  type DocTarget,
  type SystemMapEdge,
  type SystemMapNode,
  type VerificationTone,
} from '../overview/system-map.data';

interface ProjectStructureOverviewProps {
  onNavigate: (file: string, anchor?: string) => void;
}

type Selection =
  | {
      kind: 'node';
      id: string;
    }
  | {
      kind: 'edge';
      id: string;
    }
  | null;

const NODES_BY_ID = Object.fromEntries(SYSTEM_MAP_NODES.map((node) => [node.id, node])) as Record<
  string,
  SystemMapNode
>;

function toneClassName(tone: VerificationTone): string {
  if (tone === 'ok') {
    return 'docs-page__status-chip docs-page__status-chip--ok';
  }
  if (tone === 'warning') {
    return 'docs-page__status-chip docs-page__status-chip--warning';
  }
  return 'docs-page__status-chip docs-page__status-chip--muted';
}

function buildPolylinePoints(points: Array<{ x: number; y: number }>): string {
  return points.map((point) => `${point.x},${point.y}`).join(' ');
}

function normalizeAnchor(anchor?: string): string {
  return anchor || '';
}

function openTarget(target: DocTarget | undefined, onNavigate: ProjectStructureOverviewProps['onNavigate']) {
  if (!target) {
    return;
  }
  onNavigate(target.file, normalizeAnchor(target.anchor));
}

function isSameSelection(left: Selection, right: Selection): boolean {
  return !!left && !!right && left.kind === right.kind && left.id === right.id;
}

function InfoList({ items }: { items: string[] }) {
  if (!items.length) {
    return null;
  }

  return (
    <ul className="docs-page__inspector-list">
      {items.map((item) => (
        <li key={item}>{item}</li>
      ))}
    </ul>
  );
}

function FlowStrip({ items }: { items: string[] | undefined }) {
  if (!items?.length) {
    return null;
  }

  return (
    <div className="docs-page__flow-strip" aria-label="Краткая схема потока">
      {items.map((item, index) => (
        <span key={`${item}-${index}`} className="docs-page__flow-step">
          {item}
        </span>
      ))}
    </div>
  );
}

export function ProjectStructureOverview({ onNavigate }: ProjectStructureOverviewProps) {
  const [hoveredSelection, setHoveredSelection] = useState<Selection>(null);
  const [pinnedSelection, setPinnedSelection] = useState<Selection>(null);
  const [suppressedHoverSelection, setSuppressedHoverSelection] = useState<Selection>(null);
  const [schemeImageSrc, setSchemeImageSrc] = useState(PROJECT_SCHEME_ASSET_URL);
  const [isExpanded, setIsExpanded] = useState(false);

  const selection = pinnedSelection || hoveredSelection;

  const activeNode =
    selection?.kind === 'node' ? SYSTEM_MAP_NODES.find((node) => node.id === selection.id) || null : null;
  const activeEdge =
    selection?.kind === 'edge' ? SYSTEM_MAP_EDGES.find((edge) => edge.id === selection.id) || null : null;
  const activeFromNode = activeEdge ? NODES_BY_ID[activeEdge.from] : null;
  const activeToNode = activeEdge ? NODES_BY_ID[activeEdge.to] : null;

  const verifiedNodesCount = SYSTEM_MAP_NODES.filter((node) => node.verificationTone === 'ok').length;
  const mismatchCount = SCHEME_VALIDATION_NOTES.filter((note) => note.tone !== 'ok').length;
  const externalOrPlannedCount = SYSTEM_MAP_NODES.filter((node) => node.verificationTone === 'muted').length;

  useEffect(() => {
    if (!isExpanded) {
      return;
    }

    const previousOverflow = document.body.style.overflow;
    const handleKeyDown = (event: globalThis.KeyboardEvent) => {
      if (event.key === 'Escape') {
        setIsExpanded(false);
      }
    };

    document.body.style.overflow = 'hidden';
    window.addEventListener('keydown', handleKeyDown);

    return () => {
      document.body.style.overflow = previousOverflow;
      window.removeEventListener('keydown', handleKeyDown);
    };
  }, [isExpanded]);

  function pinSelection(nextSelection: Selection) {
    const shouldClear = isSameSelection(pinnedSelection, nextSelection);
    setPinnedSelection(shouldClear ? null : nextSelection);
    setHoveredSelection(shouldClear ? null : nextSelection);
    setSuppressedHoverSelection(shouldClear ? nextSelection : null);
  }

  function selectNode(nodeId: string) {
    const nextSelection = { kind: 'node', id: nodeId } satisfies Exclude<Selection, null>;
    if (isSameSelection(suppressedHoverSelection, nextSelection)) {
      return;
    }
    setSuppressedHoverSelection(null);
    setHoveredSelection(nextSelection);
  }

  function selectEdge(edgeId: string) {
    const nextSelection = { kind: 'edge', id: edgeId } satisfies Exclude<Selection, null>;
    if (isSameSelection(suppressedHoverSelection, nextSelection)) {
      return;
    }
    setSuppressedHoverSelection(null);
    setHoveredSelection(nextSelection);
  }

  function handleNodeClick(node: SystemMapNode) {
    pinSelection({ kind: 'node', id: node.id });
  }

  function handleEdgeClick(edge: SystemMapEdge) {
    pinSelection({ kind: 'edge', id: edge.id });
  }

  function handleEdgeKeyDown(edge: SystemMapEdge, event: KeyboardEvent<SVGPolylineElement>) {
    if (event.key !== 'Enter' && event.key !== ' ') {
      return;
    }
    event.preventDefault();
    handleEdgeClick(edge);
  }

  function clearSelection() {
    setHoveredSelection(null);
    setPinnedSelection(null);
    setSuppressedHoverSelection(null);
  }

  function isNodeRelated(nodeId: string): boolean {
    if (!activeEdge) {
      return false;
    }
    return activeEdge.from === nodeId || activeEdge.to === nodeId;
  }

  function renderInspectorCard() {
    if (activeNode) {
      return (
        <div className="docs-page__inspector-card">
          <div className="docs-page__inspector-head">
            <div>
              <h2 className="docs-page__inspector-title">{activeNode.title}</h2>
              {activeNode.implementationName ? (
                <p className="docs-page__inspector-subtitle">{activeNode.implementationName}</p>
              ) : null}
            </div>
            <div className="docs-page__inspector-badges">
              {resolveOwners(activeNode.ownerGroup).map((owner) => (
                <span key={`${activeNode.id}-${owner}`} className="docs-page__person-chip">
                  {owner}
                </span>
              ))}
            </div>
          </div>

          <div className="docs-page__inspector-meta">
            <span className="docs-page__status-chip">{activeNode.status}</span>
            <span className={toneClassName(activeNode.verificationTone)}>{activeNode.verification}</span>
          </div>

          {activeNode.stack?.length ? (
            <div className="docs-page__tag-row">
              {activeNode.stack.map((item) => (
                <span key={`${activeNode.id}-${item}`} className="docs-page__tag-chip">
                  {item}
                </span>
              ))}
            </div>
          ) : null}

          <div className="docs-page__inspector-section">
            <h3>Что это</h3>
            <p>{activeNode.description}</p>
          </div>

          <div className="docs-page__inspector-section">
            <h3>Зачем нужен</h3>
            <p>{activeNode.purpose}</p>
          </div>

          <div className="docs-page__inspector-section">
            <h3>Когда используется</h3>
            <InfoList items={activeNode.scenarios} />
          </div>

          <FlowStrip items={activeNode.miniFlow} />

          {activeNode.notes?.length ? (
            <div className="docs-page__inspector-section">
              <h3>Особенности</h3>
              <InfoList items={activeNode.notes} />
            </div>
          ) : null}

          <div className="docs-page__inspector-actions">
            {activeNode.target ? (
              <Button size="sm" onClick={() => openTarget(activeNode.target, onNavigate)}>
                Открыть раздел
              </Button>
            ) : null}
          </div>
        </div>
      );
    }

    if (activeEdge) {
      return (
        <div className="docs-page__inspector-card">
          <div className="docs-page__inspector-head">
            <div>
              <h2 className="docs-page__inspector-title">{activeEdge.title}</h2>
              {activeFromNode && activeToNode ? (
                <p className="docs-page__inspector-subtitle">
                  {activeFromNode.title} → {activeToNode.title}
                </p>
              ) : null}
            </div>
            <div className="docs-page__inspector-badges">
              {resolveOwners(activeEdge.ownerGroup).map((owner) => (
                <span key={`${activeEdge.id}-${owner}`} className="docs-page__person-chip">
                  {owner}
                </span>
              ))}
            </div>
          </div>

          <div className="docs-page__inspector-meta">
            <span className="docs-page__status-chip">{activeEdge.status}</span>
            <span className={toneClassName(activeEdge.verificationTone)}>{activeEdge.verification}</span>
          </div>

          {activeEdge.stack?.length ? (
            <div className="docs-page__tag-row">
              {activeEdge.stack.map((item) => (
                <span key={`${activeEdge.id}-${item}`} className="docs-page__tag-chip">
                  {item}
                </span>
              ))}
            </div>
          ) : null}

          <div className="docs-page__inspector-section">
            <h3>Что это за связь</h3>
            <p>{activeEdge.description}</p>
          </div>

          <div className="docs-page__inspector-section">
            <h3>Transport и назначение</h3>
            <p>
              <strong>{activeEdge.transport}</strong>
            </p>
            <p>{activeEdge.purpose}</p>
          </div>

          <div className="docs-page__inspector-section">
            <h3>Когда вызывается</h3>
            <InfoList items={activeEdge.scenarios} />
          </div>

          <FlowStrip items={activeEdge.miniFlow} />

          {activeEdge.frequency ? (
            <div className="docs-page__inspector-section">
              <h3>Частота / лимиты</h3>
              <p>{activeEdge.frequency}</p>
            </div>
          ) : null}

          {activeEdge.kafka?.length ? (
            <div className="docs-page__inspector-section">
              <h3>Kafka / transport-детали</h3>
              <InfoList items={activeEdge.kafka} />
            </div>
          ) : null}

          {activeEdge.outbox ? (
            <div className="docs-page__inspector-section">
              <h3>Outbox</h3>
              <p>{activeEdge.outbox}</p>
            </div>
          ) : null}

          {activeEdge.notes?.length ? (
            <div className="docs-page__inspector-section">
              <h3>Особенности</h3>
              <InfoList items={activeEdge.notes} />
            </div>
          ) : null}

          <div className="docs-page__inspector-actions">
            {activeEdge.target ? (
              <Button size="sm" onClick={() => openTarget(activeEdge.target, onNavigate)}>
                Открыть раздел
              </Button>
            ) : null}
          </div>
        </div>
      );
    }

    return (
      <div className="docs-page__inspector-card">
        <div className="docs-page__inspector-head">
          <div>
            <h2 className="docs-page__inspector-title">Как читать эту страницу</h2>
            <p className="docs-page__inspector-subtitle">
              Overview показывает не только картинку, но и сверку схемы с текущим кодом.
            </p>
          </div>
        </div>

        <div className="docs-page__inspector-section">
          <h3>Что можно сделать отсюда</h3>
          <InfoList
            items={[
              'навести на блок или связь и увидеть подробности в карточке справа или снизу',
              'на телефоне нажать на элемент и закрепить выбор для карточки, повторный клик снимает закрепление',
              'посмотреть реальный transport между сервисами и ограничения',
              'открыть нужный раздел документации отдельной кнопкой без перехода по клику на схеме',
            ]}
          />
        </div>

        <div className="docs-page__inspector-section">
          <h3>Что не видно на исходной схеме</h3>
          <InfoList
            items={[
              '4 отдельных Kafka-кластера: core, user-sync, chat, moderation',
              'Schema Registry для `email-proto`',
              'Redis project-service и отдельные БД сервисов',
              'admin-panel-db, admin-panel-redis и monitoring stack',
            ]}
          />
        </div>

        <div className="docs-page__validation-grid">
          {SCHEME_VALIDATION_NOTES.map((note) => (
            <article key={note.id} className="docs-page__validation-card">
              <div className="docs-page__inspector-meta">
                <span className={toneClassName(note.tone)}>{note.title}</span>
              </div>
              <p>{note.text}</p>
              {note.target ? (
                <Button size="sm" variant="secondary" onClick={() => openTarget(note.target, onNavigate)}>
                  Открыть подтверждение
                </Button>
              ) : null}
            </article>
          ))}
        </div>
      </div>
    );
  }

  function renderSchemeStage(expanded = false) {
    return (
      <section className={`docs-page__scheme-stage${expanded ? ' docs-page__scheme-stage--expanded' : ''}`}>
        <div
          className={`docs-page__scheme-frame${expanded ? ' docs-page__scheme-frame--expanded' : ''}`}
          onMouseLeave={() => {
            setHoveredSelection(null);
            setSuppressedHoverSelection(null);
          }}
        >
          <svg
            className="docs-page__scheme-svg"
            viewBox={`0 0 ${PROJECT_SCHEME_VIEWBOX_WIDTH} ${PROJECT_SCHEME_VIEWBOX_HEIGHT}`}
            preserveAspectRatio="xMidYMid meet"
            aria-label="Интерактивная схема проекта FlexiKanban"
          >
            <image
              className="docs-page__scheme-image"
              href={schemeImageSrc}
              x="0"
              y="0"
              width={PROJECT_SCHEME_VIEWBOX_WIDTH}
              height={PROJECT_SCHEME_VIEWBOX_HEIGHT}
              preserveAspectRatio="xMidYMid meet"
              onError={() => {
                if (schemeImageSrc !== PROJECT_SCHEME_FALLBACK_ASSET_URL) {
                  setSchemeImageSrc(PROJECT_SCHEME_FALLBACK_ASSET_URL);
                }
              }}
            />

            {SYSTEM_MAP_EDGES.map((edge) => {
              const isActive = selection?.kind === 'edge' && selection.id === edge.id;
              return (
                <g key={edge.id} className="docs-page__map-edge-group">
                  <polyline
                    className={isActive ? 'docs-page__map-edge docs-page__map-edge--active' : 'docs-page__map-edge'}
                    points={buildPolylinePoints(edge.points)}
                    aria-hidden="true"
                  />
                  <polyline
                    className="docs-page__map-edge-hit"
                    points={buildPolylinePoints(edge.points)}
                    role="button"
                    tabIndex={0}
                    aria-label={edge.title}
                    onMouseEnter={() => selectEdge(edge.id)}
                    onFocus={() => selectEdge(edge.id)}
                    onClick={() => handleEdgeClick(edge)}
                    onKeyDown={(event) => handleEdgeKeyDown(edge, event)}
                  />
                </g>
              );
            })}
          </svg>

          {SYSTEM_MAP_NODES.map((node) => {
            const isActive = selection?.kind === 'node' && selection.id === node.id;
            const isRelated = isNodeRelated(node.id);
            const className = isActive
              ? 'docs-page__map-node docs-page__map-node--active'
              : isRelated
                ? 'docs-page__map-node docs-page__map-node--related'
                : 'docs-page__map-node';

            return (
              <svg
                key={node.id}
                className="docs-page__scheme-node-layer"
                viewBox={`0 0 ${PROJECT_SCHEME_VIEWBOX_WIDTH} ${PROJECT_SCHEME_VIEWBOX_HEIGHT}`}
                preserveAspectRatio="xMidYMid meet"
                aria-hidden="true"
              >
                <rect
                  className={className}
                  x={node.box.x}
                  y={node.box.y}
                  width={node.box.w}
                  height={node.box.h}
                  rx="18"
                  ry="18"
                  role="button"
                  tabIndex={0}
                  aria-label={node.title}
                  onMouseEnter={() => selectNode(node.id)}
                  onFocus={() => selectNode(node.id)}
                  onClick={() => handleNodeClick(node)}
                  onKeyDown={(event) => {
                    if (event.key !== 'Enter' && event.key !== ' ') {
                      return;
                    }
                    event.preventDefault();
                    handleNodeClick(node);
                  }}
                />
              </svg>
            );
          })}

        </div>

        <div className="docs-page__scheme-caption">
          <span>
            Наведи на блок или линию, чтобы обновить карточку справа или снизу. Клик закрепляет выбор, повторный клик
            снимает его, а раздел docs открывается только отдельной кнопкой.
          </span>
          <div className="docs-page__scheme-caption-actions">
            <Button size="sm" variant="secondary" onClick={() => setIsExpanded((current) => !current)}>
              {expanded ? 'Свернуть' : 'Во весь экран'}
            </Button>
            <Button size="sm" variant="secondary" onClick={clearSelection}>
              Сбросить выделение
            </Button>
          </div>
        </div>
      </section>
    );
  }

  return (
    <div className="docs-page__overview">
      <div className="docs-page__overview-head">
        <div className="docs-page__overview-copy">
          <h1 className="docs-page__overview-title">{DOCS_OVERVIEW_TITLE}</h1>
          <p className="docs-page__overview-text">
            Это стартовая карта Docs Hub. Она показывает исходную структурную схему, владельцев блоков, реальные
            технические связи и сразу отмечает, где схема уже совпадает с кодом, а где её стоит актуализировать.
          </p>
        </div>
        <div className="docs-page__overview-actions">
          <Button size="sm" variant="secondary" onClick={() => onNavigate('docs/architecture/README.md')}>
            Архитектура
          </Button>
          <Button size="sm" variant="secondary" onClick={() => onNavigate('docs/architecture/flows.md')}>
            Потоки
          </Button>
        </div>
      </div>

      <div className="docs-page__overview-summary">
        <article className="docs-page__summary-card">
          <span className="docs-page__summary-label">Блоков на карте</span>
          <strong className="docs-page__summary-value">{SYSTEM_MAP_NODES.length}</strong>
          <span className="docs-page__summary-text">Люди, интерфейсы, сервисы и внешние зависимости.</span>
        </article>
        <article className="docs-page__summary-card">
          <span className="docs-page__summary-label">Связей с пояснениями</span>
          <strong className="docs-page__summary-value">{SYSTEM_MAP_EDGES.length}</strong>
          <span className="docs-page__summary-text">Для каждой связи описаны transport, сценарии и ограничения.</span>
        </article>
        <article className="docs-page__summary-card">
          <span className="docs-page__summary-label">Подтверждено по коду и docs</span>
          <strong className="docs-page__summary-value">{verifiedNodesCount}</strong>
          <span className="docs-page__summary-text">Совпадает с текущими `docs` и `docker-compose`.</span>
        </article>
        <article className="docs-page__summary-card">
          <span className="docs-page__summary-label">Нужно актуализировать</span>
          <strong className="docs-page__summary-value">{mismatchCount + externalOrPlannedCount}</strong>
          <span className="docs-page__summary-text">Старые или агрегированные блоки вынесены в отдельные заметки ниже.</span>
        </article>
      </div>

      <div className="docs-page__overview-grid">
        {renderSchemeStage()}

        <aside className="docs-page__scheme-inspector">{renderInspectorCard()}</aside>
      </div>

      {isExpanded ? (
        <div className="docs-page__scheme-modal" role="dialog" aria-modal="true" aria-label="Схема проекта во весь экран">
          <div className="docs-page__scheme-modal-shell">
            <div className="docs-page__scheme-modal-head">
              <div>
                <h2 className="docs-page__inspector-title">Схема проекта</h2>
                <p className="docs-page__inspector-subtitle">
                  Наведение обновляет карточку справа, клик закрепляет выбор, повторный клик снимает его, docs
                  открываются отдельной кнопкой.
                </p>
              </div>
              <div className="docs-page__scheme-caption-actions">
                <Button size="sm" variant="secondary" onClick={clearSelection}>
                  Сбросить выделение
                </Button>
                <Button size="sm" onClick={() => setIsExpanded(false)}>
                  Закрыть
                </Button>
              </div>
            </div>

            <div className="docs-page__scheme-modal-grid">
              {renderSchemeStage(true)}
              <aside className="docs-page__scheme-inspector docs-page__scheme-inspector--expanded">{renderInspectorCard()}</aside>
            </div>
          </div>
        </div>
      ) : null}
    </div>
  );
}
