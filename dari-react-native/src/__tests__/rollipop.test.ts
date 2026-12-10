import { dari } from '../../rollipop';

describe('dari (Rollipop plugin)', () => {
  const { resolveId } = dari();

  it('points app imports of react-native-webview at the drop-in WebView', () => {
    expect(resolveId('react-native-webview', '/app/src/Checkout.tsx')).toMatch(
      /dari-react-native\/src\/react-native-webview\.tsx$/,
    );
  });

  it('catches imports from other libraries too', () => {
    expect(resolveId('react-native-webview', '/app/node_modules/pay-sdk/index.js')).toMatch(
      /react-native-webview\.tsx$/,
    );
  });

  it('gives the drop-in itself the real module', () => {
    const dropIn = resolveId('react-native-webview', '/app/index.js')!;
    expect(resolveId('react-native-webview', dropIn)).toBeNull();
  });

  it('leaves other modules to the next resolver', () => {
    expect(resolveId('react', '/app/index.js')).toBeNull();
    expect(resolveId('react-native-webview/lib/WebView', '/app/index.js')).toBeNull();
  });
});
