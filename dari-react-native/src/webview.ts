import { useRef } from 'react';
import {
  createInterceptor,
  type AppToWebRequest,
  type DariInterceptor,
  type DariPayload,
  type WebToAppResponse,
} from './interceptor';
import { functionName, inferMessage, inferScript } from './messageShape';

/** Fields pulled from one `postMessage` string in the app's own message format. */
export interface ParsedMessage {
  handlerName: string;
  displayName?: string | null;
  requestId?: string | null;
  payload?: DariPayload;
  /**
   * `response` marks the web's answer to an App → Web request. When omitted, a message whose
   * [requestId] matches a pending App → Web request is a response, anything else a Web → App request.
   */
  type?: 'request' | 'response';
  /** For responses; defaults to true. */
  isSuccess?: boolean;
  fireAndForget?: boolean | null;
}

/** Returns null for messages that aren't bridge traffic, so they aren't recorded. */
export type ParseMessage = (data: string) => ParsedMessage | null;

export interface DariWebViewOptions {
  /** Tag for the native interceptor. Ignored when [interceptor] is given. */
  tag?: string | null;
  /**
   * Without it, JSON-RPC 2.0 and Dari's `{handler, requestId, data}` messages are read and paired on
   * their ids; any other message is recorded as a standalone `postMessage` request with the raw string.
   */
  parseMessage?: ParseMessage;
  interceptor?: DariInterceptor;
}

/** The part of `WebView`'s ref the adapter calls. */
export interface InjectableWebView {
  injectJavaScript(script: string): void;
}

type WebViewRef =
  | InjectableWebView
  | null
  | undefined
  | { current: InjectableWebView | null | undefined };

export type InjectedResponse = Omit<WebToAppResponse, 'handlerName' | 'isSuccess'> & {
  /** Defaults to the handler of the Web → App request with the same [requestId]. */
  handlerName?: string;
  isSuccess?: boolean;
};

const RAW_HANDLER = 'postMessage';
// Bridges can share a tag, and the SDKs pair responses by tag and id, so ids get a per-bridge prefix.
let bridges = 0;
// Bounds the pairing maps when the web never answers.
const MAX_PENDING = 256;

function remember<V>(map: Map<string, V>, key: string, value: V) {
  map.delete(key);
  map.set(key, value);
  if (map.size > MAX_PENDING) {
    const oldest = map.keys().next().value;
    if (oldest !== undefined) {
      map.delete(oldest);
    }
  }
}

function inferred(data: string): ParsedMessage | null {
  const message = inferMessage(data);
  if (!message) {
    return null;
  }
  return message.kind === 'response'
    ? {
        handlerName: RAW_HANDLER,
        requestId: message.requestId,
        type: 'response',
        payload: message.data,
        isSuccess: message.isSuccess,
      }
    : {
        handlerName: message.handlerName,
        requestId: message.requestId,
        type: 'request',
        payload: message.data,
        fireAndForget: message.fireAndForget,
      };
}

function resolve(ref: WebViewRef): InjectableWebView | null | undefined {
  return ref && 'current' in ref ? ref.current : (ref as InjectableWebView | null | undefined);
}

/**
 * Records `react-native-webview` traffic. Both directions are one-way strings, so pairing comes from
 * [DariWebViewOptions.parseMessage] and from the request ids passed to [injectRequest].
 */
export class DariWebViewBridge {
  readonly interceptor: DariInterceptor;
  parseMessage: ParseMessage | undefined;
  private readonly appToWebPending = new Map<string, true>();
  private readonly webToAppHandlers = new Map<string, string>();
  private readonly scope = String(++bridges);

  constructor(options: DariWebViewOptions = {}) {
    this.interceptor = options.interceptor ?? createInterceptor(options.tag);
    this.parseMessage = options.parseMessage;
  }

