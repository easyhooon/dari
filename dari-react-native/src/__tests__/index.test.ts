jest.mock('../NativeDari', () => ({
  __esModule: true,
  default: {
    onWebToAppRequest: jest.fn(),
    onWebToAppResponse: jest.fn(),
    onAppToWebRequest: jest.fn(),
    onAppToWebResponse: jest.fn(),
    onPageUrlChanged: jest.fn(),
  },
}));

describe('Dari', () => {
  afterEach(() => {
    jest.resetModules();
    (globalThis as { __DEV__?: boolean }).__DEV__ = true;
  });

  it('forwards to the native module in dev builds', () => {
    const { Dari } = require('..');
    const native = require('../NativeDari').default;
    expect(Dari.isEnabled).toBe(true);
    Dari.createInterceptor('tab').onPageUrlChanged('https://a.test');
    expect(native.onPageUrlChanged).toHaveBeenCalledWith('tab', 'https://a.test');
  });

  it('drops every call outside __DEV__', () => {
    (globalThis as { __DEV__?: boolean }).__DEV__ = false;
    const { Dari } = require('..');
    const native = require('../NativeDari').default;
    expect(Dari.isEnabled).toBe(false);
    Dari.createInterceptor().onWebToAppRequest({ handlerName: 'x' });
    expect(native.onWebToAppRequest).not.toHaveBeenCalled();
  });
});
