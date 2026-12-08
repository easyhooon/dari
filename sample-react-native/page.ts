// Web side of the sample bridge: requests go out through postMessage, answers come back via injectJavaScript.
export const PAGE_HTML = `<!doctype html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
  body { font-family: -apple-system, sans-serif; padding: 16px; }
  button { display: block; margin: 8px 0; padding: 12px; font-size: 16px; width: 100%; }
  pre { background: #f3f3f3; padding: 8px; white-space: pre-wrap; }
</style>
</head>
<body>
<h3>Dari React Native sample</h3>
<button onclick="request('getUser', { id: 42 })">Web → App: getUser</button>
<button onclick="request('unknown', {})">Web → App: unknown (fails)</button>
<button onclick="notify()">Web → App: logEvent (fire-and-forget)</button>
<pre id="log"></pre>
<script>
  let seq = 0;
  const log = (line) => { document.getElementById('log').textContent = line + '\\n' + document.getElementById('log').textContent; };
  const post = (message) => window.ReactNativeWebView.postMessage(JSON.stringify({ jsonrpc: '2.0', ...message }));
  function request(method, params) {
    const id = 'web-' + (++seq);
    post({ id, method, params });
    log('→ ' + method + ' #' + id);
  }
  function notify() {
    post({ method: 'logEvent', params: { name: 'click' } });
    log('→ logEvent');
  }
  window.onAppMessage = (message) => {
    if (message.method === 'getTheme') {
      post({ id: message.id, result: { theme: 'light' } });
      log('← getTheme #' + message.id + ', answered');
    } else {
      log('← ' + JSON.stringify(message));
    }
  };
</script>
</body>
</html>`;
