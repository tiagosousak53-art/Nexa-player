export default async function handler(req, res) {
  const { url } = req.query;
  if (!url) return res.status(400).send('Faltando URL');

  try {
    const response = await fetch(decodeURIComponent(url), {
      headers: {
        'User-Agent': 'IPTVSmartersPro'
      }
    });

    res.setHeader('Access-Control-Allow-Origin', '*');
    res.setHeader('Content-Type', response.headers.get('content-type') || 'application/vnd.apple.mpegurl');

    const arrayBuffer = await response.arrayBuffer();
    res.send(Buffer.from(arrayBuffer));
  } catch (error) {
    res.status(500).send('Erro ao carregar stream');
  }
}
