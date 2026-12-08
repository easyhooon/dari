type Resolution = { type: string; filePath?: string };
type Context = {
  originModulePath: string;
  resolveRequest: (context: Context, moduleName: string, platform: string | null) => Resolution;
};
type ResolveRequest = Context['resolveRequest'];

/** Returns the Metro config with `react-native-webview` resolved to Dari's drop-in WebView. */
export function withDari<T extends { resolver?: object }>(config: T): T;
export function createResolveRequest(upstream?: ResolveRequest): ResolveRequest;
