import { useEffect, useState } from 'react';

import { formatDateTime, formatJson, parseJsonObject } from '../../../shared/lib/format';
import {
  createMarketingTemplate,
  deleteMarketingTemplate,
  fetchMarketingCampaigns,
  fetchMarketingSubscribers,
  fetchMarketingTemplates,
  sendMarketingCampaign,
  sendMarketingMaintenanceNotice,
  updateMarketingTemplate,
} from '../api/marketing-api';
import type {
  MarketingBlock,
  MarketingBlockType,
  MarketingBuilderSchema,
  MarketingBuilderTheme,
  MarketingCampaign,
  MarketingTemplate,
} from '../types/marketing.types';

const BUILDER_VERSION = 1;

const DEFAULT_MAINTENANCE_SUBJECT = 'FlexiKanban временно недоступен';
const DEFAULT_MAINTENANCE_BODY = [
  'Здравствуйте!',
  '',
  'Сейчас FlexiKanban временно недоступен: мы проводим технические работы и уже восстанавливаем сервис.',
  '',
  'Приносим извинения за неудобства. Мы сообщим отдельно, как только работа будет полностью восстановлена.',
  '',
  'Команда FlexiKanban',
].join('\n');

const DEFAULT_THEME: MarketingBuilderTheme = {
  canvas_color: '#e9edf5',
  container_color: '#ffffff',
  container_width: 620,
  font_family: "Arial, 'Helvetica Neue', sans-serif",
};

let blockCounter = 0;

function nextBlockId(): string {
  blockCounter += 1;
  return `marketing_${Date.now()}_${blockCounter}`;
}

function escapeHtml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function replacePlaceholders(input: string, variables: Record<string, unknown>): string {
  return input.replace(/\{\{\s*([a-zA-Z0-9_]+)\s*\}\}/g, (match, key) => {
    return Object.prototype.hasOwnProperty.call(variables, key) ? String(variables[key]) : match;
  });
}

function normalizeColor(value: string, fallback: string): string {
  return value.trim() || fallback;
}

function createDefaultBlock(type: MarketingBlockType): MarketingBlock {
  const base = {
    id: nextBlockId(),
    align: 'left' as const,
    text_color: '#111827',
    background_color: 'transparent',
    font_size: 16,
    padding_top: 10,
    padding_bottom: 10,
  };

  switch (type) {
    case 'heading':
      return { ...base, type, title: 'Заголовок', font_size: 28, text: 'Новый заголовок' };
    case 'image':
      return {
        ...base,
        type,
        title: 'Картинка',
        align: 'center',
        image_url: 'https://images.unsplash.com/photo-1469474968028-56623f02e42e?auto=format&fit=crop&w=1200&q=60',
        image_alt: 'Image',
        image_width: 560,
      };
    case 'button':
      return {
        ...base,
        type,
        title: 'Кнопка',
        button_label: 'Открыть',
        button_url: 'https://example.com',
        button_bg: '#2563eb',
        button_text_color: '#ffffff',
      };
    case 'divider':
      return { ...base, type, title: 'Разделитель', divider_color: '#d1d5db', divider_width: 1 };
    case 'spacer':
      return { ...base, type, title: 'Отступ', spacer_height: 24, padding_top: 0, padding_bottom: 0 };
    case 'html':
      return {
        ...base,
        type,
        title: 'HTML блок',
        html: '<table role="presentation" width="100%"><tr><td>Кастомный HTML</td></tr></table>',
      };
    default:
      return { ...base, type: 'text', title: 'Текст', text: 'Новый текстовый блок' };
  }
}

function createStarterBuilder(): MarketingBuilderSchema {
  return {
    version: BUILDER_VERSION,
    theme: { ...DEFAULT_THEME },
    blocks: [createDefaultBlock('heading'), createDefaultBlock('text'), createDefaultBlock('button')],
  };
}

