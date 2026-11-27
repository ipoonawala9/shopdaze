import "@testing-library/jest-dom/vitest";
import { afterEach, vi } from "vitest";

const isBrowserLike = typeof window !== "undefined";

if (isBrowserLike) {
  const { cleanup } = await import("@testing-library/react");
  afterEach(() => {
    cleanup();
    document.cookie.split(";").forEach((c) => {
      const name = c.split("=")[0].trim();
      if (name) document.cookie = `${name}=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/`;
    });
    localStorage.clear();
  });

  if (!window.matchMedia) {
    Object.defineProperty(window, "matchMedia", {
      writable: true,
      value: vi.fn().mockImplementation((query: string) => ({
        matches: false,
        media: query,
        onchange: null,
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
        addListener: vi.fn(),
        removeListener: vi.fn(),
        dispatchEvent: vi.fn(),
      })),
    });
  }

  class IO {
    observe() {}
    unobserve() {}
    disconnect() {}
    takeRecords() { return []; }
  }
  // framer-motion's whileInView needs IntersectionObserver.
  (globalThis as unknown as { IntersectionObserver: typeof IO }).IntersectionObserver ??= IO;
}
