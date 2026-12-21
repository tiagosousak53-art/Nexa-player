export default async function handler(req, res) {
  const { url } = req.query;
  if (!url) return res.status(400).send('Faltando URL');

  const targetUrl = decodeURIComponent(url);

  try {
    const response = await fetch(targetUrl, {
      headers: {
        'User-Agent': 'IPTVSmartersPro',
        'Accept': '*/*'
      }
    });

    const contentType = response.headers.get('content-type') || '';
    res.setHeader('Access-Control-Allow-Origin', '*');

    if (targetUrl.includes('.m3u8') || contentType.includes('mpegurl')) {
      let text = await response.text();
      const baseUrl = targetUrl.substring(0, targetUrl.lastIndexOf('/') + 1);

      const rewritten = text.split('\n').map(line => {
        const trimmed = line.trim();
        if (!trimmed || trimmed.startsWith('#')) return line;
        const fullUrl = trimmed.startsWith('http') ? trimmed : baseUrl + trimmed;
        return `/api/proxy?url=${encodeURIComponent(fullUrl)}`;
      }).join('\n');

      res.setHeader('Content-Type', 'application/vnd.apple.mpegurl');
      return res.send(rewritten);
    }

    res.setHeader('Content-Type', contentType || 'video/mp2t');
    const arrayBuffer = await response.arrayBuffer();
    return res.send(Buffer.from(arrayBuffer));
  } catch (error) {
    return res.status(500).send('Erro no proxy');
  }
}
