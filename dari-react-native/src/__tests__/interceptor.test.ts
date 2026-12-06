import type { Spec } from '../NativeDari';
import { createInterceptorWith, toPayload } from '../interceptor';

function fakeNative(): jest.Mocked<Spec> {
  return {
    onWebToAppRequest: jest.fn(),
    onWebToAppResponse: jest.fn(),
    onAppToWebRequest: jest.fn(),
    onAppToWebResponse: jest.fn(),
    onPageUrlChanged: jest.fn(),
    getConstants: jest.fn(),
  } as unknown as jest.Mocked<Spec>;
}

describe('createInterceptorWith', () => {
  it('forwards every capture point with the tag and nulls for omitted fields', () => {
    const native = fakeNative();
    const dari = createInterceptorWith(native, 'main');

    dari.onWebToAppRequest({ handlerName: 'getUser', requestId: '1', requestData: { id: 7 } });
    dari.onWebToAppResponse({
      handlerName: 'getUser',
      requestId: '1',
      responseData: 'ok',
      isSuccess: true,
    });
    dari.onAppToWebRequest({
      handlerName: 'refresh',
      displayName: 'Refresh',
      requestId: '2',
      fireAndForget: true,
    });
    dari.onAppToWebResponse({ requestId: '2', isSuccess: false });
    dari.onPageUrlChanged('https://example.com/a');

    expect(native.onWebToAppRequest).toHaveBeenCalledWith(
      'main',
      'getUser',
      null,
      '1',
      '{"id":7}',
      null,
    );
    expect(native.onWebToAppResponse).toHaveBeenCalledWith('main', 'getUser', '1', 'ok', true);
    expect(native.onAppToWebRequest).toHaveBeenCalledWith(
      'main',
      'refresh',
      'Refresh',
      '2',
      null,
      true,
    );
    expect(native.onAppToWebResponse).toHaveBeenCalledWith('main', '2', false, null);
    expect(native.onPageUrlChanged).toHaveBeenCalledWith('main', 'https://example.com/a');
  });

  it('is a no-op without a native module', () => {
    const dari = createInterceptorWith(null);
    expect(() => dari.onWebToAppRequest({ handlerName: 'x' })).not.toThrow();
  });

  it('swallows native errors so the bridge keeps working', () => {
    const native = fakeNative();
    native.onPageUrlChanged.mockImplementation(() => {
      throw new Error('boom');
    });
    const warn = jest.spyOn(console, 'warn').mockImplementation(() => {});
    expect(() => createInterceptorWith(native).onPageUrlChanged(null)).not.toThrow();
    expect(warn).toHaveBeenCalled();
    warn.mockRestore();
  });
});

describe('toPayload', () => {
  it('keeps strings and serializes the rest', () => {
    expect(toPayload('{"a":1}')).toBe('{"a":1}');
    expect(toPayload({ a: 1 })).toBe('{"a":1}');
    expect(toPayload(3)).toBe('3');
    expect(toPayload(false)).toBe('false');
    expect(toPayload(null)).toBeNull();
    expect(toPayload(undefined)).toBeNull();
  });

  it('falls back to String for values JSON cannot encode', () => {
    const cyclic: { self?: unknown } = {};
    cyclic.self = cyclic;
    expect(toPayload(cyclic)).toBe('[object Object]');
  });
});
