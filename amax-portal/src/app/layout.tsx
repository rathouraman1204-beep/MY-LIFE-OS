import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "AMAX Portal",
  description: "Account, database, cloud, and security management for AMAX.",
};

export default function RootLayout({ children }: Readonly<{ children: React.ReactNode }>) {
  return (
    <html lang="en">
      <body>{children}</body>
    </html>
  );
}
