"use client";

/** Last-resort fallback if the root layout itself fails. Plain HTML: the layout's fonts and styles may be unavailable. */
export default function GlobalError({ reset }: { error: Error & { digest?: string }; reset: () => void }) {
  return (
    <html lang="en-IN">
      <body style={{ fontFamily: "system-ui, sans-serif", background: "#fff8f3", color: "#1f1a1c", textAlign: "center", padding: "6rem 1rem" }}>
        <h1 style={{ fontSize: "1.75rem" }}>something went wrong</h1>
        <p style={{ color: "#75686d" }}>please try again in a moment.</p>
        <button type="button" onClick={reset} style={{ marginTop: "1.5rem", padding: "0.75rem 1.5rem", borderRadius: 999, border: "none", background: "#1f1a1c", color: "#fff8f3", cursor: "pointer" }}>
          try again
        </button>
      </body>
    </html>
  );
}
