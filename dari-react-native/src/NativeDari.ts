import { TurboModuleRegistry, type TurboModule } from 'react-native';

// Every method is void, so calls are fire-and-forget across the bridge.
// `fireAndForget` is -1 (use the native config), 0 or 1: the old architecture can't pass a null boolean.
export interface Spec extends TurboModule {
  onWebToAppRequest(
    tag: string | null,
    handlerName: string,
    displayName: string | null,
    requestId: string | null,
    requestData: string | null,
    fireAndForget: number,
  ): void;
  onWebToAppResponse(
    tag: string | null,
    handlerName: string,
    requestId: string | null,
    responseData: string | null,
    isSuccess: boolean,
  ): void;
  onAppToWebRequest(
    tag: string | null,
    handlerName: string,
    displayName: string | null,
    requestId: string | null,
    data: string | null,
    fireAndForget: number,
  ): void;
  onAppToWebResponse(
    tag: string | null,
    requestId: string | null,
    isSuccess: boolean,
    responseData: string | null,
  ): void;
  onPageUrlChanged(tag: string | null, url: string | null): void;
}

// `get`, not `getEnforcing`: a missing module (Expo Go, tests) turns capture into a no-op.
export default TurboModuleRegistry.get<Spec>('RNDari');
