import { useCallback, useRef, type ComponentRef } from 'react';
import { Button, StatusBar, StyleSheet, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
// withDari in metro.config.js resolves this to Dari's drop-in WebView; nothing else here knows about Dari.
import WebView, { type WebViewMessageEvent } from 'react-native-webview';
import { PAGE_HTML } from './page';

// The page and the app speak JSON-RPC 2.0, so Dari pairs requests and responses on their ids.
type BridgeMessage = {
    jsonrpc?: '2.0';
    id?: string;
    method?: string;
    params?: unknown;
    result?: unknown;
    error?: unknown;
};

const send = (message: BridgeMessage) =>
    `window.onAppMessage(${JSON.stringify({ jsonrpc: '2.0', ...message })}); true;`;

let nextId = 0;

function BridgeScreen() {
    // ComponentRef: react-native-webview's class typings reject a plain useRef<WebView> under React 19 types.
    const webView = useRef<ComponentRef<typeof WebView>>(null);

    const onMessage = useCallback((event: WebViewMessageEvent) => {
        const message = JSON.parse(event.nativeEvent.data) as BridgeMessage;
        if (!message.method || message.id === undefined) {
            return;
        }
        const response: BridgeMessage =
            message.method === 'getUser'
                ? { id: message.id, result: { id: 42, name: 'Dari', token: 'secret-token' } }
                : { id: message.id, error: { code: -32601, message: `Unknown method ${message.method}` } };
        webView.current?.injectJavaScript(send(response));
    }, []);

    const askTheme = () => {
        webView.current?.injectJavaScript(send({ id: `app-${++nextId}`, method: 'getTheme' }));
    };

    return (
        <SafeAreaView style={styles.container}>
            <View style={styles.actions}>
                <Button title="App → Web: getTheme" onPress={askTheme} />
            </View>
            <WebView
                ref={webView}
                originWhitelist={['*']}
                source={{ html: PAGE_HTML, baseUrl: 'https://sample.dari.local/' }}
                onMessage={onMessage}
            />
        </SafeAreaView>
    );
}

export default function App() {
    return (
        <SafeAreaProvider>
            <StatusBar barStyle="dark-content" />
            <BridgeScreen />
        </SafeAreaProvider>
    );
}

const styles = StyleSheet.create({
    container: { flex: 1 },
    actions: { padding: 8 },
});
