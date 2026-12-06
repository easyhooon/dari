import ReactTestRenderer from 'react-test-renderer';
import App from '../App';

jest.mock('react-native-webview', () => {
    const { View } = require('react-native');
    return { __esModule: true, default: View };
});

test('renders the bridge screen', async () => {
    await ReactTestRenderer.act(() => {
        ReactTestRenderer.create(<App />);
    });
});
