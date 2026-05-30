export async function loadSpec(specUrl, rewriteUrl) {
  const response = await fetch(specUrl, { cache: 'no-store' });
  if (!response.ok) {
    let message = `HTTP ${response.status}`;
    try {
      const payload = await response.json();
      if (payload && payload.error) {
        message = payload.error;
      }
    } catch (_jsonError) {
      try {
        message = await response.text();
      } catch (_textError) {
        // no-op
      }
    }
    throw new Error(message);
  }

  const contentType = response.headers.get('content-type') || '';
  if (!contentType.includes('json')) {
    throw new Error(`Unsupported content type: ${contentType}`);
  }

  const spec = await response.json();
  if (!spec || (!spec.openapi && !spec.swagger)) {
    throw new Error('Specification does not contain openapi/swagger version');
  }

  if (Array.isArray(spec.servers)) {
    spec.servers = spec.servers.map((server) => {
      const url = rewriteUrl(server?.url || '/');
      return { ...server, url };
    });
  }

  if (spec.swagger) {
    const scheme = (spec.schemes && spec.schemes[0]) || window.location.protocol.replace(':', '');
    const basePath = spec.basePath || '';
    const normalized = rewriteUrl(`${scheme}://${spec.host || ''}${basePath}`);
    try {
      const parsed = new URL(normalized);
      spec.host = parsed.host;
      spec.basePath = parsed.pathname || '/';
      spec.schemes = [parsed.protocol.replace(':', '')];
    } catch (_parseError) {
      // keep original
    }
  }

  return spec;
}