function normalizeBuilder(schema?: MarketingBuilderSchema, template?: MarketingTemplate): MarketingBuilderSchema {
  if (schema && Array.isArray(schema.blocks) && schema.blocks.length) {
    return {
      version: BUILDER_VERSION,
      theme: {
        ...DEFAULT_THEME,
        ...(schema.theme || {}),
      },
      blocks: schema.blocks.map((block) => ({
        ...createDefaultBlock(block.type || 'text'),
        ...block,
      })),
    };
  }

  if (template?.body_template) {
    return {
      version: BUILDER_VERSION,
      theme: { ...DEFAULT_THEME },
      blocks: [
        {
          ...createDefaultBlock('html'),
          title: 'HTML из шаблона',
          html: template.body_template,
        },
      ],
    };
  }

  return createStarterBuilder();
}

function renderBlock(block: MarketingBlock, variables: Record<string, unknown>): string {
  const commonStyle = [
    `text-align:${block.align}`,
    `background:${normalizeColor(block.background_color, 'transparent')}`,
    `padding-top:${block.padding_top}px`,
    `padding-bottom:${block.padding_bottom}px`,
  ].join(';');

  if (block.type === 'heading' || block.type === 'text') {
    const tag = block.type === 'heading' ? 'h2' : 'p';
    return `<${tag} style="${commonStyle};color:${normalizeColor(block.text_color, '#111827')};font-size:${block.font_size}px;margin:0;">${escapeHtml(replacePlaceholders(block.text || '', variables))}</${tag}>`;
  }
  if (block.type === 'image') {
    return `<div style="${commonStyle}"><img src="${escapeHtml(block.image_url || '')}" alt="${escapeHtml(block.image_alt || '')}" style="display:block;margin:0 auto;width:min(100%, ${block.image_width || 560}px);" /></div>`;
  }
  if (block.type === 'button') {
    return `<div style="${commonStyle}"><a href="${escapeHtml(block.button_url || '')}" style="display:inline-block;padding:12px 18px;border-radius:999px;background:${normalizeColor(block.button_bg || '', '#2563eb')};color:${normalizeColor(block.button_text_color || '', '#ffffff')};text-decoration:none;font-weight:700;">${escapeHtml(replacePlaceholders(block.button_label || '', variables))}</a></div>`;
  }
  if (block.type === 'divider') {
    return `<div style="${commonStyle}"><hr style="border:none;border-top:${block.divider_width || 1}px solid ${normalizeColor(block.divider_color || '', '#d1d5db')};margin:0;" /></div>`;
  }
  if (block.type === 'spacer') {
    return `<div style="height:${block.spacer_height || 24}px"></div>`;
  }
  if (block.type === 'html') {
    return `<div style="${commonStyle}">${replacePlaceholders(block.html || '', variables)}</div>`;
  }
  return '';
}

function renderBuilderHtml(builder: MarketingBuilderSchema, variables: Record<string, unknown>): string {
  const blocksHtml = builder.blocks.map((block) => renderBlock(block, variables)).join('');
  return `<!doctype html><html><body style="margin:0;background:${builder.theme.canvas_color};font-family:${builder.theme.font_family};padding:24px;"><div style="max-width:${builder.theme.container_width}px;margin:0 auto;background:${builder.theme.container_color};border-radius:24px;padding:24px;">${blocksHtml}</div></body></html>`;
}

function buildPreviewVariables(content: string, variablesRaw: string): Record<string, unknown> {
  return {
    content: content || 'Preview content',
    user_name: 'Алексей',
    project_name: 'FlexiKanban',
    ...parseJsonObject(variablesRaw || '{}'),
  };
}

/**
 * Own the marketing template builder, preview and send flow within one page boundary.
 */
