// Rollipop plugin: `plugins: [dari()]` in rollipop.config.ts. Same alias as `withDari` in metro.js:
// app and library imports of `react-native-webview` get Dari's drop-in, the drop-in itself gets the real one.
const fs = require('fs');
const path = require('path');

const roots = [...new Set([__dirname, fs.realpathSync(__dirname)])].map(root => root + path.sep);
const dropIn = path.join(__dirname, 'src', 'react-native-webview.tsx');

/** Returns a Rollipop (Rolldown) plugin that resolves `react-native-webview` to Dari's drop-in WebView. */
function dari() {
  return {
    name: 'dari-webview',
    resolveId(source, importer) {
      if (source !== 'react-native-webview') return null;
      if (importer && roots.some(root => importer.startsWith(root))) return null;
      return dropIn;
    },
  };
}

module.exports = { dari };