  /** Records one `onMessage` payload. */
  handleMessage(data: string): void {
    let parsed: ParsedMessage | null;
    if (this.parseMessage) {
      try {
        parsed = this.parseMessage(data);
      } catch (error) {
        console.warn('[Dari] parseMessage failed', error);
        return;
      }
    } else {
      parsed = inferred(data);
      if (!parsed) {
        this.interceptor.onWebToAppRequest({ handlerName: RAW_HANDLER, requestData: data });
        return;
      }
    }
    if (!parsed) {
      return;
    }
    const requestId = parsed.requestId ?? null;
    const pending = requestId !== null && this.appToWebPending.has(requestId);
    // An inferred response nobody asked for stays visible as raw traffic.
    if (!this.parseMessage && parsed.type === 'response' && !pending) {
      this.interceptor.onWebToAppRequest({ handlerName: RAW_HANDLER, requestData: data });
      return;
    }
    const isResponse = parsed.type === 'response' || (parsed.type === undefined && pending);
    if (isResponse) {
      if (requestId !== null) {
        this.appToWebPending.delete(requestId);
      }
      this.interceptor.onAppToWebResponse({
        requestId: this.capture(requestId),
        isSuccess: parsed.isSuccess ?? true,
        responseData: parsed.payload,
      });
      return;
    }
    if (requestId !== null && parsed.fireAndForget !== true) {
      remember(this.webToAppHandlers, requestId, parsed.handlerName);
    }
    this.interceptor.onWebToAppRequest({
      handlerName: parsed.handlerName,
      displayName: parsed.displayName,
      requestId: this.capture(requestId),
      requestData: parsed.payload,
      fireAndForget: parsed.fireAndForget,
    });
  }

  /**
   * Records a script the app injects on its own: an answer to a pending Web → App request, a new
   * App → Web request, or else a standalone call named after its function. Used by the drop-in `WebView`.
   */
  observeScript(script: string, fallbackName = 'injectJavaScript'): void {
    const message = inferScript(script);
    const requestId = message?.requestId ?? null;
    if (
      message?.kind === 'response' &&
      requestId !== null &&
      this.webToAppHandlers.has(requestId)
    ) {
      this.injectResponse(null, '', {
        requestId,
        responseData: message.data,
        isSuccess: message.isSuccess,
      });
      return;
    }
    if (message?.kind === 'request') {
      this.injectRequest(null, '', {
        handlerName: message.handlerName,
        requestId,
        data: message.data,
        fireAndForget: message.fireAndForget,
      });
      return;
    }
    this.interceptor.onAppToWebRequest({
      handlerName: functionName(script) ?? fallbackName,
      data: script,
      fireAndForget: true,
    });
  }

  /** Records an App → Web request, then injects [script]. */
  injectRequest(webView: WebViewRef, script: string, request: AppToWebRequest): void {
    const requestId = request.requestId ?? null;
    if (requestId !== null && request.fireAndForget !== true) {
      remember(this.appToWebPending, requestId, true);
    }
    this.interceptor.onAppToWebRequest({ ...request, requestId: this.capture(requestId) });
    if (script) {
      resolve(webView)?.injectJavaScript(script);
    }
  }

  /** Records the app's answer to a Web → App request, then injects [script]. */
  injectResponse(webView: WebViewRef, script: string, response: InjectedResponse): void {
    const requestId = response.requestId ?? null;
    const known = requestId !== null ? this.webToAppHandlers.get(requestId) : undefined;
    if (requestId !== null) {
      this.webToAppHandlers.delete(requestId);
    }
    this.interceptor.onWebToAppResponse({
      handlerName: response.handlerName ?? known ?? RAW_HANDLER,
      requestId: this.capture(requestId),
      responseData: response.responseData,
      isSuccess: response.isSuccess ?? true,
    });
    if (script) {
      resolve(webView)?.injectJavaScript(script);
    }
  }

  private capture(requestId: string | null): string | null {
    return requestId === null ? null : `${this.scope}:${requestId}`;
  }

  /** Wraps `onMessage` so every message is recorded before [handler] runs. */
  wrapOnMessage<E extends { nativeEvent: { data: string } }>(
    handler?: (event: E) => void,
  ): (event: E) => void {
    return event => {
      this.handleMessage(event.nativeEvent.data);
      handler?.(event);
    };
  }

  /** Wraps `onNavigationStateChange` to track the page URL. */
  wrapOnNavigationStateChange<S extends { url: string }>(
    handler?: (state: S) => void,
  ): (state: S) => void {
    return state => {
      this.interceptor.onPageUrlChanged(state.url);
      handler?.(state);
    };
  }

  /** Wraps `onLoadEnd` to track the page URL. */
  wrapOnLoadEnd<E extends { nativeEvent: { url: string } }>(
    handler?: (event: E) => void,
  ): (event: E) => void {
    return event => {
      this.interceptor.onPageUrlChanged(event.nativeEvent.url);
      handler?.(event);
    };
  }
}

/** One [DariWebViewBridge] per component; the latest [DariWebViewOptions.parseMessage] is used. */
export function useDariWebView(options: DariWebViewOptions = {}): DariWebViewBridge {
  const ref = useRef<DariWebViewBridge | null>(null);
  if (ref.current === null) {
    ref.current = new DariWebViewBridge(options);
  }
  ref.current.parseMessage = options.parseMessage;
  return ref.current;
}
