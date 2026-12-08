import type { DariInterceptor } from '../interceptor';
import { observeProps, observeRef, type ObservedProps } from '../dropInWebView';
import { DariWebViewBridge } from '../webview';

// Bridges prefix capture ids with their own scope.
const scoped = (id: string) => expect.stringMatching(new RegExp(`^\\d+:${id}$`));

function fakeInterceptor(): jest.Mocked<DariInterceptor> {
  return {
    tag: null,
    onWebToAppRequest: jest.fn(),
    onWebToAppResponse: jest.fn(),
    onAppToWebRequest: jest.fn(),
    onAppToWebResponse: jest.fn(),
    onPageUrlChanged: jest.fn(),
  };
}

const message = (data: unknown) => ({ nativeEvent: { data: JSON.stringify(data) } });

describe('drop-in WebView', () => {
  let interceptor: jest.Mocked<DariInterceptor>;
  let bridge: DariWebViewBridge;

  beforeEach(() => {
    interceptor = fakeInterceptor();
    bridge = new DariWebViewBridge({ interceptor });
  });

  it('pairs a JSON-RPC request with the reply the app injects, with no parser', () => {
    const onMessage = jest.fn();
    const inner = { injectJavaScript: jest.fn(), reload: jest.fn() };
    const props = observeProps(bridge, { onMessage, source: { html: '' } });
    const ref = observeRef(bridge, () => inner);

    props.onMessage?.(
      message({ jsonrpc: '2.0', id: 1, method: 'getUser', params: { id: 7 } }) as never,
    );
    ref.injectJavaScript(
      'window.onAppMessage({"jsonrpc":"2.0","id":1,"result":{"name":"Dari"}}); true;',
    );

    expect(onMessage).toHaveBeenCalledTimes(1);
    expect(inner.injectJavaScript).toHaveBeenCalledTimes(1);
    expect(interceptor.onWebToAppRequest).toHaveBeenCalledWith(
      expect.objectContaining({ handlerName: 'getUser', requestId: scoped('1'), requestData: { id: 7 } }),
    );
    expect(interceptor.onWebToAppResponse).toHaveBeenCalledWith(
      expect.objectContaining({
        handlerName: 'getUser',
        requestId: scoped('1'),
        responseData: { name: 'Dari' },
      }),
    );
  });

  it('pairs an App → Web request with the page answer', () => {
    const props = observeProps(bridge, { onMessage: jest.fn() });
    const ref = observeRef(bridge, () => ({ injectJavaScript: jest.fn() }));

    ref.injectJavaScript('window.onAppMessage({"jsonrpc":"2.0","id":"app-1","method":"getTheme"})');
    props.onMessage?.(message({ jsonrpc: '2.0', id: 'app-1', result: 'dark' }) as never);

    expect(interceptor.onAppToWebRequest).toHaveBeenCalledWith(
      expect.objectContaining({ handlerName: 'getTheme', requestId: scoped('app-1') }),
    );
    expect(interceptor.onAppToWebResponse).toHaveBeenCalledWith(
      expect.objectContaining({ requestId: scoped('app-1'), responseData: 'dark', isSuccess: true }),
    );
  });

  it('pairs a reply sent with ref.postMessage', () => {
    const props = observeProps(bridge, { onMessage: jest.fn() });
    const ref = observeRef(bridge, () => ({ postMessage: jest.fn() }));

    props.onMessage?.(message({ jsonrpc: '2.0', id: 3, method: 'getUser' }) as never);
    ref.postMessage(JSON.stringify({ jsonrpc: '2.0', id: 3, result: 'ok' }));
    ref.postMessage('hello');

    expect(interceptor.onWebToAppResponse).toHaveBeenCalledWith(
      expect.objectContaining({ handlerName: 'getUser', requestId: scoped('3'), responseData: 'ok' }),
    );
    expect(interceptor.onAppToWebRequest).toHaveBeenCalledWith({
      handlerName: 'postMessage',
      data: 'hello',
      fireAndForget: true,
    });
  });

  it('records other scripts as standalone calls', () => {
    const ref = observeRef(bridge, () => ({ injectJavaScript: jest.fn() }));
    ref.injectJavaScript('window.app.onPush(1)');
    expect(interceptor.onAppToWebRequest).toHaveBeenCalledWith({
      handlerName: 'window.app.onPush',
      data: 'window.app.onPush(1)',
      fireAndForget: true,
    });
  });

  it('leaves onMessage unset when the app did not set it', () => {
    const props = observeProps<ObservedProps & { source: object }>(bridge, {
      dariTag: 'x',
      source: { uri: 'https://a' },
    });
    expect('onMessage' in props).toBe(false);
    expect('dariTag' in props).toBe(false);
    props.onNavigationStateChange?.({ url: 'https://a/b' } as never);
    expect(interceptor.onPageUrlChanged).toHaveBeenCalledWith('https://a/b');
  });

  it('forwards other ref members, bound to the real WebView', () => {
    type Inner = { count: number; reload(): void };
    const inner: Inner = {
      count: 0,
      reload() {
        this.count++;
      },
    };
    const ref = observeRef<Inner>(bridge, () => inner);
    ref.reload();
    expect(inner.count).toBe(1);
    expect(observeRef<Inner>(bridge, () => null).reload).toBeUndefined();
  });
});
