// Drop-in for `react-native-webview`: `withDari` in metro.config.js points imports here, or import it
// yourself. Inside this package, `react-native-webview` resolves to the real module.
import {
  createElement,
  forwardRef,
  useImperativeHandle,
  useRef,
  type ComponentRef,
  type ForwardedRef,
} from 'react';
import { WebView as RealWebView, type WebViewProps } from 'react-native-webview';
import { isEnabled } from './interceptor';
import { observeProps, observeRef } from './dropInWebView';
import { useDariWebView } from './webview';

export * from 'react-native-webview';

type Instance = ComponentRef<typeof RealWebView>;

export type DariWebViewProps = WebViewProps & {
  /** Tag for this WebView's messages in the inspectors. */
  dariTag?: string | null;
};

function Observed(props: DariWebViewProps, ref: ForwardedRef<Instance>) {
  const inner = useRef<Instance | null>(null);
  const bridge = useDariWebView({ tag: props.dariTag });
  const proxy = useRef<Instance | null>(null);
  proxy.current ??= observeRef<Instance>(bridge, () => inner.current);
  useImperativeHandle(ref, () => proxy.current as Instance, []);
  return createElement(RealWebView, { ...observeProps(bridge, props), ref: inner });
}

function PassThrough({ dariTag: _tag, ...props }: DariWebViewProps, ref: ForwardedRef<Instance>) {
  return createElement(RealWebView, { ...props, ref });
}

// The platform builds attach this static; the shared typings leave it out.
const { isFileUploadSupported } = RealWebView as { isFileUploadSupported?: () => Promise<boolean> };

/** `react-native-webview`'s `WebView`, recording its bridge traffic in Dari. Untouched outside `__DEV__`. */
export const WebView = Object.assign(
  forwardRef<Instance, DariWebViewProps>(isEnabled ? Observed : PassThrough),
  { isFileUploadSupported },
);
WebView.displayName = 'WebView';

export default WebView;
