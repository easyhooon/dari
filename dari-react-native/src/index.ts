import { createInterceptor, isEnabled } from './interceptor';

export { createInterceptor, isEnabled, toPayload } from './interceptor';
export type {
  AppToWebRequest,
  AppToWebResponse,
  DariInterceptor,
  DariPayload,
  WebToAppRequest,
  WebToAppResponse,
} from './interceptor';

/** Entry point, like `Dari.createInterceptor` on Android and `Dari.shared.interceptor(tag:)` on iOS. */
export const Dari = {
  createInterceptor,
  get isEnabled() {
    return isEnabled;
  },
};

export default Dari;
