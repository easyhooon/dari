import type { Metadata } from 'next';
import { Geist, Geist_Mono } from 'next/font/google';
import { RootProvider } from 'fumadocs-ui/provider/next';
import { StaticSearchDialog } from '@/components/search-dialog';
import './global.css';

const geist = Geist({ variable: '--font-geist-sans', subsets: ['latin'] });
const geistMono = Geist_Mono({ variable: '--font-geist-mono', subsets: ['latin'] });

export const metadata: Metadata = {
  metadataBase: new URL('https://easyhooon.github.io'),
  title: 'Dari - WebView Bridge Inspector for Mobile Apps',
  description: 'A debug inspector for WebView bridge communication in Android and iOS apps, including Kotlin Multiplatform, Flutter and React Native.',
  openGraph: {
    url: 'https://easyhooon.github.io/dari',
    siteName: 'Dari',
    images: [{ url: '/dari/og.png?v=2', width: 1200, height: 630, alt: 'Dari - WebView Bridge Inspector for Android' }],
    type: 'website',
  },
  twitter: {
    card: 'summary_large_image',
    images: ['/dari/og.png?v=2'],
  },
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" suppressHydrationWarning>
      <body className={`${geist.variable} ${geistMono.variable} antialiased`}>
        <RootProvider search={{ SearchDialog: StaticSearchDialog }}>{children}</RootProvider>
      </body>
    </html>
  );
}
