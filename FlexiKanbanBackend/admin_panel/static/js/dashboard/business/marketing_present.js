import {
  createMarketingTemplate,
  deleteMarketingTemplate,
  fetchMarketingCampaigns,
  fetchMarketingSubscribers,
  fetchMarketingTemplates,
  sendMarketingCampaign,
  updateMarketingTemplate,
} from '../api/marketing_api.js';
import { createMarketingView } from '../view/marketing_view.js';

const BUILDER_VERSION = 1;

const DEFAULT_THEME = {
  canvas_color: '#e9edf5',
  container_color: '#ffffff',
  container_width: 620,
  font_family: "Arial, 'Helvetica Neue', sans-serif",
};

let blockCounter = 0;

function normalizeSlug(value) {
  return String(value || '')
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9_-]+/g, '-')
    .replace(/^-+|-+$/g, '');
}

function nextBlockId() {
  blockCounter += 1;
  return `mk_${Date.now()}_${blockCounter}`;
}

function clampNumber(value, min, max, fallback) {
  const parsed = Number(value);
  if (Number.isNaN(parsed)) {
    return fallback;
  }
  return Math.max(min, Math.min(max, parsed));
}

function normalizeAlign(value) {
  const candidate = String(value || '').trim().toLowerCase();
  if (candidate === 'center' || candidate === 'right') {
    return candidate;
  }
  return 'left';
}

function normalizeColor(value, fallback) {
  const candidate = String(value || '').trim();
  if (!candidate) {
    return fallback;
  }
  if (/^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/.test(candidate)) {
    return candidate;
  }
  if (/^[a-zA-Z]+$/.test(candidate)) {
    return candidate;
  }
  if (candidate.toLowerCase() === 'transparent') {
    return 'transparent';
  }
  return fallback;
}

