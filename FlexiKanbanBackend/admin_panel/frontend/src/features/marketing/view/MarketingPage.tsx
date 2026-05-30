import { useState } from 'react';

import { Button } from '../../../shared/ui/atoms/Button/Button';
import { DataPreview } from '../../../shared/ui/atoms/DataPreview/DataPreview';
import { EmptyState } from '../../../shared/ui/atoms/EmptyState/EmptyState';
import { FieldShell, InputField, SliderField, TextareaField, ToggleField } from '../../../shared/ui/atoms/Field/Field';
import { Panel } from '../../../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../../../shared/ui/atoms/StatusMessage/StatusMessage';
import { formatDateTime } from '../../../shared/lib/format';
import { useMarketingPage } from '../business/use-marketing-page';
import type { MarketingBlockType } from '../types/marketing.types';

import './MarketingPage.scss';

const BLOCK_TYPES: MarketingBlockType[] = ['heading', 'text', 'image', 'button', 'divider', 'spacer', 'html'];

export function MarketingPage() {
  const [newBlockType, setNewBlockType] = useState<MarketingBlockType>('text');
  const {
    addBlock,
    builder,
    campaignsOutput,
    editTemplate,
    editingTemplateId,
    loadCampaigns,
    loadSubscribers,
    maintenanceForm,
    maintenanceOutput,
    moveBlock,
    previewHtml,
    removeBlock,
    removeTemplate,
    resetTemplateEditor,
    selectedBlock,
    selectedBlockId,
    sendForm,
    setMaintenanceForm,
    setSelectedBlockId,
    setSendForm,
    setTemplateForm,
    status,
    subscribersOutput,
    submitMaintenanceSend,
    submitSend,
    submitSave,
    templateForm,
    templates,
    updateSelectedBlock,
    updateTheme,
  } = useMarketingPage();

  return (
    <div className="page-grid marketing-page">
      <StatusMessage tone="info">{status}</StatusMessage>

      <div className="page-grid__columns page-grid__columns--wide">
        <Panel title="Template Builder" subtitle="Шаблон хранится как builder schema + собранный HTML body template.">
          <div className="page-form-grid">
            <InputField
              label="Slug"
              value={templateForm.slug}
              onChange={(event) => setTemplateForm((state) => ({ ...state, slug: event.target.value }))}
              placeholder="weekly-news"
            />
            <InputField
              label="Name"
              value={templateForm.name}
              onChange={(event) => setTemplateForm((state) => ({ ...state, name: event.target.value }))}
              placeholder="Еженедельная рассылка"
            />
            <InputField
              label="Subject template"
              value={templateForm.subjectTemplate}
              onChange={(event) =>
                setTemplateForm((state) => ({ ...state, subjectTemplate: event.target.value }))
              }
              placeholder="FlexiKanban: {{content}}"
            />
          </div>

          <div className="page-toolbar">
            <Button onClick={() => void submitSave()}>
              {editingTemplateId ? 'Обновить шаблон' : 'Сохранить шаблон'}
            </Button>
            <Button variant="secondary" onClick={resetTemplateEditor}>
              Сбросить редактор
            </Button>
          </div>

          <div className="marketing-page__builder-toolbar">
            <FieldShell label="Новый блок">
              <select
                className="ui-field__control"
                value={newBlockType}
                onChange={(event) => setNewBlockType(event.target.value as MarketingBlockType)}
              >
                {BLOCK_TYPES.map((type) => (
                  <option key={type} value={type}>
                    {type}
                  </option>
                ))}
              </select>
            </FieldShell>
            <div className="page-toolbar">
              <Button variant="secondary" onClick={() => addBlock(newBlockType)}>
                Добавить блок
              </Button>
            </div>
          </div>

          <div className="marketing-page__block-list">
            {builder.blocks.map((block, index) => (
              <article
                key={block.id}
                className={
                  block.id === selectedBlockId
                    ? 'marketing-page__block-card marketing-page__block-card--active'
                    : 'marketing-page__block-card'
                }
              >
                <button
                  type="button"
                  className="marketing-page__block-main"
                  onClick={() => setSelectedBlockId(block.id)}
                >
                  {index + 1}. {block.title}
                </button>
                <div className="page-toolbar">
                  <Button variant="ghost" onClick={() => moveBlock(block.id, -1)}>
                    ↑
                  </Button>
                  <Button variant="ghost" onClick={() => moveBlock(block.id, 1)}>
                    ↓
                  </Button>
                  <Button variant="danger" onClick={() => removeBlock(block.id)}>
                    Удалить
                  </Button>
                </div>
              </article>
            ))}
          </div>
        </Panel>

        <Panel title="Block Editor" subtitle="Параметры активного блока и theme-конфигурация письма.">
          {selectedBlock ? (
            <div className="page-grid">
              <div className="page-form-grid">
                <InputField
                  label="Title"
                  value={selectedBlock.title}
                  onChange={(event) => updateSelectedBlock({ title: event.target.value })}
                />
                <FieldShell label="Type">
                  <select
                    className="ui-field__control"
                    value={selectedBlock.type}
                    onChange={(event) => updateSelectedBlock({ type: event.target.value as MarketingBlockType })}
                  >
                    {BLOCK_TYPES.map((type) => (
                      <option key={type} value={type}>
                        {type}
                      </option>
                    ))}
                  </select>
                </FieldShell>
                <FieldShell label="Align">
                  <select
                    className="ui-field__control"
                    value={selectedBlock.align}
                    onChange={(event) =>
                      updateSelectedBlock({ align: event.target.value as 'left' | 'center' | 'right' })
                    }
                  >
                    <option value="left">left</option>
                    <option value="center">center</option>
                    <option value="right">right</option>
                  </select>
                </FieldShell>
                <InputField
                  label="Text color"
                  value={selectedBlock.text_color}
                  onChange={(event) => updateSelectedBlock({ text_color: event.target.value })}
                />
                <InputField
                  label="Background"
                  value={selectedBlock.background_color}
                  onChange={(event) => updateSelectedBlock({ background_color: event.target.value })}
                />
              </div>

              <div className="marketing-page__slider-grid">
                <SliderField
                  label="Font size"
                  min={12}
                  max={48}
                  step={1}
                  minLabel="12 px"
                  maxLabel="48 px"
                  value={selectedBlock.font_size}
                  valueLabel={`${selectedBlock.font_size}px`}
                  onChange={(event) => updateSelectedBlock({ font_size: Number(event.target.value) })}
                />
                <SliderField
                  label="Padding top"
                  min={0}
                  max={48}
                  step={2}
                  minLabel="0 px"
                  maxLabel="48 px"
                  value={selectedBlock.padding_top}
                  valueLabel={`${selectedBlock.padding_top}px`}
                  onChange={(event) => updateSelectedBlock({ padding_top: Number(event.target.value) })}
                />
                <SliderField
                  label="Padding bottom"
                  min={0}
                  max={48}
                  step={2}
                  minLabel="0 px"
                  maxLabel="48 px"
                  value={selectedBlock.padding_bottom}
                  valueLabel={`${selectedBlock.padding_bottom}px`}
                  onChange={(event) => updateSelectedBlock({ padding_bottom: Number(event.target.value) })}
                />
              </div>

              {(selectedBlock.type === 'heading' || selectedBlock.type === 'text') && (
                <TextareaField
                  label="Text"
                  value={selectedBlock.text || ''}
                  onChange={(event) => updateSelectedBlock({ text: event.target.value })}
                />
              )}

              {selectedBlock.type === 'image' && (
                <div className="page-form-grid">
                  <InputField
                    label="Image URL"
                    value={selectedBlock.image_url || ''}
                    onChange={(event) => updateSelectedBlock({ image_url: event.target.value })}
                  />
                  <InputField
                    label="Image alt"
                    value={selectedBlock.image_alt || ''}
                    onChange={(event) => updateSelectedBlock({ image_alt: event.target.value })}
                  />
                  <SliderField
                    label="Image width"
                    min={240}
                    max={680}
                    step={10}
                    minLabel="240 px"
                    maxLabel="680 px"
                    value={String(selectedBlock.image_width || 560)}
                    valueLabel={`${selectedBlock.image_width || 560}px`}
                    onChange={(event) => updateSelectedBlock({ image_width: Number(event.target.value) })}
                  />
                </div>
              )}

              {selectedBlock.type === 'button' && (
                <div className="page-form-grid">
                  <InputField
                    label="Button label"
                    value={selectedBlock.button_label || ''}
                    onChange={(event) => updateSelectedBlock({ button_label: event.target.value })}
                  />
                  <InputField
                    label="Button URL"
                    value={selectedBlock.button_url || ''}
                    onChange={(event) => updateSelectedBlock({ button_url: event.target.value })}
                  />
                  <InputField
                    label="Button background"
                    value={selectedBlock.button_bg || ''}
                    onChange={(event) => updateSelectedBlock({ button_bg: event.target.value })}
                  />
                  <InputField
                    label="Button color"
                    value={selectedBlock.button_text_color || ''}
                    onChange={(event) => updateSelectedBlock({ button_text_color: event.target.value })}
                  />
                </div>
              )}

              {selectedBlock.type === 'divider' && (
                <div className="page-form-grid">
                  <InputField
                    label="Divider color"
                    value={selectedBlock.divider_color || ''}
                    onChange={(event) => updateSelectedBlock({ divider_color: event.target.value })}
                  />
                  <SliderField
                    label="Divider width"
                    min={1}
                    max={8}
                    step={1}
                    minLabel="1 px"
                    maxLabel="8 px"
                    value={String(selectedBlock.divider_width || 1)}
                    valueLabel={`${selectedBlock.divider_width || 1}px`}
                    onChange={(event) => updateSelectedBlock({ divider_width: Number(event.target.value) })}
                  />
                </div>
              )}

              {selectedBlock.type === 'spacer' && (
                <SliderField
                  label="Spacer height"
                  min={0}
                  max={120}
                  step={4}
                  minLabel="0 px"
                  maxLabel="120 px"
                  value={String(selectedBlock.spacer_height || 24)}
                  valueLabel={`${selectedBlock.spacer_height || 24}px`}
                  onChange={(event) => updateSelectedBlock({ spacer_height: Number(event.target.value) })}
                />
              )}

              {selectedBlock.type === 'html' && (
                <TextareaField
                  label="HTML"
                  value={selectedBlock.html || ''}
                  onChange={(event) => updateSelectedBlock({ html: event.target.value })}
                  rows={10}
                />
              )}

              <div className="marketing-page__theme-grid">
                <InputField
                  label="Canvas color"
                  value={builder.theme.canvas_color}
                  onChange={(event) => updateTheme({ canvas_color: event.target.value })}
                />
                <InputField
                  label="Container color"
                  value={builder.theme.container_color}
                  onChange={(event) => updateTheme({ container_color: event.target.value })}
                />
                <SliderField
                  label="Container width"
                  min={420}
                  max={760}
                  step={10}
                  minLabel="420 px"
                  maxLabel="760 px"
                  value={String(builder.theme.container_width)}
                  valueLabel={`${builder.theme.container_width}px`}
                  onChange={(event) => updateTheme({ container_width: Number(event.target.value) })}
                />
                <InputField
                  label="Font family"
                  value={builder.theme.font_family}
                  onChange={(event) => updateTheme({ font_family: event.target.value })}
                />
              </div>
            </div>
          ) : (
            <EmptyState title="Выберите блок" description="Слева находится список блоков текущего шаблона." />
          )}
        </Panel>
      </div>

      <Panel title="Preview" subtitle="Preview использует current builder и подставляет content/variables для проверки шаблона.">
        <iframe className="marketing-page__preview" srcDoc={previewHtml} title="Marketing preview" />
      </Panel>

      <div className="page-grid__columns page-grid__columns--wide">
        <Panel title="Send Campaign" subtitle="Можно отправить сохранённый template, custom body или одноразовый builder preview.">
          <div className="page-form-grid">
            <FieldShell label="Template">
              <select
                className="ui-field__control"
                value={sendForm.templateId}
                onChange={(event) => setSendForm((state) => ({ ...state, templateId: event.target.value }))}
                disabled={sendForm.useBuilderOnce}
              >
                <option value="">Без шаблона</option>
                {templates.map((template) => (
                  <option key={template.id} value={template.id}>
                    {template.name} ({template.slug})
                  </option>
                ))}
              </select>
            </FieldShell>
            <ToggleField
              label="Mode"
              checked={sendForm.useBuilderOnce}
              description="Use current builder once without selecting a saved template."
              onChange={(event) => setSendForm((state) => ({ ...state, useBuilderOnce: event.target.checked }))}
            />
            <InputField
              label="Content"
              value={sendForm.content}
              onChange={(event) => setSendForm((state) => ({ ...state, content: event.target.value }))}
              placeholder="Основной текст письма"
            />
            <InputField
              label="Subject"
              value={sendForm.subject}
              onChange={(event) => setSendForm((state) => ({ ...state, subject: event.target.value }))}
              placeholder="Используется для custom / builder once"
              disabled={Boolean(sendForm.templateId) && !sendForm.useBuilderOnce}
            />
          </div>

          <TextareaField
            label="Variables JSON"
            value={sendForm.variablesRaw}
            onChange={(event) => setSendForm((state) => ({ ...state, variablesRaw: event.target.value }))}
            rows={8}
          />
          <TextareaField
            label="Custom body"
            value={sendForm.body}
            onChange={(event) => setSendForm((state) => ({ ...state, body: event.target.value }))}
            rows={8}
            disabled={Boolean(sendForm.templateId) || sendForm.useBuilderOnce}
          />

          <div className="page-toolbar">
            <Button onClick={() => void submitSend()}>Отправить кампанию</Button>
            <Button variant="secondary" onClick={() => void loadSubscribers()}>
              Подписчики
            </Button>
            <Button variant="secondary" onClick={() => void loadCampaigns()}>
              Кампании
            </Button>
          </div>
          <DataPreview>{subscribersOutput}</DataPreview>
          <DataPreview>{campaignsOutput}</DataPreview>
        </Panel>

        <Panel
          title="Maintenance Mail"
          subtitle="Прямая отправка через email-service с SSO Bearer. Подходит для аварийного сообщения и тестов, даже если notification-service недоступен."
        >
          <div className="page-form-grid">
            <ToggleField
              label="Подписчики"
              checked={maintenanceForm.useMarketingSubscribers}
              description="Добавить маркетинговых подписчиков из user-service, если сервис доступен."
              onChange={(event) =>
                setMaintenanceForm((state) => ({ ...state, useMarketingSubscribers: event.target.checked }))
              }
            />
            <InputField
              label="Subject"
              value={maintenanceForm.subject}
              onChange={(event) => setMaintenanceForm((state) => ({ ...state, subject: event.target.value }))}
              placeholder="FlexiKanban временно недоступен"
            />
          </div>

          <TextareaField
            label="Получатели"
            value={maintenanceForm.manualRecipients}
            onChange={(event) =>
              setMaintenanceForm((state) => ({ ...state, manualRecipients: event.target.value }))
            }
            rows={5}
            placeholder={['user@example.com', 'qa@example.com', 'или несколько адресов через запятую'].join('\n')}
          />
          <TextareaField
            label="Текст письма"
            value={maintenanceForm.body}
            onChange={(event) => setMaintenanceForm((state) => ({ ...state, body: event.target.value }))}
            rows={8}
          />

          <div className="page-toolbar">
            <Button onClick={() => void submitMaintenanceSend()}>Отправить аварийное письмо</Button>
          </div>
          <DataPreview>{maintenanceOutput}</DataPreview>
        </Panel>

        <Panel title="Template Library" subtitle="Список сохранённых шаблонов и быстрые действия.">
          {templates.length ? (
            <div className="marketing-page__template-list">
              {templates.map((template) => (
                <article
                  key={template.id}
                  className={
                    template.id === editingTemplateId
                      ? 'marketing-page__template-card marketing-page__template-card--active'
                      : 'marketing-page__template-card'
                  }
                >
                  <h3 className="marketing-page__template-title">{template.name}</h3>
                  <p className="marketing-page__template-meta">
                    slug: {template.slug}
                    <br />
                    updated: {formatDateTime(template.updated_at)}
                    <br />
                    subject: {template.subject_template}
                  </p>
                  <div className="page-toolbar">
                    <Button variant="secondary" onClick={() => editTemplate(template)}>
                      Редактировать
                    </Button>
                    <Button
                      variant="secondary"
                      onClick={() => setSendForm((state) => ({ ...state, templateId: template.id }))}
                    >
                      Выбрать для отправки
                    </Button>
                    <Button variant="danger" onClick={() => void removeTemplate(template)}>
                      Удалить
                    </Button>
                  </div>
                </article>
              ))}
            </div>
          ) : (
            <EmptyState
              title="Шаблонов пока нет"
              description="Соберите письмо в builder и сохраните его как reusable template."
            />
          )}
        </Panel>
      </div>
    </div>
  );
}
