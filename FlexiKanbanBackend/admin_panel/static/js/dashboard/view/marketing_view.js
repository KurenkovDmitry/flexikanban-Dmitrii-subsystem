export function createMarketingView() {
  const templateForm = document.getElementById('marketing-template-form');
  const templateId = document.getElementById('marketing-template-id');
  const templateSlug = document.getElementById('marketing-template-slug');
  const templateName = document.getElementById('marketing-template-name');
  const templateSubject = document.getElementById('marketing-template-subject');
  const templateSave = document.getElementById('marketing-template-save');
  const templateCancel = document.getElementById('marketing-template-cancel');
  const templateRefresh = document.getElementById('marketing-template-refresh');

  const builderAddType = document.getElementById('marketing-builder-add-type');
  const builderAdd = document.getElementById('marketing-builder-add');
  const builderReset = document.getElementById('marketing-builder-reset');
  const builderBlocks = document.getElementById('marketing-builder-blocks');
  const builderBlockForm = document.getElementById('marketing-builder-block-form');
  const builderBlockEmpty = document.getElementById('marketing-builder-block-empty');
  const builderPreview = document.getElementById('marketing-builder-preview');

  const blockType = document.getElementById('marketing-builder-field-type');
  const blockAlign = document.getElementById('marketing-builder-field-align');
  const blockTextColor = document.getElementById('marketing-builder-field-text-color');
  const blockBgColor = document.getElementById('marketing-builder-field-bg-color');
  const blockFontSize = document.getElementById('marketing-builder-field-font-size');
  const blockPaddingTop = document.getElementById('marketing-builder-field-padding-top');
  const blockPaddingBottom = document.getElementById('marketing-builder-field-padding-bottom');
  const blockText = document.getElementById('marketing-builder-field-text');
  const blockHtml = document.getElementById('marketing-builder-field-html');
  const blockImageUrl = document.getElementById('marketing-builder-field-image-url');
  const blockImageAlt = document.getElementById('marketing-builder-field-image-alt');
  const blockImageWidth = document.getElementById('marketing-builder-field-image-width');
  const blockButtonLabel = document.getElementById('marketing-builder-field-button-label');
  const blockButtonUrl = document.getElementById('marketing-builder-field-button-url');
  const blockButtonBg = document.getElementById('marketing-builder-field-button-bg');
  const blockButtonColor = document.getElementById('marketing-builder-field-button-color');
  const blockDividerColor = document.getElementById('marketing-builder-field-divider-color');
  const blockDividerWidth = document.getElementById('marketing-builder-field-divider-width');
  const blockSpacerHeight = document.getElementById('marketing-builder-field-spacer-height');

  const groupType = blockType?.closest('label') || null;
  const groupAlign = blockAlign?.closest('label') || null;
  const groupTextColor = blockTextColor?.closest('label') || null;
  const groupBgColor = blockBgColor?.closest('label') || null;
  const groupFontSize = blockFontSize?.closest('label') || null;
  const groupPaddingTop = blockPaddingTop?.closest('label') || null;
  const groupPaddingBottom = blockPaddingBottom?.closest('label') || null;

  const groupText = document.getElementById('marketing-builder-group-text');
  const groupHtml = document.getElementById('marketing-builder-group-html');
  const groupImageUrl = document.getElementById('marketing-builder-group-image-url');
  const groupImageAlt = document.getElementById('marketing-builder-group-image-alt');
  const groupImageWidth = document.getElementById('marketing-builder-group-image-width');
  const groupButtonLabel = document.getElementById('marketing-builder-group-button-label');
  const groupButtonUrl = document.getElementById('marketing-builder-group-button-url');
  const groupButtonBg = document.getElementById('marketing-builder-group-button-bg');
  const groupButtonColor = document.getElementById('marketing-builder-group-button-color');
  const groupDividerColor = document.getElementById('marketing-builder-group-divider-color');
  const groupDividerWidth = document.getElementById('marketing-builder-group-divider-width');
  const groupSpacerHeight = document.getElementById('marketing-builder-group-spacer-height');

  const themeForm = document.getElementById('marketing-builder-theme-form');
  const themeCanvasColor = document.getElementById('marketing-builder-canvas-color');
  const themeContainerColor = document.getElementById('marketing-builder-container-color');
  const themeContainerWidth = document.getElementById('marketing-builder-container-width');
  const themeFontFamily = document.getElementById('marketing-builder-font-family');

  const templatesList = document.getElementById('marketing-templates-list');

  const sendForm = document.getElementById('marketing-send-form');
  const sendTemplateId = document.getElementById('marketing-send-template-id');
  const sendContent = document.getElementById('marketing-send-content');
  const sendVariables = document.getElementById('marketing-send-variables');
  const sendUseBuilder = document.getElementById('marketing-send-use-builder');
  const sendSubject = document.getElementById('marketing-send-subject');
  const sendBody = document.getElementById('marketing-send-body');
  const sendModeHint = document.getElementById('marketing-send-mode-hint');
  const sendSubmit = document.getElementById('marketing-send-submit');
  const loadSubscribers = document.getElementById('marketing-load-subscribers');
  const loadCampaigns = document.getElementById('marketing-load-campaigns');

  const statusNode = document.getElementById('marketing-status');
  const subscribersOutput = document.getElementById('marketing-subscribers-output');
  const campaignsOutput = document.getElementById('marketing-campaigns-output');

  if (!templateForm || !templateSlug || !templateName || !templateSubject || !builderBlocks || !builderBlockForm || !themeForm || !builderPreview || !templatesList || !sendForm || !sendTemplateId || !sendContent || !sendVariables || !sendUseBuilder || !sendSubject || !sendBody || !statusNode || !subscribersOutput || !campaignsOutput) {
    return null;
  }

  const allFieldGroups = [
    groupType,
    groupAlign,
    groupTextColor,
    groupBgColor,
    groupFontSize,
    groupPaddingTop,
    groupPaddingBottom,
    groupText,
    groupHtml,
    groupImageUrl,
    groupImageAlt,
    groupImageWidth,
    groupButtonLabel,
    groupButtonUrl,
    groupButtonBg,
    groupButtonColor,
    groupDividerColor,
    groupDividerWidth,
    groupSpacerHeight,
  ];

  function setStatus(message, variant = 'muted') {
    statusNode.textContent = message || '';
    statusNode.classList.remove('status--muted', 'status--message', 'status--error', 'status--warning');
    if (variant === 'error') {
      statusNode.classList.add('status--error');
      return;
    }
    if (variant === 'warning') {
      statusNode.classList.add('status--warning');
      return;
    }
    if (variant === 'message') {
      statusNode.classList.add('status--message');
      return;
    }
    statusNode.classList.add('status--muted');
  }

  function setBusy(busy) {
    const disabled = Boolean(busy);
    [
      templateSave,
      templateCancel,
      templateRefresh,
      builderAdd,
      builderReset,
      sendSubmit,
      loadSubscribers,
      loadCampaigns,
    ].forEach((node) => {
      if (node) {
        node.disabled = disabled;
      }
    });
  }

  function readTemplatePayload() {
    return {
      id: (templateId?.value || '').trim(),
      slug: (templateSlug.value || '').trim(),
      name: (templateName.value || '').trim(),
      subject_template: (templateSubject.value || '').trim(),
    };
  }

  function setTemplateEditing(template) {
    if (!template) {
      if (templateId) templateId.value = '';
      templateSlug.value = '';
      templateName.value = '';
      templateSubject.value = '';
      if (templateCancel) templateCancel.hidden = true;
      if (templateSave) templateSave.textContent = 'Сохранить шаблон';
      return;
    }

    if (templateId) templateId.value = template.id || '';
    templateSlug.value = template.slug || '';
    templateName.value = template.name || '';
    templateSubject.value = template.subject_template || '';
    if (templateCancel) templateCancel.hidden = false;
    if (templateSave) templateSave.textContent = 'Обновить шаблон';
  }

  function setSendMode(useBuilder) {
    const enabled = Boolean(useBuilder);
    sendUseBuilder.checked = enabled;
    sendTemplateId.disabled = enabled;
    sendSubject.disabled = enabled;
    sendBody.disabled = enabled;
    if (sendModeHint) {
      sendModeHint.classList.toggle('marketing-send-mode-hint--active', enabled);
    }
  }

  function readSendPayload() {
    return {
      template_id: (sendTemplateId.value || '').trim(),
      content: (sendContent.value || '').trim(),
      variables_raw: (sendVariables.value || '').trim(),
      subject: (sendSubject.value || '').trim(),
      body: (sendBody.value || '').trim(),
      use_builder_once: Boolean(sendUseBuilder.checked),
    };
  }

  function readPreviewContext() {
    return {
      content: (sendContent.value || '').trim(),
      variables_raw: (sendVariables.value || '').trim(),
    };
  }

  function setTemplateOptions(items) {
    const current = (sendTemplateId.value || '').trim();
    sendTemplateId.innerHTML = '';

    const custom = document.createElement('option');
    custom.value = '';
    custom.textContent = 'Без шаблона (custom / конструктор)';
    sendTemplateId.appendChild(custom);

    if (Array.isArray(items)) {
      items.forEach((item) => {
        const option = document.createElement('option');
        option.value = item.id || '';
        option.textContent = `${item.name || item.slug || item.id} (${item.slug || 'no-slug'})`;
        sendTemplateId.appendChild(option);
      });
    }

    sendTemplateId.value = current || '';
  }

  function setSendTemplate(templateIdValue) {
    sendTemplateId.value = templateIdValue ? String(templateIdValue) : '';
  }

  function readBuilderTheme() {
    return {
      canvas_color: (themeCanvasColor.value || '').trim(),
      container_color: (themeContainerColor.value || '').trim(),
      container_width: Number(themeContainerWidth.value),
      font_family: (themeFontFamily.value || '').trim(),
    };
  }

  function setBuilderTheme(theme) {
    themeCanvasColor.value = theme?.canvas_color || '';
    themeContainerColor.value = theme?.container_color || '';
    themeContainerWidth.value = String(theme?.container_width ?? '');
    themeFontFamily.value = theme?.font_family || '';
  }

  function getBuilderAddType() {
    return (builderAddType?.value || '').trim();
  }

  function hideBlockEditor() {
    builderBlockForm.hidden = true;
    if (builderBlockEmpty) {
      builderBlockEmpty.hidden = false;
    }
    allFieldGroups.forEach((group) => {
      if (group) {
        group.hidden = true;
      }
    });
  }

  function showBlockEditor(block, mode) {
    if (!block) {
      hideBlockEditor();
      return;
    }

    if (builderBlockEmpty) {
      builderBlockEmpty.hidden = true;
    }
    builderBlockForm.hidden = false;

    blockType.value = block.type || '';
    blockAlign.value = block.align || 'left';
    blockTextColor.value = block.text_color || '#111827';
    blockBgColor.value = block.background_color || 'transparent';
    blockFontSize.value = String(block.font_size ?? 16);
    blockPaddingTop.value = String(block.padding_top ?? 10);
    blockPaddingBottom.value = String(block.padding_bottom ?? 10);

    blockText.value = block.text || '';
    blockHtml.value = block.html || '';
    blockImageUrl.value = block.image_url || '';
    blockImageAlt.value = block.image_alt || '';
    blockImageWidth.value = String(block.image_width ?? 560);
    blockButtonLabel.value = block.button_label || '';
    blockButtonUrl.value = block.button_url || '';
    blockButtonBg.value = block.button_bg || '#2563eb';
    blockButtonColor.value = block.button_text_color || '#ffffff';
    blockDividerColor.value = block.divider_color || '#d1d5db';
    blockDividerWidth.value = String(block.divider_width ?? 1);
    blockSpacerHeight.value = String(block.spacer_height ?? 24);

    allFieldGroups.forEach((group) => {
      if (group) {
        group.hidden = true;
      }
    });

    const showGroups = (groups) => {
      groups.forEach((group) => {
        if (group) {
          group.hidden = false;
        }
      });
    };

    if (mode === 'heading' || mode === 'text') {
      showGroups([
        groupType,
        groupAlign,
        groupTextColor,
        groupBgColor,
        groupFontSize,
        groupPaddingTop,
        groupPaddingBottom,
        groupText,
      ]);
      return;
    }

    if (mode === 'image') {
      showGroups([
        groupType,
        groupAlign,
        groupBgColor,
        groupPaddingTop,
        groupPaddingBottom,
        groupImageUrl,
        groupImageAlt,
        groupImageWidth,
      ]);
      return;
    }

    if (mode === 'button') {
      showGroups([
        groupType,
        groupAlign,
        groupPaddingTop,
        groupPaddingBottom,
        groupButtonLabel,
        groupButtonUrl,
        groupButtonBg,
        groupButtonColor,
      ]);
      return;
    }

    if (mode === 'divider') {
      showGroups([
        groupType,
        groupPaddingTop,
        groupPaddingBottom,
        groupDividerColor,
        groupDividerWidth,
      ]);
      return;
    }

    if (mode === 'spacer') {
      showGroups([groupType, groupSpacerHeight]);
      return;
    }

    if (mode === 'html') {
      showGroups([
        groupType,
        groupAlign,
        groupBgColor,
        groupPaddingTop,
        groupPaddingBottom,
        groupHtml,
      ]);
      return;
    }

    showGroups([
      groupType,
      groupAlign,
      groupTextColor,
      groupBgColor,
      groupFontSize,
      groupPaddingTop,
      groupPaddingBottom,
      groupText,
    ]);
  }

  function readBlockEditorValues() {
    return {
      type: (blockType.value || '').trim(),
      align: (blockAlign.value || '').trim(),
      text_color: (blockTextColor.value || '').trim(),
      background_color: (blockBgColor.value || '').trim(),
      font_size: Number(blockFontSize.value),
      padding_top: Number(blockPaddingTop.value),
      padding_bottom: Number(blockPaddingBottom.value),
      text: blockText.value || '',
      html: blockHtml.value || '',
      image_url: (blockImageUrl.value || '').trim(),
      image_alt: (blockImageAlt.value || '').trim(),
      image_width: Number(blockImageWidth.value),
      button_label: blockButtonLabel.value || '',
      button_url: (blockButtonUrl.value || '').trim(),
      button_bg: (blockButtonBg.value || '').trim(),
      button_text_color: (blockButtonColor.value || '').trim(),
      divider_color: (blockDividerColor.value || '').trim(),
      divider_width: Number(blockDividerWidth.value),
      spacer_height: Number(blockSpacerHeight.value),
    };
  }

  function setPreviewHtml(html) {
    builderPreview.srcdoc = String(html || '<html><body></body></html>');
  }

  function renderBuilderBlocks(blocks, selectedId, handlers) {
    builderBlocks.innerHTML = '';

    if (!Array.isArray(blocks) || blocks.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'status status--muted';
      empty.textContent = 'Добавьте блоки: текст, картинки, кнопки, HTML.';
      builderBlocks.appendChild(empty);
      return;
    }

    blocks.forEach((block, index) => {
      const wrapper = document.createElement('div');
      wrapper.className = 'marketing-builder-block';
      if (String(block.id) === String(selectedId)) {
        wrapper.classList.add('marketing-builder-block--active');
      }

      const titleButton = document.createElement('button');
      titleButton.type = 'button';
      titleButton.className = 'marketing-builder-block__main';
      titleButton.textContent = `${index + 1}. ${block.title || block.type || 'Блок'}`;
      titleButton.addEventListener('click', () => handlers.select(block.id));

      const actions = document.createElement('div');
      actions.className = 'marketing-builder-block__actions';

      const up = document.createElement('button');
      up.type = 'button';
      up.className = 'secondary';
      up.textContent = '↑';
      up.title = 'Выше';
      up.disabled = index === 0;
      up.addEventListener('click', () => handlers.move(block.id, -1));

      const down = document.createElement('button');
      down.type = 'button';
      down.className = 'secondary';
      down.textContent = '↓';
      down.title = 'Ниже';
      down.disabled = index === blocks.length - 1;
      down.addEventListener('click', () => handlers.move(block.id, 1));

      const remove = document.createElement('button');
      remove.type = 'button';
      remove.className = 'danger';
      remove.textContent = 'Удалить';
      remove.addEventListener('click', () => handlers.remove(block.id));

      actions.append(up, down, remove);
      wrapper.append(titleButton, actions);
      builderBlocks.appendChild(wrapper);
    });
  }

  function renderTemplateCards(templates, editingTemplateId, handlers) {
    templatesList.innerHTML = '';
    if (!Array.isArray(templates) || templates.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'status status--muted';
      empty.textContent = 'Шаблонов пока нет. Соберите письмо в конструкторе и нажмите «Сохранить шаблон».';
      templatesList.appendChild(empty);
      return;
    }

    templates.forEach((template) => {
      const card = document.createElement('article');
      card.className = 'marketing-template-card';
      if (String(template.id) === String(editingTemplateId || '')) {
        card.classList.add('marketing-template-card--active');
      }

      const title = document.createElement('h4');
      title.textContent = template.name || template.slug || template.id || 'Template';

      const meta = document.createElement('p');
      const updated = template.updated_at ? new Date(template.updated_at).toLocaleString() : '—';
      meta.className = 'marketing-template-card__meta';
      meta.textContent = `slug: ${template.slug || '—'} | обновлён: ${updated}`;

      const subject = document.createElement('p');
      subject.className = 'marketing-template-card__subject';
      subject.textContent = `subject: ${template.subject_template || ''}`;

      const actions = document.createElement('div');
      actions.className = 'marketing-template-card__actions';

      const editButton = document.createElement('button');
      editButton.type = 'button';
      editButton.className = 'secondary';
      editButton.textContent = 'Редактировать';
      editButton.addEventListener('click', () => handlers.edit(template));

      const useButton = document.createElement('button');
      useButton.type = 'button';
      useButton.className = 'secondary';
      useButton.textContent = 'Выбрать для отправки';
      useButton.addEventListener('click', () => handlers.use(template));

      const deleteButton = document.createElement('button');
      deleteButton.type = 'button';
      deleteButton.className = 'danger';
      deleteButton.textContent = 'Удалить';
      deleteButton.addEventListener('click', () => handlers.delete(template));

      actions.append(editButton, useButton, deleteButton);
      card.append(title, meta, subject, actions);
      templatesList.appendChild(card);
    });
  }

  function setSubscribersOutput(value) {
    subscribersOutput.textContent = value || 'Подписчики будут показаны здесь.';
  }

  function setCampaignsOutput(value) {
    campaignsOutput.textContent = value || 'История кампаний будет показана здесь.';
  }

  function bindFormEvent(node, eventName, handler) {
    node?.addEventListener(eventName, (event) => {
      event.preventDefault();
      handler();
    });
  }

  hideBlockEditor();

  return {
    setBusy,
    setStatus,
    readTemplatePayload,
    setTemplateEditing,
    readSendPayload,
    readPreviewContext,
    setSendMode,
    setTemplateOptions,
    setSendTemplate,
    readBuilderTheme,
    setBuilderTheme,
    getBuilderAddType,
    hideBlockEditor,
    showBlockEditor,
    readBlockEditorValues,
    setPreviewHtml,
    renderBuilderBlocks,
    renderTemplateCards,
    setSubscribersOutput,
    setCampaignsOutput,
    bindTemplateSubmit(handler) {
      bindFormEvent(templateForm, 'submit', handler);
    },
    bindTemplateCancel(handler) {
      templateCancel?.addEventListener('click', handler);
    },
    bindTemplateRefresh(handler) {
      templateRefresh?.addEventListener('click', handler);
    },
    bindSendSubmit(handler) {
      bindFormEvent(sendForm, 'submit', handler);
    },
    bindLoadSubscribers(handler) {
      loadSubscribers?.addEventListener('click', handler);
    },
    bindLoadCampaigns(handler) {
      loadCampaigns?.addEventListener('click', handler);
    },
    bindBuilderAdd(handler) {
      builderAdd?.addEventListener('click', handler);
    },
    bindBuilderReset(handler) {
      builderReset?.addEventListener('click', handler);
    },
    bindBlockEditorInput(handler) {
      builderBlockForm?.addEventListener('input', handler);
      builderBlockForm?.addEventListener('change', handler);
    },
    bindThemeInput(handler) {
      themeForm?.addEventListener('input', handler);
      themeForm?.addEventListener('change', handler);
    },
    bindSendModeChange(handler) {
      sendUseBuilder?.addEventListener('change', handler);
    },
    bindPreviewContextInput(handler) {
      sendContent?.addEventListener('input', handler);
      sendVariables?.addEventListener('input', handler);
    },
  };
}
