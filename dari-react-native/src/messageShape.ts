/** A bridge message read from one of the shapes Dari recognizes without a parser. */
export type InferredMessage =
  | {
      kind: 'request';
      handlerName: string;
      requestId: string | null;
      data: unknown;
      /** A request without an id can't be answered. */
      fireAndForget: boolean;
    }
  | { kind: 'response'; requestId: string; data: unknown; isSuccess: boolean };

const id = (value: unknown): string | null =>
  typeof value === 'string' || typeof value === 'number' ? String(value) : null;

const request = (
  handlerName: string,
  requestId: string | null,
  data: unknown,
): InferredMessage => ({
  kind: 'request',
  handlerName,
  requestId,
  data: data ?? null,
  fireAndForget: requestId === null,
});

function infer(m: Record<string, unknown>): InferredMessage | null {
  if ('jsonrpc' in m) {
    if (m.jsonrpc !== '2.0') {
      return null;
    }
    const requestId = id(m.id);
    if (typeof m.method === 'string') {
      return request(m.method, requestId, m.params);
    }
    if (requestId === null) {
      return null;
    }
    if ('error' in m) {
      return { kind: 'response', requestId, data: m.error ?? null, isSuccess: false };
    }
    if ('result' in m) {
      return { kind: 'response', requestId, data: m.result ?? null, isSuccess: true };
    }
    return null;
  }
  if (typeof m.handler === 'string') {
    return request(m.handler, id(m.requestId), m.data);
  }
  const requestId = id(m.requestId);
  if (requestId !== null && typeof m.isSuccess === 'boolean') {
    return { kind: 'response', requestId, data: m.data ?? null, isSuccess: m.isSuccess };
  }
  return null;
}

/**
 * Reads JSON-RPC 2.0 (`{jsonrpc, id, method, params}` / `{jsonrpc, id, result | error}`) and Dari's own
 * shape (`{handler, requestId, data}` / `{requestId, isSuccess, data}`). Anything else returns null:
 * other shapes are not guessed, so unrelated ids never pair by accident. Same rules as `dari_flutter`.
 */
export function inferMessage(message: string): InferredMessage | null {
  let decoded: unknown;
  try {
    decoded = JSON.parse(message);
  } catch {
    return null;
  }
  return typeof decoded === 'object' && decoded !== null && !Array.isArray(decoded)
    ? infer(decoded as Record<string, unknown>)
    : null;
}

/** Reads the first `{...}` in a script such as `window.onMessage({...})` with [inferMessage]. */
export function inferScript(script: string): InferredMessage | null {
  const start = script.indexOf('{');
  const end = start < 0 ? -1 : objectEnd(script, start);
  return end < 0 ? null : inferMessage(script.slice(start, end + 1));
}

// Index of the `}` closing the object at [start], skipping braces inside string literals.
function objectEnd(script: string, start: number): number {
  let depth = 0;
  let quote: string | null = null;
  for (let i = start; i < script.length; i++) {
    const c = script[i];
    if (quote !== null) {
      if (c === '\\') {
        i++;
      } else if (c === quote) {
        quote = null;
      }
    } else if (c === '"' || c === "'") {
      quote = c;
    } else if (c === '{') {
      depth++;
    } else if (c === '}' && --depth === 0) {
      return i;
    }
  }
  return -1;
}

/** `window.app.onPush` for `window.app.onPush({...})`, like the iOS SDK's `defaultScript`. */
export function functionName(script: string): string | null {
  return /^\s*(?:(?:return|await)\s+)?([A-Za-z0-9_$.]+)\s*\(/.exec(script)?.[1] ?? null;
}
