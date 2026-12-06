import NativeDari, { type Spec } from './NativeDari';

/** A payload: strings pass through as-is, anything else is sent as JSON. */
export type DariPayload = unknown;

export interface WebToAppRequest {
  handlerName: string;
  /** Human-readable name shown instead of [handlerName]. */
  displayName?: string | null;
  /** Pairs the request with its response. Omit for a standalone message. */
  requestId?: string | null;
  requestData?: DariPayload;
  /** Overrides the native `fireAndForget` config for this call. */
  fireAndForget?: boolean | null;
}

export interface WebToAppResponse {
  handlerName: string;
  requestId?: string | null;
  responseData?: DariPayload;
  isSuccess: boolean;
}

export interface AppToWebRequest {
  handlerName: string;
  displayName?: string | null;
  requestId?: string | null;
  data?: DariPayload;
  fireAndForget?: boolean | null;
}

export interface AppToWebResponse {
  requestId?: string | null;
  isSuccess: boolean;
  responseData?: DariPayload;
}

/** Explicit capture points for one bridge, mirroring the native `DariInterceptor`. */
export interface DariInterceptor {
  readonly tag: string | null;
  onWebToAppRequest(request: WebToAppRequest): void;
  onWebToAppResponse(response: WebToAppResponse): void;
  onAppToWebRequest(request: AppToWebRequest): void;
  onAppToWebResponse(response: AppToWebResponse): void;
  /** Requests captured afterwards record this URL, so use one interceptor per WebView. */
  onPageUrlChanged(url: string | null | undefined): void;
}

export function toPayload(value: DariPayload): string | null {
  if (value === undefined || value === null) {
    return null;
  }
  if (typeof value === 'string') {
    return value;
  }
  try {
    return JSON.stringify(value) ?? null;
  } catch {
    return String(value);
  }
}

// Capture must never break the bridge it observes.
function send(native: Spec | null, call: (native: Spec) => void): void {
  if (!native) {
    return;
  }
  try {
    call(native);
  } catch (error) {
    console.warn('[Dari] capture failed', error);
  }
}

const toTriState = (value: boolean | null | undefined) => (value == null ? -1 : value ? 1 : 0);

export function createInterceptorWith(
  native: Spec | null,
  tag: string | null = null,
): DariInterceptor {
  return {
    tag,
    onWebToAppRequest: r =>
      send(native, n =>
        n.onWebToAppRequest(
          tag,
          r.handlerName,
          r.displayName ?? null,
          r.requestId ?? null,
          toPayload(r.requestData),
          toTriState(r.fireAndForget),
        ),
      ),
    onWebToAppResponse: r =>
      send(native, n =>
        n.onWebToAppResponse(
          tag,
          r.handlerName,
          r.requestId ?? null,
          toPayload(r.responseData),
          r.isSuccess,
        ),
      ),
    onAppToWebRequest: r =>
      send(native, n =>
        n.onAppToWebRequest(
          tag,
          r.handlerName,
          r.displayName ?? null,
          r.requestId ?? null,
          toPayload(r.data),
          toTriState(r.fireAndForget),
        ),
      ),
    onAppToWebResponse: r =>
      send(native, n =>
        n.onAppToWebResponse(tag, r.requestId ?? null, r.isSuccess, toPayload(r.responseData)),
      ),
    onPageUrlChanged: url => send(native, n => n.onPageUrlChanged(tag, url ?? null)),
  };
}

/** True when captures reach the native SDK: a dev build with the native module linked. */
export const isEnabled: boolean = __DEV__ && NativeDari != null;

/**
 * Creates an interceptor for one bridge. Use one per WebView so page URLs stay separate.
 * Outside `__DEV__` every call is a no-op; the native release side (`dari-noop`, no `DEBUG`) drops them too.
 */
export function createInterceptor(tag?: string | null): DariInterceptor {
  return createInterceptorWith(isEnabled ? NativeDari ?? null : null, tag ?? null);
}
