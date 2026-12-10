type ResolveId = (source: string, importer?: string) => string | null;

/** Returns a Rollipop (Rolldown) plugin that resolves `react-native-webview` to Dari's drop-in WebView. */
export function dari(): { name: string; resolveId: ResolveId };
