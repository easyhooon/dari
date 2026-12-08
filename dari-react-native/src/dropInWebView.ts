import { DariWebViewBridge, type InjectableWebView } from './webview';

type Handler = ((...args: never[]) => void) | undefined;

/** Props the drop-in `WebView` observes; everything else passes through untouched. */
export interface ObservedProps {
  onMessage?: Handler;
  onNavigationStateChange?: Handler;
  dariTag?: string | null;
}

/**
 * Wraps `onMessage` and `onNavigationStateChange`. `onMessage` stays undefined when the app didn't set
 * it, because react-native-webview only turns the message bridge on when it is a function.
 */
export function observeProps<P extends ObservedProps>(bridge: DariWebViewBridge, props: P): P {
  const next = { ...props };
  delete next.dariTag;
  if (props.onMessage) {
    next.onMessage = bridge.wrapOnMessage(
      props.onMessage as (event: { nativeEvent: { data: string } }) => void,
    ) as P['onMessage'];
  }
  next.onNavigationStateChange = bridge.wrapOnNavigationStateChange(
    props.onNavigationStateChange as ((state: { url: string }) => void) | undefined,
  ) as P['onNavigationStateChange'];
  return next;
}

/** A stand-in for the WebView ref that records `injectJavaScript` and `postMessage`, then forwards. */
export function observeRef<T extends object>(
  bridge: DariWebViewBridge,
  current: () => (T & Partial<InjectableWebView>) | null,
): T {
  return new Proxy({} as T, {
    get(_, key) {
      const target = current() as Record<PropertyKey, unknown> | null;
      if (!target) {
        return undefined;
      }
      if (key === 'injectJavaScript') {
        return (script: string) => {
          bridge.observeScript(script);
          (target.injectJavaScript as (s: string) => void)(script);
        };
      }
      if (key === 'postMessage') {
        return (data: string) => {
          // A JSON-RPC or Dari message sent this way pairs like an injected script.
          bridge.observeScript(data, 'postMessage');
          (target.postMessage as (d: string) => void)(data);
        };
      }
      const value = target[key];
      return typeof value === 'function' ? value.bind(target) : value;
    },
    has: (_, key) => key in (current() ?? {}),
  });
}
