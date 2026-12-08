// Metro helper: `module.exports = withDari(getDefaultConfig(__dirname))` in metro.config.js.
// Points every `import ... from 'react-native-webview'` at Dari's drop-in WebView, which forwards all
// props and refs to the real one. Imports from inside this package still get the real module.
const fs = require('fs');
const path = require('path');

const roots = [...new Set([__dirname, fs.realpathSync(__dirname)])].map(root => root + path.sep);
const dropIn = path.join(__dirname, 'src', 'react-native-webview.tsx');

function createResolveRequest(upstream) {
  return (context, moduleName, platform) => {
    const origin = context.originModulePath ?? '';
    if (moduleName === 'react-native-webview' && !roots.some(root => origin.startsWith(root))) {
      return { type: 'sourceFile', filePath: dropIn };
    }
    return (upstream ?? context.resolveRequest)(context, moduleName, platform);
  };
}

/** Returns [config] with `react-native-webview` resolved to Dari's drop-in WebView. */
function withDari(config) {
  const resolver = config.resolver ?? {};
  return {
    ...config,
    resolver: { ...resolver, resolveRequest: createResolveRequest(resolver.resolveRequest) },
  };
}

module.exports = { withDari, createResolveRequest };