function escapeHtml(value) {
  return String(value || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function escapeAttr(value) {
  return escapeHtml(value).replace(/`/g, '&#96;');
}

function safeUrl(value) {
  const candidate = String(value || '').trim();
  if (!candidate) {
    return '';
  }
  if (candidate.startsWith('http://') || candidate.startsWith('https://') || candidate.startsWith('{{')) {
    return candidate;
  }
  return '';
}

function replacePlaceholders(input, variables) {
  return String(input || '').replace(/\{\{\s*([a-zA-Z0-9_]+)\s*\}\}/g, (match, key) => {
    if (!variables || !Object.prototype.hasOwnProperty.call(variables, key)) {
      return match;
    }
    return String(variables[key]);
  });
}

function createDefaultBlock(type) {
  const id = nextBlockId();
  if (type === 'heading') {
    return {
      id,
      type: 'heading',
      title: 'Заголовок',
      align: 'left',
      text_color: '#111827',
      background_color: 'transparent',
      font_size: 28,
      padding_top: 18,
      padding_bottom: 8,
      text: 'Новый заголовок',
    };
  }
  if (type === 'image') {
    return {
      id,
      type: 'image',
      title: 'Картинка',
      align: 'center',
      text_color: '#111827',
      background_color: 'transparent',
      font_size: 16,
      padding_top: 10,
      padding_bottom: 10,
      image_url: 'https://images.unsplash.com/photo-1469474968028-56623f02e42e?auto=format&fit=crop&w=1200&q=60',
      image_alt: 'Изображение',
      image_width: 560,
    };
  }
  if (type === 'button') {
    return {
      id,
      type: 'button',
      title: 'Кнопка',
      align: 'left',
      text_color: '#111827',
      background_color: 'transparent',
      font_size: 16,
      padding_top: 14,
      padding_bottom: 14,
      button_label: 'Открыть',
      button_url: 'https://example.com',
      button_bg: '#2563eb',
      button_text_color: '#ffffff',
    };
  }
  if (type === 'divider') {
    return {
      id,
      type: 'divider',
      title: 'Разделитель',
      align: 'left',
      text_color: '#111827',
      background_color: 'transparent',
      font_size: 16,
      padding_top: 14,
      padding_bottom: 14,
      divider_color: '#d1d5db',
      divider_width: 1,
    };
  }
  if (type === 'spacer') {
    return {
      id,
      type: 'spacer',
      title: 'Отступ',
      align: 'left',
      text_color: '#111827',
      background_color: 'transparent',
      font_size: 16,
      padding_top: 0,
      padding_bottom: 0,
      spacer_height: 24,
    };
  }
  if (type === 'html') {
    return {
      id,
      type: 'html',
      title: 'HTML блок',
      align: 'left',
      text_color: '#111827',
      background_color: 'transparent',
      font_size: 16,
      padding_top: 10,
      padding_bottom: 10,
      html: '<table role="presentation" width="100%" cellspacing="0" cellpadding="0"><tr><td style="font-size:14px;color:#111827;">Кастомный HTML блок</td></tr></table>',
    };
  }
  return {
    id,
    type: 'text',
    title: 'Текст',
    align: 'left',
    text_color: '#111827',
    background_color: 'transparent',
    font_size: 16,
    padding_top: 10,
    padding_bottom: 10,
    text: 'Новый текстовый блок',
  };
}

function normalizeBlock(raw) {
  const candidate = raw || {};
  const base = createDefaultBlock(candidate.type);
  return {
    ...base,
    id: String(candidate.id || base.id),
    type: String(candidate.type || base.type),
    title: String(candidate.title || base.title),
    align: normalizeAlign(candidate.align),
    text_color: normalizeColor(candidate.text_color, base.text_color),
    background_color: normalizeColor(candidate.background_color, base.background_color),
    font_size: clampNumber(candidate.font_size, 10, 72, base.font_size),
    padding_top: clampNumber(candidate.padding_top, 0, 120, base.padding_top),
    padding_bottom: clampNumber(candidate.padding_bottom, 0, 120, base.padding_bottom),
    text: String(candidate.text ?? base.text ?? ''),
    html: String(candidate.html ?? base.html ?? ''),
    image_url: String(candidate.image_url ?? base.image_url ?? ''),
    image_alt: String(candidate.image_alt ?? base.image_alt ?? ''),
    image_width: clampNumber(candidate.image_width, 40, 1000, base.image_width || 560),
    button_label: String(candidate.button_label ?? base.button_label ?? ''),
    button_url: String(candidate.button_url ?? base.button_url ?? ''),
    button_bg: normalizeColor(candidate.button_bg, base.button_bg || '#2563eb'),
    button_text_color: normalizeColor(candidate.button_text_color, base.button_text_color || '#ffffff'),
    divider_color: normalizeColor(candidate.divider_color, base.divider_color || '#d1d5db'),
    divider_width: clampNumber(candidate.divider_width, 1, 12, base.divider_width || 1),
    spacer_height: clampNumber(candidate.spacer_height, 4, 200, base.spacer_height || 24),
  };
}

function normalizeTheme(raw) {
  const source = raw || {};
  return {
    canvas_color: normalizeColor(source.canvas_color, DEFAULT_THEME.canvas_color),
    container_color: normalizeColor(source.container_color, DEFAULT_THEME.container_color),
    container_width: clampNumber(source.container_width, 320, 1000, DEFAULT_THEME.container_width),
    font_family: String(source.font_family || DEFAULT_THEME.font_family),
  };
}

function createStarterBuilder() {
  return {
    version: BUILDER_VERSION,
    theme: { ...DEFAULT_THEME },
    blocks: [
      createDefaultBlock('heading'),
      createDefaultBlock('text'),
      createDefaultBlock('button'),
    ],
  };
}

function normalizeBuilderSchema(raw) {
  if (!raw || typeof raw !== 'object') {
    return createStarterBuilder();
  }
  const blocksRaw = Array.isArray(raw.blocks) ? raw.blocks : [];
  const blocks = blocksRaw.map((item) => normalizeBlock(item));
  return {
    version: BUILDER_VERSION,
    theme: normalizeTheme(raw.theme),
    blocks: blocks.length > 0 ? blocks : createStarterBuilder().blocks,
  };
}

function buildFallbackBuilderFromTemplate(template) {
  const subject = String(template?.subject_template || '').trim();
  const body = String(template?.body_template || '').trim();
  const starter = createStarterBuilder();
  starter.blocks = [
    {
      ...createDefaultBlock('html'),
      title: 'HTML из существующего шаблона',
      html: body || '<p>Пустой шаблон</p>',
    },
  ];
  if (!subject) {
    return starter;
  }
  return starter;
}

function previewVariablesFromRaw(content, variablesRaw) {
  const context = {
    content: content || 'Пример контента',
    user_name: 'Алексей',
    project_name: 'FlexiKanban',
  };

  const raw = String(variablesRaw || '').trim();
  if (!raw) {
    return context;
  }

  try {
    const parsed = JSON.parse(raw);
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
      Object.entries(parsed).forEach(([key, value]) => {
        if (key) {
          context[key] = String(value);
        }
      });
    }
  } catch (_) {
    // Ignore preview-only parse errors.
  }

  return context;
}

function parseVariablesOrThrow(raw) {
  const value = String(raw || '').trim();
  if (!value) {
    return {};
  }

  let parsed;
  try {
    parsed = JSON.parse(value);
  } catch (error) {
    throw new Error('Поле переменных должно быть валидным JSON-объектом');
  }

  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    throw new Error('Поле переменных должно быть JSON-объектом вида {"key":"value"}');
  }

  const normalized = {};
  Object.entries(parsed).forEach(([key, val]) => {
    const safeKey = String(key || '').trim();
    if (!safeKey) {
      return;
    }
    normalized[safeKey] = String(val ?? '');
  });

  return normalized;
}

function renderHeadingOrText(block, type, previewContext) {
  const rawText = replacePlaceholders(block.text || '', previewContext);
  const content = escapeHtml(rawText).replace(/\n/g, '<br>');
  const fontWeight = type === 'heading' ? 700 : 400;
  const fontSize = type === 'heading' ? clampNumber(block.font_size, 14, 60, 28) : clampNumber(block.font_size, 10, 40, 16);
  return `<div style="color:${escapeAttr(block.text_color)};font-size:${fontSize}px;line-height:1.45;font-weight:${fontWeight};text-align:${escapeAttr(block.align)};">${content}</div>`;
}

function renderImageBlock(block, previewContext) {
  const url = replacePlaceholders(safeUrl(block.image_url), previewContext);
  const alt = replacePlaceholders(block.image_alt || '', previewContext);
  if (!url) {
    return '<div style="font-size:13px;color:#9ca3af;">URL картинки не задан</div>';
  }
  const width = clampNumber(block.image_width, 40, 1000, 560);
  return `<div style="text-align:${escapeAttr(block.align)};"><img src="${escapeAttr(url)}" alt="${escapeAttr(alt)}" style="max-width:100%;width:${width}px;height:auto;border:0;display:inline-block;border-radius:8px;" /></div>`;
}

function renderButtonBlock(block, previewContext) {
  const label = replacePlaceholders(block.button_label || '', previewContext) || 'Открыть';
  const url = replacePlaceholders(safeUrl(block.button_url), previewContext) || '#';
  return `
    <div style="text-align:${escapeAttr(block.align)};">
      <a href="${escapeAttr(url)}" style="display:inline-block;background:${escapeAttr(block.button_bg)};color:${escapeAttr(block.button_text_color)};text-decoration:none;padding:11px 18px;border-radius:8px;font-size:14px;font-weight:600;">
        ${escapeHtml(label)}
      </a>
    </div>
  `;
}

function renderDividerBlock(block) {
  const width = clampNumber(block.divider_width, 1, 12, 1);
  return `<div style="border-top:${width}px solid ${escapeAttr(block.divider_color)};"></div>`;
}

function renderSpacerBlock(block) {
  const height = clampNumber(block.spacer_height, 4, 200, 24);
  return `<div style="height:${height}px;line-height:${height}px;font-size:1px;">&nbsp;</div>`;
}

function renderHtmlBlock(block, previewContext) {
  return replacePlaceholders(block.html || '', previewContext);
}

function renderBlock(block, previewContext) {
  let inner = '';
  const blockType = String(block.type || 'text');

  if (blockType === 'heading' || blockType === 'text') {
    inner = renderHeadingOrText(block, blockType, previewContext);
  } else if (blockType === 'image') {
    inner = renderImageBlock(block, previewContext);
  } else if (blockType === 'button') {
    inner = renderButtonBlock(block, previewContext);
  } else if (blockType === 'divider') {
    inner = renderDividerBlock(block);
  } else if (blockType === 'spacer') {
    inner = renderSpacerBlock(block);
  } else if (blockType === 'html') {
    inner = renderHtmlBlock(block, previewContext);
  } else {
    inner = renderHeadingOrText(block, 'text', previewContext);
  }

  return `
    <tr>
      <td style="padding:${clampNumber(block.padding_top, 0, 120, 10)}px 24px ${clampNumber(block.padding_bottom, 0, 120, 10)}px;background:${escapeAttr(block.background_color)};">
        ${inner}
      </td>
    </tr>
  `;
}

function renderBodyHtml(builder, previewContext = null) {
  const theme = normalizeTheme(builder?.theme);
  const blocks = Array.isArray(builder?.blocks) ? builder.blocks.map((item) => normalizeBlock(item)) : [];
  const rows = blocks.map((block) => renderBlock(block, previewContext)).join('');

  return `
    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="border-collapse:collapse;background:${escapeAttr(theme.canvas_color)};margin:0;padding:24px 0;">
      <tr>
        <td align="center" style="padding:0 12px;">
          <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="border-collapse:collapse;max-width:${theme.container_width}px;background:${escapeAttr(theme.container_color)};font-family:${escapeAttr(theme.font_family)};border-radius:12px;overflow:hidden;">
            ${rows}
          </table>
        </td>
      </tr>
    </table>
  `.trim();
}

function renderPreviewHtml(builder, previewContext) {
  const body = renderBodyHtml(builder, previewContext);
  return `
    <!doctype html>
    <html lang="ru">
      <head>
        <meta charset="utf-8" />
        <meta name="viewport" content="width=device-width,initial-scale=1" />
        <style>
          html, body { margin: 0; padding: 0; background: #0f172a; }
        </style>
      </head>
      <body>
        ${body}
      </body>
    </html>
  `;
}

function cloneBuilderSchema(builder) {
  return {
    version: BUILDER_VERSION,
    theme: { ...builder.theme },
    blocks: builder.blocks.map((block) => ({ ...block })),
  };
}

export function initMarketingPresenter() {
  const view = createMarketingView();
  if (!view) {
    return null;
  }

  const state = {
    templates: [],
    editingTemplateId: null,
    builder: createStarterBuilder(),
    selectedBlockId: null,
  };

  function findTemplateById(id) {
    return state.templates.find((item) => String(item.id) === String(id));
  }

  function getSelectedBlock() {
    return state.builder.blocks.find((item) => String(item.id) === String(state.selectedBlockId || '')) || null;
  }

  function setSelectedBlock(blockId) {
    state.selectedBlockId = blockId ? String(blockId) : null;
  }

  function refreshBlockEditor() {
    const block = getSelectedBlock();
    if (!block) {
      view.hideBlockEditor();
      return;
    }
    view.showBlockEditor(block, block.type);
  }

  function renderPreview() {
    const contextRaw = view.readPreviewContext();
    const previewContext = previewVariablesFromRaw(contextRaw.content, contextRaw.variables_raw);
    view.setPreviewHtml(renderPreviewHtml(state.builder, previewContext));
  }

  function renderBuilderBlocks() {
    view.renderBuilderBlocks(state.builder.blocks, state.selectedBlockId, {
      select: (blockId) => {
        setSelectedBlock(blockId);
        refreshBlockEditor();
      },
      move: (blockId, shift) => {
        const index = state.builder.blocks.findIndex((item) => String(item.id) === String(blockId));
        if (index < 0) {
          return;
        }
        const target = index + shift;
        if (target < 0 || target >= state.builder.blocks.length) {
          return;
        }
        const list = state.builder.blocks.slice();
        const [block] = list.splice(index, 1);
        list.splice(target, 0, block);
        state.builder.blocks = list;
        renderBuilderBlocks();
        renderPreview();
      },
      remove: (blockId) => {
        state.builder.blocks = state.builder.blocks.filter((item) => String(item.id) !== String(blockId));
        if (String(state.selectedBlockId || '') === String(blockId)) {
          const first = state.builder.blocks[0] || null;
          setSelectedBlock(first ? first.id : null);
        }
        renderBuilderBlocks();
        refreshBlockEditor();
        renderPreview();
      },
    });
  }

  function syncThemeFromView() {
    const nextTheme = normalizeTheme(view.readBuilderTheme());
    state.builder.theme = nextTheme;
    renderPreview();
  }

  function syncSelectedBlockFromEditor() {
    const current = getSelectedBlock();
    if (!current) {
      return;
    }

    const values = view.readBlockEditorValues();
    const merged = normalizeBlock({
      ...current,
      ...values,
      id: current.id,
      type: current.type,
    });

    state.builder.blocks = state.builder.blocks.map((item) => (String(item.id) === String(current.id) ? merged : item));
    renderBuilderBlocks();
    refreshBlockEditor();
    renderPreview();
  }

  function resetBuilderToStarter() {
    state.builder = createStarterBuilder();
    setSelectedBlock(state.builder.blocks[0]?.id || null);
    view.setBuilderTheme(state.builder.theme);
    renderBuilderBlocks();
    refreshBlockEditor();
    renderPreview();
  }

  function applyBuilder(builderSchema) {
    state.builder = normalizeBuilderSchema(builderSchema);
    setSelectedBlock(state.builder.blocks[0]?.id || null);
    view.setBuilderTheme(state.builder.theme);
    renderBuilderBlocks();
    refreshBlockEditor();
    renderPreview();
  }

  function setEditingTemplate(template) {
    if (!template) {
      state.editingTemplateId = null;
      view.setTemplateEditing(null);
      renderTemplates();
      return;
    }

    state.editingTemplateId = template.id;
    view.setTemplateEditing(template);

    if (template.builder_schema && typeof template.builder_schema === 'object') {
      applyBuilder(template.builder_schema);
    } else {
      applyBuilder(buildFallbackBuilderFromTemplate(template));
    }

    renderTemplates();
  }

  function renderTemplates() {
    view.renderTemplateCards(state.templates, state.editingTemplateId, {
      edit: (template) => {
        setEditingTemplate(template);
        view.setStatus(`Редактирование шаблона: ${template.name || template.slug || template.id}`, 'message');
      },
      use: (template) => {
        view.setSendMode(false);
        view.setSendTemplate(template.id || '');
        view.setStatus(`Шаблон выбран для отправки: ${template.name || template.slug || template.id}`, 'message');
      },
      delete: async (template) => {
        const answer = window.confirm(`Удалить шаблон «${template.name || template.slug || template.id}»?`);
        if (!answer) {
          return;
        }

        view.setBusy(true);
        view.setStatus('Удаление шаблона...', 'warning');
        try {
          await deleteMarketingTemplate(template.id);
          if (String(state.editingTemplateId || '') === String(template.id || '')) {
            state.editingTemplateId = null;
            view.setTemplateEditing(null);
            resetBuilderToStarter();
          }
          await loadTemplates();
          view.setStatus('Шаблон удалён', 'message');
        } catch (error) {
          view.setStatus(error?.message || 'Не удалось удалить шаблон', 'error');
          view.setBusy(false);
        }
      },
    });
  }

  async function loadTemplates() {
    view.setBusy(true);
    view.setStatus('Загрузка шаблонов...', 'message');
    try {
      const payload = await fetchMarketingTemplates();
      state.templates = Array.isArray(payload?.templates) ? payload.templates : [];
      view.setTemplateOptions(state.templates);
      renderTemplates();
      view.setStatus(`Шаблонов: ${state.templates.length}`, 'muted');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось загрузить шаблоны', 'error');
    } finally {
      view.setBusy(false);
    }
  }

  async function saveTemplate() {
    const form = view.readTemplatePayload();
    const slug = normalizeSlug(form.slug);
    const name = String(form.name || '').trim();
    const subjectTemplate = String(form.subject_template || '').trim();

    if (!slug || !name || !subjectTemplate) {
      view.setStatus('Заполните slug, название и subject шаблона', 'error');
      return;
    }
    if (!Array.isArray(state.builder.blocks) || state.builder.blocks.length === 0) {
      view.setStatus('Добавьте минимум один блок в конструктор', 'error');
      return;
    }

    const builderSchema = cloneBuilderSchema(state.builder);
    const bodyTemplate = renderBodyHtml(builderSchema);

    const payload = {
      slug,
      name,
      subject_template: subjectTemplate,
      body_template: bodyTemplate,
      builder_schema: builderSchema,
    };

    view.setBusy(true);
    view.setStatus('Сохранение шаблона...', 'message');
    try {
      if (form.id) {
        await updateMarketingTemplate(form.id, payload);
        view.setStatus('Шаблон обновлён', 'message');
      } else {
        await createMarketingTemplate(payload);
        view.setStatus('Шаблон создан', 'message');
      }
      state.editingTemplateId = null;
      view.setTemplateEditing(null);
      await loadTemplates();
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось сохранить шаблон', 'error');
      view.setBusy(false);
    }
  }

  async function loadSubscribers() {
    view.setBusy(true);
    view.setStatus('Загрузка подписчиков...', 'message');
    try {
      const payload = await fetchMarketingSubscribers();
      view.setSubscribersOutput(JSON.stringify(payload, null, 2));
      view.setStatus(`Подписчиков: ${Number(payload?.total || 0)}`, 'muted');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось загрузить подписчиков', 'error');
    } finally {
      view.setBusy(false);
    }
  }

  async function loadCampaigns() {
    view.setBusy(true);
    view.setStatus('Загрузка истории кампаний...', 'message');
    try {
      const payload = await fetchMarketingCampaigns();
      view.setCampaignsOutput(JSON.stringify(payload, null, 2));
      view.setStatus(`Кампаний: ${Number(payload?.total || 0)}`, 'muted');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось загрузить историю кампаний', 'error');
    } finally {
      view.setBusy(false);
    }
  }

  async function sendCampaign() {
    const form = view.readSendPayload();

    let variables;
    try {
      variables = parseVariablesOrThrow(form.variables_raw);
    } catch (error) {
      view.setStatus(error?.message || 'Ошибка в поле переменных', 'error');
      return;
    }

    const payload = {
      content: form.content,
      variables,
    };

    if (form.use_builder_once) {
      const templateForm = view.readTemplatePayload();
      const subject = String(templateForm.subject_template || '').trim();
      if (!subject) {
        view.setStatus('Для одноразовой отправки из конструктора заполните поле «Шаблон темы»', 'error');
        return;
      }
      if (!state.builder.blocks.length) {
        view.setStatus('Конструктор пуст. Добавьте минимум один блок', 'error');
        return;
      }
      payload.subject = subject;
      payload.body = renderBodyHtml(state.builder);
    } else if (form.template_id) {
      const template = findTemplateById(form.template_id);
      if (!template) {
        view.setStatus('Выбранный шаблон не найден', 'error');
        return;
      }
      payload.template_id = form.template_id;
    } else {
      if (!form.subject || !form.body) {
        view.setStatus('Для отправки без шаблона заполните custom subject и custom body', 'error');
        return;
      }
      payload.subject = form.subject;
      payload.body = form.body;
    }

    view.setBusy(true);
    view.setStatus('Отправка рассылки...', 'warning');
    try {
      const result = await sendMarketingCampaign(payload);
      view.setCampaignsOutput(JSON.stringify(result, null, 2));
      view.setStatus('Рассылка выполнена', 'message');
      await loadCampaigns();
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось отправить рассылку', 'error');
      view.setBusy(false);
    }
  }

  function addBuilderBlock() {
    const type = view.getBuilderAddType() || 'text';
    const block = createDefaultBlock(type);
    state.builder.blocks = [...state.builder.blocks, block];
    setSelectedBlock(block.id);
    renderBuilderBlocks();
    refreshBlockEditor();
    renderPreview();
  }

  function clearBuilder() {
    const answer = window.confirm('Очистить конструктор и вернуть стартовый шаблон?');
    if (!answer) {
      return;
    }
    resetBuilderToStarter();
    view.setStatus('Конструктор сброшен', 'muted');
  }

  function cancelTemplateEditing() {
    state.editingTemplateId = null;
    view.setTemplateEditing(null);
    resetBuilderToStarter();
    renderTemplates();
    view.setStatus('Редактирование шаблона отменено', 'muted');
  }

  view.bindTemplateSubmit(saveTemplate);
  view.bindTemplateCancel(cancelTemplateEditing);
  view.bindTemplateRefresh(loadTemplates);

  view.bindSendSubmit(sendCampaign);
  view.bindLoadSubscribers(loadSubscribers);
  view.bindLoadCampaigns(loadCampaigns);

  view.bindBuilderAdd(addBuilderBlock);
  view.bindBuilderReset(clearBuilder);
  view.bindBlockEditorInput(syncSelectedBlockFromEditor);
  view.bindThemeInput(syncThemeFromView);
  view.bindSendModeChange(() => {
    view.setSendMode(view.readSendPayload().use_builder_once);
  });
  view.bindPreviewContextInput(renderPreview);

  view.setSendMode(false);
  view.setSubscribersOutput('Подписчики будут показаны здесь.');
  view.setCampaignsOutput('История кампаний будет показана здесь.');

  resetBuilderToStarter();
  loadTemplates();

  return {
    loadTemplates,
    loadSubscribers,
    loadCampaigns,
  };
}
