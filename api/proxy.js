export default {
  async fetch(request) {
    const url = new URL(request.url);
    const target = url.searchParams.get('url');

    if (!target) {
      return new Response('Proxy NEXA ativo', { status: 200 });
    }

    try {
      const response = await fetch(target, {
        headers: {
          'User-Agent': 'IPTVSmartersPro',
          'Accept': '*/*'
        },
        redirect: 'follow'
      });

      const contentType = response.headers.get('content-type') || '';
      const newHeaders = new Headers();
      newHeaders.set('Access-Control-Allow-Origin', '*');
      newHeaders.set('Access-Control-Allow-Methods', 'GET, HEAD, OPTIONS');

      if (target.toLowerCase().includes('.m3u8') || contentType.includes('mpegurl')) {
        const text = await response.text();
        const finalUrl = response.url || target;
        const baseUrl = finalUrl.substring(0, finalUrl.lastIndexOf('/') + 1);
        const originBase = new URL(finalUrl).origin;
        const workerOrigin = url.origin;

        const rewritten = text.split(/\r?\n/).map(line => {
          const trimmed = line.trim();
          if (!trimmed || trimmed.startsWith('#')) return line;
          let fullUrl = trimmed;
          if (!/^https?:\/\//i.test(trimmed)) {
            fullUrl = trimmed.startsWith('/') ? originBase + trimmed : baseUrl + trimmed;
          }
          return `${workerOrigin}/?url=${encodeURIComponent(fullUrl)}`;
        }).join('\n');

        newHeaders.set('Content-Type', 'application/vnd.apple.mpegurl');
        return new Response(rewritten, { status: 200, headers: newHeaders });
      }

      newHeaders.set('Content-Type', contentType || 'video/mp2t');
      return new Response(response.body, {
        status: response.status,
        headers: newHeaders
      });
    } catch (e) {
      return new Response('Erro no stream: ' + e.message, { status: 500 });
    }
  }
};
