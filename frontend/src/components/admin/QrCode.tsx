"use client";

import QRCode from "qrcode";
import { useEffect, useState } from "react";

/** Draws the `otpauth://` URI as a QR code in the browser; the secret is never sent anywhere to be drawn. */
export function QrCode({ value, size = 192 }: { value: string; size?: number }) {
  const [src, setSrc] = useState<string | null>(null);

  useEffect(() => {
    let live = true;
    QRCode.toDataURL(value, { width: size * 2, margin: 1, errorCorrectionLevel: "M", color: { dark: "#1f1a1c", light: "#ffffff" } })
      .then((url) => live && setSrc(url))
      .catch(() => live && setSrc(null));
    return () => {
      live = false;
    };
  }, [value, size]);

  return (
    <div className="grid place-items-center rounded-xl border border-ink/10 bg-white p-3" style={{ width: size + 26, height: size + 26 }}>
      {src ? (
        // A data URL drawn on this page: next/image adds nothing here.
        // eslint-disable-next-line @next/next/no-img-element
        <img src={src} width={size} height={size} alt="qr code for your authenticator app" className="block" />
      ) : (
        <span aria-hidden="true" className="h-full w-full animate-pulse rounded-lg bg-ink/5" />
      )}
    </div>
  );
}