export function useMarketingPage() {
  const [templates, setTemplates] = useState<MarketingTemplate[]>([]);
  const [editingTemplateId, setEditingTemplateId] = useState('');
  const [selectedBlockId, setSelectedBlockId] = useState('');
  const [builder, setBuilder] = useState<MarketingBuilderSchema>(createStarterBuilder());
  const [templateForm, setTemplateForm] = useState({
    slug: '',
    name: '',
    subjectTemplate: '',
  });
  const [sendForm, setSendForm] = useState({
    templateId: '',
    content: '',
    variablesRaw: '{\n  "user_name": "Алексей"\n}',
    subject: '',
    body: '',
    useBuilderOnce: false,
  });
  const [previewHtml, setPreviewHtml] = useState(renderBuilderHtml(createStarterBuilder(), { content: 'Preview content' }));
  const [maintenanceForm, setMaintenanceForm] = useState({
    manualRecipients: '',
    useMarketingSubscribers: false,
    subject: DEFAULT_MAINTENANCE_SUBJECT,
    body: DEFAULT_MAINTENANCE_BODY,
  });
  const [status, setStatus] = useState('Загрузка marketing builder...');
  const [subscribersOutput, setSubscribersOutput] = useState('Подписчики будут показаны здесь.');
  const [campaignsOutput, setCampaignsOutput] = useState('История кампаний будет показана здесь.');
  const [maintenanceOutput, setMaintenanceOutput] = useState('Результат аварийной отправки будет показан здесь.');

  async function loadTemplates() {
    const payload = await fetchMarketingTemplates();
    const nextTemplates = (payload.templates || []).slice().sort((left, right) => left.slug.localeCompare(right.slug));
    setTemplates(nextTemplates);
  }

  useEffect(() => {
    void (async () => {
      setStatus('Загрузка marketing builder...');
      try {
        await loadTemplates();
        setStatus('Marketing templates загружены.');
      } catch (error) {
        setStatus(error instanceof Error ? error.message : 'Не удалось загрузить marketing templates.');
      }
    })();
  }, []);

  useEffect(() => {
    try {
      setPreviewHtml(renderBuilderHtml(builder, buildPreviewVariables(sendForm.content, sendForm.variablesRaw)));
    } catch {
      setPreviewHtml(renderBuilderHtml(builder, { content: sendForm.content || 'Preview content' }));
    }
  }, [builder, sendForm.content, sendForm.variablesRaw]);

  function resetTemplateEditor() {
    const starter = createStarterBuilder();
    setEditingTemplateId('');
    setTemplateForm({ slug: '', name: '', subjectTemplate: '' });
    setBuilder(starter);
    setSelectedBlockId(starter.blocks[0]?.id || '');
    setSendForm((current) => ({ ...current, templateId: '' }));
  }

  function addBlock(type: MarketingBlockType) {
    const nextBlock = createDefaultBlock(type);
    setBuilder((current) => ({
      ...current,
      blocks: [...current.blocks, nextBlock],
    }));
    setSelectedBlockId(nextBlock.id);
  }

  function moveBlock(blockId: string, direction: number) {
    setBuilder((current) => {
      const index = current.blocks.findIndex((item) => item.id === blockId);
      if (index < 0) {
        return current;
      }
      const nextIndex = index + direction;
      if (nextIndex < 0 || nextIndex >= current.blocks.length) {
        return current;
      }
      const blocks = current.blocks.slice();
      const [item] = blocks.splice(index, 1);
      blocks.splice(nextIndex, 0, item);
      return { ...current, blocks };
    });
  }

  function removeBlock(blockId: string) {
    const blocks = builder.blocks.filter((item) => item.id !== blockId);
    const normalizedBlocks = blocks.length ? blocks : [createDefaultBlock('text')];
    setBuilder((current) => ({
      ...current,
      blocks: normalizedBlocks,
    }));
    setSelectedBlockId(normalizedBlocks[0]?.id || '');
  }

  function updateSelectedBlock(patch: Partial<MarketingBlock>) {
    setBuilder((current) => ({
      ...current,
      blocks: current.blocks.map((block) => (block.id === selectedBlockId ? { ...block, ...patch } : block)),
    }));
  }

  function updateTheme(patch: Partial<MarketingBuilderTheme>) {
    setBuilder((current) => ({
      ...current,
      theme: {
        ...current.theme,
        ...patch,
      },
    }));
  }

  async function saveTemplate() {
    if (!templateForm.slug.trim() || !templateForm.name.trim() || !templateForm.subjectTemplate.trim()) {
      setStatus('Заполните slug, name и subject template.');
      return;
    }

    const payload = {
      slug: templateForm.slug.trim(),
      name: templateForm.name.trim(),
      subject_template: templateForm.subjectTemplate.trim(),
      body_template: renderBuilderHtml(builder, {}),
      builder_schema: builder,
    };

    setStatus(editingTemplateId ? 'Обновление шаблона...' : 'Создание шаблона...');
    try {
      if (editingTemplateId) {
        await updateMarketingTemplate(editingTemplateId, payload);
      } else {
        await createMarketingTemplate(payload);
      }
      await loadTemplates();
      resetTemplateEditor();
      setStatus('Шаблон сохранён.');
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось сохранить шаблон.');
    }
  }

  function editTemplate(template: MarketingTemplate) {
    setEditingTemplateId(template.id);
    setTemplateForm({
      slug: template.slug,
      name: template.name,
      subjectTemplate: template.subject_template,
    });
    const normalizedBuilder = normalizeBuilder(template.builder_schema, template);
    setBuilder(normalizedBuilder);
    setSelectedBlockId(normalizedBuilder.blocks[0]?.id || '');
    setSendForm((current) => ({ ...current, templateId: template.id }));
  }

  async function removeTemplate(template: MarketingTemplate) {
    if (!window.confirm(`Удалить шаблон ${template.name}?`)) {
      return;
    }

    setStatus(`Удаление ${template.name}...`);
    try {
      await deleteMarketingTemplate(template.id);
      await loadTemplates();
      setStatus('Шаблон удалён.');
      if (editingTemplateId === template.id) {
        resetTemplateEditor();
      }
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось удалить шаблон.');
    }
  }

  async function loadSubscribers() {
    setStatus('Загрузка подписчиков...');
    try {
      const payload = await fetchMarketingSubscribers();
      setSubscribersOutput(formatJson(payload));
      setStatus(`Подписчиков: ${payload.total}.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось загрузить подписчиков.');
    }
  }

  async function loadCampaigns() {
    setStatus('Загрузка кампаний...');
    try {
      const payload = await fetchMarketingCampaigns();
      const normalizedCampaigns = (payload.campaigns || []).map((campaign: MarketingCampaign) => ({
        ...campaign,
        created_at: formatDateTime(campaign.created_at),
      }));
      setCampaignsOutput(formatJson(normalizedCampaigns));
      setStatus(`Кампаний: ${payload.total}.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось загрузить кампании.');
    }
  }

  async function submitSend() {
    setStatus('Отправка кампании...');
    try {
      const variables = parseJsonObject(sendForm.variablesRaw);
      const payload: Record<string, unknown> = {
        content: sendForm.content,
        variables,
      };

      if (sendForm.useBuilderOnce) {
        payload.subject = sendForm.subject || templateForm.subjectTemplate;
        payload.body = renderBuilderHtml(builder, {});
      } else if (sendForm.templateId) {
        payload.template_id = sendForm.templateId;
      } else {
        payload.subject = sendForm.subject;
        payload.body = sendForm.body;
      }

      const response = await sendMarketingCampaign(payload);
      setCampaignsOutput(formatJson(response));
      setStatus('Кампания отправлена.');
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось отправить кампанию.');
    }
  }

  async function submitMaintenanceSend() {
    setStatus('Отправка аварийного письма...');
    try {
      const response = await sendMarketingMaintenanceNotice({
        manual_recipients: maintenanceForm.manualRecipients,
        use_marketing_subscribers: maintenanceForm.useMarketingSubscribers,
        subject: maintenanceForm.subject,
        body: maintenanceForm.body,
      });
      setMaintenanceOutput(formatJson(response));

      const responseRecord = response as Record<string, unknown>;
      const sendResult =
        responseRecord.send_result && typeof responseRecord.send_result === 'object'
          ? (responseRecord.send_result as Record<string, unknown>)
          : responseRecord;
      const sentCount = Number(sendResult.sent_count ?? responseRecord.sent_count ?? 0);
      const failedCount = Number(sendResult.failed_count ?? responseRecord.failed_count ?? 0);

      if (failedCount > 0 && sentCount > 0) {
        setStatus(`Аварийное письмо отправлено частично: ${sentCount}, ошибок: ${failedCount}.`);
      } else if (sentCount > 0) {
        setStatus(`Аварийное письмо отправлено: ${sentCount}.`);
      } else {
        setStatus('Аварийная рассылка завершилась без успешных отправок.');
      }
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось отправить аварийное письмо.');
    }
  }

  const selectedBlock = builder.blocks.find((item) => item.id === selectedBlockId) || builder.blocks[0];

  return {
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
    submitSave: saveTemplate,
    templateForm,
    templates,
    updateSelectedBlock,
    updateTheme,
  };
}
