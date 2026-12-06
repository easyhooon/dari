const path = require('path');
const { getDefaultConfig, mergeConfig } = require('@react-native/metro-config');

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

module.exports = mergeConfig(getDefaultConfig(__dirname), config);
