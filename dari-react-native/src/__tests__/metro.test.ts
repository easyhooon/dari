import { createResolveRequest, withDari } from '../../metro';

const real = { type: 'sourceFile', filePath: '/app/node_modules/react-native-webview/index.js' };

function context(originModulePath: string) {
  return { originModulePath, resolveRequest: jest.fn(() => real) };
}

describe('withDari', () => {
  it('points app imports of react-native-webview at the drop-in WebView', () => {
    const resolve = createResolveRequest();
    const result = resolve(context('/app/src/Checkout.tsx'), 'react-native-webview', 'ios');
    expect(result.filePath).toMatch(/dari-react-native\/src\/react-native-webview\.tsx$/);
  });

  it('catches imports from other libraries too', () => {
    const resolve = createResolveRequest();
    const result = resolve(
      context('/app/node_modules/pay-sdk/index.js'),
      'react-native-webview',
      'android',
    );
    expect(result.filePath).toMatch(/react-native-webview\.tsx$/);
  });

  it('gives the drop-in itself the real module', () => {
    const resolve = createResolveRequest();
    const dropIn = resolve(context('/app/index.js'), 'react-native-webview', 'ios').filePath!;
    expect(resolve(context(dropIn), 'react-native-webview', 'ios')).toBe(real);
  });

  it('leaves other modules to the existing resolver', () => {
    const upstream = jest.fn((_ctx: unknown, _name: string, _platform: string | null) => ({
      type: 'empty',
    }));
    const config = withDari({ resolver: { resolveRequest: upstream, sourceExts: ['ts'] } });
    const ctx = context('/app/index.js');
    expect(config.resolver.resolveRequest(ctx, 'react', 'ios')).toEqual({ type: 'empty' });
    expect(upstream).toHaveBeenCalledWith(ctx, 'react', 'ios');
    expect(config.resolver.sourceExts).toEqual(['ts']);
  });
});
