const path = require('path');
const { getDefaultConfig, mergeConfig } = require('@react-native/metro-config');
// In an app: require('@easyhooon/react-native-dari/metro').
const { withDari } = require('../dari-react-native/metro');

// Resolve the package from source next door, with this app's single copy of react and react-native.
const packageRoot = path.resolve(__dirname, '../dari-react-native');
const escape = p => p.replace(/[/\\^$*+?.()|[\]{}]/g, '\\$&');

const config = {
    watchFolders: [packageRoot],
    resolver: {
        blockList: [new RegExp(`^${escape(path.join(packageRoot, 'node_modules'))}/.*$`)],
        extraNodeModules: {
            '@easyhooon/react-native-dari': packageRoot,
        },
        nodeModulesPaths: [path.resolve(__dirname, 'node_modules')],
    },
};

// Records every react-native-webview in the app with no other code.
module.exports = withDari(mergeConfig(getDefaultConfig(__dirname), config));
