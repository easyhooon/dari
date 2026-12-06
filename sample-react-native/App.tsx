import { useCallback, useRef, type ComponentRef } from 'react';
import { Button, StatusBar, StyleSheet, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import WebView, { type WebViewMessageEvent } from 'react-native-webview';
import { useDariWebView, type ParseMessage } from '@easyhooon/react-native-dari/webview';
import { PAGE_HTML } from './page';

// The page and the app speak `{ id, method, params }` requests and `{ id, result | error }` responses.
type BridgeMessage = {
    id?: string;
    method?: string;
    params?: unknown;
    result?: unknown;
    error?: unknown;
};

const parseMessage: ParseMessage = data => {
    const message = JSON.parse(data) as BridgeMessage;
    if ('result' in message || 'error' in message) {
        return {
            handlerName: 'response',
            requestId: message.id,
            type: 'response',
            payload: message.error ?? message.result,
            isSuccess: !('error' in message),
        };
    }
    if (!message.method) {
        return null;
    }
    return {
        handlerName: message.method,
        requestId: message.id,
        payload: message.params,
        fireAndForget: message.id === undefined,
    };
};

const reply = (message: BridgeMessage) => `window.onAppMessage(${JSON.stringify(message)}); true;`;

let nextId = 0;

function BridgeScreen() {
    // ComponentRef: react-native-webview's class typings reject a plain useRef<WebView> under React 19 types.
    const webView = useRef<ComponentRef<typeof WebView>>(null);
    const dari = useDariWebView({ tag: 'sample', parseMessage });

    const onMessage = useCallback(
        (event: WebViewMessageEvent) => {
            const message = JSON.parse(event.nativeEvent.data) as BridgeMessage;
            if (!message.method || message.id === undefined) {
                return;
            }
            const response: BridgeMessage =
                message.method === 'getUser'
                    ? { id: message.id, result: { id: 42, name: 'Dari', token: 'secret-token' } }
                    : { id: message.id, error: `Unknown method ${message.method}` };
            dari.injectResponse(webView, reply(response), {
                requestId: message.id,
                responseData: response.result ?? response.error,
                isSuccess: response.error === undefined,
            });
        },
        [dari],
    );

    const askTheme = () => {
        const id = `app-${++nextId}`;
        const request = { id, method: 'getTheme' };
        dari.injectRequest(webView, reply(request), { handlerName: 'getTheme', requestId: id });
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
                onMessage={dari.wrapOnMessage(onMessage)}
                onNavigationStateChange={dari.wrapOnNavigationStateChange()}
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
