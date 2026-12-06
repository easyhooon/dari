import type { DariInterceptor } from '../interceptor';
import { DariWebViewBridge, type ParseMessage } from '../webview';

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

// The app's own format: {id, method, params} requests and {id, result | error} responses.
const parseMessage: ParseMessage = data => {
  const message = JSON.parse(data);
  if (typeof message !== 'object' || message === null) {
    return null;
  }
  if ('result' in message || 'error' in message) {
    return {
      handlerName: 'response',
      requestId: message.id,
      payload: message.result ?? message.error,
      isSuccess: !('error' in message),
    };
  }
  return { handlerName: message.method, requestId: message.id, payload: message.params };
};

function event(data: unknown) {
  return { nativeEvent: { data: JSON.stringify(data) } };
}

describe('DariWebViewBridge', () => {
  it('records raw messages as standalone requests without parseMessage', () => {
    const interceptor = fakeInterceptor();
    new DariWebViewBridge({ interceptor }).handleMessage('hello');
    expect(interceptor.onWebToAppRequest).toHaveBeenCalledWith({
      handlerName: 'postMessage',
      requestData: 'hello',
    });
  });

  it('pairs a Web → App request with the injected response', () => {
    const interceptor = fakeInterceptor();
    const webView = { injectJavaScript: jest.fn() };
    const bridge = new DariWebViewBridge({ interceptor, parseMessage });
    const handler = jest.fn();

    bridge.wrapOnMessage(handler)(event({ id: 'w1', method: 'getUser', params: { id: 7 } }));
    bridge.injectResponse({ current: webView }, 'window.reply()', {
      requestId: 'w1',
      responseData: { name: 'Kim' },
    });

    expect(handler).toHaveBeenCalledTimes(1);
    expect(interceptor.onWebToAppRequest).toHaveBeenCalledWith(
      expect.objectContaining({ handlerName: 'getUser', requestId: 'w1', requestData: { id: 7 } }),
    );
    expect(interceptor.onWebToAppResponse).toHaveBeenCalledWith({
      handlerName: 'getUser',
      requestId: 'w1',
      responseData: { name: 'Kim' },
      isSuccess: true,
    });
    expect(webView.injectJavaScript).toHaveBeenCalledWith('window.reply()');
  });

  it('marks a message with a pending App → Web request id as its response', () => {
    const interceptor = fakeInterceptor();
    const webView = { injectJavaScript: jest.fn() };
    const bridge = new DariWebViewBridge({
      interceptor,
      parseMessage: data => {
        const message = JSON.parse(data);
        return { handlerName: 'any', requestId: message.id, payload: message.body };
      },
    });

    bridge.injectRequest(webView, 'window.ask()', { handlerName: 'getTheme', requestId: 'a1' });
    bridge.handleMessage(JSON.stringify({ id: 'a1', body: 'dark' }));
    // A second message with the same id is no longer pending, so it's a new request.
    bridge.handleMessage(JSON.stringify({ id: 'a1', body: 'again' }));

    expect(interceptor.onAppToWebRequest).toHaveBeenCalledWith({
      handlerName: 'getTheme',
      requestId: 'a1',
    });
    expect(interceptor.onAppToWebResponse).toHaveBeenCalledTimes(1);
    expect(interceptor.onAppToWebResponse).toHaveBeenCalledWith({
      requestId: 'a1',
      isSuccess: true,
      responseData: 'dark',
    });
    expect(interceptor.onWebToAppRequest).toHaveBeenCalledTimes(1);
  });

  it('honors an explicit response type and isSuccess', () => {
    const interceptor = fakeInterceptor();
    const bridge = new DariWebViewBridge({ interceptor, parseMessage });
    bridge.handleMessage(JSON.stringify({ id: 'x', error: 'denied' }));
    // parseMessage above derives type from the shape, so add it explicitly here.
    bridge.parseMessage = () => ({
      handlerName: 'h',
      requestId: 'y',
      type: 'response',
      isSuccess: false,
    });
    bridge.handleMessage('{}');
    expect(interceptor.onAppToWebResponse).toHaveBeenLastCalledWith({
      requestId: 'y',
      isSuccess: false,
      responseData: undefined,
    });
  });

  it('does not track fire-and-forget App → Web requests', () => {
    const interceptor = fakeInterceptor();
    const bridge = new DariWebViewBridge({
      interceptor,
      parseMessage: () => ({ handlerName: 'ping', requestId: 'f1' }),
    });
    bridge.injectRequest(null, 'x', {
      handlerName: 'notify',
      requestId: 'f1',
      fireAndForget: true,
    });
    bridge.handleMessage('{}');
    expect(interceptor.onAppToWebResponse).not.toHaveBeenCalled();
    expect(interceptor.onWebToAppRequest).toHaveBeenCalledTimes(1);
  });

  it('skips messages parseMessage rejects or fails on', () => {
    const interceptor = fakeInterceptor();
    const warn = jest.spyOn(console, 'warn').mockImplementation(() => {});
    const bridge = new DariWebViewBridge({ interceptor, parseMessage });
    bridge.handleMessage('42');
    bridge.handleMessage('not json');
    expect(interceptor.onWebToAppRequest).not.toHaveBeenCalled();
    expect(warn).toHaveBeenCalledTimes(1);
    warn.mockRestore();
  });

  it('falls back to postMessage for a response to an unknown request', () => {
    const interceptor = fakeInterceptor();
    new DariWebViewBridge({ interceptor }).injectResponse(undefined, 'x', {
      requestId: 'nope',
      isSuccess: false,
    });
    expect(interceptor.onWebToAppResponse).toHaveBeenCalledWith(
      expect.objectContaining({ handlerName: 'postMessage', isSuccess: false }),
    );
  });

  it('tracks the page URL from navigation and load events', () => {
    const interceptor = fakeInterceptor();
    const bridge = new DariWebViewBridge({ interceptor });
    const onNav = jest.fn();
    bridge.wrapOnNavigationStateChange(onNav)({ url: 'https://a.test/1' });
    bridge.wrapOnLoadEnd()({ nativeEvent: { url: 'https://a.test/2' } });
    expect(interceptor.onPageUrlChanged.mock.calls).toEqual([
      ['https://a.test/1'],
      ['https://a.test/2'],
    ]);
    expect(onNav).toHaveBeenCalledWith({ url: 'https://a.test/1' });
  });

  it('bounds pending requests', () => {
    const interceptor = fakeInterceptor();
    const bridge = new DariWebViewBridge({
      interceptor,
      parseMessage: data => ({ handlerName: 'h', requestId: data }),
    });
    for (let i = 0; i < 300; i++) {
      bridge.injectRequest(null, '', { handlerName: 'h', requestId: String(i) });
    }
    bridge.handleMessage('0'); // evicted: recorded as a request
    bridge.handleMessage('299');
    expect(interceptor.onWebToAppRequest).toHaveBeenCalledTimes(1);
    expect(interceptor.onAppToWebResponse).toHaveBeenCalledTimes(1);
  });
});
