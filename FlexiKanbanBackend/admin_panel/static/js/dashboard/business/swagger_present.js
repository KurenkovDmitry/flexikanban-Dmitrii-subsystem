import { createSwaggerView } from '../view/swagger_view.js';

export function initSwaggerPresenter() {
  const view = createSwaggerView();
  if (!view) {
    return null;
  }

  function open(url, label) {
    view.open(url, label);
  }

  function close() {
    view.close();
  }

  view.bindExpand(open);
  view.bindClose(close);

  return {
    close,
    isOpen() {
      return view.isOpen();
    },
  };
}
